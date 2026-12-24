package studio.nigun

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import java.io.File
import java.util.concurrent.Executors
import kotlinx.coroutines.Job
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import studio.nigun.audio.AudioController
import studio.nigun.audio.AudioService
import studio.nigun.audio.MasterParam
import studio.nigun.audio.NativeEngine
import studio.nigun.audio.TrackParam
import studio.nigun.composer.ComposeSettings
import studio.nigun.composer.Composer
import studio.nigun.composer.Role
import studio.nigun.data.Prefs
import studio.nigun.data.ProjectRepository
import studio.nigun.data.ProjectSummary
import studio.nigun.data.RecordingMarker
import studio.nigun.edit.UndoStack
import studio.nigun.instruments.Preset
import studio.nigun.instruments.Presets
import studio.nigun.model.*

enum class Screen { PERFORM, RECORD, SONGWIZARD, HOME, PROJECTS, ARRANGE, EDIT, PLAY, MIX, MORE, COMPOSE, EXPORT, SETTINGS, SOUND, FX, CALIBRATION, AIR, ABOUT, TUNING, CAMERA_DIAG, RHYTHMS, MAQAM, HUM,
    /** My instruments: build a playable instrument from recordings (ui/sampler) */
    MY_INSTRUMENTS,
    /** Live (wedding) mode: setlist, registration memories, songs one into the next (ui/live) */
    LIVE }

enum class RecState { IDLE, AUDIO, MIDI }

data class UiState(
    val screen: Screen = Screen.PERFORM,
    val back: List<Screen> = emptyList(),
    val selectedTrackId: String? = null,
    val selectedClipId: String? = null,
    val rec: RecState = RecState.IDLE,
    val recStartTick: Long = 0,
    val canUndo: Boolean = false,
    val canRedo: Boolean = false,
    val message: Int? = null,
    val messageArg: String = "",
    val gridTicks: Long = PPQ.toLong(),
    val hebrew: Boolean = true,
    /** dark / light / system */
    val theme: String = "dark",
)

class StudioViewModel(app: Application) : AndroidViewModel(app) {
    val prefs = StartupTrace.section("vm.prefs") { Prefs(app) }
    val repo = StartupTrace.section("vm.repo") { ProjectRepository(File(app.filesDir, "projects")) }
    val audio = StartupTrace.section("vm.audioController") { AudioController(app, prefs) }
    /** "Hum a song": record or import a hummed melody, detect it, dress it in a band (audio/hum). */
    val hum by lazy { studio.nigun.audio.hum.HumController(this) }
    private val undo = UndoStack<Project>()
    private val saveDispatcher = Executors.newSingleThreadExecutor { Thread(it, "nigun-save") }.asCoroutineDispatcher()

    private val _project = MutableStateFlow<Project?>(null)
    val project: StateFlow<Project?> = _project
    private val _ui = MutableStateFlow(UiState(hebrew = app.resources.configuration.locales[0].language.let { it == "iw" || it == "he" }))
    val ui: StateFlow<UiState> = _ui
    private val _projects = MutableStateFlow<List<ProjectSummary>>(emptyList())
    val projects: StateFlow<List<ProjectSummary>> = _projects
    private val _recordedCount = MutableStateFlow(0)
    val recordedCount: StateFlow<Int> = _recordedCount

    /** Hardware MIDI keyboards (USB and Bluetooth LE) play the selected track. */
    val midi = StartupTrace.section("vm.midi") { studio.nigun.midi.MidiInput(app, this) }
    init { StartupTrace.section("vm.myRhythms") { studio.nigun.rhythm.RhythmLibrary.mine = studio.nigun.rhythm.MyRhythms.load(app.filesDir) } }
    /** the ornament switches of the rhythms: here before any screen shows or changes them, and saved at every change */
    init { studio.nigun.rhythm.RhythmLayers.load(prefs.rhythmLayers); studio.nigun.rhythm.RhythmLayers.onChange = { prefs.rhythmLayers = it } }
    /** the player's own instruments (filesDir/instruments): registered with the engine before any project plays */
    init { StartupTrace.section("vm.userInstruments") { runCatching { studio.nigun.audio.sampler.UserInstruments.init(app.filesDir) } } }
    /** The band of the Play screen (arranger keyboard). */
    val arranger: studio.nigun.arranger.Arranger = StartupTrace.section("vm.arranger") { studio.nigun.arranger.ArrangerControllerImpl(this) }
    /** The Play screen (band + keyboard) state and actions. */
    val perform by lazy { StartupTrace.section("vm.perform") { studio.nigun.ui.perform.PerformController(this) } }
    /** The live (wedding) mode: setlists, registration memories, transitions between songs. */
    val live by lazy { studio.nigun.ui.live.LiveController(this) }

    private var saveJob: Job? = null
    private var dirty = false
    private var inGesture = false

    init {
        _ui.update { it.copy(theme = prefs.theme) }
        studio.nigun.ui.instruments.TouchCurve.mode = prefs.touchCurve
        audio.onInterrupted = { viewModelScope.launch { if (_ui.value.rec != RecState.IDLE) stopRecording() } }
        viewModelScope.launch(saveDispatcher) {
            _projects.value = StartupTrace.section("projects.list") { repo.list() }
            if (!prefs.demoCreated || _projects.value.isEmpty()) {
                val demo = StartupTrace.section("demo.build") { DemoProject.build(_ui.value.hebrew) }
                StartupTrace.section("demo.save") { repo.save(demo) }
                prefs.demoCreated = true
                prefs.lastProjectId = demo.id
                _projects.value = repo.list()
            }
            val last = prefs.lastProjectId?.takeIf { repo.exists(it) } ?: _projects.value.firstOrNull()?.id
            // round 6: the project file is read and parsed here, on the save thread, not on the main thread
            // before the first frame (nothing is open yet, so reading it before the main thread's openProject
            // reads the same file)
            val loaded = last?.let { StartupTrace.section("project.read") { runCatching { repo.open(it) } } }
            withContext(kotlinx.coroutines.Dispatchers.Main) {
                // the stream may be running already (onAppForeground opened it): opening it again costs a
                // second AAudio close + open on the phone. Same end state as before: running, microphone closed.
                StartupTrace.section("audio.start") { if (!audio.isRunning || audio.inputOn) audio.start(false) }
                if (last != null) StartupTrace.section("project.open") { openProject(last, loaded.takeIf { _project.value == null }) } else navigate(Screen.PROJECTS, clear = true)
                // back where you were: the same tab (the Play screen keeps its instrument and style itself)
                val was = prefs.lastScreen?.let { n -> runCatching { Screen.valueOf(n) }.getOrNull() }
                if (last != null && was != null && was != Screen.PROJECTS) tab(studio.nigun.ui.tabOf(was))
                // the live mode comes back as it was (after a crash in the middle of an evening): its setlist and song are saved
                if (last != null && was == Screen.LIVE) navigate(Screen.LIVE)
                viewModelScope.launch { _ui.collect { u -> if (u.screen != Screen.PROJECTS) prefs.lastScreen = u.screen.name } }
            }
        }
    }

    // ------------------------------------------------------------------ navigation and messages
    fun navigate(s: Screen, clear: Boolean = false) = _ui.update {
        if (it.screen == s) it else it.copy(screen = s, back = if (clear) emptyList() else (it.back + it.screen).takeLast(12))
    }
    fun tab(s: Screen) = _ui.update { it.copy(screen = s, back = emptyList()) }
    fun back(): Boolean {
        val b = _ui.value.back
        if (b.isEmpty()) return false
        _ui.update { it.copy(screen = b.last(), back = b.dropLast(1)) }
        return true
    }
    fun toast(res: Int, arg: String = "") = _ui.update { it.copy(message = res, messageArg = arg) }
    fun clearMessage() = _ui.update { it.copy(message = null) }
    fun setHebrew(h: Boolean) = _ui.update { it.copy(hebrew = h) }
    fun setTheme(mode: String) { prefs.theme = mode; _ui.update { it.copy(theme = mode) } }

    // ------------------------------------------------------------------ project state
    val dir: File get() = repo.dir(_project.value?.id ?: "none")

    private fun setProject(p: Project, save: Boolean = true) {
        val stamped = p.copy(modifiedAt = System.currentTimeMillis())
        _project.value = stamped
        audio.sync(stamped, repo.dir(stamped.id))
        _ui.update { it.copy(canUndo = undo.canUndo, canRedo = undo.canRedo) }
        if (save && !inGesture) requestSave()
    }

    /** One undoable edit. */
    fun edit(f: (Project) -> Project) {
        val cur = _project.value ?: return
        val next = f(cur)
        if (next == cur) return
        if (!inGesture) undo.push(cur)
        setProject(next)
    }

    /** Points the open song, and every state undo can bring back, at its built instruments' places on this phone. */
    fun remapInstruments() {
        val f = studio.nigun.audio.sampler.UserInstruments::remap
        undo.map(f)
        _project.value?.let { p -> val q = f(p); if (q != p) setProject(q) }
    }

