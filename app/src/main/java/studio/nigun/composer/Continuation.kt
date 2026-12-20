package studio.nigun.composer

import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.random.Random
import studio.nigun.arranger.TakhtMaqam
import studio.nigun.model.Descent
import studio.nigun.model.MaqamInfo
import studio.nigun.model.Note
import studio.nigun.model.PPQ
import studio.nigun.model.ScaleFamily
import studio.nigun.model.ScaleType

/**
 * "Continue my phrase" (round 6): a few bars that carry on a phrase the player wrote, written on the
 * phone with a small model the player can reason about, no network and nothing hidden:
 *
 * - Pitches: a second-order n-gram over scale-degree steps (with back-off to first order and to the
 *   step counts), trained on the player's own phrase (counted three times) and on the tradition's
 *   motif bank in that scale: the maqam's characteristic phrases (model data) and the neighbour-turn
 *   contours every form here uses, plus a few klezmer turns for the shtaygers.
 * - Rhythm: the player's own rhythm (onset to onset, on the sixteenth grid) cycled, with a note
 *   merged or split now and then, so the continuation keeps the phrase's pulse.
 * - Cadence planning: the last note is the tonic or the ghammaz (the maqam's dominant; the fifth for
 *   a scale that is not a maqam), held; when the notes left are as few as the steps to it, the line
 *   walks there by step.
 * - It starts from the phrase's last note: the first new note is the same degree or a step or two away.
 *
 * All notes are degrees of the project's scale (the descending form of the maqam on the way down);
 * the quarter tones are the project's tuning. The same seed gives the same continuation.
 */
object Continuation {
    enum class Ending { TONIC, GHAMMAZ, AUTO }

    data class Suggestion(
        val seed: Long,
        /** notes in the source clip's ticks, starting where the phrase ends */
        val notes: List<Note>,
        val ending: Ending,
        /** tick (clip-relative) of the first new note */
        val start: Long,
    )

    private const val GRID = PPQ / 4L

    /** a few klezmer turns (degree steps) for the Jewish modes: the run up to the third and back, the sigh down */
    private val KLEZMER = listOf(listOf(1, 1, -1, -1), listOf(-1, -1, -1, 3), listOf(2, -1, -1, 1), listOf(1, 1, 1, -2, -1))

    fun suggestions(phrase: List<Note>, scale: ScaleType, root: Int, barTicks: Long, bars: Int = 2, seed: Long = 1, count: Int = 3,
                    ending: Ending = Ending.AUTO, maqam: MaqamInfo? = TakhtMaqam.forScale(scale)): List<Suggestion> =
        (0 until count).map { suggest(phrase, scale, root, barTicks, bars, seed + it, ending, maqam) }

