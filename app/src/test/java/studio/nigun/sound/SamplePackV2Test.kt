package studio.nigun.sound

import java.io.File
import kotlin.math.abs
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.sqrt
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import studio.nigun.audio.MasterParam
import studio.nigun.audio.NativeEngine
import studio.nigun.audio.TrackParam
import studio.nigun.instruments.Preset
import studio.nigun.instruments.Presets
import studio.nigun.model.Project
import studio.nigun.model.SnapshotEncoder
import studio.nigun.model.Track

/**
 * The format-2 features of the bundled packs, heard through the real engine (host build), played live:
 *  - release zones fire on note-off (piano: damper and string-stop sound; electric bass: finger noise;
 *    accordion: valves): the sound 0.35-0.8 s after note-off, against a control without the release sample;
 *  - the piano's 12 velocity layers crossfade: one note at every velocity 1..127, no level step between
 *    neighbouring velocities larger than 1.5 dB;
 *  - legato offsets: on the sustained solo instruments a tied note enters the recording past its attack
 *    (in the first 60 ms the new note is already at its sustain level, without an attack ramp or bump);
 *  - no clicks at the piano's note-off and release, or at the legato hand-over (high-frequency burst test;
 *    the bass's finger-noise release samples carry their own recorded transient, 13-24 dB by the same
 *    measure on the raw files, so they are reported, not limited).
 * Measurements are written to build/levels/sample-packs-v2.tsv; see docs/SAMPLE_SOURCES.md.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class SamplePackV2Test {
    private val sr = 48000
    private val block = 480

    private fun setup(p: Preset, extra: Map<TrackParam, Float> = emptyMap()) {
        val pack = (p.params[TrackParam.SMP_SET] ?: 0f).toInt()
        check(NativeEngine.nativeLoadSampleSet(pack)) { "pack $pack" }
        val params = p.toParamMap().toMutableMap()
        params[TrackParam.SEND_A.name] = 0f; params[TrackParam.SEND_B.name] = 0f
        params[TrackParam.VOLUME_DB.name] = 0f; params[TrackParam.PAN.name] = 0f
        params[TrackParam.REV_ON.name] = 0f; params[TrackParam.CHO_ON.name] = 0f; params[TrackParam.DLY_ON.name] = 0f
        for ((k, v) in extra) params[k.name] = v
        val track = Track(id = "t", name = p.id, type = p.trackType, slot = 0, presetId = p.id, params = params, clips = emptyList())
        NativeEngine.nativeStopTransport()
        check(NativeEngine.nativeCommitSong(SnapshotEncoder.encode(Project(id = "v2", name = "v2", tempo = 120f, tracks = listOf(track)))) == null)
        NativeEngine.nativeSetTrackParams(0, track.paramArray())
        NativeEngine.nativeLive(NativeEngine.LIVE_ALL_OFF, 0, 0, 0f)
        NativeEngine.nativeResetDsp()
    }

    /** Plays a script of live events: (time s, type, note, value); returns the mono render. */
    private fun play(seconds: Double, events: List<List<Double>>): FloatArray {
        val n = (seconds * sr).toInt() / block * block
        val out = FloatArray(n)
        val l = FloatArray(block); val r = FloatArray(block)
        var ei = 0
        val ev = events.sortedBy { it[0] }
        var i = 0
        while (i < n) {
            while (ei < ev.size && ev[ei][0] * sr <= i) {
                val e = ev[ei++]
                NativeEngine.nativeLive(e[1].toInt(), 0, e[2].toInt(), e[3].toFloat())
            }
            check(NativeEngine.nativeRenderBlock(l, r, null))
            for (k in 0 until block) out[i + k] = 0.5f * (l[k] + r[k])
            i += block
        }
        NativeEngine.nativeLive(NativeEngine.LIVE_ALL_OFF, 0, 0, 0f)
        return out
    }

    private fun on(t: Double, note: Int, v: Double) = listOf(t, NativeEngine.LIVE_NOTE_ON.toDouble(), note.toDouble(), v)
    private fun off(t: Double, note: Int) = listOf(t, NativeEngine.LIVE_NOTE_OFF.toDouble(), note.toDouble(), 0.0)

    private fun db(x: Double) = 20 * log10(max(x, 1e-12))
    private fun rms(x: FloatArray, a: Int, b: Int): Double { var s = 0.0; for (i in a until b) s += x[i] * x[i]; return sqrt(s / max(1, b - a)) }

    private fun d2(x: FloatArray): FloatArray { val o = FloatArray(x.size); for (i in 1 until x.size - 1) o[i] = x[i + 1] - 2 * x[i] + x[i - 1]; return o }

    /** Click test: second-difference energy of the 2 ms around t against the median 2 ms window of the
     *  100 ms before and after (dB). A click is +12 dB or more. */
    private fun clickDb(x: FloatArray, t: Double): Double {
        val c = (t * sr).toInt(); val w = (0.002 * sr).toInt()
        fun e(a: Int): Double { var s = 0.0; for (i in a until a + w) { val d = x[i + 1] - 2 * x[i] + x[i - 1]; s += d * d }; return s / w }
        val ref = (-50..50).filter { abs(it) > 2 }.map { e(c + it * w) }.sorted()
        return 10 * log10(e(c - w / 2) / max(ref[ref.size / 2], 1e-20))
    }

    @Test fun releaseZonesFireCrossfadesAreSmoothLegatoSkipsTheAttack() {
        NativeEngine.nativeCreate()
        for ((m, v) in listOf(MasterParam.MASTERING_ON to 0f, MasterParam.LIMITER_ON to 0f, MasterParam.METRONOME_ON to 0f,
            MasterParam.TEMPO to 120f, MasterParam.MASTER_VOLUME_DB to 0f)) NativeEngine.nativeSetMasterParam(m.id, v)
        val report = StringBuilder()
        val failures = ArrayList<String>()

        // ---- release zones, each against a control without the release sample, both measured as the level
        // after note-off against the 100 ms before it (the attack voice's own release is the same in both):
        //  - piano: the same note held 0.4 s and held so long (4.6-6 s) that its rtDecay (8-9 dB per second
        //    held) has silenced the release sample, 0.35-0.8 s after note-off (the string sound after the damper);
        //  - electric bass and accordion (short finger / valve noises, no rtDecay for the accordion): a pack of
        //    the same kind without release zones (upright bass, tenor sax), both with a 20 ms release so the
        //    note itself is gone, 80-300 ms after note-off.
        fun residual(id: String, note: Int, hold: Double, from: Double, to: Double, hf: Boolean = false, ampR: Float = 0.12f): Pair<Double, Double> {
            setup(Presets.byId(id)!!, mapOf(TrackParam.AMP_R to ampR))
            val x = play(hold + 1.2, listOf(on(0.1, note, 0.8), off(0.1 + hold, note)))
            val c = ((0.1 + hold) * sr).toInt()
            val sig = if (hf) d2(x) else x
            val r = db(rms(sig, c + (from * sr).toInt(), c + (to * sr).toInt())) - db(rms(sig, c - (0.1 * sr).toInt(), c))
            return r to clickDb(x, 0.1 + hold + 0.01)
        }
        for ((note, long) in listOf(60 to 6.0, 45 to 6.0, 79 to 4.6)) {
            val (short, click) = residual("piano.grand", note, 0.4, 0.35, 0.8)
            val (ctl, _) = residual("piano.grand", note, long, 0.35, 0.8)
            report.append("release\tpiano.grand\t$note\t0.35-0.8 s after note-off: held 0.4 s ${"%+.1f".format(short)} dB; " +
                "held ${long} s (release silenced by rtDecay) ${"%+.1f".format(ctl)} dB\tclick ${"%+.1f".format(click)} dB\n")
            if (short < ctl + 6) failures += "piano $note: no release sample at note-off ($short vs $ctl dB)"
            if (click > 12) failures += "piano $note: click at the release ($click dB)"
        }
        for ((id, ctlId, note) in listOf(Triple("bass.finger", "bass.upright", 40), Triple("bass.finger", "bass.upright", 52),
                Triple("wind.accordion", "wind.sax", 64))) {
            val (rel, click) = residual(id, note, 0.6, 0.08, 0.3, ampR = 0.02f)
            val (ctl, ctlClick) = residual(ctlId, note, 0.6, 0.08, 0.3, ampR = 0.02f)
            report.append("release\t$id\t$note\t80-300 ms after note-off (AMP_R 0.02 s) ${"%+.1f".format(rel)} dB ($ctlId, no release zones: " +
                "${"%+.1f".format(ctl)} dB)\tclick ${"%+.1f".format(click)} dB\n")
            report.append("\t\t\t(control's note-off: click ${"%+.1f".format(ctlClick)} dB; the release noise is itself a finger or valve transient)\n")
            if (rel < ctl + 6) failures += "$id $note: no release sample at note-off ($rel vs $ctl dB)"
        }

        // ---- piano velocity crossfades: one note at every velocity, level of 20-150 ms
        for (note in listOf(48, 60, 72)) {
            val p = Presets.byId("piano.grand")!!
            setup(p)
            val lv = DoubleArray(127)
            val evs = ArrayList<List<Double>>()
            for (v in 1..127) { val t = (v - 1) * 0.25 + 0.05; evs += on(t, note, v / 127.0); evs += off(t + 0.2, note) }
            val x = play(127 * 0.25 + 0.3, evs)
            for (v in 1..127) {
                val t = (v - 1) * 0.25 + 0.05
                lv[v - 1] = db(rms(x, ((t + 0.02) * sr).toInt(), ((t + 0.15) * sr).toInt()))
            }
            var worst = 0.0; var worstV = 0
            for (v in 1 until 127) { val d = abs(lv[v] - lv[v - 1]); if (d > worst) { worst = d; worstV = v + 1 } }
            report.append("crossfade\tpiano.grand\t$note\tlargest level step between neighbouring velocities ${"%.2f".format(worst)} dB (at $worstV); " +
                "range ${"%.1f".format(lv.first())} .. ${"%.1f".format(lv.last())} dB\n")
            if (worst > 1.5) failures += "piano $note: level step ${"%.2f".format(worst)} dB at velocity $worstV"
        }

        // ---- legato: the tied note does not re-attack (peak of the first 60 ms against its sustain)
        for ((id, a, b) in listOf(Triple("str.violin", 64, 67), Triple("str.cello.solo", 48, 50), Triple("wind.clarinet.sampled", 62, 65),
                Triple("wind.sax", 55, 57), Triple("wind.trumpet", 64, 67), Triple("wind.altosax", 62, 64), Triple("wind.accordion", 60, 62))) {
            val p = Presets.byId(id)!!
            val ratio = DoubleArray(2); var click = 0.0
            for (legato in 0..1) {
                setup(p, mapOf(TrackParam.MONO to 1f, TrackParam.LFO_PITCH to 0f))
                val evs = if (legato == 1) listOf(on(0.1, a, 0.7), on(1.0, b, 0.7), off(1.02, a), off(2.0, b))
                          else listOf(on(0.1, a, 0.7), off(0.8, a), on(1.0, b, 0.7), off(2.0, b))
                val x = play(2.2, evs)
                val c = (1.0 * sr).toInt(); val w = (0.005 * sr).toInt()
                var pk = 0.0
                var k = c; while (k < c + (0.06 * sr).toInt()) { pk = max(pk, rms(x, k, k + w)); k += w }
                // reference: the highest 5 ms level of the two notes' sustains (the old one before the change, the
                // new one after), so the notes' own swells and tremolo are not counted as an attack
                fun peak5(a: Double, b: Double): Double { var m = 0.0; var j = (a * sr).toInt(); while (j < (b * sr).toInt()) { m = max(m, rms(x, j, j + w)); j += w }; return m }
                val sus = max(peak5(1.4, 1.8), peak5(0.5, 0.995))
                ratio[legato] = pk / sus
                if (legato == 1) click = (0..12).maxOf { clickDb(x, 1.0 + it * 0.005) }
            }
            report.append("legato\t$id\t$a->$b\tfirst 60 ms peak / sustain: legato ${"%.2f".format(ratio[1])}, detached ${"%.2f".format(ratio[0])}\t" +
                "click ${"%+.1f".format(click)} dB\n")
            // skipping the attack: the tied note is at its sustain level at once (no attack ramp, which a
            // detached note shows), and no new attack bump (the hand-over of two correlated recordings may add
            // up to ~2 dB while both sound: allowed up to 1.3 x)
            if (ratio[1] > 1.3) failures += "$id: legato note re-attacks (${ratio[1]} x sustain)"
            if (ratio[1] < 0.6) failures += "$id: legato note starts with an attack ramp (${ratio[1]} x sustain)"
            if (click > 12) failures += "$id: click at the legato hand-over ($click dB)"
        }
        val dir = File("build/levels").apply { mkdirs() }
        File(dir, "sample-packs-v2.tsv").writeText(report.toString())
        println(report)
        assertTrue(failures.joinToString("\n"), failures.isEmpty())
    }
}