    /** Continuous edits (drags) become one undo step. */
    fun beginGesture() { val cur = _project.value ?: return; inGesture = true; undo.beginGesture(cur) }
    fun endGesture() {
        lastWrite.clear()
        val cur = _project.value ?: return
        inGesture = false
        undo.endGesture(cur)
        _ui.update { it.copy(canUndo = undo.canUndo, canRedo = undo.canRedo) }
        requestSave()
    }

    fun undo() { val cur = _project.value ?: return; undo.undo(cur)?.let { setProject(it) } }
    fun redo() { val cur = _project.value ?: return; undo.redo(cur)?.let { setProject(it) } }

    private fun requestSave() {
        dirty = true
        if (saveJob?.isActive == true) return
        saveJob = viewModelScope.launch(saveDispatcher) {
            while (dirty) {
                dirty = false
                _project.value?.let { runCatching { repo.save(it) } }
            }
        }
    }

    /** Synchronous save (activity stopping, process may die next). */
    fun saveNow() { _project.value?.let { runCatching { repo.save(it) } } }

    /** A version snapshot on the save thread (after any pending save). */
    private fun snapshotAsync(p: Project, reason: studio.nigun.data.ProjectHistory.Reason) =
        viewModelScope.launch(saveDispatcher) { runCatching { repo.history.snapshot(p, reason) } }

    // ------------------------------------------------------------------ version history, backup and import
    private val _versions = MutableStateFlow<List<studio.nigun.data.ProjectHistory.Version>>(emptyList())
    val versions: StateFlow<List<studio.nigun.data.ProjectHistory.Version>> = _versions
    fun loadVersions(id: String) = viewModelScope.launch(saveDispatcher) {
        if (_project.value?.id == id) _project.value?.let { runCatching { repo.save(it) } }
        _versions.value = repo.history.list(id)
    }
    /** Keeps the open project's current state as a version now (the history's "keep this version"). */
    fun keepVersion() {
        val p = _project.value ?: return
        viewModelScope.launch(saveDispatcher) {
            runCatching { repo.save(p); repo.history.snapshot(p, studio.nigun.data.ProjectHistory.Reason.MANUAL) }
            _versions.value = repo.history.list(p.id)
        }
    }
    /** Restores a version of project [id]: it becomes the current state; the state it replaces stays in the history. */
    fun restoreVersion(id: String, file: String) {
        val open = _project.value?.id == id
        if (open) {
            if (_ui.value.rec != RecState.IDLE) stopRecording()
            audio.stopTransport()
            saveNow()
            _project.value = null   // no save of the replaced state may land after the restore
        }
        viewModelScope.launch(saveDispatcher) {
            val r = runCatching { repo.history.restore(id, file) }
            _projects.value = repo.list()
            _versions.value = repo.history.list(id)
            withContext(kotlinx.coroutines.Dispatchers.Main) {
                if (open || r.isSuccess) openProject(id)
                toast(if (r.isSuccess) R.string.msg_version_restored else R.string.msg_open_failed)
            }
        }
    }
    /** Writes a backup .zip of everything the player made (or of project [onlyId] alone), histories included, to [out]. */
    fun backup(out: () -> java.io.OutputStream?, onlyId: String? = null) = viewModelScope.launch(saveDispatcher) {
        runCatching { repo.save(_project.value ?: error("")) }
        var unread = 0
        val r = runCatching {
            out()?.use { o ->
                if (onlyId != null) { studio.nigun.data.ProjectBackup.exportProject(repo, onlyId, o, true); 1 }
                else {
                    val extras = backupExtras()
                    unread = extras.unreadable
                    studio.nigun.data.ProjectBackup.exportAll(repo, o, true, extras = extras, onUnreadable = { unread++ })
                }
            } ?: error("cannot write")
        }
        withContext(kotlinx.coroutines.Dispatchers.Main) {
            r.onSuccess { n ->
                if (unread == 0) toast(R.string.msg_backup_done, n.toString())
                else toast(R.string.msg_plain, app().getString(R.string.msg_backup_done, n.toString()) + " · " + app().getString(R.string.msg_backup_unread, unread.toString()))
            }.onFailure { toast(R.string.msg_backup_failed, it.message ?: "") }
        }
    }
    /**
     * Imports a backup .zip, .nigun or project.json: its projects as new ones (never over an existing one) and, from a
     * full backup, the rest of what it holds beside what is here (BackupActions.kt). [done] gets the new projects
     * (none when it failed) on the main thread.
     */
    fun importBackup(input: () -> java.io.InputStream?, done: (List<Project>) -> Unit = {}) = viewModelScope.launch(saveDispatcher) {
        val suffix = app().getString(R.string.import_copy_suffix)
        val r = runCatching { input()?.use { studio.nigun.data.ProjectBackup.import(repo, it, suffix, mergeSetlists = false) } ?: error("cannot open") }
        _projects.value = repo.list()
        // the projects are in: the rest follows even when the app is being closed right now
        withContext(kotlinx.coroutines.NonCancellable + kotlinx.coroutines.Dispatchers.Main) {
            r.onSuccess { b -> toast(R.string.msg_plain, importMessage(b, addFromBackup(b, suffix))) }
                .onFailure { toast(R.string.msg_import_failed, it.message ?: "") }
            done(r.getOrNull()?.projects.orEmpty())
        }
    }

    fun refreshProjects() = viewModelScope.launch(saveDispatcher) { _projects.value = repo.list() }

    fun openProject(id: String) = openProject(id, null)

    /** [preloaded]: the project read already (startup reads it on the save thread while nothing is open). */
    private fun openProject(id: String, preloaded: Result<studio.nigun.data.ProjectRepository.Opened>?) {
        if (_ui.value.rec != RecState.IDLE) stopRecording()
        audio.stopTransport()
        saveNow()
        _project.value?.takeIf { it.id != id }?.let { snapshotAsync(it, studio.nigun.data.ProjectHistory.Reason.SESSION) }
        val opened = (preloaded ?: runCatching { repo.open(id) }).getOrElse { e ->
            toast(if (e is studio.nigun.data.NewerFormatException) R.string.msg_open_newer else R.string.msg_open_failed); return
        }
        var p = opened.project
        if (opened.source != studio.nigun.data.ProjectRepository.Source.MAIN) toast(R.string.msg_project_recovered,
            opened.version?.let { v -> android.text.format.DateUtils.formatDateTime(app(), studio.nigun.data.ProjectHistory.timeOf(v),
                android.text.format.DateUtils.FORMAT_SHOW_DATE or android.text.format.DateUtils.FORMAT_SHOW_TIME) } ?: app().getString(R.string.recovered_from_backup))
        p = recoverRecording(p)
        p = studio.nigun.audio.sampler.UserInstruments.remap(p)
        snapshotAsync(p, studio.nigun.data.ProjectHistory.Reason.OPENED)
        undo.clear()
        prefs.lastProjectId = p.id
        _project.value = null
        setProject(p, save = false)
        audio.seek(p.playhead)
        _ui.update { it.copy(selectedTrackId = p.tracks.firstOrNull()?.id, selectedClipId = null, screen = if (it.screen == Screen.PROJECTS) Screen.ARRANGE else it.screen, back = emptyList()) }
    }

    fun newProject() {
        val p = ProjectFactory.empty(app().getString(R.string.new_project_name, _projects.value.size + 1), _ui.value.hebrew)
        repo.save(p); refreshProjects(); openProject(p.id)
    }
    fun newDemo() { val p = DemoProject.build(_ui.value.hebrew); repo.save(p); refreshProjects(); openProject(p.id) }
    /** Ready-made songs to play over at once: Mizrahi on Rast, Hasidic wedding, pop (same notes every time). */
    enum class DemoKind(val genre: studio.nigun.composer.Genre, val mood: studio.nigun.composer.Mood, val scale: ScaleType?, val seed: Long, val nameRes: Int) {
        MIZRAHI(studio.nigun.composer.Genre.ARABIC, studio.nigun.composer.Mood.HAPPY, ScaleType.MAQAM_RAST, 4101L, R.string.demo_mizrahi),
        HASIDIC(studio.nigun.composer.Genre.HASIDIC, studio.nigun.composer.Mood.HAPPY, null, 4102L, R.string.demo_hasidic),
        POP(studio.nigun.composer.Genre.POP, studio.nigun.composer.Mood.HAPPY, null, 4103L, R.string.demo_pop),
    }
    fun newDemo(kind: DemoKind) {
        val settings = studio.nigun.composer.ComposeSettings(kind.genre, kind.mood, kind.genre.tempo, studio.nigun.composer.Structure.SHORT, -1, kind.scale)
        val c = studio.nigun.composer.Composer.compose(settings, kind.seed)
        val now = System.currentTimeMillis()
        val p = ProjectFactory.fromComposition(Project(id = newId(), name = app().getString(kind.nameRes), createdAt = now, modifiedAt = now), c, _ui.value.hebrew, true)
        repo.save(p); refreshProjects(); openProject(p.id)
    }
    fun duplicateProject(id: String) = viewModelScope.launch(saveDispatcher) {
        saveNow()
        val src = repo.load(id)
        repo.duplicate(id, src.name + " (2)")
        _projects.value = repo.list()
    }
    fun deleteProject(id: String) = viewModelScope.launch(saveDispatcher) {
        if (_project.value?.id == id) withContext(kotlinx.coroutines.Dispatchers.Main) {
            audio.stopTransport(); _project.value = null; _ui.update { it.copy(screen = Screen.PROJECTS, back = emptyList()) }
        }
        repo.delete(id)
        _projects.value = repo.list()
    }
    fun renameProject(name: String) = edit { it.copy(name = name.ifBlank { it.name }) }
    private fun app() = getApplication<Application>()

