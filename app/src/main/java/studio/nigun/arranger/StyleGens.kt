package studio.nigun.arranger

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import studio.nigun.model.ScaleType
import studio.nigun.rhythm.Dn

/**
 * Reusable part generators. Hand-written grooves use [byEnergy] with the [pat] notation; the
 * meter-agnostic ones (used for odd meters and the rhythm-derived bands) read the low and back
 * strokes of the drum groove from [Ctx], so the bass lands on the doums and the chords on the teks.
 */
internal object Gen {
    /**
     * One pattern string per energy (A..D); bars inside a level separated by '|' and cycled.
     * Fewer than four levels repeat the last one.
     */
    fun byEnergy(vararg levels: String, vel: Float = 0.8f): BarGen {
        val parsed = levels.map { l -> l.split('|').map { pat(it, vel) } }
        return { c, bar -> parsed[min(c.energy, parsed.size - 1)].let { it[bar % it.size] } }
    }

    // ------------------------------------------------------------ meter-agnostic (follow the drums)

    /** Bass on the low strokes: root, then octave / fifth; walk-ups and pickups as the energy rises. */
    fun bassOnLows(root: Int = 36): BarGen = { c, bar ->
        val lows = c.lows.filter { it < c.barQ }.ifEmpty { listOf(0.0) }
        // every low stroke from Main A on: the bass doubles the doums / kicks, so each groove's bass line is its own
        // (round 5: A took only the first and the mid-bar stroke, the same two notes under every 4/4 rhythm)
        val chosen = lows
        val out = ArrayList<N>()
        chosen.forEachIndexed { i, q ->
            val next = chosen.getOrNull(i + 1) ?: c.barQ
            val note = when {
                i == 0 -> root
                // Main A doubles every doum on the root, the fifth only on the last one of the second bar
                c.energy == 0 -> if (bar % 2 == 1 && i == chosen.size - 1) root + 7 else root
                c.energy >= 1 && i % 2 == 1 -> root + 12
                else -> root + 7
            }
            out += N(q, (next - q) * (if (c.energy >= 2) 0.7 else 0.92), note, (if (i == 0) 0.88f else 0.74f) - (if (c.energy == 0 && i > 0) 0.08f else 0f))
        }
        if (c.energy >= 2 && bar % 2 == 1) {
            val at = max(chosen.last() + 0.25, c.barQ - 0.5)
            if (at < c.barQ) out += N(at, c.barQ - at - 0.05, root + 11, 0.7f)
        }
        if (c.energy >= 3) {
            // octave pickups on the free eighths just before the low strokes
            for (q in lows.drop(1)) { val p = q - 0.5; if (p > 0 && out.none { kotlin.math.abs(it.q - p) < 0.2 }) out += N(p, 0.4, root + 12, 0.55f) }
        }
        out
    }

    /** Chords on the back strokes (tek, snare): a held chord at A, the backs at B, offbeats added at C and D. */
    fun compOnBacks(v: IntArray, len: Double = 0.4): BarGen = { c, _ ->
        val backs = c.backs.filter { it < c.barQ }.ifEmpty { c.beats.drop(1) }.ifEmpty { listOf(c.barQ / 2) }
        when (c.energy) {
            0 -> hit(0.0, c.barQ * 0.95, v, 0.5f)
            1 -> backs.flatMap { hit(it, len, v, 0.68f) }
            else -> {
                val extra = if (c.energy == 2) backs.map { it + c.beatQ / 2 } else c.beats.map { it + c.beatQ / 2 } + backs.map { it + c.beatQ / 2 }
                val all = (backs + extra.filter { it < c.barQ - 0.1 }).map { (it * 4).roundToInt() / 4.0 }.distinct().sorted()
                all.flatMap { q -> hit(q, len, v, if (q in backs) 0.72f else 0.55f) }
            }
        }
    }

