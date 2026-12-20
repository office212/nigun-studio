package studio.nigun.audio.hum

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt
import studio.nigun.model.Descent
import studio.nigun.model.MaqamTuning
import studio.nigun.model.Maqamat
import studio.nigun.model.ScaleType
import studio.nigun.model.TuningSchool

/*
 * Hum a song, steps 3-4: the tempo and beat grid from the note onsets, and the scale or maqam from the
 * pitches in cents (quarter tones included), then the notes snapped to that maqam's own degrees.
 */

/** Beats per minute, the time of one beat ("phase", seconds) and how sure (0..1). */
data class TempoEstimate(val bpm: Float, val phase: Double, val confidence: Float)

object TempoTracker {
    const val MIN_BPM = 50f
    const val MAX_BPM = 200f

    /**
     * Onset grid fit: for every tempo from 50 to 200 BPM (half-BPM steps) how tightly the onsets sit on
     * its eighth-note grid and its beats (vector strength of the onset phases, weighted by note length),
     * times a prior that prefers 80-130 BPM (so a grid twice as fast, which fits everything, does not win).
     */
    fun estimate(notes: List<HumNote>): TempoEstimate {
        if (notes.size < 3) return TempoEstimate(100f, notes.firstOrNull()?.start ?: 0.0, 0f)
        val on = notes.map { it.start }
        val w = notes.map { (it.duration.coerceIn(0.08, 1.0) * (0.5 + it.confidence)) }
        fun strength(period: Double): Pair<Double, Double> {
            var c = 0.0; var s = 0.0; var ws = 0.0
            for (i in on.indices) { val a = 2 * PI * on[i] / period; c += w[i] * cos(a); s += w[i] * sin(a); ws += w[i] }
            return sqrt(c * c + s * s) / ws to atan2(s, c)
        }
        // local tempo drift smears a long take's phases: score it in overlapping windows of ~12 notes too
        fun windowed(period: Double): Double {
            if (on.size < 16) return strength(period).first
            var acc = 0.0; var cnt = 0
            var a = 0
            while (a < on.size) {
                val b = minOf(on.size, a + 12)
                var c = 0.0; var s = 0.0; var ws = 0.0
                for (i in a until b) { val ang = 2 * PI * on[i] / period; c += w[i] * cos(ang); s += w[i] * sin(ang); ws += w[i] }
                acc += sqrt(c * c + s * s) / ws; cnt++
                if (b == on.size) break
                a += 6
            }
            return acc / cnt
        }
        var best = 0.0; var bestBpm = 100.0
        val scores = ArrayList<Pair<Double, Double>>()
        var bpm = MIN_BPM.toDouble()
        while (bpm <= MAX_BPM) {
            val beat = 60.0 / bpm
            val sub = windowed(beat / 2)
            val main = windowed(beat)
            val prior = exp(-0.5 * (ln(bpm / 105.0) / ln(2.0) / 0.45).let { it * it })
            val sc = (0.55 * sub + 0.45 * main) * prior
            scores += bpm to sc
            if (sc > best) { best = sc; bestBpm = bpm }
            bpm += 0.5
        }
        // confidence: how far ahead of the best tempo that is not a near neighbour or a simple ratio of it
        val rival = scores.filter { (b, _) -> val r = b / bestBpm; abs(r - 1) > 0.06 && abs(r - 2) > 0.08 && abs(r - 0.5) > 0.04 && abs(r - 1.5) > 0.06 && abs(r - 2.0 / 3) > 0.04 }
            .maxOfOrNull { it.second } ?: 0.0
        val conf = ((best - rival) / best * 2.5).coerceIn(0.0, 1.0)
        val beat = 60.0 / bestBpm
        val ph = strength(beat).second
        var phase = ph / (2 * PI) * beat
        while (phase < 0) phase += beat
        return TempoEstimate(bestBpm.toFloat(), phase, conf.toFloat())
    }

    /**
     * Places every onset on the grid (in [grid] beats, 0.5 = eighths) following the singer's drift: a
     * phase-locked loop nudges the grid toward each onset that is close to it, so a tempo that breathes
     * does not pull later notes onto the wrong eighth. Returns the beat position of each onset (exact,
     * not rounded: [Transcriber] rounds) measured from the first onset.
     */
    fun beatPositions(notes: List<HumNote>, bpm: Float, grid: Double = 0.5): List<Double> {
        if (notes.isEmpty()) return emptyList()
        var period = 60.0 / bpm
        val nominal = period
        var origin = notes[0].start
        val out = ArrayList<Double>()
        var lastQ = -1.0
        for (nt in notes) {
            val b = (nt.start - origin) / period
            var q = (b / grid).roundToInt() * grid
            if (q <= lastQ) q = lastQ + grid
            val err = (b - q) * period        // seconds the singer is ahead (-) or behind (+) the grid
            if (abs(b - q) < grid * 0.45) {
                origin += 0.4 * err
                if (q > 0) period = (period + 0.08 * err / max(q, 1.0)).coerceIn(nominal * 0.9, nominal * 1.1)
            }
            out += (nt.start - origin) / period
            lastQ = q
        }
        return out
    }
}

