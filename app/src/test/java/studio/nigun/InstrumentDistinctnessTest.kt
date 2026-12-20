package studio.nigun

import java.io.File
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.log10
import kotlin.math.log2
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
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
import studio.nigun.instruments.Family
import studio.nigun.instruments.InstrumentIds
import studio.nigun.instruments.Kind
import studio.nigun.instruments.Preset
import studio.nigun.instruments.Presets
import studio.nigun.model.Clip
import studio.nigun.model.ClipKind
import studio.nigun.model.Note
import studio.nigun.model.Project
import studio.nigun.model.SnapshotEncoder
import studio.nigun.model.Track

/**
 * Acceptance test: every preset must sound like itself. Each preset is rendered through the real
 * engine (host build, same JNI as on the phone) playing a characteristic phrase: a short and a
 * long note in the instrument's own register, or, for percussion, its own strokes. From the audio
 * we measure a feature vector (spectral shape in 20 log bands, spectral centroid, attack time,
 * sustain, release, noisiness, harmonicity, modulation, short-note ring) and require that every
 * preset differs from every other preset of its family, and from its nearest neighbour overall,
 * by at least one "clearly audible unit" (see [UNITS]). The measured table is written to
 * docs/INSTRUMENTS.md.
 *
 * Runs under Robolectric only so the native library is loaded in the same sandbox class loader as
 * the other engine tests (a JVM can load it into one class loader only); no Android API is used.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class InstrumentDistinctnessTest {
    private val sr = 48000
    private val tickSec = 60.0 / 120.0 / 960.0

    /** Feature scaling: one unit = a difference that is clearly audible on its own. */
    private object UNITS {
        const val PROFILE_DB = 4.0      // RMS difference of the spectral shape (dB)
        const val CENTROID_OCT = 1.0 / 3 // brightness
        const val TIME_LOG = 0.3        // attack / release / decay: a factor of 2
        const val SUSTAIN_DB = 6.0
        const val FLATNESS_LOG = 0.5    // noisiness: factor ~3 in spectral flatness
        const val HARMONICITY = 0.15
        const val MODULATION = 0.05     // tremolo / rotor / vibrato amplitude wobble
        const val RING_DB = 6.0
    }
    private val margin = 1.0
    /**
     * Round 6 (test isolation, no expectation changed): the engine is one per process. Run after any test that
     * built the app's view model (even one that only constructs StudioHarness), the measurements on slot 0
     * changed (ney.turkish ~ wind.shakuhachi 0.94, piano.dark ~ piano.mellow 0.77-1.00): that view model's state
     * still reaches slot 0. On slot 40, which no project uses, the table is the same as when run first.
     */
    private val SLOT = 40

    data class Features(
        val profile: DoubleArray, val centroidHz: Double, val attackMs: Double, val sustainDb: Double, val releaseMs: Double,
        val flatness: Double, val harmonicity: Double, val modulation: Double, val ringDb: Double, val peak: Double,
    )

    private fun testNote(p: Preset): Int = when (p.instrumentId) {
        InstrumentIds.BASS -> 40
        InstrumentIds.CELLO -> 48
        InstrumentIds.VIOLIN, InstrumentIds.ARABIC_VIOLIN, InstrumentIds.REBAB -> 67
        InstrumentIds.FLUTE, InstrumentIds.NEY, InstrumentIds.KAWALA -> 72
        InstrumentIds.CLARINET, InstrumentIds.SAX -> 62
        InstrumentIds.MIZMAR, InstrumentIds.TRUMPET -> 67
        InstrumentIds.BRASS -> 55
        InstrumentIds.OUD -> 55
        InstrumentIds.QANUN -> 64
        InstrumentIds.BUZUQ, InstrumentIds.SAZ, InstrumentIds.BOUZOUKI -> 62
        InstrumentIds.SANTUR -> 67
        InstrumentIds.GUITAR -> 52
        InstrumentIds.MALLETS -> 72
        else -> when (p.family) { Family.LEAD -> 72; Family.BASS -> 40; else -> 60 }
    }

    // ------------------------------------------------------------------ rendering
    private fun render(p: Preset): Pair<FloatArray, Int> {
        val isDrum = p.kind == Kind.DRUMS
        val notes = ArrayList<Note>()
        val seconds: Double
        val note: Int
        if (isDrum) {
            val main = Presets.mainNotes(p)
            main.forEachIndexed { i, n -> notes += Note(n, i * 960L, 192L, 0.85f) }
            seconds = main.size * 0.5 + 0.8
            note = main.first()
        } else {
            note = testNote(p)
            notes += Note(note, 0L, 288L, 0.9f)              // short: 0.15 s
            notes += Note(note, 1152L, 3072L, 0.75f)         // long: 0.6 s .. 2.2 s
            seconds = 3.0
        }
        val track = Track(id = "t", name = p.id, type = p.trackType, slot = SLOT, presetId = p.id, params = p.toParamMap(),
            clips = listOf(Clip("c", ClipKind.MIDI, 0L, 8000L, notes = notes)))
        val project = Project(id = "distinct", name = "distinct", tempo = 120f, tracks = listOf(track))
        NativeEngine.nativeStopTransport()
        // sampled presets: the app starts loading a pack when a track selects it; here we wait for it
        val pack = (p.params[TrackParam.SMP_SET] ?: 0f).toInt()
        if (pack > 0) check(NativeEngine.nativeLoadSampleSet(pack)) { "sample pack $pack did not load" }
        val err = NativeEngine.nativeCommitSong(SnapshotEncoder.encode(project))
        check(err == null) { "commit failed: $err" }
        NativeEngine.nativeSetTrackParams(SLOT, track.paramArray())
        NativeEngine.nativeResetDsp()
        NativeEngine.nativePlay(0.0, 0)
        val block = 480
        val n = (seconds * sr).toInt() / block * block
        val out = FloatArray(n)
        val l = FloatArray(block); val r = FloatArray(block)
        var i = 0
        while (i < n) {
            check(NativeEngine.nativeRenderBlock(l, r, null))
            for (k in 0 until block) out[i + k] = 0.5f * (l[k] + r[k])
            i += block
        }
        NativeEngine.nativeStopTransport()
        check(out.none { it.isNaN() || it.isInfinite() }) { "${p.id} rendered NaN/Inf" }
        return out to note
    }

    // ------------------------------------------------------------------ analysis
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
                    val ar = re[i + k + len / 2] * cr - im[i + k + len / 2] * ci
                    val ai = re[i + k + len / 2] * ci + im[i + k + len / 2] * cr
                    re[i + k + len / 2] = re[i + k] - ar; im[i + k + len / 2] = im[i + k] - ai
                    re[i + k] += ar; im[i + k] += ai
                    val ncr = cr * wr - ci * wi; ci = cr * wi + ci * wr; cr = ncr
                }
                i += len
            }
            len = len shl 1
        }
    }

    /** Average power spectrum (4096-point Hann frames, hop 2048) over [from, to). */
    private fun spectrum(x: FloatArray, from: Int, to: Int): DoubleArray {
        val N = 4096
        val acc = DoubleArray(N / 2)
        var frames = 0
        var s = from
        val win = DoubleArray(N) { 0.5 - 0.5 * cos(2 * PI * it / N) }
        while (s + N <= min(to, x.size)) {
            val re = DoubleArray(N) { x[s + it] * win[it] }
            val im = DoubleArray(N)
            fft(re, im)
            for (k in 0 until N / 2) acc[k] += re[k] * re[k] + im[k] * im[k]
            frames++; s += 2048
        }
        if (frames > 0) for (k in acc.indices) acc[k] /= frames.toDouble()
        return acc
    }

    private fun envelope(x: FloatArray): DoubleArray = DoubleArray(x.size / 480) { f ->
        var e = 0.0
        for (i in f * 480 until f * 480 + 480) e += x[i].toDouble() * x[i]
        sqrt(e / 480)
    }

    private fun features(x: FloatArray, note: Int, drum: Boolean, hits: Int): Features {
        val binHz = sr / 4096.0
        val env = envelope(x)
        val peak = x.maxOf { abs(it) }.toDouble()
        val (specFrom, specTo) = if (drum) 0 to x.size else (0.7 * sr).toInt() to (2.0 * sr).toInt()
        val spec = spectrum(x, specFrom, specTo)
        // 20 log bands 80 Hz .. 12.8 kHz, as a shape (dB relative to the mean), floored 60 dB below the loudest band
        val edges = DoubleArray(21) { 80.0 * (12800.0 / 80.0).pow(it / 20.0) }
        val bands = DoubleArray(20) { b ->
            var e = 1e-20
            for (k in spec.indices) { val f = k * binHz; if (f >= edges[b] && f < edges[b + 1]) e += spec[k] }
            10 * log10(e)
        }
        val top = bands.max()
        for (b in bands.indices) bands[b] = max(bands[b], top - 60)
        val mean = bands.average()
        val profile = DoubleArray(20) { bands[it] - mean }
        var num = 0.0; var den = 0.0
        for (k in spec.indices) { val f = k * binHz; if (f in 50.0..16000.0) { num += f * spec[k]; den += spec[k] } }
        val centroid = if (den > 0) num / den else 0.0
        // spectral flatness 100 Hz .. 8 kHz
        var lg = 0.0; var ar = 0.0; var cnt = 0
        for (k in spec.indices) { val f = k * binHz; if (f in 100.0..8000.0) { lg += ln(spec[k] + 1e-20); ar += spec[k]; cnt++ } }
        val flatness = exp(lg / cnt) / (ar / cnt + 1e-20)
        // harmonicity: energy near multiples of half the note frequency (so octave-down stops count)
        var harm = 0.0; var tot = 0.0
        if (!drum) {
            val f0 = 440.0 * 2.0.pow((note - 69) / 12.0) / 2
            for (k in spec.indices) {
                val f = k * binHz
                if (f < 50 || f > 12000) continue
                tot += spec[k]
                val h = f / f0
                if (abs(h - Math.round(h)) * f0 < max(binHz * 1.5, 0.03 * f)) harm += spec[k]
            }
        }
        val harmonicity = if (tot > 0) harm / tot else 0.0
        val attack: Double; val sustain: Double; val release: Double; val modulation: Double; val ring: Double
        if (!drum) {
            val on = 60                                     // long note starts at 0.6 s (10 ms frames)
            val pk = (on until on + 100).maxOf { env[it] }
            val at = (on until on + 100).first { env[it] >= 0.9 * pk }
            attack = (at - on + 1) * 10.0
            sustain = 20 * log10(max((on + 130 until on + 150).map { env[it] }.average(), 1e-9) / max(pk, 1e-9))
            val off = 220
            val rel = (off until min(env.size, off + 80)).firstOrNull { env[it] < pk * 0.01 }
            release = ((rel ?: (off + 80)) - off + 1) * 10.0
            // amplitude wobble in the sustain, after removing the slow trend
            val w = (on + 40 until on + 140).map { env[it] }
            val m = w.average()
            val trend = w.indices.map { i -> w.first() + (w.last() - w.first()) * i / (w.size - 1) }
            modulation = sqrt(w.indices.sumOf { (w[it] - trend[it]).pow(2) } / w.size) / max(m, 1e-9)
            val e1 = (0 until 15).sumOf { env[it] * env[it] }
            val e2 = (15 until 45).sumOf { env[it] * env[it] }
            ring = 10 * log10(max(e2, 1e-12) / max(e1, 1e-12))
        } else {
            // per stroke: attack to peak and time to fall 30 dB, averaged over the preset's strokes
            var atk = 0.0; var dec = 0.0
            for (h in 0 until hits) {
                val s = h * 50
                val seg = (s until min(env.size, s + 50))
                val pk = seg.maxOf { env[it] }
                val pi = seg.first { env[it] == pk }
                atk += (pi - s + 1) * 10.0
                val d = (pi until min(env.size, s + 50)).firstOrNull { env[it] < pk * 0.0316 } ?: (s + 50)
                dec += (d - pi + 1) * 10.0
            }
            attack = atk / hits; release = dec / hits; sustain = 0.0
            val w = env.toList(); val m = w.average()
            modulation = 0.0
            ring = 20 * log10(max(m, 1e-9) / max(w.max(), 1e-9))
        }
        return Features(profile, centroid, attack, sustain, release, flatness, harmonicity, modulation, ring, peak)
    }

    private fun distance(a: Features, b: Features): Double {
        val prof = sqrt(a.profile.indices.sumOf { (a.profile[it] - b.profile[it]).pow(2) } / a.profile.size) / UNITS.PROFILE_DB
        val terms = doubleArrayOf(
            prof,
            log2(max(a.centroidHz, 1.0) / max(b.centroidHz, 1.0)) / UNITS.CENTROID_OCT,
            log10(a.attackMs / b.attackMs) / UNITS.TIME_LOG,
            (a.sustainDb - b.sustainDb) / UNITS.SUSTAIN_DB,
            log10(a.releaseMs / b.releaseMs) / UNITS.TIME_LOG,
            log10(max(a.flatness, 1e-9) / max(b.flatness, 1e-9)) / UNITS.FLATNESS_LOG,
            (a.harmonicity - b.harmonicity) / UNITS.HARMONICITY,
            (a.modulation - b.modulation) / UNITS.MODULATION,
            (a.ringDb - b.ringDb) / UNITS.RING_DB,
        )
        return sqrt(terms.sumOf { it * it })
    }

    @Test fun everyPresetSoundsLikeItself() {
        NativeEngine.nativeCreate()
        for ((p, v) in listOf(MasterParam.MASTERING_ON to 0f, MasterParam.LIMITER_ON to 0f, MasterParam.METRONOME_ON to 0f,
            MasterParam.TEMPO to 120f, MasterParam.MASTER_VOLUME_DB to 0f)) NativeEngine.nativeSetMasterParam(p.id, v)
        val presets = Presets.all.filter { it.family != Family.SAMPLER }   // the sampler has no sound of its own
        val feats = LinkedHashMap<Preset, Features>()
        val notes = HashMap<Preset, Int>()
        val silent = ArrayList<String>()
        for (p in presets) {
            val (audio, note) = render(p)
            val f = features(audio, note, p.kind == Kind.DRUMS, if (p.kind == Kind.DRUMS) Presets.mainNotes(p).size else 0)
            if (f.peak < 0.003) silent += p.id
            feats[p] = f; notes[p] = note
        }
        // distances
        val list = feats.keys.toList()
        val nearest = HashMap<Preset, Pair<Preset, Double>>()
        val familyViolations = ArrayList<String>()
        var minFamily = Double.MAX_VALUE; var minFamilyPair = ""
        val allPairs = ArrayList<Triple<Preset, Preset, Double>>()
        for (i in list.indices) for (j in i + 1 until list.size) {
            val a = list[i]; val b = list[j]
            val d = distance(feats[a]!!, feats[b]!!)
            allPairs += Triple(a, b, d)
            if (nearest[a] == null || d < nearest[a]!!.second) nearest[a] = b to d
            if (nearest[b] == null || d < nearest[b]!!.second) nearest[b] = a to d
            if (a.family == b.family) {
                if (d < minFamily) { minFamily = d; minFamilyPair = "${a.id} / ${b.id}" }
                if (d < margin) familyViolations += "${a.id} vs ${b.id} (${a.family}): %.2f".format(d)
            }
        }
        // leave the shared engine as other tests expect it
        NativeEngine.nativeStopTransport()
        NativeEngine.nativeResetDsp()
        for (mp in MasterParam.entries) NativeEngine.nativeSetMasterParam(mp.id, mp.def)
        NativeEngine.nativeSetTrackParams(SLOT, FloatArray(TrackParam.entries.size) { TrackParam.entries[it].def })
        val nearViolations = nearest.filter { it.value.second < margin }.map { "${it.key.id} ~ ${it.value.first.id}: %.2f".format(it.value.second) }
        val closest = allPairs.sortedBy { it.third }.take(12)

        // ---- report
        val kindNames = listOf("analog", "fm", "pluck", "organ", "piano", "formant", "drums", "sampler", "bowed", "reed", "flute",
            "brass", "hammered", "lute", "pipe", "combo", "freereed")
        val instruments = Presets.all.map { it.instrumentId }.toSortedSet()
        val families = Presets.all.groupBy { it.family }
        val sb = StringBuilder()
        sb.appendLine("# Instruments and presets — measured")
        sb.appendLine()
        sb.appendLine("Generated by `InstrumentDistinctnessTest` (app/src/test). Every preset is rendered through the real engine")
        sb.appendLine("playing a short and a long note in its own register (percussion: its own strokes). Features: spectral shape in")
        sb.appendLine("20 log bands, centroid, attack, sustain after 1.4 s, release, flatness (noisiness), harmonicity, amplitude")
        sb.appendLine("modulation and short-note ring. Distances are in \"clearly audible units\" (4 dB RMS spectral-shape change,")
        sb.appendLine("1/3 octave of brightness, a factor of 2 in attack/release, 6 dB of sustain, ...). Required: every preset at least")
        sb.appendLine("%.1f unit from every preset of its family and from its nearest neighbour overall.".format(margin))
        sb.appendLine()
        sb.appendLine("- Presets: **${Presets.all.size}** (measured: ${list.size}; the two sampler presets play the user's own sample)")
        sb.appendLine("- Distinct instruments (`instrumentId`): **${instruments.size}** — ${instruments.joinToString(", ")}")
        sb.appendLine("- Families: **${families.size}** — " + families.entries.joinToString(", ") { "${it.key} ${it.value.size}" })
        sb.appendLine("- Smallest distance inside a family: **%.2f** (%s)".format(minFamily, minFamilyPair))
        sb.appendLine("- Smallest nearest-neighbour distance overall: **%.2f**".format(nearest.values.minOf { it.second }))
        sb.appendLine()
        sb.appendLine("Closest pairs overall:")
        sb.appendLine()
        for ((a, b, d) in closest) sb.appendLine("- `${a.id}` / `${b.id}`: %.2f".format(d))
        sb.appendLine()
        sb.appendLine("| Preset id | Name | Family | Instrument | Kind | Note | Centroid Hz | Attack ms | Sustain dB | Release ms | Nearest | Distance |")
        sb.appendLine("|---|---|---|---|---|---|---|---|---|---|---|---|")
        for (p in list) {
            val f = feats[p]!!
            val (nb, d) = nearest[p]!!
            sb.appendLine("| `${p.id}` | ${p.en} / ${p.he} | ${p.family} | ${p.instrumentId} | ${kindNames.getOrElse(p.kind) { "?" }} | ${notes[p]} | " +
                "%.0f | %.0f | %.1f | %.0f | `%s` | %.2f |".format(f.centroidHz, f.attackMs, f.sustainDb, f.releaseMs, nb.id, d))
        }
        val root = generateSequence(File("").absoluteFile) { it.parentFile }.first { File(it, "app/src/main/cpp/engine").exists() }
        File(root, "docs").mkdirs()
        File(root, "docs/INSTRUMENTS.md").writeText(sb.toString())

        println("presets ${Presets.all.size}, distinct instruments ${instruments.size}, families ${families.size}")
        families.forEach { (f, l) -> println("  $f: ${l.size}") }
        println("smallest in-family distance %.2f (%s)".format(minFamily, minFamilyPair))
        closest.forEach { (a, b, d) -> println("  close: ${a.id} / ${b.id} %.2f".format(d)) }
        if (familyViolations.isNotEmpty()) println("family violations:\n  " + familyViolations.joinToString("\n  "))
        if (nearViolations.isNotEmpty()) println("nearest violations:\n  " + nearViolations.joinToString("\n  "))

        assertTrue("silent presets: $silent", silent.isEmpty())
        assertTrue("presets too similar inside their family:\n" + familyViolations.joinToString("\n"), familyViolations.isEmpty())
        assertTrue("presets too close to their nearest neighbour:\n" + nearViolations.joinToString("\n"), nearViolations.isEmpty())
        assertTrue("at least 180 presets (${Presets.all.size})", Presets.all.size >= 180)
    }
}
