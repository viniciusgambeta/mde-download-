package com.medaumexemplo.downloader.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

/** The desktop palette (src/renderer/styles.css): zinc neutrals, black primary button. */
@Immutable
data class Palette(
    val bg: Color,
    val surface: Color,
    val surface2: Color,
    val line: Color,
    val lineStrong: Color,
    val text: Color,
    val muted: Color,
    val faint: Color,
    val primaryBg: Color,
    val primaryFg: Color,
    val ok: Color,
    val err: Color,
    val tipBg: Color,
    val tipLine: Color,
)

val LightPalette = Palette(
    bg = Color(0xFFF7F7F8), surface = Color(0xFFFFFFFF), surface2 = Color(0xFFEFEFF1),
    line = Color(0xFFE2E2E6), lineStrong = Color(0xFFC9C9D0), text = Color(0xFF18181B),
    muted = Color(0xFF6B6B76), faint = Color(0xFFA6A6B0), primaryBg = Color(0xFF18181B),
    primaryFg = Color(0xFFFFFFFF), ok = Color(0xFF16A34A), err = Color(0xFFD92D20),
    tipBg = Color(0xFFFFF7E8), tipLine = Color(0xFFFFE2B0),
)

val DarkPalette = Palette(
    bg = Color(0xFF0E0E10), surface = Color(0xFF17171A), surface2 = Color(0xFF222226),
    line = Color(0xFF2A2A2F), lineStrong = Color(0xFF44444C), text = Color(0xFFF4F4F5),
    muted = Color(0xFF9A9AA4), faint = Color(0xFF5D5D68), primaryBg = Color(0xFFF4F4F5),
    primaryFg = Color(0xFF0E0E10), ok = Color(0xFF4ADE80), err = Color(0xFFF97066),
    tipBg = Color(0xFF2A2214), tipLine = Color(0xFF4A3A1C),
)

val LocalPalette = staticCompositionLocalOf { LightPalette }

@Composable
fun MddTheme(content: @Composable () -> Unit) {
    val dark = isSystemInDarkTheme()
    val p = if (dark) DarkPalette else LightPalette
    val scheme = (if (dark) darkColorScheme() else lightColorScheme()).copy(
        primary = p.primaryBg, onPrimary = p.primaryFg, background = p.bg, onBackground = p.text,
        surface = p.surface, onSurface = p.text, onSurfaceVariant = p.muted, outline = p.line,
        surfaceContainerLow = p.surface, surfaceContainerHigh = p.surface, error = p.err,
    )
    MaterialTheme(
        colorScheme = scheme,
        shapes = Shapes(small = RoundedCornerShape(12.dp), medium = RoundedCornerShape(16.dp), large = RoundedCornerShape(18.dp)),
    ) {
        androidx.compose.runtime.CompositionLocalProvider(LocalPalette provides p, content = content)
    }
}
