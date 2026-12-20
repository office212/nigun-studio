package studio.nigun.ui.perform

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import studio.nigun.StudioViewModel
import studio.nigun.arranger.StyleLibrary
import studio.nigun.instruments.Presets

object PerformSlots {
    /** engine slot the Play screen's melody instrument plays on (not a project track) */
    const val LIVE_SLOT = studio.nigun.arranger.ArrangerApi.LIVE_SLOT
}

/**
 * Glue between the Play screen and the band: remembers the melody instrument and the style,
 * starts the audio, and turns a take on the Play screen into tracks of the project.
 */
class PerformController(private val vm: StudioViewModel) {
    var melodyPresetId by mutableStateOf(vm.prefs.performPreset ?: "piano.grand")
        private set

    /** where the Play screen's keyboard is on the 88 keys (kept while you visit other screens) */
    val window = KeyWindow(firstNote = 36)
    val windowForTests: KeyWindow? get() = window
    fun revealForTests(note: Int) = window.reveal(note)

    fun ensureReady() {
        if (!vm.audio.isRunning) vm.audio.start()
        val a = vm.arranger
        if (a.ui.value.styleId.isEmpty()) {
            val id = vm.prefs.performStyle ?: StyleLibrary.defaultId
            (StyleLibrary.byId(id) ?: StyleLibrary.all.firstOrNull())?.let { a.selectStyle(it.id) }
        }
        applyMelody()
    }

    fun setMelodyPreset(id: String) {
        val pr = Presets.byId(id) ?: return
        // its recordings first, before the first note (cheap when they are loaded)
        pr.params[studio.nigun.audio.TrackParam.SMP_SET]?.toInt()?.takeIf { it > 0 }?.let { runCatching { vm.audio.preload(listOf(it)) } }
        melodyPresetId = id
        vm.prefs.performPreset = id
        vm.prefs.recentPresets = listOf(id) + vm.prefs.recentPresets
        sceneId = null
        applyMelody()
    }

    private fun applyMelody() { vm.arranger.setMelodyPreset(melodyPresetId) }

    /** Start plays the open song (a demo or your own) instead of a band; the whole keyboard is melody. */
    var songMode by mutableStateOf(false)
        private set
    private var modeBeforeSong: studio.nigun.arranger.ChordMode? = null

    fun useSong() {
        vm.arranger.stop(false)
        songMode = true
        modeBeforeSong = vm.arranger.ui.value.chordMode
        vm.arranger.setChordMode(studio.nigun.arranger.ChordMode.OFF)
    }

    fun selectStyle(id: String) {
        val s = StyleLibrary.byId(id) ?: return
        if (songMode) { if (vm.playing) vm.stop(); songMode = false; modeBeforeSong?.let { vm.arranger.setChordMode(it) } }
        vm.prefs.performStyle = id
        vm.arranger.selectStyle(id)
        setTempo(s.tempo)
        sceneId = null
    }

    /** right-hand notes played since launch (the first-run guide watches it) */
    var melodyNotes by androidx.compose.runtime.mutableIntStateOf(0)
        private set
    /** takes finished on the Play screen since launch */
    var takesDone by androidx.compose.runtime.mutableIntStateOf(0)
        private set

    fun keyDown(note: Int, velocity: Float) {
        val a = vm.arranger.ui.value
        if (note >= a.split || a.chordMode == studio.nigun.arranger.ChordMode.OFF) melodyNotes++
        vm.arranger.keyDown(note, velocity)
    }
    fun keyUp(note: Int) = vm.arranger.keyUp(note)

    fun setTempo(bpm: Int) {
        val b = bpm.coerceIn(30, 300)
        vm.setTempo(b.toFloat())
        vm.arranger.setTempo(b)
    }

    fun start(intro: Boolean) {
        ensureReady()
        if (songMode) { vm.seek(0); vm.play() } else vm.arranger.start(intro)
    }
    fun stop(ending: Boolean) { if (songMode) vm.stop() else vm.arranger.stop(ending) }

