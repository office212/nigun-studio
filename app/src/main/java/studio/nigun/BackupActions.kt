package studio.nigun

import kotlinx.serialization.KSerializer
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.floatOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import studio.nigun.arranger.ChordMode
import studio.nigun.audio.sampler.UserInstruments
import studio.nigun.data.Prefs
import studio.nigun.data.ProjectBackup
import studio.nigun.data.ProjectIo
import studio.nigun.data.Setlists
import studio.nigun.edit.RecordMode
import studio.nigun.rhythm.MyRhythms
import studio.nigun.rhythm.RhythmLayers
import studio.nigun.ui.instruments.TouchCurve
import studio.nigun.ui.perform.KeySize
import studio.nigun.ui.perform.KeyboardLayout
import studio.nigun.ui.perform.Scene

/*
 * What "Back up all" holds beside the projects, and how an import adds it (kept apart from StudioViewModel.kt;
 * the zip itself is data/ProjectBackup).
 *
 * Collecting reads files and prefs only, so it runs on the save thread. Adding runs on the main thread and goes
 * through the controllers that hold these things in memory: written past them, the next change on the screen would
 * put their old copy over what was just imported.
 */

/** Everything the player made or chose that belongs to no single project. */
internal fun StudioViewModel.backupExtras(): ProjectBackup.Extras {
    val dir = getApplication<android.app.Application>().filesDir
    val files = LinkedHashMap<String, String>()
    var unreadable = 0
    fun list(name: String, text: String?) {
        val entries = jsonList(text ?: return)
        if (entries == null) unreadable++ else if (entries.isNotEmpty()) files[name] = text
    }
    list(ProjectBackup.RHYTHMS, MyRhythms.text(dir))
    list(ProjectBackup.SCENES, prefs.userScenes)
    list(ProjectBackup.TUNINGS, prefs.maqamPresets)
    SettingsFile.write(prefs)?.let { files[ProjectBackup.SETTINGS] = it }
    // every instrument in the lists, and the deleted ones that a scene, a live memory or a rhythm still plays
    val named = readList(files[ProjectBackup.SCENES], Scene.serializer()).read.map { it.presetId } +
        Setlists.load(dir).setlists.flatMap { it.songs }.flatMap { it.memories }.mapNotNull { it?.presetId } +
        readList(files[ProjectBackup.RHYTHMS], MyRhythms.Stored.serializer()).read.map { it.kit }
    return ProjectBackup.Extras(files, UserInstruments.presets().map { it.id } + named, unreadable)
}

/** What an import added beside the projects; [lost] = entries that could not be read or written. */
internal data class AddedFromBackup(val setlists: Int, val rhythms: Int, val scenes: Int, val tunings: Int, val settings: Int, val lost: Int)

/** Adds what a full backup held beside its projects to what is here; replaces nothing. Main thread. */
internal fun StudioViewModel.addFromBackup(b: ProjectBackup.Imported, copySuffix: String): AddedFromBackup {
    var lost = 0
    // one part that fails (a full phone, say) doesn't stop the others
    fun <T> add(from: ReadList<T>, f: (List<T>) -> Int): Int {
        lost += from.bad
        if (from.read.isEmpty()) return 0
        return runCatching { f(from.read) }.getOrElse { lost += from.read.size; 0 }
    }
    // the open song may play an instrument that has only just come (its place in the engine is not the one the song knew)
    if (b.instruments.installed.isNotEmpty()) remapInstruments()
    return AddedFromBackup(
        setlists = add(ReadList(b.setlists.orEmpty(), if (b.setlists == null) 1 else 0)) { live.addSetlists(it, copySuffix) },
        rhythms = add(readList(b.parts[ProjectBackup.RHYTHMS], MyRhythms.Stored.serializer(), MyRhythms::playable)) { MyRhythms.add(getApplication<android.app.Application>().filesDir, it) },
        scenes = add(readList(b.parts[ProjectBackup.SCENES], Scene.serializer())) { perform.addScenes(it) },
        tunings = add(readList(b.parts[ProjectBackup.TUNINGS], MaqamTuningPreset.serializer()) { it.offsets.size == 12 }) { addTuningPresets(it, copySuffix) },
        settings = b.parts[ProjectBackup.SETTINGS]?.let { t -> runCatching { restoreSettings(SettingsFile.read(t)) }.getOrElse { lost++; 0 } } ?: 0,
        lost = lost,
    )
}

