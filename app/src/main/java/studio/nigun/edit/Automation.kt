package studio.nigun.edit

import studio.nigun.audio.TrackParam
import studio.nigun.model.AutoPoint
import studio.nigun.model.PPQ

/**
 * Automation lanes: what can be automated, and the two ways of writing a lane: a finger stroke drawn on
 * the arrange screen (replaces the stroke's time range) and a knob moved while the song plays with
 * "write" on (replaces what was there between the previous write and now, like a console's touch mode).
 * The engine reads the lanes every ~5 ms and glides volume, pan and the sends sample by sample.
 */
object Automation {
    /** Automatable mixer parameters, in the order the lane picker shows them. */
    val PARAMS = listOf(TrackParam.VOLUME_DB, TrackParam.PAN, TrackParam.SEND_A, TrackParam.SEND_B, TrackParam.FLT_FX_CUTOFF)

    /** Points closer than this (a 64th note) in a stroke are thinned out. */
    const val MIN_GAP = PPQ / 16L

    /** A drawn stroke replaces the lane inside its own time range. */
    fun stroke(existing: List<AutoPoint>, stroke: List<AutoPoint>): List<AutoPoint> {
        if (stroke.isEmpty()) return existing
        val lo = stroke.minOf { it.tick }; val hi = stroke.maxOf { it.tick }
        val thinned = stroke.sortedBy { it.tick }.fold(ArrayList<AutoPoint>()) { acc, pt ->
            if (acc.isEmpty() || pt.tick - acc.last().tick >= MIN_GAP) acc.add(pt)
            acc
        }
        return (existing.filter { it.tick < lo || it.tick > hi } + thinned).sortedBy { it.tick }
    }

    /**
     * Touch write: the knob's [value] at [to], after a write at [from] (from == to: the first write of a
     * gesture). Points in (from, to] are replaced; the value before the gesture is kept up to [from].
     */
    fun touch(existing: List<AutoPoint>, from: Long, to: Long, value: Float, before: Float): List<AutoPoint> {
        val lo = minOf(from, to); val hi = maxOf(from, to)
        val keep = existing.filter { it.tick < lo || it.tick > hi || (it.tick == from && from != to) }
        // first write of a gesture: anchor the lane's old value just before, so the change starts here
        val anchor = if (from == to && to > 0 && keep.none { it.tick == to - 1 }) listOf(AutoPoint(to - 1, valueAt(existing, to - 1, before))) else emptyList()
        return (keep.filter { it.tick != to } + anchor + AutoPoint(to, value)).sortedBy { it.tick }
    }

    /** The lane's value at [tick] (linear between points, held before the first and after the last), as the engine reads it. */
    fun valueAt(points: List<AutoPoint>, tick: Long, default: Float): Float {
        if (points.isEmpty()) return default
        val s = points.sortedBy { it.tick }
        if (tick <= s.first().tick) return s.first().value
        if (tick >= s.last().tick) return s.last().value
        val i = s.indexOfLast { it.tick <= tick }
        val a = s[i]; val b = s[i + 1]
        val t = if (b.tick > a.tick) (tick - a.tick).toFloat() / (b.tick - a.tick) else 0f
        return a.value + (b.value - a.value) * t
    }

    /** Removes the point nearest [tick] if it lies within [slack] ticks. */
    fun removeNear(existing: List<AutoPoint>, tick: Long, slack: Long): List<AutoPoint> {
        val n = existing.minByOrNull { kotlin.math.abs(it.tick - tick) } ?: return existing
        return if (kotlin.math.abs(n.tick - tick) <= slack) existing - n else existing
    }
}
