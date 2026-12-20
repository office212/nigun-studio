package studio.nigun.sound

import java.io.File
import kotlin.math.abs
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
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
import studio.nigun.instruments.PresetLevels
import studio.nigun.instruments.Presets
import studio.nigun.model.Clip
import studio.nigun.model.ClipKind
import studio.nigun.model.Note
import studio.nigun.model.Project
import studio.nigun.model.SnapshotEncoder
import studio.nigun.model.Track

/**
 * Level balance of every preset, measured through the real engine (host build, same JNI as on the
 * phone): each preset plays a typical phrase in its own register (a few melody notes and a held
 * chord, or its own drum strokes) with the fader at 0 dB, no sends, master chain off. Its
 * integrated loudness (ITU-R BS.1770, gated) must sit within +-1.5 LU of [TARGET], and no sample
 * may clip at the track output. The only exception: presets so spiky (dry drums, muted guitar) that
 * their peaks reach -1 dBFS before their loudness reaches the target; those are set to that peak.
 *
 * Run with -Dnigun.writeLevels=true (or env NIGUN_WRITE_LEVELS=1) to rewrite
 * instruments/PresetLevels.kt with the gains that bring every preset to the target; the table goes
 * into each preset's GAIN parameter (it travels with the preset, unlike the mixer fader).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class PresetLevelTest {
    private val sr = 48000

    private fun register(p: Preset): Int = when (p.instrumentId) {
        InstrumentIds.BASS -> 38
        InstrumentIds.CELLO -> 48
        InstrumentIds.VIOLIN, InstrumentIds.ARABIC_VIOLIN, InstrumentIds.REBAB -> 64
        InstrumentIds.FLUTE, InstrumentIds.NEY, InstrumentIds.KAWALA -> 69
        InstrumentIds.CLARINET, InstrumentIds.SAX -> 60
        InstrumentIds.MIZMAR, InstrumentIds.TRUMPET -> 64
        InstrumentIds.BRASS -> 53
        InstrumentIds.OUD -> 55
        InstrumentIds.GUITAR -> 52
        InstrumentIds.MALLETS -> 69
        else -> when (p.family) { Family.LEAD -> 69; Family.BASS -> 38; Family.PAD -> 57; else -> 60 }
    }

    /** A typical phrase: five melody notes (quarters at 120 BPM) and a held triad. */
    private fun phrase(p: Preset): List<Note> {
        if (p.kind == Kind.DRUMS) {
            val main = Presets.mainNotes(p)
            return (0 until 2).flatMap { r -> main.mapIndexed { i, n -> Note(n, (r * main.size + i) * 480L, 120L, 0.8f) } }
        }
        val n = register(p)
        val mono = (p.params[TrackParam.MONO] ?: 0f) > 0.5f
        val mel = listOf(0, 2, 4, 5, 7).mapIndexed { i, d -> Note(n + d, i * 960L, 900L, 0.8f) }
        val chord = if (mono) listOf(n + 4) else listOf(n, n + 4, n + 7)
        return mel + chord.map { Note(it, 5 * 960L, 2880L, 0.75f) }
    }

    private fun render(p: Preset): Pair<FloatArray, FloatArray> {
        val pack = (p.params[TrackParam.SMP_SET] ?: 0f).toInt()
        if (pack > 0) check(NativeEngine.nativeLoadSampleSet(pack)) { "pack $pack" }
        val params = p.toParamMap().toMutableMap()
        params[TrackParam.SEND_A.name] = 0f; params[TrackParam.SEND_B.name] = 0f
        params[TrackParam.VOLUME_DB.name] = 0f; params[TrackParam.PAN.name] = 0f
        val track = Track(id = "t", name = p.id, type = p.trackType, slot = 0, presetId = p.id, params = params,
            clips = listOf(Clip("c", ClipKind.MIDI, 0L, 20000L, notes = phrase(p))))
        val project = Project(id = "levels", name = "levels", tempo = 120f, tracks = listOf(track))
        NativeEngine.nativeStopTransport()
        check(NativeEngine.nativeCommitSong(SnapshotEncoder.encode(project)) == null)
        NativeEngine.nativeSetTrackParams(0, track.paramArray())
        NativeEngine.nativeResetDsp()
        NativeEngine.nativePlay(0.0, 0)
        val seconds = if (p.kind == Kind.DRUMS) Presets.mainNotes(p).size * 0.5 + 1.0 else 5.0
        val block = 480
        val n = (seconds * sr).toInt() / block * block
        val l = FloatArray(n); val r = FloatArray(n)
        val bl = FloatArray(block); val br = FloatArray(block)
        var i = 0
        while (i < n) {
            check(NativeEngine.nativeRenderBlock(bl, br, null))
            System.arraycopy(bl, 0, l, i, block); System.arraycopy(br, 0, r, i, block)
            i += block
        }
        NativeEngine.nativeStopTransport()
        return l to r
    }

    @Test fun everyPresetSitsInTheBalanceWindow() {
        NativeEngine.nativeCreate()
        for ((m, v) in listOf(MasterParam.MASTERING_ON to 0f, MasterParam.LIMITER_ON to 0f, MasterParam.METRONOME_ON to 0f,
            MasterParam.TEMPO to 120f, MasterParam.MASTER_VOLUME_DB to 0f)) NativeEngine.nativeSetMasterParam(m.id, v)
        val write = System.getProperty("nigun.writeLevels") == "true" || System.getenv("NIGUN_WRITE_LEVELS") == "1"
        val presets = Presets.all.filter { it.family != Family.SAMPLER }
        val measured = LinkedHashMap<String, Double>()
        val peaks = LinkedHashMap<String, Double>()
        for (p in presets) {
            val (l, r) = render(p)
            measured[p.id] = Loudness.integrated(l, r)
            peaks[p.id] = 20 * log10(max(l.maxOf { abs(it) }, r.maxOf { abs(it) }).toDouble() + 1e-12)
        }
        val report = StringBuilder("preset\tLUFS\tpeak dBFS\tGAIN dB\n")
        for (p in presets) report.append("${p.id}\t${"%.1f".format(measured[p.id])}\t${"%.1f".format(peaks[p.id])}\t${"%.1f".format(p.params[TrackParam.GAIN] ?: 0f)}\n")
        val dir = File("build/levels").apply { mkdirs() }
        File(dir, "preset-levels.tsv").writeText(report.toString())
        val lufs = measured.values.sorted()
        println("preset loudness: min ${"%.1f".format(lufs.first())}, median ${"%.1f".format(lufs[lufs.size / 2])}, max ${"%.1f".format(lufs.last())} LUFS (target $TARGET)")
        if (write) {
            val src = generateSequence(File("").absoluteFile) { it.parentFile }.first { File(it, "app/src/main/java").exists() }
            val out = File(src, "app/src/main/java/studio/nigun/instruments/PresetLevels.kt")
            val sb = StringBuilder()
            sb.append("package studio.nigun.instruments\n\n")
            sb.append("/**\n * Per-preset gain (dB, the GAIN parameter) that brings each preset's typical phrase to $TARGET LUFS at\n")
            sb.append(" * a 0 dB fader. Generated by PresetLevelTest (-Dnigun.writeLevels=true); do not edit by hand.\n */\n")
            sb.append("object PresetLevels {\n    val gainDb: Map<String, Float> = mapOf(\n")
            for (p in presets) {
                val now = p.params[TrackParam.GAIN] ?: 0f
                var g = now + (TARGET - measured[p.id]!!).toFloat()
                // never let a preset clip at the track output: leave 1 dB under full scale
                g = min(g, now + (-1.0 - peaks[p.id]!!).toFloat())
                g = (g.coerceIn(-24f, 12f) * 10).roundToInt() / 10f
                sb.append("        \"${p.id}\" to ${g}f,\n")
            }
            sb.append("    )\n}\n")
            out.writeText(sb.toString())
            println("wrote ${out.path}")
            return
        }
        // Very spiky presets (dry drums, muted guitar) reach full scale before they reach the target:
        // they are allowed to stay under it when their peak already sits within 1.5 dB of -1 dBFS.
        val peakLimited = presets.filter { measured[it.id]!! < TARGET - WINDOW && peaks[it.id]!! > -2.5 }.map { it.id }.toSet()
        if (peakLimited.isNotEmpty()) println("peak-limited (spiky) presets under the target: " +
            peakLimited.joinToString { "$it ${"%.1f".format(measured[it])} LUFS" })
        val off = presets.filter { abs(measured[it.id]!! - TARGET) > WINDOW && it.id !in peakLimited }
            .map { "${it.id}: ${"%.1f".format(measured[it.id])} LUFS" }
        val clip = presets.filter { peaks[it.id]!! > -0.1 }.map { "${it.id}: peak ${"%.1f".format(peaks[it.id])} dBFS" }
        assertTrue("presets outside $TARGET +-$WINDOW LUFS:\n" + off.joinToString("\n"), off.isEmpty())
        assertTrue("presets clipping at the track output:\n" + clip.joinToString("\n"), clip.isEmpty())
    }

    companion object {
        const val TARGET = -20.0
        const val WINDOW = 1.5
    }
}

