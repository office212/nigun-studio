package studio.nigun.ui.theme

/**
 * Studio palette as ARGB longs. Kept free of Compose types so ContrastTest can measure every
 * text/background pair against WCAG 2.1 (4.5:1 for text, 3:1 for large text and UI marks).
 * Warm graphite with brass, copper and sage accents - deliberately no purple/blue gradients.
 */
object Palette {
    const val BG = 0xFF0E0F11
    const val SURFACE = 0xFF16181B
    const val SURFACE_2 = 0xFF1D2024
    const val SURFACE_3 = 0xFF262A2F
    const val OUTLINE = 0xFF3A4048
    const val GRID = 0xFF22262B
    const val GRID_STRONG = 0xFF30353C

    const val TEXT = 0xFFEDE8E0
    const val TEXT_2 = 0xFFB3ADA3
    const val TEXT_3 = 0xFF8E8880   // hints only on BG/SURFACE (checked at 4.5:1 there)

    const val BRASS = 0xFFE8A33D
    const val ON_BRASS = 0xFF1A1206
    const val COPPER = 0xFFD9824B
    const val SAGE = 0xFF6FC98F
    const val RECORD = 0xFFFF5F52
    const val ON_RECORD = 0xFF1C0705
    const val WARN = 0xFFE8C547

    val TRACK = longArrayOf(0xFFE8A33D, 0xFFD9824B, 0xFF7FB685, 0xFF4FB3A9, 0xFFCDB37A, 0xFFD97C8A, 0xFFA3B545, 0xFFC7684F)

    /** WCAG relative luminance of an ARGB colour. */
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
}
