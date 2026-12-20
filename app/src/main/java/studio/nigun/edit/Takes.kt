package studio.nigun.edit

import studio.nigun.model.Clip
import studio.nigun.model.ClipKind
import studio.nigun.model.Note
import studio.nigun.model.Track
import studio.nigun.model.newId

/** How a new take lands on a track. */
enum class RecordMode {
    /** the new take replaces what was there; the old material is kept as a take you can switch back to */
    REPLACE,
    /** notes are added to what is there (MIDI); audio behaves like REPLACE */
    OVERDUB,
}

/**
 * Takes, punch-in and comping, as pure functions over the project model (tested in TakesTest).
 * Ticks are song ticks; [framesPerTick] converts for audio clip offsets.
 */
object Takes {
    /** Recorded MIDI events (tick, packed note|on<<8, velocity) split into loop passes: a new pass starts when time jumps back. */
    fun splitPasses(events: List<Triple<Long, Int, Float>>): List<List<Triple<Long, Int, Float>>> {
        val out = ArrayList<MutableList<Triple<Long, Int, Float>>>()
        var cur = ArrayList<Triple<Long, Int, Float>>()
        var last = Long.MIN_VALUE
        for (e in events) {
            if (e.first + 4 < last && cur.isNotEmpty()) { out += cur; cur = ArrayList() }
            cur += e
            last = e.first
        }
        if (cur.isNotEmpty()) out += cur
        return out
    }

    /** The part of [c] inside [from, to) as a new clip (MIDI notes clipped to the range, audio offset moved). */
    fun slice(c: Clip, from: Long, to: Long, framesPerTick: Double): Clip? {
        val a = maxOf(from, c.start); val b = minOf(to, c.end)
        if (b <= a) return null
        return when (c.kind) {
            ClipKind.MIDI -> {
                val notes = expand(c).filter { c.start + it.start >= a && c.start + it.start < b }
                    .map { it.copy(start = c.start + it.start - a, length = minOf(it.length, b - (c.start + it.start))) }
                c.copy(id = newId(), start = a, length = b - a, loopLength = b - a, notes = notes)
            }
            ClipKind.AUDIO -> c.copy(id = newId(), start = a, length = b - a,
                sampleOffset = c.sampleOffset + ((a - c.start) * framesPerTick).toLong(),
                fadeIn = if (a == c.start) c.fadeIn else 0, fadeOut = if (b == c.end) c.fadeOut else 0)
        }
    }

    /** A MIDI clip's notes with its loop repeats written out (relative to the clip start). */
    fun expand(c: Clip): List<Note> {
        if (c.kind != ClipKind.MIDI || c.loopLength <= 0 || c.loopLength >= c.length) return c.notes.filter { it.start < c.length }
        val out = ArrayList<Note>()
        var off = 0L
        while (off < c.length) { c.notes.forEach { n -> if (off + n.start < c.length) out += n.copy(start = off + n.start) }; off += c.loopLength }
        return out
    }

    /**
     * Lands [take] (already limited to the punch range, if any) on [t]. REPLACE: whatever overlaps it is
     * cut at the take's edges; the overlapped middle goes to the track's takes, the outer parts stay.
     * OVERDUB (MIDI): the take's notes are merged into a clip that covers it, otherwise it is added.
     */
    fun land(t: Track, take: Clip, mode: RecordMode, framesPerTick: Double): Track {
        val a = take.start; val b = take.end
        if (mode == RecordMode.OVERDUB && take.kind == ClipKind.MIDI) {
            val host = t.clips.firstOrNull { it.kind == ClipKind.MIDI && it.start <= a && it.end >= b && it.loopLength >= it.length }
            if (host != null) {
                val merged = host.notes + take.notes.map { it.copy(start = it.start + a - host.start) }
                return t.copy(clips = t.clips.map { if (it.id == host.id) it.copy(notes = merged.sortedBy { n -> n.start }) else it })
            }
            return t.copy(clips = t.clips + take)
        }
        val kept = ArrayList<Clip>(); val replaced = ArrayList<Clip>()
        for (c in t.clips) {
            if (c.end <= a || c.start >= b || c.kind != take.kind) { kept += c; continue }
            slice(c, c.start, a, framesPerTick)?.let { kept += it }
            slice(c, b, c.end, framesPerTick)?.let { kept += it }
            slice(c, a, b, framesPerTick)?.let { replaced += it.copy(name = c.name) }
        }
        return t.copy(clips = kept + take, takes = (replaced + t.takes).take(24))
    }

    /** Brings take [takeId] back onto the timeline; what it covers becomes a take in its place (comping). */
    fun use(t: Track, takeId: String, framesPerTick: Double): Track {
        val take = t.takes.firstOrNull { it.id == takeId } ?: return t
        val rest = t.copy(takes = t.takes.filter { it.id != takeId })
        return land(rest, take, RecordMode.REPLACE, framesPerTick)
    }

    /** Gentle quantize for a fresh take: starts pulled [strength] of the way to the grid, lengths and velocities untouched. */
    fun gentleQuantize(notes: List<Note>, grid: Long, strength: Float): List<Note> =
        if (strength <= 0f) notes else NoteOps.quantize(notes, grid, strength)
}