    /**
     * A recording interrupted by a crash or power loss is repaired from what reached the disk, placed on its
     * track and saved before its marker goes (ProjectRepository.recoverRecording).
     */
    private fun recoverRecording(p: Project): Project {
        val r = runCatching { repo.recoverRecording(p, { NativeEngine.nativeRepairWav(it.absolutePath) }, app().getString(R.string.recovered_take)) }.getOrNull()
            ?: return p
        toast(R.string.msg_recording_recovered)
        return r
    }

    // ------------------------------------------------------------------ selection
    fun selectTrack(id: String?) = _ui.update { it.copy(selectedTrackId = id) }
    fun selectClip(trackId: String?, clipId: String?) = _ui.update { it.copy(selectedTrackId = trackId ?: it.selectedTrackId, selectedClipId = clipId) }
    fun setGrid(t: Long) = _ui.update { it.copy(gridTicks = t) }
    val selectedTrack: Track? get() = _project.value?.track(_ui.value.selectedTrackId)
    val selectedClip: Clip? get() = selectedTrack?.clips?.firstOrNull { it.id == _ui.value.selectedClipId }

    // ------------------------------------------------------------------ transport
    val position: Double get() = audio.position
    val playing: Boolean get() = audio.playing

    fun togglePlay() {
        if (_ui.value.rec != RecState.IDLE) { stopRecording(); return }
        if (audio.playing) stop() else play()
    }
    fun play() {
        val p = _project.value ?: return
        if (!audio.isRunning) audio.start()
        audio.flush()
        audio.play(p.playhead, 0)
    }
    fun stop() {
        if (_ui.value.rec != RecState.IDLE) { stopRecording(); return }
        audio.stopTransport()
    }
    /** Stop twice returns to the start. */
    fun stopOrRewind() {
        if (audio.playing || _ui.value.rec != RecState.IDLE) stop() else seek(0)
    }
    fun seek(tick: Long) {
        val t = tick.coerceAtLeast(0)
        audio.seek(t)
        _project.value?.let { _project.value = it.copy(playhead = t); requestSave() }
    }
    fun toggleLoop() = edit { it.copy(loopEnabled = !it.loopEnabled) }
    fun setLoop(start: Long, end: Long) = edit { it.copy(loopStart = start.coerceAtLeast(0), loopEnd = maxOf(start + PPQ, end), loopEnabled = true) }
    fun toggleMetronome() = edit { it.copy(metronome = !it.metronome) }
    fun setTempo(bpm: Float) = edit { it.copy(tempo = bpm.coerceIn(30f, 300f)) }
    fun setTimeSig(num: Int, den: Int) = edit { it.copy(timeSigNum = num.coerceIn(1, 16), timeSigDen = den) }
    fun setKey(root: Int, scale: ScaleType) = edit { it.copy(keyRoot = Math.floorMod(root, 12), scale = scale) }
    fun setCountIn(bars: Int) = edit { it.copy(countInBars = bars.coerceIn(0, 2)) }
    fun setMaster(param: MasterParam, v: Float) = edit { it.withMaster(param, v) }

    // ------------------------------------------------------------------ one-tap mastering
    /** What the Master button measured: the limiter drive it set and the loudness the song now has. */
    data class MasterResult(val driveDb: Float, val lufs: Float, val truePeakDb: Float, val lufsBeforeLimiter: Float, val target: Float, val passes: Int,
                            /** the limiter alone could not reach a loud target: the glue compressor was pushed this many steps */
                            val gluePushes: Int = 0)
    private val _masterResult = MutableStateFlow<MasterResult?>(null)
    val masterResult: StateFlow<MasterResult?> = _masterResult
    private val _mastering = MutableStateFlow(false)
    val mastering: StateFlow<Boolean> = _mastering

    /**
     * "Master": applies the character [chain] (EQ, glue compressor, warmth, width; null keeps the current
     * one), turns the master chain and limiter on, renders the song once offline and sets the limiter drive
     * that puts it on the project's loudness target (MST_TARGET_LUFS) under the ceiling. Undoable.
     */
    fun masterToTarget(chain: Map<MasterParam, Float>? = null) {
        if (_mastering.value) return
        beginGesture()   // the chain, the drive and any glue push are one undo step
        edit { pr ->
            var x = pr.withMaster(MasterParam.MASTERING_ON, 1f).withMaster(MasterParam.LIMITER_ON, 1f)
            chain?.forEach { (k, v) -> if (k != MasterParam.LIMITER_GAIN && k != MasterParam.LIMITER_CEILING) x = x.withMaster(k, v) }
            x
        }
        _mastering.value = true
        masterPass(0)
    }

    private fun masterPass(pushes: Int) {
        val p = _project.value ?: run { _mastering.value = false; endGesture(); return }
        val target = p.master(MasterParam.MST_TARGET_LUFS); val ceiling = p.master(MasterParam.LIMITER_CEILING)
        viewModelScope.launch(kotlinx.coroutines.Dispatchers.IO) {
            audio.flush()
            val r = runCatching { NativeEngine.nativeMasterToTarget(SnapshotEncoder.encode(p), 0, p.contentEnd(), target, ceiling) }.getOrNull()
            withContext(kotlinx.coroutines.Dispatchers.Main) {
                if (r == null) { _mastering.value = false; endGesture(); toast(R.string.mst_failed); return@withContext }
                edit { it.withMaster(MasterParam.LIMITER_GAIN, r[0]) }
                // a loud target the limiter cannot reach at its full drive (18 dB) without crushing: make the mix denser
                // first (glue threshold 6 dB lower, ratio +1, a little warmth), then measure again; at most twice
                if (r[1] < target - 0.4f && r[0] >= MasterParam.LIMITER_GAIN.max - 0.5f && pushes < 2) {
                    edit { pr ->
                        pr.withMaster(MasterParam.MST_COMP_THRESH, pr.master(MasterParam.MST_COMP_THRESH) - 6f)
                            .withMaster(MasterParam.MST_COMP_RATIO, pr.master(MasterParam.MST_COMP_RATIO) + 1f)
                            .withMaster(MasterParam.MST_SAT_DRIVE, maxOf(pr.master(MasterParam.MST_SAT_DRIVE), 0.2f))
                    }
                    masterPass(pushes + 1)
                    return@withContext
                }
                _mastering.value = false
                endGesture()
                _masterResult.value = MasterResult(r[0], r[1], r[2], r[3], target, r[4].toInt(), pushes)
            }
        }
    }

    // ------------------------------------------------------------------ tracks
    fun addTrack(preset: Preset) {
        val p = _project.value ?: return
        if (p.freeSlot() == null) { toast(R.string.msg_track_limit); return }
        val (np, t) = ProjectFactory.addTrack(p, preset, _ui.value.hebrew)
        edit { np }
        t?.let { selectTrack(it.id) }
    }
    fun addAudioTrack() {
        val p = _project.value ?: return
        val t = ProjectFactory.audioTrack(p, app().getString(R.string.audio_track_name, p.tracks.count { it.type == TrackType.AUDIO } + 1))
            ?: run { toast(R.string.msg_track_limit); return }
        edit { it.copy(tracks = it.tracks + t.copy(armed = true)) }
        selectTrack(t.id)
    }
    fun deleteTrack(id: String) {
        audio.allNotesOff()
        edit { p -> p.copy(tracks = p.tracks.filter { it.id != id }) }
        if (_ui.value.selectedTrackId == id) selectTrack(_project.value?.tracks?.firstOrNull()?.id)
    }
    fun duplicateTrack(id: String) {
        val p = _project.value ?: return
        val t = p.track(id) ?: return
        val slot = p.freeSlot() ?: run { toast(R.string.msg_track_limit); return }
        val copy = t.copy(id = newId(), slot = slot, name = t.name + " 2", clips = t.clips.map { it.copy(id = newId()) }, armed = false)
        edit { it.copy(tracks = it.tracks.toMutableList().apply { add(indexOf(t) + 1, copy) }) }
    }
    fun moveTrack(id: String, delta: Int) = edit { p ->
        val i = p.tracks.indexOfFirst { it.id == id }
        val j = (i + delta).coerceIn(0, p.tracks.size - 1)
        if (i < 0 || i == j) p else p.copy(tracks = p.tracks.toMutableList().apply { add(j, removeAt(i)) })
    }
    fun renameTrack(id: String, name: String) = edit { it.updateTrack(id) { t -> t.copy(name = name.ifBlank { t.name }) } }
    fun setTrackColor(id: String, color: Int) = edit { it.updateTrack(id) { t -> t.copy(color = color) } }
    fun setPreset(id: String, preset: Preset) = edit { it.updateTrack(id) { t -> ProjectFactory.applyPreset(t, preset) } }
    fun toggleArm(id: String) = edit { p -> p.copy(tracks = p.tracks.map { if (it.id == id) it.copy(armed = !it.armed) else it.copy(armed = false) }) }

