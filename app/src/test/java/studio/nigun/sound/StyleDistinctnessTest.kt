package studio.nigun.sound

import java.io.File
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import studio.nigun.arranger.ArrangerApi
import studio.nigun.arranger.ArrangerControllerImpl
import studio.nigun.arranger.BandStyle
import studio.nigun.arranger.Chord
import studio.nigun.arranger.ChordDetector
import studio.nigun.arranger.ChordType
import studio.nigun.arranger.PartRole
import studio.nigun.arranger.SectionKind
import studio.nigun.arranger.StyleEncoder
import studio.nigun.arranger.StyleLibrary
import studio.nigun.audio.MasterParam
import studio.nigun.audio.NativeEngine
import studio.nigun.audio.ReverbSpace
import studio.nigun.rhythm.DrumRole
import studio.nigun.rhythm.Rhythm
import studio.nigun.rhythm.RhythmLibrary
import studio.nigun.ui.StudioHarness

/**
 * Every named style sounds like itself from the first bar (round 5: "the rhythms play the same rhythm").
 *
 * Each style's Main A (what Start and the scenes play) is measured two ways, on the same chord (C major;
 * maqam styles over their own maqam on C):
 *
 * - **pattern**: the drum parts as the native arranger plays them over 8 bars (offline, the same engine
 *   code), each stroke as (position in the bar on a 48 grid, sound class: low / back / time / open / hand /
 *   bell). Similarity = weighted Jaccard of the two stroke histograms (1 = the same strokes in the same
 *   places).
 * - **audio**: 8 bars rendered through the whole app stack (controller -> band -> instruments -> reverb),
 *   tempo-normalised: the onset strength of four frequency bands folded onto a 48-step bar (what hits
 *   where, in which register: kick, snare/tek, hats/jingles...), compared by correlation, and the mean
 *   spectrum (24 log bands, loudness-normalised, each band standardised over all the styles so the shared
 *   tilt of a mix does not count) compared by correlation. audio = 0.6 x onset + 0.4 x spectrum.
 *
 * A pair is TOO CLOSE when it sounds the same (audio >= [AUDIO_MAX]) or plays the same strokes in the
 * same places with a similar sound (pattern >= [PATTERN_MAX] and audio >= [AUDIO_NEAR]). The thresholds are anchored by a control the test checks first: a
 * style compared with itself played 10 % faster must come out too close (otherwise the measure could
 * not see "the same kit with another tempo"). Every bass line of Main A must also differ from every
 * other style's.
 *
 * NIGUN_WRITE_STYLE_SIMILARITY=1 also writes docs/STYLE_SIMILARITY.md (the full table, the library
 * count of RhythmLibraryPatterns) and docs/audio/styles/<id>.mp3 (8 bars, 128 kbps, needs ffmpeg).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class StyleDistinctnessTest {
    companion object {
        /** sounds the same, whatever the strokes */
        const val AUDIO_MAX = 0.90
        /** plays the same strokes ... */
        const val PATTERN_MAX = 0.80
        /** ... with a similar sound */
        const val AUDIO_NEAR = 0.75
        const val BARS = 8
        const val GRID = 48
        const val KIT_MIN_DB = 1.5
    }

    @After fun restoreLiveUi() {
        studio.nigun.ui.theme.LiveUi.enabled = true
        // leave the one native engine of the process silent for the next test: no band, no tails, no maqam
        if (::h.isInitialized) {
            arr.stop(ending = false)
            h.vm.setKey(0, studio.nigun.model.ScaleType.MAJOR)
            h.idle()
            h.render(0.5)
            NativeEngine.nativeResetDsp()
            h.render(0.5)
        }
    }

    private lateinit var h: StudioHarness
    private val arr get() = h.vm.arranger as ArrangerControllerImpl

    // ------------------------------------------------------------------ pattern (offline, the native arranger)

    private fun events(s: BandStyle, bars: Int = BARS): LongArray {
        val bar = s.barTicks.toLong()
        val cmds = intArrayOf(ArrangerApi.CMD_CHORD, ChordDetector.pack(Chord(0, ChordType.MAJ)), 0, ArrangerApi.CMD_START, 0, 0)
        return NativeEngine.nativeArrangeOffline(StyleEncoder.encode(s), longArrayOf(0, 0), cmds, bar * bars) ?: LongArray(0)
    }

    /** (bin, class) -> number of bars it is struck in */
    fun drumHistogram(s: BandStyle): Map<Int, Int> {
        val bar = s.barTicks.toLong()
        val ev = events(s)
        val drums = s.parts.indices.filter { s.parts[it].role == PartRole.DRUMS }.toSet()
        val perBar = HashMap<Long, HashSet<Int>>()
        var i = 0
        while (i + 4 < ev.size) {
            if (ev[i + 3] != 0L && ev[i + 1].toInt() in drums) {
                val b = ev[i] / bar
                val bin = ((ev[i] % bar) * GRID / bar).toInt()
                perBar.getOrPut(b) { HashSet() } += bin * 8 + DrumRole.of(ev[i + 2].toInt()).ordinal
            }
            i += 5
        }
        val out = HashMap<Int, Int>()
        perBar.values.forEach { set -> set.forEach { out[it] = (out[it] ?: 0) + 1 } }
        return out
    }

    fun weightedJaccard(a: Map<Int, Int>, b: Map<Int, Int>): Double {
        var mn = 0.0; var mx = 0.0
        for (k in a.keys + b.keys) { val x = a[k] ?: 0; val y = b[k] ?: 0; mn += min(x, y); mx += max(x, y) }
        return if (mx == 0.0) 1.0 else mn / mx
    }

    /** The bass part of Main A, first two bars: (bar, position on a 48-step bar, pitch class) of every note. */
    private fun bassLine(s: BandStyle): Set<Int> {
        val k = s.parts.indexOfFirst { it.role == PartRole.BASS }.takeIf { it >= 0 } ?: return emptySet()
        val sec = s.section(SectionKind.MAIN, 0) ?: return emptySet()
        return sec.parts[k].filter { it.tick < 2 * s.barTicks }.map { n ->
            (n.tick / s.barTicks) * 10000 + (n.tick % s.barTicks) * GRID / s.barTicks * 100 + n.note % 12 }.toSet()
    }

    // ------------------------------------------------------------------ audio (the whole app stack)

    class Audio(val onset: DoubleArray, val spectrum: DoubleArray, val l: FloatArray, val r: FloatArray)

    private fun render(style: BandStyle, tempo: Int = style.tempo): Audio {
        arr.stop(ending = false)
        h.render(0.3)
        NativeEngine.nativeResetDsp()
        h.render(0.3)
        arr.refreshState()
        val sc = style.scale
        h.vm.setKey(0, if (sc != null && sc.isMaqam) sc else studio.nigun.model.ScaleType.MAJOR)
        arr.selectStyle(style)
        h.vm.setTempo(tempo.toFloat())
        h.idle()
        arr.variation(0)
        arr.setBandChord(Chord(0, ChordType.MAJ))
        arr.start(intro = false)
        h.idle()
        val barSec = style.barTicks / 960.0 * 60.0 / tempo
        // the band starts at the next audio block: everything from here is bar 1 beat 1 (within a block)
        val (l, r) = h.render(barSec * BARS + 0.05)
        arr.stop(ending = false)
        h.idle()
        return analyse(l, r, barSec)
    }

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
            val ang = -2 * Math.PI / len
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

    fun analyse(l: FloatArray, r: FloatArray, barSec: Double): Audio {
        val n = 2048; val hop = 512; val sr = 48000.0
        val win = DoubleArray(n) { 0.5 - 0.5 * cos(2 * Math.PI * it / n) }
        val onsetEdges = doubleArrayOf(20.0, 150.0, 600.0, 3000.0, 20000.0)
        val specEdges = DoubleArray(25) { 50.0 * Math.pow(16000.0 / 50.0, it / 24.0) }
        val frames = (l.size - n) / hop
        val onset = DoubleArray(4 * GRID)
        val spec = DoubleArray(24)
        var prev: DoubleArray? = null
        val re = DoubleArray(n); val im = DoubleArray(n)
        for (f in 0 until frames) {
            val o = f * hop
            for (i in 0 until n) { re[i] = (l[o + i] + r[o + i]) * 0.5 * win[i]; im[i] = 0.0 }
            fft(re, im)
            val ob = DoubleArray(4); val sb = DoubleArray(24)
            for (k in 1 until n / 2) {
                val hz = k * sr / n
                val p = re[k] * re[k] + im[k] * im[k]
                for (b in 0 until 4) if (hz >= onsetEdges[b] && hz < onsetEdges[b + 1]) ob[b] += p
                for (b in 0 until 24) if (hz >= specEdges[b] && hz < specEdges[b + 1]) sb[b] += p
            }
            val lob = DoubleArray(4) { ln(ob[it] + 1e-9) }
            for (b in 0 until 24) spec[b] += sb[b]
            prev?.let { pv ->
                val t = (o + n / 2) / sr
                val bin = (((t / barSec) % 1.0) * GRID).toInt().coerceIn(0, GRID - 1)
                for (b in 0 until 4) onset[b * GRID + bin] += max(0.0, lob[b] - pv[b])
            }
            prev = lob
        }
        val ls = DoubleArray(24) { 10 * Math.log10(spec[it] / frames + 1e-12) }
        val mean = ls.average()
        return Audio(onset, DoubleArray(24) { ls[it] - mean }, l, r)
    }

    fun corr(x: DoubleArray, y: DoubleArray): Double {
        val mx = x.average(); val my = y.average()
        var sxy = 0.0; var sxx = 0.0; var syy = 0.0
        for (k in x.indices) { sxy += (x[k] - mx) * (y[k] - my); sxx += (x[k] - mx) * (x[k] - mx); syy += (y[k] - my) * (y[k] - my) }
        return sxy / sqrt(sxx * syy + 1e-30)
    }

    fun audioSim(a: Audio, b: Audio) = 0.6 * corr(a.onset, b.onset) + 0.4 * corr(a.spectrum, b.spectrum)

    // ------------------------------------------------------------------ the test

    @Test fun everyStyleSoundsLikeItself() {
        h = StudioHarness()
        studio.nigun.ui.theme.LiveUi.enabled = false
        studio.nigun.instruments.SampleSetIds.all.forEach { NativeEngine.nativeLoadSampleSet(it) }
        NativeEngine.nativeLoadSpace(ReverbSpace.DEFAULT.id)
        h.idle()
        val write = System.getenv("NIGUN_WRITE_STYLE_SIMILARITY") == "1"
        val styles = StyleLibrary.all.filter { !it.rubato }
        val t0 = System.currentTimeMillis()
        val pat = styles.associate { it.id to drumHistogram(it) }
        val raw = LinkedHashMap<String, Audio>()
        for (s in styles) raw[s.id] = render(s)
        // control: the same style 10 % faster must be seen as the same
        val ctlStyle = styles.first { it.id == StyleLibrary.defaultId }
        val ctlRaw = render(ctlStyle, (ctlStyle.tempo * 1.1).toInt())
        // the spectra as each style differs from the others (every band's level standardised over the styles):
        // all mixes share the same overall tilt, which would make every pair look alike
        val mean = DoubleArray(24) { b -> raw.values.map { it.spectrum[b] }.average() }
        val sd = DoubleArray(24) { b -> sqrt(raw.values.map { (it.spectrum[b] - mean[b]).let { d -> d * d } }.average()).coerceAtLeast(0.5) }
        fun z(a: Audio) = Audio(a.onset, DoubleArray(24) { (a.spectrum[it] - mean[it]) / sd[it] }, a.l, a.r)
        val aud = raw.mapValues { z(it.value) }
        val ctl = z(ctlRaw)
        val ctlAudio = audioSim(aud[ctlStyle.id]!!, ctl)
        val secs = (System.currentTimeMillis() - t0) / 1000.0

        data class Pair2(val a: String, val b: String, val p: Double, val o: Double, val sp: Double, val au: Double) {
            val close get() = au >= AUDIO_MAX || (p >= PATTERN_MAX && au >= AUDIO_NEAR)
        }
        val pairs = ArrayList<Pair2>()
        for (i in styles.indices) for (j in i + 1 until styles.size) {
            val a = styles[i].id; val b = styles[j].id
            val x = aud[a]!!; val y = aud[b]!!
            pairs += Pair2(a, b, weightedJaccard(pat[a]!!, pat[b]!!), corr(x.onset, y.onset), corr(x.spectrum, y.spectrum), audioSim(x, y))
        }
        val close = pairs.filter { it.close }
        val bass = styles.associate { it.id to bassLine(it) }
        // the same bass line: >= 90 % of the notes of the first two bars in the same places on the same pitch classes
        val sameBass = ArrayList<String>()
        for (i in styles.indices) for (j in i + 1 until styles.size) {
            val a = bass[styles[i].id]!!; val b = bass[styles[j].id]!!
            if (a.isNotEmpty() && b.isNotEmpty() && RhythmLibraryPatterns.jaccard(a, b) >= 0.9) sameBass += "${styles[i].id} = ${styles[j].id}"
        }

        val rep = StringBuilder()
        rep.appendLine(String.format("%d styles rendered in %.0f s; control (%s at +10 %% tempo): audio %.3f", styles.size, secs, ctlStyle.id, ctlAudio))
        rep.appendLine("closest by pattern:")
        pairs.sortedByDescending { it.p }.take(12).forEach { rep.appendLine(String.format("  %-28s %-28s pattern %.2f audio %.2f (onset %.2f spectrum %.2f)", it.a, it.b, it.p, it.au, it.o, it.sp)) }
        rep.appendLine("closest by audio:")
        pairs.sortedByDescending { it.au }.take(12).forEach { rep.appendLine(String.format("  %-28s %-28s pattern %.2f audio %.2f (onset %.2f spectrum %.2f)", it.a, it.b, it.p, it.au, it.o, it.sp)) }
        rep.appendLine("too close: ${close.size}; same bass line: $sameBass")
        println(rep)

        if (write) writeDoc(styles, pairs.map { listOf(it.a, it.b, it.p, it.o, it.sp, it.au, it.close) }, ctlAudio, aud, measureKits())

        assertTrue("the control (the same style 10 % faster, audio ${"%.3f".format(ctlAudio)}) must count as too close: the measure cannot see a copy",
            ctlAudio >= AUDIO_MAX)
        assertTrue("styles too close (audio >= $AUDIO_MAX, or pattern >= $PATTERN_MAX and audio >= $AUDIO_NEAR):\n" +
            close.joinToString("\n") { "${it.a} ~ ${it.b}: pattern ${"%.2f".format(it.p)}, audio ${"%.2f".format(it.au)}" }, close.isEmpty())
        assertTrue("styles with the same Main A bass line: $sameBass", sameBass.isEmpty())
    }

    // ------------------------------------------------------------------ the kits themselves

    /**
     * The drum kit presets the styles use play one groove (kick, snare, hats, toms, crash) and must not
     * sound alike (round 5: the sampled kits played the one recorded kit whatever their setting). Measure:
     * the mean spectrum (24 log bands) of the groove, loudness-normalised; the RMS difference between two
     * kits in dB. Too alike: under [KIT_MIN_DB].
     */
    @Test fun everyKitSoundsLikeItself() {
        h = StudioHarness()
        studio.nigun.ui.theme.LiveUi.enabled = false
        studio.nigun.instruments.SampleSetIds.all.forEach { NativeEngine.nativeLoadSampleSet(it) }
        NativeEngine.nativeLoadSpace(ReverbSpace.DEFAULT.id)
        h.idle()
        val pairs = measureKits()
        val alike = pairs.filter { it.third < KIT_MIN_DB }
        assertTrue("kits that sound alike (< $KIT_MIN_DB dB): " + alike.joinToString { "${it.first} ~ ${it.second} ${"%.1f".format(it.third)}" }, alike.isEmpty())
    }

    /** Every kit pair's spectral difference (dB RMS over 24 bands), closest first. */
    private fun measureKits(): List<Triple<String, String, Double>> {
        val kits = listOf("drums.acoustic", "drums.tight", "drums.rock", "drums.oriental", "drums.wedding", "klezmer.drums", "drums.jazz",
            "drums.808", "drums.909", "drums.lofi", "drums.world")
        val groove = listOf(0 to 36, 0 to 42, 480 to 42, 960 to 38, 960 to 42, 1440 to 42, 1680 to 36, 1920 to 36, 1920 to 42, 2400 to 42,
            2880 to 38, 2880 to 42, 3120 to 48, 3360 to 45, 3600 to 41, 3840 to 49, 3840 to 36)
        val spec = LinkedHashMap<String, DoubleArray>()
        for (k in kits) {
            val st = BandStyle(id = "test.kit.$k", nameEn = k, nameHe = k, group = studio.nigun.arranger.StyleGroup.POP, rhythmId = null, tempo = 120,
                tempoMin = 60, tempoMax = 200, beatsPerBar = 4, beatUnit = 4,
                parts = listOf(studio.nigun.arranger.StylePart(PartRole.DRUMS, k, 0, 127, nameEn = "Drums", nameHe = "תופים")),
                sections = listOf(studio.nigun.arranger.StyleSection(SectionKind.MAIN, 0, 2,
                    listOf(groove.map { (t, n) -> studio.nigun.arranger.PatternNote(t, 120, n, 0.8f) }))))
            arr.stop(ending = false); h.render(0.3); NativeEngine.nativeResetDsp(); h.render(0.2)
            arr.selectStyle(st)
            h.vm.setTempo(120f); h.idle()
            arr.variation(0)
            arr.start(intro = false); h.idle()
            val (l, r) = h.render(4.0)
            arr.stop(ending = false); h.idle()
            spec[k] = analyse(l, r, 2.0).spectrum
        }
        val rep = StringBuilder("kit spectra, RMS difference in dB (closest first):\n")
        val pairs = ArrayList<Triple<String, String, Double>>()
        for (i in kits.indices) for (j in i + 1 until kits.size) {
            val a = spec[kits[i]]!!; val b = spec[kits[j]]!!
            pairs += Triple(kits[i], kits[j], sqrt((0 until 24).sumOf { (a[it] - b[it]) * (a[it] - b[it]) } / 24))
        }
        pairs.sortedBy { it.third }.forEach { rep.appendLine(String.format("  %-16s %-16s %.1f dB", it.first, it.second, it.third)) }
        println(rep)
        return pairs.sortedBy { it.third }
    }

    // ------------------------------------------------------------------ the doc and the audio files

    private fun root() = generateSequence(File("").absoluteFile) { it.parentFile }.first { File(it, "app/src/main/java").exists() }

    private fun writeDoc(styles: List<BandStyle>, rows: List<List<Any>>, ctl: Double, aud: Map<String, Audio>, kits: List<Triple<String, String, Double>>) {
        val root = root()
        val dir = File(root, "docs/audio/styles").apply { mkdirs() }
        val ffmpeg = listOf("/usr/bin/ffmpeg", "/usr/local/bin/ffmpeg").firstOrNull { File(it).canExecute() }
        if (ffmpeg != null) for ((id, a) in aud) {
            val wav = File.createTempFile("style", ".wav")
            writeWav(wav, a.l, a.r)
            val mp3 = File(dir, "$id.mp3")
            ProcessBuilder(ffmpeg, "-y", "-loglevel", "error", "-i", wav.path, "-codec:a", "libmp3lame", "-b:a", "128k", mp3.path)
                .redirectErrorStream(true).start().waitFor()
            wav.delete()
        }
        val lib = RhythmLibraryPatterns.analyse(RhythmLibrary.all)
        val sb = StringBuilder()
        sb.appendLine("# Style similarity (round 5)")
        sb.appendLine()
        sb.appendLine("Generated by `StyleDistinctnessTest` (NIGUN_WRITE_STYLE_SIMILARITY=1). Do not edit by hand.")
        sb.appendLine()
        sb.appendLine("## Why the rhythms sounded the same (round 5)")
        sb.appendLine()
        sb.appendLine("Start and every scene play Main A, and Main A was the bare dum/tek skeleton: every ornament layer was off on A")
        sb.appendLine("by default, so maqsum, saidi, baladi and nawari, which differ by one stroke, played the same doum-tek; on top")
        sb.appendLine("of that the band's bass and comping were one template (Main A's bass played the same two notes under most")
        sb.appendLine("4/4 styles), every style of a family took the same generic tek-ka pickup, and a drum kit with a sample pack")
        sb.appendLine("played the one recorded kit whatever its kit setting (the acoustic, rock, oriental and wedding kits differed")
        sb.appendLine("by their effects only).")
        sb.appendLine()
        sb.appendLine("The same test on the code before the fix (c872cf9): **3 pairs too close** (`takht.classic` ~ `takht.sikah` audio")
        sb.appendLine("0.94; `mizrahi.maqsum` ~ `oriental.baladi` pattern 0.83, audio 0.93; `wedding.dabke` ~ `wedding.levant` pattern")
        sb.appendLine("1.00, audio 0.89), **88 pairs of styles with the same Main A bass line**, and the kits: `drums.acoustic` ~")
        sb.appendLine("`drums.oriental` 0.1 dB, `drums.oriental` ~ `klezmer.drums` 0.9 dB, `drums.acoustic` ~ `klezmer.drums` 1.0 dB,")
        sb.appendLine("`drums.acoustic` ~ `drums.rock` 1.1 dB (now every kit pair differs by at least $KIT_MIN_DB dB; table below).")
        sb.appendLine()
        sb.appendLine("Every named style's **Main A** (what Start and the scenes play), 8 bars on C major (maqam styles over their")
        sb.appendLine("maqam on C), measured two ways:")
        sb.appendLine()
        sb.appendLine("- **pattern**: the drum strokes the native arranger plays, as (position on a 48-step bar, sound class),")
        sb.appendLine("  weighted Jaccard over the 8 bars (1 = the same strokes in the same places).")
        sb.appendLine("- **audio**: the rendered audio through the whole app stack, tempo-normalised: onset strength of 4 bands")
        sb.appendLine("  (<150 Hz, 150-600 Hz, 600 Hz-3 kHz, >3 kHz) folded onto a 48-step bar, correlated (onset); the mean")
        sb.appendLine("  spectrum in 24 log bands, loudness-normalised and standardised per band over all the styles (the tilt every")
        sb.appendLine("  mix shares does not count), correlated (spectrum); audio = 0.6 onset + 0.4 spectrum.")
        sb.appendLine()
        sb.appendLine("A pair is **too close** when it sounds the same (audio >= $AUDIO_MAX), or plays the same strokes with a similar sound")
        sb.appendLine("(pattern >= $PATTERN_MAX and audio >= $AUDIO_NEAR). Control: `${StyleLibrary.defaultId}` against itself")
        sb.appendLine(String.format("played 10 %% faster scores audio %.3f (too close, as it must: the measure sees \"the same kit with another tempo\").", ctl))
        sb.appendLine()
        val close = rows.count { it[6] as Boolean }
        sb.appendLine("**Too close: $close pairs** of ${rows.size}.")
        sb.appendLine()
        sb.appendLine("## The styles")
        sb.appendLine()
        sb.appendLine("| style | rhythm | meter | tempo | feel % | drums | audio |")
        sb.appendLine("|---|---|---|---|---|---|---|")
        for (s in styles) sb.appendLine("| `${s.id}` | ${s.rhythmId ?: "-"} | ${s.beatsPerBar}/${s.beatUnit} | ${s.tempo} | ${s.feel} | " +
            s.parts.filter { it.role == PartRole.DRUMS }.joinToString(", ") { it.presetId } + " | [mp3](audio/styles/${s.id}.mp3) |")
        sb.appendLine()
        sb.appendLine("## Closest 25 pairs (by audio)")
        sb.appendLine()
        sb.appendLine("| style A | style B | pattern | onset | spectrum | audio | too close |")
        sb.appendLine("|---|---|---|---|---|---|---|")
        fun row(r: List<Any>) = String.format("| `%s` | `%s` | %.2f | %.2f | %.2f | %.2f | %s |", r[0], r[1], r[2], r[3], r[4], r[5], if (r[6] as Boolean) "**yes**" else "no")
        rows.sortedByDescending { it[5] as Double }.take(25).forEach { sb.appendLine(row(it)) }
        sb.appendLine()
        sb.appendLine("## Closest 15 pairs (by pattern)")
        sb.appendLine()
        sb.appendLine("| style A | style B | pattern | onset | spectrum | audio | too close |")
        sb.appendLine("|---|---|---|---|---|---|---|")
        rows.sortedByDescending { it[2] as Double }.take(15).forEach { sb.appendLine(row(it)) }
        sb.appendLine()
        sb.appendLine("## The drum kits")
        sb.appendLine()
        sb.appendLine("One groove (kick, snare, hats, toms, crash) on every kit the styles use; mean spectrum (24 log bands),")
        sb.appendLine("loudness-normalised; RMS difference in dB. Must be >= $KIT_MIN_DB dB for every pair.")
        sb.appendLine()
        sb.appendLine("| kit | kit | difference |")
        sb.appendLine("|---|---|---|")
        kits.take(15).forEach { (a, b, d) -> sb.appendLine(String.format("| `%s` | `%s` | %.1f dB |", a, b, d)) }
        sb.appendLine()
        sb.append(lib.markdown)
        sb.appendLine()
        sb.appendLine("## Every pair")
        sb.appendLine()
        sb.appendLine("| style A | style B | pattern | onset | spectrum | audio | too close |")
        sb.appendLine("|---|---|---|---|---|---|---|")
        rows.sortedWith(compareBy({ it[0] as String }, { it[1] as String })).forEach { sb.appendLine(row(it)) }
        File(root, "docs/STYLE_SIMILARITY.md").writeText(sb.toString())
    }

    private fun writeWav(f: File, l: FloatArray, r: FloatArray) {
        val n = l.size
        val out = java.io.DataOutputStream(java.io.BufferedOutputStream(f.outputStream()))
        fun i32(v: Int) { out.write(v and 255); out.write((v shr 8) and 255); out.write((v shr 16) and 255); out.write((v shr 24) and 255) }
        fun i16(v: Int) { out.write(v and 255); out.write((v shr 8) and 255) }
        out.writeBytes("RIFF"); i32(36 + n * 4); out.writeBytes("WAVEfmt "); i32(16); i16(1); i16(2); i32(48000); i32(48000 * 4); i16(4); i16(16)
        out.writeBytes("data"); i32(n * 4)
        for (i in 0 until n) {
            i16((l[i].coerceIn(-1f, 1f) * 32767).toInt()); i16((r[i].coerceIn(-1f, 1f) * 32767).toInt())
        }
        out.close()
    }
}