    // ------------------------------------------------------------------ scenes
    /** the scene last loaded (null after you change the instrument or style by hand) */
    var sceneId by mutableStateOf(vm.prefs.performScene)
        private set
    var userScenes by mutableStateOf(Scenes.decode(vm.prefs.userScenes))
        private set
    val scenes: List<Scene> get() = Scenes.builtIn + userScenes
    /** The halls (reverb spaces of the mix chain): scene key -> space. */
    val spaceKeys: Map<String, studio.nigun.audio.ReverbSpace> = mapOf(
        "room" to studio.nigun.audio.ReverbSpace.ROOM, "hall" to studio.nigun.audio.ReverbSpace.SMALL_HALL,
        "wedding" to studio.nigun.audio.ReverbSpace.WEDDING_HALL, "sanctuary" to studio.nigun.audio.ReverbSpace.SYNAGOGUE,
        "plate" to studio.nigun.audio.ReverbSpace.PLATE, "classic" to studio.nigun.audio.ReverbSpace.CLASSIC)
    /** how a hall is applied: the project's reverb space (MasterParam.BUS_A_TYPE) */
    var applySpace: (String) -> Unit = { key -> spaceKeys[key]?.let { vm.setMaster(studio.nigun.audio.MasterParam.BUS_A_TYPE, it.id.toFloat()) } }
    /** the halls offered in the drawer: key -> name (string resource) */
    val spaces: List<Pair<String, Int>> get() = spaceKeys.map { (k, sp) -> k to sp.labelRes }
    /** the hall chosen now (follows the project) */
    val space: String? get() {
        val v = vm.project.value?.master(studio.nigun.audio.MasterParam.BUS_A_TYPE) ?: return null
        val sp = studio.nigun.audio.ReverbSpace.of(v)
        return spaceKeys.entries.firstOrNull { it.value == sp }?.key
    }
    fun chooseSpace(key: String) { applySpace(key) }

    /** One tap: instrument, style, tempo, maqam, balance, hall; band scenes start playing. */
    fun applyScene(sc: Scene) {
        ensureReady()
        val a = vm.arranger
        if (a.ui.value.running != 0) a.stop(false)
        if (songMode) { if (vm.playing) vm.stop(); songMode = false }
        setMelodyPreset(sc.presetId)
        val scale = runCatching { studio.nigun.model.ScaleType.valueOf(sc.scale) }.getOrDefault(studio.nigun.model.ScaleType.MAJOR)
        vm.setKey(sc.root, scale)
        runCatching { studio.nigun.arranger.ChordMode.valueOf(sc.chordMode) }.getOrNull()?.let { a.setChordMode(it) }
        sc.styleId?.let { id -> StyleLibrary.byId(id)?.let { vm.prefs.performStyle = id; a.selectStyle(id) } }
        setTempo(sc.tempo)
        a.setVolumes(sc.bandDb, sc.drumsDb, sc.melodyDb)
        sc.space?.let { chooseSpace(it) }
        sceneId = sc.id; vm.prefs.performScene = sc.id
        if (sc.start && sc.styleId != null) a.start(intro = false)
    }

    /** Saves what is set now (instrument, style, tempo, maqam, balance) as one of your scenes. */
    fun saveScene(name: String): Scene {
        val a = vm.arranger.ui.value
        val p = vm.project.value
        val sc = Scene("user." + System.currentTimeMillis().toString(36), name, name, melodyPresetId,
            a.styleId.ifEmpty { null }, a.tempo.takeIf { it > 0 } ?: (p?.tempo?.toInt() ?: 100), (p?.scale ?: studio.nigun.model.ScaleType.MAJOR).name,
            p?.keyRoot ?: 0, a.chordMode.name, a.bandVolumeDb, a.drumsVolumeDb, a.melodyVolumeDb, space, start = a.styleId.isNotEmpty(), user = true)
        userScenes = userScenes + sc
        vm.prefs.userScenes = Scenes.encode(userScenes)
        sceneId = sc.id; vm.prefs.performScene = sc.id
        return sc
    }

    fun deleteScene(id: String) {
        userScenes = userScenes.filter { it.id != id }
        vm.prefs.userScenes = Scenes.encode(userScenes)
        if (sceneId == id) { sceneId = null; vm.prefs.performScene = null }
    }

    fun toggleRecord() {
        val wasRecording = vm.ui.value.rec != studio.nigun.RecState.IDLE
        vm.toggleRecord(fromPlayScreen = true)
        if (wasRecording) takesDone++
    }
}

