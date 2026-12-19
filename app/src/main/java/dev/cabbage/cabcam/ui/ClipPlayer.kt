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


/** Streams clips straight from the cam. A whole trip plays back to back as one playlist. */
@Composable
internal fun ClipPlayer(title: String, files: List<CamFile>, vm: AppViewModel, onClose: () -> Unit) {
    val ctx = LocalContext.current
    var index by remember { mutableIntStateOf(0) }
    val exo = remember(files) {
        ExoPlayer.Builder(ctx).build().apply {
            setMediaItems(files.map { MediaItem.fromUri(it.url) })
            playWhenReady = true
            prepare()
        }
    }
    DisposableEffect(exo) {
        val l = object : Player.Listener {
            override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) { index = exo.currentMediaItemIndex }
        }
        exo.addListener(l)
        onDispose { exo.removeListener(l); exo.release() }
    }
    val current = files.getOrNull(index)
    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Column(Modifier.fillMaxSize().background(Color.Black)) {
            Row(Modifier.fillMaxWidth().padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f).padding(start = 8.dp)) {
                    Text(title, color = Color.White)
                    if (files.size > 1 && current != null) Text(
                        "Clip ${index + 1} of ${files.size} · ${hmsFmt.format(Date(current.createTime * 1000))}",
                        color = Muted, fontSize = 12.sp,
                    )
                }
                current?.let { c -> IconButton(onClick = { vm.downloader.enqueue(c) }) { Icon(Icons.Filled.Download, "Save this clip", tint = Color.White) } }
                IconButton(onClick = onClose) { Icon(Icons.Filled.Close, "Close", tint = Color.White) }
            }
            AndroidView(factory = { c -> PlayerView(c).apply { player = exo } }, modifier = Modifier.fillMaxSize())
        }
    }
}
