@file:kotlin.OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package dev.cabbage.cabcam

import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import androidx.annotation.OptIn
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.rtsp.RtspMediaSource
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val Bg = Color(0xFF0B0F14)
private val Card = Color(0xFF151B23)
private val Accent = Color(0xFF7BD88F)
private val Rec = Color(0xFFE8505B)
private val Muted = Color(0xFF8B95A1)

class MainActivity : ComponentActivity() {
    private val vm: AppViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        setContent {
            MaterialTheme(
                colorScheme = darkColorScheme(
                    primary = Accent, background = Bg, surface = Card,
                    onPrimary = Bg, onBackground = Color.White, onSurface = Color.White,
                )
            ) { App(vm) }
        }
    }
}

@Composable
fun App(vm: AppViewModel) {
    val ui by vm.ui.collectAsStateWithLifecycle()
    var tab by remember { mutableIntStateOf(0) }
    val snack = remember { SnackbarHostState() }

    LaunchedEffect(ui.error, ui.connected) {
        val e = ui.error
        if (e != null && ui.connected) { snack.showSnackbar(e); vm.dismissError() }
    }

    Scaffold(
        containerColor = Bg,
        snackbarHost = { SnackbarHost(snack) },
        topBar = { StatusBar(ui) },
        bottomBar = {
            NavigationBar(containerColor = Card) {
                listOf(
                    Triple("Live", Icons.Filled.Videocam, 0),
                    Triple("Clips", Icons.Filled.VideoLibrary, 1),
                    Triple("Settings", Icons.Filled.Tune, 2),
                ).forEach { (label, icon, i) ->
                    NavigationBarItem(
                        selected = tab == i, onClick = { tab = i },
                        icon = { Icon(icon, label) }, label = { Text(label) },
                    )
                }
            }
        },
    ) { pad ->
        Box(Modifier.padding(pad).fillMaxSize()) {
            if (!ui.connected) NotConnected(ui)
            else when (tab) {
                0 -> LiveScreen(vm, ui)
                1 -> ClipsScreen(vm, ui)
                2 -> SettingsScreen(vm, ui)
            }
        }
    }
}

@Composable
private fun StatusBar(ui: UiState) {
    Row(
        Modifier.fillMaxWidth().background(Bg).statusBarsPadding().padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(10.dp).clip(RoundedCornerShape(5.dp)).background(if (ui.connected) Accent else Rec))
        Spacer(Modifier.width(8.dp))
        Text(ui.info?.ssid ?: "CabCam", fontWeight = FontWeight.SemiBold, color = Color.White)
        Spacer(Modifier.weight(1f))
        ui.sd?.let { sd ->
            if (sd.totalMb > 0) Text(
                "SD ${"%.1f".format(sd.freeMb / 1024f)} / ${"%.0f".format(sd.totalMb / 1024f)} GB free",
                color = Muted, fontSize = 12.sp,
            )
        }
    }
}

@Composable
private fun NotConnected(ui: UiState) {
    Column(
        Modifier.fillMaxSize().padding(32.dp),
        verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        CircularProgressIndicator(color = Accent)
        Spacer(Modifier.height(20.dp))
        Text("Looking for your dashcam…", color = Color.White, fontSize = 18.sp)
        Spacer(Modifier.height(8.dp))
        Text(
            ui.error ?: "Turn on the cam's WiFi and join it from Android WiFi settings.",
            color = Muted, fontSize = 14.sp,
        )
    }
}

// ---------------------------------------------------------------- Live