    /** Parameter change. During a gesture (fader drag) it coalesces into one undo step. */
    fun setParam(trackId: String, param: TrackParam, v: Float) {
        if (_autoWrite.value && audio.playing && param in studio.nigun.edit.Automation.PARAMS) { writeAutomation(trackId, param, v); return }
        edit { it.updateTrack(trackId) { t -> t.withParam(param, v) } }
    }

    // ------------------------------------------------------------------ automation write (knob moves while playing)
    private val _autoWrite = MutableStateFlow(false)
    /** "Write": while the song plays, moving volume / pan / a send / the filter records it into the track's lane. */
    val autoWrite: StateFlow<Boolean> = _autoWrite
    fun setAutoWrite(on: Boolean) { _autoWrite.value = on; lastWrite.clear() }
    private val lastWrite = HashMap<String, Long>()
    private fun writeAutomation(trackId: String, param: TrackParam, v: Float) {
        val tick = audio.position.toLong().coerceAtLeast(0)
        val key = trackId + "/" + param.name
        val prev = lastWrite[key]
        // a new gesture, or the loop wrapped: start a new touch here
        val from = if (prev == null || tick < prev || tick - prev > PPQ * 2) tick else prev
        edit { p -> p.updateTrack(trackId) { t ->
            val lane = t.automation.firstOrNull { it.param == param.name }?.points ?: emptyList()
            val pts = studio.nigun.edit.Automation.touch(lane, from, tick, param.clamp(v), t.param(param))
            t.copy(automation = t.automation.filter { it.param != param.name } + AutomationLane(param.name, pts))
        } }
        lastWrite[key] = tick
    }
    fun toggleParam(trackId: String, param: TrackParam) = edit { it.updateTrack(trackId) { t -> t.withParam(param, if (t.param(param) > 0.5f) 0f else 1f) } }

    fun setAutomation(trackId: String, param: TrackParam, points: List<AutoPoint>) = edit { p ->
        p.updateTrack(trackId) { t ->
            val others = t.automation.filter { it.param != param.name }
            t.copy(automation = if (points.isEmpty()) others else others + AutomationLane(param.name, points.sortedBy { it.tick }))
        }
    }

    // ------------------------------------------------------------------ clips
    fun addMidiClip(trackId: String, start: Long, length: Long): String {
        val id = newId()
        edit { p -> p.updateTrack(trackId) { t -> t.copy(clips = t.clips + Clip(id, ClipKind.MIDI, start.coerceAtLeast(0), length.coerceAtLeast(PPQ / 4L))) } }
        selectClip(trackId, id)
        return id
    }
    fun updateClip(trackId: String, clipId: String, f: (Clip) -> Clip) = edit { p ->
        p.updateTrack(trackId) { t -> t.copy(clips = t.clips.map { if (it.id == clipId) f(it) else it }) }
    }
    /** Moves a clip to another track (same kind only). */
    fun moveClipToTrack(fromId: String, toId: String, clipId: String, newStart: Long) = edit { p ->
        val from = p.track(fromId) ?: return@edit p
        val to = p.track(toId) ?: return@edit p
        val clip = from.clips.firstOrNull { it.id == clipId } ?: return@edit p
        val compatible = (clip.kind == ClipKind.AUDIO) == (to.type == TrackType.AUDIO)
        if (!compatible || fromId == toId) p.updateTrack(fromId) { t -> t.copy(clips = t.clips.map { if (it.id == clipId) it.copy(start = newStart.coerceAtLeast(0)) else it }) }
        else p.updateTrack(fromId) { t -> t.copy(clips = t.clips.filter { it.id != clipId }) }
            .updateTrack(toId) { t -> t.copy(clips = t.clips + clip.copy(start = newStart.coerceAtLeast(0))) }
    }
    fun deleteClip(trackId: String, clipId: String) {
        edit { p -> p.updateTrack(trackId) { t -> t.copy(clips = t.clips.filter { it.id != clipId }) } }
        if (_ui.value.selectedClipId == clipId) selectClip(trackId, null)
    }
    fun duplicateClip(trackId: String, clipId: String) {
        val newClipId = newId()
        edit { p -> p.updateTrack(trackId) { t ->
            val c = t.clips.firstOrNull { it.id == clipId } ?: return@updateTrack t
            t.copy(clips = t.clips + c.copy(id = newClipId, start = c.end))
        } }
        selectClip(trackId, newClipId)
    }
    /** Splits at a song tick. MIDI notes are divided; audio clips keep their sample offset. */
    fun splitClip(trackId: String, clipId: String, at: Long) = edit { p ->
        p.updateTrack(trackId) { t ->
            val c = t.clips.firstOrNull { it.id == clipId } ?: return@updateTrack t
            if (at <= c.start + 10 || at >= c.end - 10) return@updateTrack t
            val leftLen = at - c.start
            val (a, b) = if (c.kind == ClipKind.MIDI) {
                // flatten loop repetitions so both halves keep exactly what played
                val flat = SnapshotEncoder.expandNotes(c.copy(start = 0)).filter { it.type == SnapshotEncoder.SEQ_ON }.map { e ->
                    val n = c.notes.first { it.pitch == e.note && Math.floorMod(e.tick, c.loopLength.coerceAtLeast(1)) == it.start }
                    Note(e.note, e.tick, n.length, e.velocity)
                }
                c.copy(length = leftLen, loopLength = leftLen, notes = flat.filter { it.start < leftLen }.map { it.copy(length = minOf(it.length, leftLen - it.start)) }) to
                    c.copy(id = newId(), start = at, length = c.length - leftLen, loopLength = c.length - leftLen,
                        notes = flat.filter { it.start >= leftLen }.map { it.copy(start = it.start - leftLen) })
            } else {
                val spt = 48000.0 * 60.0 / (p.tempo * PPQ)
                c.copy(length = leftLen, fadeOut = 0) to c.copy(id = newId(), start = at, length = c.length - leftLen, fadeIn = 0,
                    sampleOffset = c.sampleOffset + (leftLen * spt).toLong())
            }
            t.copy(clips = t.clips.filter { it.id != clipId } + a + b)
        }
    }
    /** Moves a clip by [delta] ticks (the editor's nudge buttons), never before the song's start. */
    fun nudgeClip(trackId: String, clipId: String, delta: Long) = updateClip(trackId, clipId) { it.copy(start = (it.start + delta).coerceAtLeast(0)) }
    fun setClipNotes(trackId: String, clipId: String, notes: List<Note>) = updateClip(trackId, clipId) { it.copy(notes = notes) }

    /** The rhythm library browser. */
    fun openRhythms() = navigate(Screen.RHYTHMS)

    /** The guided song: builds it as a new project, opens it, and returns its id (null if the style is missing). */
    fun buildGuidedSong(plan: studio.nigun.ui.wizard.SongPlan, suggestMelody: Boolean, melodyPresetId: String): String? {
        val h = _ui.value.hebrew
        val style = studio.nigun.arranger.StyleLibrary.byId(plan.styleId) ?: return null
        val name = app().getString(R.string.wiz_song_name, if (h) style.nameHe else style.nameEn)
        val r = studio.nigun.ui.wizard.SongBuilder.build(plan, name, h, melodyPresetId, suggestMelody) ?: return null
        repo.save(r.project); refreshProjects(); openProject(r.project.id)
        r.melodyTrackId?.let { id -> _ui.update { it.copy(selectedTrackId = id) } }
        _ui.update { it.copy(screen = Screen.SONGWIZARD) }   // stay in the wizard for listen / play over / export
        return r.project.id
    }

    /** Saves a drum clip as one of the player's own rhythms (library, Play screen band). */
    fun saveMyRhythm(trackId: String, clipId: String, name: String) {
        val p = _project.value ?: return
        val t = p.track(trackId) ?: return
        val c = t.clips.firstOrNull { it.id == clipId } ?: return
        val stored = studio.nigun.rhythm.MyRhythms.fromClip(p, t, c, name)
        studio.nigun.rhythm.MyRhythms.save(app().filesDir, stored)
        toast(R.string.my_rhythm_saved, stored.name)
    }

    /** Opens an instrument to play: reuses a track that already has this instrument, otherwise adds one. */
    fun playInstrument(preset: Preset) {
        val p = _project.value ?: return
        val existing = p.tracks.firstOrNull { it.presetId == preset.id }
            ?: p.tracks.firstOrNull { t -> Presets.byId(t.presetId)?.instrumentId == preset.instrumentId }
        if (existing != null) selectTrack(existing.id) else addTrack(preset)
        tab(Screen.PLAY)
    }

