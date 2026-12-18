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
