package studio.nigun.audio.sampler

import kotlin.math.abs
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt

/**
 * Builds a playable instrument from recordings ("Build an instrument", docs/MY_INSTRUMENTS.md):
 *
 *  1. slices every take at its note onsets (a take of one prompted note may hold that note several times:
 *     each strike becomes a round robin); trims silence; keeps 3 ms before each attack and fades it in;
 *  2. measures the pitch of every slice to a fraction of a cent (YIN, then the fundamental's exact
 *     frequency) and keeps the measured cents in the zone, so the instrument plays in tune whatever
 *     tuning it was recorded in (and quarter tones from the project's maqam like the bundled packs);
 *  3. sorts the slices of one key by loudness into velocity layers (or by the dynamic the player was asked
 *     for), keeps repeats of a layer as round robins, and levels the keys against each other while the
 *     layers keep their recorded distance;
 *  4. decides plucked or sustained from the envelope: a sustained sound gets a crossfaded loop found by
 *     waveform matching and its measured release; a plucked one plays out with a faded end;
 *  5. maps every key 0..127 to the nearest recorded note (zones between the roots) and writes a format-2
 *     pack with lossless PCM.
 */
object InstrumentBuilder {
    /** A recording: mono PCM at [rate] Hz. [promptNote]/[promptDynamic] = what the guided flow asked for (null in a free take). */
    class Take(val pcm: FloatArray, val rate: Int, val promptNote: Int? = null, val promptDynamic: Int? = null, val label: String = "")

    enum class Mode { ONE_NOTE_PER_TAKE, MANY_NOTES }
    enum class Character { AUTO, PLUCKED, SUSTAINED }

    class Options(val mode: Mode, val character: Character = Character.AUTO, val maxLayers: Int = 4, val maxRoundRobins: Int = 8,
                  /** keys beyond the lowest and highest recorded note that the instrument declares playable */
                  val extend: Int = 4)

    /** One note cut from a take, as built. */
    data class Slice(
        val take: Int, val start: Int, val end: Int, val rate: Int,
        val hz: Double, val midi: Double, val pitched: Boolean,
        val root: Int, val cents: Double, val loudDb: Double,
        val sustained: Boolean, val layer: Int, val rr: Int, val rrCount: Int, val layers: Int,
        val loopStart: Int, val loopEnd: Int, val loopCorr: Double, val releaseTime: Double,
        val gainDb: Double, val loKey: Int, val hiKey: Int, val loVel: Int, val hiVel: Int,
    ) {
        val noteName: String get() = name(root) + (if (abs(cents) >= 0.5) " %+.0f¢".format(cents) else "")
    }

    /** Something heard in a take that did not become a note, and why. */
    data class Skipped(val take: Int, val atS: Double, val reason: Reason, val detail: String = "")
    enum class Reason { TOO_SHORT, TOO_QUIET, NO_PITCH, TOO_MANY }

    class Result(
        val pack: ByteArray, val slices: List<Slice>, val skipped: List<Skipped>, val sustained: Boolean,
        val lowKey: Int, val highKey: Int, val roots: List<Int>, val layers: Int, val roundRobins: Int, val pitched: Boolean,
    )

    class BuildError(val why: Why) : Exception(why.name) { enum class Why { NO_NOTES } }

    private const val PREROLL_MS = 3
    private const val TARGET_DB = -20.0     // the loudest layer of every key plays at this level (RMS of its first 0.4 s)

    fun name(midi: Int): String = listOf("C", "C#", "D", "D#", "E", "F", "F#", "G", "G#", "A", "A#", "B")[Math.floorMod(midi, 12)] + (Math.floorDiv(midi, 12) - 1)

    /** The notes the guided flow asks for: every [step] semitones from [low] to [high], each at [dynamics] dynamics (1..3), the high note always included. */
    fun plan(low: Int, high: Int, step: Int, dynamics: Int): List<Pair<Int, Int>> {
        val notes = (low..high step max(1, step)).toMutableList()
        if (notes.last() != high) notes += high
        return notes.flatMap { n -> (0 until dynamics.coerceIn(1, 3)).map { d -> n to d } }
    }

    private class Raw(val take: Int, val start: Int, val end: Int, val rate: Int, val x: FloatArray, var hz: Double = 0.0, var midi: Double = 0.0,
                      var pitched: Boolean = false, var loud: Double = -200.0, var prompt: Int? = null, var dyn: Int? = null)