    /** Held chord: two bars at A/B, every bar at C, re-struck mid-bar at D. */
    fun pad(v: IntArray, vel: Float = 0.5f): BarGen = { c, bar ->
        when (c.energy) {
            0, 1 -> if (bar % 2 == 0) hit(0.0, 2 * c.barQ - 0.05, v, vel) else emptyList()
            2 -> hit(0.0, c.barQ - 0.05, v, vel + 0.05f)
            else -> hit(0.0, c.barQ / 2, v, vel + 0.08f) + hit(c.barQ / 2, c.barQ / 2 - 0.05, v, vel)
        }
    }

    // ------------------------------------------------------------ maqam phrases (written on C in the maqam)

    /** Degrees to pitches; a degree lower than the one before takes the scale's descending form. */
    fun line(s: ScaleType, degs: List<Int>, base: Int = 60): List<Int> =
        degs.mapIndexed { i, d -> Defaults.deg(s, d, i > 0 && d < degs[i - 1], base) }

    private fun even(from: Double, to: Double, pitches: List<Int>, v: Float, legato: Double = 0.9): List<N> {
        val step = (to - from) / max(1, pitches.size)
        return pitches.mapIndexed { i, p -> N(from + i * step, step * legato, p, v) }
    }

    /** Qanun: answering runs at A/B, tremolo on the fifth at C, continuous sixteenth figures at D. */
    fun qanun(s: ScaleType): BarGen = { c, bar ->
        val b = c.barQ
        val odd = bar % 2 == 1 || c.bars == 1
        when (c.energy) {
            0 -> if (odd) even(b - c.beatQ, b, line(s, listOf(3, 2, 1, 0)), 0.55f) else emptyList()
            1 -> if (odd) even(b - min(2.0, b / 2), b, line(s, listOf(5, 4, 3, 2, 1, 2, 1, 0)), 0.6f) else
                even(b - c.beatQ, b, line(s, listOf(0, 1, 2, 4)), 0.5f)
            2 -> if (!odd) {
                val trem = (0 until (c.beatQ / 0.25).roundToInt()).map { N(it * 0.25, 0.22, Defaults.deg(s, 4), if (it % 2 == 0) 0.65f else 0.5f) }
                trem + even(c.beatQ, min(b, c.beatQ + 1.5), line(s, listOf(4, 3, 2)), 0.62f)
            } else even(b - min(2.0, b / 2), b, line(s, listOf(5, 4, 3, 2, 1, 2, 1, 0)), 0.65f)
            else -> {
                val up = listOf(0, 2, 4, 7, 4, 2, 0, 2, 4, 5, 4, 3, 2, 1, 0, 1)
                val down = listOf(7, 6, 5, 4, 5, 4, 3, 2, 3, 2, 1, 0, 1, 0, -1, 0)
                val n = (b / 0.25).roundToInt()
                val src = if (odd) down else up
                even(0.0, b, line(s, List(n) { src[it % src.size] }), 0.6f, 0.85)
            }
        }
    }

    /** Wind (ney, mizmar, kawala, clarinet, accordion): long answering notes with a grace, eighth lines at D. */
    fun wind(s: ScaleType, graceFrom: Int = 1): BarGen = { c, bar ->
        val b = c.barQ
        val odd = bar % 2 == 1 || c.bars == 1
        fun graced(q: Double, len: Double, d: Int, v: Float, desc: Boolean = false) =
            listOf(N(q, 0.08, Defaults.deg(s, d + graceFrom, false), v * 0.7f), N(q + 0.08, len - 0.08, Defaults.deg(s, d, desc), v))
        when (c.energy) {
            0 -> if (odd) graced(b / 2, b / 2 - 0.05, 4, 0.55f) else emptyList()
            1 -> if (odd) graced(b / 2, b / 4, 4, 0.6f) + N(b * 3 / 4, b / 8, Defaults.deg(s, 3, true), 0.55f) + N(b * 7 / 8, b / 8, Defaults.deg(s, 2, true), 0.55f)
            else emptyList()
            2 -> if (!odd) graced(0.0, b * 0.75, 4, 0.65f) + N(b * 0.75, b / 4, Defaults.deg(s, 5), 0.6f)
            else even(b / 2, b, line(s, listOf(4, 3, 2, 1, 0)), 0.62f) + graced(0.0, b / 2 - 0.05, 2, 0.6f)
            else -> {
                val n = (b / 0.5).roundToInt()
                val src = if (!odd) listOf(0, 1, 2, 3, 4, 3, 4, 5) else listOf(4, 3, 2, 1, 2, 1, 0, 0)
                even(0.0, b, line(s, List(n) { src[it % src.size] }), 0.65f)
            }
        }
    }