/**
 * How many truly different core patterns the rhythm library has (round 5): each rhythm's Main A as it
 * plays by default, as strokes (position on a 48-step bar of its cycle, sound class), compared within
 * the same meter. Shared with [StyleDistinctnessTest] (the doc) and RhythmLibraryPatternTest.
 */
object RhythmLibraryPatterns {
    class Result(val total: Int, val exact: List<List<Rhythm>>, val byClass: List<List<Rhythm>>, val near: List<Triple<Rhythm, Rhythm, Double>>,
                 val distinctByClass: Int, val skeletons: Int, val coarse: List<List<Rhythm>>, val markdown: String)

    /** [coarse]: three classes only (low, back, everything else), as the round-5 diagnosis counted */
    private fun strokes(r: Rhythm, skeletonOnly: Boolean, coarse: Boolean = false): Set<Int> {
        val out = HashSet<Int>()
        for ((n, l) in r.main.lines) {
            val role = DrumRole.of(n)
            if (skeletonOnly && role != DrumRole.LOW && role != DrumRole.BACK) continue
            val cls = if (coarse) minOf(role.ordinal, 2) else role.ordinal
            for (i in l.indices) if (l[i] != '-') out += (i * 48 / l.length) * 8 + cls
        }
        return out
    }

    fun jaccard(a: Set<Int>, b: Set<Int>): Double = if (a.isEmpty() && b.isEmpty()) 1.0 else (a intersect b).size.toDouble() / (a union b).size

