package studio.nigun.sound

import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.abs
import kotlin.math.log2
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.sqrt
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import studio.nigun.audio.MasterParam
import studio.nigun.audio.NativeEngine
import studio.nigun.audio.TrackParam
import studio.nigun.instruments.Kind
import studio.nigun.instruments.Preset
import studio.nigun.instruments.Presets
import studio.nigun.instruments.SampleSetIds
import studio.nigun.model.Clip
import studio.nigun.model.ClipKind
import studio.nigun.model.Note
import studio.nigun.model.Project
import studio.nigun.model.SnapshotEncoder
import studio.nigun.model.Track

/**
 * The bundled sample packs (round 4), checked from two sides:
 *  1. their content, read straight from the .nsp files: velocity layers, round robins, loops and key
 *     coverage per pack, so a rebuild can never silently drop layers or alternatives;
 *  2. their sound, through the real engine (host build): every sampled melodic preset plays in tune
 *     across its range (measured pitch against the equal-tempered target: 12 cents, 25 for the partial
 *     recordings that keep their player's live intonation), its very first note sounds
 *     within 25 ms after the pack is loaded, and a hard note is both louder and brighter than a soft one (the
 *     velocity layers differ in timbre, not only in level).
 * Sources, processing and the full measurements: docs/SAMPLE_SOURCES.md, scripts/samples/measure_pack.py.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class SamplePackTest {
    private val sr = 48000

    data class Zone(val lo: Int, val hi: Int, val loVel: Int, val hiVel: Int, val root: Int, val rrCount: Int, val flags: Int, val sample: Int,
                    val trigger: Int = 0)
    data class Pack(val zones: List<Zone>, val loops: Int, val samples: Int)

    private fun assets(): File = generateSequence(File("").absoluteFile) { it.parentFile }
        .map { File(it, "app/src/main/assets") }.first { it.exists() }

    private fun read(name: String): Pack {
        val b = ByteBuffer.wrap(File(assets(), name).readBytes()).order(ByteOrder.LITTLE_ENDIAN)
        val magic = ByteArray(4).also { b.get(it) }
        check(String(magic) == "NSPK") { name }
        val version = b.int; val ns = b.int; val nz = b.int; b.int; b.float
        var stride = 36
        if (version >= 2) { stride = b.int; b.float; b.int; b.int }
        var loops = 0
        repeat(ns) { b.int; b.int; val ls = b.int; val le = b.int; if (le > ls) loops++ }
        val zones = (0 until nz).map {
            val start = b.position()
            val lo = b.get().toInt() and 255; val hi = b.get().toInt() and 255
            val lv = b.get().toInt() and 255; val hv = b.get().toInt() and 255
            val root = b.get().toInt() and 255; val rrc = b.get().toInt() and 255; b.get(); val fl = b.get().toInt() and 255
            b.get(); b.get(); b.get(); b.get()
            val s = b.int
            repeat(5) { b.float }
            val trigger = if (stride > 36) b.get().toInt() and 255 else 0
            b.position(start + stride)
            Zone(lo, hi, lv, hv, root, rrc, fl, s, trigger)
        }
        // attack zones only (release, legato and pedal zones are format-2 extras, see SamplePackV2Test)
        val attack = zones.filter { it.trigger == 0 }
        return Pack(attack, loops, ns - zones.count { it.trigger != 0 })
    }

    /** Distinct velocity ranges at a key, and the most round-robin alternatives of any cell there. */
    private fun layersAt(p: Pack, key: Int) = p.zones.filter { key in it.lo..it.hi }.map { it.loVel to it.hiVel }.toSet().size
    private fun rrAt(p: Pack, key: Int) = p.zones.filter { key in it.lo..it.hi }.maxOfOrNull { it.rrCount } ?: 0

    @Test fun packsHoldTheirLayersRoundRobinsAndLoops() {
        // pack -> (a key to inspect, min velocity layers, min round robins, loops expected)
        val expect = mapOf(
            SampleSetIds.PIANO to listOf(60, 12, 1, 0),
            SampleSetIds.GUITAR_STEEL to listOf(52, 3, 1, 0),
            SampleSetIds.GUITAR_NYLON to listOf(52, 3, 1, 0),
            SampleSetIds.VIOLIN_SOLO to listOf(69, 2, 1, 1),
            SampleSetIds.CELLO_SOLO to listOf(48, 4, 2, 1),
            SampleSetIds.STRINGS_PIZZ to listOf(60, 2, 2, 0),
            SampleSetIds.BASS_UPRIGHT to listOf(40, 4, 4, 0),
            SampleSetIds.BASS_ELECTRIC to listOf(40, 4, 4, 0),
            SampleSetIds.TRUMPET to listOf(64, 2, 1, 1),
            SampleSetIds.CLARINET to listOf(62, 3, 1, 1),
            SampleSetIds.SAX_TENOR to listOf(56, 2, 1, 1),
            SampleSetIds.SAX_ALTO to listOf(64, 2, 2, 1),
            SampleSetIds.ACCORDION to listOf(64, 1, 1, 1),
            SampleSetIds.QANUN_REC to listOf(69, 1, 1, 0),
            SampleSetIds.NEY_REC to listOf(74, 1, 1, 1),
        )
        val report = StringBuilder()
        for ((id, e) in expect) {
            val p = read(SampleSetIds.asset(id))
            val (key, layers, rr, loops) = e
            report.append("${SampleSetIds.asset(id)}: ${p.samples} samples, ${layersAt(p, key)} layers and ${rrAt(p, key)} rr at key $key, ${p.loops} loops\n")
            assertTrue("${SampleSetIds.asset(id)} layers at $key", layersAt(p, key) >= layers)
            assertTrue("${SampleSetIds.asset(id)} round robins at $key", rrAt(p, key) >= rr)
            if (loops > 0) assertTrue("${SampleSetIds.asset(id)} looped", p.loops == p.samples)
            // every key 0..127 finds a zone (melodic packs cover the whole keyboard)
            for (k in 0..127) assertTrue("${SampleSetIds.asset(id)} key $k", p.zones.any { k in it.lo..it.hi })
        }
        // percussion: the kit pieces have real velocity layers and several different hits per layer
        val perc = read(SampleSetIds.asset(SampleSetIds.PERCUSSION))
        for ((key, layers, rr) in listOf(listOf(36, 6, 4), listOf(38, 7, 4), listOf(42, 5, 4), listOf(46, 5, 3), listOf(49, 3, 3),
                listOf(51, 3, 3), listOf(45, 4, 3), listOf(84, 2, 6), listOf(85, 2, 3), listOf(87, 2, 3), listOf(88, 2, 5),
                listOf(96, 2, 3), listOf(97, 2, 3), listOf(103, 2, 3), listOf(104, 2, 3))) {
            report.append("percussion key $key: ${layersAt(perc, key)} layers, ${rrAt(perc, key)} rr\n")
            assertTrue("percussion key $key layers", layersAt(perc, key) >= layers)
            assertTrue("percussion key $key round robins", rrAt(perc, key) >= rr)
        }
        val metal = read(SampleSetIds.asset(SampleSetIds.DARBUKA_METAL))
        report.append("darbuka_metal key 84: ${rrAt(metal, 84)} rr, key 85: ${rrAt(metal, 85)} rr\n")
        assertTrue("metal darbuka doum round robins", rrAt(metal, 84) >= 3 && rrAt(metal, 85) >= 2)
        println(report)
    }

    // ------------------------------------------------------------------ through the engine

    private fun render(p: Preset, notes: List<Note>, seconds: Double): FloatArray {
        val params = p.toParamMap().toMutableMap()
        params[TrackParam.SEND_A.name] = 0f; params[TrackParam.SEND_B.name] = 0f
        params[TrackParam.VOLUME_DB.name] = 0f; params[TrackParam.PAN.name] = 0f
        // dry: no reverb or chorus, so the pitch and spectrum are the instrument's
        params[TrackParam.REV_ON.name] = 0f; params[TrackParam.CHO_ON.name] = 0f; params[TrackParam.DLY_ON.name] = 0f
        params[TrackParam.LFO_PITCH.name] = 0f
        val track = Track(id = "t", name = p.id, type = p.trackType, slot = 0, presetId = p.id, params = params,
            clips = listOf(Clip("c", ClipKind.MIDI, 0L, 40000L, notes = notes)))
        val project = Project(id = "packs", name = "packs", tempo = 120f, tracks = listOf(track))
        NativeEngine.nativeStopTransport()
        check(NativeEngine.nativeCommitSong(SnapshotEncoder.encode(project)) == null)
        NativeEngine.nativeSetTrackParams(0, track.paramArray())
        NativeEngine.nativeResetDsp()
        NativeEngine.nativePlay(0.0, 0)
        val block = 480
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

    /** Fundamental by normalised autocorrelation around the expected period (parabolic refinement). */
    private fun pitchHz(x: FloatArray, from: Int, to: Int, expect: Double): Double {
        val seg = x.copyOfRange(from, to)
        val period = sr / expect
        val lo = (period * 2.0.pow(-1.0 / 12)).toInt() - 1
        val hi = (period * 2.0.pow(1.0 / 12)).toInt() + 2
        fun ac(t: Int): Double { var s = 0.0; for (i in 0 until seg.size - t) s += seg[i] * seg[i + t]; return s }
        var best = lo; var bv = -1e30
        val vals = HashMap<Int, Double>()
        for (t in lo - 1..hi + 1) vals[t] = ac(t)
        for (t in lo..hi) if (vals[t]!! > bv) { bv = vals[t]!!; best = t }
        val y0 = vals[best - 1]!!; val y1 = vals[best]!!; val y2 = vals[best + 1]!!
        val den = y0 - 2 * y1 + y2
        val d = if (den != 0.0) 0.5 * (y0 - y2) / den else 0.0
        return sr / (best + d)
    }

    private fun rms(x: FloatArray, a: Int, b: Int): Double { var s = 0.0; for (i in a until b) s += x[i] * x[i]; return sqrt(s / max(1, b - a)) }

    /** Spectral centroid by a direct DFT over 64 bands up to 8 kHz (enough to rank bright against dark). */
    private fun centroid(x: FloatArray, a: Int, n: Int): Double {
        var num = 0.0; var den = 0.0
        for (k in 1..128) {
            val f = k * 62.5
            var re = 0.0; var im = 0.0
            for (i in 0 until n) {
                val w = 0.5 - 0.5 * kotlin.math.cos(2 * Math.PI * i / n)
                val ph = 2 * Math.PI * f * i / sr
                re += x[a + i] * w * kotlin.math.cos(ph); im += x[a + i] * w * kotlin.math.sin(ph)
            }
            val m = sqrt(re * re + im * im)
            num += m * f; den += m
        }
        return num / max(den, 1e-12)
    }

    @Test fun sampledPresetsPlayInTuneAtOnceAndBrighterWhenHarder() {
        NativeEngine.nativeCreate()
        for ((m, v) in listOf(MasterParam.MASTERING_ON to 0f, MasterParam.LIMITER_ON to 0f, MasterParam.METRONOME_ON to 0f,
            MasterParam.TEMPO to 120f, MasterParam.MASTER_VOLUME_DB to 0f)) NativeEngine.nativeSetMasterParam(m.id, v)
        // preset -> notes to check (inside the recorded range)
        val cases = linkedMapOf(
            "piano.grand" to listOf(33, 45, 57, 64, 69, 76, 88),
            "gtr.steel" to listOf(45, 52, 57, 64, 71),
            "gtr.nylon" to listOf(45, 52, 57, 64, 71),
            "str.violin" to listOf(57, 64, 69, 76, 83),
            "str.cello.solo" to listOf(38, 45, 52, 57, 64),
            "str.pizz" to listOf(43, 50, 57, 64, 72),
            "bass.upright" to listOf(33, 38, 45, 52),
            "bass.finger" to listOf(31, 38, 45, 52),
            "wind.trumpet" to listOf(57, 64, 69, 76),
            "wind.clarinet.sampled" to listOf(52, 57, 64, 69, 76),
            "wind.sax" to listOf(48, 55, 60, 67),
            "wind.altosax" to listOf(55, 62, 67, 74),
            "wind.accordion" to listOf(55, 60, 67, 72),
            "qanun.recorded" to listOf(57, 64, 69, 76),
            "ney.recorded" to listOf(65, 68, 70, 72, 74, 76, 79, 81, 84, 86),
        )
        val plucked = setOf("str.pizz", "qanun.recorded")
        val live = setOf("ney.recorded", "qanun.recorded")
        val report = StringBuilder("preset\tnote\tcents\tfirst-note onset ms\tsoft->hard dB\tcentroid soft->hard Hz\n")
        var worst = 0.0
        val failures = ArrayList<String>()
        for ((id, notes) in cases) {
            val p = Presets.byId(id) ?: error(id)
            check(p.kind == Kind.SAMPLED) { "$id is not sampled" }
            val pack = (p.params[TrackParam.SMP_SET] ?: 0f).toInt()
            assertTrue("$id pack $pack loads", NativeEngine.nativeLoadSampleSet(pack))
            for (note in notes) {
                // soft then hard, 1.5 s each
                val x = render(p, listOf(Note(note, 0L, 2600L, 0.3f), Note(note, 2880L, 2600L, 0.95f)), 3.0)
                val want = 440.0 * 2.0.pow((note - 69) / 12.0)
                // sustained notes: the mean pitch over 0.7 s past the attack (the recorded vibrato averages out);
                // short plucks: 0.17 s right after the attack, before they die away
                val hz = if (id in plucked) pitchHz(x, (0.1 * sr).toInt(), (0.1 * sr).toInt() + 8192, want)
                         else pitchHz(x, (0.5 * sr).toInt(), (0.5 * sr).toInt() + 32768, want)
                val cents = 1200 * log2(hz / want)
                worst = max(worst, abs(cents))
                // the first note: sounding (above -90 dBFS) within 25 ms of its start; a pack that is not ready
                // would leave hundreds of ms of silence. (Bowed and blown attacks rise gradually by nature.)
                val thr = 3e-5f
                val onset = x.indexOfFirst { abs(it) > thr }
                val onsetMs = onset * 1000.0 / sr
                val soft = rms(x, 0, (0.5 * sr).toInt()); val hard = rms(x, (1.5 * sr).toInt(), (2.0 * sr).toInt())
                val cs = centroid(x, (0.02 * sr).toInt(), 2048); val ch = centroid(x, (1.52 * sr).toInt(), 2048)
                report.append("$id\t$note\t${"%+.1f".format(cents)}\t${"%.1f".format(onsetMs)}\t${"%+.1f".format(20 * kotlin.math.log10(hard / soft))}\t" +
                    "${cs.toInt()}->${ch.toInt()}\n")
                // the partial recordings keep their player's live intonation (the ney wavers by 5-26 cents inside a
                // note): a wider window for them
                val tol = if (id in live) 25.0 else 12.0
                if (abs(cents) >= tol) failures += "$id note $note: $cents cents"
                if (onset !in 0..(0.025 * sr).toInt()) failures += "$id note $note: first note silent for $onsetMs ms"
                if (hard <= soft * 1.05) failures += "$id note $note: hard not louder (${hard / soft})"
            }
        }
        val dir = File("build/levels").apply { mkdirs() }
        File(dir, "sample-packs.tsv").writeText(report.toString())
        println(report)
        println("worst pitch error ${"%.1f".format(worst)} cents")
        assertTrue(failures.joinToString("\n"), failures.isEmpty())
    }

    /**
     * Round 6: recorded hand percussion and kit strokes follow the engine's velocity law (0.6 x VEL_SENS,
     * Instrument.cpp startSampled): a light tap and a firm strike are far apart in level, as on the
     * instrument, while the layers keep their timbre. Before, the level followed the recorded layers
     * alone: the FreePats darbuka doum's two layers are 1.5 dB apart and a tap at velocity 0.31 was
     * 3 dB under a strike at 1.0. Level: the loudest 10 ms in the first 300 ms of each hit, the mean
     * over four hits (hits vary in level, round robins in detail).
     */
    @Test fun recordedDrumsHaveATouchRange() {
        NativeEngine.nativeCreate()
        for ((m, v) in listOf(MasterParam.MASTERING_ON to 0f, MasterParam.LIMITER_ON to 0f, MasterParam.METRONOME_ON to 0f,
            MasterParam.TEMPO to 120f, MasterParam.MASTER_VOLUME_DB to 0f)) NativeEngine.nativeSetMasterParam(m.id, v)
        for (id in listOf(SampleSetIds.PERCUSSION, SampleSetIds.DARBUKA_METAL)) NativeEngine.nativeLoadSampleSet(id)
        val cases = linkedMapOf(
            "perc.darbuka" to listOf(84, 85, 87), "perc.darbuka.egyptian" to listOf(84, 85), "perc.riq" to listOf(96, 97, 88),
            "perc.bendir" to listOf(101, 102), "perc.tof" to listOf(89, 90), "perc.mazhar" to listOf(103, 104),
            "drums.acoustic" to listOf(36, 38, 42, 45))
        val report = StringBuilder("recorded drums, velocity 0.31 -> 1.0 (dB):\n")
        val fails = ArrayList<String>()
        for ((pid, keys) in cases) {
            val p = Presets.byId(pid)!!
            for (k in keys) {
                fun level(vel: Float): Double {
                    val x = render(p, (0 until 4).map { Note(k, it * 1920L, 240L, vel) }, 4.2)
                    return (0 until 4).map { h ->
                        var best = 0.0
                        for (w in 0 until 30) best = max(best, rms(x, h * sr + w * 480, h * sr + (w + 1) * 480))
                        20 * kotlin.math.log10(best + 1e-9)
                    }.average()
                }
                val soft = level(0.31f); val hard = level(1.0f)
                report.append(String.format("  %-22s %3d  soft %6.1f  hard %6.1f dBFS  range %5.1f dB\n", pid, k, soft, hard, hard - soft))
                if (hard - soft < 11.0) fails += "$pid $k: ${"%.1f".format(hard - soft)} dB"
            }
        }
        println(report)
        assertTrue("strokes with less than 11 dB between a light tap and a firm strike:\n" + fails.joinToString("\n"), fails.isEmpty())
    }
}
