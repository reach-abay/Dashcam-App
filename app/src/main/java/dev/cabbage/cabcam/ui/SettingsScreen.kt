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


// ---------------------------------------------------------------- Settings

internal val settingLabels = mapOf(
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
internal val hiddenSettings = setOf("switchcam", "rec")

@kotlin.OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun SettingsScreen(vm: AppViewModel, ui: UiState) {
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
