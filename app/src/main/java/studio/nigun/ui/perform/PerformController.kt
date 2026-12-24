package studio.nigun.ui.perform

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import studio.nigun.StudioViewModel
import studio.nigun.arranger.StyleLibrary
import studio.nigun.instruments.Presets
import studio.nigun.model.QuarterTones
import studio.nigun.model.quarterKey
import studio.nigun.model.quarterToneCents
import studio.nigun.model.quarterToneOffsets
import studio.nigun.model.quarterToneStates
import studio.nigun.model.scaleMask
import studio.nigun.model.withPitchClassAbsolute
import studio.nigun.model.withQuarterToneOffsets
import studio.nigun.model.withoutQuarterTones

object PerformSlots {
    /** engine slot the Play screen's melody instrument plays on (not a project track) */
    const val LIVE_SLOT = studio.nigun.arranger.ArrangerApi.LIVE_SLOT
}

/**
 * Glue between the Play screen and the band: remembers the melody instrument and the style,
 * starts the audio, and turns a take on the Play screen into tracks of the project.
 */
class PerformController(private val vm: StudioViewModel) {
    init {
        (vm.arranger as? studio.nigun.arranger.ArrangerControllerImpl)?.onModulated = { landed() }
    }

    var melodyPresetId by mutableStateOf(vm.prefs.performPreset ?: "piano.grand")
        private set

    /** where the Play screen's keyboard is on the 88 keys (kept while you visit other screens) */
    private var keySizeState by mutableStateOf(runCatching { KeySize.valueOf(vm.prefs.keySize) }.getOrDefault(KeySize.COMFORT))
    // three octaves start at C2 as in round 5 (chord zone and melody together); big keys around the melody's
    // range (about G3..F5 once laid out: the window keeps its centre when its width is set)
    val window = KeyWindow(firstNote = if (keySizeState == KeySize.COMFORT) 50 else 36).also { it.follow = vm.prefs.keysFollow }
    /** Round 6: wide keys (the default) or three octaves. Kept across restarts. */
    var keySize: KeySize
        get() = keySizeState
        set(v) { keySizeState = v; vm.prefs.keySize = v.name }
    /** The keyboard follows the hand (More, "Keys"). Kept across restarts. */
    var keysFollow: Boolean
        get() = window.follow
        set(v) { window.follow = v; vm.prefs.keysFollow = v }
    private var glideState by mutableStateOf(vm.prefs.glide)
    /** Sliding along the keys glides (portamento) on the instruments that play one note at a time. Kept across restarts. */
    var glide: Boolean
        get() = glideState
        set(v) { glideState = v; vm.prefs.glide = v; applyGlide() }
    /** The melody instrument plays one note at a time (violin, ney, clarinet, voice, leads): it can glide and play legato. */
    val melodyGlides: Boolean get() = (Presets.byId(melodyPresetId)?.params?.get(studio.nigun.audio.TrackParam.MONO) ?: 0f) > 0.5f
    /** Glide in effect now: switched on and the instrument can glide. */
    val glideActive: Boolean get() = glide && melodyGlides
    /** Glide off (or an instrument that cannot glide): the engine goes back to the preset's own legato. */
    fun applyGlide() { if (!glideActive) vm.audio.slide(PerformSlots.LIVE_SLOT, 0f) }
    private var kbLayout by mutableStateOf(runCatching { KeyboardLayout.valueOf(vm.prefs.keyboardLayout) }.getOrDefault(KeyboardLayout.PIANO))
    /** What the melody keyboard shows (PlayParts.kt): the piano, the maqam's notes, or all 24 quarter tones. Kept across restarts. */
    var keyboardLayout: KeyboardLayout
        get() = kbLayout
        set(v) { kbLayout = v; vm.prefs.keyboardLayout = v.name }
    private var bendRangeState by mutableStateOf(vm.prefs.bendRange.coerceIn(0.25f, 12f))
    /** Semitones the bend wheel reaches at full throw (0.5 = a quarter tone: the wheel's end is the quarter tone). Kept across restarts. */
    var bendRange: Float
        get() = bendRangeState
        set(v) { bendRangeState = v.coerceIn(0.25f, 12f); vm.prefs.bendRange = bendRangeState }
    /** The bend the wheel sends for a throw of [wheel] (-1..1). */
    fun bendSemis(wheel: Float): Float = wheel.coerceIn(-1f, 1f) * bendRange
    /** Round 5: the chord buttons are shown (the default way to steer the band); hidden for full-keyboard playing. */
    private var chordPadState by mutableStateOf(vm.prefs.chordPadShown)
    /** Kept across restarts (a player who plays full keyboard does not hide the buttons again on every start). */
    var chordPadShown: Boolean
        get() = chordPadState
        set(v) { chordPadState = v; vm.prefs.chordPadShown = v }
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
        // startup milestone (Settings): the Play screen instrument's own sound is ready (a recording mapped)
        if (studio.nigun.StartupTrace.melodyReadyMs < 0)
            vm.audio.watchStartupPack(Presets.byId(melodyPresetId)?.params?.get(studio.nigun.audio.TrackParam.SMP_SET)?.toInt() ?: 0)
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

