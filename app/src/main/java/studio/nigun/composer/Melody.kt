package studio.nigun.composer

import kotlin.math.abs
import kotlin.math.roundToLong
import kotlin.random.Random
import studio.nigun.model.Note
import studio.nigun.model.PPQ
import studio.nigun.model.ScaleType

/**
 * The melodic craft the composer's forms share (round 6): a pen that writes scale degrees as notes
 * (the descending form of the maqam when the line goes down, so Rast's B-flat comes only on the way
 * down), ornaments that stay inside the maqam (grace notes, mordents, slides played legato), breaths
 * (rests), and motifs that are developed rather than replaced: repeated with a variation, moved up or
 * down the scale as a sequence, extended into a run to the phrase's goal.
 *
 * Every pitch is a plain MIDI key; the quarter tones come from the project's tuning (one table per
 * project, the maqam in the project's school), exactly as for notes the player draws.
 */
internal class Pen(val scale: ScaleType, root: Int, base: Int = 60) {
    val rootPc = Math.floorMod(root, 12)
    /** octave of the tonic: around middle C, tonics from G up an octave lower (as [Forms.pitch]) */
    private val oct = if (rootPc >= 7) base - 12 else base
    val notes = ArrayList<Note>()
    var t = 0L
    var lastDeg: Int? = null
        private set
    /** where the rests are (start, length): the breaths */
    val rests = ArrayList<Pair<Long, Long>>()

    fun pitch(d: Int, desc: Boolean) = scale.degreeToPitch(rootPc, d, oct, desc)

    /** Degree [d] for [len] ticks; the descending form when the line goes down to it. [gate] < 1 detaches it. */
    private var lastDown = false
    fun note(d: Int, len: Long, vel: Float, gate: Float = 0.94f) {
        // a repeated degree keeps its form (Rast's B-flat repeated stays B-flat)
        val down = lastDeg?.let { if (d == it) lastDown else d < it } ?: false
        lastDown = down
        notes += Note(pitch(d, down), t, maxOf(30L, (len * gate).toLong()), vel.coerceIn(0.2f, 1f))
        t += len; lastDeg = d
    }

    fun rest(len: Long) { if (len > 0) { rests += t to len; t += len } }

    /** A grace note (acciaccatura) from the degree above (or below) into [d], taken from [d]'s own time. */
    fun grace(d: Int, len: Long, vel: Float, fromAbove: Boolean = true) {
        val g = minOf(PPQ / 8L, len / 3)
        note(if (fromAbove) d + 1 else d - 1, g, vel * 0.8f, 1.0f)
        note(d, len - g, vel)
    }

    /** A mordent: [d], the degree above, [d] again; the first two quick. */
    fun mordent(d: Int, len: Long, vel: Float) {
        val q = minOf(PPQ / 8L, len / 4)
        note(d, q, vel, 1.0f); note(d + 1, q, vel * 0.85f, 1.0f); note(d, len - 2 * q, vel)
    }

    /**
     * A slide: quick notes stepping from the last degree to [to] (excluded), each held a little into
     * the next (legato), in [len] ticks; then nothing (the caller plays [to]).
     */
    fun slide(to: Int, len: Long, vel: Float) {
        val from = lastDeg ?: return
        val steps = abs(to - from) - 1
        if (steps <= 0) return
        val each = len / steps
        val dir = Integer.signum(to - from)
        for (k in 1..steps) {
            val d = from + dir * k
            val down = dir < 0
            notes += Note(pitch(d, down), t, each + each / 4, vel * 0.8f)   // overlaps the next: legato
            t += each; lastDeg = d; lastDown = down
        }
    }
}

/** A motif: degree steps from its first note, and its rhythm (ticks, or sixteenths in the metered forms). */
internal data class Motif(val steps: List<Int>, val durs: List<Long>) {
    val size get() = steps.size
    /** the same rhythm with one inner note moved a step (repetition with a variation) */
    fun varied(rnd: Random): Motif {
        if (steps.size < 3) return this
        val i = 1 + rnd.nextInt(steps.size - 2)
        val s = steps.toMutableList(); s[i] += if (rnd.nextBoolean()) 1 else -1
        return copy(steps = s)
    }
    /** rhythm varied: two notes merged or one split, same total */
    fun rhythmVaried(rnd: Random, min: Long): Motif {
        val d = durs.toMutableList(); val s = steps.toMutableList()
        val i = rnd.nextInt(d.size)
        if (d[i] >= 2 * min && rnd.nextBoolean()) { val h = d[i] / 2; d[i] = d[i] - h; d.add(i + 1, h); s.add(i + 1, s[i] + if (rnd.nextBoolean()) 1 else -1) }
        else if (i + 1 < d.size - 1) { d[i] += d[i + 1]; d.removeAt(i + 1); s.removeAt(i + 1) }
        return Motif(s, d)
    }
    companion object {
        /** contours that work as seeds in any maqam: neighbour turns, a third and back, steps */
        val CONTOURS = listOf(
            listOf(0, 1, 0, -1), listOf(0, -1, 0, 1), listOf(0, 1, 2, 1), listOf(0, 2, 1, 0), listOf(0, -1, -2, -1),
            listOf(0, 1, -1, 0), listOf(0, 0, 1, 2), listOf(0, 2, 1, 2), listOf(0, -1, 1, 0, -1), listOf(0, 1, 2, 3, 2),
        )
    }
}

/** Rhythm cells per meter group (sixteenths), for the metered forms. */
internal object Cells {
    fun forGroup(len: Int, fast: Boolean): List<List<Int>> = when (len) {
        2 -> listOf(listOf(2), listOf(1, 1))
        3 -> listOf(listOf(3), listOf(2, 1), listOf(1, 1, 1))
        4 -> if (fast) listOf(listOf(1, 1, 1, 1), listOf(2, 1, 1), listOf(1, 1, 2), listOf(2, 2), listOf(1, 1, 1, 1))
             else listOf(listOf(4), listOf(2, 2), listOf(3, 1), listOf(2, 1, 1), listOf(1, 1, 2), listOf(2, 2))
        6 -> listOf(listOf(6), listOf(4, 2), listOf(2, 2, 2), listOf(2, 4), listOf(3, 1, 2))
        8 -> listOf(listOf(8), listOf(4, 4), listOf(6, 2), listOf(4, 2, 2))
        else -> listOf(listOf(len))
    }
    /** a bar's rhythm: one cell per group */
    fun bar(rnd: Random, groups: List<Int>, fast: Boolean): List<Int> = groups.flatMap { g -> forGroup(g, fast).let { it[rnd.nextInt(it.size)] } }
    /** a cadence bar: the groups but the last one a single long note */
    fun cadence(rnd: Random, groups: List<Int>, fast: Boolean): List<Int> =
        groups.dropLast(1).flatMap { g -> forGroup(g, fast).let { it[rnd.nextInt(it.size)] } } + groups.last()
}

internal fun beats(b: Double): Long = (b * PPQ).roundToLong()
