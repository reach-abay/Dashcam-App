package dev.cabbage.cabcam

import android.content.ContentValues
import android.content.Context
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import okhttp3.Request
import java.io.File
import java.io.FileOutputStream

enum class DlState { QUEUED, RUNNING, DONE, FAILED }

data class DlItem(
    val file: CamFile,
    val state: DlState = DlState.QUEUED,
    val bytes: Long = 0,
    val total: Long = file.sizeKb * 1024,
    val error: String? = null,
) {
    val progress: Float get() = if (total > 0) (bytes.toFloat() / total).coerceIn(0f, 1f) else 0f
}

/**
 * One-at-a-time download queue. The cam's WiFi chokes on parallel transfers, so
 * sequential is actually faster. Partial files live in cache and are resumed with a
 * Range request when the cam honours it; otherwise the file restarts cleanly.
 * Each file gets up to 4 attempts before it's marked failed.
 */
class Downloader(private val ctx: Context, private val api: CamApi) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val queue = Channel<String>(Channel.UNLIMITED)
    private val _items = MutableStateFlow<Map<String, DlItem>>(emptyMap())
    val items: StateFlow<Map<String, DlItem>> = _items

    init {
        scope.launch { for (path in queue) runOne(path) }
    }

    fun enqueue(file: CamFile) {
        val existing = _items.value[file.path]
        if (existing != null && existing.state != DlState.FAILED) return
        _items.update { it + (file.path to DlItem(file)) }
        queue.trySend(file.path)
    }

    fun clearFinished() = _items.update { m -> m.filterValues { it.state == DlState.QUEUED || it.state == DlState.RUNNING } }

    private fun set(path: String, f: (DlItem) -> DlItem) =
        _items.update { m -> m[path]?.let { m + (path to f(it)) } ?: m }

    private suspend fun runOne(path: String) {
        val item = _items.value[path] ?: return
        val part = File(ctx.cacheDir, "dl/" + item.file.name + ".part").apply { parentFile?.mkdirs() }
        var lastError: String? = null
        repeat(4) { attempt ->
            if (!scope.isActive) return
            set(path) { it.copy(state = DlState.RUNNING, error = null) }
            try {
                fetch(item.file, part, path)
                publish(part, item.file)
                part.delete()
                set(path) { it.copy(state = DlState.DONE, bytes = it.total) }
                return
            } catch (e: Exception) {
                lastError = e.message ?: e.javaClass.simpleName
                delay(1500L * (attempt + 1))
            }
        }
        set(path) { it.copy(state = DlState.FAILED, error = lastError) }
    }

    private fun fetch(file: CamFile, part: File, key: String) {
        val have = if (part.exists()) part.length() else 0L
        val req = Request.Builder().url(file.url).apply {
            if (have > 0) header("Range", "bytes=$have-")
        }.build()
        api.downloadClient().newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) error("HTTP ${resp.code}")
            val body = resp.body ?: error("Empty response")
            val resumed = resp.code == 206 && have > 0
            val total = if (resumed) have + body.contentLength() else body.contentLength()
            if (total > 0) set(key) { it.copy(total = total) }
            var done = if (resumed) have else 0L
            FileOutputStream(part, resumed).use { out ->
                body.byteStream().use { input ->
                    val buf = ByteArray(256 * 1024)
                    var lastTick = 0L
                    while (true) {
                        val n = input.read(buf)
                        if (n < 0) break
                        out.write(buf, 0, n)
                        done += n
                        val now = System.currentTimeMillis()
                        if (now - lastTick > 250) { lastTick = now; val d = done; set(key) { it.copy(bytes = d) } }
                    }
                }
            }
            if (total > 0 && done < total) error("Connection dropped at ${done / 1024 / 1024} MB")
        }
    }

    /** Move the finished file into the phone's gallery: Movies/CabCam. */
    private fun publish(part: File, file: CamFile) {
        val displayName = (if (file.isRear) "rear_" else "front_") + file.name
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val values = ContentValues().apply {
                put(MediaStore.Video.Media.DISPLAY_NAME, displayName)
                put(MediaStore.Video.Media.MIME_TYPE, "video/mp2t")
                put(MediaStore.Video.Media.RELATIVE_PATH, Environment.DIRECTORY_MOVIES + "/CabCam")
                put(MediaStore.Video.Media.DATE_TAKEN, file.createTime * 1000)
                put(MediaStore.Video.Media.IS_PENDING, 1)
            }
            val resolver = ctx.contentResolver
            val uri = resolver.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, values)
                ?: error("Couldn't create gallery entry")
            resolver.openOutputStream(uri)?.use { out -> part.inputStream().use { it.copyTo(out) } }
            values.clear()
            values.put(MediaStore.Video.Media.IS_PENDING, 0)
            resolver.update(uri, values, null, null)
        } else {
            val dir = File(ctx.getExternalFilesDir(Environment.DIRECTORY_MOVIES), "CabCam").apply { mkdirs() }
            part.copyTo(File(dir, displayName), overwrite = true)
        }
    }
}
