package studio.nigun.sampler

import java.io.File
import kotlin.math.abs
import kotlin.math.log10
import kotlin.math.max
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.BeforeClass
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import studio.nigun.audio.MasterParam
import studio.nigun.audio.NativeEngine
import studio.nigun.audio.TrackParam
import studio.nigun.audio.sampler.InstrumentBuilder
import studio.nigun.audio.sampler.NspWriter
import studio.nigun.audio.sampler.SamplerDsp
import studio.nigun.audio.sampler.SamplerSession
import studio.nigun.audio.sampler.UserInstrument
import studio.nigun.audio.sampler.UserInstruments
import studio.nigun.audio.sampler.WavMono
import studio.nigun.instruments.Preset
import studio.nigun.instruments.Presets
import studio.nigun.maqam.PitchMeter
import studio.nigun.model.Clip
import studio.nigun.model.ClipKind
import studio.nigun.model.Maqamat
import studio.nigun.model.Note
import studio.nigun.model.Project
import studio.nigun.model.ScaleType
import studio.nigun.model.SnapshotEncoder
import studio.nigun.model.Track
import studio.nigun.model.TuningSchool

/**
 * "My own sampler", proven from the app's own code path: recordings go in as WAV files exactly as a microphone
 * take or an imported file does (SamplerSession.addTake), InstrumentBuilder cuts / tunes / layers them,
 * UserInstruments stores the pack and registers it with the engine, and the real engine (host build) plays it
 * through a project like any instrument. Every key of the declared range is then measured.
 *
 * Inputs (app/src/test/resources/sampler/README.md): a real kanun take with many notes (Freesound 211133, CC0),
 * real steel-guitar notes at two dynamics (Meta Open Sound, CC0), real clarinet notes (VSCO-2-CE, CC0).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class MyInstrumentTest {
    companion object {
        private val sr = 48000
        val report = StringBuilder()
        fun res(name: String): File = generateSequence(File("").absoluteFile) { it.parentFile }
            .map { File(it, "app/src/test/resources/sampler/$name") }.first { it.exists() }
        val out = File("build/sampler").apply { mkdirs() }

        @BeforeClass @JvmStatic fun engine() {
            NativeEngine.nativeCreate()
            for ((m, v) in listOf(MasterParam.MASTERING_ON to 0f, MasterParam.LIMITER_ON to 0f, MasterParam.METRONOME_ON to 0f,
                MasterParam.TEMPO to 120f, MasterParam.MASTER_VOLUME_DB to 0f)) NativeEngine.nativeSetMasterParam(m.id, v)
        }
    }

    private fun session(mode: InstrumentBuilder.Mode) = SamplerSession(File(out, "session-${System.nanoTime()}")).also { it.mode = mode }
    /** As the screen does with a recorded or imported take: the WAV is copied into the session, then added. */
    private fun take(s: SamplerSession, name: String, prompt: Pair<Int, Int>? = null) {
        val f = s.newTakeFile()
        res(name).copyTo(f, overwrite = true)
        if (prompt != null) s.addTake(f, "file", prompt) else s.addTake(f, "file")
    }

    private fun install(r: InstrumentBuilder.Result, name: String): UserInstrument {
        val dir = File(out, "files-${System.nanoTime()}")
        UserInstruments.init(dir)
        val u = UserInstruments.save(name, r, source = "test")
        assertTrue("pack $name loads in the engine", NativeEngine.nativeLoadSampleSet(u.engineId))
        return u
    }

    private fun dry(p: Preset): Map<String, Float> {
        val params = p.toParamMap().toMutableMap()
        params[TrackParam.SEND_A.name] = 0f; params[TrackParam.SEND_B.name] = 0f
        params[TrackParam.VOLUME_DB.name] = 0f; params[TrackParam.PAN.name] = 0f
        params[TrackParam.REV_ON.name] = 0f; params[TrackParam.CHO_ON.name] = 0f; params[TrackParam.DLY_ON.name] = 0f
        params[TrackParam.LFO_PITCH.name] = 0f
        params[TrackParam.K4.name] = 0f   // no hit-to-hit pitch variation while measuring pitch
        return params
    }

    /** Renders [notes] on the preset through a project (scale = its tuning) and the engine's audio callback. */
    private fun render(p: Preset, notes: List<Note>, seconds: Double, scale: ScaleType = ScaleType.MAJOR, params: Map<String, Float> = dry(p)): FloatArray {
        val track = Track(id = "t", name = p.id, type = p.trackType, slot = 0, presetId = p.id, params = params,
            clips = listOf(Clip("c", ClipKind.MIDI, 0L, 200000L, notes = notes)))
        val project = Project(id = "mine", name = "mine", tempo = 120f, keyRoot = 0, scale = scale, school = TuningSchool.LEVANTINE, tracks = listOf(track))
        NativeEngine.nativeStopTransport()
        check(NativeEngine.nativeCommitSong(SnapshotEncoder.encode(project)) == null)
        NativeEngine.nativeSetTrackParams(0, track.paramArray())
        NativeEngine.nativeResetDsp()
        NativeEngine.nativePlay(0.0, 0)
        val block = 192
        val n = (seconds * sr).toInt() / block * block
        val l = FloatArray(n)
        val bl = FloatArray(block); val br = FloatArray(block)
        var i = 0
        while (i < n) {
            check(NativeEngine.nativeRenderBlock(bl, br, null))
            for (k in 0 until block) l[i + k] = 0.5f * (bl[k] + br[k])
            i += block
        }
        NativeEngine.nativeStopTransport()
        return l
    }

    private fun ticks(s: Double) = (s * 1920).toLong()
    private fun centsAt(x: FloatArray, from: Double, len: Double, targetMidi: Double): Double {
        val seg = x.copyOfRange((from * sr).toInt(), ((from + len) * sr).toInt())
        return PitchMeter.cents(PitchMeter.hz(seg, PitchMeter.midiHz(targetMidi), 60.0), PitchMeter.midiHz(targetMidi))
    }
    private fun rmsDb(x: FloatArray, a: Double, b: Double) = SamplerDsp.db(SamplerDsp.rms(x, (a * sr).toInt(), (b * sr).toInt()))

    /** Every key of the declared range: pitch against equal temperament, start and end clicks, first block not silent. */
    private fun checkRange(tag: String, u: UserInstrument, p: Preset, plucked: Boolean, failures: MutableList<String>): Double {
        var worst = 0.0
        val rows = StringBuilder("$tag: key\tcents\tstart click\tend click\tonset ms\n")
        for (key in u.lowKey..u.highKey) {
            val hold = if (plucked) 0.9 else 1.2
            val x = render(p, listOf(Note(key, 0L, ticks(hold), 0.8f)), hold + 0.9)
            val c = centsAt(x, 0.08, if (plucked) 0.45 else 0.8, key.toDouble())
            worst = max(worst, abs(c))
            val peak = SamplerDsp.peak(x)
            val onset = x.indexOfFirst { abs(it) > 3e-5f }
            // start: no step out of silence (the largest sample-to-sample step in the first 0.5 ms against the
            // largest in the attack that follows, 0.5-20 ms: a cut start jumps more than the attack itself);
            // end: the release down to silence (4th difference against the note's peak)
            val startClick = maxStep(x, 0, sr / 2000) / maxOf(1e-9, maxStep(x, sr / 2000, sr / 50))
            val endClick = SamplerDsp.clickiness(x, ((hold + 0.02) * sr).toInt(), x.size, peak)
            rows.append("$key\t${"%+.2f".format(c)}\t${"%.4f".format(startClick)}\t${"%.4f".format(endClick)}\t${"%.1f".format(onset * 1000.0 / sr)}\n")
            if (abs(c) > 5.0) failures += "$tag key $key: $c cents"
            if (onset !in 0..(0.01 * sr).toInt()) failures += "$tag key $key: first sound after ${onset * 1000.0 / sr} ms"
            if (startClick > 1.0) failures += "$tag key $key: start click $startClick"
            if (endClick > 0.05) failures += "$tag key $key: end click $endClick"
        }
        report.append(rows).append("$tag worst pitch error ${"%.2f".format(worst)} cents over ${u.lowKey}..${u.highKey}\n\n")
        return worst
    }

    /** Rast on C (Levantine): E half-flat at the table's cents, the instrument transposing its recording. */
    private fun checkRast(tag: String, p: Preset, keys: List<Int>, failures: MutableList<String>) {
        val rast = Maqamat.byId("rast")!!
        val eCents = rast.centsAsc.getValue(TuningSchool.LEVANTINE)[2] - 400.0   // E half-flat against E (-45.4)
        for (key in keys) {
            val x = render(p, listOf(Note(key, 0L, ticks(1.0), 0.8f)), 1.4, ScaleType.MAQAM_RAST)
            val c = centsAt(x, 0.08, 0.6, key.toDouble())
            report.append("$tag Rast ${InstrumentBuilder.name(key)} half-flat: ${"%+.2f".format(c)} c (table ${"%+.1f".format(eCents)})\n")
            if (abs(c - eCents) > 3.0) failures += "$tag Rast key $key: $c cents, want $eCents"
        }
    }

    @Test fun kanunFreeTakeBecomesAnInstrumentInTuneOverItsRange() {
        val s = session(InstrumentBuilder.Mode.MANY_NOTES)
        take(s, "kanun-free-take.wav")
        val t0 = System.nanoTime()
        val r = s.build()
        val ms = (System.nanoTime() - t0) / 1e6
        report.append("kanun free take (31.7 s, 44.1 kHz): built in ${"%.0f".format(ms)} ms on the host: ${r.slices.size} notes, " +
            "${if (r.sustained) "sustained" else "plucked"}, range ${InstrumentBuilder.name(r.lowKey)}..${InstrumentBuilder.name(r.highKey)}, " +
            "skipped ${r.skipped.map { "${it.reason} at ${"%.2f".format(it.atS)} s" }}\n")
        r.slices.forEach { report.append("  slice ${"%.2f".format(it.start.toDouble() / it.rate)}-${"%.2f".format(it.end.toDouble() / it.rate)} s: ${it.noteName} (${"%.1f".format(it.hz)} Hz), ${"%.1f".format(it.loudDb)} dB, zone ${it.loKey}..${it.hiKey}\n") }
        assertEquals("plucked", false, r.sustained)
        // the take holds 12 struck notes, G#5 down to A4 (one stray sound is left out)
        assertTrue("notes found: ${r.slices.size}", r.slices.size in 11..13)
        assertEquals("one note per semitone, no duplicates", r.slices.size, r.roots.size)
        val u = install(r, "Kanun (free take)")
        val p = Presets.byId(UserInstruments.PREFIX + u.uid)!!
        assertEquals(u.engineId, p.params[TrackParam.SMP_SET]!!.toInt())
        val failures = ArrayList<String>()
        checkRange("kanun", u, p, plucked = true, failures)
        checkRast("kanun", p, listOf(76), failures)
        // one recorded dynamic: still louder for a harder touch (the level law of single-layer packs)
        val soft = render(p, listOf(Note(72, 0L, ticks(0.8), 0.3f)), 1.0); val hard = render(p, listOf(Note(72, 0L, ticks(0.8), 1.0f)), 1.0)
        val dv = rmsDb(hard, 0.0, 0.5) - rmsDb(soft, 0.0, 0.5)
        report.append("kanun C5 velocity 0.3 -> 1.0: ${"%+.1f".format(dv)} dB\n\n")
        if (dv < 6) failures += "kanun: hard only $dv dB louder"
        File(out, "report-kanun.txt").writeText(report.toString())
        println(report)
        assertTrue(failures.joinToString("\n"), failures.isEmpty())
    }

    @Test fun guidedGuitarTakesGiveVelocityLayersAndRoundRobins() {
        val s = session(InstrumentBuilder.Mode.ONE_NOTE_PER_TAKE)
        s.setPlan(52, 64, 3, 2)
        assertEquals(listOf(52 to 0, 52 to 1, 55 to 0, 55 to 1, 58 to 0, 58 to 1, 61 to 0, 61 to 1, 64 to 0, 64 to 1), s.plan)
        while (true) {
            val (note, dyn) = s.nextPrompt() ?: break
            take(s, "guitar-$note-${if (dyn == 0) "soft" else "loud"}.wav")
        }
        val r = s.build()
        report.append("guitar guided: ${r.slices.size} slices, ${r.layers} layers, up to ${r.roundRobins} round robins, " +
            "${if (r.sustained) "sustained" else "plucked"}, skipped ${r.skipped}\n")
        r.slices.forEach { report.append("  ${it.noteName} layer ${it.layer + 1}/${it.layers} rr ${it.rr + 1}/${it.rrCount} vel ${it.loVel}..${it.hiVel} recorded ${"%.1f".format(it.loudDb)} dB, gain ${"%+.1f".format(it.gainDb)} dB\n") }
        assertEquals(2, r.layers)
        assertEquals("C#4 struck twice in its loud take: 2 round robins", 2, r.roundRobins)
        assertEquals(listOf(52, 55, 58, 61, 64), r.roots)
        val u = install(r, "Steel guitar (guided)")
        val p = Presets.byId(UserInstruments.PREFIX + u.uid)!!
        val failures = ArrayList<String>()
        checkRange("guitar", u, p, plucked = true, failures)
        checkRast("guitar", p, listOf(52, 64), failures)
        // velocity layers: a hard note is louder and brighter than a soft one on every recorded key
        for (root in r.roots) {
            val soft = render(p, listOf(Note(root, 0L, ticks(0.8), 0.3f)), 1.0)
            val hard = render(p, listOf(Note(root, 0L, ticks(0.8), 0.95f)), 1.0)
            val dv = rmsDb(hard, 0.0, 0.4) - rmsDb(soft, 0.0, 0.4)
            val bs = brightness(soft); val bh = brightness(hard)
            report.append("guitar ${InstrumentBuilder.name(root)} velocity 0.3 -> 0.95: ${"%+.1f".format(dv)} dB, centroid ${"%.0f".format(bs)} -> ${"%.0f".format(bh)} Hz\n")
            if (dv < 4) failures += "guitar $root: hard only $dv dB louder"
            if (bh <= bs) failures += "guitar $root: hard not brighter ($bs -> $bh)"
        }
        // round robins: two hard C#4 in a row are different recordings
        val two = render(p, listOf(Note(61, 0L, ticks(0.5), 0.95f), Note(61, ticks(0.6), ticks(0.5), 0.95f)), 1.2)
        val a = two.copyOfRange((0.01 * sr).toInt(), (0.21 * sr).toInt()); val b = two.copyOfRange((0.61 * sr).toInt(), (0.81 * sr).toInt())
        val corr = ncc(a, b)
        report.append("guitar C#4 two hard notes in a row: correlation ${"%.3f".format(corr)} (1 = the same recording)\n\n")
        if (corr > 0.95) failures += "guitar round robins: the same recording twice ($corr)"
        File(out, "report-guitar.txt").writeText(report.toString())
        println(report)
        assertTrue(failures.joinToString("\n"), failures.isEmpty())
    }

    @Test fun sustainedClarinetLoopsWithoutClicks() {
        val s = session(InstrumentBuilder.Mode.ONE_NOTE_PER_TAKE)
        // VSCO names these files D4 and F4; they sound D5 and F5 (measured), and the instrument follows the measurement
        s.setPlan(74, 77, 3, 1)
        take(s, "clarinet-74.wav"); take(s, "clarinet-77.wav")
        val r = s.build()
        assertTrue("sustained", r.sustained)
        val parsed = NspWriter.read(r.pack)
        val failures = ArrayList<String>()
        for ((i, smp) in parsed.samples.withIndex()) {
            val sl = r.slices[i]
            report.append("clarinet ${sl.noteName}: loop ${"%.3f".format(smp.loopStart.toDouble() / smp.rate)}..${"%.3f".format(smp.loopEnd.toDouble() / smp.rate)} s " +
                "(correlation ${"%.3f".format(sl.loopCorr)}), release ${"%.2f".format(sl.releaseTime)} s\n")
            if (smp.loopEnd <= smp.loopStart) failures += "clarinet ${sl.noteName}: no loop"
            // the seam in the pack itself: the samples across loopEnd -> loopStart
            val seam = FloatArray(400) { k -> if (k < 200) smp.pcm[smp.loopEnd - 200 + k] else smp.pcm[smp.loopStart + k - 200] }
            val ref = FloatArray(400) { k -> smp.pcm[smp.loopStart - 300 + k] }
            val cs = SamplerDsp.clickiness(seam, 4, 400, SamplerDsp.peak(smp.pcm)); val cr = SamplerDsp.clickiness(ref, 4, 400, SamplerDsp.peak(smp.pcm))
            report.append("  seam 4th-difference ${"%.4f".format(cs)} against ${"%.4f".format(cr)} in the steady sound before it\n")
            if (cs > 2.5 * cr + 0.002) failures += "clarinet ${sl.noteName}: loop seam click $cs vs $cr"
        }
        val u = install(r, "Clarinet (sustained)")
        val p = Presets.byId(UserInstruments.PREFIX + u.uid)!!
        // a note held three times longer than its recording: it loops, stays in tune, and no 1 ms window jumps out in high frequencies
        for (key in listOf(74, 76, 77)) {
            val x = render(p, listOf(Note(key, 0L, ticks(9.0), 0.8f)), 9.6)
            val c1 = centsAt(x, 0.5, 1.0, key.toDouble()); val c2 = centsAt(x, 7.0, 1.0, key.toDouble())
            val hf = hfWindows(x, 0.3, 8.9)
            val sorted = hf.sorted(); val med = sorted[sorted.size / 2]; val top = sorted.last()
            val held = rmsDb(x, 7.0, 8.0) - rmsDb(x, 1.0, 2.0)
            report.append("clarinet ${InstrumentBuilder.name(key)} held 9 s: ${"%+.2f".format(c1)} c at 1 s, ${"%+.2f".format(c2)} c at 7 s, level at 7 s ${"%+.1f".format(held)} dB, " +
                "HF peak window ${"%.1f".format(SamplerDsp.db(top / med))} dB over the median\n")
            if (abs(c1) > 5 || abs(c2) > 5) failures += "clarinet $key pitch $c1 / $c2"
            if (held < -6) failures += "clarinet $key does not sustain ($held dB)"
            if (top > 4 * med) failures += "clarinet $key: HF transient ${top / med} x the median (a loop click)"
            val endClick = SamplerDsp.clickiness(x, (9.02 * sr).toInt(), x.size, SamplerDsp.peak(x))
            if (endClick > 0.05) failures += "clarinet $key end click $endClick"
        }
        checkRast("clarinet", p, listOf(76), failures)
        File(out, "report-clarinet.txt").writeText(report.toString())
        println(report)
        assertTrue(failures.joinToString("\n"), failures.isEmpty())
    }

    /**
     * docs/audio/r6/my-instrument.mp3: a phrase in Rast (C, Levantine) on the instrument built from the kanun take,
     * with the preset as it comes (its room reverb) and the master chain as in the app. Written as
     * build/sampler/my-instrument.wav; the mp3 is encoded from it (ffmpeg, docs/MY_INSTRUMENTS.md).
     */
    @Test fun demoPhraseInRast() {
        val s = session(InstrumentBuilder.Mode.MANY_NOTES)
        take(s, "kanun-free-take.wav")
        val u = install(s.build(), "Kanun (free take)")
        val p = Presets.byId(UserInstruments.PREFIX + u.uid)!!
        // (beat, length in beats, note, velocity): a rising sayr to the upper tonic and back, E and B half-flat on the way up
        val phrase = listOf(
            0.0 to Triple(1.0, 67, 0.7f), 1.0 to Triple(0.5, 72, 0.85f), 1.5 to Triple(0.5, 74, 0.6f), 2.0 to Triple(1.5, 76, 0.9f),
            3.5 to Triple(0.5, 74, 0.55f), 4.0 to Triple(0.5, 76, 0.7f), 4.5 to Triple(0.5, 77, 0.75f), 5.0 to Triple(2.0, 79, 1.0f),
            7.0 to Triple(0.25, 81, 0.6f), 7.25 to Triple(0.25, 79, 0.5f), 7.5 to Triple(0.25, 81, 0.6f), 7.75 to Triple(0.25, 83, 0.7f),
            8.0 to Triple(2.0, 84, 0.95f), 10.0 to Triple(0.5, 82, 0.7f), 10.5 to Triple(0.5, 81, 0.65f), 11.0 to Triple(0.5, 79, 0.75f),
            11.5 to Triple(0.5, 77, 0.6f), 12.0 to Triple(1.0, 76, 0.85f), 13.0 to Triple(0.5, 74, 0.6f), 13.5 to Triple(0.5, 76, 0.7f),
            14.0 to Triple(0.5, 74, 0.6f), 14.5 to Triple(0.5, 71, 0.55f), 15.0 to Triple(3.0, 72, 0.9f),
        )
        val beat = 960L * 120 / 92   // 92 bpm in the test project's 120 bpm ticks
        val notes = phrase.map { (b, t) -> Note(t.second, (b * beat).toLong(), (t.first * beat * 0.95).toLong(), t.third) }
        for (m in listOf(MasterParam.MASTERING_ON, MasterParam.LIMITER_ON)) NativeEngine.nativeSetMasterParam(m.id, m.def)
        val params = p.toParamMap()
        val x = try { render(p, notes, 18.0 * 60 / 92 + 2.5, ScaleType.MAQAM_RAST, params) }
            finally { for (m in listOf(MasterParam.MASTERING_ON, MasterParam.LIMITER_ON)) NativeEngine.nativeSetMasterParam(m.id, 0f) }
        val pk = SamplerDsp.peak(x)
        assertTrue("the phrase sounds", pk > 0.05f)
        // to -1 dBFS peak for listening
        val y = FloatArray(x.size) { x[it] * (0.89f / pk) }
        WavMono.write(File(out, "my-instrument.wav"), y, sr)
        // the E half-flat of the phrase, measured in the file
        val e = (2.0 * beat / 1920 + 0.05)
        val c = centsAt(x, e, 0.45, 76.0)
        report.append("demo: E5 half-flat in the phrase ${"%+.1f".format(c)} c (table -45.4)\n")
        println(report)
        assertTrue("E half-flat in the demo: $c", abs(c + 45.4) < 3)
    }

    // ------------------------------------------------------------------ helpers

    private fun maxStep(x: FloatArray, from: Int, to: Int): Double {
        var m = 0.0
        for (i in maxOf(1, from) until minOf(to, x.size)) m = max(m, abs(x[i] - x[i - 1]).toDouble())
        return if (from == 0) max(m, abs(x[0]).toDouble()) else m
    }

    /** Spectral centroid (Hz) of the first 85 ms after the attack starts, DFT in 50 Hz steps up to 8 kHz. */
    private fun brightness(x: FloatArray): Double {
        val n = 4096; val a = (0.005 * sr).toInt()
        var num = 0.0; var den = 0.0
        for (k in 1..160) {
            val f = k * 50.0
            var re = 0.0; var im = 0.0
            for (i in 0 until n) { val w = 0.5 - 0.5 * kotlin.math.cos(2 * Math.PI * i / n); val ph = 2 * Math.PI * f * i / sr; re += x[a + i] * w * kotlin.math.cos(ph); im += x[a + i] * w * kotlin.math.sin(ph) }
            val m = kotlin.math.sqrt(re * re + im * im)
            num += m * f; den += m
        }
        return num / max(den, 1e-18)
    }

    private fun ncc(a: FloatArray, b: FloatArray): Double {
        var s = 0.0; var ea = 0.0; var eb = 0.0
        for (i in a.indices) { s += a[i] * b[i]; ea += a[i] * a[i]; eb += b[i] * b[i] }
        return s / kotlin.math.sqrt(max(1e-18, ea * eb))
    }

    /** RMS of the 4th difference (high frequencies, where a click lives) in 1 ms windows. */
    private fun hfWindows(x: FloatArray, from: Double, to: Double): List<Double> {
        val w = sr / 1000
        val out = ArrayList<Double>()
        var i = (from * sr).toInt()
        while (i + w < (to * sr).toInt()) {
            var s = 0.0
            for (k in i until i + w) { val d = x[k] - 4.0 * x[k - 1] + 6.0 * x[k - 2] - 4.0 * x[k - 3] + x[k - 4]; s += d * d }
            out += kotlin.math.sqrt(s / w)
            i += w
        }
        return out
    }
}
