package studio.nigun.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import kotlin.math.abs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import studio.nigun.R
import studio.nigun.audio.MasterParam
import studio.nigun.audio.NativeEngine
import studio.nigun.audio.TrackParam
import studio.nigun.ui.StudioHarness.Companion.db
import studio.nigun.ui.StudioHarness.Companion.rms
import studio.nigun.ui.StudioHarness.Companion.tone
import studio.nigun.ui.screens.FxScreen
import studio.nigun.ui.screens.MixScreen
import studio.nigun.ui.theme.NigunTheme

/**
 * From the finger to the rendered sound, for every mixer and effect control: the test renders the
 * real Mix / FX screens, moves each control with real touch gestures, then checks (1) the project
 * changed, (2) the engine holds the same value (read back over JNI), and (3) the audio rendered by
 * the engine's callback changed the way the control promises.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-port-xxxhdpi")   // S25 Ultra, upright
open class MixChainTest {
    @get:Rule val compose = createComposeRule()
    private lateinit var h: StudioHarness
    private fun str(id: Int): String = h.app.getString(id)

    @Before fun setUp() {
        h = StudioHarness()
        studio.nigun.ui.theme.LiveUi.enabled = false
    }

    private var screen by androidx.compose.runtime.mutableStateOf("mix")
    private var started = false
    private fun settle() { compose.waitForIdle(); h.idle() }
    private val keys get() = h.project.tracks.first { it.name == "Keys" }
    private fun keysParam(p: TrackParam) = h.project.track(keys.id)!!.param(p)
    private fun engineParam(p: TrackParam) = NativeEngine.nativeGetTrackParam(keys.slot, p.id)

    /**
     * Plays the same passage each time: stop, let shared reverb/delay tails die (4 s), seek to bar 1,
     * play, settle, render.
     */
    private fun measure(seconds: Double = 2.5): Pair<FloatArray, FloatArray> {
        h.vm.stop(); h.idle(); h.render(4.0)
        h.vm.seek(0); h.vm.play(); h.idle()
        h.render(0.25)
        return h.render(seconds)
    }
    /** Energy left after the transport stops (reverb/delay tails). */
    private fun tail(): Double {
        measure(1.5); h.vm.stop(); h.idle(); h.render(0.05)
        return rms(h.render(1.0).first)
    }

    /** Fails fast with a short message (the default error prints the entire tree, which takes minutes). */
    private fun node(desc: String): SemanticsNodeInteraction {
        val all = compose.onAllNodesWithContentDescription(desc, substring = false, useUnmergedTree = true)
        val n = all.fetchSemanticsNodes(atLeastOneRootRequired = false).size
        if (n == 0) {
            val known = compose.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.ContentDescription), useUnmergedTree = true)
                .fetchSemanticsNodes().mapNotNull { n: androidx.compose.ui.semantics.SemanticsNode -> n.config.getOrElseNullable(SemanticsProperties.ContentDescription) { null }?.firstOrNull() }.distinct().take(60)
            error("no node '$desc'. Present: $known")
        }
        return all[0]
    }
    private fun dragUp(n: SemanticsNodeInteraction, times: Int = 1) = repeat(times) {
        n.performScrollTo(); settle()
        n.performTouchInput {
            check(height > 20) { "control is ${height}px tall: it cannot be dragged" }
            swipeUp(startY = bottom - 2, endY = top + 2, durationMillis = 300)
        }; settle()
    }
    private fun dragDown(n: SemanticsNodeInteraction, times: Int = 1) = repeat(times) {
        n.performScrollTo(); settle()
        n.performTouchInput {
            check(height > 20) { "control is ${height}px tall: it cannot be dragged" }
            swipeDown(startY = top + 2, endY = bottom - 2, durationMillis = 300)
        }; settle()
    }
    private fun tap(n: SemanticsNodeInteraction) { n.performScrollTo(); n.performClick(); settle() }

    /** The knob with label `label` that sits closest below the effect switch `switchDesc` (labels repeat across cards). */
    private fun knobBelow(switchDesc: String, label: String): SemanticsNodeInteraction {
        node(switchDesc).performScrollTo(); settle()
        val top = node(switchDesc).fetchSemanticsNode().boundsInRoot.top
        val all = compose.onAllNodesWithContentDescription(label, useUnmergedTree = true)
        val nodes = all.fetchSemanticsNodes()
        val i = nodes.indices.filter { nodes[it].boundsInRoot.top > top }.minByOrNull { nodes[it].boundsInRoot.top - top }
            ?: error("no '$label' knob below '$switchDesc'")
        return all[i]
    }

    private fun show(which: String) {
        screen = which
        if (!started) {
            started = true
            compose.setContent { NigunTheme { if (screen == "mix") MixScreen(h.vm) else FxScreen(h.vm) } }
        }
        settle()
    }
    private fun showMix() = show("mix")
    private fun showFx() { h.vm.selectTrack(keys.id); show("fx") }
    private fun soloKeys() {
        tap(node(str(R.string.solo) + " · Keys"))
        assertEquals(1f, keysParam(TrackParam.SOLO)); assertEquals(1f, engineParam(TrackParam.SOLO))
    }
    /** Mastering and limiter switched off through the UI so level changes measure linearly. */
    private fun bypassMaster() {
        tap(node(str(R.string.mx_mastering))); tap(node(str(R.string.mx_limiter)))
        assertEquals(0f, NativeEngine.nativeGetMasterParam(MasterParam.MASTERING_ON.id))
        assertEquals(0f, NativeEngine.nativeGetMasterParam(MasterParam.LIMITER_ON.id))
    }

    private fun report(name: String, what: String) = println(String.format("  %-28s %s", name, what))

    @Test fun trackStripControls() {
        showMix(); bypassMaster(); soloKeys()
        val base = measure()
        val baseDb = db(rms(base.first) + rms(base.second))
        assertTrue("solo Keys audible", rms(base.first) > 0.003)

        // volume fader: the dB the fader shows is the dB the audio moves
        val before = keysParam(TrackParam.VOLUME_DB)
        dragDown(node(str(R.string.mx_volume) + " · Keys"))
        val after = keysParam(TrackParam.VOLUME_DB)
        assertEquals("engine has the fader value", after, engineParam(TrackParam.VOLUME_DB), 0.01f)
        val v = measure(); val vDb = db(rms(v.first) + rms(v.second))
        report("fader", String.format("%.1f -> %.1f dB on screen, audio moved %.1f dB", before, after, vDb - baseDb))
        assertTrue("fader moved", after < before - 3)
        assertEquals("audio follows the fader", (after - before).toDouble(), vDb - baseDb, 1.0)
        // back up
        dragUp(node(str(R.string.mx_volume) + " · Keys"), 2)

        // pan knob: right channel gains over left
        val pans = compose.onAllNodesWithContentDescription(str(R.string.mx_pan), useUnmergedTree = true)
        val p0 = measure(); val bal0 = db(rms(p0.second)) - db(rms(p0.first))
        dragUp(pans[0], 3)
        val pan = keysParam(TrackParam.PAN)
        assertEquals(pan, engineParam(TrackParam.PAN), 0.01f)
        val p1 = measure(); val bal1 = db(rms(p1.second)) - db(rms(p1.first))
        report("pan knob", String.format("pan %.2f, R-L balance %+.1f -> %+.1f dB", pan, bal0, bal1))
        assertTrue("pan right", pan > 0.4f && bal1 > bal0 + 3)

        // mute: the soloed track goes silent
        tap(node(str(R.string.mute) + " · Keys"))
        val m = measure()
        report("mute", String.format("rms %.5f (was %.5f)", rms(m.first), rms(base.first)))
        assertTrue(rms(m.first) < rms(base.first) * 0.01)
        tap(node(str(R.string.mute) + " · Keys"))

        // solo off: the rest of the band comes back (louder than Keys alone)
        val keysOnly = rms(measure().first)
        tap(node(str(R.string.solo) + " · Keys"))
        val all = rms(measure().first)
        report("solo", String.format("Keys alone %.4f, full band %.4f", keysOnly, all))
        assertTrue(all > keysOnly * 1.5)
        tap(node(str(R.string.solo) + " · Keys"))

        // sends: tails after the music stops
        val dryTail = tail()
        val sendsA = compose.onAllNodesWithContentDescription(str(R.string.mx_send_reverb), useUnmergedTree = true)
        dragUp(sendsA[0], 3)
        assertEquals(keysParam(TrackParam.SEND_A), engineParam(TrackParam.SEND_A), 0.01f)
        val revTail = tail()
        report("reverb send", String.format("send %.2f, tail %.5f vs dry %.5f", keysParam(TrackParam.SEND_A), revTail, dryTail))
        assertTrue(keysParam(TrackParam.SEND_A) > 0.4f && revTail > dryTail * 3)
        dragDown(sendsA[0], 4)
        val sendsB = compose.onAllNodesWithContentDescription(str(R.string.mx_send_delay), useUnmergedTree = true)
        dragUp(sendsB[0], 3)
        val dlyTail = tail()
        report("delay send", String.format("send %.2f, tail %.5f vs dry %.5f", keysParam(TrackParam.SEND_B), dlyTail, dryTail))
        assertTrue(keysParam(TrackParam.SEND_B) > 0.4f && dlyTail > dryTail * 3)
    }

    @Test fun masterControls() {
        showMix()
        val on = measure(); val onDb = db(rms(on.first))
        // limiter switch: the demo drives the limiter +3 dB; bypassing it removes that gain
        tap(node(str(R.string.mx_limiter)))
        assertEquals(0f, NativeEngine.nativeGetMasterParam(MasterParam.LIMITER_ON.id))
        val noLim = db(rms(measure().first))
        report("limiter switch", String.format("%.1f dBFS -> %.1f dBFS", onDb, noLim))
        assertTrue(noLim < onDb - 1.0)
        // mastering switch: the glue compressor and EQ leave the signal
        tap(node(str(R.string.mx_mastering)))
        val noMst = db(rms(measure().first))
        report("mastering switch", String.format("%.1f dBFS -> %.1f dBFS", noLim, noMst))
        assertTrue(abs(noMst - noLim) > 0.5)
        // master fader
        val f0 = h.project.master(MasterParam.MASTER_VOLUME_DB)
        dragDown(node(str(R.string.mx_master_volume)))
        val f1 = h.project.master(MasterParam.MASTER_VOLUME_DB)
        assertEquals(f1, NativeEngine.nativeGetMasterParam(MasterParam.MASTER_VOLUME_DB.id), 0.01f)
        val fdb = db(rms(measure().first))
        report("master fader", String.format("%.1f -> %.1f dB, audio moved %.1f dB", f0, f1, fdb - noMst))
        assertEquals((f1 - f0).toDouble(), fdb - noMst, 1.0)
    }

    @Test fun everyInsertEffect() {
        showMix(); bypassMaster(); soloKeys()
        showFx()
        val dry = measure()
        fun hf(x: FloatArray) = (2000..9000 step 700).sumOf { tone(x, it.toDouble()) }
        fun lf(x: FloatArray) = (60..260 step 20).sumOf { tone(x, it.toDouble()) }
        val dryTail = tail()

        // EQ: switch on, raise the low band's gain
        val eqSw = str(R.string.fx_eq)
        tap(node(eqSw)); assertEquals(1f, engineParam(TrackParam.EQ_ON))
        dragUp(knobBelow(eqSw, str(R.string.gain)), 3)
        val eq = measure()
        report("EQ low gain", String.format("%+.1f dB set, low band energy %+.1f dB", keysParam(TrackParam.EQ_LOW_G), db(lf(eq.first)) - db(lf(dry.first))))
        assertTrue(keysParam(TrackParam.EQ_LOW_G) > 6f && db(lf(eq.first)) - db(lf(dry.first)) > 3)
        tap(node(eqSw))

        // compressor: on + threshold down -> level drops
        val cSw = str(R.string.fx_comp)
        tap(node(cSw)); dragDown(knobBelow(cSw, str(R.string.fx_threshold)), 3)
        val comp = measure()
        report("compressor", String.format("threshold %.0f dB, level %+.1f dB", keysParam(TrackParam.COMP_THRESH), db(rms(comp.first)) - db(rms(dry.first))))
        assertTrue(db(rms(comp.first)) < db(rms(dry.first)) - 2)
        tap(node(cSw))

        // distortion: on -> more high harmonics
        val dSw = str(R.string.fx_dist)
        tap(node(dSw)); dragUp(knobBelow(dSw, str(R.string.mx_drive)), 2)
        val dist = measure()
        report("distortion", String.format("HF energy %+.1f dB", db(hf(dist.first)) - db(hf(dry.first))))
        assertTrue(db(hf(dist.first)) > db(hf(dry.first)) + 3)
        tap(node(dSw))

        // saturation
        val sSw = str(R.string.fx_sat)
        tap(node(sSw)); dragUp(knobBelow(sSw, str(R.string.mx_drive)), 3)
        val sat = measure()
        val satDelta = abs(db(rms(sat.first)) - db(rms(dry.first))) + abs(db(hf(sat.first)) - db(hf(dry.first)))
        report("saturation", String.format("level/brightness change %.1f dB", satDelta))
        assertTrue(satDelta > 1.0)
        tap(node(sSw))

        // filter: cutoff down -> highs gone
        val fSw = str(R.string.fx_filter)
        tap(node(fSw)); dragDown(knobBelow(fSw, str(R.string.fx_cutoff)), 4)
        val flt = measure()
        report("filter", String.format("cutoff %.0f Hz, HF %+.1f dB", keysParam(TrackParam.FLT_FX_CUTOFF), db(hf(flt.first)) - db(hf(dry.first))))
        assertTrue(db(hf(flt.first)) < db(hf(dry.first)) - 10)
        tap(node(fSw))

        // chorus: stereo difference grows
        fun side(x: Pair<FloatArray, FloatArray>) = rms(FloatArray(x.first.size) { x.first[it] - x.second[it] })
        val chSw = str(R.string.fx_chorus)
        tap(node(chSw)); dragUp(knobBelow(chSw, str(R.string.fx_depth)), 2)
        val ch = measure()
        report("chorus", String.format("side signal %.5f vs %.5f", side(ch), side(dry)))
        assertTrue(side(ch) > side(dry) * 2 + 1e-4)
        tap(node(chSw))

        // delay and reverb inserts: tails
        val dlSw = str(R.string.fx_delay)
        tap(node(dlSw)); val dlT = tail()
        report("delay insert", String.format("tail %.5f vs %.5f", dlT, dryTail))
        assertTrue(dlT > dryTail * 3); tap(node(dlSw))
        val rvSw = str(R.string.fx_reverb)
        tap(node(rvSw)); val rvT = tail()
        report("reverb insert", String.format("tail %.5f vs %.5f", rvT, dryTail))
        assertTrue(rvT > dryTail * 3); tap(node(rvSw))
    }
}

@Config(sdk = [34], qualifiers = "w891dp-h411dp-land-xxxhdpi")   // S25 Ultra, sideways
class MixChainLandscapeTest : MixChainTest()
