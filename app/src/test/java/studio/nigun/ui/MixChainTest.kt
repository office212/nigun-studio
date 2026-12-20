package studio.nigun.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import kotlin.math.abs
import com.github.takahirom.roborazzi.captureRoboImage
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
    /** LiveUi is a process-wide switch: put it back so later test classes keep their frame loops */
    @org.junit.After fun restoreLiveUi() { studio.nigun.ui.theme.LiveUi.enabled = true }
    @get:Rule val compose = createComposeRule()
    private lateinit var h: StudioHarness
    private fun str(id: Int): String = h.app.getString(id)

    @Before fun setUp() {
        h = StudioHarness()
        studio.nigun.ui.theme.LiveUi.enabled = false
        // Round 3: kits and pianos play recorded samples that load in the background. The measurements
        // below compare renders made milliseconds of wall-clock time apart, so the packs must be in
        // memory before the first one (otherwise early renders play the synthesised fallback strokes
        // and later ones the recordings, and the comparison measures the difference between them).
        studio.nigun.instruments.SampleSetIds.all.forEach { NativeEngine.nativeLoadSampleSet(it) }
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
    /** Scrolls every scroll container that holds `n` (outer first), so nested scrolling reveals it fully. */
    private fun reveal(n: SemanticsNodeInteraction) {
        val target = n.fetchSemanticsNode()
        val containers = compose.onAllNodes(hasScrollAction(), useUnmergedTree = true)
        val list = containers.fetchSemanticsNodes()
        // ancestors of the target, outermost first
        val order = list.indices.filter { i -> var p = target.parent; var found = false
            while (p != null) { if (p.id == list[i].id) { found = true; break }; p = p.parent }; found }
            .sortedBy { i -> var d = 0; var p = list[i].parent; while (p != null) { d++; p = p.parent }; d }
        for (i in order) {
            runCatching { containers[i].performScrollToNode(SemanticsMatcher("node ${target.id}") { it.id == target.id }) }
            settle()
        }
    }
    private fun dragUp(n: SemanticsNodeInteraction, times: Int = 1) = repeat(times) {
        reveal(n); settle()
        n.performTouchInput {
            check(height > 20) { "control is ${height}px tall: it cannot be dragged" }
            swipeUp(startY = bottom - 2, endY = top + 2, durationMillis = 300)
        }; settle()
    }
    private fun dragDown(n: SemanticsNodeInteraction, times: Int = 1) = repeat(times) {
        reveal(n); settle()
        n.performTouchInput {
            check(height > 20) { "control is ${height}px tall: it cannot be dragged" }
            swipeDown(startY = top + 2, endY = bottom - 2, durationMillis = 300)
        }; settle()
    }
    private fun tap(n: SemanticsNodeInteraction) { reveal(n); n.performClick(); settle() }

    /** The knob with label `label` that belongs to the effect card whose switch is `switchDesc` (labels repeat across cards). */
    private fun knobBelow(switchDesc: String, label: String): SemanticsNodeInteraction {
        reveal(node(switchDesc)); settle()
        fun rect(n: androidx.compose.ui.semantics.SemanticsNode) = androidx.compose.ui.geometry.Rect(n.positionInRoot,
            androidx.compose.ui.geometry.Size(n.size.width.toFloat(), n.size.height.toFloat()))
        val sw = rect(node(switchDesc).fetchSemanticsNode())
        val all = compose.onAllNodesWithContentDescription(label, useUnmergedTree = true)
        val nodes = all.fetchSemanticsNodes()
        val i = nodes.indices.filter { nodes[it].size.height > 0 && rect(nodes[it]).top > sw.top - 4 }
            .minByOrNull { val b = rect(nodes[it]); Math.hypot((b.center.x - sw.center.x).toDouble() * 0.3, (b.top - sw.top).toDouble()) }
        if (i == null) {
            compose.onRoot().captureRoboImage("build/look/knob_not_found_${this::class.simpleName}.png")
            error("no '$label' knob near '$switchDesc' (switch at $sw, knobs at ${nodes.map { rect(it) }})")
        }
        reveal(all[i])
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
        assertTrue(all > keysOnly * 1.2)
        tap(node(str(R.string.solo) + " · Keys"))

        // sends: tails after the music stops
        val dryTail = tail()
        val sendsA = compose.onAllNodesWithContentDescription(str(R.string.mx_send_reverb), useUnmergedTree = true)
        dragUp(sendsA[0], 3)
        assertEquals(keysParam(TrackParam.SEND_A), engineParam(TrackParam.SEND_A), 0.01f)
        val revTail = tail()
        report("reverb send", String.format("send %.2f, tail %.5f vs dry %.5f", keysParam(TrackParam.SEND_A), revTail, dryTail))
        assertTrue(keysParam(TrackParam.SEND_A) > 0.4f && revTail > dryTail * 1.8)  // demo already sends 20%
        dragDown(sendsA[0], 4)
        val sendsB = compose.onAllNodesWithContentDescription(str(R.string.mx_send_delay), useUnmergedTree = true)
        dragUp(sendsB[0], 3)
        val dlyTail = tail()
        report("delay send", String.format("send %.2f, tail %.5f vs dry %.5f", keysParam(TrackParam.SEND_B), dlyTail, dryTail))
        assertTrue(keysParam(TrackParam.SEND_B) > 0.4f && dlyTail > dryTail * 1.8)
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
        // mastering presets: "Clean" vs "Loud" (both set real values through the preset buttons), then the switch
        tap(node(str(R.string.mx_preset_clean)))
        assertEquals(1f, NativeEngine.nativeGetMasterParam(MasterParam.MASTERING_ON.id))
        val cleanR = measure().first
        tap(node(str(R.string.mx_preset_loud)))
        val loudR = measure().first
        tap(node(str(R.string.mx_mastering)))
        assertEquals(0f, NativeEngine.nativeGetMasterParam(MasterParam.MASTERING_ON.id))
        val offR = measure().first
        fun crest(x: FloatArray) = db(x.maxOf { abs(it) }.toDouble()) - db(rms(x))
        report("mastering presets", String.format("Clean %.1f dBFS (crest %.1f), Loud %.1f dBFS (crest %.1f), mastering off %.1f dBFS",
            db(rms(cleanR)), crest(cleanR), db(rms(loudR)), crest(loudR), db(rms(offR))))
        assertTrue("Loud is louder than Clean", db(rms(loudR)) > db(rms(cleanR)) + 2.0)
        assertTrue("Loud is denser", crest(loudR) < crest(cleanR) - 1.0)
        assertTrue("the switch bypasses the chain", abs(db(rms(loudR)) - db(rms(offR))) > 1.0)
        // master fader. Round 3: the mastering presets leave the limiter on, and "Loud" drives it +6 dB;
        // with the recorded drum transients and the true-peak limiter that is ~1.8 dB of average gain
        // reduction at 0 dB master volume and none at -60 dB, which is the limiter's doing, not the
        // fader's. So the fader is measured with the limiter switched off.
        if (NativeEngine.nativeGetMasterParam(MasterParam.LIMITER_ON.id) > 0.5f) tap(node(str(R.string.mx_limiter)))
        assertEquals(0f, NativeEngine.nativeGetMasterParam(MasterParam.LIMITER_ON.id))
        val noMst = db(rms(measure().first))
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

        // EQ: switch on, raise a band's gain; that band's region gets louder
        val eqSw = str(R.string.fx_eq)
        tap(node(eqSw)); assertEquals(1f, engineParam(TrackParam.EQ_ON))
        dragUp(knobBelow(eqSw, str(R.string.gain)), 3)
        val bands = listOf(TrackParam.EQ_LOW_G to TrackParam.EQ_LOW_F, TrackParam.EQ_MID1_G to TrackParam.EQ_MID1_F,
            TrackParam.EQ_MID2_G to TrackParam.EQ_MID2_F, TrackParam.EQ_HIGH_G to TrackParam.EQ_HIGH_F)
        val (g, fParam) = bands.maxBy { keysParam(it.first) }
        assertEquals(keysParam(g), engineParam(g), 0.01f)
        val f = keysParam(fParam).toDouble()
        fun band(x: FloatArray) = (0 until 9).sumOf { tone(x, f * Math.pow(2.0, (it - 4) / 12.0)) }
        val eq = measure()
        report("EQ ${g.name}", String.format("%+.1f dB set at %.0f Hz, band energy %+.1f dB", keysParam(g), f, db(band(eq.first)) - db(band(dry.first))))
        assertTrue(keysParam(g) > 6f && db(band(eq.first)) - db(band(dry.first)) > 3)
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

        // chorus, delay and reverb inserts: compare the switch's ON state with its OFF state (the demo's
        // electric piano already has chorus and reverb on, so the test sets each state explicitly)
        fun side(x: Pair<FloatArray, FloatArray>) = rms(FloatArray(x.first.size) { x.first[it] - x.second[it] })
        fun setSwitch(desc: String, param: TrackParam, on: Boolean) {
            if ((keysParam(param) > 0.5f) != on) tap(node(desc))
            assertEquals(if (on) 1f else 0f, engineParam(param))
        }
        // L/R correlation: a chorus decorrelates the channels (pan and reverb alone keep them mostly alike)
        fun corr(x: Pair<FloatArray, FloatArray>): Double {
            var sxy = 0.0; var sxx = 0.0; var syy = 0.0
            for (i in x.first.indices) { val a = x.first[i].toDouble(); val b = x.second[i].toDouble(); sxy += a * b; sxx += a * a; syy += b * b }
            return sxy / Math.sqrt(sxx * syy + 1e-30)
        }
        val chSw = str(R.string.fx_chorus)
        setSwitch(chSw, TrackParam.CHO_ON, false); val chOff = measure()
        setSwitch(chSw, TrackParam.CHO_ON, true); dragUp(knobBelow(chSw, str(R.string.fx_depth)), 2); val chOn = measure()
        report("chorus", String.format("L/R correlation on %.3f vs off %.3f (side %.5f vs %.5f)", corr(chOn), corr(chOff), side(chOn), side(chOff)))
        assertTrue(corr(chOn) < corr(chOff) - 0.05)
        setSwitch(chSw, TrackParam.CHO_ON, false)

        val rvSw = str(R.string.fx_reverb)
        setSwitch(rvSw, TrackParam.REV_ON, false); val rvOff = tail()
        val dlSw = str(R.string.fx_delay)
        setSwitch(dlSw, TrackParam.DLY_ON, true); dragUp(knobBelow(dlSw, str(R.string.fx_mix)), 3); val dlT = tail()
        report("delay insert", String.format("mix %.2f, tail %.5f vs %.5f", keysParam(TrackParam.DLY_MIX), dlT, rvOff))
        assertTrue(dlT > rvOff * 1.5)
        setSwitch(dlSw, TrackParam.DLY_ON, false)
        setSwitch(rvSw, TrackParam.REV_ON, true); dragUp(knobBelow(rvSw, str(R.string.fx_mix)), 2); dragUp(knobBelow(rvSw, str(R.string.fx_size)), 3); val rvOn = tail()
        report("reverb insert", String.format("tail on %.5f vs off %.5f", rvOn, rvOff))
        assertTrue(rvOn > rvOff * 2)
    }
}

@Config(sdk = [34], qualifiers = "w891dp-h411dp-land-xxxhdpi")   // S25 Ultra, sideways
class MixChainLandscapeTest : MixChainTest()
