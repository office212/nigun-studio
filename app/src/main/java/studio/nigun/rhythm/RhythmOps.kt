package studio.nigun.rhythm

import studio.nigun.audio.TrackParam
import studio.nigun.instruments.Presets
import studio.nigun.model.Clip
import studio.nigun.model.ClipKind
import studio.nigun.model.Note
import studio.nigun.model.Project
import studio.nigun.model.ProjectFactory
import studio.nigun.model.Track
import studio.nigun.model.TrackType
import studio.nigun.model.newId

/** Pure project transforms: writing a rhythm into a clip, and the preview overlay. */
object RhythmOps {
    enum class Mode { REPLACE, ADD_AT_PLAYHEAD }

    data class Options(
        val mode: Mode = Mode.REPLACE,
        val intro: Boolean = false,
        val fill: Boolean = false,
        val tempo: Boolean = false,
        val meter: Boolean = false,
        val kit: Boolean = false,
        /** length of an added clip, in project bars (rounded up to whole rhythm cycles) */
        val bars: Int = 4,
    )

    /** The drum track a rhythm goes to: the selected one if it is a drum track, else the first drum track. */
    fun targetTrack(p: Project, selectedTrackId: String?): Track? =
        p.track(selectedTrackId)?.takeIf { it.type == TrackType.DRUMS } ?: p.tracks.firstOrNull { it.type == TrackType.DRUMS }

    /**
     * Notes for [length] ticks: the chosen main variation repeated, optionally opening with the intro
     * and closing with the fill. All normal notes, starting at tick 0.
     */
    fun arrange(r: Rhythm, main: RhythmPart, length: Long, intro: Boolean, fill: Boolean): List<Note> {
        val cycle = r.cycleTicks(main)
        val out = ArrayList<Note>()
        var t = 0L
        val introPart = if (intro) r.parts(PartKind.INTRO).firstOrNull() else null
        val fillPart = if (fill) r.parts(PartKind.FILL).firstOrNull() else null
        if (introPart != null) {
            val len = r.cycleTicks(introPart)
            if (len <= length) { r.notes(introPart).forEach { out += it.copy(start = it.start) }; t = len }
        }
        val fillLen = fillPart?.let { r.cycleTicks(it) } ?: 0L
        while (t + cycle <= length) {
            val isLast = t + cycle >= length
            val useFill = fillPart != null && isLast && t + fillLen <= length
            val part = if (useFill) fillPart!! else main
            r.notes(part).forEach { n -> if (t + n.start < length) out += n.copy(start = t + n.start) }
            t += if (useFill) fillLen else cycle
        }
        if (t < length) r.notes(main).forEach { n -> if (t + n.start < length) out += n.copy(start = t + n.start) }
        return out.sortedWith(compareBy({ it.start }, { it.pitch }))
    }

    /** Cuts the window [cut, end) of a looping clip: returns the remainder starting at `cut`. */
    private fun trimFront(c: Clip, cut: Long): Clip {
        val delta = cut - c.start
        val period = c.loopLength.coerceAtLeast(1)
        val notes = c.notes.map { n -> n.copy(start = Math.floorMod(n.start - delta, period)) }.sortedBy { it.start }
        return c.copy(start = cut, length = c.end - cut, notes = notes)
    }

    /** Clears [start, end) on a track so a new clip does not double up with what was there. */
    private fun clearRange(clips: List<Clip>, start: Long, end: Long): List<Clip> = clips.flatMap { c ->
        when {
            c.end <= start || c.start >= end -> listOf(c)
            c.start >= start && c.end <= end -> emptyList()
            c.start < start && c.end > end -> listOf(c.copy(length = start - c.start), trimFront(c, end))
            c.start < start -> listOf(c.copy(length = start - c.start))
            else -> listOf(trimFront(c, end))
        }
    }

    data class Result(val project: Project, val trackId: String, val clipId: String)

