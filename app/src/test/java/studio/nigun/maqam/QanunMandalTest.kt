package studio.nigun.maqam

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import kotlin.math.abs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import studio.nigun.instruments.Presets
import studio.nigun.model.ScaleType
import studio.nigun.model.TuningSchool
import studio.nigun.ui.StudioHarness
import studio.nigun.ui.instruments.BoardGeo
import studio.nigun.ui.instruments.BoardStyle
import studio.nigun.ui.play.RecSink
import studio.nigun.ui.screens.PlayScreenContent
import studio.nigun.ui.theme.C
import studio.nigun.ui.theme.NigunTheme

/**
 * Qanun mandals while playing: the E course of Rast is struck, its mandal flipped up and down on the drawn
 * qanun, and the course struck again; the rendered pitch is measured each time.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "en-w411dp-h860dp-port-xhdpi")
class QanunMandalTest {
    @get:Rule val rule = createComposeRule()
    private lateinit var h: StudioHarness
    private lateinit var sink: RecSink

    private fun size(tag: String): Size = rule.onNodeWithTag(tag).fetchSemanticsNode().size.let { Size(it.width.toFloat(), it.height.toFloat()) }

    /** Strikes course [i] on the drawn qanun and returns the measured pitch (fractional MIDI) near [expected]. */
    private fun strike(i: Int, expected: Double): Double {
        val sz = size("stage.qanun")
        val density = org.robolectric.RuntimeEnvironment.getApplication().resources.displayMetrics.density
        val bg = BoardGeo(sz, BoardStyle.QANUN, BoardGeo.courses(sz, BoardStyle.QANUN, density))
        sink.clear()
        // the finger stays on the course while it rings (lifting it damps the string, as on the instrument)
        rule.onNodeWithTag("stage.qanun").performTouchInput { down(bg.pt(bg.Lw * 0.7f, bg.courseAt(i))) }
        rule.waitForIdle()
        val x = h.render(0.8).first
        rule.onNodeWithTag("stage.qanun").performTouchInput { up() }
        rule.waitForIdle()
        h.render(0.6)
        println("rms " + StudioHarness.rms(x, 2400, 26400))
        val hz = PitchMeter.hz(x.copyOfRange(2400, 26400), PitchMeter.midiHz(expected), 80.0)
        return 69 + 12 * Math.log(hz / 440.0) / Math.log(2.0)
    }

    @Test fun mandalsRetuneACourseWhilePlaying() {
        h = StudioHarness()
        h.vm.setKey(0, ScaleType.MAQAM_RAST)
        h.vm.addTrack(Presets.byId("world.qanun")!!)
        sink = RecSink(h.vm)
        rule.setContent { NigunTheme(true) { Box(Modifier.fillMaxSize().background(C.bg)) { PlayScreenContent(h.vm, "qanun", sink) } } }
        rule.waitForIdle()
        h.render(0.2)
        // courses from C3 up: C D E F G A B C D E -> the 10th is E4
        val e4 = 9
        val home = 64 + h.project.tuning()[4] / 100.0
        val before = strike(e4, home)
        assertEquals("struck E4", listOf(64), sink.notes())
        println(String.format("E course at home (Levantine, %.1f c): measured %.2f", h.project.tuning()[4], before))
        assertTrue("E half-flat as tuned: ${"%.2f".format(before)}", abs(before - home) < 0.04)

        // raise the E mandal one stop (to E natural), strike again
        rule.onNodeWithTag("mandal.up.4").performClick(); rule.waitForIdle()
        assertEquals(0f, h.project.tuning()[4], 0.01f)
        val up = strike(e4, 64.0)
        println(String.format("mandal up: measured %.2f (moved %.1f c)", up, (up - before) * 100))
        assertTrue("E natural after the mandal: ${"%.2f".format(up)}", abs(up - 64.0) < 0.04)
        assertTrue("moved by the mandal step", abs((up - before) * 100 - 45.4) < 4)

        // two stops down: back home, then E-flat; while a note rings, the next strike has the new pitch
        rule.onNodeWithTag("mandal.down.4").performClick(); rule.waitForIdle()
        assertEquals(-45.4f, h.project.tuning()[4], 0.05f)
        sink.clear()
        rule.onNodeWithTag("stage.qanun").performTouchInput {
            val sz = Size(visibleSize.width.toFloat(), visibleSize.height.toFloat())
            val bg = BoardGeo(sz, BoardStyle.QANUN, BoardGeo.courses(sz, BoardStyle.QANUN, density))
            down(bg.pt(bg.Lw * 0.7f, bg.courseAt(e4))); up()
        }
        rule.waitForIdle(); h.render(0.2)
        rule.onNodeWithTag("mandal.down.4").performClick(); rule.waitForIdle()     // flipped while the course rings
        assertEquals(-100f, h.project.tuning()[4], 0.01f)
        val down = strike(e4, 63.0)
        println(String.format("mandal down twice: measured %.2f", down))
        assertTrue("E-flat after two stops down: ${"%.2f".format(down)}", abs(down - 63.0) < 0.04)

        // kept with the song as the player's offset for Rast; the label on the lever shows it
        assertEquals(-100f + 45.4f, h.project.maqamOffsets["rast"]!![4], 0.05f)
        rule.onNodeWithTag("mandal.label.4").assertExists()
        // Turkish school: the stops are Holdrian commas
        h.vm.edit { it.copy(school = TuningSchool.TURKISH, maqamOffsets = emptyMap()) }; rule.waitForIdle()
        val t0 = h.project.tuning()[4]
        rule.onNodeWithTag("mandal.up.4").performClick(); rule.waitForIdle()
        val t1 = h.project.tuning()[4]
        println(String.format("Turkish mandal: %.1f -> %.1f c", t0, t1))
        assertTrue("a comma-sized stop", t1 - t0 in 1f..23f)
        val tur = strike(e4, 64 + t1 / 100.0)
        assertTrue("Turkish stop measured: ${"%.2f".format(tur)}", abs(tur - (64 + t1 / 100.0)) < 0.04)
    }

    private val density get() = org.robolectric.RuntimeEnvironment.getApplication().resources.displayMetrics.density
}
