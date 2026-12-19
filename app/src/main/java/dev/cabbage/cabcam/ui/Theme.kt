package dev.cabbage.cabcam.ui

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

internal val Bg = Color(0xFF0A0D12)
internal val Card = Color(0xFF141A22)
internal val CardHi = Color(0xFF1B232E)
internal val Line = Color(0xFF232C38)
internal val Accent = Color(0xFF7BD88F)
internal val AccentDim = Color(0xFF2B4A33)
internal val Rec = Color(0xFFE8505B)
internal val Muted = Color(0xFF8B95A1)

@Composable
fun CabCamTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = darkColorScheme(
            primary = Accent, onPrimary = Bg,
            secondaryContainer = AccentDim, onSecondaryContainer = Accent,
            background = Bg, onBackground = Color.White,
            surface = Card, onSurface = Color.White, surfaceVariant = CardHi,
            outline = Line, outlineVariant = Line,
        ),
        shapes = Shapes(
            small = RoundedCornerShape(10.dp),
            medium = RoundedCornerShape(16.dp),
            large = RoundedCornerShape(22.dp),
        ),
        typography = Typography(
            titleLarge = TextStyle(fontSize = 22.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.3).sp),
            titleMedium = TextStyle(fontSize = 16.sp, fontWeight = FontWeight.SemiBold),
            labelLarge = TextStyle(fontSize = 14.sp, fontWeight = FontWeight.SemiBold),
        ),
        content = content,
    )
}