/** ITU-R BS.1770-4 integrated loudness (K-weighting at 48 kHz, 400 ms blocks, 75 % overlap, gates -70 / -10). */
object Loudness {
    private fun kweight(x: FloatArray): DoubleArray {
        val y = DoubleArray(x.size)
        var z1 = 0.0; var z2 = 0.0; var w1 = 0.0; var w2 = 0.0
        val b0 = 1.53512485958697; val b1 = -2.69169618940638; val b2 = 1.19839281085285
        val a1 = -1.69065929318241; val a2 = 0.73248077421585
        val c0 = 1.0; val c1 = -2.0; val c2 = 1.0; val d1 = -1.99004745483398; val d2 = 0.99007225036621
        for (i in x.indices) {
            val s = x[i].toDouble()
            val u = b0 * s + z1; z1 = b1 * s - a1 * u + z2; z2 = b2 * s - a2 * u
            val v = c0 * u + w1; w1 = c1 * u - d1 * v + w2; w2 = c2 * u - d2 * v
            y[i] = v
        }
        return y
    }
    fun integrated(l: FloatArray, r: FloatArray): Double {
        val kl = kweight(l); val kr = kweight(r)
        val blk = 19200; val hop = 4800
        val e = ArrayList<Double>()
        var s = 0
        while (s + blk <= kl.size) {
            var acc = 0.0
            for (i in s until s + blk) acc += kl[i] * kl[i] + kr[i] * kr[i]
            e += acc / blk
            s += hop
        }
        fun lk(z: Double) = -0.691 + 10 * log10(max(z, 1e-20))
        val abs = e.filter { lk(it) > -70 }
        if (abs.isEmpty()) return -120.0
        val rel = lk(abs.average()) - 10
        val g = abs.filter { lk(it) > rel }
        return lk(g.average())
    }
    fun db(x: Double) = 20 * log10(max(x, 1e-12))
    @Suppress("unused") private fun unused() = 10.0.pow(0)
}
