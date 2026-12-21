package studio.nigun.audio

import android.app.ActivityManager
import android.content.BroadcastReceiver
import android.content.ComponentCallbacks2
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.res.Configuration
import android.media.AudioAttributes
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.os.Handler
import android.os.Looper
import java.io.File
import java.util.concurrent.Executors
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import studio.nigun.BuildConfig
import studio.nigun.data.Prefs
import studio.nigun.instruments.SampleSetIds
import studio.nigun.model.Project
import studio.nigun.model.SnapshotEncoder
import studio.nigun.model.Track

/**
 * Owns the native engine's lifecycle and keeps it in sync with the project:
 *  - structure (clips, notes, automation, time signature) is sent as an encoded snapshot only
 *    when it actually changed (reference comparison of the immutable lists)
 *  - parameters (faders, knobs, effects) are sent individually and only when changed
 *  - audio samples are loaded/freed as the project's sample list changes
 * It also reacts to the outside world: audio focus (calls), headphones unplugged, output device
 * changes (USB-C / Bluetooth) by re-opening the stream on the new device.
 */
class AudioController(private val context: Context, private val prefs: Prefs) {
    private val am = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    private val main = Handler(Looper.getMainLooper())
    private val worker = Executors.newSingleThreadExecutor { r -> Thread(r, "nigun-sync").apply { priority = Thread.NORM_PRIORITY } }

    /**
     * The running stream and the engine's load. cpuLoad is the smoothed share of each audio callback's
     * period spent rendering (1 = the whole period: glitches), cpuPeak the worst callback of the last
     * second. The sample-memory fields are refreshed off the UI thread every 2 s.
     */
    data class StreamInfo(
        val running: Boolean = false, val sampleRate: Int = 0, val burst: Int = 0, val bufferFrames: Int = 0,
        val latencyMs: Float = -1f, val xruns: Int = 0, val inputOpen: Boolean = false, val exclusive: Boolean = false,
        val aaudio: Boolean = false, val cpuLoad: Float = 0f, val inputLatencyMs: Float = -1f, val voices: Int = 0,
        val outputName: String = "",
        /** AAudio's MMAP path (no system mixer in between): the lowest latency the phone offers. */
        val mmap: Boolean = false,
        val cpuPeak: Float = 0f,
        /** The CPU performance hint (ADPF) was requested for the audio thread. */
        val perfHint: Boolean = false,
        /** Voices faded out because a track wanted more than 64 at once (since the app started). */
        val voicesStolen: Int = 0,
        /** Notes played by the light stand-in sound because their sample pack was still loading. */
        val standInNotes: Int = 0,
        val packsLoading: Int = 0,
        /** PCM of the loaded sample packs (mapped from the cache file; most of it is not in RAM). */
        val samplePcmMb: Float = 0f,
        /** Of it, in RAM for the app now. */
        val sampleRamMb: Float = -1f,
        /** The whole app's resident memory (RSS). */
        val appRamMb: Float = -1f,
    )

    /** One sample pack: 0 not loaded, 1 loading, 2 ready, -1 failed; progress 0..1 while loading. */
    data class PackStatus(val state: Int, val progress: Float)

    /**
     * Loading state of the sample packs, for the UI. Show a small "loading <instrument>" indicator with
     * [progress] while [loading] contains the pack of an instrument on screen; [firstDecode] is true when
     * a pack is decoded for the first time after install or update (a few seconds; afterwards packs map
     * in milliseconds). A note played meanwhile is NOT silent: a light stand-in plays it and hands over to
     * the recording as soon as it is there.
     */
    data class SampleLoadState(
        val packs: Map<Int, PackStatus> = emptyMap(),
        val loading: Set<Int> = emptySet(),
        val progress: Float = 1f,
        val firstDecode: Boolean = false,
    ) {
        val busy: Boolean get() = loading.isNotEmpty()
        fun ready(pack: Int) = pack <= 0 || packs[pack]?.state == 2
    }

