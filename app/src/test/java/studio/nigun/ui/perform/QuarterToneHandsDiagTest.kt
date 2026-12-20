package studio.nigun.ui.perform

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import kotlin.math.pow
import org.junit.After
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import studio.nigun.model.ScaleType
import studio.nigun.ui.StudioApp
import studio.nigun.ui.StudioHarness
import studio.nigun.ui.StudioHarness.Companion.tone
import studio.nigun.ui.theme.LiveUi
import studio.nigun.ui.theme.NigunTheme

/** Round 5 diagnosis: does a finger on the Play keyboard get the maqam's quarter tone? */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w891dp-h411dp-land-xxhdpi")
class QuarterToneHandsDiagTest {
    @get:Rule val rule = createComposeRule()
    @After fun restore() { LiveUi.enabled = true }
    private lateinit var h: StudioHarness

    private fun keyX(note: Int, widthPx: Float): Float {
        val win = h.vm.perform.windowForTests ?: error("keyboard not shown")
        return (Piano88.whiteIndex(note) - win.first + 0.5f) * widthPx / win.visible
    }

    /** cents of the strongest partial near [nominal] (sweep -120..+40 c) */
    private fun measure(x: FloatArray, nominal: Double): Double {
        var best = 0.0; var bc = 0.0
        var c = -120.0
        while (c <= 40.0) { val v = tone(x, nominal * 2.0.pow(c / 1200)); if (v > best) { best = v; bc = c }; c += 1.0 }
        return bc
    }

    private fun pressMeasure(label: String, note: Int, out: StringBuilder) {
        h.vm.perform.revealForTests(note)
        rule.waitForIdle()
        rule.onNodeWithTag("perform.keys").performTouchInput { down(1, Offset(keyX(note, width.toFloat()), height * 0.85f)) }
        rule.waitForIdle()
        val w = (0 until 8).map { h.render(0.15).first }
        val a = w.drop(2).flatMap { it.asIterable() }.toFloatArray()
        val f0 = 440.0 * 2.0.pow((note - 69) / 12.0)
        out.appendLine("   over time (150 ms windows): " + w.joinToString(" ") { String.format("%+.0f", measure(it, f0)) })
        rule.onNodeWithTag("perform.keys").performTouchInput { up(1) }
        rule.waitForIdle(); h.render(0.6)
        val f = 440.0 * 2.0.pow((note - 69) / 12.0)
        val p = h.vm.project.value!!
        out.appendLine(String.format("%-34s key %d: %+.0f c from 12-TET  (project %s root %d, tuning[%d]=%.1f, preset %s, chordMode %s)",
            label, note, measure(a, f), p.scale, p.keyRoot, note % 12, p.tuning().getOrNull(note % 12) ?: Float.NaN, h.vm.perform.melodyPresetId,
            h.vm.arranger.ui.value.chordMode))
    }

    @Test fun diagnose() {
        LiveUi.enabled = false
        h = StudioHarness()
        rule.setContent { NigunTheme(true) { StudioApp(h.vm) } }
        rule.waitForIdle()
        val out = StringBuilder()
        // 1. the Mizrahi Rast scene (band running), E above the split
        rule.onNodeWithTag("scene.scene.rast").performClick(); rule.waitForIdle()
        h.vm.arranger.stop(false); h.render(0.5)
        pressMeasure("scene Rast, E5", 76, out)
        pressMeasure("scene Rast, B4", 71, out)
        // 2. takht (Bayati on D): E half-flat
        rule.onNodeWithTag("scene.scene.takht").performClick(); rule.waitForIdle()
        h.vm.arranger.stop(false); h.render(0.5)
        pressMeasure("scene takht (Bayati D), E5", 76, out)
        // 3. no scene: the key/maqam set as the maqam screen does it, piano
        for (pr in listOf("world.oud", "world.qanun", "wind.ney", "violin.arabic.tarab", "kamancheh", "violin.arabic.double")) {
            h.vm.perform.setMelodyPreset(pr); rule.waitForIdle()
            pressMeasure("takht, $pr, E5", 76, out)
        }
        h.vm.perform.setMelodyPreset("violin.arabic.tarab"); rule.waitForIdle()
        val live = studio.nigun.arranger.ArrangerApi.LIVE_SLOT
        studio.nigun.audio.NativeEngine.nativeSetTrackParam(live, studio.nigun.audio.TrackParam.LFO_PITCH.id, 0f)
        pressMeasure("tarab, no vibrato, E5", 76, out)
        studio.nigun.audio.NativeEngine.nativeSetTrackParam(live, studio.nigun.audio.TrackParam.GLIDE.id, 0f)
        pressMeasure("tarab, no vibrato, no glide, E5", 76, out)
        studio.nigun.audio.NativeEngine.nativeSetTrackParam(live, studio.nigun.audio.TrackParam.MONO.id, 0f)
        pressMeasure("tarab, no vib/glide, poly, E5", 76, out)
        h.vm.perform.setMelodyPreset("piano.grand")
        h.vm.setKey(0, ScaleType.MAQAM_RAST); rule.waitForIdle()
        pressMeasure("setKey(C, Rast), piano, E5", 76, out)
        h.vm.setKey(4, ScaleType.MAQAM_SIKAH); rule.waitForIdle()
        pressMeasure("setKey(E, Sikah), piano, E5", 76, out)
        println(out)
    }
}
