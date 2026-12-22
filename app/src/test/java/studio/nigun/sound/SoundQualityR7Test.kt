package studio.nigun.sound

import java.io.File
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.sin
import kotlin.math.sqrt
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import studio.nigun.audio.MasterParam
import studio.nigun.audio.NativeEngine
import studio.nigun.audio.TrackParam
import studio.nigun.instruments.Presets
import studio.nigun.model.Clip
import studio.nigun.model.ClipKind
import studio.nigun.model.Project
import studio.nigun.model.SnapshotEncoder
import studio.nigun.model.Track

/**
 * Round 7 (docs/SOUND_R7.md): the sound of the existing presets, measured through the real engine
 * (host build, same JNI as on the phone) on R7ProbeSpec's probes, sends and master chain off. The same
 * measurements, offline on any engine build, are scripts/demos/r7audit.py; the table this test writes
 * (build/sound-r7/quality.tsv) is the "after" column of SOUND_R7.md.
 *
 * Gates (each one a defect measured on v0.1.32 and fixed this round):
 *  - the touch changes the tone: a soft note (velocity 0.3) is darker than a hard one (1.0) on the
 *    recorded packs with one dynamic and on the reed clarinets (v0.1.32: centroid ratio 0.88-1.05;
 *    the multi-layer recordings of piano, violin and cello measure 1.17-1.22);
 *  - eight identical strokes are not identical on the recorded instruments (v0.1.32: 0.20-0.27 dB
 *    between them, a machine) and not wildly different on the plucked models (oud.turkish: hit levels
 *    2.7 dB standard deviation, 7.8 dB from the softest to the loudest);
 *  - the reed clarinet's upper mids sit where the recorded clarinet's do (v0.1.32: 3.8 dB more
 *    2-5 kHz on the same notes).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class SoundQualityR7Test {
    private val sr = 48000
    private val slot = 40   // a slot no project uses (see InstrumentDistinctnessTest)

    private fun render(id: String, probe: String): FloatArray {
        val p = Presets.byId(id)!!
        val pr = when (probe) {
            "bowstart" -> R7ProbeSpec.bowStart(p)
            "stat" -> R7ProbeSpec.pluckStat()
            else -> R7ProbeSpec.probes(p).first { it.name == probe }
        }
        val pack = (p.params[TrackParam.SMP_SET] ?: 0f).toInt()
        if (pack > 0) check(NativeEngine.nativeLoadSampleSet(pack)) { "pack $pack" }
        val params = p.toParamMap().toMutableMap()
        params[TrackParam.SEND_A.name] = 0f; params[TrackParam.SEND_B.name] = 0f
        params[TrackParam.VOLUME_DB.name] = 0f; params[TrackParam.PAN.name] = 0f
        val track = Track(id = "t", name = id, type = p.trackType, slot = slot, presetId = id, params = params,
            clips = listOf(Clip("c", ClipKind.MIDI, 0L, 200000L, notes = pr.notes)))
        val project = Project(id = "r7", name = "r7", tempo = 120f, tracks = listOf(track))
        NativeEngine.nativeStopTransport()
        check(NativeEngine.nativeCommitSong(SnapshotEncoder.encode(project)) == null)
        NativeEngine.nativeSetTrackParams(slot, track.paramArray())
        NativeEngine.nativeResetDsp()
        NativeEngine.nativePlay(0.0, 0)
        val block = 480
        val n = (pr.seconds * sr).toInt() / block * block
        val out = FloatArray(n)
        val l = FloatArray(block); val r = FloatArray(block)
        var i = 0
        while (i < n) {
            check(NativeEngine.nativeRenderBlock(l, r, null))
            for (k in 0 until block) out[i + k] = 0.5f * (l[k] + r[k])
            i += block
        }
        NativeEngine.nativeStopTransport()
        return out
    }

    // ---------------------------------------------------------------- analysis (as r7audit.py)
    private fun fft(re: DoubleArray, im: DoubleArray) {
        val n = re.size
        var j = 0
        for (i in 1 until n) {
            var bit = n shr 1
            while (j and bit != 0) { j = j xor bit; bit = bit shr 1 }
            j = j xor bit
            if (i < j) { var t = re[i]; re[i] = re[j]; re[j] = t; t = im[i]; im[i] = im[j]; im[j] = t }
        }
        var len = 2
        while (len <= n) {
            val ang = -2 * PI / len
            val wr = cos(ang); val wi = sin(ang)
            var i = 0
            while (i < n) {
                var cr = 1.0; var ci = 0.0
                for (k in 0 until len / 2) {
                    val a = i + k + len / 2
                    val ar = re[a] * cr - im[a] * ci; val ai = re[a] * ci + im[a] * cr
                    re[a] = re[i + k] - ar; im[a] = im[i + k] - ai
                    re[i + k] += ar; im[i + k] += ai
                    val ncr = cr * wr - ci * wi; ci = cr * wi + ci * wr; cr = ncr
                }
                i += len
            }
            len = len shl 1
        }
    }

    /** Average power spectrum, Hann frames of [N], hop N/2, over [from, to). */
    private fun ltas(x: FloatArray, from: Int, to: Int, N: Int): DoubleArray {
        val acc = DoubleArray(N / 2 + 1)
        val win = DoubleArray(N) { 0.5 - 0.5 * cos(2 * PI * it / N) }
        var s = from; var frames = 0
        while (s + N <= minOf(to, x.size)) {
            val re = DoubleArray(N) { x[s + it] * win[it] }; val im = DoubleArray(N)
            fft(re, im)
            for (k in acc.indices) acc[k] += re[k] * re[k] + im[k] * im[k]
            frames++; s += N / 2
        }
        if (frames == 0) {   // shorter than one frame: zero-padded
            val re = DoubleArray(N) { if (from + it < minOf(to, x.size)) x[from + it] * win[it] else 0.0 }; val im = DoubleArray(N)
            fft(re, im); for (k in acc.indices) acc[k] = re[k] * re[k] + im[k] * im[k]; frames = 1
        }
        for (k in acc.indices) acc[k] /= frames.toDouble()
        return acc
    }
    private fun db(p: Double) = 10 * log10(max(p, 1e-20))
    private fun band(s: DoubleArray, N: Int, lo: Double, hi: Double): Double {
        var e = 0.0
        for (k in s.indices) { val f = k * sr.toDouble() / N; if (f >= lo && f < hi) e += s[k] }
        return e
    }
    private fun thirds(x: FloatArray, from: Int, to: Int): DoubleArray {
        val N = 2048
        val s = ltas(x, from, to, N)
        val out = ArrayList<Double>()
        var fc = 100.0
        while (fc < 12000) { out += db(band(s, N, fc / Math.pow(2.0, 1 / 6.0), fc * Math.pow(2.0, 1 / 6.0))); fc *= Math.pow(2.0, 1 / 3.0) }
        return out.toDoubleArray()
    }
    private fun meanSq(x: FloatArray, a: Int, b: Int): Double { var e = 0.0; for (i in a until b) e += x[i].toDouble() * x[i]; return e / (b - a) }

    /** Levels (dB) of partials 1-6 of [f0] in [a, b): peak within +-3 % in a 65536-point zero-padded Hann spectrum. */
    private fun partials(x: FloatArray, a: Int, b: Int, f0: Double): DoubleArray {
        val N = 65536
        val re = DoubleArray(N); val im = DoubleArray(N)
        val len = b - a
        for (i in 0 until len) re[i] = x[a + i] * (0.5 - 0.5 * cos(2 * PI * i / len))
        fft(re, im)
        return DoubleArray(6) { h ->
            var m = 1e-30
            val lo = ((h + 1) * f0 * 0.97 * N / sr).toInt(); val hi = ((h + 1) * f0 * 1.03 * N / sr).toInt()
            for (k in lo..minOf(hi, N / 2)) m = max(m, re[k] * re[k] + im[k] * im[k])
            10 * log10(m)
        }
    }
    /** Strokes of R7ProbeSpec.bowStart whose period has halved 80-300 ms after the onset (see scripts/demos/r7bowstart.py). */
    private fun octaveStrokes(id: String): Int {
        val x = render(id, "bowstart")
        val pr = R7ProbeSpec.bowStart(Presets.byId(id)!!)
        var bad = 0
        for (n in pr.notes) {
            val t0 = n.start / (2.0 * studio.nigun.model.PPQ)
            val h = partials(x, ((t0 + 0.08) * sr).toInt(), ((t0 + 0.30) * sr).toInt(), 440.0 * Math.pow(2.0, (n.pitch - 69) / 12.0))
            val p = h.map { Math.pow(10.0, it / 10) }
            val oddEven = 10 * log10((p[0] + p[2] + p[4]) / (p[1] + p[3] + p[5]))
            if (h[0] - h[1] < -10 && oddEven < -10) bad++
        }
        return bad
    }

    data class Rep(val specVarDb: Double, val levelSdDb: Double)
    /** Eight identical hits 0.5 s apart: spectral variation (mean std of third-octave levels) and level spread. */
    private fun repeats(x: FloatArray): Rep {
        val w = (0.15 * sr).toInt()
        val specs = (0 until 8).map { thirds(x, it * sr / 2, it * sr / 2 + w) }
        val lev = (0 until 8).map { db(meanSq(x, it * sr / 2, it * sr / 2 + w)) }
        val mean = DoubleArray(specs[0].size) { b -> specs.sumOf { it[b] } / 8 }
        val top = mean.max()
        var acc = 0.0; var nb = 0
        for (b in mean.indices) if (mean[b] > top - 40) {
            val m = mean[b]; acc += sqrt(specs.sumOf { (it[b] - m) * (it[b] - m) } / 8); nb++
        }
        val lm = lev.average()
        return Rep(acc / nb, sqrt(lev.sumOf { (it - lm) * (it - lm) } / 8))
    }
    private fun centroid(x: FloatArray, a: Int, b: Int): Double {
        val N = 4096; val s = ltas(x, a, b, N)
        var num = 0.0; var den = 0.0
        for (k in s.indices) { num += k * sr.toDouble() / N * s[k]; den += s[k] }
        return num / max(den, 1e-20)
    }
    private fun velRatio(x: FloatArray) = centroid(x, (1.5 * sr).toInt(), (1.9 * sr).toInt()) / centroid(x, 0, (0.4 * sr).toInt())
    private fun harsh(x: FloatArray): Double {
        val N = 4096; val s = ltas(x, 0, x.size, N)
        return db(band(s, N, 2000.0, 5000.0)) - db(band(s, N, 200.0, 2000.0))
    }

    @Test fun theSoundOfThePresets() {
        NativeEngine.nativeCreate()
        // one engine per test process: a loop, a running band or a maqam tuning left by an earlier test would
        // wrap or retune these probes (some are 25-40 s long)
        NativeEngine.nativeSetLoop(false, 0L, 0L)
        NativeEngine.nativeArrCommand(studio.nigun.arranger.ArrangerApi.CMD_STOP, 0, 0)
        NativeEngine.nativeArrCommand(studio.nigun.arranger.ArrangerApi.CMD_TUNE_CLEAR, 0, 0)
        for ((m, v) in listOf(MasterParam.MASTERING_ON to 0f, MasterParam.LIMITER_ON to 0f, MasterParam.METRONOME_ON to 0f,
            MasterParam.TEMPO to 120f, MasterParam.MASTER_VOLUME_DB to 0f)) NativeEngine.nativeSetMasterParam(m.id, v)
        val table = StringBuilder("preset\trepvar dB\treplev dB\tvelcent\tharsh dB\n")
        val rep = HashMap<String, Rep>(); val vel = HashMap<String, Double>(); val hr = HashMap<String, Double>()
        for (id in R7ProbeSpec.presets) {
            val p = Presets.byId(id)!!
            rep[id] = repeats(render(id, "rep"))
            if (R7ProbeSpec.probes(p).any { it.name == "vel" }) {
                vel[id] = velRatio(render(id, "vel"))
                hr[id] = harsh(render(id, "phrase"))
            }
            table.append("$id\t${"%.2f".format(rep[id]!!.specVarDb)}\t${"%.2f".format(rep[id]!!.levelSdDb)}\t" +
                "${vel[id]?.let { "%.2f".format(it) } ?: "-"}\t${hr[id]?.let { "%.1f".format(it) } ?: "-"}\n")
        }
        File("build/sound-r7").apply { mkdirs() }.resolve("quality.tsv").writeText(table.toString())
        println(table)
        val fails = ArrayList<String>()
        // the touch's tone: one-dynamic recordings and the reed clarinets brighten with velocity
        for (id in listOf("qanun.recorded", "wind.accordion", "wind.clarinet", "klezmer.clarinet", "str.ensemble", "str.slow"))
            if (vel[id]!! < 1.1) fails += "$id: centroid ratio velocity 1.0 / 0.3 = ${"%.2f".format(vel[id])} (want >= 1.1)"
        // repeats: a recording played eight times at one velocity is not the same eight times ...
        for (id in listOf("piano.grand", "str.violin", "str.ensemble", "gtr.nylon", "qanun.recorded", "ney.recorded", "wind.clarinet.sampled"))
            if (rep[id]!!.specVarDb !in 0.3..1.5) fails += "$id: repeat variation ${"%.2f".format(rep[id]!!.specVarDb)} dB (want 0.3-1.5)"
        // ... and a plucked model's identical strokes stay within a player's control
        for (id in listOf("world.oud", "oud.turkish", "world.qanun"))
            if (rep[id]!!.levelSdDb > 1.9) fails += "$id: level spread of 8 identical strokes ${"%.2f".format(rep[id]!!.levelSdDb)} dB (want <= 1.9; v0.1.32 2.7)"
        // the clarinet reed model's upper mids where the recorded clarinet's are
        val d = hr["wind.clarinet"]!! - hr["wind.clarinet.sampled"]!!
        if (kotlin.math.abs(d) > 2.0) fails += "wind.clarinet: 2-5 kHz ${"%.1f".format(d)} dB from the recorded clarinet (want within 2)"
        // second pass: the bowed model never speaks its octave at the start (36 strokes per preset: 6 pitches x
        // velocity 0.4 / 0.6 / 0.8, on a silent and on a ringing string; v0.1.32: 2-5 on five presets), and
        // eight identical strokes stay within 1.2 dB (v0.1.32: up to 2.7)
        val bowTable = StringBuilder("preset\toctave strokes of 36\tlevel spread dB\n")
        for (id in R7ProbeSpec.bowedPresets) {
            val oct = octaveStrokes(id)
            val sd = rep[id]?.levelSdDb ?: repeats(render(id, "rep")).levelSdDb
            bowTable.append("$id\t$oct\t${"%.2f".format(sd)}\n")
            if (oct > 0) fails += "$id: $oct of 36 strokes speak the octave"
            if (sd > 1.2) fails += "$id: level spread of 8 identical strokes ${"%.2f".format(sd)} dB (want <= 1.2)"
        }
        File("build/sound-r7/bowed.tsv").writeText(bowTable.toString())
        println(bowTable)
        // second pass: the ouds' 2-5 kHz over 39 strokes stays where round 6 fitted it (v0.1.32, measured by
        // scripts/demos/r7audit-style LTAS on the same probe rendered by v0.1.32's engine: docs/SOUND_R7.md)
        val oudRef = mapOf("world.oud" to -24.92, "oud.turkish" to -4.60, "oud.iraqi" to -33.49, "oud.taqsim" to -22.54)
        val oudTable = StringBuilder("preset\t2-5 kHz re 200 Hz-2 kHz, 39 strokes (dB)\tv0.1.32\n")
        for ((id, ref) in oudRef) {
            val h = harsh(render(id, "stat"))
            oudTable.append("$id\t${"%.2f".format(h)}\t$ref\n")
            if (kotlin.math.abs(h - ref) > 0.35) fails += "$id: 2-5 kHz ${"%.2f".format(h)} dB, v0.1.32 $ref (want within 0.35)"
        }
        File("build/sound-r7/ouds.tsv").writeText(oudTable.toString())
        println(oudTable)
        assertTrue(fails.joinToString("\n"), fails.isEmpty())
    }
}