    private val _sampleLoading = MutableStateFlow(SampleLoadState())
    val sampleLoading: StateFlow<SampleLoadState> = _sampleLoading
    @Volatile private var sampleMem = Triple(0f, -1f, -1f)   // pcm, in RAM, app RSS (MB)
    @Volatile private var memAt = -1L   // uptime of the last memory read; -1 = read at the next refresh

    private val _info = MutableStateFlow(StreamInfo())
    val info: StateFlow<StreamInfo> = _info
    private val _interruptions = MutableStateFlow(0)
    /** Increments when playback was stopped by the system (call, headphones unplugged). */
    val interruptions: StateFlow<Int> = _interruptions

    var onInterrupted: (() -> Unit)? = null

    // ------------------------------------------------------------------ output profile
    private val _outputProfile = MutableStateFlow(runCatching { OutputProfile.valueOf(prefs.outputProfile) }.getOrDefault(OutputProfile.AUTO))
    /** The user's choice: AUTO (follow the output device, the default), SPEAKER or HEADPHONES. */
    val outputProfile: StateFlow<OutputProfile> = _outputProfile
    private val _activeProfile = MutableStateFlow(OutputProfile.HEADPHONES)
    /** What the engine plays with now (SPEAKER or HEADPHONES): the choice, or AUTO resolved by the device. */
    val activeProfile: StateFlow<OutputProfile> = _activeProfile

    /** Overrides (or returns to AUTO) the output profile; remembered across launches. */
    fun setOutputProfile(p: OutputProfile) {
        prefs.outputProfile = p.name
        _outputProfile.value = p
        applyOutputProfile()
    }

    private fun currentOutputTypes(): List<Int> = am.getDevices(AudioManager.GET_DEVICES_OUTPUTS).map { it.type }

    /** Resolves the profile from the connected outputs and sends it to the engine (cross-faded there, 60 ms). */
    private fun applyOutputProfile() {
        val resolved = OutputProfile.resolve(_outputProfile.value, currentOutputTypes())
        _activeProfile.value = resolved
        if (!created) return
        val v = OutputProfile.engineValue(resolved)
        NativeEngine.nativeSetMasterParam(MasterParam.OUTPUT_PROFILE.id, v)
        lastMaster?.set(MasterParam.OUTPUT_PROFILE.id, v)
    }
    private var inputEnabled = false
    private var created = false

    private fun ensureCreated() {
        if (created) return
        studio.nigun.StartupTrace.section("engine.create") { NativeEngine.nativeCreate() }
        // Sample packs: decoded once into a PCM cache on internal storage and mapped from there (a new
        // app build decodes again). After the first start every pack maps in about a millisecond, so all
        // of them are preloaded in the background, at low priority: a pack a track asks for goes first.
        val cache = File(context.cacheDir, "samples").apply { mkdirs() }
        NativeEngine.nativeSetSampleCache(cache.absolutePath, buildTag())
        (context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager)?.let { am ->
            val mi = ActivityManager.MemoryInfo()
            am.getMemoryInfo(mi)
            // only used when the cache cannot be written (packs then live in the heap)
            if (mi.totalMem > 0) NativeEngine.nativeSetSampleBudget(maxOf(256L shl 20, mi.totalMem / 8))
        }
        studio.nigun.StartupTrace.section("engine.assets") { NativeEngine.nativeInitAssets(context.assets, null) }
        created = true
        registerCallbacks()
        preload(SampleSetIds.all, urgent = false)
        applyOutputProfile()
    }

    private fun buildTag(): String {
        val updated = runCatching { context.packageManager.getPackageInfo(context.packageName, 0).lastUpdateTime }.getOrDefault(0L)
        return "${BuildConfig.VERSION_CODE}-$updated"
    }

