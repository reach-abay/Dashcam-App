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
internal fun StatusBar(ui: UiState) {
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
internal fun NotConnected(ui: UiState) {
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
