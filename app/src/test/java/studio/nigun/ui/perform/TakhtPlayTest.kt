package studio.nigun.ui.perform

import kotlin.math.log2
import kotlin.math.pow
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import studio.nigun.arranger.ArrangerApi
import studio.nigun.arranger.ArrangerControllerImpl
import studio.nigun.audio.NativeEngine
import studio.nigun.audio.TrackParam
import studio.nigun.model.ScaleType
import studio.nigun.ui.StudioHarness
import studio.nigun.ui.StudioHarness.Companion.rms
import studio.nigun.ui.StudioHarness.Companion.tone

/**
 * The Play screen's Arabic side through the whole app (StudioViewModel -> PerformController -> JNI ->
 * engine, audio rendered by the host build): a modulation while the takht plays, measured in the
 * audio; a free taqsim whose drone follows the player.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class TakhtPlayTest {
    @After fun cleanUp() {
        // leave nothing playing for the next test class: band stopped, held notes off, taqsim ended
        if (::h.isInitialized) {
            perform.endTaqsim()
            arr.refreshState(); h.idle()
            NativeEngine.nativeArrCommand(ArrangerApi.CMD_STOP, 0, 0)
            NativeEngine.nativeArrCommand(ArrangerApi.CMD_TUNE_CLEAR, 0, 0)
            NativeEngine.nativeLive(NativeEngine.LIVE_ALL_OFF, 0, 0, 0f)
            muteBand(false)
            h.render(0.1)
            h.vm.audio.stop()
        }
        studio.nigun.ui.theme.LiveUi.enabled = true
    }
    private lateinit var h: StudioHarness
    private val perform get() = h.vm.perform
    private val arr get() = h.vm.arranger as ArrangerControllerImpl

    @Before fun setUp() {
        h = StudioHarness()
        studio.nigun.ui.theme.LiveUi.enabled = false
    }

    private fun state(): IntArray = IntArray(16).also { NativeEngine.nativeArrState(it) }
    private fun muteBand(on: Boolean) { for (i in 0 until ArrangerApi.MAX_PARTS) NativeEngine.nativeSetTrackParam(ArrangerApi.FIRST_SLOT + i, TrackParam.MUTE.id, if (on) 1f else 0f) }

    /** Renders in small steps until the band's beat counter wraps to the next bar; returns the audio. */
    private fun renderToNextBar(maxSeconds: Double = 6.0): FloatArray {
        val out = ArrayList<Float>()
        val bar0 = state()[ArrangerApi.ST_BAR]
        var t = 0.0
        while (t < maxSeconds) {
            val (l, _) = h.render(0.01)
            l.forEach { out += it }
            t += 0.01
            if (state()[ArrangerApi.ST_BAR] != bar0) break
        }
        return out.toFloatArray()
    }

    /** Fundamental (Hz) near [expect]: the strongest of f and 2f over +-80 cents, 0.5-cent steps. */
    private fun pitch(x: FloatArray, expect: Double): Double = (-160..160).map { expect * 2.0.pow(it / 2400.0) }
        .maxBy { f -> tone(x, f) + 0.5 * tone(x, 2 * f) }

    private fun cents(hz: Double, ref: Double) = 1200 * log2(hz / ref)

    @Test fun modulationLandsOnTheBarWithoutStoppingTheBand() {
        val sc = Scenes.builtIn.first { it.id == "scene.muwashshah" }
        perform.applyScene(sc)
        h.idle()
        assertEquals(ScaleType.MAQAM_HIJAZ, h.project.scale)
        h.render(1.0)
        assertEquals("the band plays", 1, state()[ArrangerApi.ST_RUNNING])
        // modulate at the start of a bar (a whole bar to wait)
        renderToNextBar()
        val barBefore = state()[ArrangerApi.ST_BAR]
        val suggestions = perform.modulationSuggestions().map { it.id }
        println("  from Hijaz the sheet offers: $suggestions")
        assertTrue("Bayati is suggested from Hijaz", "bayati" in suggestions)
        assertTrue(perform.modulate("bayati"))
        val (a, _) = h.render(0.4)
        arr.refreshState(); h.idle()
        assertEquals("not yet: still Hijaz in the project", ScaleType.MAQAM_HIJAZ, h.project.scale)
        assertEquals("waiting for the bar", "bayati", perform.modulatingTo)
        val toBar = renderToNextBar()
        h.render(0.05)
        arr.refreshState(); h.idle()
        assertEquals("landed on the next bar", barBefore + 1, state()[ArrangerApi.ST_BAR])
        assertEquals("the project follows the band", ScaleType.MAQAM_BAYATI, h.project.scale)
        assertEquals(2, h.project.keyRoot)
        assertEquals("the takht rebuilt for Bayati", "takht.muwashshah@bayati", arr.style?.id)
        assertEquals("never stopped", 1, state()[ArrangerApi.ST_RUNNING])
        // the audio is continuous across the bar line: no 20 ms window around it is silent
        val (after, _) = h.render(0.5)
        val around = toBar.takeLast(9600) + after.take(9600).toList()
        val windows = around.chunked(960).map { rms(it.toFloatArray()) }
        println("  20 ms windows around the bar line: min rms %.4f".format(windows.min()))
        assertTrue("continuous", windows.all { it > 1e-3 } && rms(a) > 1e-3)
        // suggestions now offer the way home
        assertEquals("hijaz", perform.homeMaqamId())
        assertEquals("hijaz", perform.modulationSuggestions().first().id)
    }

    @Test fun theNewMaqamsQuarterToneSoundsFromTheBar() {
        // Hijaz on D (E-flat, F-sharp: no quarter tones) -> Bayati on D (E half-flat): the player's E,
        // struck before and after the bar line, measured in the audio (the band muted for the measurement)
        perform.applyScene(Scenes.builtIn.first { it.id == "scene.muwashshah" })
        perform.setMelodyPreset("lead.whistle")
        h.idle(); h.render(0.5)
        renderToNextBar()
        muteBand(true)
        perform.modulate("bayati")
        perform.keyDown(64, 0.8f); val (before, _) = h.render(0.6); perform.keyUp(64)
        h.render(0.2)
        renderToNextBar(); h.render(0.05)
        perform.keyDown(64, 0.8f); val (after, _) = h.render(0.6); perform.keyUp(64)
        muteBand(false)
        val e = 329.6276
        val hb = pitch(before.copyOfRange(9600, before.size), e)
        val ha = pitch(after.copyOfRange(9600, after.size), e * 2.0.pow(-50 / 1200.0))
        println("  E before the bar: %.2f Hz (%+.1f c from E); after: %.2f Hz (%+.1f c from E)".format(hb, cents(hb, e), ha, cents(ha, e)))
        assertEquals("E natural before (Hijaz has no E half-flat)", 0.0, cents(hb, e), 3.0)
        assertEquals("E half-flat from the bar on (Bayati)", -50.0, cents(ha, e), 3.0)
    }

    @Test fun freeTaqsimDroneFollowsThePlayer() {
        var now = 0L
        perform.clock = { now }
        perform.applyScene(Scenes.builtIn.first { it.id == "scene.taqsim_oud" })
        h.idle(); h.render(0.3)
        assertEquals("free time", 3, state()[ArrangerApi.ST_RUNNING])
        assertEquals("taqsim.bayati", arr.style?.id)
        assertTrue(perform.taqsim != null)
        fun play(n: Int, ms: Long) { perform.keyDown(n, 0.7f); now += ms; h.render(ms / 1000.0 * 0.2); perform.keyUp(n) }
        for (n in listOf(62, 64, 65, 64, 62, 60, 62)) play(n, 600)
        h.render(0.05)
        assertEquals("drone on the tonic D", 2, state()[ArrangerApi.ST_CHORD] and 15)
        for (n in listOf(67, 69, 70, 69, 67, 69, 67, 70, 69, 67)) play(n, 700)
        h.render(0.05)
        assertEquals("drone moved to the ghammaz G", 7, state()[ArrangerApi.ST_CHORD] and 15)
        // the drone's sound: the band alone (player silent), strongest pitch class G or D (G + D drone)
        val (x, _) = h.render(1.0)
        val pc = studio.nigun.arranger.ArrangerEngineTest.pitchClass(x.copyOfRange(4800, x.size), 2, 4)
        println("  drone after the upper jins: strongest pitch class $pc")
        assertTrue("G or D sounding", pc == 7 || pc == 2)
        play(62, 2000); play(64, 300)
        h.render(0.05)
        assertEquals("home on the qafla", 2, state()[ArrangerApi.ST_CHORD] and 15)
        // a modulation in free time lands at once and the drone takes the new maqam
        perform.modulate("saba"); h.render(0.05); arr.refreshState(); h.idle()
        assertEquals(ScaleType.MAQAM_SABA, h.project.scale)
        assertEquals("taqsim.saba", arr.style?.id)
        assertEquals("still free time", 3, state()[ArrangerApi.ST_RUNNING])
    }
}