    fun suggest(phrase: List<Note>, scale: ScaleType, root: Int, barTicks: Long, bars: Int = 2, seed: Long = 1,
                ending: Ending = Ending.AUTO, maqam: MaqamInfo? = TakhtMaqam.forScale(scale)): Suggestion {
        val rnd = Random(seed)
        val src = phrase.sortedBy { it.start }
        val end = when (ending) { Ending.AUTO -> if (Math.floorMod(seed, 2L) == 0L) Ending.TONIC else Ending.GHAMMAZ; else -> ending }
        if (src.isEmpty()) return Suggestion(seed, emptyList(), end, 0)
        val r = Math.floorMod(root, 12)
        val k = scale.intervals.size
        // the phrase as absolute degrees (octave * k + degree), relative to the tonic
        fun absDeg(pitch: Int): Int {
            val snapped = scale.snap(r, pitch, Descent.AUTO)
            val d = scale.degreeOfAny(r, snapped).coerceAtLeast(0)
            // the key of that degree in the form it belongs to (Rast's B-flat is degree 6 of the descent)
            val iv = if (scale.degreeOf(r, snapped) >= 0) scale.intervals[d] else scale.intervals(true)[d]
            return Math.floorDiv(snapped - r - iv, 12) * k + d
        }
        fun pitchOf(a: Int, desc: Boolean) = scale.degreeToPitch(r, a, 0, desc)
        val degs = src.map { absDeg(it.pitch) }
        val steps = degs.zipWithNext { a, b -> (b - a).coerceIn(-5, 5) }

        // ---- the pitch model: counts of the next step after the last two (and the last one)
        val tri = HashMap<Pair<Int, Int>, HashMap<Int, Int>>()
        val bi = HashMap<Int, HashMap<Int, Int>>()
        val uni = HashMap<Int, Int>()
        fun train(seq: List<Int>, w: Int) {
            seq.forEachIndexed { i, s ->
                uni.merge(s, w, Int::plus)
                if (i >= 1) bi.getOrPut(seq[i - 1]) { HashMap() }.merge(s, w, Int::plus)
                if (i >= 2) tri.getOrPut(seq[i - 2] to seq[i - 1]) { HashMap() }.merge(s, w, Int::plus)
            }
        }
        train(steps, 3)
        val bank = ArrayList<List<Int>>()
        maqam?.let { m -> TakhtMaqam.phrases(m).forEach { p -> bank += p.degrees.zipWithNext { a, b -> b - a } } }
        bank += Motif.CONTOURS.map { c -> c.zipWithNext { a, b -> b - a } }
        if (scale.family == ScaleFamily.JEWISH || scale == ScaleType.HIJAZ) bank += KLEZMER
        bank.forEach { train(it, 1) }
        fun sample(p2: Int?, p1: Int?): Int {
            val table = (if (p2 != null && p1 != null) tri[p2 to p1] else null)?.takeIf { it.values.sum() >= 2 }
                ?: p1?.let { bi[it] } ?: uni
            val total = table.values.sum()
            var x = rnd.nextInt(maxOf(1, total))
            for ((s, c) in table) { x -= c; if (x < 0) return s }
            return 0
        }

        // ---- the rhythm: the phrase's own onsets, cycled with small changes
        val iois = src.zipWithNext { a, b -> ((b.start - a.start).toDouble() / GRID).roundToInt().coerceIn(1, 16) }.ifEmpty { listOf(2) }
        val gate = src.zipWithNext { a, b -> a.length.toDouble() / maxOf(1L, b.start - a.start) }.sorted().let { if (it.isEmpty()) 0.9 else it[it.size / 2] }.coerceIn(0.5, 1.0)
        val barUnits = (barTicks / GRID).toInt()
        val totalUnits = bars * barUnits
        val finalUnits = maxOf(4, barUnits / 2)
        val rhythm = ArrayList<Int>()
        var left = totalUnits - finalUnits
        var i = 0
        while (left > 0) {
            var d = iois[i % iois.size]
            val x = rnd.nextFloat()
            if (x < 0.15f && d >= 2) d /= 2 else if (x < 0.3f) d += iois[(i + 1) % iois.size].also { i++ }
            d = d.coerceAtMost(left)
            rhythm += d; left -= d; i++
        }

        // ---- the pitches, with the cadence planned
        val lastA = degs.last()
        val octaveOf = Math.floorDiv(lastA, k)
        val ghDeg = maqam?.let { TakhtMaqam.ghammaz(it) } ?: minOf(4, k - 1)
        val goalInOct = if (end == Ending.TONIC) 0 else ghDeg
        val lo = (degs.minOrNull() ?: lastA) - 2
        val hi = (degs.maxOrNull() ?: lastA) + 2
        // the goal in the octave nearest the phrase's last note, inside the range when possible
        val target = listOf(octaveOf - 1, octaveOf, octaveOf + 1).map { it * k + goalInOct }.minByOrNull { abs(it - lastA) + (if (it < lo || it > hi) 3 else 0) }!!
        val out = ArrayList<Int>()
        var cur = lastA
        var p2: Int? = steps.getOrNull(steps.size - 2); var p1: Int? = steps.lastOrNull()
        for ((idx, _) in rhythm.withIndex()) {
            val remaining = rhythm.size - idx      // notes left, the goal excluded
            val need = target - cur
            val step = when {
                abs(need) >= remaining -> Integer.signum(need)
                else -> {
                    // a step from the model that keeps the goal reachable and the line in the phrase's range
                    (0 until 12).map { sample(p2, p1) }.firstOrNull { s ->
                        val nx = cur + s
                        (idx > 0 || abs(s) <= 2) && nx in lo..hi && abs(target - nx) <= remaining
                    } ?: Integer.signum(need)
                }
            }
            val nx = (cur + step).coerceIn(minOf(lo, target), maxOf(hi, target))
            out += nx
            p2 = p1; p1 = nx - cur; cur = nx
        }
        out += target
        // ---- the notes
        val vel = src.map { it.velocity }.average().toFloat()
        val last = src.last()
        val start = last.start + maxOf(GRID, ((last.length.toDouble() / GRID).roundToInt() * GRID).toLong())
        var t = start
        var prev = lastA
        // a repeated degree keeps its form (the phrase's last note tells which)
        var prevDown = scale.degreeOf(r, scale.snap(r, last.pitch, Descent.AUTO)) < 0
        val notes = ArrayList<Note>()
        out.forEachIndexed { n, a ->
            val units = if (n < rhythm.size) rhythm[n] else finalUnits
            val len = units * GRID
            val isLast = n == out.size - 1
            val v = (vel + if (n == 0 || isLast) 0.05f else 0f).coerceIn(0.3f, 1f)
            val down = if (a == prev) prevDown else a < prev
            prevDown = down
            notes += Note(pitchOf(a, down), t, if (isLast) (len * 0.95).toLong() else maxOf(GRID / 2, (len * gate).toLong()), v)
            t += len; prev = a
        }
        return Suggestion(seed, notes, end, start)
    }
}
