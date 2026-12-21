package studio.nigun.arranger

import kotlin.math.abs
import studio.nigun.model.MaqamInfo

/**
 * How the band walks from one maqam into another, as a player would (round 6), instead of switching a
 * setting on the bar line. Pure: it plans the notes, the engine plays them (CMD_STAGE STAGE_BRIDGE,
 * engine/Arranger.cpp startTransition) around the landing bar line, together with a drum fill into it.
 *
 * - The PIVOT: a note both maqamat share at the same pitch (same pitch class, within 6 cents), the new
 *   tonic first, then its ghammaz, then the old tonic. Before the bar line the melodic part (the qanun,
 *   the oud, the keyboard: the band's first phrase part) plays only pivot notes: they are in tune in
 *   the old maqam and the new one alike, so nothing sounds out of either.
 * - After the bar line (the new tuning is on): a step-wise path from the pivot to the new tonic, then
 *   the new jins outlined (tonic, second, third, second, tonic), so the new quarter tones are heard at
 *   once, and the tonic held.
 * - The bass (cello) takes the pivot before the bar line and the new tonic on it.
 */
object ModulationBridge {
    data class Note(val pc: Int, val off16: Int, val len16: Int, val vel: Float, val bass: Boolean = false) {
        /** CMD_STAGE b for STAGE_BRIDGE (engine/Arranger.h) */
        fun pack(): Int = (pc and 15) or (((off16 + 64).coerceIn(0, 127)) shl 4) or (len16.coerceIn(1, 63) shl 11) or
            ((vel * 100).toInt().coerceIn(0, 127) shl 17) or (if (bass) 1 shl 24 else 0)
    }

    class Plan(val pivot: Int, val notes: List<Note>) {
        val melody get() = notes.filter { !it.bass }
        /** 16ths from the first note to the end of the last */
        val length16 get() = (notes.maxOfOrNull { it.off16 + it.len16 } ?: 0) - (notes.minOfOrNull { it.off16 } ?: 0)
    }

    private fun pcs(root: Int, mask: Int) = (0 until 12).filter { (mask shr it) and 1 == 1 }.map { Math.floorMod(root + it, 12) }.toSet()

    /**
     * From [root0]/[mask0]/[cents0] (absolute pitch classes) to [root1]/[mask1]/[cents1]; [to] gives the
     * new maqam's degrees and ghammaz when known (otherwise the mask's notes from the tonic up).
     */
    fun plan(root0: Int, mask0: Int, cents0: FloatArray, root1: Int, mask1: Int, cents1: FloatArray, to: MaqamInfo? = null): Plan {
        val s0 = pcs(root0, mask0); val s1 = pcs(root1, mask1)
        val common = s0.intersect(s1).filter { abs(cents0[it] - cents1[it]) < 6f }.toSet()
        // the new maqam's ascending degrees as absolute pitch classes, tonic first
        val degrees: List<Int> = to?.ascending?.map { Math.floorMod(root1 + it.semi, 12) }?.distinct()?.takeIf { it.size >= 5 }
            ?: (0 until 12).filter { (mask1 shr it) and 1 == 1 }.map { Math.floorMod(root1 + it, 12) }
        val gh = to?.let { degrees.getOrNull(TakhtMaqam.ghammaz(it)) } ?: degrees.getOrNull(4) ?: root1
        fun score(pc: Int) = when (pc) { root1 -> 4; gh -> 3; Math.floorMod(root0, 12) -> 2; else -> 1 }
        val pivot = common.maxWithOrNull(compareBy<Int>({ score(it) }, { -stepsTo(degrees, it) })) ?: root1
        val out = ArrayList<Note>()
        // before the bar line: the pivot with a shared neighbour (an eighth each), then the pivot held
        val nb = (1..4).flatMap { listOf(pivot + it, pivot - it) }.map { Math.floorMod(it, 12) }.firstOrNull { it in common && it != pivot }
        if (nb != null) { out += Note(pivot, -8, 2, 0.66f); out += Note(nb, -6, 2, 0.62f) } else out += Note(pivot, -8, 4, 0.64f)
        out += Note(pivot, -4, 4, 0.72f)
        out += Note(pivot, -4, 4, 0.78f, bass = true)
        // after it: the way down to the new tonic, then the jins outlined, the tonic held
        val path = pathToTonic(degrees, pivot)
        var at = 0
        val step = if (path.size >= 3) 1 else 2
        for (pc in path) { out += Note(pc, at, step, 0.7f); at += step }
        val d1 = degrees.getOrElse(1) { root1 }; val d2 = degrees.getOrElse(2) { root1 }
        for (pc in listOf(root1, d1, d2, d1)) { out += Note(pc, at, 2, if (pc == d2) 0.74f else 0.68f); at += 2 }
        out += Note(root1, at, 8, 0.74f)
        out += Note(root1, 0, 8, 0.82f, bass = true)
        return Plan(pivot, out)
    }

    /** degree steps from [pc] down (or up, the shorter way) to the tonic */
    private fun stepsTo(degrees: List<Int>, pc: Int): Int {
        val i = degrees.indexOf(pc)
        return if (i < 0) 99 else minOf(i, degrees.size - i)
    }

    /** the notes after the pivot down to the tonic (or up to its octave when that is shorter), tonic excluded */
    private fun pathToTonic(degrees: List<Int>, pivot: Int): List<Int> {
        val i = degrees.indexOf(pivot)
        if (i <= 0) return emptyList()
        return if (i <= degrees.size - i) (i - 1 downTo 1).map { degrees[it] } else (i + 1 until degrees.size).map { degrees[it] }
    }
}