/** The message of an import: how many projects, what else came in, what did not. */
internal fun StudioViewModel.importMessage(b: ProjectBackup.Imported, a: AddedFromBackup): String {
    val app = getApplication<android.app.Application>()
    val added = listOf(R.string.live_setlists to a.setlists, R.string.my_rhythms to a.rhythms, R.string.my_scenes to a.scenes,
        R.string.mq_my_tunings to a.tunings, R.string.mi_title to UserInstruments.visible().count { it.uid in b.instruments.installed }).filter { it.second > 0 }
        .map { (name, n) -> app.getString(name) + " ($n)" } + listOfNotNull(app.getString(R.string.more_settings).takeIf { a.settings > 0 })
    val lost = a.lost + b.instruments.failed.size
    return listOfNotNull(
        app.getString(R.string.msg_import_done, b.projects.size.toString()).takeIf { b.projects.isNotEmpty() || added.isEmpty() },
        app.getString(R.string.msg_import_added, added.joinToString()).takeIf { added.isNotEmpty() },
        app.getString(R.string.msg_import_no_room, b.instruments.noRoom.size.toString()).takeIf { b.instruments.noRoom.isNotEmpty() },
        app.getString(R.string.msg_import_missing, b.missing.size.toString()).takeIf { b.missing.isNotEmpty() },
        app.getString(R.string.msg_import_lost, lost.toString()).takeIf { lost > 0 },
    ).joinToString(" · ")
}

// ------------------------------------------------------------------ lists
/** The entries of a JSON list; null when [text] is no such list (a damaged file). */
private fun jsonList(text: String): List<JsonElement>? = runCatching { ProjectIo.json.parseToJsonElement(text).jsonArray }.getOrNull()

private class ReadList<T>(val read: List<T>, val bad: Int)

/** Each entry on its own: one that can't be read (a newer app's) must neither hide the others nor get in and hide the ones here. */
private fun <T> readList(text: String?, type: KSerializer<T>, good: (T) -> Boolean = { true }): ReadList<T> {
    if (text == null) return ReadList(emptyList(), 0)
    val all = jsonList(text) ?: return ReadList(emptyList(), 1)
    val read = all.mapNotNull { e -> runCatching { ProjectIo.json.decodeFromJsonElement(type, e) }.getOrNull()?.takeIf(good) }
    return ReadList(read, all.size - read.size)
}

// ------------------------------------------------------------------ settings
/**
 * The player's settings in a backup, under the keys [Prefs] keeps them with. Only the keys listed here are written or
 * read, and only values they can have. Not listed, because they belong to one phone: the measured latency, the audio
 * buffer, the speaker or headphone sound, live monitoring (it could howl), the permission questions, the app's language
 * (Android keeps it). Nor what the app notes for itself: the last song and screen, recent lists, hints put away, the
 * first-run guide.
 */
internal object SettingsFile {
    private const val FAVOURITES = "styles.fav"
    private const val LAYERS = "rhythm.layers"
    private const val VIEW = "view."

    private val bool = { e: JsonPrimitive -> if (e.isString) null else e.booleanOrNull }
    private fun number(range: ClosedFloatingPointRange<Float>) = { e: JsonPrimitive -> if (e.isString) null else e.floatOrNull?.takeIf { it in range } }
    private fun oneOf(names: List<String>) = { e: JsonPrimitive -> e.content.takeIf { e.isString && it in names } }
    private val view = oneOf(listOf("instrument", "pads"))

    /** key -> its value from JSON with the type Prefs reads, or null when it can't have that value */
    private val rules: Map<String, (JsonPrimitive) -> Any?> = buildMap {
        for (k in listOf("keepRec", "bgPlay", "haptics", "rec.punch", "perform.keysFollow", "perform.chordPad", "perform.glide",
            "band.follows", "listen.on", "listen.auto", "listen.answers", "live.volumeKeys")) put(k, bool)
        put("hapticStrength", number(0f..1f))
        put("rec.quantize", number(0f..1f))
        put("perform.bendRange", number(0.25f..12f))
        put("touch.curve") { e -> if (e.isString) null else e.intOrNull?.takeIf { it in TouchCurve.SOFT..TouchCurve.HARD } }
        put("theme", oneOf(listOf("dark", "light", "system")))
        put("rec.mode", oneOf(RecordMode.entries.map { it.name }))
        put("perform.kbLayout", oneOf(KeyboardLayout.entries.map { it.name }))
        put("perform.keySize", oneOf(KeySize.entries.map { it.name }))
        put(Prefs.CHORD_MODE, oneOf(ChordMode.entries.map { it.name }))
    }
    private fun value(key: String, e: JsonPrimitive): Any? = (rules[key] ?: view.takeIf { key.startsWith(VIEW) })?.invoke(e)