    fun analyse(all: List<Rhythm>, nearAt: Double = 0.9): Result {
        val exact = all.groupBy { it.meter + ":" + it.main.lines.toSortedMap() }.values.filter { it.size > 1 }
        val cls = all.groupBy { it.meter + ":" + it.bars(it.main) + ":" + strokes(it, false).sorted() }
        val skel = all.groupBy { it.meter + ":" + it.bars(it.main) + ":" + strokes(it, true).sorted() }
        val coarse = all.groupBy { it.meter + ":" + it.bars(it.main) + ":" + strokes(it, false, coarse = true).sorted() }
        val near = ArrayList<Triple<Rhythm, Rhythm, Double>>()
        val st = all.associateWith { strokes(it, false) }
        for (i in all.indices) for (j in i + 1 until all.size) {
            val a = all[i]; val b = all[j]
            if (a.meter != b.meter || a.bars(a.main) != b.bars(b.main)) continue
            val s = jaccard(st[a]!!, st[b]!!)
            if (s >= nearAt) near += Triple(a, b, s)
        }
        val dup = cls.values.filter { it.size > 1 }
        val md = StringBuilder()
        md.appendLine("## The rhythm library: how many different patterns")
        md.appendLine()
        md.appendLine("Each of the ${all.size} rhythms' Main A as it plays by default (ornament layers included), as strokes on a")
        md.appendLine("48-step grid per cycle by sound class (low: kick/doum; back: snare/tek/clap; time: hats/ka/jingles; open; hand; bell).")
        md.appendLine()
        md.appendLine("- exactly the same notes on the same steps: **${exact.sumOf { it.size - 1 }}** duplicates" +
            (if (exact.isEmpty()) "" else " (" + exact.joinToString("; ") { g -> g.joinToString(" = ") { it.id } } + ")"))
        md.appendLine("- distinct patterns by sound class: **${cls.size}** of ${all.size} (${all.size - cls.size} rhythms repeat another's pattern on other drums or under another name)")
        md.appendLine("- distinct patterns with only three classes (low / back / everything else on the same step counts as one): **${coarse.size}**")
        md.appendLine("- distinct low/back skeletons (doum/tek, kick/snare only): **${skel.size}** (${all.size - skel.size} rhythms share their skeleton with another")
        md.appendLine("  and differ in their time, hand and bell layers, kit, tempo or swing)")
        md.appendLine("- pairs at >= 90 % stroke overlap (same meter): **${near.size}**")
        md.appendLine()
        if (dup.isNotEmpty()) {
            md.appendLine("Same pattern by sound class (they differ only in which drum of a class plays, or in velocity):")
            md.appendLine()
            dup.sortedByDescending { it.size }.forEach { g -> md.appendLine("- " + g.joinToString(", ") { "`${it.id}`" }) }
            md.appendLine()
        }
        val cg = coarse.values.filter { it.size > 1 }
        if (cg.isNotEmpty()) {
            md.appendLine("Same pattern with three classes (a hi-hat, a shaker and a conga on the same steps count as the same):")
            md.appendLine()
            cg.sortedByDescending { it.size }.forEach { g -> md.appendLine("- " + g.joinToString(", ") { "`${it.id}`" }) }
            md.appendLine()
        }
        val sg = skel.values.filter { it.size > 2 }
        if (sg.isNotEmpty()) {
            md.appendLine("Skeletons shared by three or more rhythms:")
            md.appendLine()
            sg.sortedByDescending { it.size }.forEach { g -> md.appendLine("- ${g.size}: " + g.joinToString(", ") { "`${it.id}`" }) }
            md.appendLine()
        }
        if (near.isNotEmpty()) {
            md.appendLine("Pairs at >= 90 % overlap:")
            md.appendLine()
            near.sortedByDescending { it.third }.forEach { (a, b, s) -> md.appendLine(String.format("- `%s` ~ `%s` %.2f", a.id, b.id, s)) }
            md.appendLine()
        }
        return Result(all.size, exact, dup, near, cls.size, skel.size, coarse.values.filter { it.size > 1 }, md.toString())
    }
}
