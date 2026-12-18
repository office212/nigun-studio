package studio.nigun.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

object C {
    val bg = Color(Palette.BG)
    val surface = Color(Palette.SURFACE)
    val surface2 = Color(Palette.SURFACE_2)
    val surface3 = Color(Palette.SURFACE_3)
    val outline = Color(Palette.OUTLINE)
    val grid = Color(Palette.GRID)
    val gridStrong = Color(Palette.GRID_STRONG)
    val text = Color(Palette.TEXT)
    val text2 = Color(Palette.TEXT_2)
    val text3 = Color(Palette.TEXT_3)
    val brass = Color(Palette.BRASS)
    val onBrass = Color(Palette.ON_BRASS)
    val copper = Color(Palette.COPPER)
    val sage = Color(Palette.SAGE)
    val record = Color(Palette.RECORD)
    val onRecord = Color(Palette.ON_RECORD)
    val warn = Color(Palette.WARN)
    val track = Palette.TRACK.map { Color(it) }
    fun trackColor(i: Int) = track[Math.floorMod(i, track.size)]

    /** Raised panel: slightly lighter at the top, like a brushed panel under a soft key light. */
    val panel = Brush.verticalGradient(listOf(Color(0xFF1F2226), Color(0xFF17191C)))
    val panelPressed = Brush.verticalGradient(listOf(Color(0xFF15171A), Color(0xFF1C1F23)))
    val well = Brush.verticalGradient(listOf(Color(0xFF0B0C0E), Color(0xFF121417)))
    val highlight = Color(0x14FFFFFF)
}

/** Numbers use tabular figures so counters never jitter. */
val NumberStyle = TextStyle(fontFamily = FontFamily.SansSerif, fontFeatureSettings = "tnum", fontWeight = FontWeight.Medium)
val LcdStyle = TextStyle(fontFamily = FontFamily.Monospace, fontFeatureSettings = "tnum", fontWeight = FontWeight.SemiBold, fontSize = 18.sp)

@Composable
fun NigunTheme(content: @Composable () -> Unit) {
    val scheme = darkColorScheme(
        primary = C.brass, onPrimary = C.onBrass, secondary = C.sage, onSecondary = C.bg,
        tertiary = C.copper, background = C.bg, onBackground = C.text, surface = C.surface, onSurface = C.text,
        surfaceVariant = C.surface2, onSurfaceVariant = C.text2, outline = C.outline, error = C.record, onError = C.onRecord,
        surfaceContainer = C.surface, surfaceContainerHigh = C.surface2, surfaceContainerHighest = C.surface3,
        surfaceContainerLow = C.surface, surfaceContainerLowest = C.bg,
    )
    val base = Typography()
    val sans = FontFamily.SansSerif
    val type = Typography(
        titleLarge = base.titleLarge.copy(fontFamily = sans, fontWeight = FontWeight.SemiBold, fontSize = 22.sp, letterSpacing = 0.sp),
        titleMedium = base.titleMedium.copy(fontFamily = sans, fontWeight = FontWeight.SemiBold, fontSize = 17.sp),
        titleSmall = base.titleSmall.copy(fontFamily = sans, fontWeight = FontWeight.SemiBold, fontSize = 14.sp),
        bodyLarge = base.bodyLarge.copy(fontFamily = sans, fontSize = 16.sp),
        bodyMedium = base.bodyMedium.copy(fontFamily = sans, fontSize = 14.sp),
        bodySmall = base.bodySmall.copy(fontFamily = sans, fontSize = 12.sp),
        labelLarge = base.labelLarge.copy(fontFamily = sans, fontWeight = FontWeight.SemiBold, fontSize = 14.sp),
        labelMedium = base.labelMedium.copy(fontFamily = sans, fontWeight = FontWeight.Medium, fontSize = 12.sp),
        labelSmall = base.labelSmall.copy(fontFamily = sans, fontWeight = FontWeight.Medium, fontSize = 11.sp),
    )
    MaterialTheme(colorScheme = scheme, typography = type, content = content)
}
