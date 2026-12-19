package dev.cabbage.cabcam

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone
import java.util.concurrent.TimeUnit
import javax.net.SocketFactory

const val CAM_HOST = "192.168.169.1"
const val CAM_BASE = "http://$CAM_HOST"

/**
 * Keeps the app pinned to the dashcam's WiFi.
 *
 * The cam's hotspot has no internet, so Android likes to route traffic over mobile
 * data instead, which is the classic "app can't find camera" bug. We request the
 * WiFi network explicitly (without demanding internet) and bind the whole process
 * to it, so HTTP and RTSP both go straight to the cam.
 */
class CamNetwork(context: Context) {
    private val cm = context.getSystemService(ConnectivityManager::class.java)
    private val _network = MutableStateFlow<Network?>(null)
    val network: StateFlow<Network?> = _network

    private val callback = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) {
            cm.bindProcessToNetwork(network)
            _network.value = network
        }
        override fun onLost(network: Network) {
            if (_network.value == network) {
                cm.bindProcessToNetwork(null)
                _network.value = null
            }
        }
    }

    fun start() {
        val req = NetworkRequest.Builder()
            .addTransportType(NetworkCapabilities.TRANSPORT_WIFI)
            .removeCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
            .build()
        runCatching { cm.requestNetwork(req, callback) }
    }

    fun stop() {
        runCatching { cm.unregisterNetworkCallback(callback) }
        cm.bindProcessToNetwork(null)
    }

    fun socketFactory(): SocketFactory = _network.value?.socketFactory ?: SocketFactory.getDefault()
}

data class CamFile(
    val path: String,          // e.g. /mnt/card/video_front/20261219_114205_f.ts
    val sizeKb: Long,
    val createTime: Long,      // unix seconds
    val type: Int,
) {
    val name: String get() = path.substringAfterLast('/')
    val isRear: Boolean get() = path.contains("video_back") || name.endsWith("_b.ts")
    val url: String get() = CAM_BASE + path
}

/** A recording moment: the front clip and its matching rear clip, if any. */
data class Clip(val time: Long, val front: CamFile?, val rear: CamFile?) {
    val totalKb: Long get() = (front?.sizeKb ?: 0) + (rear?.sizeKb ?: 0)
}

data class Setting(
    val name: String,
    val items: List<String>,
    val index: List<Int>,
    var current: Int? = null,
)

class CamApi(private val net: CamNetwork) {

    private fun client(timeoutSec: Long = 6): OkHttpClient = OkHttpClient.Builder()
        .socketFactory(net.socketFactory())
        .connectTimeout(timeoutSec, TimeUnit.SECONDS)
        .readTimeout(timeoutSec * 2, TimeUnit.SECONDS)
        .retryOnConnectionFailure(true)
        .build()

    /** Long-lived client for downloads: generous read timeout, the cam's WiFi is slow. */
    fun downloadClient(): OkHttpClient = OkHttpClient.Builder()
        .socketFactory(net.socketFactory())
        .connectTimeout(8, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .build()

    private suspend fun get(path: String): JSONObject = withContext(Dispatchers.IO) {
        val req = Request.Builder().url("$CAM_BASE/app/$path").build()
        client().newCall(req).execute().use { resp ->
            val body = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) error("HTTP ${resp.code} on $path")
            val json = JSONObject(body)
            if (json.optInt("result", 0) != 0) error("Camera refused $path (result ${json.optInt("result")})")
            json
        }
    }

    suspend fun deviceAttr(): JSONObject = get("getdeviceattr").getJSONObject("info")

    suspend fun sdInfo(): JSONObject? = runCatching { get("getsdinfo").optJSONObject("info") }.getOrNull()

    suspend fun rtspUrl(): String = runCatching {
        get("getmediainfo").getJSONObject("info").optString("rtsp", "rtsp://$CAM_HOST")
    }.getOrDefault("rtsp://$CAM_HOST")

    /** Wakes the cam's live-view server. Harmless if already active. */
    suspend fun enterRecorder() { runCatching { get("enterrecorder") } }

    suspend fun fileList(folder: String, start: Int = 0, end: Int = 499): List<CamFile> {
        val info = get("getfilelist?folder=$folder&start=$start&end=$end").optJSONArray("info") ?: return emptyList()
        val out = mutableListOf<CamFile>()
        for (i in 0 until info.length()) {
            val files = info.getJSONObject(i).optJSONArray("files") ?: continue
            for (j in 0 until files.length()) {
                val f = files.getJSONObject(j)
                out += CamFile(
                    path = f.getString("name"),
                    sizeKb = f.optLong("size"),
                    createTime = camTime(f),
                    type = f.optInt("type"),
                )
            }
        }
        return out
    }