    // ------------------------------------------------------------------ tuning
    /** Custom cents per pitch class (C..B); null returns to the scale's own tuning. */
    fun setCustomCents(cents: List<Float>?) = edit { it.copy(customCents = cents?.map { c -> c.coerceIn(-150f, 150f) }) }

    private val _scalePreview = MutableStateFlow(false)
    val scalePreview: StateFlow<Boolean> = _scalePreview
    private var previewReturnTick = 0L

    /**
     * Plays the current scale up and down (two octaves span) on the selected melodic track's sound,
     * through the engine (sample-accurate), without changing the saved project.
     */
    fun previewScale(on: Boolean) {
        val p = _project.value ?: return
        if (!on) { previewNotes(null); return }
        val step = PPQ / 2L
        // a maqam goes up in its ascending form and comes down in its descending one (Rast: B half-flat up, B-flat down)
        val seq = p.maqam?.let { studio.nigun.model.Maqamat.scaleRun(it, p.keyRoot, 60) } ?: run {
            val iv = p.scale.intervals
            val up = (0..iv.size).map { k -> p.scale.degreeToPitch(p.keyRoot, k, 48 + 12) }
            up + up.reversed().drop(1)
        }
        previewNotes(seq.mapIndexed { i, n -> Note(n, i * step, step - 40, 0.8f) })
    }

    /**
     * Plays [notes] (ticks from 0) in a loop on the selected melodic track's sound, through the engine, in the
     * project's tuning, without changing the saved project; null stops. Used by the scale and phrase buttons.
     * [transform] changes what the engine plays for the preview only (e.g. another maqam's tuning).
     */
    fun previewNotes(notes: List<Note>?, loop: Boolean = true, transform: ((Project) -> Project)? = null) {
        val p = _project.value ?: return
        if (notes == null || notes.isEmpty()) {
            if (!_scalePreview.value) return
            audio.overlay = null; audio.resync(); audio.stopTransport(); audio.seek(previewReturnTick)
            _scalePreview.value = false
            return
        }
        if (_scalePreview.value) { audio.overlay = null; audio.stopTransport() }
        val src = selectedTrack?.takeIf { it.type == TrackType.INSTRUMENT } ?: p.tracks.firstOrNull { it.type == TrackType.INSTRUMENT }
        val slot = p.freeSlot() ?: return
        val end = notes.maxOf { it.end }
        val length = ((end + PPQ / 2 + p.barTicks - 1) / p.barTicks) * p.barTicks
        val start = if (_scalePreview.value) previewReturnTick else p.playhead
        previewReturnTick = start
        val preset = Presets.byId(src?.presetId) ?: Presets.byId("wind.ney") ?: Presets.defaultInstrument
        audio.overlay = { src0 ->
            val proj = transform?.invoke(src0) ?: src0
            val t = Track(id = "scale-preview", name = "preview", type = TrackType.INSTRUMENT, slot = slot, presetId = preset.id,
                params = preset.toParamMap() + (TrackParam.TUNED.name to 1f),
                clips = listOf(Clip("scale-preview-clip", ClipKind.MIDI, start, length, notes = notes)))
            proj.copy(tracks = proj.tracks.map { it.withParam(TrackParam.MUTE, 1f) } + t, loopEnabled = loop, loopStart = start, loopEnd = start + length)
        }
        audio.resync()
        if (!audio.isRunning) audio.start()
        audio.flush()
        audio.play(start, 0)
        _scalePreview.value = true
    }

    // ------------------------------------------------------------------ live playing
    private val liveSlot: Int? get() = (selectedTrack ?: _project.value?.tracks?.firstOrNull { it.armed })?.slot
    fun noteOn(note: Int, velocity: Float) { liveSlot?.let { audio.noteOn(it, note, velocity) } }
    fun noteOff(note: Int) { liveSlot?.let { audio.noteOff(it, note) } }
    fun liveBend(semis: Float) { liveSlot?.let { audio.bend(it, semis) } }
    fun liveExpression(v: Float) { liveSlot?.let { audio.expression(it, v) } }
    fun liveMod(v: Float) { liveSlot?.let { audio.mod(it, v) } }
    fun liveSustain(on: Boolean) { liveSlot?.let { audio.sustain(it, on) } }
    /** Ornaments while playing: trill toward the next note of the scale (in tuned semitones), vibrato depth, slide time. */
    fun liveTrill(semis: Float) { liveSlot?.let { audio.trill(it, semis) } }
    fun liveVibrato(depth: Float) { liveSlot?.let { audio.vibrato(it, depth) } }
    fun liveSlide(seconds: Float) { liveSlot?.let { audio.slide(it, seconds) } }
    fun noteOnSlot(slot: Int, note: Int, v: Float) = audio.noteOn(slot, note, v)
    fun noteOffSlot(slot: Int, note: Int) = audio.noteOff(slot, note)

    // ------------------------------------------------------------------ recording
    private var recFile: String? = null
    private var recSampleId = -1
    private var recTrackId: String? = null
    private var pollJob: Job? = null
    private val midiEvents = ArrayList<Triple<Long, Int, Float>>()  // tick, note | on<<8, velocity
    private val bandEvents = HashMap<Int, ArrayList<Triple<Long, Int, Float>>>()   // band slot -> events
    private val liveEvents = ArrayList<Triple<Long, Int, Float>>()   // the Play screen's melody (slot 55)
    private val chordEvents = ArrayList<ChordMark>()   // the band's chords during a take (chord track)
    private var takeStyleId: String? = null
    private var takeVariation = 0

    /** Target track for recording: the armed one, otherwise the selected one. */
    fun recordTarget(): Track? = _project.value?.tracks?.firstOrNull { it.armed } ?: selectedTrack

    /**
     * Records. [fromPlayScreen]: a take of the Play screen (band parts and the melody become new tracks;
     * no target track needed). Over the open song it starts at the playhead, otherwise after the song's
     * last bar, so earlier material is never overwritten.
     */
    fun startRecording(fromPlayScreen: Boolean = false) {
        val p = _project.value ?: return
        val t: Track? = if (fromPlayScreen) null else (recordTarget() ?: run { toast(R.string.msg_select_track); return })
        if (!audio.isRunning) audio.start()
        recTrackId = t?.id
        val start = if (!fromPlayScreen || perform.songMode) p.playhead
            else if (p.tracks.none { it.clips.isNotEmpty() }) 0L else ((p.contentEnd() + p.barTicks - 1) / p.barTicks) * p.barTicks
        if (fromPlayScreen && !perform.songMode) seek(start)
        if (t?.type == TrackType.AUDIO) {
            audio.setInputEnabled(true)
            val id = p.nextSampleId
            val rel = "audio/rec-${System.currentTimeMillis()}.wav"
            repo.audioDir(p.id)
            val path = File(repo.dir(p.id), rel).absolutePath
            val comp = audio.recordingCompensationFrames()
            repo.writeMarker(p.id, RecordingMarker(rel, t.id, start, id, comp))
            if (!NativeEngine.nativeStartRecording(path, start.toDouble())) { repo.clearMarker(p.id); toast(R.string.msg_record_failed); return }
            recFile = rel; recSampleId = id
            if (p.loopEnabled) NativeEngine.nativeSetLoop(false, 0, 0)   // takes record linearly
            AudioService.start(app(), recording = prefs.keepRecordingScreenOff)
            _ui.update { it.copy(rec = RecState.AUDIO, recStartTick = start) }
        } else {
            discardRecorded()
            midiEvents.clear(); bandEvents.clear(); liveEvents.clear(); _recordedCount.value = 0
            synchronized(chordEvents) {
                chordEvents.clear()
                // the take starts on the chord the band holds now
                arranger.ui.value.chord?.let { c -> chordEvents += chordMark(start, c) }
            }
            takeStyleId = (arranger as? studio.nigun.arranger.ArrangerControllerImpl)?.style?.id
            takeVariation = arranger.ui.value.variation
            if (prefs.punch && p.loopEnabled) NativeEngine.nativeSetLoop(false, 0, 0)   // punch: play through, keep only the region
            NativeEngine.nativeSetMidiRecording(true)
            _ui.update { it.copy(rec = RecState.MIDI, recStartTick = start) }
            pollJob = viewModelScope.launch { while (isActive) { pollMidi(); delay(40) } }
            if (arranger.ui.value.running == 1 || (fromPlayScreen && !perform.songMode)) {
                // on the Play screen with the band stopped, the song starts together with the band's Start
                // the band is playing: the song starts on its next bar line, so the take lines up with it
                audio.flush()
                arranger.linkTransport(start)
                return
            }
        }
        audio.flush()
        audio.play(start, p.countInBars)
    }