    fun build(takes: List<Take>, opt: Options): Result {
        val skipped = ArrayList<Skipped>()
        val raws = ArrayList<Raw>()
        // ---- 1. slices
        takes.forEachIndexed { ti, t ->
            val x = dcBlock(t.pcm)
            val sr = t.rate
            if (x.size < sr / 10) { skipped += Skipped(ti, 0.0, Reason.TOO_SHORT); return@forEachIndexed }
            var ons = SamplerDsp.onsets(x, sr).toList()
            if (ons.isEmpty()) {
                // one quiet sustained note may have no sharp onset: start where it rises
                val env = SamplerDsp.envelopeDb(x, sr / 100)
                val top = env.max()
                val i = env.indexOfFirst { it > top - 30 }
                if (i >= 0) ons = listOf(SamplerDsp.attackStart(x, sr, i * sr / 100))
            }
            val takePeak = SamplerDsp.peak(x)
            val floorDb = noiseFloorDb(x, sr)
            for ((k, on) in ons.withIndex()) {
                val next = if (k + 1 < ons.size) ons[k + 1] - sr * 2 / 1000 else x.size
                val s0 = max(0, on - sr * PREROLL_MS / 1000)
                // trim the silence after the note: the last 20 ms window above both the floor and 60 dB under the note's peak
                val pk = SamplerDsp.peak(x, on, min(next, on + sr / 2))
                val keepDb = max(floorDb + 6, SamplerDsp.db(pk.toDouble()) - 60)
                var e = next
                val w = sr / 50
                while (e - w > on && SamplerDsp.db(SamplerDsp.rms(x, e - w, e)) < keepDb) e -= w / 2
                val atS = on.toDouble() / sr
                if (e - on < sr / 4) { skipped += Skipped(ti, atS, Reason.TOO_SHORT); continue }
                if (pk < takePeak * 0.01f) { skipped += Skipped(ti, atS, Reason.TOO_QUIET); continue }
                raws += Raw(ti, s0, e, sr, x, prompt = t.promptNote, dyn = t.promptDynamic)
            }
        }
        // ---- 2. pitch and loudness
        for (r in raws) {
            val on = r.start + r.rate * PREROLL_MS / 1000
            r.loud = SamplerDsp.db(SamplerDsp.rms(r.x, on, min(r.end, on + (0.4 * r.rate).toInt())))
            // the measured pitch is what the instrument plays, whatever note was asked for: a note played an
            // octave or a tone away from the prompt lands where it really is (never relabelled)
            SamplerDsp.pitchOf(r.x, r.rate, on, r.end)?.let { p -> r.hz = p.hz; r.midi = p.midi; r.pitched = true }
        }
        // a sound far quieter than the notes around it (a string touched before the stroke, a hand on the
        // instrument): more than 20 dB under the median note of its take
        for ((ti, list) in raws.groupBy { it.take }) {
            if (list.size < 3) continue
            val med = list.map { it.loud }.sorted()[list.size / 2]
            list.filter { it.loud < med - 20 }.forEach { r -> raws.remove(r); skipped += Skipped(ti, r.start.toDouble() / r.rate, Reason.TOO_QUIET) }
        }
        val anyPitched = raws.any { it.pitched }
        val kept = ArrayList<Raw>()
        for (r in raws) {
            val atS = (r.start - 0.0) / r.rate
            if (anyPitched && !r.pitched) {
                // an unpitched sound among notes: with a prompt it keeps the asked key (a drum or a noise), else it is left out
                if (r.prompt != null) { r.midi = r.prompt!!.toDouble(); kept += r } else skipped += Skipped(r.take, atS, Reason.NO_PITCH)
                continue
            }
            kept += r
        }
        if (!anyPitched) {
            // a kit of sounds: each slice on its own key from C4 up (or on the key it was recorded for)
            var key = 60
            for (r in kept) { r.midi = (r.prompt ?: key++).toDouble() }
        }
        if (kept.isEmpty()) throw BuildError(BuildError.Why.NO_NOTES)

        // ---- 3. keys, layers, round robins
        val byRoot = kept.groupBy { it.midi.roundToInt().coerceIn(0, 127) }.toSortedMap()
        class Cell(val root: Int, val layer: Int, val members: List<Raw>, val layers: Int)
        val cells = ArrayList<Cell>()
        for ((root, list) in byRoot) {
            var groups: MutableList<MutableList<Raw>> =
                if (list.any { it.dyn != null }) list.groupBy { it.dyn ?: 0 }.values.map { it.toMutableList() }.sortedBy { g -> g.map { it.loud }.average() }.toMutableList()
                else {
                    // by measured loudness: a new layer where the next take is 4 dB or more above the softest of the current one
                    val sorted = list.sortedBy { it.loud }
                    val gs = mutableListOf(mutableListOf(sorted[0]))
                    for (r in sorted.drop(1)) if (r.loud - gs.last()[0].loud >= 4.0) gs += mutableListOf(r) else gs.last() += r
                    gs
                }
            while (groups.size > opt.maxLayers) {
                // merge the two neighbouring layers closest in level
                val i = (0 until groups.size - 1).minBy { groups[it + 1].map { r -> r.loud }.average() - groups[it].map { r -> r.loud }.average() }
                groups[i].addAll(groups.removeAt(i + 1))
            }
            groups.forEachIndexed { li, g ->
                var m = g.sortedBy { it.start + it.take * 1_000_000_000L }
                if (m.size > opt.maxRoundRobins) {
                    // the ones nearest the layer's level
                    val mean = m.map { it.loud }.average()
                    m.sortedBy { abs(it.loud - mean) }.drop(opt.maxRoundRobins).forEach { skipped += Skipped(it.take, it.start.toDouble() / it.rate, Reason.TOO_MANY) }
                    m = m.sortedBy { abs(it.loud - mean) }.take(opt.maxRoundRobins).sortedBy { it.start + it.take * 1_000_000_000L }
                }
                cells += Cell(root, li, m, groups.size)
            }
        }

        // ---- 4. plucked or sustained (the majority of the notes, unless the player chose)
        val sustainedVotes = kept.count { SamplerDsp.isSustained(it.x, it.rate, it.start, it.end) }
        val sustained = when (opt.character) {
            Character.PLUCKED -> false
            Character.SUSTAINED -> true
            Character.AUTO -> anyPitched && sustainedVotes * 2 > kept.size
        }

        // ---- 5. zones
        val roots = byRoot.keys.toList()
        fun keyRange(root: Int): Pair<Int, Int> {
            if (!anyPitched) return root to root
            val i = roots.indexOf(root)
            val lo = if (i == 0) 0 else roots[i - 1] + (root - roots[i - 1]) / 2 + 1
            val hi = if (i == roots.size - 1) 127 else root + (roots[i + 1] - root) / 2
            return lo to hi
        }
        // levels: per key, the loudest layer to TARGET_DB; the other layers keep their distance below it;
        // round robins of a layer to the layer's mean
        val layerMean = HashMap<Pair<Int, Int>, Double>()
        for (c in cells) layerMean[c.root to c.layer] = c.members.map { it.loud }.average()
        val samples = ArrayList<NspWriter.Sample>()
        val zones = ArrayList<NspWriter.Zone>()
        val out = ArrayList<Slice>()
        for (c in cells) {
            val top = layerMean[c.root to (c.layers - 1)]!!
            val want = TARGET_DB - (top - layerMean[c.root to c.layer]!!).coerceIn(0.0, 30.0)
            val (lo, hi) = keyRange(c.root)
            val vb = { j: Int -> (127.0 * j / c.layers).roundToInt() }
            val loVel = if (c.layer == 0) 0 else vb(c.layer) + 1
            val hiVel = vb(c.layer + 1)
            val velGainLo = if (c.layer == 0) 0.4f else
                10.0.pow((layerMean[c.root to (c.layer - 1)]!! - layerMean[c.root to c.layer]!!).coerceIn(-30.0, 0.0) / 20).toFloat().coerceIn(0.12f, 0.95f)
            c.members.forEachIndexed { k, r ->
                var pcm = r.x.copyOfRange(r.start, r.end)
                val on = r.rate * PREROLL_MS / 1000
                SamplerDsp.fade(pcm, 0, on, true)
                var ls = 0; var le = 0; var corr = 0.0; var release = 0.0
                var len = pcm.size
                var midi = r.midi
                var hz = r.hz
                if (sustained) {
                    if (r.pitched) SamplerDsp.flattenDrift(pcm, r.rate, on + (0.06 * r.rate).toInt(), sustainEnd(pcm, r.rate), r.hz)?.let { (y, f) ->
                        pcm = y; hz = f; midi = 69 + 12 * kotlin.math.ln(f / 440.0) / kotlin.math.ln(2.0)
                    }
                    val sustainEnd = sustainEnd(pcm, r.rate)
                    release = releaseOf(pcm, r.rate, sustainEnd)
                    SamplerDsp.findLoop(pcm, r.rate, on, sustainEnd, if (r.pitched) r.hz else 0.0)?.let { (a, b, cc) ->
                        SamplerDsp.crossfadeLoop(pcm, a, b, min((0.08 * r.rate).toInt(), (b - a) / 3), cc)
                        ls = a; le = b; corr = cc
                        // nothing after the loop is played (the release is the engine's, at the measured time)
                        len = min(pcm.size, b + 64)
                    }
                    // a held note is heard mostly in its loop: its pitch is measured over the whole held part up
                    // to the loop end (a player's intonation drifts a few cents over a long note)
                    if (r.pitched) {
                        val a0 = on + (0.06 * r.rate).toInt()
                        val e0 = if (le > 0) le else sustainEnd
                        if (e0 - a0 > (0.3 * r.rate).toInt()) {
                            val f = SamplerDsp.refineHz(pcm, r.rate, a0, min(e0 - a0, 4 * r.rate), hz, 20.0)
                            if (abs(1200 * kotlin.math.ln(f / hz) / kotlin.math.ln(2.0)) < 20) { hz = f; midi = 69 + 12 * kotlin.math.ln(f / 440.0) / kotlin.math.ln(2.0) }
                        }
                    }
                }
                val body = pcm.copyOf(len)
                if (le == 0) {
                    // a plucked (or unlooped) note: fade its last part so it ends without a step
                    val f = min(body.size / 4, (0.03 * r.rate).toInt() + body.size / 50)
                    SamplerDsp.fade(body, body.size - f, f, false)
                }
                // peak-normalise the PCM (16-bit resolution), the level goes into the zone gain
                val pk = SamplerDsp.peak(body).coerceAtLeast(1e-6f)
                val scale = 0.89f / pk
                for (i in body.indices) body[i] *= scale
                val playDb = r.loud + 20 * log10(scale.toDouble())
                val gainDb = (want - playDb).coerceIn(-40.0, 24.0)
                // round robins: each to the layer's mean level (their own level differences are random, not dynamics)
                val rrAdj = (layerMean[c.root to c.layer]!! - r.loud).coerceIn(-6.0, 6.0)
                val g = gainDb + rrAdj
                samples += NspWriter.Sample(body, r.rate, 1, ls, le)
                val cents = if (anyPitched && r.pitched) (midi - c.root) * 100 else 0.0
                zones += NspWriter.Zone(
                    sample = samples.size - 1, loKey = lo, hiKey = hi, root = c.root, loVel = loVel, hiVel = hiVel,
                    tuneCents = cents.toFloat(), gain = 10.0.pow(g / 20).toFloat(), velGainLo = velGainLo,
                    rrCount = c.members.size, rrIndex = k,
                    flags = if (!anyPitched) NspWriter.ZONE_ONESHOT else 0,
                    releaseTime = release.toFloat(),
                )
                out += Slice(r.take, r.start, r.end, r.rate, hz, midi, r.pitched, c.root, cents, r.loud, sustained, c.layer, k,
                    c.members.size, c.layers, ls, le, corr, release, g, lo, hi, loVel, hiVel)
            }
        }
        val pack = NspWriter.write(samples, zones)
        val lowKey = if (anyPitched) (roots.first() - opt.extend).coerceAtLeast(0) else roots.first()
        val highKey = if (anyPitched) (roots.last() + opt.extend).coerceAtMost(127) else roots.last()
        return Result(pack, out, skipped, sustained, lowKey, highKey, roots, cells.maxOf { it.layers }, cells.maxOf { it.members.size }, anyPitched)
    }

