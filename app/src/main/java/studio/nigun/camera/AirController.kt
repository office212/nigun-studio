package studio.nigun.camera

import android.content.Context
import android.os.Handler
import android.os.HandlerThread
import android.os.Process
import android.os.SystemClock
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import studio.nigun.StudioViewModel

enum class AirKind { KEYS, DRUMS, GUITAR, THEREMIN }

/** Air-instrument settings. Kept in memory for the app session so leaving the screen does not reset them. */
data class AirConfig(
    val kind: AirKind = AirKind.KEYS,
    val keysAir: Boolean = false,
    val octaves: Int = 2,
    val scaleKeys: Boolean = false,
    val pads: Int = 4,
    val chordLeft: Boolean = true,
    val sevenths: Boolean = false,
    val range: Int = 2,
    val snap: Boolean = false,
    val volDistance: Boolean = true,
    val front: Boolean = true,
    val backLensId: String? = null,
    val lock: Boolean = false,
    /**
     * Off by default: forcing 60 fps on a camera whose streams cannot deliver it is the most likely way to get
     * a black picture. Offered only for lenses whose stream configuration supports it at the sizes used.
     */
    val fps60: Boolean = false,
    /** 0 = least smoothing (fastest), 1 = most. */
    val smoothing: Float = 0.4f,
    /** MediaPipe's minimum hand detection and presence confidence. */
    val confidence: Float = 0.5f,
    /**
     * Air keys latency compensation in ms (see [KeysInstrument.lookaheadMs]): a fast finger plays this much earlier.
     * 20 ms is about two thirds of a 30 fps frame; AirPipelineTest measures what it wins on recorded taps.
     */
    val predictMs: Float = 20f,
)

object AirSettings {
    val config = MutableStateFlow(AirConfig())
    fun update(f: (AirConfig) -> AirConfig) { config.value = f(config.value) }
}

/**
 * Wires the camera tracker, the gesture engine and the live note path of the selected track.
 * Created when the Air screen opens and closed when it leaves.
 */
class AirController(vm: StudioViewModel, context: Context) {
    val keys = KeysInstrument()
    val drums = DrumsInstrument()
    val guitar = GuitarInstrument()
    val theremin = ThereminInstrument()

    private val timerThread = HandlerThread("nigun-air-notes", Process.THREAD_PRIORITY_URGENT_DISPLAY).apply { start() }
    private val timer = Handler(timerThread.looper)

    /** Notes go through the normal live path, so transport recording captures them like any MIDI input. */
    private val sink = object : NoteSink {
        override fun noteOn(note: Int, velocity: Float) = vm.noteOn(note, velocity)
        override fun noteOff(note: Int) = vm.noteOff(note)
        override fun bend(semis: Float) = vm.liveBend(semis)
        override fun expression(v: Float) = vm.liveExpression(v)
        override fun mod(v: Float) = vm.liveMod(v)
        override fun schedule(delayMs: Long, action: () -> Unit) { timer.postDelayed(action, delayMs) }
    }

    val engine = GestureEngine(sink)
    /**
     * The project's tuning (cents per pitch class, [studio.nigun.model.Project.tuning]). The engine already plays every
     * air note with it, so a Rast E is a quarter tone low; this copy only names the keys on the overlay.
     */
    val tuning = MutableStateFlow<FloatArray?>(null)
    val analysisExecutor: ExecutorService = Executors.newSingleThreadExecutor { Thread(it, "nigun-camera-analysis") }

    private val _snapshot = MutableStateFlow<AirSnapshot?>(null)
    val snapshot: StateFlow<AirSnapshot?> = _snapshot
    private val _latency = MutableStateFlow(LatencyView())
    val latency: StateFlow<LatencyView> = _latency
    private val stats = LatencyStats()
    private var lastLatencyPublish = 0L
    @Volatile private var resetStats = false

    /** Records what the hand model sees, for a replayable fixture (diagnostics: "record hand motion"). */
    val recorder = LandmarkRecorder()
    private val _recorded = MutableStateFlow<String?>(null)
    /** The text of the last finished recording (null until one finishes). */
    val recorded: StateFlow<String?> = _recorded
    private val _recordingLeft = MutableStateFlow(0)
    val recordingLeft: StateFlow<Int> = _recordingLeft