/** How a scale or maqam fits the sung pitches: [offsetCents] is the singer's own reference (not A440). */
data class ScaleFit(
    val scale: ScaleType, val root: Int, val offsetCents: Float,
    /** weighted mean closeness of the notes to the degrees, 0..1 */
    val fit: Float,
    /** score with the tonic evidence and the prior: what the ranking uses */
    val score: Float,
    /** 0..1, against the best different answer */
    val confidence: Float = 0f,
    /** weighted mean distance of the notes from their degree, cents */
    val meanErrorCents: Float = 0f,
)

object ScaleDetector {
    /** Candidate scales and how common they are in sung Jewish and Middle Eastern melodies (a mild prior). */
    val CANDIDATES: List<Pair<ScaleType, Float>> = listOf(
        ScaleType.MAJOR to 1.0f, ScaleType.MINOR to 0.97f, ScaleType.HARMONIC_MINOR to 0.85f,
        ScaleType.SHTAYGER_AHAVA_RABBAH to 0.95f, ScaleType.SHTAYGER_MI_SHEBERACH to 0.8f, ScaleType.SHTAYGER_ADONAI_MALACH to 0.8f,
        ScaleType.DORIAN to 0.7f,
        ScaleType.MAQAM_RAST to 0.97f, ScaleType.MAQAM_BAYATI to 0.97f, ScaleType.MAQAM_SABA to 0.88f, ScaleType.MAQAM_SIKAH to 0.85f,
        ScaleType.MAQAM_HUZAM to 0.7f, ScaleType.MAQAM_KURD to 0.85f, ScaleType.MAQAM_NAHAWAND to 0.9f, ScaleType.MAQAM_HIJAZ to 0.9f,
    )
    const val SIGMA_CENTS = 24.0

    /** The tuning the project will play: the maqam's table (Levantine, both forms) or the scale's own. */
    fun tuning(scale: ScaleType, root: Int, school: TuningSchool = TuningSchool.LEVANTINE): FloatArray =
        Maqamat.forScale(scale)?.let { MaqamTuning.table(it, root, school, Descent.AUTO) } ?: scale.tuningCents(root)

    /** The degrees of [scale] on [root] as cents above C (0..1200), both forms of a maqam. */
    fun degreeCents(scale: ScaleType, root: Int): FloatArray {
        val t = tuning(scale, root)
        val ks = (scale.intervals.toList() + (scale.descIntervals?.toList() ?: emptyList())).distinct()
        return FloatArray(ks.size) { i -> val pc = Math.floorMod(root + ks[i], 12); ((pc * 100f + t[pc]) % 1200f + 1200f) % 1200f }
    }

    private fun circ(a: Double, b: Double): Double { var d = (a - b) % 1200.0; if (d < -600) d += 1200; if (d > 600) d -= 1200; return d }