    class Settings(val values: Map<String, Any>, val favourites: Set<String>, val layers: Map<String, Map<String, Boolean>>)

    /** The settings chosen on this phone as JSON; null when there are none. */
    fun write(prefs: Prefs): String? {
        val out = LinkedHashMap<String, JsonElement>()
        for ((key, v) in prefs.stored().toSortedMap()) {
            if (key == Prefs.CHORD_MODE && prefs.chordModeAuto) continue
            val e = when (v) { is Boolean -> JsonPrimitive(v); is Number -> JsonPrimitive(v); is String -> JsonPrimitive(v); else -> null } ?: continue
            if (value(key, e) == v) out[key] = e
        }
        prefs.favoriteStyles.takeIf { it.isNotEmpty() }?.let { s -> out[FAVOURITES] = JsonArray(s.sorted().map { JsonPrimitive(it) }) }
        layers(prefs.rhythmLayers?.let { t -> runCatching { ProjectIo.json.parseToJsonElement(t) }.getOrNull() }).takeIf { it.isNotEmpty() }?.let { m ->
            out[LAYERS] = JsonObject(m.mapValues { (_, l) -> JsonObject(l.mapValues { JsonPrimitive(it.value) }) })
        }
        return if (out.isEmpty()) null else JsonObject(out).toString()
    }

    fun read(text: String): Settings {
        val o = ProjectIo.json.parseToJsonElement(text).jsonObject
        val values = o.mapNotNull { (key, e) -> (e as? JsonPrimitive)?.let { value(key, it) }?.let { key to it } }.toMap()
        val fav = (o[FAVOURITES] as? JsonArray).orEmpty().mapNotNull { (it as? JsonPrimitive)?.takeIf { p -> p.isString }?.content }.toSet()
        return Settings(values, fav, layers(o[LAYERS]))
    }

    /** rhythm id -> ornament layer -> on or off */
    private fun layers(e: JsonElement?): Map<String, Map<String, Boolean>> = (e as? JsonObject).orEmpty().mapValues { (_, l) ->
        (l as? JsonObject).orEmpty().mapNotNull { (id, on) -> (on as? JsonPrimitive)?.let(bool)?.let { id to it } }.toMap()
    }.filterValues { it.isNotEmpty() }
}

/**
 * Puts back the settings that were never set on this phone (what was chosen here stays), adds the favourite styles and
 * the rhythms' ornament switches. Through the setters the screens use, so the change shows at once (on a Settings screen
 * that is open: when it is opened again). Returns how many.
 */
private fun StudioViewModel.restoreSettings(s: SettingsFile.Settings): Int {
    val here = prefs.stored()
    var n = 0
    for ((key, v) in s.values) {
        if (key in here && !(key == Prefs.CHORD_MODE && prefs.chordModeAuto)) continue
        // how to record stays as it is during a take and on the Record screen: the take reads it again when it ends, the
        // screen shows its own copy (importing the file again brings it)
        if (key.startsWith("rec.") && (ui.value.rec != RecState.IDLE || ui.value.screen == Screen.RECORD)) continue
        when (key) {
            "theme" -> setTheme(v as String)
            "touch.curve" -> { prefs.touchCurve = v as Int; TouchCurve.mode = v }
            "perform.kbLayout" -> perform.keyboardLayout = KeyboardLayout.valueOf(v as String)
            "perform.bendRange" -> perform.bendRange = v as Float
            "perform.keySize" -> perform.keySize = KeySize.valueOf(v as String)
            "perform.keysFollow" -> perform.keysFollow = v as Boolean
            "perform.chordPad" -> perform.chordPadShown = v as Boolean
            "perform.glide" -> perform.glide = v as Boolean
            Prefs.CHORD_MODE -> perform.restoreChordMode(ChordMode.valueOf(v as String))
            "band.follows" -> arranger.setFollowEnergy(v as Boolean)
            "listen.on" -> perform.listen.enabled = v as Boolean
            "listen.auto" -> perform.listen.auto = v as Boolean
            "listen.answers" -> perform.listen.answers = v as Boolean
            "live.volumeKeys" -> live.volumeKeysTurn = v as Boolean
            else -> prefs.put(key, v)   // the others are read from the prefs each time they are used
        }
        n++
    }
    val fav = prefs.favoriteStyles
    if (!fav.containsAll(s.favourites)) { prefs.favoriteStyles = fav + s.favourites; n++ }
    if (s.layers.isNotEmpty()) {
        val before = RhythmLayers.state.value
        RhythmLayers.add(s.layers)
        if (RhythmLayers.state.value != before) n++
    }
    return n
}