    /** 20 Hz one-pole high-pass: removes a microphone's DC offset and rumble without touching the note. */
    fun dcBlock(x: FloatArray): FloatArray {
        val y = FloatArray(x.size)
        var xp = 0f; var yp = 0f
        val a = 0.997f
        for (i in x.indices) { val v = x[i] - xp + a * yp; xp = x[i]; yp = v; y[i] = v }
        return y
    }

    /** The take's noise floor: its quietest 10 %, but at least 40 dB under its loudest (a take held from start to end has no silence to measure). */
    private fun noiseFloorDb(x: FloatArray, sr: Int): Double {
        val env = SamplerDsp.envelopeDb(x, sr / 50).sorted()
        return min(env[(env.size * 0.1).toInt().coerceIn(0, env.size - 1)], env.last() - 40)
    }

    /** Where a held note stops holding: the last 20 ms window within 6 dB of the held level (the median of the middle). */
    private fun sustainEnd(x: FloatArray, sr: Int): Int {
        val hop = sr / 50
        val env = SamplerDsp.envelopeDb(x, hop)
        if (env.size < 6) return x.size
        val mid = env.copyOfRange(env.size / 4, env.size * 3 / 4).sorted()
        val held = mid[mid.size / 2]
        var i = env.size - 1
        while (i > env.size / 2 && env[i] < held - 6) i--
        return min(x.size, (i + 1) * hop)
    }

    /** The recorded release after a held note: seconds to fall 60 dB (extrapolated from the first 30 dB), 0 when the take has none. */
    private fun releaseOf(x: FloatArray, sr: Int, from: Int): Double {
        if (x.size - from < sr / 20) return 0.0
        val t = SamplerDsp.decayTime(x, sr, max(0, from - sr / 50), x.size) ?: return 0.0
        return (2 * t).coerceIn(0.05, 4.0)
    }
}
