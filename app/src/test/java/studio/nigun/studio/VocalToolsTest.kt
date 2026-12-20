package studio.nigun.studio

import java.io.File
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.double
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import studio.nigun.audio.NativeEngine
import studio.nigun.edit.VocalTools
import studio.nigun.edit.VocalTools.Harmony
import studio.nigun.export.WavFormat
import studio.nigun.model.Descent
import studio.nigun.model.Project
import studio.nigun.model.ScaleType

/**
 * The studio's vocal tools, measured on the audio they write: pitch correction into the maqam (Rast's
 * E half-flat at its own 354.6 c, the descending B-flat on a falling line), with the vibrato removed
 * (hard) or kept (natural), and harmony voices whose intervals are measured against the scale.
 *
 * Inputs: a synthetic singer made here (harmonics under fixed vowel formants, vibrato, deliberate
 * intonation errors, a scoop into each note) and the hum-to-song worker's synthetic Rast hum with its
 * ground truth (app/src/test/resources/hum, README there), plus the real CC0 hum (no ground truth: the
 * spread around the nearest semitone is reported before and after).
 * Pitch is measured by tracking the written file again with the engine's pYIN tracker.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class VocalToolsTest {
    private val res = File("src/test/resources/hum")
    private val work = File("build/vocal").apply { mkdirs() }
    private val audioOut = File("build/vocal/demo").apply { mkdirs() }

    private fun project(scale: ScaleType, root: Int, descent: Descent = Descent.AUTO) =
        Project(id = "t", name = "t", scale = scale, keyRoot = root, descent = descent)

    // ------------------------------------------------------------------ synthetic singer
    data class Sung(val midi: Double, val seconds: Double, val errorCents: Double)

    /** Additive voice: harmonics of f0 shaped by the formants of "ah" (730, 1090, 2440 Hz), 1/k tilt. */
    private fun sing(notes: List<Sung>, vibratoCents: Double = 45.0, rate: Int = 48000, gap: Double = 0.06): FloatArray {
        val total = notes.sumOf { it.seconds + gap } + 0.3
        val n = (total * rate).toInt()
        val out = FloatArray(n)
        val formants = listOf(Triple(730.0, 90.0, 1.0), Triple(1090.0, 110.0, 0.5), Triple(2440.0, 160.0, 0.25))
        fun env(f: Double) = formants.sumOf { (fc, bw, g) -> g / (1 + ((f - fc) / bw).pow(2)) } + 0.02
        var t0 = 0.15
        val phases = DoubleArray(60)
        for (note in notes) {
            val a = (t0 * rate).toInt(); val b = ((t0 + note.seconds) * rate).toInt()
            for (i in a until minOf(b, n)) {
                val t = (i - a).toDouble() / rate
                val scoop = -60.0 * exp(-t / 0.05)                         // slides up into the note
                val vib = vibratoCents * sin(2 * PI * 5.5 * t) * minOf(1.0, t / 0.25)
                val f0 = 440.0 * 2.0.pow((note.midi + (note.errorCents + scoop + vib) / 100.0 - 69) / 12)
                val amp = minOf(1.0, t / 0.03) * minOf(1.0, (note.seconds - t) / 0.04)
                var s = 0.0
                for (k in 1..60) {
                    val fk = f0 * k
                    if (fk > 5000) break
                    phases[k - 1] += 2 * PI * fk / rate
                    s += env(fk) / k * sin(phases[k - 1])
                }
                out[i] = (0.25 * amp * s).toFloat()
            }
            t0 += note.seconds + gap
        }
        return out
    }

    private fun writeWav(f: File, x: FloatArray, rate: Int = 48000) {
        val bb = ByteBuffer.allocate(44 + x.size * 2).order(ByteOrder.LITTLE_ENDIAN)
        bb.put("RIFF".toByteArray()); bb.putInt(36 + x.size * 2); bb.put("WAVE".toByteArray())
        bb.put("fmt ".toByteArray()); bb.putInt(16); bb.putShort(1); bb.putShort(1); bb.putInt(rate); bb.putInt(rate * 2); bb.putShort(2); bb.putShort(16)
        bb.put("data".toByteArray()); bb.putInt(x.size * 2)
        for (v in x) bb.putShort((v.coerceIn(-1f, 1f) * 32767).toInt().toShort())
        f.writeBytes(bb.array())
    }

    private fun readMono(f: File): FloatArray {
        val info = WavFormat.read(f)!!
        RandomAccessFile(f, "r").use { r ->
            r.seek(info.dataOffset)
            val b = ByteArray(info.dataBytes.toInt()); r.readFully(b)
            val bb = ByteBuffer.wrap(b).order(ByteOrder.LITTLE_ENDIAN)
            val frameBytes = info.channels * info.bits / 8
            return FloatArray(b.size / frameBytes) {
                var acc = 0f
                repeat(info.channels) { acc += if (info.bits == 32) bb.float else bb.short / 32768f }
                acc / info.channels
            }
        }
    }

    /** Pitch track (fractional MIDI per 10 ms frame, NaN unvoiced). */
    private fun track(f: File): DoubleArray {
        val a = NativeEngine.nativeTrackPitchFile(f.absolutePath, 0.01f)!!
        val n = a[1].toInt()
        return DoubleArray(n) { i -> val hz = a[2 + i * 4]; if (hz > 0) 69 + 12 * ln(hz / 440.0) / ln(2.0) else Double.NaN }
    }

    private fun median(v: List<Double>) = v.sorted().let { if (it.isEmpty()) Double.NaN else it[it.size / 2] }
    private fun std(v: List<Double>): Double { val m = v.average(); return sqrt(v.sumOf { (it - m) * (it - m) } / v.size) }

    /** Frames of the middle of a note (from 30 % to 85 % of it: past the scoop, before the release). */
    private fun mid(p: DoubleArray, onset: Double, dur: Double) =
        ((onset + 0.3 * dur) / 0.01).toInt().coerceAtLeast(0).let { a -> (a until ((onset + 0.85 * dur) / 0.01).toInt().coerceAtMost(p.size)).map { p[it] }.filter { !it.isNaN() } }

    /** Two whole vibrato cycles (5.5 Hz) from 30 % into the note: their mean is the note's centre. */
    private fun cycles(p: DoubleArray, onset: Double, dur: Double): List<Double> {
        val a = ((onset + 0.3 * dur) / 0.01).toInt()
        return (a until minOf(p.size, a + Math.round(2 / 5.5 / 0.01).toInt())).map { p[it] }.filter { !it.isNaN() }
    }

    private fun onsets(notes: List<Sung>, gap: Double = 0.06): List<Pair<Double, Double>> {
        var t = 0.15
        return notes.map { n -> (t to n.seconds).also { t += n.seconds + gap } }
    }

    // ------------------------------------------------------------------ tests
    @Test fun correctionLandsOnTheMaqamDegreesWithItsOwnCents() {
        val p = project(ScaleType.MAQAM_RAST, 0)
        val cents = p.tuning()
        fun deg(m: Int) = m + cents[m % 12] / 100.0
        // a Rast line up to C5 and down again: E half-flat up, B half-flat up, B-flat coming down
        val line = listOf(60 to 18.0, 62 to -32.0, 64 to 30.0, 65 to -25.0, 67 to 22.0, 69 to -35.0, 71 to 28.0, 72 to -20.0,
            70 to 15.0 /* B-flat coming down, sung sharp: toward B half-flat */, 69 to 25.0, 67 to -30.0, 65 to 20.0, 64 to -28.0, 62 to 24.0, 60 to -15.0)
        val notes = line.map { (m, e) -> Sung(deg(m), 0.55, e) }
        val src = File(work, "rast-line.wav"); writeWav(src, sing(notes))
        val before = track(src)
        val spans = onsets(notes)
        println("Rast line on C, every note sung off by 15-35 c with +-45 c vibrato and a scoop:")
        for ((label, speed, vib) in listOf(Triple("hard", 0f, 0f), Triple("natural", 80f, 1f))) {
            val out = File(work, "rast-line-$label.wav")
            val rep = VocalTools.correct(p, src, out, 1f, speed, vib)!!
            val after = track(out)
            val errs = ArrayList<Double>(); val vibIn = ArrayList<Double>(); val vibOut = ArrayList<Double>()
            notes.forEachIndexed { i, n ->
                val (on, dur) = spans[i]
                val b = cycles(before, on, dur); val a = cycles(after, on, dur)
                val e = (a.average() - n.midi) * 100
                errs += abs(e); vibIn += std(b) * 100; vibOut += std(a) * 100
                if (label == "hard" && (i == 2 || i == 6 || i == 8)) println(String.format("  %-8s note %2d target %.3f: sung %+5.1f c -> %+5.1f c", label, i, n.midi, (b.average() - n.midi) * 100, e))
            }
            println(String.format("  %-8s notes %d (engine), median |error| %.1f c (max %.1f), vibrato sd in %.1f c -> out %.1f c; engine says %.1f c -> %.1f c",
                label, rep.notes, median(errs), errs.max(), vibIn.average(), vibOut.average(), rep.errorBeforeCents, rep.errorAfterCents))
            assertTrue("$label: median error ${median(errs)}", median(errs) < 6.0)
            assertTrue("$label: worst note ${errs.max()}", errs.max() < 15.0)
            if (label == "hard") assertTrue("hard flattens the vibrato", vibOut.average() < 0.45 * vibIn.average())
            else assertTrue("natural keeps the vibrato", vibOut.average() > 0.7 * vibIn.average())
        }
        // the B-flat going down stayed B-flat (the descending form), the B going up stayed B half-flat
        val hard = track(File(work, "rast-line-hard.wav"))
        val bUp = cycles(hard, spans[6].first, spans[6].second).average(); val bDown = cycles(hard, spans[8].first, spans[8].second).average()
        println(String.format("  B up -> %.3f (B half-flat %.3f), B down -> %.3f (B-flat %.3f)", bUp, deg(71), bDown, deg(70)))
        assertEquals(deg(71), bUp, 0.08)
        assertEquals(deg(70), bDown, 0.08)
        // an independent meter (a fine Goertzel scan of the fundamental, not the engine's tracker) on the hard
        // output: every note's steady middle against its degree
        val hardWav = readMono(File(work, "rast-line-hard.wav"))
        val indep = notes.mapIndexed { i, n ->
            val (on, dur) = spans[i]
            val seg = hardWav.copyOfRange(((on + 0.3 * dur) * 48000).toInt(), ((on + 0.8 * dur) * 48000).toInt())
            studio.nigun.maqam.PitchMeter.cents(studio.nigun.maqam.PitchMeter.hz(seg, studio.nigun.maqam.PitchMeter.midiHz(n.midi)), studio.nigun.maqam.PitchMeter.midiHz(n.midi))
        }
        println("  hard, independent meter (c from the degree): " + indep.joinToString(" ") { String.format("%+.1f", it) })
        assertTrue("independent meter: ${indep.maxOf { abs(it) }}", indep.all { abs(it) < 3.0 })
        // and E half-flat is not E or E-flat
        val e = cycles(hard, spans[2].first, spans[2].second).average()
        assertEquals(deg(64), e, 0.06)
    }

    @Test fun correctionOnTheHumWorkersRastHumAndTheRealHum() {
        val js = Json.parseToJsonElement(File(res, "rast-hum-synthetic.json").readText()).jsonObject
        val p = project(ScaleType.MAQAM_RAST, js["root"]!!.jsonPrimitive.int)
        val src = File(res, "rast-hum-synthetic.wav")
        val out = File(work, "rast-hum-corrected.wav")
        VocalTools.correct(p, src, out, 1f, 20f, 0.3f)!!
        val b = track(src); val a = track(out)
        val before = ArrayList<Double>(); val after = ArrayList<Double>(); val eHalfFlat = ArrayList<Double>()
        for (n in js["notes"]!!.jsonArray) {
            val o = n.jsonObject
            val target = o["midi"]!!.jsonPrimitive.int + o["cents"]!!.jsonPrimitive.double / 100
            val on = o["onset"]!!.jsonPrimitive.double; val dur = o["dur"]!!.jsonPrimitive.double
            val mb = median(mid(b, on, dur)); val ma = median(mid(a, on, dur))
            if (mb.isNaN() || ma.isNaN()) continue
            before += abs(mb - target) * 100; after += abs(ma - target) * 100
            if (o["name"]!!.jsonPrimitive.content == "E-") eHalfFlat += (ma - target) * 100
        }
        println(String.format("Rast hum (synthetic, singer 14 c sharp): %d notes, median |error| %.1f c -> %.1f c, E half-flat after: %s",
            before.size, median(before), median(after), eHalfFlat.joinToString { String.format("%+.1f", it) }))
        assertTrue(median(after) < 6.0 && median(after) < median(before))
        assertTrue(eHalfFlat.isNotEmpty() && eHalfFlat.all { abs(it) < 12 })

        // the real CC0 hum: no ground truth, so correct it to the twelve semitones and report the spread
        val real = File(res, "real-hum-cc0-183565.wav")
        val chrom = project(ScaleType.CHROMATIC, 0)
        val realOut = File(work, "real-hum-corrected.wav")
        val rep = VocalTools.correct(chrom, real, realOut, 1f, 20f, 0f)!!
        fun spread(x: DoubleArray) = x.filter { !it.isNaN() }.map { abs(it - Math.round(it)) * 100 }
        val sb = spread(track(real)); val sa = spread(track(realOut))
        println(String.format("Real CC0 hum to 12-TET: %d notes, median distance from the nearest semitone %.1f c -> %.1f c (engine: %.1f -> %.1f)",
            rep.notes, median(sb), median(sa), rep.errorBeforeCents, rep.errorAfterCents))
        assertTrue(median(sa) < median(sb))
    }

    @Test fun harmonyIntervalsAreTheScalesOwn() {
        // Western: a major-scale tune; the voices are the scale's thirds above and below
        val major = project(ScaleType.MAJOR, 7) // G major
        val tune = listOf(67, 69, 71, 72, 74, 72, 71, 69, 67, 66, 67).map { Sung(it.toDouble(), 0.5, 0.0) }
        val src = File(work, "major-tune.wav"); writeWav(src, sing(tune, vibratoCents = 20.0))
        val spans = onsets(tune)
        val srcTrack = track(src)
        fun check(p: Project, h: Harmony, notes: List<Sung>, srcFile: File, srcT: DoubleArray, spans: List<Pair<Double, Double>>): List<Double> {
            val out = File(work, "${srcFile.nameWithoutExtension}-${h.name.lowercase()}.wav")
            assertTrue(VocalTools.harmonize(p, srcFile, out, h))
            val ht = track(out)
            val errs = ArrayList<Double>(); val got = ArrayList<Double>()
            var prev = 0f
            notes.forEachIndexed { i, n ->
                val want = VocalTools.harmonyTarget(p, n.midi.toFloat(), h, prev).also { prev = it } - n.midi
                val (on, dur) = spans[i]
                val s = mid(srcT, on, dur); val hh = mid(ht, on, dur)
                if (s.isEmpty() || hh.isEmpty()) return@forEachIndexed
                val iv = (median(hh) - median(s)) * 100
                got += iv; errs += abs(iv - want * 100)
            }
            println(String.format("  %-12s intervals (c): %s; median |error| %.1f c, max %.1f c", h.name, got.joinToString(" ") { String.format("%.0f", it) }, median(errs), errs.max()))
            assertTrue("${h.name}: ${median(errs)}", median(errs) < 8.0)
            assertTrue("${h.name}: max ${errs.max()}", errs.max() < 25.0)
            return got
        }
        println("Harmony voices, G major tune (expected thirds: 300/400 c, the scale's own):")
        val up = check(major, Harmony.THIRD_UP, tune, src, srcTrack, spans)
        assertTrue(up.all { it in 280.0..420.0 })
        val down = check(major, Harmony.THIRD_DOWN, tune, src, srcTrack, spans)
        assertTrue(down.all { it in -420.0..-280.0 })

        // Maqam: Rast on C; a fourth below (the maqam's own degree) and the ison
        val rast = project(ScaleType.MAQAM_RAST, 0)
        val cents = rast.tuning()
        val rtune = listOf(60, 62, 64, 65, 67, 65, 64, 62, 60).map { Sung(it + cents[it % 12] / 100.0, 0.5, 0.0) }
        val rsrc = File(work, "rast-tune.wav"); writeWav(rsrc, sing(rtune, vibratoCents = 20.0))
        println("Harmony voices, Rast on C (fourth below = the maqam's degree nearest a pure fourth; ison = tonic / fifth drone):")
        val fourth = check(rast, Harmony.FOURTH_DOWN, rtune, rsrc, track(rsrc), onsets(rtune))
        assertTrue(fourth.all { it in -560.0..-420.0 })
        check(rast, Harmony.ISON, rtune, rsrc, track(rsrc), onsets(rtune))
        // demo: the voice with its two harmonies, panned, for the ear
        mixDemo(listOf(rsrc, File(work, "rast-tune-fourth_down.wav"), File(work, "rast-tune-ison.wav")), File(audioOut, "studio-harmony-rast-fourth-ison.wav"))
        mixDemo(listOf(src, File(work, "major-tune-third_up.wav"), File(work, "major-tune-third_down.wav")), File(audioOut, "studio-harmony-major-thirds.wav"))
    }

    @Test fun psolaKeepsTheFormants() {
        // a vowel moved up a fourth: the formant region stays where it was (a resampler would move it 33 %)
        val tune = listOf(Sung(57.0, 1.2, 0.0))
        val src = File(work, "vowel.wav"); writeWav(src, sing(tune, vibratoCents = 0.0))
        val major = project(ScaleType.CHROMATIC, 0)
        val out = File(work, "vowel-up.wav")
        // harmony "third up" in chromatic = 2 semitones; use the fourth-down mode on chromatic: 5 semitones down
        assertTrue(VocalTools.harmonize(major, src, out, Harmony.FOURTH_DOWN))
        fun centroid(x: FloatArray): Double {
            // spectral centroid between 300 and 3000 Hz of the steady middle, by Goertzel on a 10 Hz grid
            val a = x.size / 3; val seg = x.copyOfRange(a, a + 24000)
            var num = 0.0; var den = 0.0
            var f = 300.0
            while (f < 3000) {
                val w = 2 * PI * f / 48000; val c = 2 * kotlin.math.cos(w)
                var s1 = 0.0; var s2 = 0.0
                for (v in seg) { val s0 = v + c * s1 - s2; s2 = s1; s1 = s0 }
                val m = s1 * s1 + s2 * s2 - c * s1 * s2
                num += f * m; den += m; f += 10.0
            }
            return num / den
        }
        // the reference: the same synthetic singer singing the lower note itself (same vowel, same formants)
        val refF = File(work, "vowel-ref.wav"); writeWav(refF, sing(listOf(Sung(52.0, 1.2, 0.0)), vibratoCents = 0.0))
        val c0 = centroid(readMono(src)); val c1 = centroid(readMono(out)); val cRef = centroid(readMono(refF))
        val cResampled = c0 * 2.0.pow(-5 / 12.0)
        val p0 = median(track(src).filter { !it.isNaN() }); val p1 = median(track(out).filter { !it.isNaN() })
        println(String.format("PSOLA: pitch %.2f -> %.2f (%.0f c); spectral centroid 300-3000 Hz: source %.0f Hz, shifted %.0f Hz, " +
            "the singer on that note %.0f Hz, a resampler would give %.0f Hz", p0, p1, (p1 - p0) * 100, c0, c1, cRef, cResampled))
        assertEquals(-500.0, (p1 - p0) * 100, 10.0)
        assertTrue("closer to the singer's own vowel than to a resampled one", abs(c1 - cRef) < 0.5 * abs(cResampled - cRef))
    }

    private fun mixDemo(files: List<File>, out: File) {
        val tr = files.map { readMono(it) }
        val n = tr.maxOf { it.size }
        val pans = listOf(0f, -0.6f, 0.6f); val gains = listOf(1f, 0.6f, 0.55f)
        val L = FloatArray(n); val R = FloatArray(n)
        tr.forEachIndexed { k, x ->
            val th = (pans[k] + 1) * PI.toFloat() / 4
            for (i in x.indices) { L[i] += x[i] * gains[k] * kotlin.math.cos(th); R[i] += x[i] * gains[k] * kotlin.math.sin(th) }
        }
        val pk = maxOf(L.maxOf { abs(it) }, R.maxOf { abs(it) }).coerceAtLeast(1e-6f)
        val g = 0.7f / pk
        val bb = ByteBuffer.allocate(44 + n * 4).order(ByteOrder.LITTLE_ENDIAN)
        bb.put("RIFF".toByteArray()); bb.putInt(36 + n * 4); bb.put("WAVE".toByteArray())
        bb.put("fmt ".toByteArray()); bb.putInt(16); bb.putShort(1); bb.putShort(2); bb.putInt(48000); bb.putInt(48000 * 4); bb.putShort(4); bb.putShort(16)
        bb.put("data".toByteArray()); bb.putInt(n * 4)
        for (i in 0 until n) { bb.putShort((L[i] * g * 32767).toInt().toShort()); bb.putShort((R[i] * g * 32767).toInt().toShort()) }
        out.writeBytes(bb.array())
    }
}
