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


// ---------------------------------------------------------------- Clips timeline

/** What to play / save from a clip, respecting the front/rear choice. */
internal fun pick(c: Clip, rear: Boolean): CamFile? = if (rear) c.rear ?: c.front else c.front ?: c.rear

@Composable
internal fun ClipsScreen(vm: AppViewModel, ui: UiState) {
    val downloads by vm.downloader.items.collectAsStateWithLifecycle()
    val days = remember(ui.clips, ui.clipSec) { buildTimeline(ui.clips, ui.clipSec) }
    var expanded by remember { mutableStateOf(setOf<String>()) }
    var rearView by remember { mutableStateOf(false) }
    var saveBoth by remember { mutableStateOf(true) }
    var playing by remember { mutableStateOf<Pair<String, List<CamFile>>?>(null) }

    LaunchedEffect(Unit) { vm.loadClips() }

    fun saveTrip(t: Trip) = t.clips.forEach { c ->
        if (saveBoth) { c.front?.let(vm.downloader::enqueue); c.rear?.let(vm.downloader::enqueue) }
        else pick(c, rearView)?.let(vm.downloader::enqueue)
    }

    Column(Modifier.fillMaxSize()) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically,
        ) {
            ui.folders.forEach { f ->
                FilterChip(selected = ui.folder == f, onClick = { vm.loadClips(f) }, label = { Text(vm.folderLabel(f)) })
            }
            Spacer(Modifier.weight(1f))
            IconButton(onClick = { vm.loadClips() }) { Icon(Icons.Filled.Refresh, "Refresh", tint = Color.White) }
        }
        Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            SingleChoiceSegmentedButtonRow(Modifier.weight(1f)) {
                listOf("Front", "Rear").forEachIndexed { i, label ->
                    SegmentedButton(
                        selected = rearView == (i == 1), onClick = { rearView = i == 1 },
                        shape = SegmentedButtonDefaults.itemShape(i, 2),
                    ) { Text("Watch $label", fontSize = 12.sp) }
                }
            }
            Spacer(Modifier.width(8.dp))
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Switch(checked = saveBoth, onCheckedChange = { saveBoth = it })
                Text("Save both", color = Muted, fontSize = 10.sp)
            }
        }

        DownloadBar(downloads, onClear = { vm.downloader.clearFinished() })
        if (ui.loadingClips) LinearProgressIndicator(Modifier.fillMaxWidth(), color = Accent)

        LazyColumn(contentPadding = PaddingValues(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (!ui.loadingClips && days.isEmpty()) item {
                Text("No clips in ${vm.folderLabel(ui.folder)}.", color = Muted, modifier = Modifier.padding(24.dp))
            }
            days.forEach { day ->
                item(key = "day-${day.dayStart}") { DayHeader(day) }
                day.trips.forEach { trip ->
                    item(key = trip.key) {
                        TripCard(
                            trip = trip,
                            open = trip.key in expanded,
                            downloads = downloads,
                            onToggle = { expanded = if (trip.key in expanded) expanded - trip.key else expanded + trip.key },
                            onWatch = {
                                val list = trip.clips.mapNotNull { pick(it, rearView) }
                                playing = "${hmFmt.format(Date(trip.start * 1000))} trip" to list
                            },
                            onSave = { saveTrip(trip) },
                        )
                    }
                    if (trip.key in expanded) {
                        items(trip.clips.reversed(), key = { "${trip.key}-${it.time}-${it.front?.path ?: it.rear?.path}" }) { clip ->
                            ClipRow(
                                clip = clip, downloads = downloads,
                                onPlay = { f -> playing = f.name to listOf(f) },
                                onSave = {
                                    if (saveBoth) { clip.front?.let(vm.downloader::enqueue); clip.rear?.let(vm.downloader::enqueue) }
                                    else pick(clip, rearView)?.let(vm.downloader::enqueue)
                                },
                            )
                        }
                    }
                }
            }
        }
    }

    playing?.let { (title, files) -> ClipPlayer(title, files, vm) { playing = null } }
}