    fun startRecording(seconds: Int = 10) {
        _recorded.value = null
        recorder.start(SystemClock.elapsedRealtimeNanos(), seconds)
        _recordingLeft.value = seconds
    }

    val tracker = HandTracker(context.applicationContext) { frame, cap, det ->
        val g0 = SystemClock.elapsedRealtimeNanos()
        if (recorder.recording) {
            if (recorder.add(frame, g0)) { _recorded.value = recorder.text(); _recordingLeft.value = 0 }
        }
        val snap = engine.process(frame)
        val ges = SystemClock.elapsedRealtimeNanos() - g0
        _snapshot.value = snap
        if (resetStats) { resetStats = false; stats.reset() }
        val v = stats.add(FrameTiming(frame.tNanos, cap, det, ges))
        // the numbers are smoothed anyway; four updates a second keep them readable
        if (g0 - lastLatencyPublish > 250_000_000L) { lastLatencyPublish = g0; _latency.value = v }
    }

    private val inMeter = RateMeter()
    private val outMeter = RateMeter()

    fun start() = tracker.start(minConfidence = AirSettings.config.value.confidence)

    /** Copies live counters to the diagnostics; the screen calls this a few times a second. */
    fun publishDiagnostics() = tracker.publish(inMeter, outMeter)

    /** Skip calibration: the instrument's default layout. */
    fun useDefaultLayout() {
        _snapshot.value = engine.useDefaultLayout(_snapshot.value?.aspect ?: 0.75f)
    }

    /** Asks for calibration; it starts on the next frame (the screen explains it if frames do not arrive). */
    fun calibrate() {
        engine.requestCalibration()
    }

    /** Called periodically from the UI: releases notes of hands that vanished because frames stopped. */
    fun watchdog() {
        val aspect = _snapshot.value?.aspect ?: return
        // Frames reach the engine some tens of ms after capture; the extra margin keeps the watchdog from
        // expiring a hand that is still being tracked normally (that is the engine's own job, per frame).
        engine.expire(SystemClock.elapsedRealtimeNanos() - 250_000_000L, aspect)?.let { _snapshot.value = it }
    }

    fun apply(c: AirConfig) {
        keys.mode = if (c.keysAir) KeysInstrument.Mode.AIR else KeysInstrument.Mode.TABLE
        keys.octaves = c.octaves
        keys.scaleAware = c.scaleKeys
        keys.lookaheadMs = c.predictMs
        drums.padCount = c.pads
        guitar.chordSideLeft = c.chordLeft
        guitar.sevenths = c.sevenths
        theremin.rangeOctaves = c.range
        theremin.snap = c.snap
        theremin.volumeSource = if (c.volDistance) ThereminInstrument.VolumeSource.HANDS_DISTANCE else ThereminInstrument.VolumeSource.HAND_SIZE
        // MediaPipe gates detection and presence itself (see HandTracker.setConfidence). The per-hand score it
        // returns is its left/right certainty, which says nothing about whether the hand is real, so the
        // engine no longer drops hands on it.
        engine.minConfidence = 0f
        tracker.setConfidence(c.confidence)
        // smoothing 0..1 -> 1€ minimum cutoff 4 Hz .. 0.5 Hz; beta keeps fast moves responsive
        engine.setSmoothing(4.0 - 3.5 * c.smoothing, 8.0)
        engine.setInstrument(instrumentFor(c.kind))
        _snapshot.value?.let { _snapshot.value = engine.snapshotNow(it.aspect) }
    }

    fun instrumentFor(k: AirKind): AirInstrument = when (k) {
        AirKind.KEYS -> keys
        AirKind.DRUMS -> drums
        AirKind.GUITAR -> guitar
        AirKind.THEREMIN -> theremin
    }

    /** Camera switched or rebound: hands and timing start over. */
    fun cameraChanged() {
        engine.resetTracking()
        resetStats = true
    }

    fun close() {
        engine.releaseAll()
        tracker.close()
        analysisExecutor.shutdown()
        timerThread.quitSafely()
    }
}