@OptIn(UnstableApi::class)
@Composable
private fun LiveScreen(vm: AppViewModel, ui: UiState) {
    val ctx = LocalContext.current
    var status by remember { mutableStateOf("Connecting to live view…") }
    var fullscreen by remember { mutableStateOf(false) }

    val player = remember(ui.liveKey) {
        ExoPlayer.Builder(ctx)
            .setLoadControl(
                // Tiny buffers = low latency. Live view should feel live, not 3 seconds behind.
                DefaultLoadControl.Builder().setBufferDurationsMs(300, 1500, 200, 300).build()
            )
            .build().apply {
                val src = RtspMediaSource.Factory()
                    .setForceUseRtpTcp(true)
                    .setSocketFactory(vm.net.socketFactory())
                    .setTimeoutMs(4000)
                    .createMediaSource(MediaItem.fromUri(ui.rtspUrl))
                setMediaSource(src)
                playWhenReady = true
                prepare()
            }
    }

    DisposableEffect(player) {
        val l = object : Player.Listener {
            override fun onPlaybackStateChanged(state: Int) {
                status = when (state) {
                    Player.STATE_BUFFERING -> "Buffering…"
                    Player.STATE_READY -> ""
                    Player.STATE_ENDED -> "Stream ended"
                    else -> status
                }
            }
            override fun onPlayerError(error: PlaybackException) {
                status = "Live view dropped. Retrying…"
            }
        }
        player.addListener(l)
        onDispose { player.removeListener(l); player.release() }
    }

    // Self-healing: if the stream errors out, restart it after a short pause.
    LaunchedEffect(status) {
        if (status.startsWith("Live view dropped")) { delay(2000); vm.restartLive() }
    }

    val video: @Composable (Modifier) -> Unit = { m ->
        Box(m.background(Color.Black), contentAlignment = Alignment.Center) {
            AndroidView(
                factory = { c ->
                    PlayerView(c).apply {
                        useController = false
                        resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT
                    }
                },
                update = { it.player = player },
                modifier = Modifier.fillMaxSize(),
            )
            if (status.isNotEmpty()) Text(status, color = Color.White)
            IconButton(
                onClick = { fullscreen = !fullscreen },
                modifier = Modifier.align(Alignment.BottomEnd),
            ) { Icon(if (fullscreen) Icons.Filled.FullscreenExit else Icons.Filled.Fullscreen, "Fullscreen", tint = Color.White) }
        }
    }

    if (fullscreen) {
        Dialog(onDismissRequest = { fullscreen = false }, properties = DialogProperties(usePlatformDefaultWidth = false)) {
            video(Modifier.fillMaxSize())
        }
    }

    Column(Modifier.fillMaxSize().padding(12.dp)) {
        if (!fullscreen) video(Modifier.fillMaxWidth().aspectRatio(16f / 9f).clip(RoundedCornerShape(12.dp)))
        Spacer(Modifier.height(16.dp))
        if ((ui.info?.cameras ?: 1) > 1) {
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                listOf("Front", "Rear").forEachIndexed { i, label ->
                    SegmentedButton(
                        selected = ui.cam == i, onClick = { if (ui.cam != i) vm.switchCam(i) },
                        shape = SegmentedButtonDefaults.itemShape(i, 2),
                    ) { Text(label) }
                }
            }
            Spacer(Modifier.height(12.dp))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Button(
                onClick = { vm.toggleRecording() },
                colors = ButtonDefaults.buttonColors(containerColor = if (ui.recording) Rec else Card, contentColor = Color.White),
                modifier = Modifier.weight(1f),
            ) {
                Icon(if (ui.recording) Icons.Filled.FiberManualRecord else Icons.Filled.Stop, null)
                Spacer(Modifier.width(6.dp))
                Text(if (ui.recording) "Recording" else "Not recording")
            }
            OutlinedButton(onClick = { vm.restartLive() }, modifier = Modifier.weight(1f)) {
                Icon(Icons.Filled.Refresh, null); Spacer(Modifier.width(6.dp)); Text("Reload")
            }
        }
        Spacer(Modifier.height(16.dp))
        ui.info?.let { Text("Firmware ${it.firmware} · ${it.cameras} cameras", color = Muted, fontSize = 12.sp) }
    }
}

// ---------------------------------------------------------------- Clips

private val timeFmt = SimpleDateFormat("EEE d MMM · HH:mm:ss", Locale.getDefault())
private fun mb(kb: Long) = "%.1f MB".format(kb / 1024f)

