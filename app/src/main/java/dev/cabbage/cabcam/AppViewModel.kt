package dev.cabbage.cabcam

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class CamInfo(val ssid: String, val firmware: String, val cameras: Int)
data class SdInfo(val freeMb: Long, val totalMb: Long)

data class UiState(
    val connected: Boolean = false,
    val connecting: Boolean = true,
    val info: CamInfo? = null,
    val sd: SdInfo? = null,
    val error: String? = null,
    val folders: List<String> = emptyList(),
    val folder: String = "loop",
    val clips: List<Clip> = emptyList(),
    val clipSec: Int = 60,     // the cam's clip length, from settings
    val loadingClips: Boolean = false,
    val settings: List<Setting> = emptyList(),
    val cam: Int = 0,          // 0 front, 1 rear
    val recording: Boolean = true,
    val rtspUrl: String = "rtsp://$CAM_HOST",
    val liveKey: Int = 0,      // bump to restart the live player
    val diag: String? = null,  // live-view diagnostics report
)

class AppViewModel(app: Application) : AndroidViewModel(app) {
    val net = CamNetwork(app)
    val api = CamApi(net)
    val downloader = Downloader(app, api)

    private val _ui = MutableStateFlow(UiState())
    val ui: StateFlow<UiState> = _ui

    private val folderNames = mapOf(
        "loop" to "Loop", "emr" to "Locked", "event" to "Events", "park" to "Parking", "photo" to "Photos",
    )
    fun folderLabel(f: String) = folderNames[f] ?: f

    init {
        net.start()
        viewModelScope.launch {
            // Reconnect loop: keeps poking the cam until it answers, then checks every 5s.
            while (true) {
                if (!_ui.value.connected) connect() else heartbeat()
                delay(if (_ui.value.connected) 5000 else 2000)
            }
        }
    }

    private suspend fun connect() {
        _ui.update { it.copy(connecting = true) }
        try {
            val a = api.deviceAttr()
            val info = CamInfo(a.optString("ssid"), a.optString("softver"), a.optInt("camnum", 1))
            api.enterRecorder()
            val url = api.rtspUrl()
            _ui.update {
                it.copy(connected = true, connecting = false, info = info, error = null,
                    rtspUrl = url, liveKey = it.liveKey + 1)
            }
            refreshSd()
            loadSettings()
            discoverFolders()
        } catch (e: Exception) {
            _ui.update {
                it.copy(connected = false, connecting = false,
                    error = "Can't reach the dashcam. Join its WiFi (LanchesteR-DVR-…) and tap \"Stay connected\".")
            }
        }
    }

    private suspend fun heartbeat() {
        try { api.deviceAttr() } catch (e: Exception) {
            _ui.update { it.copy(connected = false, error = "Lost the dashcam. Reconnecting…") }
        }
    }

    private suspend fun refreshSd() {
        val sd = api.sdInfo() ?: return
        _ui.update { it.copy(sd = SdInfo(sd.optLong("free"), sd.optLong("total"))) }
    }

    private suspend fun discoverFolders() {
        val found = folderNames.keys.filter { f -> runCatching { api.fileList(f, 0, 0) }.isSuccess }
        _ui.update { it.copy(folders = found.ifEmpty { listOf("loop") }) }
        loadClips(_ui.value.folder)
    }

    fun loadClips(folder: String = _ui.value.folder) = viewModelScope.launch {
        _ui.update { it.copy(folder = folder, loadingClips = true) }
        try {
            // A full card holds thousands of files and the cam caps how many it returns per
            // request (often far fewer than asked), so keep paging until a page adds nothing new.
            val all = LinkedHashMap<String, CamFile>()
            val chunk = 100
            var start = 0
            var pages = 0
            while (pages++ < 200) {
                val page = api.fileList(folder, start, start + chunk - 1)
                val before = all.size
                page.forEach { all[it.path] = it }
                if (page.isEmpty() || all.size == before) break
                start += page.size
                _ui.update { it.copy(clips = pairClips(all.values.toList())) }
            }
            _ui.update { it.copy(clips = pairClips(all.values.toList()), loadingClips = false) }
        } catch (e: Exception) {
            _ui.update { it.copy(clips = emptyList(), loadingClips = false, error = e.message) }
        }
    }

    fun loadSettings() = viewModelScope.launch {
        runCatching { api.settings() }.onSuccess { s ->
            val cam = s.find { it.name == "switchcam" }?.current ?: _ui.value.cam
            val rec = s.find { it.name == "rec" }?.current?.let { it == 1 } ?: _ui.value.recording
            val clipSec = s.find { it.name == "rec_split_duration" }?.let { st ->
                st.items.getOrNull(st.index.indexOf(st.current))?.filter { it.isDigit() }?.toIntOrNull()?.times(60)
            } ?: _ui.value.clipSec
            _ui.update { it.copy(settings = s, cam = cam, recording = rec, clipSec = clipSec) }
        }
    }

    fun setSetting(name: String, value: Int) = viewModelScope.launch {
        try {
            api.setParam(name, value)
            _ui.update { st ->
                st.copy(settings = st.settings.map { if (it.name == name) it.copy(current = value) else it }, error = null)
            }
            if (name == "rec_split_duration") loadSettings()
        } catch (e: Exception) {
            _ui.update { it.copy(error = "Couldn't change $name: ${e.message}") }
        }
    }

    fun switchCam(cam: Int) = viewModelScope.launch {
        try {
            api.setParam("switchcam", cam)
            _ui.update { it.copy(cam = cam, liveKey = it.liveKey + 1) }
        } catch (e: Exception) {
            _ui.update { it.copy(error = "Couldn't switch camera: ${e.message}") }
        }
    }

    fun toggleRecording() = viewModelScope.launch {
        val want = !_ui.value.recording
        try {
            api.setParam("rec", if (want) 1 else 0)
            _ui.update { it.copy(recording = want) }
        } catch (e: Exception) {
            _ui.update { it.copy(error = "Couldn't change recording: ${e.message}") }
        }
    }

    fun restartLive() = viewModelScope.launch {
        api.enterRecorder()
        _ui.update { it.copy(liveKey = it.liveKey + 1) }
    }

    fun diagnose() = viewModelScope.launch {
        _ui.update { it.copy(diag = "Probing the camera… (takes ~20s)") }
        val r = api.rtspProbe()
        _ui.update { it.copy(diag = r) }
    }

    fun closeDiag() = _ui.update { it.copy(diag = null) }

    fun dismissError() = _ui.update { it.copy(error = null) }

    override fun onCleared() {
        net.stop()
    }
}