    /** Writes the rhythm into the project as an editable clip. One call = one undo step for the caller. */
    fun apply(
        p0: Project, r: Rhythm, main: RhythmPart, opts: Options, selectedTrackId: String?, selectedClipId: String?,
        playhead: Long, hebrew: Boolean,
    ): Result? {
        var p = p0
        if (opts.tempo) p = p.copy(tempo = r.tempo.toFloat())
        if (opts.meter) p = p.copy(timeSigNum = r.num, timeSigDen = r.den)
        var track = targetTrack(p, selectedTrackId)
        if (track == null) {
            val preset = Presets.byId(r.kit) ?: Presets.defaultDrums
            track = ProjectFactory.trackFromPreset(p, preset, hebrew, r.name(hebrew)) ?: return null
            p = p.copy(tracks = p.tracks + track)
        } else if (opts.kit) {
            Presets.byId(r.kit)?.let { pr -> p = p.updateTrack(track!!.id) { t -> ProjectFactory.applyPreset(t, pr) } }
        }
        val t = p.track(track.id)!!
        val cycle = r.cycleTicks(main)
        val name = r.name(hebrew) + if (r.mains.size > 1) " ${main.label}" else ""
        fun content(length: Long): Pair<List<Note>, Long> =
            if (opts.intro || opts.fill) arrange(r, main, length, opts.intro, opts.fill) to length
            else r.notes(main) to cycle
        val clipId: String
        val newClips: List<Clip>
        val existing = t.clips.firstOrNull { it.id == selectedClipId && it.kind == ClipKind.MIDI }
            ?: t.clips.firstOrNull { it.kind == ClipKind.MIDI && playhead >= it.start && playhead < it.end }
            ?: t.clips.firstOrNull { it.kind == ClipKind.MIDI }
        if (opts.mode == Mode.REPLACE && existing != null) {
            val length = maxOf(existing.length, cycle)
            val (notes, loop) = content(length)
            clipId = existing.id
            newClips = t.clips.map { if (it.id == existing.id) it.copy(notes = notes, loopLength = loop, length = length, name = name) else it }
        } else {
            val start = playhead / p.barTicks * p.barTicks
            val want = p.barTicks * opts.bars.coerceAtLeast(1)
            val length = ((want + cycle - 1) / cycle).coerceAtLeast(1) * cycle
            val (notes, loop) = content(length)
            clipId = newId()
            val clip = Clip(clipId, ClipKind.MIDI, start, length, name = name, loopLength = loop, notes = notes, role = "drums")
            newClips = clearRange(t.clips, start, start + length) + clip
        }
        p = p.updateTrack(t.id) { it.copy(clips = newClips.sortedBy { c -> c.start }) }
        return Result(p, t.id, clipId)
    }

    /** What the preview plays: a sequence of parts looped (e.g. three mains then the fill). */
    fun previewSequence(r: Rhythm, main: RhythmPart, extra: PartKind?): Pair<List<Note>, Long> {
        val cycle = r.cycleTicks(main)
        if (extra == null || extra == PartKind.MAIN) return r.notes(main) to cycle
        val part = r.parts(extra).firstOrNull() ?: return r.notes(main) to cycle
        val partLen = r.cycleTicks(part)
        val mains = maxOf(1, ((r.barTicks * 4) - partLen + cycle - 1) / cycle).toInt().coerceAtMost(4)
        val out = ArrayList<Note>()
        var t = 0L
        fun put(notes: List<Note>, len: Long) { notes.forEach { out += it.copy(start = it.start + t) }; t += len }
        when (extra) {
            PartKind.INTRO -> { put(r.notes(part), partLen); repeat(mains) { put(r.notes(main), cycle) } }
            else -> { repeat(mains) { put(r.notes(main), cycle) }; put(r.notes(part), partLen) }
        }
        return out to t
    }

    /**
     * Builds the transform the engine plays during a preview: the target drum track's clips are
     * replaced by the previewed loop, phase-aligned so a cycle starts at [anchor] (the bar the
     * transport is in). With no drum track, a temporary one is added. Never saved.
     */
    fun previewOverlay(base: Project, targetTrackId: String?, r: Rhythm, notes: List<Note>, cycle: Long, anchor: Long, hebrew: Boolean): (Project) -> Project {
        val end = maxOf(base.contentEnd(), base.loopEnd, anchor) + cycle * 96
        val first = anchor - ((anchor + cycle - 1) / cycle) * cycle
        val expanded = ArrayList<Note>()
        var t = first
        while (t < end) {
            for (n in notes) { val s = t + n.start; if (s >= 0 && s < end) expanded += n.copy(start = s) }
            t += cycle
        }
        expanded.sortWith(compareBy({ it.start }, { it.pitch }))
        val clips = listOf(Clip("preview", ClipKind.MIDI, 0, end, name = r.en, loopLength = end, notes = expanded))
        val tempTrack: Track? = if (targetTrackId == null) {
            val preset = Presets.byId(r.kit) ?: Presets.defaultDrums
            ProjectFactory.trackFromPreset(base, preset, hebrew, r.name(hebrew))?.copy(id = "preview-track", clips = clips)
        } else null
        return { src ->
            val anySolo = src.tracks.any { it.param(TrackParam.SOLO) > 0.5f }
            fun audible(t: Track) = t.withParam(TrackParam.MUTE, 0f).let { if (anySolo) it.withParam(TrackParam.SOLO, 1f) else it }
            if (tempTrack != null) {
                val slotFree = src.tracks.none { it.slot == tempTrack.slot }
                if (slotFree) src.copy(tracks = src.tracks + audible(tempTrack)) else src
            } else src.copy(tracks = src.tracks.map { tr -> if (tr.id == targetTrackId) audible(tr).copy(clips = clips) else tr })
        }
    }
}
