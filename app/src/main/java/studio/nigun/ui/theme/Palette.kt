package studio.nigun.ui.theme

/**
 * Colour sets as ARGB longs, free of Compose types so ContrastTest can measure every
 * text/background pair against WCAG 2.1 in both themes.
 *
 * Dark: warm graphite studio with brass, copper and sage. Light: ivory and walnut — a daylight
 * studio, designed on its own (deeper accents for contrast on paper), not an inversion. Both keep
 * the LCD and meters as dark inset displays, like hardware.
 */
class ThemeColors(
    val dark: Boolean,
    val bg: Long, val surface: Long, val surface2: Long, val surface3: Long,
    val outline: Long, val grid: Long, val gridStrong: Long,
    val text: Long, val text2: Long, val text3: Long,
    val brass: Long, val onBrass: Long, val copper: Long, val sage: Long, val record: Long, val onRecord: Long, val warn: Long,
    val track: LongArray,
    /** text drawn on a track-coloured clip header */
    val onTrack: Long,
    val panelTop: Long, val panelBottom: Long, val panelPressedTop: Long, val panelPressedBottom: Long,
    val wellTop: Long, val wellBottom: Long,
    val rim: Long, val rimLow: Long,
    val keyWhite: Long, val keyBlack: Long, val keyLabel: Long,
    val shadow: Long, val glow: Long,
)

object Palette {
    val DARK = ThemeColors(
        dark = true,
        bg = 0xFF0E0F11, surface = 0xFF16181B, surface2 = 0xFF1D2024, surface3 = 0xFF262A2F,
        outline = 0xFF3A4048, grid = 0xFF22262B, gridStrong = 0xFF30353C,
        text = 0xFFEDE8E0, text2 = 0xFFB3ADA3, text3 = 0xFF8E8880,
        brass = 0xFFE8A33D, onBrass = 0xFF1A1206, copper = 0xFFD9824B, sage = 0xFF6FC98F,
        record = 0xFFFF5F52, onRecord = 0xFF1C0705, warn = 0xFFE8C547,
        track = longArrayOf(0xFFE8A33D, 0xFFD9824B, 0xFF7FB685, 0xFF4FB3A9, 0xFFCDB37A, 0xFFD97C8A, 0xFFA3B545, 0xFFC7684F),
        onTrack = 0xFF0E0F11,
        panelTop = 0xFF22252A, panelBottom = 0xFF17191C, panelPressedTop = 0xFF141619, panelPressedBottom = 0xFF1C1F23,
        wellTop = 0xFF0A0B0D, wellBottom = 0xFF121417,
        rim = 0x26FFFFFF, rimLow = 0x08FFFFFF,
        keyWhite = 0xFFEDE8E0, keyBlack = 0xFF15171A, keyLabel = 0xFF4A453F,
        shadow = 0x99000000, glow = 0x55E8A33D,
    )
    val LIGHT = ThemeColors(
        dark = false,
        bg = 0xFFF3EEE5, surface = 0xFFFBF8F2, surface2 = 0xFFEFE8DC, surface3 = 0xFFE4DBCB,
        outline = 0xFFB9AD99, grid = 0xFFE6DDCF, gridStrong = 0xFFD2C6B2,
        text = 0xFF1C1814, text2 = 0xFF574E43, text3 = 0xFF6B6154,
        brass = 0xFF874D04, onBrass = 0xFFFFFBF3, copper = 0xFF9C4317, sage = 0xFF256B42,
        record = 0xFFB3261C, onRecord = 0xFFFFFBF3, warn = 0xFF7A5C00,
        track = longArrayOf(0xFF9A5C0A, 0xFFA9521F, 0xFF3D7845, 0xFF1D7A72, 0xFF7C6826, 0xFFB0435A, 0xFF586C10, 0xFFA2452C),
        onTrack = 0xFFFFFBF3,
        panelTop = 0xFFFFFDF9, panelBottom = 0xFFF1EADF, panelPressedTop = 0xFFE9E1D3, panelPressedBottom = 0xFFF4EEE4,
        wellTop = 0xFF15171A, wellBottom = 0xFF1F2226,
        rim = 0x14000000, rimLow = 0x08000000,
        keyWhite = 0xFFFFFDF8, keyBlack = 0xFF231F1B, keyLabel = 0xFF6B6154,
        shadow = 0x33302010, glow = 0x44874D04,
    )

    // Back-compatible names (dark theme) used by older tests.
    val BG = DARK.bg; val SURFACE = DARK.surface; val SURFACE_2 = DARK.surface2; val SURFACE_3 = DARK.surface3
    val OUTLINE = DARK.outline; val GRID = DARK.grid; val GRID_STRONG = DARK.gridStrong
    val TEXT = DARK.text; val TEXT_2 = DARK.text2; val TEXT_3 = DARK.text3
    val BRASS = DARK.brass; val ON_BRASS = DARK.onBrass; val COPPER = DARK.copper; val SAGE = DARK.sage
    val RECORD = DARK.record; val ON_RECORD = DARK.onRecord; val WARN = DARK.warn
    val TRACK = DARK.track
    /** LCD (always a dark inset display) */
    const val LCD_TEXT = 0xFFE8A33D
    const val LCD_TEXT_2 = 0xFFB3ADA3

    fun luminance(argb: Long): Double {
        fun ch(shift: Int): Double {
            val c = ((argb shr shift) and 0xFF) / 255.0
            return if (c <= 0.03928) c / 12.92 else Math.pow((c + 0.055) / 1.055, 2.4)
        }
        return 0.2126 * ch(16) + 0.7152 * ch(8) + 0.0722 * ch(0)
    }

    fun contrast(a: Long, b: Long): Double {
        val la = luminance(a); val lb = luminance(b)
        return (maxOf(la, lb) + 0.05) / (minOf(la, lb) + 0.05)
    }

    /** Alpha-composites `fg` (with alpha) over an opaque `bg`. */
    fun over(fg: Long, bg: Long): Long {
        val a = ((fg shr 24) and 0xFF) / 255.0
        fun mix(s: Int) = (((fg shr s) and 0xFF) * a + ((bg shr s) and 0xFF) * (1 - a)).toLong().coerceIn(0, 255)
        return (0xFFL shl 24) or (mix(16) shl 16) or (mix(8) shl 8) or mix(0)
    }
}
