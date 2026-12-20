package com.sonic.music.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

// The Sonic Music brand, taken from the logo: electric cyan and aqua on deep midnight navy.
val SonicCyan = Color(0xFF00D9FF)
val SonicBlue = Color(0xFF168BFF)
val SonicAqua = Color(0xFF42F5FF)
val SonicNavy = Color(0xFF050B1F)
val SonicNavySoft = Color(0xFF09152F)
val SonicSurface = Color(0xFF101E3B)
val SonicSurfaceHigh = Color(0xFF142749)
val SonicInk = Color(0xFFF4FAFF)
val SonicInkSoft = Color(0xFF9AAFC9)
val SonicLine = Color(0xFF203653)

/** The seven colours every screen draws with: one place to change the whole app's look. */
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
    bg = SonicNavy,
    panel = SonicSurface,
    raised = SonicSurfaceHigh,
    text = SonicInk,
    muted = SonicInkSoft,
    accent = SonicCyan,
    line = SonicLine
)

// The light theme keeps the same identity on clean white and very light blue, with a deeper cyan
// so accents stay readable on white.
val LightPalette = SonicPalette(
    bg = Color(0xFFF7FBFF),
    panel = Color(0xFFFFFFFF),
    raised = Color(0xFFE9F3FC),
    text = Color(0xFF0A1730),
    muted = Color(0xFF5B7089),
    accent = Color(0xFF007E9E),
    line = Color(0xFFD3E3F2)
)

@Composable
fun SonicMusicTheme(
    darkTheme: Boolean,
    content: @Composable (SonicPalette) -> Unit
) {
    val palette = if (darkTheme) DarkPalette else LightPalette
    val colorScheme = if (darkTheme) {
        darkColorScheme(
            primary = SonicCyan,
            onPrimary = SonicNavy,
            primaryContainer = SonicSurfaceHigh,
            onPrimaryContainer = SonicAqua,
            secondary = SonicBlue,
            onSecondary = Color.White,
            secondaryContainer = SonicSurface,
            onSecondaryContainer = SonicInk,
            tertiary = SonicAqua,
            onTertiary = SonicNavy,
            background = palette.bg,
            onBackground = palette.text,
            surface = palette.panel,
            onSurface = palette.text,
            surfaceVariant = palette.raised,
            onSurfaceVariant = palette.muted,
            outline = palette.line,
            outlineVariant = palette.line
        )
    } else {
        lightColorScheme(
            primary = palette.accent,
            onPrimary = Color.White,
            primaryContainer = palette.raised,
            onPrimaryContainer = palette.text,
            secondary = Color(0xFF0B6FB8),
            onSecondary = Color.White,
            secondaryContainer = palette.raised,
            onSecondaryContainer = palette.text,
            tertiary = Color(0xFF0092A8),
            onTertiary = Color.White,
            background = palette.bg,
            onBackground = palette.text,
            surface = palette.panel,
            onSurface = palette.text,
            surfaceVariant = palette.raised,
            onSurfaceVariant = palette.muted,
            outline = palette.line,
            outlineVariant = palette.line
        )
    }

    MaterialTheme(colorScheme = colorScheme) {
        content(palette)
    }
}