    // ------------------------------------------------------------------ sample packs
    /**
     * Loads sample packs ahead of use: the current instrument and the band (urgent), likely next ones
     * (urgent = false: background, low priority). Cheap when they are loaded already. The UI can call
     * this when an instrument or style is highlighted, before it is chosen.
     */
    fun preload(packs: Collection<Int>, urgent: Boolean = true) {
        ensureCreated()
        var mask = 0
        for (id in packs) if (id in 1..31) {
            if (urgent) NativeEngine.nativeRequestSampleSet(id) else mask = mask or (1 shl id)
        } else if (id in studio.nigun.audio.sampler.UserInstruments.FIRST_ID..studio.nigun.audio.sampler.UserInstruments.LAST_ID) {
            NativeEngine.nativeRequestSampleSet(id)   // an instrument the player built: loads in milliseconds once decoded
        }
        if (mask != 0) NativeEngine.nativePreloadSampleSets(mask)
        pollLoadingSoon()
    }

    private val loadingPoll = Runnable { refreshLoading() }
    private fun pollLoadingSoon(delayMs: Long = 50) { main.removeCallbacks(loadingPoll); main.postDelayed(loadingPoll, delayMs) }

    /** Reads every pack's state now (cheap) and keeps polling every 100 ms while any is loading. */
    fun refreshLoading(): SampleLoadState {
        if (!created) return _sampleLoading.value
        val st = IntArray(32); val pr = FloatArray(32)
        NativeEngine.nativeSampleSetStates(st, pr)
        val packs = HashMap<Int, PackStatus>()
        val loading = HashSet<Int>()
        var sum = 0f
        for (id in 1 until 32) {
            if (SampleSetIds.asset(id).isEmpty() && st[id] == 0) continue
            packs[id] = PackStatus(st[id], pr[id])
            if (st[id] == 1) { loading += id; sum += pr[id] }
        }
        startupPack?.let { w -> if (w <= 0 || st.getOrElse(w) { 2 } == 2 || st.getOrElse(w) { 0 } < 0) { studio.nigun.StartupTrace.markMelodyReady(); startupPack = null } }
        val prev = _sampleLoading.value
        val first = loading.isNotEmpty() && (prev.firstDecode && prev.loading.any { it in loading } ||
            loading.any { !NativeEngine.nativeSampleSetCached(it) })
        val state = SampleLoadState(packs, loading, if (loading.isEmpty()) 1f else sum / loading.size, first)
        _sampleLoading.value = state
        if (startupPack != null && studio.nigun.StartupTrace.sinceStart() > 120_000) startupPack = null   // stop watching (never loaded)
        if (state.busy || startupPack != null) pollLoadingSoon(100)
        return state
    }

    @Volatile private var startupPack: Int? = null
    /** Startup milestone: notes when sample pack [pack] (0 = a model, nothing to load) is ready to play (StartupTrace.melodyReadyMs). */
    fun watchStartupPack(pack: Int) {
        if (pack <= 0 || pack >= 32) { studio.nigun.StartupTrace.markMelodyReady(); return }
        startupPack = pack
        refreshLoading()
        if (startupPack != null) pollLoadingSoon(20)
    }

    /** Android's onTrimMemory: packs no track uses are unloaded, the cold parts of the others dropped. */
    fun trimMemory(level: Int) {
        if (!created) return
        worker.execute {
            val freed = NativeEngine.nativeTrimMemory(level)
            if (freed > 0) android.util.Log.i("Nigun", "trim($level): released ${freed shr 20} MB of samples")
            memAt = -1L
            main.post { refreshLoading() }
        }
    }

    // ------------------------------------------------------------------ stream
    fun start(withInput: Boolean = inputEnabled) {
        ensureCreated()
        inputEnabled = withInput
        val ok = studio.nigun.StartupTrace.section("engine.stream") { NativeEngine.nativeStart(withInput, prefs.bufferBursts, 0) }
        refreshInfo()
        if (ok) studio.nigun.StartupTrace.markSoundReady()
        if (!ok) android.util.Log.e("Nigun", "audio stream failed to start")
    }

