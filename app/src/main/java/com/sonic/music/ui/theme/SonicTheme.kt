package com.sonic.music.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

val SonicRed = Color(0xFFE51B23)

data class SonicPalette(
    val bg: Color,
    val panel: Color,
    val raised: Color,
    val text: Color,
    val muted: Color,
    val accent: Color,
    val line: Color
)

val DarkPalette = SonicPalette(
    bg = Color(0xFF111318),
    panel = Color(0xFF1B1E25),
    raised = Color(0xFF252A33),
    text = Color(0xFFF7F7F8),
    muted = Color(0xFFAEB3BD),
    accent = SonicRed,
    line = Color(0xFF343943)
)

val LightPalette = SonicPalette(
    bg = Color(0xFFF5F6F8),
    panel = Color(0xFFFFFFFF),
    raised = Color(0xFFEBEDF1),
    text = Color(0xFF17191E),
    muted = Color(0xFF6D737D),
    accent = SonicRed,
    line = Color(0xFFDDE0E6)
)

@Composable
fun SonicMusicTheme(
    darkTheme: Boolean,
    content: @Composable (SonicPalette) -> Unit
) {
    val palette = if (darkTheme) DarkPalette else LightPalette
    val colorScheme = if (darkTheme) {
        darkColorScheme(
            primary = palette.accent,
            onPrimary = Color.White,
            background = palette.bg,
            onBackground = palette.text,
            surface = palette.panel,
            onSurface = palette.text,
            surfaceVariant = palette.raised,
            onSurfaceVariant = palette.muted,
            outline = palette.line
        )
    } else {
        lightColorScheme(
            primary = palette.accent,
            onPrimary = Color.White,
            background = palette.bg,
            onBackground = palette.text,
            surface = palette.panel,
            onSurface = palette.text,
            surfaceVariant = palette.raised,
            onSurfaceVariant = palette.muted,
            outline = palette.line
        )
    }

    MaterialTheme(colorScheme = colorScheme) {
        content(palette)
    }
}
