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
internal fun TripCard(
    trip: Trip, open: Boolean, downloads: Map<String, DlItem>,
    onToggle: () -> Unit, onWatch: () -> Unit, onSave: () -> Unit,
) {
    val files = trip.clips.flatMap { listOfNotNull(it.front, it.rear) }
    val states = files.mapNotNull { downloads[it.path]?.state }
    val saved = states.count { it == DlState.DONE }
    val badge = when {
        states.isEmpty() -> null
        saved == files.size -> "Saved"
        states.any { it == DlState.FAILED } -> "Some failed"
        else -> "Saving $saved/${files.size}"
    }
    // Timeline style: a rail on the left, the trip as a card on the right.
    Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min)) {
        Column(Modifier.width(54.dp).fillMaxHeight(), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(hmFmt.format(Date(trip.start * 1000)).substringBefore(' '), color = Color.White, fontWeight = FontWeight.Bold, fontSize = 14.sp)
            Text(hmFmt.format(Date(trip.start * 1000)).substringAfter(' '), color = Muted, fontSize = 10.sp)
            Spacer(Modifier.height(4.dp))
            Box(Modifier.width(2.dp).weight(1f).background(Line))
        }
        Card(
            Modifier.weight(1f).padding(bottom = 10.dp).clickable { onToggle() },
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.cardColors(containerColor = if (open) CardHi else Card),
        ) {
            Column(Modifier.padding(14.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            "${hmFmt.format(Date(trip.start * 1000))} → ${hmFmt.format(Date(trip.end * 1000))}",
                            color = Color.White, style = MaterialTheme.typography.titleMedium,
                        )
                        Spacer(Modifier.height(6.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Pill(fmtDuration(trip.durationSec), Accent, AccentDim)
                            Pill("${trip.clips.size} clips")
                            Pill(fmtSize(trip.totalKb))
                            if (!trip.hasRear) Pill("front only")
                        }
                    }
                    Icon(if (open) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore, null, tint = Muted)
                }
                badge?.let {
                    Spacer(Modifier.height(8.dp))
                    Text(it, color = if (it == "Saved") Accent else if (it == "Some failed") Rec else Muted, fontSize = 12.sp)
                }
                Spacer(Modifier.height(12.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = onWatch, contentPadding = PaddingValues(horizontal = 16.dp)) {
                        Icon(Icons.Filled.PlayArrow, null, Modifier.size(18.dp)); Spacer(Modifier.width(4.dp)); Text("Watch")
                    }
                    OutlinedButton(onClick = onSave, enabled = badge != "Saved", contentPadding = PaddingValues(horizontal = 16.dp)) {
                        Icon(Icons.Filled.Download, null, Modifier.size(18.dp)); Spacer(Modifier.width(4.dp)); Text("Save trip")
                    }
                }
            }
        }
    }
}

@Composable
internal fun Pill(text: String, fg: Color = Muted, bg: Color = Line) {
    Text(
        text, color = fg, fontSize = 11.sp, fontWeight = FontWeight.Medium,
        modifier = Modifier.clip(RoundedCornerShape(50)).background(bg).padding(horizontal = 8.dp, vertical = 3.dp),
    )
}
