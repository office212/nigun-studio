package studio.nigun.sound

import java.io.File
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import studio.nigun.arranger.ArrangerApi
import studio.nigun.arranger.ArrangerControllerImpl
import studio.nigun.arranger.Chord
import studio.nigun.arranger.ChordType
import studio.nigun.audio.MasterParam
import studio.nigun.audio.NativeEngine
import studio.nigun.audio.TrackParam
import studio.nigun.ui.StudioHarness
import studio.nigun.ui.perform.Scenes

/**
 * The player in front of the band, in every built-in scene (round 6).
 *
 * Each band scene is loaded as one tap on the Play screen loads it (PerformController.applyScene:
 * instrument, style, tempo, maqam, balance, hall; the band starts, a taqsim scene starts its free
 * taqsim). The same 16-beat melody in the scene's scale is played on the Play screen's instrument
 * (perform.keyDown, velocity 0.82 on the beat and 0.68 between, as round 5's band passages), and the
 * band plays its Main A under it. Three takes per scene through the whole app stack, the master's
 * compressor and limiter bypassed so the parts add up: the band alone, the melody alone (the band
 * running but muted), and both (this one with the master chain on, as it is heard). Loudness: BS.1770
 * (gated) of each take.
 *
 * Gate: melody minus band >= [MIN_FRONT_LU] in every scene. The takes are written to
 * app/build/scene-balance/ for scripts/demos/scenebalance.py (masking: where in the melody's own
 * spectrum the band is louder).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class SceneBalanceTest {
    companion object { const val MIN_FRONT_LU = 2.0 }

    private lateinit var h: StudioHarness
    private val perform get() = h.vm.perform
    private val arr get() = h.vm.arranger as ArrangerControllerImpl

    @After fun cleanUp() {
        if (::h.isInitialized) {
            perform.endTaqsim()
            NativeEngine.nativeArrCommand(ArrangerApi.CMD_STOP, 0, 0)
            NativeEngine.nativeArrCommand(ArrangerApi.CMD_TUNE_CLEAR, 0, 0)
            NativeEngine.nativeLive(NativeEngine.LIVE_ALL_OFF, 0, 0, 0f)
            muteBand(false); muteMelody(false)
            h.vm.setMaster(MasterParam.MASTERING_ON, 1f)
            h.vm.setMaster(MasterParam.LIMITER_ON, 1f)
            h.render(0.1)
            h.vm.audio.stop()
        }
        studio.nigun.ui.theme.LiveUi.enabled = true
    }

    private fun muteBand(on: Boolean) { for (i in 0 until ArrangerApi.MAX_PARTS) NativeEngine.nativeSetTrackParam(ArrangerApi.FIRST_SLOT + i, TrackParam.MUTE.id, if (on) 1f else 0f) }
    private fun muteMelody(on: Boolean) = NativeEngine.nativeSetTrackParam(ArrangerApi.LIVE_SLOT, TrackParam.MUTE.id, if (on) 1f else 0f)

    /** (beat, length in beats, scale degree from the tonic) */
    private val phrase = listOf(
        Triple(0.0, 1.0, 0), Triple(1.0, 1.0, 1), Triple(2.0, 1.0, 2), Triple(3.0, 0.5, 3), Triple(3.5, 0.5, 2),
        Triple(4.0, 1.5, 4), Triple(5.5, 0.5, 3), Triple(6.0, 1.0, 2), Triple(7.0, 1.0, 1),
        Triple(8.0, 1.0, 2), Triple(9.0, 1.0, 3), Triple(10.0, 0.5, 4), Triple(10.5, 0.5, 5), Triple(11.0, 1.0, 4),
        Triple(12.0, 1.0, 3), Triple(13.0, 1.0, 2), Triple(14.0, 2.0, 1),
    )

    /** Plays the phrase at [tempo] (or only renders the same time with [play] false); returns the audio. */
    private fun take(tempo: Int, keys: List<Int>, play: Boolean): Pair<FloatArray, FloatArray> {
        val spb = 60.0 / tempo
        val events = ArrayList<Triple<Double, Int, Float>>()   // time, key (+on / -off), velocity
        for ((b, len, deg) in phrase) {
            val k = keys[deg]
            events += Triple(b * spb, k, if (b % 1.0 == 0.0) 0.82f else 0.68f)
            events += Triple((b + len * 0.95) * spb, -k, 0f)
        }
        events.sortBy { it.first }
        val total = 16 * spb + 1.0
        val L = ArrayList<FloatArray>(); val R = ArrayList<FloatArray>()
        var t = 0.0
        for ((at, k, v) in events) {
            if (at > t) { val (l, r) = h.render(at - t); L += l; R += r; t += l.size / 48000.0 }
            if (play) { if (k > 0) perform.keyDown(k, v) else perform.keyUp(-k) }
        }
        val (l, r) = h.render(total - t); L += l; R += r
        fun cat(a: List<FloatArray>) = FloatArray(a.sumOf { it.size }).also { o -> var i = 0; a.forEach { it.copyInto(o, i); i += it.size } }
        return cat(L) to cat(R)
    }

    @Test fun thePlayerIsInFrontInEveryScene() {
        h = StudioHarness()
        studio.nigun.ui.theme.LiveUi.enabled = false
        studio.nigun.instruments.SampleSetIds.all.forEach { NativeEngine.nativeLoadSampleSet(it) }
        val out = File(generateSequence(File("").absoluteFile) { it.parentFile }.first { File(it, "app/src/main/java").exists() }, "app/build/scene-balance")
        out.mkdirs()
        val report = StringBuilder("  scene                    melody-band  melody   band  (LUFS, master off)   mix (LUFS, master on)\n")
        val fails = ArrayList<String>()
        for (sc in Scenes.builtIn.filter { it.styleId != null }) {
            perform.applyScene(sc)
            h.idle()
            h.vm.setMaster(MasterParam.MASTERING_ON, 0f)
            h.vm.setMaster(MasterParam.LIMITER_ON, 0f)
            val st = arr.style!!
            if (st.chordFollow) arr.padChord(Chord(sc.root, if (sc.scale.contains("MINOR")) ChordType.MIN else ChordType.MAJ))
            arr.variation(0)
            h.idle()
            h.render(2.0)
            // the melody: the scene's scale from the tonic above middle C (two octaves of scale steps)
            val p = h.project
            val steps = p.scale.intervals
            val base = 60 + sc.root
            val keys = (0 until 8).map { d -> base + steps[d % steps.size] + 12 * (d / steps.size) }
            muteMelody(true); val band = take(sc.tempo, keys, play = true); muteMelody(false)
            muteBand(true); val mel = take(sc.tempo, keys, play = true); muteBand(false)
            // the mix as it is heard: the master chain on (its compressor and limiter)
            h.vm.setMaster(MasterParam.MASTERING_ON, 1f); h.vm.setMaster(MasterParam.LIMITER_ON, 1f); h.idle()
            val mix = take(sc.tempo, keys, play = true)
            h.vm.setMaster(MasterParam.MASTERING_ON, 0f); h.vm.setMaster(MasterParam.LIMITER_ON, 0f); h.idle()
            val lb = StyleLevelTest.lufs(band.first, band.second)
            val lm = StyleLevelTest.lufs(mel.first, mel.second)
            val lx = StyleLevelTest.lufs(mix.first, mix.second)
            report.append(String.format("  %-24s %+6.1f LU  %6.1f  %6.1f  %6.1f\n", sc.id, lm - lb, lm, lb, lx))
            if (lm - lb < MIN_FRONT_LU) fails += "${sc.id}: melody ${"%+.1f".format(lm - lb)} LU over the band"
            // (the takes with the master off are written 6 dB down: they can peak over full scale)
            for ((tag, a) in listOf("band" to band, "mel" to mel)) writeWav(File(out, "${sc.id}_$tag.wav"), a.first, a.second, 0.5f)
            writeWav(File(out, "${sc.id}_mix.wav"), mix.first, mix.second, 1f)
            perform.endTaqsim()
            arr.stop(ending = false)
            h.idle(); h.render(0.3)
            NativeEngine.nativeResetDsp()
            h.render(0.2)
        }
        println(report)
        File(out, "levels.txt").writeText(report.toString())
        assertTrue(fails.joinToString("\n"), fails.isEmpty())
    }

    private fun writeWav(f: File, l: FloatArray, r: FloatArray, gain: Float) {
        val n = l.size
        val o = java.io.DataOutputStream(java.io.BufferedOutputStream(f.outputStream()))
        fun i32(v: Int) { o.write(v and 255); o.write((v shr 8) and 255); o.write((v shr 16) and 255); o.write((v shr 24) and 255) }
        fun i16(v: Int) { o.write(v and 255); o.write((v shr 8) and 255) }
        o.writeBytes("RIFF"); i32(36 + n * 4); o.writeBytes("WAVEfmt "); i32(16); i16(1); i16(2); i32(48000); i32(48000 * 4); i16(4); i16(16)
        o.writeBytes("data"); i32(n * 4)
        for (i in 0 until n) { i16((l[i] * gain).coerceIn(-1f, 1f).times(32767).toInt()); i16((r[i] * gain).coerceIn(-1f, 1f).times(32767).toInt()) }
        o.close()
    }
}
