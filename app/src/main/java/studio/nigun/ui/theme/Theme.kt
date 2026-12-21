package studio.nigun.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

/**
 * Current colours. Every property reads Compose snapshot state, so composables and Canvas draws
 * that use them are invalidated when the theme switches: the change is instant and needs no
 * activity restart.
 */
object C {
    var colors: ThemeColors by mutableStateOf(Palette.DARK)
    val isDark: Boolean get() = colors.dark

    val bg get() = Color(colors.bg)
    val surface get() = Color(colors.surface)
    val surface2 get() = Color(colors.surface2)
    val surface3 get() = Color(colors.surface3)
    val outline get() = Color(colors.outline)
    val grid get() = Color(colors.grid)
    val gridStrong get() = Color(colors.gridStrong)
    val text get() = Color(colors.text)
    val text2 get() = Color(colors.text2)
    val text3 get() = Color(colors.text3)
    val brass get() = Color(colors.brass)
    val onBrass get() = Color(colors.onBrass)
    val copper get() = Color(colors.copper)
    val sage get() = Color(colors.sage)
    val record get() = Color(colors.record)
    val onRecord get() = Color(colors.onRecord)
    val warn get() = Color(colors.warn)
    /** text and glyphs on a sage (go / on) fill: dark ink on the light dark-theme sage, ivory on the deep light-theme sage */
    val onSage get() = if (colors.dark) Color(colors.bg) else Color(colors.onRecord)
    val onTrack get() = Color(colors.onTrack)
    val track: List<Color> get() = colors.track.map { Color(it) }
    fun trackColor(i: Int) = Color(colors.track[Math.floorMod(i, colors.track.size)])
    val keyWhite get() = Color(colors.keyWhite)
    val keyBlack get() = Color(colors.keyBlack)
    val keyLabel get() = Color(colors.keyLabel)
    val shadow get() = Color(colors.shadow)
    val glow get() = Color(colors.glow)
    val rim get() = Color(colors.rim)
    val rimLow get() = Color(colors.rimLow)
    /** LCD and meter wells stay dark in both themes, like hardware displays. */
    val lcdText get() = Color(Palette.LCD_TEXT)
    val lcdText2 get() = Color(Palette.LCD_TEXT_2)
    val lcdRecord get() = Color(Palette.DARK.record)

    /** Raised panel: slightly lighter at the top, like a brushed panel under a soft key light. */
    val panel get() = Brush.verticalGradient(listOf(Color(colors.panelTop), Color(colors.panelBottom)))
    val panelPressed get() = Brush.verticalGradient(listOf(Color(colors.panelPressedTop), Color(colors.panelPressedBottom)))
    val well get() = Brush.verticalGradient(listOf(Color(colors.wellTop), Color(colors.wellBottom)))
    val wellColor get() = Color(colors.wellTop)
    val highlight get() = Color(colors.rim)
    val knobTop get() = if (colors.dark) Color(0xFF383C43) else Color(0xFFFFFDF9)
    val knobBottom get() = if (colors.dark) Color(0xFF1A1C20) else Color(0xFFD9CEBB)
}

enum class ThemeMode { DARK, LIGHT, SYSTEM }

/** Numbers use tabular figures so counters never jitter. */
/** Numbers with units ("-15.0 dB", "192 (4.0 ms)") always read left to right, also inside Hebrew text. */
val NumberStyle = TextStyle(fontFamily = FontFamily.SansSerif, fontFeatureSettings = "tnum", fontWeight = FontWeight.Medium, textDirection = androidx.compose.ui.text.style.TextDirection.Ltr)
val LcdStyle = TextStyle(textDirection = androidx.compose.ui.text.style.TextDirection.Ltr, fontFamily = FontFamily.Monospace, fontFeatureSettings = "tnum", fontWeight = FontWeight.SemiBold, fontSize = 18.sp)

