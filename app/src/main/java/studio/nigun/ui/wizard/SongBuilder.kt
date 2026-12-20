package studio.nigun.ui.wizard

import studio.nigun.arranger.ArrangerApi
import studio.nigun.arranger.StyleEncoder
import studio.nigun.arranger.StyleLibrary
import studio.nigun.audio.NativeEngine
import studio.nigun.audio.TrackParam
import studio.nigun.instruments.Presets
import studio.nigun.model.Clip
import studio.nigun.model.ClipKind
import studio.nigun.model.Note
import studio.nigun.model.Project
import studio.nigun.model.ProjectFactory
import studio.nigun.model.newId
import studio.nigun.model.scaleMask

/**
 * Builds the guided song as a normal project: the band arranged offline by the same engine code
 * as the Play screen (one track per part), plus a melody track (suggested, or empty to record).
 */
object SongBuilder {
    class Result(val project: Project, val melodyTrackId: String?)

    fun build(plan: SongPlan, name: String, hebrew: Boolean, melodyPresetId: String, suggestMelody: Boolean, now: Long = System.currentTimeMillis()): Result? {
        plan.form?.let { return FormBuilder.build(plan, it, name, hebrew, melodyPresetId, now) }
        val style = StyleLibrary.byId(plan.styleId) ?: return null
        var p = Project(id = newId(), name = name, createdAt = now, modifiedAt = now, tempo = plan.tempo.toFloat(),
            timeSigNum = style.beatsPerBar, timeSigDen = style.beatUnit, keyRoot = plan.root, scale = plan.scale)
        val layout = SongTimeline.build(plan, style, p.scaleMask())
        val ev = NativeEngine.nativeArrangeOffline(StyleEncoder.encode(style), layout.cmds.map { it.tick }.toLongArray(),
            layout.cmds.flatMap { listOf(it.cmd, it.a, it.b) }.toIntArray(), layout.endTick) ?: return null
        // events -> notes per part
        val open = HashMap<Long, Pair<Long, Float>>()   // part<<8|note -> start, velocity
        val notes = HashMap<Int, ArrayList<Note>>()
        var i = 0
        while (i + 4 < ev.size) {
            val tick = ev[i]; val part = ev[i + 1].toInt(); val note = ev[i + 2].toInt(); val on = ev[i + 3] == 1L; val vel = ev[i + 4] / 1000f
            val key = (part.toLong() shl 8) or note.toLong()
            if (on) {
                open.remove(key)?.let { (s, v) -> notes.getOrPut(part) { ArrayList() } += Note(note, s, maxOf(30, tick - s), v) }
                open[key] = tick to vel
            } else open.remove(key)?.let { (s, v) -> notes.getOrPut(part) { ArrayList() } += Note(note, s, maxOf(30, tick - s), v) }
            i += 5
        }
        val songLen = layout.endTick
        for ((idx, part) in style.parts.withIndex()) {
            val ns = notes[idx]?.sortedBy { it.start } ?: continue
            if (ns.isEmpty()) continue
            val preset = Presets.byId(part.presetId) ?: Presets.defaultInstrument
            val (withTrack, t) = ProjectFactory.addTrack(p, preset, hebrew)
            if (t == null) { p = withTrack; continue }
            val clip = Clip(newId(), ClipKind.MIDI, 0, songLen, name = (if (hebrew) part.nameHe else part.nameEn).ifBlank { preset.name(hebrew) }, notes = ns)
            p = withTrack.updateTrack(t.id) { tt ->
                tt.copy(name = (if (hebrew) part.nameHe else part.nameEn).ifBlank { tt.name }, clips = listOf(clip))
                    .withParam(TrackParam.VOLUME_DB, part.volumeDb).withParam(TrackParam.PAN, part.pan)
            }
        }
        // the melody: a suggestion to edit, or an empty track to play into
        val mp = Presets.byId(melodyPresetId) ?: Presets.defaultInstrument
        val (withMelody, mt) = ProjectFactory.addTrack(p, mp, hebrew)
        p = withMelody
        if (mt != null && suggestMelody) {
            val melody = MelodyIdeas.suggest(layout.bars, style.barTicks.toLong(), style.beatsPerBar, plan.scale, plan.root)
                .map { it.copy(start = it.start + layout.bodyStart) }
            p = p.updateTrack(mt.id) { tt -> tt.copy(clips = listOf(Clip(newId(), ClipKind.MIDI, 0, songLen, name = mp.name(hebrew), notes = melody))) }
        }
        p = p.copy(loopEnabled = false, loopEnd = songLen)
        return Result(p, mt?.id)
    }
}