    suspend fun settings(): List<Setting> {
        val items = get("getparamitems?param=all").optJSONArray("info") ?: JSONArray()
        val list = (0 until items.length()).map { i ->
            val o = items.getJSONObject(i)
            Setting(
                name = o.getString("name"),
                items = o.getJSONArray("items").let { a -> (0 until a.length()).map { a.getString(it) } },
                index = o.getJSONArray("index").let { a -> (0 until a.length()).map { a.getInt(it) } },
            )
        }
        // Current values. The response shape varies between firmwares, so accept either
        // [{name, value}] or {name: value}.
        runCatching {
            val v = get("getparamvalue?param=all")
            val current = mutableMapOf<String, Int>()
            when (val info = v.opt("info")) {
                is JSONArray -> for (i in 0 until info.length()) {
                    val o = info.getJSONObject(i)
                    current[o.getString("name")] = o.optInt("value", o.optInt("index"))
                }
                is JSONObject -> info.keys().forEach { k -> current[k] = info.optInt(k) }
            }
            list.forEach { it.current = current[it.name] }
        }
        return list
    }

    suspend fun setParam(name: String, value: Int) { get("setparamvalue?param=$name&value=$value") }

    /** Raw text of an /app/ call, for diagnostics. */
    suspend fun raw(path: String): String = withContext(Dispatchers.IO) {
        runCatching {
            client().newCall(Request.Builder().url("$CAM_BASE/app/$path").build()).execute()
                .use { "${it.code} ${it.body?.string().orEmpty().take(400)}" }
        }.getOrElse { "ERR ${it.message}" }
    }

    /**
     * Speaks RTSP by hand to see what the cam actually answers on each port and path.
     * Used by the Diagnose button when live view won't open.
     */
    suspend fun rtspProbe(): String = withContext(Dispatchers.IO) {
        val sb = StringBuilder()
        sb.append("getmediainfo: ").append(raw("getmediainfo")).append("\n\n")
        for (port in listOf(554, 5000, 8554, 8080)) {
            val paths = listOf("", "/live", "/stream", "/liveRTSP/av4", "/av0_0", "/1", "/front", "/ch0")
            for ((i, path) in paths.withIndex()) {
                val url = "rtsp://$CAM_HOST:$port$path"
                val verb = if (i == 0) "OPTIONS" else "DESCRIBE"
                val reply = runCatching {
                    net.socketFactory().createSocket().use { sock ->
                        sock.connect(java.net.InetSocketAddress(CAM_HOST, port), 2000)
                        sock.soTimeout = 2500
                        sock.getOutputStream().write(
                            "$verb $url RTSP/1.0\r\nCSeq: ${i + 1}\r\nAccept: application/sdp\r\nUser-Agent: CabCam\r\n\r\n".toByteArray()
                        )
                        val buf = ByteArray(1500)
                        val n = sock.getInputStream().read(buf)
                        if (n <= 0) "(no reply)" else String(buf, 0, n).lines().filter { it.isNotBlank() }.take(if (verb == "DESCRIBE") 12 else 3).joinToString(" | ")
                    }
                }.getOrElse { "ERR ${it.javaClass.simpleName}: ${it.message}" }
                sb.append("$verb $url\n  → $reply\n")
                // Port closed: no point trying other paths on it.
                if (i == 0 && reply.startsWith("ERR")) break
            }
            sb.append('\n')
        }
        sb.toString()
    }
}

/**
 * The cam keeps its clock in local time but labels it as UTC, so "createtime" is off by
 * the phone's UTC offset (5h30m in India). The text timestamp is the true wall-clock
 * time, so read that, and fall back to correcting the number.
 */
private fun camTime(f: JSONObject): Long {
    val str = f.optString("createtimestr").ifEmpty {
        // or from the filename: 20261219_114206_f.ts
        Regex("(\\d{8})_(\\d{6})").find(f.optString("name"))?.let { it.groupValues[1] + it.groupValues[2] }.orEmpty()
    }
    if (str.length == 14) {
        runCatching {
            val fmt = SimpleDateFormat("yyyyMMddHHmmss", Locale.US).apply { timeZone = TimeZone.getDefault() }
            return fmt.parse(str)!!.time / 1000
        }
    }
    val raw = f.optLong("createtime")
    return raw - TimeZone.getDefault().getOffset(raw * 1000) / 1000
}

/** Pair front and rear clips recorded at (nearly) the same moment. */
fun pairClips(files: List<CamFile>): List<Clip> {
    val fronts = files.filter { !it.isRear }.sortedByDescending { it.createTime }
    val rears = files.filter { it.isRear }.toMutableList()
    val clips = fronts.map { f ->
        val r = rears.minByOrNull { kotlin.math.abs(it.createTime - f.createTime) }
            ?.takeIf { kotlin.math.abs(it.createTime - f.createTime) <= 3 }
        if (r != null) rears.remove(r)
        Clip(f.createTime, f, r)
    }
    return (clips + rears.map { Clip(it.createTime, null, it) }).sortedByDescending { it.time }
}