@Composable
fun NigunTheme(dark: Boolean = true, content: @Composable () -> Unit) {
    val pal = if (dark) Palette.DARK else Palette.LIGHT
    if (C.colors !== pal) C.colors = pal
    val scheme = if (dark) darkColorScheme(
        primary = C.brass, onPrimary = C.onBrass, secondary = C.sage, onSecondary = C.bg,
        tertiary = C.copper, background = C.bg, onBackground = C.text, surface = C.surface, onSurface = C.text,
        surfaceVariant = C.surface2, onSurfaceVariant = C.text2, outline = C.outline, error = C.record, onError = C.onRecord,
        surfaceContainer = C.surface, surfaceContainerHigh = C.surface2, surfaceContainerHighest = C.surface3,
        surfaceContainerLow = C.surface, surfaceContainerLowest = C.bg,
    ) else lightColorScheme(
        primary = C.brass, onPrimary = C.onBrass, secondary = C.sage, onSecondary = C.surface,
        tertiary = C.copper, background = C.bg, onBackground = C.text, surface = C.surface, onSurface = C.text,
        surfaceVariant = C.surface2, onSurfaceVariant = C.text2, outline = C.outline, error = C.record, onError = C.onRecord,
        surfaceContainer = C.surface, surfaceContainerHigh = C.surface2, surfaceContainerHighest = C.surface3,
        surfaceContainerLow = C.surface, surfaceContainerLowest = C.bg,
    )
    MaterialTheme(colorScheme = scheme, typography = studioTypography(), content = content)
}

fun studioTypography(): Typography {
    val base = Typography()
    val sans = AppFonts.body
    val display = AppFonts.display
    return Typography(
        displaySmall = base.displaySmall.copy(fontFamily = display, fontWeight = FontWeight.SemiBold, fontSize = 34.sp, letterSpacing = (-0.5).sp),
        headlineMedium = base.headlineMedium.copy(fontFamily = display, fontWeight = FontWeight.SemiBold, fontSize = 26.sp, letterSpacing = (-0.3).sp),
        headlineSmall = base.headlineSmall.copy(fontFamily = display, fontWeight = FontWeight.SemiBold, fontSize = 22.sp),
        titleLarge = base.titleLarge.copy(fontFamily = display, fontWeight = FontWeight.SemiBold, fontSize = 22.sp, letterSpacing = 0.sp),
        titleMedium = base.titleMedium.copy(fontFamily = sans, fontWeight = FontWeight.SemiBold, fontSize = 17.sp),
        titleSmall = base.titleSmall.copy(fontFamily = sans, fontWeight = FontWeight.SemiBold, fontSize = 14.sp),
        bodyLarge = base.bodyLarge.copy(fontFamily = sans, fontSize = 16.sp),
        bodyMedium = base.bodyMedium.copy(fontFamily = sans, fontSize = 14.sp),
        bodySmall = base.bodySmall.copy(fontFamily = sans, fontSize = 12.sp),
        labelLarge = base.labelLarge.copy(fontFamily = sans, fontWeight = FontWeight.SemiBold, fontSize = 14.sp),
        labelMedium = base.labelMedium.copy(fontFamily = sans, fontWeight = FontWeight.Medium, fontSize = 12.sp),
        labelSmall = base.labelSmall.copy(fontFamily = sans, fontWeight = FontWeight.Medium, fontSize = 11.sp),
    )
}

/** Font families; see Fonts.kt (bundled OFL fonts when present, system sans otherwise). */
object AppFonts {
    var display: FontFamily = FontFamily.SansSerif
    var body: FontFamily = FontFamily.SansSerif
}

@Suppress("unused") private val keep = Color.Transparent

/**
 * Live, frame-driven displays (meters, playhead, visualisers) poll every display frame while this
 * is true. UI tests switch it off so the test clock can idle; the app never changes it.
 */
object LiveUi {
    @Volatile var enabled = true
}