    fun stop() { if (created) NativeEngine.nativeStop(); refreshInfo() }
    val isRunning get() = created && NativeEngine.nativeIsRunning()

    /** Opens or closes the microphone path (re-opens the streams as full duplex). */
    fun setInputEnabled(on: Boolean) {
        if (on == inputEnabled && isRunning) return
        start(on)
    }
    val inputOn get() = inputEnabled

    fun refreshInfo() {
        if (!created) return
        val v = NativeEngine.nativeStreamInfo()
        val out = am.getDevices(AudioManager.GET_DEVICES_OUTPUTS).firstOrNull { it.isSink && it.type in headphoneTypes }
            ?: am.getDevices(AudioManager.GET_DEVICES_OUTPUTS).firstOrNull { it.type == AudioDeviceInfo.TYPE_BUILTIN_SPEAKER }
        // memory: /proc reads, on the worker, at most every 2 s
        val now = android.os.SystemClock.uptimeMillis()
        if (memAt < 0 || now - memAt > 2000) {
            memAt = now
            worker.execute { readMemory() }
        }
        val mem = sampleMem
        _info.value = StreamInfo(
            running = NativeEngine.nativeIsRunning(), sampleRate = v[0].toInt(), burst = v[1].toInt(), bufferFrames = v[2].toInt(),
            latencyMs = v[3], xruns = v[4].toInt(), inputOpen = v[5] > 0.5f, exclusive = v[6] > 0.5f, aaudio = v[7] > 0.5f,
            cpuLoad = v[8], inputLatencyMs = v[9], voices = v[10].toInt(), outputName = out?.let { deviceName(it) } ?: "",
            mmap = v.getOrElse(11) { 0f } > 0.5f, cpuPeak = v.getOrElse(12) { 0f }, perfHint = v.getOrElse(13) { 0f } > 0.5f,
            voicesStolen = v.getOrElse(14) { 0f }.toInt(), standInNotes = v.getOrElse(17) { 0f }.toInt(),
            packsLoading = v.getOrElse(18) { 0f }.toInt(), samplePcmMb = v.getOrElse(19) { mem.first },
            sampleRamMb = mem.second, appRamMb = mem.third,
        )
        if (v.getOrElse(18) { 0f } > 0f && !_sampleLoading.value.busy) refreshLoading()
    }

    private fun readMemory() {
        val m = NativeEngine.nativeSampleMemory()
        sampleMem = Triple(m[0] / 1e6f, m[2] / 1e6f, appRssMb())
    }

    /** Reads the sample memory now (blocks for a few ms on the worker) and refreshes [info]. */
    fun refreshMemory() {
        if (!created) return
        worker.submit { readMemory() }.get()
        memAt = android.os.SystemClock.uptimeMillis()
        refreshInfo()
    }

    private fun appRssMb(): Float = runCatching {
        // /proc/self/statm: size resident ... in pages
        val f = File("/proc/self/statm").readText().trim().split(" ")
        f[1].toLong() * 4096f / 1e6f
    }.getOrDefault(-1f)

    private val headphoneTypes = setOf(
        AudioDeviceInfo.TYPE_WIRED_HEADPHONES, AudioDeviceInfo.TYPE_WIRED_HEADSET, AudioDeviceInfo.TYPE_USB_HEADSET,
        AudioDeviceInfo.TYPE_USB_DEVICE, AudioDeviceInfo.TYPE_BLUETOOTH_A2DP, AudioDeviceInfo.TYPE_BLE_HEADSET,
    )
    fun deviceName(d: AudioDeviceInfo): String = when (d.type) {
        AudioDeviceInfo.TYPE_BUILTIN_SPEAKER -> "Speaker"
        AudioDeviceInfo.TYPE_WIRED_HEADPHONES, AudioDeviceInfo.TYPE_WIRED_HEADSET -> "Wired"
        AudioDeviceInfo.TYPE_USB_HEADSET, AudioDeviceInfo.TYPE_USB_DEVICE -> "USB-C · ${d.productName}"
        AudioDeviceInfo.TYPE_BLUETOOTH_A2DP, AudioDeviceInfo.TYPE_BLE_HEADSET -> "Bluetooth · ${d.productName}"
        else -> d.productName.toString()
    }
    /** Bluetooth outputs add 100-250 ms; the UI warns when playing live instruments over them. */
    fun isBluetoothOutput(): Boolean = am.getDevices(AudioManager.GET_DEVICES_OUTPUTS).any {
        it.type == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP || it.type == AudioDeviceInfo.TYPE_BLE_HEADSET
    }
    fun headphonesConnected(): Boolean = am.getDevices(AudioManager.GET_DEVICES_OUTPUTS).any { it.type in headphoneTypes }

