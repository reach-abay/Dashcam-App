@file:kotlin.OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package dev.cabbage.cabcam.ui

import dev.cabbage.cabcam.*
import android.net.Uri
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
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
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import kotlinx.coroutines.delay
import org.videolan.libvlc.LibVLC
import org.videolan.libvlc.Media
import org.videolan.libvlc.MediaPlayer
import org.videolan.libvlc.util.VLCVideoLayout
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale


// ---------------------------------------------------------------- Live

/** Paths these cams commonly serve live video on. The one the cam advertises goes first. */
internal fun liveCandidates(advertised: String) = listOf(
    advertised,
    "rtsp://$CAM_HOST:554/",
    "rtsp://$CAM_HOST/live",
    "rtsp://$CAM_HOST/stream",
    "rtsp://$CAM_HOST/livestream",
    "rtsp://$CAM_HOST/av0_0",
    "rtsp://$CAM_HOST:5000",
    "rtsp://$CAM_HOST:5000/",
    "rtsp://$CAM_HOST/liveRTSP/av4",
).distinct()

@Composable
internal fun LiveScreen(vm: AppViewModel, ui: UiState) {
    val ctx = LocalContext.current
    val candidates = remember(ui.rtspUrl) { liveCandidates(ui.rtspUrl) }
    var attempt by remember { mutableIntStateOf(0) }
    var workingUrl by remember { mutableStateOf<String?>(null) }
    var status by remember { mutableStateOf("Connecting to live view…") }
    var fullscreen by remember { mutableStateOf(false) }

    val libVlc = remember {
        LibVLC(ctx, arrayListOf(
            "--rtsp-tcp", "--network-caching=150", "--live-caching=150",
            "--clock-jitter=0", "--clock-synchro=0", "--drop-late-frames", "--skip-frames", "--no-audio",
        ))
    }
    val layout = remember { VLCVideoLayout(ctx) }
    DisposableEffect(Unit) { onDispose { libVlc.release() } }

    // Reload / camera switch: start again from the URL that last worked.
    LaunchedEffect(ui.liveKey) {
        attempt = workingUrl?.let { candidates.indexOf(it) }?.takeIf { it >= 0 } ?: 0
    }

    val url = candidates.getOrNull(attempt)
    DisposableEffect(ui.liveKey, attempt) {
        if (url == null) {
            status = "Couldn't open live view. Tried:\n" + candidates.joinToString("\n")
            onDispose { }
        } else {
            status = "Connecting… (${attempt + 1}/${candidates.size})"
            var shown = false
            val mp = MediaPlayer(libVlc)
            mp.attachViews(layout, null, false, false)
            val media = Media(libVlc, Uri.parse(url)).apply {
                setHWDecoderEnabled(true, false)
                addOption(":network-caching=150")
                addOption(":rtsp-tcp")
            }
            mp.media = media
            media.release()
            mp.setEventListener { e ->
                when (e.type) {
                    MediaPlayer.Event.Vout -> if (e.voutCount > 0) { shown = true; workingUrl = url; status = "" }
                    MediaPlayer.Event.EncounteredError, MediaPlayer.Event.EndReached -> {
                        if (shown) { status = "Live view dropped. Reconnecting…"; vm.restartLive() }
                        else attempt++
                    }
                }
            }
            mp.play()
            onDispose {
                mp.setEventListener(null)
                mp.stop()
                mp.detachViews()
                mp.release()
            }
        }
    }

    // If a URL just hangs with no picture, move on to the next one.
    LaunchedEffect(ui.liveKey, attempt) {
        delay(7000)
        if (status.startsWith("Connecting") && attempt < candidates.size) attempt++
    }

    ui.diag?.let { DiagDialog(it) { vm.closeDiag() } }

    Column(Modifier.fillMaxSize().padding(if (fullscreen) 0.dp else 12.dp)) {
        Box(
            (if (fullscreen) Modifier.fillMaxWidth().weight(1f)
            else Modifier.fillMaxWidth().aspectRatio(16f / 9f).clip(RoundedCornerShape(12.dp)))
                .background(Color.Black),
            contentAlignment = Alignment.Center,
        ) {
            AndroidView(factory = { layout }, modifier = Modifier.fillMaxSize())
            if (status.isNotEmpty()) Text(status, color = Color.White, fontSize = 13.sp, modifier = Modifier.padding(16.dp))
            IconButton(onClick = { fullscreen = !fullscreen }, modifier = Modifier.align(Alignment.BottomEnd)) {
                Icon(if (fullscreen) Icons.Filled.FullscreenExit else Icons.Filled.Fullscreen, "Fullscreen", tint = Color.White)
            }
        }
        if (!fullscreen) {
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
                OutlinedButton(onClick = { workingUrl = null; vm.restartLive() }, modifier = Modifier.weight(1f)) {
                    Icon(Icons.Filled.Refresh, null); Spacer(Modifier.width(6.dp)); Text("Reload")
                }
            }
            Spacer(Modifier.height(12.dp))
            OutlinedButton(onClick = { vm.diagnose() }, modifier = Modifier.fillMaxWidth()) {
                Icon(Icons.Filled.BugReport, null); Spacer(Modifier.width(6.dp)); Text("Diagnose live view")
            }
            Spacer(Modifier.height(16.dp))
            ui.info?.let { Text("Firmware ${it.firmware} · ${it.cameras} cameras", color = Muted, fontSize = 12.sp) }
            workingUrl?.let { Text("Stream: $it", color = Muted, fontSize = 12.sp) }
        }
    }
}

@Composable
internal fun DiagDialog(text: String, onClose: () -> Unit) {
    val clip = androidx.compose.ui.platform.LocalClipboardManager.current
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text("Live view diagnostics") },
        text = {
            Text(
                text, fontSize = 11.sp, fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace,
                modifier = Modifier.heightIn(max = 480.dp).verticalScroll(rememberScrollState()),
            )
        },
        confirmButton = { TextButton(onClick = { clip.setText(androidx.compose.ui.text.AnnotatedString(text)) }) { Text("Copy") } },
        dismissButton = { TextButton(onClick = onClose) { Text("Close") } },
    )
}
