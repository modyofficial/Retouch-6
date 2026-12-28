package com.mix.retouch.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.text.font.*
import androidx.compose.ui.unit.dp
import com.mix.retouch.R
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.hazeChild

val Bg = Color(0xFF000003)
val Accent = Color(0xFF6F86FF)
val Ink = Color(0xFFEEF0FF)
val Muted = Color(0xFF9AA1BC)
val Inter = FontFamily(Font(R.font.inter_regular), Font(R.font.inter_medium, FontWeight.Medium), Font(R.font.inter_semibold, FontWeight.SemiBold))
val Display = FontFamily(Font(R.font.inter_display, FontWeight.Medium))

fun Modifier.glass(haze: HazeState, shape: Shape) = clip(shape)
    .hazeChild(state = haze, shape = shape)
    .background(Color.White.copy(alpha = .08f))
    .border(1.dp, Color.White.copy(alpha = .14f), shape)

@Composable
fun RetouchTheme(content: @Composable () -> Unit) {
    val t = Typography()
    MaterialTheme(
        colorScheme = darkColorScheme(primary = Accent, background = Bg),
        typography = t.copy(bodyLarge = t.bodyLarge.copy(fontFamily = Inter))
    ) { CompositionLocalProvider(LocalContentColor provides Ink, content = content) }
}