    private fun registerCallbacks() {
        context.applicationContext.registerComponentCallbacks(object : ComponentCallbacks2 {
            override fun onTrimMemory(level: Int) = trimMemory(level)
            override fun onConfigurationChanged(newConfig: Configuration) {}
            @Deprecated("Deprecated in Java")
            override fun onLowMemory() = trimMemory(ComponentCallbacks2.TRIM_MEMORY_COMPLETE)
        })
        am.registerAudioDeviceCallback(object : AudioDeviceCallback() {
            override fun onAudioDevicesAdded(added: Array<out AudioDeviceInfo>) {
                applyOutputProfile()   // (GET_DEVICES_OUTPUTS lists sinks only)
                if (added.any { it.isSink && it.type in headphoneTypes }) restartSoon()
            }
            override fun onAudioDevicesRemoved(removed: Array<out AudioDeviceInfo>) {
                applyOutputProfile()
                if (removed.any { it.isSink && it.type in headphoneTypes }) restartSoon()
            }
        }, main)
        androidx.core.content.ContextCompat.registerReceiver(context, object : BroadcastReceiver() {
            override fun onReceive(c: Context?, i: Intent?) {
                // headphones pulled out: stop before the speaker blasts
                if (NativeEngine.nativeIsPlaying()) { NativeEngine.nativeStopTransport(); _interruptions.value++; onInterrupted?.invoke() }
            }
        }, IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY), androidx.core.content.ContextCompat.RECEIVER_NOT_EXPORTED)
    }

    private val restartRunnable = Runnable { if (isRunning) start(inputEnabled); refreshInfo() }
    private fun restartSoon() { main.removeCallbacks(restartRunnable); main.postDelayed(restartRunnable, 400) }

    // ------------------------------------------------------------------ audio focus
    private var focusRequest: AudioFocusRequest? = null
    private val focusListener = AudioManager.OnAudioFocusChangeListener { change ->
        if (change == AudioManager.AUDIOFOCUS_LOSS || change == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT) {
            // incoming call or another app took over: stop transport (and recording, via onInterrupted)
            if (NativeEngine.nativeIsPlaying()) NativeEngine.nativeStopTransport()
            _interruptions.value++
            onInterrupted?.invoke()
        }
    }
    fun requestFocus(): Boolean {
        val req = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
            .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build())
            .setOnAudioFocusChangeListener(focusListener, main)
            .setWillPauseWhenDucked(false)
            .build()
        focusRequest = req
        return am.requestAudioFocus(req) == AudioManager.AUDIOFOCUS_REQUEST_GRANTED
    }
    fun abandonFocus() { focusRequest?.let { am.abandonAudioFocusRequest(it) } }

    // ------------------------------------------------------------------ project sync
    private var lastTracks: List<Track> = emptyList()
    private var lastTimeSig = 0
    private var lastTuning: List<Float> = emptyList()
    private val lastParams = HashMap<Int, FloatArray>()
    private var lastMaster: FloatArray? = null
    private val loadedSamples = HashMap<Int, String>()
    private var lastLoop: Triple<Boolean, Long, Long>? = null
    @Volatile private var pending: Pair<Project, File>? = null
    private var projectId: String? = null

    /**
     * Optional transform applied to what the engine plays, never to the saved project. Used for
     * previews (e.g. auditioning a rhythm over the running song). Call [resync] after changing it.
     */
    @Volatile var overlay: ((Project) -> Project)? = null
    private var lastSynced: Pair<Project, File>? = null
    fun resync() { lastSynced?.let { (p, d) -> lastTracks = emptyList(); sync(p, d) } }

    /** Called on every project change; cheap when only parameters moved. */
    fun sync(source: Project, dir: File) {
        lastSynced = source to dir
        val p = overlay?.invoke(source) ?: source
        ensureCreated()
        if (p.id != projectId) {
            projectId = p.id
            loadedSamples.keys.toList().forEach { NativeEngine.nativeFreeSample(it) }
            loadedSamples.clear()
            lastTracks = emptyList(); lastParams.clear(); lastMaster = null; lastLoop = null
            NativeEngine.nativeResetDsp()
        }
        // parameters: immediate, on the caller's thread (each is one atomic store)
        var packChanged = false
        for (t in p.tracks) {
            val arr = t.paramArray()
            val prev = lastParams[t.slot]
            if (prev == null) NativeEngine.nativeSetTrackParams(t.slot, arr)
            else for (i in arr.indices) if (arr[i] != prev[i]) NativeEngine.nativeSetTrackParam(t.slot, i, arr[i])
            // a new sample pack on a track: the engine has queued its load (urgent); follow it for the UI
            if (prev == null || prev[TrackParam.SMP_SET.id] != arr[TrackParam.SMP_SET.id]) packChanged = true
            lastParams[t.slot] = arr
        }
        if (packChanged) pollLoadingSoon()
        val master = FloatArray(MasterParam.entries.size) { p.master(MasterParam.entries[it]) }
        master[MasterParam.MONITOR_ON.id] = if (prefs.monitoring) 1f else 0f
        // the output profile belongs to the device, not to the project
        master[MasterParam.OUTPUT_PROFILE.id] = OutputProfile.engineValue(_activeProfile.value)
        val pm = lastMaster
        for (i in master.indices) if (pm == null || pm[i] != master[i]) NativeEngine.nativeSetMasterParam(i, master[i])
        lastMaster = master
        val loop = Triple(p.loopEnabled, p.loopStart, p.loopEnd)
        if (loop != lastLoop) { NativeEngine.nativeSetLoop(loop.first, loop.second, loop.third); lastLoop = loop }

        // structure: encode off the UI thread when anything structural changed
        val tuning = p.tuning().toList()
        // the song snapshot carries the tuning: a maqam change alone must reach the engine too
        val structural = p.tracks.size != lastTracks.size || p.timeSigNum * 100 + p.timeSigDen != lastTimeSig || tuning != lastTuning ||
            p.tracks.zip(lastTracks).any { (a, b) ->
                a.slot != b.slot || a.clips !== b.clips || a.automation !== b.automation || a.samplerSampleId != b.samplerSampleId ||
                    a.slices !== b.slices || a.param(TrackParam.KIND) != b.param(TrackParam.KIND)
            }
        val samplesChanged = p.samples.map { it.id }.toSet() != loadedSamples.keys || p.tracks.any { it.samplerSampleId >= 0 && it.samplerSampleId !in loadedSamples }
        if (structural || samplesChanged) {
            lastTracks = p.tracks
            lastTuning = tuning
            lastTimeSig = p.timeSigNum * 100 + p.timeSigDen
            pending = p to dir
            worker.execute { drainPending() }
        }
    }

    /** Blocks until the latest project is in the engine (used before export and in tests). */
    fun flush() { worker.submit { drainPending() }.get() }

    private fun drainPending() {
        val (p, dir) = pending ?: return
        pending = null
        // samples first, so the song never references a missing buffer
        val wanted = p.samples.associate { it.id to File(dir, it.file).absolutePath }
        for ((id, path) in wanted) {
            if (loadedSamples[id] != path || NativeEngine.nativeSampleFrames(id) < 0) {
                if (NativeEngine.nativeLoadSampleWav(id, path) >= 0) loadedSamples[id] = path
            }
        }
        for (id in loadedSamples.keys - wanted.keys) { NativeEngine.nativeFreeSample(id); loadedSamples.remove(id) }
        val err = NativeEngine.nativeCommitSong(SnapshotEncoder.encode(p))
        if (err != null) android.util.Log.e("Nigun", "snapshot rejected: $err")
    }

    fun reloadSample(id: Int, path: String) {
        worker.execute { if (NativeEngine.nativeLoadSampleWav(id, path) >= 0) loadedSamples[id] = path }
    }

    // ------------------------------------------------------------------ transport and live play
    fun play(fromTick: Long, countIn: Int) { requestFocus(); NativeEngine.nativePlay(fromTick.toDouble(), countIn) }
    fun stopTransport() { NativeEngine.nativeStopTransport() }
    fun seek(tick: Long) = NativeEngine.nativeSeek(tick.toDouble())
    val position: Double get() = if (created) NativeEngine.nativePosition() else 0.0
    val playing: Boolean get() = created && NativeEngine.nativeIsPlaying()

    fun noteOn(slot: Int, note: Int, velocity: Float) = NativeEngine.nativeLive(NativeEngine.LIVE_NOTE_ON, slot, note, velocity)
    fun noteOff(slot: Int, note: Int) = NativeEngine.nativeLive(NativeEngine.LIVE_NOTE_OFF, slot, note, 0f)
    fun bend(slot: Int, semitones: Float) = NativeEngine.nativeLive(NativeEngine.LIVE_BEND, slot, 0, semitones)
    fun expression(slot: Int, v: Float) = NativeEngine.nativeLive(NativeEngine.LIVE_EXPRESSION, slot, 0, v)
    fun mod(slot: Int, v: Float) = NativeEngine.nativeLive(NativeEngine.LIVE_MOD, slot, 0, v)
    fun sustain(slot: Int, on: Boolean) = NativeEngine.nativeLive(NativeEngine.LIVE_SUSTAIN, slot, 0, if (on) 1f else 0f)
    fun trill(slot: Int, semis: Float) = NativeEngine.nativeLive(NativeEngine.LIVE_TRILL, slot, 0, semis)
    fun vibrato(slot: Int, depth: Float) = NativeEngine.nativeLive(NativeEngine.LIVE_VIBRATO, slot, 0, depth)
    fun slide(slot: Int, seconds: Float) = NativeEngine.nativeLive(NativeEngine.LIVE_SLIDE, slot, 0, seconds)
    /** Retunes pitch class [pc] to [cents] at once (the project edit that carries it follows; quarter-tone buttons, 24-tone keys). */
    fun liveTune(pc: Int, cents: Float) = NativeEngine.nativeLive(NativeEngine.LIVE_TUNE, Math.floorMod(pc, 12), 0, cents)
    fun allNotesOff() = NativeEngine.nativeLive(NativeEngine.LIVE_ALL_OFF, 0, 0, 0f)

    fun setMonitoring(on: Boolean) {
        prefs.monitoring = on
        NativeEngine.nativeSetMasterParam(MasterParam.MONITOR_ON.id, if (on) 1f else 0f)
        lastMaster?.set(MasterParam.MONITOR_ON.id, if (on) 1f else 0f)
    }

    /** Frames to skip at the start of a recording so it lines up with what was heard. */
    fun recordingCompensationFrames(): Long {
        if (prefs.roundTripFrames > 0) return prefs.roundTripFrames.toLong()
        val i = info.value
        // not calibrated: use what the platform reports for output + input
        val est = ((maxOf(0f, i.latencyMs) + maxOf(0f, i.inputLatencyMs)) * 48f).toLong()
        return est.coerceIn(0, 48_000)
    }
}
