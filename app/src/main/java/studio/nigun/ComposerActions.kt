package studio.nigun

import studio.nigun.composer.Continuation
import studio.nigun.composer.FormPiece
import studio.nigun.composer.Tradition
import studio.nigun.composer.TraditionSpec
import studio.nigun.instruments.Presets
import studio.nigun.model.Clip
import studio.nigun.model.ClipKind
import studio.nigun.model.ProjectFactory
import studio.nigun.model.newId

/*
 * Composer actions of the ViewModel (round 6), kept apart from StudioViewModel.kt: the tradition forms
 * as a new project, and "continue my phrase" as a new track in the open one (one undoable edit).
 */

/**
 * Writes [spec] (form, maqam, seed...) as a NEW project (the open song is saved and left untouched),
 * opens it in the studio (the arrange screen) and returns the piece, or null if the band's style is missing.
 */
fun StudioViewModel.buildTradition(spec: TraditionSpec): FormPiece? {
    val h = ui.value.hebrew
    val pc = Tradition.piece(spec)
    val app = getApplication<android.app.Application>()
    val name = app.getString(R.string.trad_song_name, if (h) spec.form.he else spec.form.en, spec.seed.toString())
    val r = studio.nigun.ui.wizard.FormBuilder.buildPiece(pc, name, h, Tradition.melodyPreset(spec.form), System.currentTimeMillis(), spec.band) ?: return null
    repo.save(r.project); refreshProjects(); openProject(r.project.id)
    r.melodyTrackId?.let { id -> selectTrack(id) }
    seek(0)
    navigate(Screen.ARRANGE)
    return pc
}

/**
 * Inserts [s] (a continuation of a phrase in clip [clipId] of track [trackId]) as a new track with the
 * same instrument, in a clip that starts on the bar where the continuation starts. Returns the new track id.
 */
fun StudioViewModel.insertContinuation(trackId: String, clipId: String, s: Continuation.Suggestion): String? {
    val p = project.value ?: return null
    val src = p.track(trackId) ?: return null
    val clip = src.clips.firstOrNull { it.id == clipId } ?: return null
    if (s.notes.isEmpty()) return null
    val bar = p.barTicks
    val at = s.start / bar * bar                      // the clip starts on that bar line
    val end = s.notes.maxOf { it.end }
    val len = ((end - at + bar - 1) / bar) * bar
    val preset = src.presetId?.let { Presets.byId(it) } ?: Presets.defaultInstrument
    val h = ui.value.hebrew
    val app = getApplication<android.app.Application>()
    var newId: String? = null
    edit { cur ->
        val (withTrack, t) = ProjectFactory.addTrack(cur, preset, h)
        if (t == null) return@edit cur
        newId = t.id
        val name = app.getString(R.string.cont_clip_name, s.seed.toString())
        val c = Clip(newId(), ClipKind.MIDI, clip.start + at, len, name = name, notes = s.notes.map { it.copy(start = it.start - at) })
        withTrack.updateTrack(t.id) { tt -> tt.copy(name = name, params = src.params, clips = listOf(c)) }
    }
    return newId
}