    private val tBuf = LongArray(512); private val pBuf = IntArray(512); private val vBuf = FloatArray(512)
    /** Drains everything the engine recorded (in 512-event chunks), so nothing is left for the next take. */
    private fun pollMidi() {
        while (pollMidiChunk() == tBuf.size) { /* more waiting */ }
    }
    /** Throws away events left in the engine's queue (from before this take). */
    private fun discardRecorded() { while (NativeEngine.nativePollRecorded(tBuf, pBuf, vBuf) == tBuf.size) { } }
    private fun pollMidiChunk(): Int {
        val n = NativeEngine.nativePollRecorded(tBuf, pBuf, vBuf)
        for (i in 0 until n) {
            val ev = Triple(tBuf[i], ((pBuf[i] shr 8) and 0x7F) or (((pBuf[i] shr 16) and 1) shl 8), vBuf[i])
            val slot = pBuf[i] and 0xFF
            // band parts are kept apart (one new track each on Stop); everything else is the target track's
            when {
                slot >= studio.nigun.arranger.ArrangerApi.FIRST_SLOT -> bandEvents.getOrPut(slot) { ArrayList() } += ev
                slot == studio.nigun.arranger.ArrangerApi.LIVE_SLOT -> liveEvents += ev
                else -> midiEvents += ev
            }
        }
        if (n > 0) _recordedCount.value = (midiEvents + liveEvents).count { (it.second shr 8) == 1 }
        return n
    }

    fun stopRecording() {
        val p = _project.value ?: return
        val state = _ui.value.rec
        val endTick = audio.position.toLong()
        audio.stopTransport()
        _ui.update { it.copy(rec = RecState.IDLE) }
        val trackId = recTrackId
        when (state) {
            RecState.AUDIO -> {
                val res = NativeEngine.nativeStopRecording()
                AudioService.stop(app())
                if (p.loopEnabled) NativeEngine.nativeSetLoop(true, p.loopStart, p.loopEnd)
                val frames = res[0].toLong()
                val comp = repo.readMarker(p.id)?.latencyFrames ?: audio.recordingCompensationFrames()
                val file = recFile ?: run { repo.clearMarker(p.id); return }
                if (trackId == null) { repo.clearMarker(p.id); return }
                if (frames <= comp + 2400) { repo.clearMarker(p.id); File(repo.dir(p.id), file).delete(); toast(R.string.msg_recording_too_short); return }
                repo.syncFile(File(repo.dir(p.id), file))   // the take is on disk whole before the project names it
                val spt = 48000.0 * 60.0 / (p.tempo * PPQ)
                val start = res[1].toLong()
                val full = Clip(newId(), ClipKind.AUDIO, start, ((frames - comp) / spt).toLong(), name = app().getString(R.string.take_name),
                    sampleId = recSampleId, sampleOffset = comp)
                val clip = punchRange(p)?.let { r -> studio.nigun.edit.Takes.slice(full, r.first, r.last, spt) } ?: full
                edit { pp -> pp.copy(samples = pp.samples + SampleRef(recSampleId, file, frames, "take"), nextSampleId = maxOf(pp.nextSampleId, recSampleId + 1))
                    .updateTrack(trackId) { t -> studio.nigun.edit.Takes.land(t, clip, studio.nigun.edit.RecordMode.REPLACE, spt) } }
                saveNow()
                repo.clearMarker(p.id)   // only now: a crash before this point is recovered from the marker
                selectClip(trackId, clip.id)
            }
            RecState.MIDI -> {
                pollJob?.cancel(); pollMidi()
                NativeEngine.nativeSetMidiRecording(false)
                if (prefs.punch && p.loopEnabled) NativeEngine.nativeSetLoop(true, p.loopStart, p.loopEnd)
                if (arranger.ui.value.transportLinked) arranger.linkTransport(-1)
                val bar = p.barTicks
                fun clipOf(notes: List<Note>): Clip {
                    val first = Math.floorDiv(notes.minOf { it.start }, bar) * bar
                    val last = ((notes.maxOf { it.end } + bar - 1) / bar) * bar
                    return Clip(newId(), ClipKind.MIDI, first, maxOf(bar, last - first), name = app().getString(R.string.take_name),
                        notes = notes.map { it.copy(start = it.start - first) })
                }
                val clips = midiTakes(p, midiEvents, endTick)
                val band = bandTracks(endTick, ::clipOf) + melodyTake(endTick, ::clipOf)
                val takeStart = _ui.value.recStartTick
                val marks = synchronized(chordEvents) { chordEvents.filter { it.tick in takeStart..endTick }.also { chordEvents.clear() } }
                    // a chord changed twice at one tick keeps the last; the same chord twice in a row is one mark
                    .let { m -> m.filterIndexed { i, x -> i == m.lastIndex || m[i + 1].tick != x.tick } }
                    .let { m -> m.filterIndexed { i, x -> i == 0 || m[i - 1].copy(tick = x.tick) != x } }
                if (clips.isEmpty() && band.isEmpty()) return
                val mode = runCatching { studio.nigun.edit.RecordMode.valueOf(prefs.recordMode) }.getOrDefault(studio.nigun.edit.RecordMode.REPLACE)
                val spt = 48000.0 * 60.0 / (p.tempo * PPQ)
                edit { pp ->
                    // loop recording: every pass is a take, the last one plays, the others wait in the track's takes
                    var np = if (clips.isNotEmpty() && trackId != null) pp.updateTrack(trackId) { t -> clips.fold(t) { acc, c -> studio.nigun.edit.Takes.land(acc, c, mode, spt) } } else pp
                    val partTracks = HashMap<Int, String>()
                    for ((preset, name, mix, c, part) in band) {
                        val (withTrack, t) = ProjectFactory.addTrack(np, preset, _ui.value.hebrew)
                        np = if (t == null) withTrack else withTrack.updateTrack(t.id) { tt ->
                            mix.entries.fold(tt.copy(name = name.ifBlank { tt.name }, clips = listOf(c))) { acc, (k, v) -> acc.withParam(k, v) }
                        }
                        if (t != null && part >= 0) partTracks[part] = t.id
                    }
                    // the chord track: this take's chords replace what the track had in its range
                    if (marks.isNotEmpty() || partTracks.isNotEmpty()) {
                        val ct = np.chordTrack
                        val kept = ct.marks.filter { it.tick < takeStart || it.tick > endTick }
                        val takes = if (partTracks.isEmpty() || takeStyleId == null) ct.takes
                            else ct.takes + BandTakeRef(takeStyleId!!, takeStart, endTick, partTracks, takeVariation, p.keyRoot, p.scale.name)
                        np = np.copy(chordTrack = ChordTrack((kept + marks).sortedBy { it.tick }, takes))
                    }
                    np
                }
                if (clips.isNotEmpty() && trackId != null) selectClip(trackId, clips.last().id)
            }
            RecState.IDLE -> {}
        }
        if (!prefs.monitoring) audio.setInputEnabled(false)
    }

    /** Punch range: the loop region, when punch is on. */
    private fun punchRange(p: Project): LongRange? = if (prefs.punch && p.loopEnabled && p.loopEnd > p.loopStart) p.loopStart..p.loopEnd else null

    /** Recorded MIDI -> take clips: one per loop pass (or one), bar-aligned, punched and gently quantized if asked. */
    private fun midiTakes(p: Project, events: List<Triple<Long, Int, Float>>, endTick: Long): List<Clip> {
        val punch = punchRange(p)
        val passes = if (p.loopEnabled && punch == null) studio.nigun.edit.Takes.splitPasses(events) else listOf(events)
        val bar = p.barTicks
        return passes.mapNotNull { pass ->
            val passEnd = if (pass === passes.last()) endTick else (if (p.loopEnabled) p.loopEnd else endTick)
            var notes = buildNotes(pass, passEnd)
            if (punch != null) notes = notes.filter { it.start >= punch.first && it.start < punch.last }.map { it.copy(length = minOf(it.length, punch.last - it.start)) }
            notes = studio.nigun.edit.Takes.gentleQuantize(notes, PPQ / 4L, prefs.recQuantize)
            if (notes.isEmpty()) return@mapNotNull null
            val first = punch?.first ?: (Math.floorDiv(notes.minOf { it.start }, bar) * bar)
            val last = punch?.last ?: (((notes.maxOf { it.end } + bar - 1) / bar) * bar)
            Clip(newId(), ClipKind.MIDI, first, maxOf(if (punch != null) 1L else bar, last - first), name = app().getString(R.string.take_name),
                notes = notes.map { it.copy(start = it.start - first) })
        }
    }

    /** Puts an earlier take back on the timeline (what it covers becomes a take). */
    fun useTake(trackId: String, takeId: String) {
        val p = _project.value ?: return
        val spt = 48000.0 * 60.0 / (p.tempo * PPQ)
        edit { pp -> pp.updateTrack(trackId) { t -> studio.nigun.edit.Takes.use(t, takeId, spt) } }
    }
    fun deleteTake(trackId: String, takeId: String) = edit { pp -> pp.updateTrack(trackId) { t -> t.copy(takes = t.takes.filter { it.id != takeId }) } }

