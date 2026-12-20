package studio.nigun.camera

import java.util.Locale
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

enum class PermState { UNKNOWN, GRANTED, NOT_ASKED, ASKING, DENIED_CAN_ASK, DENIED_BLOCKED }
enum class ModelState { NOT_STARTED, LOADING, READY, FAILED }
enum class Accel { GPU, CPU }

/** One lens as the diagnostics list it. */
data class LensDiag(
    val id: String,
    val front: Boolean,
    val focalMm: Float,
    val hardwareLevel: String,
    val fpsRanges: String,
    val supports60: Boolean,
    val realtimeClock: Boolean,
)

/** One bind attempt as shown on the diagnostics screen. */
data class AttemptDiag(val n: Int, val lensId: String, val config: String, val outcome: String, val detail: String?)

data class DiagEvent(val atMs: Long, val text: String)

/**
 * Everything the camera pipeline knows about itself, from the permission to the last MediaPipe result.
 * Immutable; [CameraDiag] publishes a new copy on every change. Nothing here holds image data.
 */
data class DiagState(
    val device: String = "",
    val android: String = "",
    val app: String = "",
    val permission: PermState = PermState.UNKNOWN,
    // camera
    val providerReady: Boolean? = null,
    val providerError: String? = null,
    val lenses: List<LensDiag> = emptyList(),
    val lensId: String? = null,
    val lensFront: Boolean? = null,
    val lensFocalMm: Float = 0f,
    val config: String? = null,
    val previewSize: String? = null,
    val analysisSize: String? = null,
    val attempts: List<AttemptDiag> = emptyList(),
    val bindExhausted: Boolean = false,
    val cameraState: String? = null,
    val cameraError: String? = null,
    val cameraErrorCode: Int = 0,
    val boundAtMs: Long = 0L,
    val firstFrameAtMs: Long = 0L,
    // model
    val model: ModelState = ModelState.NOT_STARTED,
    val modelBytes: Long = -1L,
    /** True when the model is stored uncompressed in the APK (openFd works), false if compressed, null unknown. */
    val modelStored: Boolean? = null,
    val delegate: Accel? = null,
    val gpuRequested: Boolean = false,
    val delegateNote: String? = null,
    val modelInitMs: Long = -1L,
    val modelStartedAtMs: Long = 0L,
    val modelError: String? = null,
    // frames
    val frameSize: String? = null,
    val rotation: Int = 0,
    val framesIn: Long = 0,
    val framesSent: Long = 0,
    val results: Long = 0,
    val droppedNoModel: Long = 0,
    val droppedBusy: Long = 0,
    val convertErrors: Long = 0,
    val detectErrors: Long = 0,
    val inFps: Float = 0f,
    val resultFps: Float = 0f,
    val lastFrameAtMs: Long = 0L,
    val lastResultAtMs: Long = 0L,
    val luma: Float = -1f,
    /** Spread of the brightness (standard deviation, 0..~128), -1 unknown; see [LightingRules]. */
    val contrast: Float = -1f,
    val hands: Int = 0,
    val bestScore: Float = 0f,
    val lastHandAtMs: Long = 0L,
    // errors
    val lastError: String? = null,
    val lastErrorAtMs: Long = 0L,
    val events: List<DiagEvent> = emptyList(),
)

/**
 * Process-wide recorder for the camera pipeline. The Air screen and the diagnostics screen both write
 * here, so the diagnostics show what happened on the Air screen too (the event log survives screens).
 */
object CameraDiag {
    private val _state = MutableStateFlow(DiagState())
    val state: StateFlow<DiagState> = _state
    /** Clock for timestamps; replaceable in tests. */
    @Volatile var clock: () -> Long = { System.currentTimeMillis() }

    @Synchronized fun update(f: (DiagState) -> DiagState) { _state.value = f(_state.value) }

    @Synchronized fun event(text: String) = update { s -> s.copy(events = (s.events + DiagEvent(clock(), text)).takeLast(60)) }

    @Synchronized fun error(stage: String, message: String?) {
        val t = clock()
        val text = "$stage: ${message ?: "unknown error"}"
        update { s -> s.copy(lastError = text, lastErrorAtMs = t, events = (s.events + DiagEvent(t, "ERROR $text")).takeLast(60)) }
    }

    /** A new camera session starts: clears live numbers, keeps the event log and the device info. */
    @Synchronized fun newSession() = update { s ->
        DiagState(device = s.device, android = s.android, app = s.app, permission = s.permission,
            providerReady = s.providerReady, providerError = s.providerError, lenses = s.lenses, events = s.events, model = s.model, modelBytes = s.modelBytes, modelStored = s.modelStored,
            delegate = s.delegate, gpuRequested = s.gpuRequested, delegateNote = s.delegateNote, modelInitMs = s.modelInitMs,
            modelError = s.modelError, lastError = s.lastError, lastErrorAtMs = s.lastErrorAtMs)
    }

