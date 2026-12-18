package studio.nigun

import org.junit.Assert.assertTrue
import org.junit.Test
import studio.nigun.ui.theme.Palette

/** Measured WCAG 2.1 contrast for every text/background pair the UI uses. */
class ContrastTest {
    private fun check(fg: Long, bg: Long, min: Double, what: String) {
        val c = Palette.contrast(fg, bg)
        println(String.format("%-44s %5.2f:1 (min %.1f)", what, c, min))
        assertTrue("$what contrast $c < $min", c >= min)
    }

    @Test fun textContrast() {
        for ((bgName, bg) in listOf("BG" to Palette.BG, "SURFACE" to Palette.SURFACE, "SURFACE_2" to Palette.SURFACE_2, "SURFACE_3" to Palette.SURFACE_3)) {
            check(Palette.TEXT, bg, 7.0, "TEXT on $bgName")
            check(Palette.TEXT_2, bg, 4.5, "TEXT_2 on $bgName")
            check(Palette.BRASS, bg, 4.5, "BRASS text on $bgName")
            check(Palette.SAGE, bg, 4.5, "SAGE text on $bgName")
            check(Palette.RECORD, bg, 4.5, "RECORD text on $bgName")
        }
        check(Palette.TEXT_3, Palette.BG, 4.5, "TEXT_3 hint on BG")
        check(Palette.TEXT_3, Palette.SURFACE, 4.5, "TEXT_3 hint on SURFACE")
        check(Palette.ON_BRASS, Palette.BRASS, 4.5, "ON_BRASS on BRASS button")
        check(Palette.ON_RECORD, Palette.RECORD, 4.5, "ON_RECORD on RECORD button")
        for (c in Palette.TRACK) check(Palette.BG, c, 4.5, "dark clip label on track colour ${java.lang.Long.toHexString(c)}")
    }

    @Test fun uiMarksContrast() {
        check(Palette.OUTLINE, Palette.SURFACE, 1.5, "OUTLINE on SURFACE (decorative)")
        for (c in Palette.TRACK) check(c, Palette.SURFACE, 3.0, "track colour mark on SURFACE ${java.lang.Long.toHexString(c)}")
        check(Palette.WARN, Palette.SURFACE, 3.0, "meter yellow")
    }
}

/** The same measurements for both finished themes, dark and light, with each theme's own colours. */
class ThemeContrastTest {
    private fun check(fg: Long, bg: Long, min: Double, what: String) {
        val c = Palette.contrast(fg, bg)
        println(String.format("%-52s %5.2f:1 (min %.1f)", what, c, min))
        assertTrue("$what contrast $c < $min", c >= min)
    }

    @Test fun bothThemes() {
        for (t in listOf(Palette.DARK, Palette.LIGHT)) {
            val n = if (t.dark) "dark" else "light"
            for ((bgName, bg) in listOf("bg" to t.bg, "surface" to t.surface, "surface2" to t.surface2, "surface3" to t.surface3,
                    "panelTop" to t.panelTop, "panelBottom" to t.panelBottom)) {
                check(t.text, bg, 7.0, "$n text on $bgName")
                check(t.text2, bg, 4.5, "$n text2 on $bgName")
                check(t.brass, bg, 4.5, "$n brass text on $bgName")
                check(t.sage, bg, 4.5, "$n sage text on $bgName")
                check(t.record, bg, 4.5, "$n record text on $bgName")
            }
            check(t.text3, t.bg, 4.5, "$n text3 hint on bg")
            check(t.onBrass, t.brass, 4.5, "$n onBrass on brass button")
            check(t.onRecord, t.record, 4.5, "$n onRecord on record button")
            for (c in t.track) check(t.onTrack, c, 4.5, "$n clip label on track ${java.lang.Long.toHexString(c)}")
            for (c in t.track) check(c, t.surface, 3.0, "$n track mark on surface ${java.lang.Long.toHexString(c)}")
            check(t.warn, t.surface, 3.0, "$n warn on surface")
            // LCD inset is dark in both themes
            check(Palette.LCD_TEXT, t.wellTop, 4.5, "$n LCD text on well")
            check(Palette.LCD_TEXT_2, t.wellTop, 4.5, "$n LCD secondary on well")
        }
    }
}
