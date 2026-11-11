package app.notesphere.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import app.notesphere.data.ThemeMode

/**
 * Visual identity (chosen in design/DESIGN_COMPARISON.md): DARK = "Spatial Galaxy" (deep indigo field, luminous links, glow on
 * selection only) and LIGHT = "Paper Universe" (warm paper, soft shadows, serif titles). Precision Studio contributes the
 * grid options and monospace metadata. Note colours carry a glyph/shape cue as well, so colour is never the only signal.
 */
class NsColors(
    val dark: Boolean,
    val bg: Color, val bgTop: Color, val grid: Color, val gridStrong: Color,
    val surface: Color, val surfaceHigh: Color, val outline: Color,
    val text: Color, val textMuted: Color, val accent: Color, val onAccent: Color, val danger: Color,
    val link: Color, val linkDim: Color, val noteFill: List<Color>, val noteStroke: List<Color>, val noteInk: Color, val noteInkMuted: Color,
    val codeFill: Color, val codeInk: Color, val shadow: Color, val ok: Color, val warn: Color,
) {
    companion object {
        val colorNames = listOf("Plain", "Blue", "Teal", "Green", "Yellow", "Orange", "Pink", "Purple")
        val Dark = NsColors(
            true, Color(0xFF080A1E), Color(0xFF141B4D), Color(0x22FFFFFF), Color(0x40FFFFFF),
            Color(0xFF12163C), Color(0xFF1B2152), Color(0xFF39449F),
            Color(0xFFECEEFF), Color(0xFF959BD6), Color(0xFF8FA3FF), Color(0xFF0A1030), Color(0xFFFF6B7A),
            Color(0xFF6F93FF), Color(0xFF3A4580),
            listOf(Color(0xFF141939), Color(0xFF14264F), Color(0xFF0E3A3F), Color(0xFF173B2A), Color(0xFF433B14), Color(0xFF47281A), Color(0xFF4A1B3A), Color(0xFF30205A)),
            listOf(Color(0xFF5B6CFF), Color(0xFF5B9BFF), Color(0xFF34D6C3), Color(0xFF52D68A), Color(0xFFFFC857), Color(0xFFFF8A4C), Color(0xFFFF6FB1), Color(0xFFA78BFA)),
            Color(0xFFF1F3FF), Color(0xFFA6ACE0), Color(0xFF070918), Color(0xFFB7F0C4), Color(0x00000000), Color(0xFF52D68A), Color(0xFFFFC857),
        )
        val Light = NsColors(
            false, Color(0xFFF4EDE0), Color(0xFFF9F4E9), Color(0x33A08A62), Color(0x55A08A62),
            Color(0xFFFFFBF2), Color(0xFFFFF4DC), Color(0xFFD8C6A0),
            Color(0xFF3B2F22), Color(0xFF7A6850), Color(0xFFB4551D), Color(0xFFFFFFFF), Color(0xFFB3261E),
            Color(0xFF8A6D4B), Color(0xFFCDBB98),
            listOf(Color(0xFFFFFAF0), Color(0xFFE3EEFB), Color(0xFFDDF1EC), Color(0xFFE6F2D8), Color(0xFFFFF0B8), Color(0xFFFFE4CC), Color(0xFFFCE0E6), Color(0xFFEBE2FA)),
            listOf(Color(0xFFD8C6A0), Color(0xFF7FA8DE), Color(0xFF63B8A6), Color(0xFF8DBF63), Color(0xFFD9B23A), Color(0xFFE08A4A), Color(0xFFD9718F), Color(0xFF9B83D6)),
            Color(0xFF3B2F22), Color(0xFF8C7959), Color(0xFF2B2A33), Color(0xFFE9E6F5), Color(0x556B4F2A), Color(0xFF2E7D4F), Color(0xFFB4700F),
        )
    }
    fun fill(i: Int) = noteFill[i.mod(noteFill.size)]
    fun stroke(i: Int) = noteStroke[i.mod(noteStroke.size)]
}

val LocalNs = staticCompositionLocalOf { NsColors.Dark }

object NsFonts {
    val title = FontFamily.Serif
    val body = FontFamily.SansSerif
    val mono = FontFamily.Monospace
}

private fun scheme(c: NsColors) = if (c.dark) darkColorScheme(
    primary = c.accent, onPrimary = c.onAccent, background = c.bg, onBackground = c.text, surface = c.surface, onSurface = c.text, surfaceVariant = c.surfaceHigh,
    onSurfaceVariant = c.textMuted, outline = c.outline, error = c.danger, surfaceContainer = c.surface, surfaceContainerHigh = c.surfaceHigh, surfaceContainerHighest = c.surfaceHigh,
) else lightColorScheme(
    primary = c.accent, onPrimary = c.onAccent, background = c.bg, onBackground = c.text, surface = c.surface, onSurface = c.text, surfaceVariant = c.surfaceHigh,
    onSurfaceVariant = c.textMuted, outline = c.outline, error = c.danger, surfaceContainer = c.surface, surfaceContainerHigh = c.surfaceHigh, surfaceContainerHighest = c.surfaceHigh,
)

private val type = Typography(
    headlineMedium = TextStyle(fontFamily = FontFamily.Serif, fontWeight = FontWeight.Bold, fontSize = 26.sp),
    titleLarge = TextStyle(fontFamily = FontFamily.Serif, fontWeight = FontWeight.SemiBold, fontSize = 21.sp),
    titleMedium = TextStyle(fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.SemiBold, fontSize = 16.sp),
    bodyLarge = TextStyle(fontFamily = FontFamily.SansSerif, fontSize = 16.sp, lineHeight = 22.sp),
    bodyMedium = TextStyle(fontFamily = FontFamily.SansSerif, fontSize = 14.sp, lineHeight = 20.sp),
    bodySmall = TextStyle(fontFamily = FontFamily.SansSerif, fontSize = 12.sp),
    labelMedium = TextStyle(fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.Medium, fontSize = 12.sp),
    labelSmall = TextStyle(fontFamily = FontFamily.Monospace, fontSize = 10.sp, letterSpacing = 0.3.sp),
)

@Composable
fun NoteSphereTheme(mode: ThemeMode, content: @Composable () -> Unit) {
    val dark = when (mode) { ThemeMode.SYSTEM -> isSystemInDarkTheme(); ThemeMode.DARK -> true; ThemeMode.LIGHT -> false }
    val c = if (dark) NsColors.Dark else NsColors.Light
    CompositionLocalProvider(LocalNs provides c) { MaterialTheme(colorScheme = scheme(c), typography = type, content = content) }
}