    private fun applyMelody() { vm.arranger.setMelodyPreset(melodyPresetId); applyGlide() }

    /** Start plays the open song (a demo or your own) instead of a band; the whole keyboard is melody. */
    var songMode by mutableStateOf(false)
        private set
    private var modeBeforeSong: studio.nigun.arranger.ChordMode? = null

    fun useSong() {
        vm.arranger.stop(false)
        songMode = true
        modeBeforeSong = vm.arranger.ui.value.chordMode
        vm.arranger.setChordMode(studio.nigun.arranger.ChordMode.OFF, remember = false)
    }

    /**
     * The chord mode of a backup. Song mode and a band that plays (a free taqsim, a scene, a live memory) keep the one
     * they set for now, the keys don't change under the player's hands: the restored one is saved, and comes when song
     * mode ends, with the next scene that names none or at the next start.
     */
    fun restoreChordMode(m: studio.nigun.arranger.ChordMode) {
        val now = vm.arranger.ui.value
        vm.arranger.setChordMode(m)
        if (songMode) modeBeforeSong = m
        if (songMode || now.running != 0) vm.arranger.setChordMode(now.chordMode, remember = false)
    }

    fun selectStyle(id: String) {
        val s = StyleLibrary.byId(id) ?: return
        endTaqsim()
        if (songMode) { if (vm.playing) vm.stop(); songMode = false; modeBeforeSong?.let { vm.arranger.setChordMode(it, remember = false) } }
        vm.prefs.performStyle = id
        vm.arranger.selectStyle(id)
        setTempo(s.tempo)
        sceneId = null
        maqamTonic()
    }

    /** A maqam band (no chord following) with the whole keyboard as melody needs no left hand: it sits on the maqam's tonic. */
    private fun maqamTonic() {
        val st = impl()?.style ?: return
        val p = vm.project.value ?: return
        if (!st.chordFollow && vm.arranger.ui.value.chordMode == studio.nigun.arranger.ChordMode.OFF)
            impl()?.setBandChord(studio.nigun.arranger.Chord(p.keyRoot, studio.nigun.arranger.ChordType.ROOT))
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
        taqsim?.let { f -> f.noteOn(note, clock())?.let { c -> impl()?.setBandChord(c) } }
        if (note >= a.split || a.chordMode == studio.nigun.arranger.ChordMode.OFF) listen.noteOn(note, velocity)
        vm.arranger.keyDown(note, velocity)
    }
    fun keyUp(note: Int) { listen.noteOff(note); vm.arranger.keyUp(note) }

    /**
     * A note of the melody keyboards that have no chord zone (maqam and 24-tone layouts): always the melody
     * instrument, whatever the split; the free taqsim follows it as it follows the piano.
     */
    fun melodyKeyDown(note: Int, velocity: Float) {
        melodyNotes++
        taqsim?.let { f -> f.noteOn(note, clock())?.let { c -> impl()?.setBandChord(c) } }
        listen.noteOn(note, velocity)
        vm.noteOnSlot(PerformSlots.LIVE_SLOT, note, velocity)
    }
    fun melodyKeyUp(note: Int) { listen.noteOff(note); vm.noteOffSlot(PerformSlots.LIVE_SLOT, note) }

    // ------------------------------------------------------------------ the accompanist that listens (round 6)
    /** Listens to the melody while no band plays, suggests or starts the band, answers a taqsim (Accompanist.kt). */
    val listen = Accompanist(this, vm)
    /** every frame while listening or in a free taqsim (the Play screen; tests call it themselves) */
    fun listenTick() = listen.tick(clock())