    /** String section on the maqam: nothing at A, a long dyad at B, a slow line at C, unison eighths at D. */
    fun strings(s: ScaleType): BarGen = { c, bar ->
        val b = c.barQ
        val odd = bar % 2 == 1 || c.bars == 1
        when (c.energy) {
            0 -> emptyList()
            1 -> if (!odd) listOf(N(0.0, 2 * b - 0.1, Defaults.deg(s, 4), 0.42f), N(0.0, 2 * b - 0.1, Defaults.deg(s, 7), 0.4f)) else emptyList()
            2 -> if (!odd) listOf(N(0.0, b / 2, Defaults.deg(s, 4), 0.55f), N(b / 2, b / 4, Defaults.deg(s, 5), 0.5f), N(b * 3 / 4, b / 4, Defaults.deg(s, 4), 0.5f))
            else { val p = line(s, listOf(4, 2, 0)); listOf(N(0.0, b / 2, p[1], 0.55f), N(b / 2, b / 2 - 0.05, p[2], 0.55f)) }
            else -> {
                val n = (b / 0.5).roundToInt()
                val src = if (!odd) listOf(4, 5, 4, 3, 2, 3, 4, 2) else listOf(3, 2, 1, 2, 1, 0, -1, 0)
                even(0.0, b, line(s, List(n) { src[it % src.size] }), 0.55f)
            }
        }
    }

    /** Oud / keyboard strokes on root and fifth following the iqa': doum strokes low, tek strokes high. */
    fun oud(): BarGen = { c, _ ->
        val low = intArrayOf(48, 55)
        val high = intArrayOf(55, 60)
        val lows = c.lows.filter { it < c.barQ }
        val backs = c.backs.filter { it < c.barQ }
        when (c.energy) {
            0 -> hit(0.0, c.barQ * 0.9, low, 0.5f)
            1 -> lows.flatMap { hit(it, 0.4, low, 0.66f) } + backs.flatMap { hit(it, 0.3, high, 0.6f) }
            2 -> lows.flatMap { hit(it, 0.4, low, 0.7f) } + backs.flatMap { hit(it, 0.3, high, 0.62f) } +
                backs.map { it + 0.25 }.filter { it < c.barQ && it !in lows }.flatMap { hit(it, 0.2, high, 0.45f) }
            else -> {
                // the C strokes, and every free eighth filled with a light upper stroke
                val base = lows.flatMap { hit(it, 0.4, low, 0.74f) } + backs.flatMap { hit(it, 0.3, high, 0.64f) } +
                    backs.map { it + 0.25 }.filter { it < c.barQ && it !in lows }.flatMap { hit(it, 0.2, high, 0.45f) }
                val taken = base.map { it.q }
                base + (0 until (c.barQ / 0.5).roundToInt()).map { it * 0.5 }.filter { q -> taken.none { kotlin.math.abs(it - q) < 0.13 } }
                    .flatMap { hit(it, 0.25, high, 0.42f) }
            }
        }
    }

    /** Riq following the iqa': skin strokes on the doums and teks, jingles filling the time as the energy rises. */
    fun riq(): BarGen = { c, _ ->
        val lows = c.lows.filter { it < c.barQ }
        val backs = c.backs.filter { it < c.barQ }
        val out = ArrayList<N>()
        if (c.energy == 0) c.beats.forEach { out += N(it, 0.1, Dn.RIQ, 0.4f) }
        else {
            lows.forEach { out += N(it, 0.1, Dn.RIQ_DOUM, 0.75f) }
            backs.forEach { out += N(it, 0.1, Dn.RIQ_TAK, 0.65f) }
            val step = if (c.energy >= 3) 0.25 else 0.5
            if (c.energy >= 2) for (k in 0 until (c.barQ / step).roundToInt()) {
                val q = k * step
                if ((lows + backs).none { kotlin.math.abs(it - q) < 0.1 }) out += N(q, 0.08, Dn.RIQ, if (k % 2 == 0) 0.45f else 0.3f)
            } else c.beats.filter { q -> (lows + backs).none { kotlin.math.abs(it - q) < 0.1 } }.forEach { out += N(it, 0.08, Dn.RIQ, 0.4f) }
        }
        out.sortedBy { it.q }
    }