    private data class BandTake(val preset: Preset, val name: String, val mix: Map<TrackParam, Float>, val clip: Clip, val part: Int = -1)
    /** The band parts that played during a take, each as a new track with the part's sound and its notes. */
    private fun bandTracks(end: Long, clipOf: (List<Note>) -> Clip): List<BandTake> {
        val style = (arranger as? studio.nigun.arranger.ArrangerControllerImpl)?.style ?: return emptyList()
        val h = _ui.value.hebrew
        return bandEvents.toSortedMap().mapNotNull { (slot, ev) ->
            val part = style.parts.getOrNull(slot - studio.nigun.arranger.ArrangerApi.FIRST_SLOT) ?: return@mapNotNull null
            val notes = buildNotes(ev, end)
            if (notes.isEmpty()) return@mapNotNull null
            val preset = Presets.byId(part.presetId) ?: Presets.defaultInstrument
            BandTake(preset, if (h) part.nameHe else part.nameEn, studio.nigun.arranger.BandMix.partMix(style, part, preset.params), clipOf(notes), slot - studio.nigun.arranger.ArrangerApi.FIRST_SLOT)
        }.also { bandEvents.clear() }
    }

    /** What the Play screen's right hand played (engine slot 55): a track of its own with the melody instrument. */
    private fun melodyTake(end: Long, clipOf: (List<Note>) -> Clip): List<BandTake> {
        val notes = buildNotes(liveEvents, end).also { liveEvents.clear() }
        if (notes.isEmpty()) return emptyList()
        val preset = Presets.byId(perform.melodyPresetId) ?: Presets.defaultInstrument
        return listOf(BandTake(preset, preset.name(_ui.value.hebrew), mapOf(TrackParam.SEND_A to studio.nigun.arranger.BandMix.MELODY_SEND_A,
            TrackParam.VOLUME_DB to studio.nigun.arranger.BandMix.MELODY_FRONT_DB), clipOf(notes)))
    }

    private fun buildNotes(ev: List<Triple<Long, Int, Float>>, end: Long): List<Note> {
        val open = HashMap<Int, Pair<Long, Float>>()
        val out = ArrayList<Note>()
        for ((tick, packed, vel) in ev.sortedBy { it.first }) {
            val note = packed and 0xFF
            val on = (packed shr 8) == 1
            if (on) {
                open[note]?.let { (s, v) -> out += Note(note, s, maxOf(30, tick - s), v) }
                open[note] = tick to vel
            } else open.remove(note)?.let { (s, v) -> out += Note(note, s, maxOf(30, tick - s), v) }
        }
        open.forEach { (note, sv) -> out += Note(note, sv.first, maxOf(30, end - sv.first), sv.second) }
        return out.sortedBy { it.start }
    }

    // ------------------------------------------------------------------ chord track
    private fun chordMark(tick: Long, c: studio.nigun.arranger.Chord?, maqam: String? = null): ChordMark =
        if (c == null) ChordMark(tick, -1, "NONE") else ChordMark(tick, c.root, c.type.name, if (c.bass != c.root) c.bass else -1, maqam)

    /**
     * The band took chord [c] (a chord button, the left hand, the taqsim drone; null = let go): while a
     * take records, it goes into the chord track at the song position the band switched at.
     */
    fun recordBandChord(c: studio.nigun.arranger.Chord?, maqam: String? = null, onBarLine: Boolean = false) {
        if (_ui.value.rec != RecState.MIDI) return
        val start = _ui.value.recStartTick
        var tick = maxOf(start, audio.position.toLong())
        // a modulation lands on the band's bar line (the take starts on one); it is reported a little after
        val bar = _project.value?.barTicks ?: 0L
        if (onBarLine && bar > 0) tick = start + (tick - start) / bar * bar
        synchronized(chordEvents) { chordEvents += chordMark(tick, c, maqam) }
    }

    /** Replaces the chord track's chords (the chord track editor); kept in time order. */
    fun setChordMarks(marks: List<ChordMark>) = edit { it.copy(chordTrack = it.chordTrack.copy(marks = marks.sortedBy { m -> m.tick })) }

    /**
     * Arranges the band of every recorded take again from the (edited) chord track: the same style, the same
     * part tracks, through the same engine code as the Play screen (offline). Returns the takes re-arranged.
     */
    fun rearrangeBandFromChords(): Int {
        val p = _project.value ?: return 0
        var np = p
        var done = 0
        for (take in p.chordTrack.takes) {
            val style = studio.nigun.arranger.StyleLibrary.byId(take.styleId) ?: continue
            val notes = studio.nigun.arranger.ChordTrackArranger.arrange(p, take, style) ?: continue
            for ((part, trackId) in take.parts) {
                val ns = notes[part].orEmpty()
                np = np.updateTrack(trackId) { t ->
                    val keep = t.clips.filter { it.end <= take.start || it.start >= take.end }
                    t.copy(clips = (keep + Clip(newId(), ClipKind.MIDI, take.start, take.end - take.start, name = t.name, notes = ns)).sortedBy { it.start })
                }
            }
            done++
        }
        if (done > 0) edit { np }
        return done
    }

    fun toggleRecord(fromPlayScreen: Boolean = false) { if (_ui.value.rec == RecState.IDLE) startRecording(fromPlayScreen) else stopRecording() }

    // ------------------------------------------------------------------ audio clip processing
    private val _busy = MutableStateFlow(false)
    val busy: StateFlow<Boolean> = _busy

    private fun sampleFile(p: Project, id: Int): File? = p.samples.firstOrNull { it.id == id }?.let { File(repo.dir(p.id), it.file) }

    /** op 0 = noise reduction(a = amount), op 1 = pitch correction(a = strength). Always from the original take. */
    fun processAudioClip(trackId: String, clipId: String, op: Int, amount: Float) =
        if (op == 0) processClip(trackId, clipId) { src, out -> NativeEngine.nativeProcessFile(0, src.absolutePath, out.absolutePath, amount, 0f, 0f, 0f) }
        else correctVocal(trackId, clipId, amount, 25f, 0f)

    /** What the last pitch correction did (notes found, mean distance from the degrees before / after), for the clip editor. */
    private val _vocalReport = MutableStateFlow<studio.nigun.edit.VocalTools.Report?>(null)
    val vocalReport: StateFlow<studio.nigun.edit.VocalTools.Report?> = _vocalReport

    /**
     * Pitch correction into the project's maqam or scale (engine/Vocal.cpp): [amount] 0..1, [speedMs] retune time
     * (0 = hard), [vibrato] 0..1 of the singer's own vibrato kept. Always from the original take; revert restores it.
     */
    fun correctVocal(trackId: String, clipId: String, amount: Float, speedMs: Float, vibrato: Float) {
        val p = _project.value ?: return
        processClip(trackId, clipId) { src, out ->
            studio.nigun.edit.VocalTools.correct(p, src, out, amount, speedMs, vibrato)?.also { _vocalReport.value = it } != null
        }
    }

    private fun processClip(trackId: String, clipId: String, op: (File, File) -> Boolean) {
        val p = _project.value ?: return
        val clip = p.track(trackId)?.clips?.firstOrNull { it.id == clipId } ?: return
        val srcId = if (clip.originalSampleId >= 0) clip.originalSampleId else clip.sampleId
        val src = sampleFile(p, srcId) ?: return
        _busy.value = true
        viewModelScope.launch(kotlinx.coroutines.Dispatchers.IO) {
            val rel = "audio/proc-${System.currentTimeMillis()}.wav"
            val out = File(repo.dir(p.id), rel)
            val ok = runCatching { op(src, out) }.getOrDefault(false)
            withContext(kotlinx.coroutines.Dispatchers.Main) {
                _busy.value = false
                if (!ok) { toast(R.string.msg_record_failed); return@withContext }
                val cur = _project.value ?: return@withContext
                val id = cur.nextSampleId
                val frames = cur.samples.firstOrNull { it.id == srcId }?.frames ?: 0
                edit { pp -> pp.copy(samples = pp.samples + SampleRef(id, rel, frames, "processed"), nextSampleId = id + 1)
                    .updateTrack(trackId) { t -> t.copy(clips = t.clips.map { if (it.id == clipId) it.copy(sampleId = id, originalSampleId = srcId) else it }) } }
            }
        }
    }