    // ------------------------------------------------------------------ quarter tones in the hands
    /**
     * Retunes pitch class [pc] to [cents] while playing: the engine takes it at once (before the next note),
     * the project keeps it (undoable, saved, recorded and exported with the song's tuning).
     */
    fun retune(pc: Int, cents: Float) {
        vm.audio.liveTune(pc, cents)
        vm.edit { it.withPitchClassAbsolute(pc, cents) }
    }

    /** A quarter-tone button: pitch class [pc] half-flat (-1), natural (0) or half-sharp (+1). */
    fun setQuarterTone(pc: Int, state: Int) {
        val p = vm.project.value ?: return
        retune(pc, p.quarterToneCents(pc, state))
    }

    /** One tap on a quarter-tone button: natural -> half-flat -> half-sharp -> natural. */
    fun cycleQuarterTone(pc: Int) {
        val p = vm.project.value ?: return
        setQuarterTone(pc, QuarterTones.next(p.quarterToneStates()[Math.floorMod(pc, 12)]))
    }

    /** The buttons back to the scale's (maqam's) own pattern. */
    fun resetQuarterTones() {
        val p = vm.project.value ?: return
        val next = p.withoutQuarterTones()
        val t = next.tuning(); val was = p.tuning()
        for (k in 0 until 12) if (t[k] != was[k]) vm.audio.liveTune(k, t[k])
        vm.edit { next }
    }

