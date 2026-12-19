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
internal fun DownloadBar(downloads: Map<String, DlItem>, onClear: () -> Unit) {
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
