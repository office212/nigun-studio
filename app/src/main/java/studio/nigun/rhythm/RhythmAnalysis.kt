package studio.nigun.rhythm

/**
 * Measures how different two rhythms really are. Each groove is reduced to its onsets per drum
 * role (low / back / time / colour, velocities ignored) and cut to its shortest repeating period.
 * Both are laid on a common grid in musical time (ticks: the gcd of their step sizes, over the
 * lcm of their periods, so a 2/4 pattern repeats twice against a 4/4 one) and the distance is the
 * number of onsets that differ under the best of every possible rotation. 0 means the same rhythm,
 * or the same rhythm shifted in time.
 *
 * [scaleDistance] is stricter still: it also treats a pattern and the same pattern at double or
 * half speed as identical (reported for information; at a given tempo those are different grooves,
 * as half-time and double-time feels are).
 */
object RhythmAnalysis {
    class Shape(val period: Int, val stepTicks: Int, val onsets: Array<IntArray>) {
        val count: Int get() = onsets.sumOf { it.size }
        val periodTicks: Long get() = period.toLong() * stepTicks
    }

    /** Onset grid per role, on the part's own step grid. */
    fun roles(part: RhythmPart): Array<BooleanArray> {
        val g = Array(DrumRole.entries.size) { BooleanArray(part.steps) }
        for ((n, s) in part.lines) {
            val row = g[DrumRole.of(n).ordinal]
            s.forEachIndexed { i, c -> if (c != '-') row[i] = true }
        }
        return g
    }

    fun shape(r: Rhythm, part: RhythmPart = r.main): Shape {
        val g = roles(part)
        val n = part.steps
        val period = (1..n).first { p -> n % p == 0 && g.all { row -> (0 until n).all { row[it] == row[it % p] } } }
        return Shape(period, (r.barTicks / r.stepsPerBar).toInt(), Array(g.size) { k -> (0 until period).filter { g[k][it] }.toIntArray() })
    }

    private fun gcd(a: Long, b: Long): Long = if (b == 0L) a else gcd(b, a % b)

    /** Onsets of a shape repeated over [l] grid cells of [grid] ticks. */
    private fun lay(s: Shape, grid: Long, l: Int): Array<IntArray> {
        val per = (s.periodTicks / grid).toInt()
        val f = (s.stepTicks / grid).toInt()
        val reps = l / per
        return Array(s.onsets.size) { k -> IntArray(s.onsets[k].size * reps) { i -> (i / s.onsets[k].size) * per + s.onsets[k][i % s.onsets[k].size] * f } }
    }

    private fun best(a: Array<IntArray>, b: Array<IntArray>, l: Int): Int {
        val setA = Array(a.size) { k -> BooleanArray(l).also { arr -> a[k].forEach { arr[it] = true } } }
        val total = a.sumOf { it.size } + b.sumOf { it.size }
        var best = Int.MAX_VALUE
        for (rot in 0 until l) {
            var match = 0
            for (k in b.indices) { val sa = setA[k]; for (p in b[k]) if (sa[(p + rot) % l]) match++ }
            val d = total - 2 * match
            if (d < best) best = d
            if (best == 0) break
        }
        return best
    }

    /** Onset difference in musical time, best rotation. */
    fun distance(a: Shape, b: Shape): Int {
        val grid = gcd(a.stepTicks.toLong(), b.stepTicks.toLong())
        val pa = a.periodTicks / grid; val pb = b.periodTicks / grid
        val l = (pa / gcd(pa, pb) * pb).toInt()
        return best(lay(a, grid, l), lay(b, grid, l), l)
    }

    /** Same, but each period is stretched to the same length first (tempo-invariant). */
    fun scaleDistance(a: Shape, b: Shape): Int {
        val pa = a.period.toLong(); val pb = b.period.toLong()
        val l = (pa / gcd(pa, pb) * pb).toInt()
        val fa = l / a.period; val fb = l / b.period
        return best(Array(a.onsets.size) { k -> IntArray(a.onsets[k].size) { a.onsets[k][it] * fa } },
            Array(b.onsets.size) { k -> IntArray(b.onsets[k].size) { b.onsets[k][it] * fb } }, l)
    }

    /** Lower bound on the scale-invariant distance from the onset counts alone (cheap pre-filter). */
    fun lowerBound(a: Shape, b: Shape): Int = a.onsets.indices.sumOf { kotlin.math.abs(a.onsets[it].size - b.onsets[it].size) }

    /** "D T - T D - T -" style skeleton of the doum/tek strokes of a part on an n-step grid. */
    fun skeleton(r: Rhythm, part: RhythmPart = r.main, grid: Int = part.steps, doum: Set<Int> = setOf(Dn.DOUM), tek: Set<Int> = setOf(Dn.TEK, Dn.SLAP)): String {
        require(part.steps % grid == 0)
        val f = part.steps / grid
        // the written skeleton, without the ornament layers the variation plays by default
        val lines = part.base ?: part.lines
        return (0 until grid).joinToString(" ") { i ->
            val s = i * f
            when {
                lines.any { (n, l) -> n in doum && l[s] != '-' } -> "D"
                lines.any { (n, l) -> n in tek && l[s] != '-' } -> "T"
                lines.any { (n, l) -> n == Dn.KA && l[s] != '-' } -> "k"
                else -> "-"
            }
        }
    }
}