    /** Test hook. */
    @Synchronized fun resetForTest() { _state.value = DiagState() }
}

/** What is wrong (or worth knowing), most important first. The UI maps each to plain-language text. */
enum class Problem(val blocking: Boolean) {
    PERMISSION_DENIED(true),
    PERMISSION_BLOCKED(true),
    NO_CAMERA(true),
    PROVIDER_FAILED(true),
    CAMERA_IN_USE(true),
    CAMERA_DISABLED(true),
    DO_NOT_DISTURB(true),
    BIND_FAILED(true),
    STARTING_SLOW(true),
    NO_FRAMES(true),
    BLACK_FRAMES(true),
    MODEL_FAILED(true),
    MODEL_SLOW(true),
    NO_RESULTS(true),
    DETECT_ERRORS(false),
    MODEL_COMPRESSED(false),
    GPU_FALLBACK(false),
    LOW_FPS(false),
    DARK(false),
    NO_HAND(false),
}

object DiagRules {
    const val NO_FRAME_MS = 3_000L
    const val START_SLOW_MS = 6_000L
    const val MODEL_SLOW_MS = 15_000L
    const val NO_RESULT_MS = 3_000L
    const val NO_HAND_MS = 5_000L
    const val BLACK_LUMA = 3f
    const val DARK_LUMA = 35f

    /** Problems visible in [s] at time [now]; empty means everything works and a hand is in view. */
    fun problems(s: DiagState, now: Long): List<Problem> {
        val out = ArrayList<Problem>()
        when (s.permission) {
            PermState.DENIED_CAN_ASK, PermState.NOT_ASKED, PermState.ASKING -> { out += Problem.PERMISSION_DENIED; return out }
            PermState.DENIED_BLOCKED -> { out += Problem.PERMISSION_BLOCKED; return out }
            else -> {}
        }
        if (s.providerReady == false) out += Problem.PROVIDER_FAILED
        if (s.providerReady == true && s.lenses.isEmpty()) out += Problem.NO_CAMERA
        when (s.cameraErrorCode) {
            CAM_ERR_IN_USE -> out += Problem.CAMERA_IN_USE
            CAM_ERR_DISABLED -> out += Problem.CAMERA_DISABLED
            CAM_ERR_DND -> out += Problem.DO_NOT_DISTURB
        }
        if (s.bindExhausted) out += Problem.BIND_FAILED
        val streaming = s.firstFrameAtMs > 0
        if (!s.bindExhausted && s.boundAtMs > 0 && !streaming) {
            if (now - s.boundAtMs > START_SLOW_MS) out += Problem.STARTING_SLOW
        }
        if (streaming && now - s.lastFrameAtMs > NO_FRAME_MS) out += Problem.NO_FRAMES
        val framesFlowing = streaming && now - s.lastFrameAtMs <= NO_FRAME_MS
        if (framesFlowing && s.luma in 0f..BLACK_LUMA) out += Problem.BLACK_FRAMES
        when (s.model) {
            ModelState.FAILED -> out += Problem.MODEL_FAILED
            ModelState.LOADING -> if (s.modelStartedAtMs > 0 && now - s.modelStartedAtMs > MODEL_SLOW_MS) out += Problem.MODEL_SLOW
            else -> {}
        }
        if (s.model == ModelState.READY && framesFlowing && s.framesSent > 0) {
            val lastOk = maxOf(s.lastResultAtMs, s.boundAtMs, s.firstFrameAtMs)
            if (now - lastOk > NO_RESULT_MS) out += Problem.NO_RESULTS
        }
        if (s.framesSent >= 20 && s.detectErrors * 10 > s.framesSent) out += Problem.DETECT_ERRORS
        if (s.modelStored == false) out += Problem.MODEL_COMPRESSED
        if (s.gpuRequested && s.delegate == Accel.CPU) out += Problem.GPU_FALLBACK
        if (framesFlowing && s.inFps in 0.5f..12f) out += Problem.LOW_FPS
        if (framesFlowing && s.luma > BLACK_LUMA && s.luma < DARK_LUMA) out += Problem.DARK
        if (s.model == ModelState.READY && framesFlowing && s.results > 0 && s.hands == 0 &&
            now - maxOf(s.lastHandAtMs, s.firstFrameAtMs) > NO_HAND_MS) out += Problem.NO_HAND
        return out
    }

    /** True when frames reach MediaPipe and results come back: the pipeline works end to end. */
    fun pipelineOk(s: DiagState, now: Long) = problems(s, now).none { it.blocking }