@Composable
private fun ClipsScreen(vm: AppViewModel, ui: UiState) {
    val downloads by vm.downloader.items.collectAsStateWithLifecycle()
    var selected by remember(ui.folder) { mutableStateOf(setOf<Long>()) }
    var playing by remember { mutableStateOf<CamFile?>(null) }
    var includeRear by remember { mutableStateOf(true) }

    LaunchedEffect(Unit) { vm.loadClips() }

    Column(Modifier.fillMaxSize()) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically,
        ) {
            ui.folders.forEach { f ->
                FilterChip(selected = ui.folder == f, onClick = { vm.loadClips(f) }, label = { Text(vm.folderLabel(f)) })
            }
            Spacer(Modifier.weight(1f))
            IconButton(onClick = { vm.loadClips() }) { Icon(Icons.Filled.Refresh, "Refresh", tint = Color.White) }
        }

        DownloadBar(downloads, onClear = { vm.downloader.clearFinished() })

        if (selected.isNotEmpty()) {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Checkbox(checked = includeRear, onCheckedChange = { includeRear = it })
                Text("Include rear", color = Color.White, fontSize = 14.sp)
                Spacer(Modifier.weight(1f))
                TextButton(onClick = { selected = emptySet() }) { Text("Clear") }
                Button(onClick = {
                    ui.clips.filter { it.time in selected }.forEach { c ->
                        c.front?.let(vm.downloader::enqueue)
                        if (includeRear) c.rear?.let(vm.downloader::enqueue)
                    }
                    selected = emptySet()
                }) { Icon(Icons.Filled.Download, null); Spacer(Modifier.width(4.dp)); Text("Save ${selected.size}") }
            }
        }

        if (ui.loadingClips) LinearProgressIndicator(Modifier.fillMaxWidth(), color = Accent)

        LazyColumn(contentPadding = PaddingValues(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (!ui.loadingClips && ui.clips.isEmpty()) item {
                Text("No clips in ${vm.folderLabel(ui.folder)}.", color = Muted, modifier = Modifier.padding(24.dp))
            }
            items(ui.clips, key = { it.time.toString() + (it.front?.path ?: it.rear?.path) }) { clip ->
                ClipRow(
                    clip = clip,
                    checked = clip.time in selected,
                    downloads = downloads,
                    onToggle = { selected = if (clip.time in selected) selected - clip.time else selected + clip.time },
                    onPlay = { playing = it },
                )
            }
        }
    }

    playing?.let { f -> ClipPlayer(f, vm) { playing = null } }
}

@Composable
private fun DownloadBar(downloads: Map<String, DlItem>, onClear: () -> Unit) {
    if (downloads.isEmpty()) return
    val active = downloads.values.firstOrNull { it.state == DlState.RUNNING }
    val queued = downloads.values.count { it.state == DlState.QUEUED }
    val done = downloads.values.count { it.state == DlState.DONE }
    val failed = downloads.values.count { it.state == DlState.FAILED }
    Card(
        Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp),
        colors = CardDefaults.cardColors(containerColor = Card),
    ) {
        Column(Modifier.padding(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    buildString {
                        if (active != null) append("Saving ${active.file.name}") else append("Downloads")
                        append("  ·  $done done")
                        if (queued > 0) append(", $queued queued")
                        if (failed > 0) append(", $failed failed")
                    },
                    color = Color.White, fontSize = 13.sp, modifier = Modifier.weight(1f),
                )
                if (active == null && queued == 0) TextButton(onClick = onClear) { Text("Clear") }
            }
            if (active != null) {
                Spacer(Modifier.height(6.dp))
                LinearProgressIndicator(progress = { active.progress }, modifier = Modifier.fillMaxWidth(), color = Accent)
            }
            Text("Saved to Movies/CabCam in your gallery", color = Muted, fontSize = 11.sp)
        }
    }
}

@Composable
private fun ClipRow(
    clip: Clip, checked: Boolean, downloads: Map<String, DlItem>,
    onToggle: () -> Unit, onPlay: (CamFile) -> Unit,
) {
    val states = listOfNotNull(clip.front, clip.rear).mapNotNull { downloads[it.path]?.state }
    val badge = when {
        states.isEmpty() -> null
        states.all { it == DlState.DONE } -> "Saved"
        states.any { it == DlState.FAILED } -> "Failed"
        else -> "Saving…"
    }
    Card(
        Modifier.fillMaxWidth().clickable { onToggle() },
        colors = CardDefaults.cardColors(containerColor = if (checked) Color(0xFF1E2A22) else Card),
    ) {
        Row(Modifier.padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
            Checkbox(checked = checked, onCheckedChange = { onToggle() })
            Column(Modifier.weight(1f)) {
                Text(timeFmt.format(Date(clip.time * 1000)), color = Color.White, fontWeight = FontWeight.Medium)
                Text(
                    buildString {
                        append(mb(clip.totalKb))
                        append(if (clip.front != null && clip.rear != null) " · front + rear" else if (clip.rear != null) " · rear only" else " · front only")
                        badge?.let { append(" · $it") }
                    },
                    color = Muted, fontSize = 12.sp,
                )
            }
            clip.front?.let { f -> AssistChip(onClick = { onPlay(f) }, label = { Text("Front") }, leadingIcon = { Icon(Icons.Filled.PlayArrow, null) }) }
            Spacer(Modifier.width(4.dp))
            clip.rear?.let { r -> AssistChip(onClick = { onPlay(r) }, label = { Text("Rear") }, leadingIcon = { Icon(Icons.Filled.PlayArrow, null) }) }
        }
    }
}

