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


/** Day title plus a 24-hour strip showing when the cam was recording. */
@Composable
internal fun DayHeader(day: Day) {
    Column(Modifier.fillMaxWidth().padding(top = 16.dp, bottom = 12.dp)) {
        Row(verticalAlignment = Alignment.Bottom) {
            Text(dayLabel(day.dayStart), color = Color.White, style = MaterialTheme.typography.titleLarge)
            Spacer(Modifier.width(8.dp))
            Text("${day.trips.size} ${if (day.trips.size == 1) "trip" else "trips"} · ${fmtDuration(day.totalSec)} recorded", color = Muted, fontSize = 12.sp)
        }
        Spacer(Modifier.height(8.dp))
        Canvas(Modifier.fillMaxWidth().height(16.dp).clip(RoundedCornerShape(8.dp)).background(Card)) {
            // faint hour ticks
            for (h in 1 until 24) {
                val x = size.width * h / 24f
                drawRect(Line, topLeft = Offset(x, size.height * 0.3f), size = Size(1f, size.height * 0.4f))
            }
            day.trips.forEach { t ->
                val a = ((t.start - day.dayStart) / 86400f).coerceIn(0f, 1f)
                val b = ((t.end - day.dayStart) / 86400f).coerceIn(0f, 1f)
                val w = ((b - a) * size.width).coerceAtLeast(3f)
                drawRect(Accent, topLeft = Offset(a * size.width, 0f), size = Size(w, size.height))
            }
        }
        Row(Modifier.fillMaxWidth()) {
            listOf("12a", "6a", "12p", "6p", "12a").forEachIndexed { i, l ->
                Text(l, color = Muted, fontSize = 10.sp)
                if (i < 4) Spacer(Modifier.weight(1f))
            }
        }
    }
}