    // CameraX CameraState error codes we single out (values of CameraState.ERROR_*).
    const val CAM_ERR_IN_USE = 2          // ERROR_CAMERA_IN_USE
    const val CAM_ERR_MAX = 1             // ERROR_MAX_CAMERAS_IN_USE
    const val CAM_ERR_DISABLED = 5        // ERROR_CAMERA_DISABLED
    const val CAM_ERR_DND = 7             // ERROR_DO_NOT_DISTURB_MODE_ENABLED
    const val CAM_ERR_STREAM_CONFIG = 4   // ERROR_STREAM_CONFIG
    const val CAM_ERR_FATAL = 6           // ERROR_CAMERA_FATAL_ERROR
    const val CAM_ERR_OTHER = 3           // ERROR_OTHER_RECOVERABLE_ERROR
}

/** Plain-text report for "Copy" and "Share". English, so whoever reads it can compare reports. No images. */
object DiagReport {
    fun format(s: DiagState, now: Long, problems: List<Problem> = DiagRules.problems(s, now)): String = buildString {
        fun line(k: String, v: Any?) { append(k).append(": ").append(v ?: "-").append('\n') }
        fun ago(t: Long) = if (t <= 0) "never" else "${(now - t).coerceAtLeast(0)} ms ago"
        fun f1(v: Float) = String.format(Locale.US, "%.1f", v)
        append("Nigun Studio camera report\n")
        line("App", s.app); line("Device", s.device); line("Android", s.android)
        line("Problems", if (problems.isEmpty()) "none" else problems.joinToString(", ") { it.name })
        append("\n[Permission]\n"); line("Camera permission", s.permission.name)
        append("\n[Camera]\n")
        line("Provider", when (s.providerReady) { true -> "ready"; false -> "failed: ${s.providerError}"; null -> "starting" })
        line("Lenses", if (s.lenses.isEmpty()) "none" else s.lenses.size)
        for (l in s.lenses) append("  - id ").append(l.id).append(if (l.front) " front" else " back")
            .append(", ").append(f1(l.focalMm)).append(" mm, ").append(l.hardwareLevel)
            .append(", fps ").append(l.fpsRanges).append(if (l.supports60) ", 60fps ok" else "")
            .append(if (l.realtimeClock) ", realtime clock" else "").append('\n')
        line("Opened", s.lensId?.let { "id $it" + if (s.lensFront == true) " (front)" else " (back)" })
        line("Configuration", s.config)
        line("Preview size", s.previewSize); line("Analysis size", s.analysisSize)
        line("Camera state", (s.cameraState ?: "-") + (s.cameraError?.let { " / $it" } ?: ""))
        line("Bound", ago(s.boundAtMs)); line("First frame", ago(s.firstFrameAtMs))
        append("Bind attempts:\n")
        if (s.attempts.isEmpty()) append("  (none)\n")
        for (a in s.attempts) append("  ").append(a.n).append(". lens ").append(a.lensId).append(" ").append(a.config)
            .append(" -> ").append(a.outcome).append(a.detail?.let { " ($it)" } ?: "").append('\n')
        if (s.bindExhausted) append("  all configurations failed\n")
        append("\n[Hand model]\n")
        line("State", s.model.name + (s.modelError?.let { ": $it" } ?: ""))
        line("Model file", if (s.modelBytes >= 0) "${s.modelBytes} bytes, " + when (s.modelStored) { true -> "stored"; false -> "COMPRESSED"; null -> "?" } else null)
        line("Runs on", s.delegate?.name ?: "-"); line("GPU requested", s.gpuRequested)
        s.delegateNote?.let { line("Delegate note", it) }
        line("Init time", if (s.modelInitMs >= 0) "${s.modelInitMs} ms" else null)
        append("\n[Frames]\n")
        line("Frame size", s.frameSize?.let { "$it, rotation ${s.rotation}" })
        line("Camera fps", f1(s.inFps)); line("Results fps", f1(s.resultFps))
        line("Frames in / sent / results", "${s.framesIn} / ${s.framesSent} / ${s.results}")
        line("Dropped (model not ready)", s.droppedNoModel)
        line("Convert errors", s.convertErrors); line("Detect errors", s.detectErrors)
        line("Brightness", if (s.luma >= 0) "${f1(s.luma)} / 255" else null)
        line("Contrast", if (s.contrast >= 0) "${f1(s.contrast)} (${LightingRules.assess(s.luma, s.contrast).name.lowercase()})" else null)
        line("Hands", "${s.hands}" + if (s.hands > 0) ", best ${Math.round(s.bestScore * 100)}%" else "")
        line("Last frame", ago(s.lastFrameAtMs)); line("Last result", ago(s.lastResultAtMs)); line("Last hand", ago(s.lastHandAtMs))
        append("\n[Errors]\n")
        line("Last error", s.lastError?.let { "$it (${ago(s.lastErrorAtMs)})" })
        append("Events (newest last):\n")
        for (e in s.events.takeLast(25)) append("  -").append((now - e.atMs).coerceAtLeast(0) / 1000).append("s ").append(e.text).append('\n')
    }
}