    /**
     * The 24-tone keyboard: the MIDI note that plays quarter-tone step [q] (note x 2, +1 for the quarter tone
     * above), retuning its pitch class first when the project's tuning does not already give it.
     */
    fun quarterStepNote(q: Int): Int {
        val p = vm.project.value ?: return Math.floorDiv(q, 2)
        val k = p.quarterKey(q)
        if (k.retune) retune(k.note, k.cents)
        return k.note
    }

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
        endTaqsim()
        val a = vm.arranger
        if (a.ui.value.running != 0) a.stop(false)
        if (songMode) { if (vm.playing) vm.stop(); songMode = false }
        setMelodyPreset(sc.presetId)
        val scale = runCatching { studio.nigun.model.ScaleType.valueOf(sc.scale) }.getOrDefault(studio.nigun.model.ScaleType.MAJOR)
        vm.setKey(sc.root, scale)
        // the scene's own quarter tones (null: the scale's, with what you set for it before)
        sc.quarterTones?.let { o -> vm.edit { it.withQuarterToneOffsets(o) } }
        // a scene that names a chord mode sets it for now; the others go back to the player's own choice
        (runCatching { studio.nigun.arranger.ChordMode.valueOf(sc.chordMode) }.getOrNull()
            ?: studio.nigun.arranger.ArrangerControllerImpl.initialChordMode(vm.prefs)).let { a.setChordMode(it, remember = false) }
        sc.styleId?.let { id -> StyleLibrary.byId(id)?.let { vm.prefs.performStyle = id; a.selectStyle(id) } }
        setTempo(sc.tempo)
        a.setVolumes(sc.bandDb, sc.drumsDb, sc.melodyDb)
        sc.space?.let { chooseSpace(it) }
        sceneId = sc.id; vm.prefs.performScene = sc.id
        maqamTonic()
        if (sc.start && sc.styleId != null) {
            if (StyleLibrary.byId(sc.styleId)?.tags?.contains("taqsim") == true) startTaqsim() else a.start(intro = false)
        }
    }

    // ------------------------------------------------------------------ free taqsim
    private fun impl() = vm.arranger as? studio.nigun.arranger.ArrangerControllerImpl
    /** the clock the taqsim follower weighs dwell times with (tests set their own) */
    var clock: () -> Long = { System.currentTimeMillis() }
    /** the follower while a free taqsim plays (the drone follows your notes), else null */
    var taqsim by mutableStateOf<studio.nigun.arranger.TaqsimFollower?>(null)
        private set

    /**
     * Free taqsim: the band in free time (no clock, no drums), a drone of tonic and ghammaz that
     * follows you: it moves to the ghammaz while you dwell on the upper jins and comes home on a
     * long tonic. The whole keyboard plays your instrument. Uses the taqsim band of the project's
     * maqam ("taqsim.<maqam>").
     */
    fun startTaqsim() {
        ensureReady()
        val p = vm.project.value ?: return
        val info = studio.nigun.arranger.TakhtMaqam.forScale(p.scale) ?: studio.nigun.arranger.TakhtMaqam.byId("bayati") ?: return
        val a = vm.arranger
        if (a.ui.value.running != 0) a.stop(false)
        val id = "taqsim." + info.id
        StyleLibrary.byId(id)?.let { a.selectStyle(it.id); vm.prefs.performStyle = it.id }
        a.setChordMode(studio.nigun.arranger.ChordMode.OFF, remember = false)
        val f = studio.nigun.arranger.TaqsimFollower(info, p.keyRoot)
        taqsim = f
        impl()?.setBandChord(f.chord())
        a.start(intro = false)
    }

    /** Back to a clocked band (any style or scene choice ends the taqsim). */
    fun endTaqsim() { taqsim = null; listen.cutAnswer() }

    // ------------------------------------------------------------------ modulation while playing
    /** where the band was when the first modulation of this run started (the "return" suggestion) */
    private var homeMaqam: Pair<String, Int>? = null
    private var pending: Triple<Int, studio.nigun.model.ScaleType, String?>? = null
    /** the maqam the band is heading to (null when none is waiting for its bar line) */
    var modulatingTo by mutableStateOf<String?>(null)
        private set

    /** The maqam the project is in now (the library's entry or the built-in one). */
    fun currentMaqam(): studio.nigun.model.MaqamInfo? = studio.nigun.arranger.TakhtMaqam.forScale(vm.project.value?.scale)

    /**
     * The modulations to offer from the current maqam: its usual modulations (MaqamInfo.modulations,
     * most common first), then the return to where you started if you have moved away.
     */
    fun modulationSuggestions(): List<studio.nigun.model.MaqamInfo> {
        val cur = currentMaqam() ?: return studio.nigun.arranger.TakhtMaqam.all.take(6)
        val list = studio.nigun.arranger.TakhtMaqam.modulations(cur).toMutableList()
        homeMaqam?.let { (id, _) -> studio.nigun.arranger.TakhtMaqam.byId(id)?.let { h -> if (h.id != cur.id) { list.removeAll { it.id == h.id }; list.add(0, h) } } }
        return list
    }

    /** The return target (the maqam the band was in before modulating), if any. */
    fun homeMaqamId(): String? = homeMaqam?.first?.takeIf { it != currentMaqam()?.id }

    /**
     * Modulates to [maqamId] without stopping the band: the band takes the new maqam, its tuning and
     * (for maqam bands) its tonic on its next bar line; the project's key and maqam follow when it
     * lands. Maqam bands (takht, taqsim, dabke) are rebuilt for the new maqam so the bass and drone
     * sit on its own tonic and ghammaz. Returns false when the maqam is unknown.
     */
    fun modulate(maqamId: String, atRoot: Int? = null): Boolean {
        val target = studio.nigun.arranger.TakhtMaqam.byId(maqamId) ?: return false
        val p = vm.project.value ?: return false
        val cur = currentMaqam()
        // [atRoot]: the tonic the listener heard; else the conventional place (or home)
        val root = atRoot?.let { Math.floorMod(it, 12) } ?: if (homeMaqam != null && homeMaqam!!.first == target.id) homeMaqam!!.second
            else studio.nigun.arranger.TakhtMaqam.modulationRoot(cur, p.keyRoot, target)
        if (homeMaqam == null && cur != null) homeMaqam = cur.id to p.keyRoot
        val next = p.copy(keyRoot = root, scale = target.scale, customCents = null)
        val impl = impl() ?: run { vm.edit { next }; return true }
        val style = impl.style
        val maqamBand = style != null && !style.chordFollow
        pending = Triple(root, target.scale, target.id)
        modulatingTo = target.id
        impl.modulate(root, next.scaleMask(), next.tuning(), if (maqamBand) studio.nigun.arranger.Chord(root, studio.nigun.arranger.ChordType.ROOT) else null, target)
        // the engine reports the landing (at the bar line, or at once when the band is not clocked);
        // without an audio stream nothing would ever land: follow at once
        if (!vm.audio.isRunning) landed()
        return true
    }

    /** The maqamat offered first in the maqam sheet (the common ones of the repertoire; Farahfaza, Nahawand on G, beside Nahawand), in this order. */
    val commonMaqamIds = listOf("rast", "bayati", "hijaz", "kurd", "nahawand", "farahfaza", "saba", "sikah", "huzam", "ajam")

    /**
     * The maqam sheet's choice, from any style, keeping the melody instrument: with the band playing, the usual
     * modulation (bridge notes, the new maqam on the next bar line, no silence); with the band stopped, at once
     * (the keys are retuned and marked before the next note). [root]: the tonic (null = where the maqam
     * conventionally sits, or relative to the current maqam).
     */
    fun chooseMaqam(maqamId: String, root: Int? = null): Boolean {
        val target = studio.nigun.arranger.TakhtMaqam.byId(maqamId) ?: return false
        if (vm.arranger.ui.value.running != 0) return modulate(maqamId, root)
        val p = vm.project.value ?: return false
        val cur = currentMaqam()
        val r = root?.let { Math.floorMod(it, 12) } ?: if (homeMaqam != null && homeMaqam!!.first == target.id) homeMaqam!!.second
            else studio.nigun.arranger.TakhtMaqam.modulationRoot(cur, p.keyRoot, target)
        // as a modulation does: remember where you came from, so "back to ..." is the first choice next time
        if (homeMaqam == null && cur != null && cur.id != target.id) homeMaqam = cur.id to p.keyRoot
        pending = Triple(r, target.scale, target.id)
        landed()
        return true
    }

    /** Leaves the maqam for a plain scale (major, minor...) on [root]: on the next bar line while the band plays, else at once. */
    fun chooseScale(scale: studio.nigun.model.ScaleType, root: Int? = null) {
        val p = vm.project.value ?: return
        val r = Math.floorMod(root ?: p.keyRoot, 12)
        val next = p.copy(keyRoot = r, scale = scale, customCents = null)
        val impl = impl()
        pending = Triple(r, scale, null)
        if (impl != null && vm.arranger.ui.value.running != 0 && vm.audio.isRunning) {
            modulatingTo = scale.name
            impl.modulate(r, next.scaleMask(), next.tuning(), null, null)
        } else landed()
    }

    /** A new tonic for what is chosen now (the maqam sheet's tonic row). */
    fun chooseTonic(root: Int) {
        val p = vm.project.value ?: return
        val m = currentMaqam()
        if (m != null) chooseMaqam(m.id, root) else chooseScale(p.scale, root)
    }

    /** The band landed the modulation: the project follows (key, maqam, tuning), maqam bands are rebuilt for it. */
    private fun landed() {
        val (root, scale, id) = pending ?: return
        pending = null
        modulatingTo = null
        vm.edit { it.copy(keyRoot = root, scale = scale, customCents = null) }
        // the chord track marks where the band moved into the maqam (and the centre it took with it)
        val maqamBand = impl()?.style?.chordFollow == false
        vm.recordBandChord(if (maqamBand) studio.nigun.arranger.Chord(root, studio.nigun.arranger.ChordType.ROOT) else vm.arranger.ui.value.chord, maqam = id,
            onBarLine = impl()?.style?.rubato == false && vm.arranger.ui.value.running == 1)
        val impl = impl() ?: return
        val cur = impl.style ?: return
        if (id == null) return
        StyleLibrary.inMaqam(cur.id, id)?.let { nid -> StyleLibrary.byId(nid)?.let { st -> impl.selectStyle(st) } }
        taqsim?.let { taqsim = studio.nigun.arranger.TaqsimFollower(studio.nigun.arranger.TakhtMaqam.byId(id) ?: return, root) }
    }

    /** Saves what is set now (instrument, style, tempo, maqam, balance) as one of your scenes. */
    fun saveScene(name: String): Scene {
        val a = vm.arranger.ui.value
        val p = vm.project.value
        val sc = Scene("user." + System.currentTimeMillis().toString(36), name, name, melodyPresetId,
            a.styleId.ifEmpty { null }, a.tempo.takeIf { it > 0 } ?: (p?.tempo?.toInt() ?: 100), (p?.scale ?: studio.nigun.model.ScaleType.MAJOR).name,
            p?.keyRoot ?: 0, a.chordMode.name, a.bandVolumeDb, a.drumsVolumeDb, a.melodyVolumeDb, space, start = a.styleId.isNotEmpty(), user = true,
            quarterTones = p?.quarterToneOffsets())
        userScenes = userScenes + sc
        vm.prefs.userScenes = Scenes.encode(userScenes)
        sceneId = sc.id; vm.prefs.performScene = sc.id
        return sc
    }

    /** Adds the scenes of a backup that are not here yet (by id); never replaces one. Returns how many. */
    fun addScenes(incoming: List<Scene>): Int {
        val have = scenes.map { it.id }.toSet()
        val new = incoming.filter { it.id.startsWith("user.") && it.id !in have }.distinctBy { it.id }
        if (new.isEmpty()) return 0
        userScenes = userScenes + new
        vm.prefs.userScenes = Scenes.encode(userScenes)
        return new.size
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