/** Streams a clip straight from the cam: no need to download just to look at it. */
@Composable
private fun ClipPlayer(file: CamFile, vm: AppViewModel, onClose: () -> Unit) {
    val ctx = LocalContext.current
    val exo = remember(file) {
        ExoPlayer.Builder(ctx).build().apply {
            setMediaItem(MediaItem.fromUri(file.url))
            playWhenReady = true
            prepare()
        }
    }
    DisposableEffect(exo) { onDispose { exo.release() } }
    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Column(Modifier.fillMaxSize().background(Color.Black)) {
            Row(Modifier.fillMaxWidth().padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(file.name, color = Color.White, modifier = Modifier.weight(1f).padding(start = 8.dp))
                IconButton(onClick = { vm.downloader.enqueue(file) }) { Icon(Icons.Filled.Download, "Save", tint = Color.White) }
                IconButton(onClick = onClose) { Icon(Icons.Filled.Close, "Close", tint = Color.White) }
            }
            AndroidView(
                factory = { c -> PlayerView(c).apply { player = exo } },
                modifier = Modifier.fillMaxSize(),
            )
        }
    }
}

// ---------------------------------------------------------------- Settings

private val settingLabels = mapOf(
    "mic" to "Microphone",
    "osd" to "Date/time stamp on video",
    "rec_resolution" to "Resolution",
    "rec_split_duration" to "Clip length",
    "speaker" to "Speaker volume",
    "gsr_sensitivity" to "Crash sensor (driving)",
    "park_gsr_sensitivity" to "Crash sensor (parked)",
    "timelapse_rate" to "Time-lapse",
    "boot_sound" to "Startup sound",
    "back_mirror" to "Mirror rear camera",
)
private val hiddenSettings = setOf("switchcam", "rec")

@kotlin.OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SettingsScreen(vm: AppViewModel, ui: UiState) {
    LaunchedEffect(Unit) { vm.loadSettings() }
    LazyColumn(contentPadding = PaddingValues(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        items(ui.settings.filter { it.name !in hiddenSettings }, key = { it.name }) { s ->
            var open by remember { mutableStateOf(false) }
            val pos = s.index.indexOf(s.current)
            Card(colors = CardDefaults.cardColors(containerColor = Card), modifier = Modifier.fillMaxWidth()) {
                Row(Modifier.padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(settingLabels[s.name] ?: s.name, color = Color.White, modifier = Modifier.weight(1f))
                    if (s.items.size == 2 && s.items[0] == "off") {
                        Switch(checked = s.current == s.index[1], onCheckedChange = { vm.setSetting(s.name, s.index[if (it) 1 else 0]) })
                    } else {
                        ExposedDropdownMenuBox(expanded = open, onExpandedChange = { open = it && s.items.size > 1 }) {
                            TextButton(onClick = {}, modifier = Modifier.menuAnchor(MenuAnchorType.PrimaryNotEditable)) {
                                Text(if (pos >= 0) s.items[pos] else "—")
                                Icon(Icons.Filled.ArrowDropDown, null)
                            }
                            ExposedDropdownMenu(expanded = open, onDismissRequest = { open = false }) {
                                s.items.forEachIndexed { i, label ->
                                    DropdownMenuItem(text = { Text(label) }, onClick = { open = false; vm.setSetting(s.name, s.index[i]) })
                                }
                            }
                        }
                    }
                }
            }
        }
        item {
            Text(
                "Changes go straight to the camera. Format the SD card from the camera's own menu.",
                color = Muted, fontSize = 12.sp, modifier = Modifier.padding(8.dp),
            )
        }
    }
}
