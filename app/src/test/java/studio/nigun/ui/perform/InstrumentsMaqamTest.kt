package studio.nigun.ui.perform

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import com.github.takahirom.roborazzi.RoborazziOptions
import com.github.takahirom.roborazzi.RoborazziTaskType
import com.github.takahirom.roborazzi.captureRoboImage
import java.io.File
import kotlin.math.abs
import org.junit.After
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
import studio.nigun.ui.StudioHarness
import studio.nigun.ui.instruments.PianoLayout
import studio.nigun.ui.screens.PlayScreenContent
import studio.nigun.ui.theme.LiveUi
import studio.nigun.ui.theme.NigunTheme

/**
 * The maqam on the Instruments screen's keyboard (the drawn piano): the maqam button is first in its control
 * row, opens the Play screen's maqam sheet, and the quarter-tone key pressed on the drawn keys sounds at the
 * project's table within 3 c (Rast E½♭ and B½♭ on C, Bayati E½♭ on D). A steady organ plays, so what is
 * measured is the tuning the finger gets (as QuarterToneHandsTest does).
 */
@RunWith(RobolectricTestRunner::class) @GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "he-w891dp-h411dp-land-560dpi")
class InstrumentsMaqamTest {
    @get:Rule val rule = createComposeRule()
    @After fun restore() { LiveUi.enabled = true }
    @Test fun maqamFromTheInstrumentsScreenAndItsQuarterTonesUnderTheFinger() = InstrumentsMaqam.run(rule, "he-land")
}

@RunWith(RobolectricTestRunner::class) @GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "en-w411dp-h891dp-port-560dpi")
class InstrumentsMaqamEnPortTest {
    @get:Rule val rule = createComposeRule()
    @After fun restore() { LiveUi.enabled = true }
    @Test fun maqamFromTheInstrumentsScreenAndItsQuarterTonesUnderTheFinger() = InstrumentsMaqam.run(rule, "en-port")
}

object InstrumentsMaqam {
    fun run(rule: androidx.compose.ui.test.junit4.ComposeContentTestRule, tag: String) {
        LiveUi.enabled = false
        val h = StudioHarness()
        h.vm.prefs.onboardingDone = true
        val track = h.project.tracks.first { it.type != studio.nigun.model.TrackType.AUDIO && it.type != studio.nigun.model.TrackType.DRUMS }
        h.vm.setPreset(track.id, Presets.byId("organ.soft")!!)
        h.vm.selectTrack(track.id)
        rule.setContent { NigunTheme(true) { PlayScreenContent(h.vm, instrumentOverride = "piano") } }
        rule.waitForIdle()
        // the maqam button: on screen without scrolling
        val root = rule.onRoot().fetchSemanticsNode().boundsInRoot
        val chip = rule.onNodeWithTag("scale").fetchSemanticsNode().boundsInRoot
        assertTrue("the maqam button is on screen: $chip in $root", chip.left >= root.left && chip.right <= root.right)
        val out = File("../docs/screenshots/ease").apply { mkdirs() }
        val report = StringBuilder()

        fun choose(id: String) {
            rule.onNodeWithTag("scale").performClick(); rule.waitForIdle()
            rule.onNodeWithTag("mod.to.$id").performScrollTo().performClick(); rule.waitForIdle()
        }
        fun pressAndMeasure(note: Int): Double {
            val node = rule.onNodeWithTag("stage.keys").fetchSemanticsNode()
            val octave = rule.onNodeWithTag("octave").fetchSemanticsNode().config.getOrNull(SemanticsProperties.Text)!!.first().text.removePrefix("C").toInt()
            val geos = PianoLayout.geos(Size(node.size.width.toFloat(), node.size.height.toFloat()), octave)
            val g = geos.first { note in it.whiteNotes }
            val i = g.whiteNotes.indexOf(note)
            val r = g.whiteRect(i)
            val p = Offset(r.center.x, r.top + r.height * 0.85f)
            studio.nigun.audio.NativeEngine.nativeLive(studio.nigun.audio.NativeEngine.LIVE_ALL_OFF, 0, 0, 0f)
            h.render(0.5)
            rule.onNodeWithTag("stage.keys").performTouchInput { down(p) }; rule.waitForIdle()
            val (l, _) = h.render(1.2)
            rule.onNodeWithTag("stage.keys").performTouchInput { up() }; rule.waitForIdle(); h.render(0.5)
            val expect = h.project.tuning()[Math.floorMod(note, 12)].toDouble()
            val f0 = 440.0 * Math.pow(2.0, (note - 69) / 12.0)
            val fr = PitchTrack.frames(l.copyOfRange(14400, l.size), f0 * Math.pow(2.0, expect / 1200), 70.0).map { it + expect }
            return PitchTrack.mean(fr)
        }

        val checks = listOf(Triple("rast", ScaleType.MAQAM_RAST, listOf(64, 71)), Triple("bayati", ScaleType.MAQAM_BAYATI, listOf(64)))
        val bad = ArrayList<String>()
        for ((id, scale, notes) in checks) {
            choose(id)
            assertEquals(scale, h.project.scale)
            rule.onRoot().captureRoboImage(File(out, "instruments-$tag-$id.png").path, roborazziOptions = RoborazziOptions(taskType = RoborazziTaskType.Record))
            for (n in notes) {
                val table = h.project.tuning()[Math.floorMod(n, 12)].toDouble()
                val got = pressAndMeasure(n)
                val line = String.format("%s, key %d pressed on the drawn piano: %+.1f c from equal temperament, table %+.1f c, off by %.1f c", id, n, got, table, abs(got - table))
                report.appendLine(line); println("  $line")
                if (abs(got - table) > 3.0) bad += line
            }
        }
        // Alf Leila wa Leila from this screen: Farahfaza (on G by itself), Rast, back to Farahfaza, Bayati, back: 2 taps each
        for ((id, root) in listOf("farahfaza" to 7, "rast" to 0, "farahfaza" to 7, "bayati" to 2, "farahfaza" to 7)) {
            choose(id)
            assertEquals(id, h.vm.perform.currentMaqam()?.id)
            assertEquals("$id tonic", root, h.project.keyRoot)
            report.appendLine("-> $id from the Instruments screen: 2 taps (the maqam button, $id), tonic ${studio.nigun.model.NOTE_NAMES_SHARP[root]}")
        }
        File("build/ease").apply { mkdirs() }.resolve("instruments-maqam-$tag.txt").writeText(report.toString())
        assertTrue("quarter tones off the table:\n" + bad.joinToString("\n"), bad.isEmpty())
        LiveUi.enabled = true
    }
}