    /** Tabl baladi following the iqa': the big skin on the doums, the stick's tak on the teks, tak pickups as the energy rises. */
    fun tabl(): BarGen = { c, bar ->
        val lows = c.lows.filter { it < c.barQ }
        val backs = c.backs.filter { it < c.barQ }
        val out = ArrayList<N>()
        lows.forEach { out += N(it, 0.1, Dn.TABL_DOUM, if (it == 0.0) 0.85f else 0.72f) }
        if (c.energy >= 1 || bar % 2 == 1) backs.forEach { out += N(it, 0.1, Dn.TABL_TAK, 0.55f) }
        if (c.energy >= 2) c.beats.map { it + c.beatQ / 2 }.filter { q -> q < c.barQ && (lows + backs).none { abs(it - q) < 0.1 } }
            .forEach { out += N(it, 0.08, Dn.TABL_TAK, 0.42f) }
        out.sortedBy { it.q }
    }

    /** Doholla (bass darbuka) doubling the doums, with a soft second doum before the bar line at C and D. */
    fun doholla(): BarGen = { c, _ ->
        val lows = c.lows.filter { it < c.barQ }.ifEmpty { listOf(0.0) }
        lows.mapIndexed { i, q -> N(q, 0.2, Dn.DOHOLLA, if (i == 0) 0.8f else 0.66f) } +
            if (c.energy >= 2 && lows.none { it >= c.barQ - 0.5 }) listOf(N(c.barQ - 0.5, 0.2, Dn.DOHOLLA, 0.5f)) else emptyList()
    }

    /** Hand claps of a wedding line on the back strokes (from B on; every other bar at A). */
    fun claps(): BarGen = { c, bar ->
        val backs = c.backs.filter { it < c.barQ }.ifEmpty { c.beats.drop(1) }
        if (c.energy == 0 && bar % 2 == 0) emptyList() else backs.map { N(it, 0.1, Dn.CLAP, if (c.energy >= 2) 0.7f else 0.55f) }
    }

    /** Def / daf: the frame's doum on the lows, its tak on the backs, the rings on the free eighths. */
    fun daf(): BarGen = { c, _ ->
        val lows = c.lows.filter { it < c.barQ }
        val backs = c.backs.filter { it < c.barQ }
        val out = ArrayList<N>()
        lows.forEach { out += N(it, 0.1, Dn.DAF_DOUM, 0.75f) }
        backs.forEach { out += N(it, 0.1, Dn.DAF_TAK, 0.6f) }
        (0 until (c.barQ / 0.5).roundToInt()).map { it * 0.5 }.filter { q -> (lows + backs).none { abs(it - q) < 0.1 } }
            .forEach { out += N(it, 0.08, Dn.DAF_JINGLE, if (c.energy >= 1) 0.45f else 0.32f) }
        out.sortedBy { it.q }
    }

    /** A drum PartSpec's own fill: its main up to the fill, then jingle / tek rolls growing to the bar line. */
    fun riqFill(c: Ctx): List<N> {
        val from = c.fillFrom(c.index)
        val base = Defaults.cut(riq()(c, 0), from)
        val n = ((c.barQ - from) / 0.25).roundToInt().coerceAtLeast(2)
        return base + (0 until n).map { k ->
            val note = when (c.index) { 0 -> Dn.RIQ; 1 -> if (k % 2 == 0) Dn.RIQ_TAK else Dn.RIQ; 2 -> if (k == 0) Dn.RIQ_DOUM else Dn.RIQ_TAK; else -> if (k % 2 == 0) Dn.RIQ_DOUM else Dn.RIQ_TAK }
            N(from + k * 0.25, 0.1, note, 0.4f + 0.55f * k / n)
        }
    }
}