    /**
     * A harmony voice from a vocal clip: a new audio track under it with the same clip placement, the voice
     * moved by the scale's own interval note by note (formants kept), panned to one side and 5 dB down.
     * Made from the clip as it is now (corrected, if it was).
     */
    fun addHarmony(trackId: String, clipId: String, h: studio.nigun.edit.VocalTools.Harmony) {
        val p = _project.value ?: return
        val track = p.track(trackId) ?: return
        val clip = track.clips.firstOrNull { it.id == clipId } ?: return
        val src = sampleFile(p, clip.sampleId) ?: return
        if (p.freeSlot() == null) { toast(R.string.msg_track_limit); return }
        _busy.value = true
        viewModelScope.launch(kotlinx.coroutines.Dispatchers.IO) {
            val rel = "audio/harmony-${h.name.lowercase()}-${System.currentTimeMillis()}.wav"
            val ok = runCatching { studio.nigun.edit.VocalTools.harmonize(p, src, File(repo.dir(p.id), rel), h) }.getOrDefault(false)
            withContext(kotlinx.coroutines.Dispatchers.Main) {
                _busy.value = false
                if (!ok) { toast(R.string.msg_record_failed); return@withContext }
                val cur = _project.value ?: return@withContext
                val name = app().getString(harmonyLabel(h)) + " · " + track.name
                val t = ProjectFactory.audioTrack(cur, name) ?: run { toast(R.string.msg_track_limit); return@withContext }
                val id = cur.nextSampleId
                val frames = cur.samples.firstOrNull { it.id == clip.sampleId }?.frames ?: 0
                val pan = if (h == studio.nigun.edit.VocalTools.Harmony.THIRD_UP || h == studio.nigun.edit.VocalTools.Harmony.FOURTH_DOWN) -0.45f else 0.45f
                val ht = t.copy(color = track.color, clips = listOf(clip.copy(id = newId(), sampleId = id, originalSampleId = -1, name = name)))
                    .withParam(TrackParam.PAN, pan).withParam(TrackParam.VOLUME_DB, track.param(TrackParam.VOLUME_DB) - 5f)
                    .withParam(TrackParam.SEND_A, track.param(TrackParam.SEND_A)).withParam(TrackParam.SEND_B, track.param(TrackParam.SEND_B))
                edit { pp ->
                    val i = pp.tracks.indexOfFirst { it.id == trackId }
                    pp.copy(samples = pp.samples + SampleRef(id, rel, frames, name), nextSampleId = id + 1,
                        tracks = pp.tracks.toMutableList().apply { add((i + 1).coerceIn(0, size), ht) })
                }
            }
        }
    }
    fun revertAudioClip(trackId: String, clipId: String) = updateClip(trackId, clipId) { if (it.originalSampleId >= 0) it.copy(sampleId = it.originalSampleId, originalSampleId = -1) else it }
    fun normalizeClip(trackId: String, clipId: String) {
        val clip = _project.value?.track(trackId)?.clips?.firstOrNull { it.id == clipId } ?: return
        val peak = NativeEngine.nativeSamplePeak(clip.sampleId)
        if (peak > 1e-4f) updateClip(trackId, clipId) { it.copy(gainDb = (-1f - 20f * kotlin.math.log10(peak)).coerceIn(-24f, 24f)) }
    }

    // ------------------------------------------------------------------ sampler
    private val _samplerRec = MutableStateFlow(false)
    val samplerRecording: StateFlow<Boolean> = _samplerRec
    private var samplerRel: String? = null

    fun startSamplerRecording() {
        val p = _project.value ?: return
        if (!audio.isRunning) audio.start()
        audio.setInputEnabled(true)
        val rel = "audio/sample-${System.currentTimeMillis()}.wav"
        repo.audioDir(p.id)
        if (!NativeEngine.nativeStartRecording(File(repo.dir(p.id), rel).absolutePath, -1e18)) { toast(R.string.msg_record_failed); return }
        samplerRel = rel
        _samplerRec.value = true
    }
    fun stopSamplerRecording(trackId: String) {
        if (!_samplerRec.value) return
        _samplerRec.value = false
        val res = NativeEngine.nativeStopRecording()
        if (!prefs.monitoring) audio.setInputEnabled(false)
        val rel = samplerRel ?: return
        val frames = res[0].toLong()
        if (frames < 2400) { toast(R.string.msg_recording_too_short); return }
        assignSample(trackId, rel, frames, "sample")
    }
    /** Puts a WAV (already inside the project folder) on a sampler track, with 8 equal slices. */
    fun assignSample(trackId: String, rel: String, frames: Long, name: String) {
        val p = _project.value ?: return
        val id = p.nextSampleId
        edit { pp -> pp.copy(samples = pp.samples + SampleRef(id, rel, frames, name), nextSampleId = id + 1)
            .updateTrack(trackId) { t -> t.copy(samplerSampleId = id, slices = List(8) { it / 8f })
                .withParam(TrackParam.K1, 0f).withParam(TrackParam.K2, 1f) } }
    }
    /** Imported files keep their native rate on disk; the frame count is converted to 48 kHz. */
    fun assignImported(trackId: String, rel: String, rawFrames: Long, name: String) {
        val p = _project.value ?: return
        val frames = framesAt48k(File(repo.dir(p.id), rel), rawFrames)
        assignSample(trackId, rel, frames, name)
    }
    fun importAudioClip(trackId: String, rel: String, rawFrames: Long, name: String) {
        val p = _project.value ?: return
        val frames = framesAt48k(File(repo.dir(p.id), rel), rawFrames)
        val id = p.nextSampleId
        val spt = 48000.0 * 60.0 / (p.tempo * PPQ)
        val clip = Clip(newId(), ClipKind.AUDIO, p.playhead, (frames / spt).toLong(), name = name, sampleId = id)
        edit { pp -> pp.copy(samples = pp.samples + SampleRef(id, rel, frames, name), nextSampleId = id + 1)
            .updateTrack(trackId) { t -> t.copy(clips = t.clips + clip) } }
        selectClip(trackId, clip.id)
    }
    private fun framesAt48k(f: File, raw: Long): Long = runCatching {
        val b = ByteArray(28); f.inputStream().use { it.read(b) }
        val rate = java.nio.ByteBuffer.wrap(b, 24, 4).order(java.nio.ByteOrder.LITTLE_ENDIAN).int
        if (rate in 8000..384000) raw * 48000L / rate else raw
    }.getOrDefault(raw)

    fun setSlices(trackId: String, slices: List<Float>) = edit { it.updateTrack(trackId) { t -> t.copy(slices = slices.sorted()) } }
    fun autoSlice(trackId: String, max: Int) {
        val t = _project.value?.track(trackId) ?: return
        audio.flush()
        val s = NativeEngine.nativeDetectSlices(t.samplerSampleId, max)
        if (s.isNotEmpty()) setSlices(trackId, s.toList())
    }

    // ------------------------------------------------------------------ composer
    fun compose(settings: ComposeSettings, asNewProject: Boolean) {
        val c = Composer.compose(settings)
        val h = _ui.value.hebrew
        if (asNewProject) {
            val now = System.currentTimeMillis()
            val name = app().getString(R.string.composed_name, app().getString(genreLabel(settings.genre)))
            val p = ProjectFactory.fromComposition(Project(id = newId(), name = name, createdAt = now, modifiedAt = now), c, h, true)
            repo.save(p); refreshProjects(); openProject(p.id)
        } else {
            edit { ProjectFactory.fromComposition(it, c, h, false) }
        }
        seek(0)
    }
    fun vary(role: Role) {
        val meta = _project.value?.composer ?: return
        edit { ProjectFactory.applyVariation(it, role, Composer.vary(meta, role)) }
    }

    // ------------------------------------------------------------------ lifecycle
    fun onAppBackground() {
        saveNow()
        _project.value?.let { snapshotAsync(it, studio.nigun.data.ProjectHistory.Reason.SESSION) }
        val recording = _ui.value.rec != RecState.IDLE
        if (recording && prefs.keepRecordingScreenOff) return
        if (recording) stopRecording()
        if (audio.playing && prefs.backgroundPlayback) { AudioService.start(app(), recording = false); return }
        audio.stopTransport()
        arranger.panic()
        audio.allNotesOff()
        audio.stop()   // release the audio device and the CPU while in the background
    }
    fun onAppForeground() {
        if (!audio.isRunning) audio.start(audio.inputOn || prefs.monitoring)
        if (_ui.value.rec == RecState.IDLE) AudioService.stop(app())
        audio.refreshInfo()
    }

    override fun onCleared() { saveNow(); super.onCleared() }
}

fun harmonyLabel(h: studio.nigun.edit.VocalTools.Harmony): Int = when (h) {
    studio.nigun.edit.VocalTools.Harmony.THIRD_UP -> R.string.harm_third_up
    studio.nigun.edit.VocalTools.Harmony.THIRD_DOWN -> R.string.harm_third_down
    studio.nigun.edit.VocalTools.Harmony.FOURTH_DOWN -> R.string.harm_fourth_down
    studio.nigun.edit.VocalTools.Harmony.ISON -> R.string.harm_ison
}

fun genreLabel(g: studio.nigun.composer.Genre): Int = when (g) {
    studio.nigun.composer.Genre.POP -> R.string.genre_pop
    studio.nigun.composer.Genre.ROCK -> R.string.genre_rock
    studio.nigun.composer.Genre.HIPHOP -> R.string.genre_hiphop
    studio.nigun.composer.Genre.EDM -> R.string.genre_edm
    studio.nigun.composer.Genre.LOFI -> R.string.genre_lofi
    studio.nigun.composer.Genre.BALLAD -> R.string.genre_ballad
    studio.nigun.composer.Genre.MIZRAHI -> R.string.genre_mizrahi
    studio.nigun.composer.Genre.JAZZ -> R.string.genre_jazz
    studio.nigun.composer.Genre.REGGAETON -> R.string.genre_reggaeton
    studio.nigun.composer.Genre.CINEMATIC -> R.string.genre_cinematic
    studio.nigun.composer.Genre.ARABIC -> R.string.genre_arabic
    studio.nigun.composer.Genre.HASIDIC -> R.string.genre_hasidic
}
