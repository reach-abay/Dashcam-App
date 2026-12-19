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


@Composable
internal fun ClipRow(clip: Clip, downloads: Map<String, DlItem>, onPlay: (CamFile) -> Unit, onSave: () -> Unit) {
    val states = listOfNotNull(clip.front, clip.rear).mapNotNull { downloads[it.path]?.state }
    val badge = when {
        states.isEmpty() -> null
        states.all { it == DlState.DONE } -> "Saved"
        states.any { it == DlState.FAILED } -> "Failed"
        else -> "Saving…"
    }
    Row(
        Modifier.fillMaxWidth().padding(start = 16.dp).clip(RoundedCornerShape(8.dp)).background(Color(0xFF11161D))
            .padding(horizontal = 10.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(hmsFmt.format(Date(clip.time * 1000)), color = Color.White, fontSize = 14.sp)
            Text(fmtSize(clip.totalKb) + (badge?.let { " · $it" } ?: ""), color = Muted, fontSize = 11.sp)
        }
        clip.front?.let { f -> TextButton(onClick = { onPlay(f) }) { Text("Front") } }
        clip.rear?.let { r -> TextButton(onClick = { onPlay(r) }) { Text("Rear") } }
        IconButton(onClick = onSave) { Icon(Icons.Filled.Download, "Save", tint = Muted) }
    }
}
