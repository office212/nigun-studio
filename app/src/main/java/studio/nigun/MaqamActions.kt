package studio.nigun

import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import studio.nigun.model.MaqamInfo
import studio.nigun.model.Mandals
import studio.nigun.model.Maqamat
import studio.nigun.model.Note
import studio.nigun.model.PPQ
import studio.nigun.model.TuningSchool
import studio.nigun.model.baseTuning
import studio.nigun.model.maqam
import studio.nigun.model.phraseNotes
import studio.nigun.model.scaleRun
import studio.nigun.model.withMaqamOffset
import studio.nigun.model.withPitchClassCents

/** A tuning the player saved: their offsets for one maqam in one school ("my Rast", "Abu Ali's Saba"). */
@Serializable
data class MaqamTuningPreset(val name: String, val maqam: String, val school: TuningSchool, val offsets: List<Float>)

/*
 * Maqam actions of the ViewModel (kept apart from StudioViewModel.kt). Every change goes through edit(), so
 * it is undoable and saved, and AudioController.sync() re-commits the tuning to the engine at once: notes
 * struck after the change sound at the new pitch.
 */

fun StudioViewModel.setSchool(s: TuningSchool) = edit { it.copy(school = s) }

/** The player's fine tuning of the degree [semi] semitones above the tonic, in cents (added to the school's value). */
fun StudioViewModel.setDegreeOffset(semi: Int, cents: Float) = edit { it.withMaqamOffset(semi, cents) }

fun StudioViewModel.resetMaqamOffsets() = edit { p -> p.maqam?.let { p.copy(maqamOffsets = p.maqamOffsets - it.id) } ?: p }

/** Qanun mandal: set pitch class [pc] to [cents] from equal temperament, while playing. */
fun StudioViewModel.setMandal(pc: Int, cents: Float) = edit { it.withPitchClassCents(pc, cents) }

/** Flips the mandal of pitch class [pc] one stop up (dir > 0) or down; returns the new cents. */
fun StudioViewModel.stepMandal(pc: Int, dir: Int): Float? {
    val p = project.value ?: return null
    val home = p.baseTuning()[Math.floorMod(pc, 12)]
    val cur = p.tuning()[Math.floorMod(pc, 12)]
    val next = Mandals.step(p.school, home, cur, dir)
    if (next != cur) setMandal(pc, next)
    return next
}

/** Switches the project to [target] (a modulation chip), on [root]; keeps the school and the player's tunings. */
fun StudioViewModel.switchMaqam(target: MaqamInfo, root: Int) { edit { it.copy(customCents = null) }; setKey(root, target.scale) }

fun StudioViewModel.tuningPresets(): List<MaqamTuningPreset> = runCatching {
    studio.nigun.data.ProjectIo.json.decodeFromString(ListSerializer(MaqamTuningPreset.serializer()), prefs.maqamPresets ?: "[]")
}.getOrDefault(emptyList())

/** Saves the current maqam's offsets under [name] (replacing one with the same name and maqam). */
fun StudioViewModel.saveTuningPreset(name: String): MaqamTuningPreset? {
    val p = project.value ?: return null
    val m = p.maqam ?: return null
    val preset = MaqamTuningPreset(name.trim().ifEmpty { m.nameEn }, m.id, p.school, p.maqamOffsets[m.id] ?: List(12) { 0f })
    val list = tuningPresets().filterNot { it.name == preset.name && it.maqam == preset.maqam } + preset
    prefs.maqamPresets = studio.nigun.data.ProjectIo.json.encodeToString(ListSerializer(MaqamTuningPreset.serializer()), list)
    return preset
}

/**
 * Adds the tunings of a backup; never replaces one. The same tuning is not added twice; another one that has the name and
 * maqam of a tuning here gets [copySuffix]. Returns how many.
 */
fun StudioViewModel.addTuningPresets(incoming: List<MaqamTuningPreset>, copySuffix: String): Int {
    val list = tuningPresets().toMutableList()
    var added = 0
    for (p in incoming) {
        val q = generateSequence(p) { it.copy(name = it.name + copySuffix) }
            .first { c -> list.none { it.name == c.name && it.maqam == c.maqam && it != c } }
        if (q !in list) { list += q; added++ }
    }
    if (added > 0) prefs.maqamPresets = studio.nigun.data.ProjectIo.json.encodeToString(ListSerializer(MaqamTuningPreset.serializer()), list)
    return added
}

fun StudioViewModel.deleteTuningPreset(preset: MaqamTuningPreset) {
    val list = tuningPresets().filterNot { it == preset }
    prefs.maqamPresets = studio.nigun.data.ProjectIo.json.encodeToString(ListSerializer(MaqamTuningPreset.serializer()), list)
}

/** Applies a saved tuning: its school and offsets (switching to its maqam if the project is in another). */
fun StudioViewModel.applyTuningPreset(preset: MaqamTuningPreset) {
    val m = Maqamat.byId(preset.maqam) ?: return
    edit { p ->
        val q = if (p.scale != m.scale) p.copy(scale = m.scale, keyRoot = m.tonic, customCents = null) else p.copy(customCents = null)
        q.copy(school = preset.school, maqamOffsets = q.maqamOffsets + (m.id to preset.offsets))
    }
}

/** Where [m] is heard: on the project's key if the project is in it, else on its traditional tonic. */
private fun StudioViewModel.rootFor(m: MaqamInfo): Int = project.value?.let { if (it.scale == m.scale) it.keyRoot else null } ?: m.tonic

/** For a maqam the song is not in: preview it in its own tuning (school and the player's offsets kept), without changing the song. */
private fun previewIn(m: MaqamInfo, root: Int): (studio.nigun.model.Project) -> studio.nigun.model.Project =
    { p -> if (p.scale == m.scale && p.keyRoot == root) p else p.copy(scale = m.scale, keyRoot = root, customCents = null) }

/** Plays [m]'s scale up (ascending form) and down (descending form), once (default: the project's maqam). */
fun StudioViewModel.previewMaqamScale(m: MaqamInfo? = project.value?.maqam) {
    m ?: return
    val root = rootFor(m)
    val step = PPQ / 2L
    previewNotes(Maqamat.scaleRun(m, root, 60).mapIndexed { i, n -> Note(n, i * step, step - 40, 0.8f) }, loop = false, transform = previewIn(m, root))
}

/** Plays characteristic phrase [index] of [m], once. */
fun StudioViewModel.previewMaqamPhrase(index: Int, m: MaqamInfo? = project.value?.maqam) {
    m ?: return
    val ph = m.phrases.getOrNull(index) ?: return
    val root = rootFor(m)
    var t = 0L
    val notes = Maqamat.phraseNotes(m, root, ph, 60).map { (n, beats) ->
        val len = (beats * PPQ).toLong(); Note(n, t, len - 30, 0.8f).also { t += len }
    }
    previewNotes(notes, loop = false, transform = previewIn(m, root))
}