    /**
     * Every candidate on every root, best first. Notes weigh by length and confidence; the singer's
     * reference may sit up to 35 c off A440 (searched in 1 c steps). The tonic is where the melody rests:
     * its last note and its longest pitch class count for the root.
     */
    fun rank(notes: List<HumNote>, candidates: List<Pair<ScaleType, Float>> = CANDIDATES): List<ScaleFit> {
        if (notes.isEmpty()) return emptyList()
        val cents = notes.map { it.midi * 100.0 }
        val w = notes.map { it.duration.coerceIn(0.05, 1.5) * (0.3 + it.confidence) }
        val wsum = w.sum()
        // tonic evidence by pitch class (on the 12-TET grid of the best offset, decided per candidate)
        val last = notes.last()
        val out = ArrayList<ScaleFit>()
        for ((scale, prior) in candidates) for (root in 0 until 12) {
            val deg = degreeCents(scale, root)
            var bestFit = -1.0; var bestOff = 0.0; var bestErr = 0.0
            var off = -35.0
            while (off <= 35.0) {
                var s = 0.0; var e = 0.0
                for (i in cents.indices) {
                    val c = cents[i] - off
                    var d = 1e9
                    for (dc in deg) { val x = abs(circ(c, dc.toDouble())); if (x < d) d = x }
                    s += w[i] * exp(-0.5 * (d / SIGMA_CENTS) * (d / SIGMA_CENTS)); e += w[i] * d
                }
                s = s / wsum - 0.0008 * abs(off)          // a reference near A440 is a little more likely
                if (s > bestFit) { bestFit = s; bestOff = off; bestErr = e / wsum }
                off += 1.0
            }
            // the tonic: the last note, and the pitch class held longest, on this root (within 60 c)
            fun onRoot(midi: Float): Boolean { val c = midi * 100.0 - bestOff; return abs(circ(c, (root * 100.0 + tuning(scale, root)[root]))) < 60 }
            val tonicLast = if (onRoot(last.midi)) 0.07 else 0.0
            val rootWeight = notes.indices.filter { onRoot(notes[it].midi) }.sumOf { w[it] } / wsum
            val score = bestFit * prior + tonicLast + 0.12 * rootWeight
            out += ScaleFit(scale, root, bestOff.toFloat(), bestFit.toFloat(), score.toFloat(), meanErrorCents = bestErr.toFloat())
        }
        out.sortByDescending { it.score }
        val best = out.first()
        val bestSet = degreeSet(best)
        // confidence against the best answer that sounds different (another pitch set or another tonic)
        val rival = out.firstOrNull { it !== best && (it.root != best.root || degreeSet(it) != bestSet) }
        val conf = if (rival == null) 1f else ((best.score - rival.score) / max(1e-3f, best.score) * 6f + best.fit - 0.5f).coerceIn(0f, 1f)
        return listOf(best.copy(confidence = conf)) + out.drop(1)
    }

    /**
     * Voices drift: an unaccompanied singer often ends a phrase 30-80 c away from where it began. Each
     * note's distance from its degree in the best fit is smoothed over its neighbours (a median within
     * +-[windowS] seconds) and taken off, and the fit is made again (twice). A single note sung off (a
     * real neutral third in a major tune, say) is not smoothed away: the median of its neighbours ignores it.
     * Returns the corrected notes (pitches only) and the fits on them.
     */
    fun rankWithDrift(notes: List<HumNote>, windowS: Double = 3.0, candidates: List<Pair<ScaleType, Float>> = CANDIDATES): Pair<List<HumNote>, List<ScaleFit>> {
        var cur = notes
        var ranks = rank(cur, candidates)
        if (ranks.isEmpty()) return cur to ranks
        repeat(2) {
            val best = ranks.first()
            val dev = cur.map { snap(it.midi, best).second }
            val drift = cur.indices.map { i ->
                val near = cur.indices.filter { abs(cur[it].start - cur[i].start) <= windowS }.map { dev[it] }.sorted()
                near[near.size / 2]
            }
            if (drift.maxOf { abs(it) } < 12f) return cur to ranks
            val next = cur.mapIndexed { i, n -> n.copy(midi = n.midi - drift[i] / 100f) }
            val r2 = rank(next, candidates)
            // keep the correction only when it makes the melody sit better on some scale
            if (r2.first().fit <= best.fit + 0.02f) return cur to ranks
            cur = next; ranks = r2
        }
        return cur to ranks
    }

    /** pitch classes with their quarter-tone state: two scales that play the same notes compare equal */
    private fun degreeSet(f: ScaleFit): Set<Int> = degreeCents(f.scale, f.root).map { (it / 50f).roundToInt() % 24 }.toSet()

    /**
     * The key on the keyboard for a sung pitch in this fit: the nearest degree of the scale (in cents, so a
     * sung E 45 c low in Rast is the E key, which the project's tuning plays as E½♭), and how far the voice was from it.
     */
    fun snap(midi: Float, fit: ScaleFit): Pair<Int, Float> {
        val t = tuning(fit.scale, fit.root)
        val c = midi * 100f - fit.offsetCents
        var best = 0; var bestD = Float.MAX_VALUE
        val ks = (fit.scale.intervals.toList() + (fit.scale.descIntervals?.toList() ?: emptyList())).distinct()
        val base = (c / 100f).roundToInt()
        for (n in base - 3..base + 3) {
            val pc = Math.floorMod(n, 12)
            if (ks.none { Math.floorMod(fit.root + it, 12) == pc }) continue
            val d = abs(n * 100f + t[pc] - c)
            if (d < bestD) { bestD = d; best = n }
        }
        val pc = Math.floorMod(best, 12)
        return best to (c - (best * 100f + t[pc]))
    }
}
