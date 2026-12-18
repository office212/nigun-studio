package studio.nigun.camera

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import androidx.camera.core.Camera
import androidx.camera.core.CameraState
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.Observer
import java.util.concurrent.Executor
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** Where the camera stands, for the screens. */
enum class CamPhase { STARTING, BINDING, OPENING, STREAMING, FAILED }

data class CamStatus(
    val phase: CamPhase = CamPhase.STARTING,
    val camera: Camera? = null,
    val lenses: List<LensOption> = emptyList(),
    val lens: LensOption? = null,
    val config: BindConfig? = null,
    /** Index of [config] in the ladder (0 = the preferred one). */
    val step: Int = 0,
)

/**
 * Opens the camera robustly. Builds the ladder of [BindPlanner.plan] for the chosen lens and walks down it
 * when a configuration is refused (bind exception, ERROR_STREAM_CONFIG, fatal camera error) or binds but
 * sends no frame within [DiagRules.NO_FRAME_MS] of the camera opening. Every attempt, the camera state and
 * the exact exception text go to [CameraDiag]. Main thread only.
 */
class CameraBinder(
    private val context: Context,
    private val owner: LifecycleOwner,
    private val analyzerExecutor: Executor,
    private val analyzer: ImageAnalysis.Analyzer,
    /** Current value of the analysis frame counter (frames that reached the analyzer). */
    private val frameCount: () -> Long,
    /** Called when a new binding starts, so frame counters can restart. */
    private val onNewBinding: () -> Unit = {},
) {
    private val prefs = CameraPrefs(context)
    private val main = Handler(Looper.getMainLooper())
    private val _status = MutableStateFlow(CamStatus())
    val status: StateFlow<CamStatus> = _status

    private var provider: ProcessCameraProvider? = null
    private var ladder: BindLadder? = null
    private var lens: LensOption? = null
    private var rotation = 0
    private var want60 = false
    private var surface: Preview.SurfaceProvider? = null
    private var preview: Preview? = null
    private var analysis: ImageAnalysis? = null
    private var camera: Camera? = null
    private var stateObserver: Observer<CameraState>? = null
    private var openedAt = 0L
    private var framesAtOpen = 0L
    private var boundAt = 0L
    private var streaming = false
    private var released = false
    /** Gets the camera provider and the list of lenses ([status] lenses); binding is [bind]'s job. */
    fun start() {
        if (provider != null || released) return
        initDeviceInfo(context)
        CameraDiag.update { it.copy(providerReady = null, providerError = null) }
        val t0 = SystemClock.elapsedRealtime()
        val f = try { ProcessCameraProvider.getInstance(context) } catch (e: Throwable) { providerFailed(e); return }
        // No answer at all is a failure too, rather than an endless "starting".
        main.postDelayed({ if (provider == null && !released && CameraDiag.state.value.providerReady == null) {
            CameraDiag.update { it.copy(providerReady = false, providerError = "camera service did not answer in 6 s") }
            CameraDiag.error("camera provider", "no answer in 6 s")
            _status.value = _status.value.copy(phase = CamPhase.FAILED)
        } }, 6_000)
        f.addListener({
            if (released) return@addListener
            try {
                val p = f.get()
                provider = p
                val lenses = CameraRig.lenses(p)
                CameraDiag.update { it.copy(providerReady = true, providerError = null, lenses = lenses.map { l -> l.diag() }) }
                CameraDiag.event("camera provider ready in ${SystemClock.elapsedRealtime() - t0} ms, ${lenses.size} lenses")
                _status.value = _status.value.copy(lenses = lenses)
                if (lenses.isEmpty()) { _status.value = _status.value.copy(phase = CamPhase.FAILED); CameraDiag.error("lens", "no usable camera") }
            } catch (e: Throwable) { providerFailed(e) }
        }, ContextCompat.getMainExecutor(context))
    }

    private fun providerFailed(e: Throwable) {
        val msg = HandTracker.describe(e)
        CameraDiag.update { it.copy(providerReady = false, providerError = msg) }
        CameraDiag.error("camera provider", msg)
        _status.value = _status.value.copy(phase = CamPhase.FAILED)
    }

    /**
     * Binds [l]. Same lens, rotation, frame-rate wish and surface as now does nothing unless [force].
     * A new lens or 60 fps wish starts the ladder from the top (or from the last configuration known to work).
     */
    fun bind(l: LensOption, rot: Int, sixty: Boolean, surfaceProvider: Preview.SurfaceProvider?, force: Boolean = false) {
        if (released) return
        val same = lens?.id == l.id && rot == rotation && sixty == want60 && surfaceProvider === surface && ladder != null
        if (same && !force && camera != null) return
        val newLadder = ladder == null || lens?.id != l.id || sixty != want60
        lens = l; rotation = rot; want60 = sixty; surface = surfaceProvider
        if (newLadder) {
            val plan = BindPlanner.plan(l.caps, sixty)
            ladder = BindLadder(plan).also { lad ->
                // Start where this lens last worked, unless 60 fps was asked for explicitly.
                val good = prefs.goodConfig(l.id)
                val i = plan.indexOfFirst { it.name == good }
                if (i > 0 && !(sixty && l.supports60)) lad.startAt(i)
            }
            CameraDiag.update { it.copy(attempts = emptyList(), bindExhausted = false) }
        }
        attempt()
    }

    /** Manual "try again": back to the top of the ladder. */
    fun retry() { ladder?.reset(); CameraDiag.update { it.copy(bindExhausted = false) }; attempt() }

    /** Manual "safer settings": jump to the camera defaults. */
    fun safer() { ladder?.safest(); CameraDiag.update { it.copy(bindExhausted = false) }; attempt() }

    private fun attempt() {
        val p = provider ?: return
        val l = lens ?: return
        val lad = ladder ?: return
        teardown(p)
        val cfg = lad.begin()
        CameraDiag.newSession()
        onNewBinding()
        streaming = false
        openedAt = 0L
        boundAt = SystemClock.elapsedRealtime()
        CameraDiag.update {
            it.copy(lensId = l.id, lensFront = l.front, lensFocalMm = l.focalMm, config = cfg.describe(),
                boundAtMs = 0L, firstFrameAtMs = 0L, cameraState = "BINDING", cameraError = null, cameraErrorCode = 0)
        }
        CameraDiag.event("bind lens ${l.id} ${cfg.describe()}")
        _status.value = _status.value.copy(phase = CamPhase.BINDING, lens = l, config = cfg, step = lad.index, camera = null)
        publishAttempts()
        val pv = if (cfg.withPreview) CameraRig.preview(rotation, cfg) else null
        val an = CameraRig.analysis(rotation, cfg)
        try {
            pv?.setSurfaceProvider(surface)
            an.setAnalyzer(analyzerExecutor, analyzer)
            val cam = if (pv != null) p.bindToLifecycle(owner, CameraRig.selector(l.id), pv, an)
                else p.bindToLifecycle(owner, CameraRig.selector(l.id), an)
            preview = pv; analysis = an; camera = cam
            lad.bound()
            CameraDiag.update {
                it.copy(boundAtMs = CameraDiag.clock(),
                    previewSize = CameraRig.sizeText(pv?.resolutionInfo?.resolution) ?: if (pv == null) "none" else "?",
                    analysisSize = CameraRig.sizeText(an.resolutionInfo?.resolution) ?: "?")
            }
            publishAttempts()
            _status.value = _status.value.copy(phase = CamPhase.OPENING, camera = cam)
            val obs = Observer<CameraState> { st -> onState(st) }
            stateObserver = obs
            cam.cameraInfo.cameraState.observe(owner, obs)
            main.removeCallbacks(tick)
            main.postDelayed(tick, 250)
        } catch (e: Throwable) {
            an.clearAnalyzer()
            runCatching { p.unbindAll() }
            failed(BindFailure.BIND_EXCEPTION, HandTracker.describe(e))
        }
    }

    private fun onState(st: CameraState) {
        val err = st.error
        val name = st.type.name
        CameraDiag.update {
            it.copy(cameraState = name, cameraError = err?.let { e -> errName(e.code) + (e.cause?.let { c -> " (${c.message})" } ?: "") },
                cameraErrorCode = err?.code ?: 0)
        }
        CameraDiag.event("camera state $name" + (err?.let { " error ${errName(it.code)}" } ?: ""))
        if (st.type == CameraState.Type.OPEN) {
            openedAt = SystemClock.elapsedRealtime(); framesAtOpen = frameCount()
        }
        if (err != null) {
            when (err.code) {
                CameraState.ERROR_STREAM_CONFIG -> failed(BindFailure.STREAM_CONFIG, errName(err.code))
                CameraState.ERROR_CAMERA_FATAL_ERROR -> if (st.type == CameraState.Type.CLOSED) failed(BindFailure.CAMERA_ERROR, errName(err.code))
                // In use, disabled by policy, Do Not Disturb, too many cameras: a different configuration would not help.
                // CameraX reopens by itself once the camera is free; the diagnostics explain it meanwhile.
                else -> CameraDiag.error("camera", errName(err.code))
            }
        }
    }

    private val tick: Runnable = object : Runnable {
        override fun run() {
            if (released || camera == null) return
            val n = frameCount()
            if (!streaming && n > framesAtOpen && openedAt > 0) {
                streaming = true
                ladder?.streaming()
                lens?.let { l -> ladder?.current?.let { prefs.setGoodConfig(l.id, it.name) } }
                publishAttempts()
                CameraDiag.event("streaming after ${SystemClock.elapsedRealtime() - boundAt} ms")
                _status.value = _status.value.copy(phase = CamPhase.STREAMING)
            }
            val active = owner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)
            if (!streaming && active && openedAt > 0 && SystemClock.elapsedRealtime() - openedAt > DiagRules.NO_FRAME_MS && n == framesAtOpen) {
                failed(BindFailure.NO_FRAMES, "camera open ${DiagRules.NO_FRAME_MS} ms, no frame")
                return
            }
            // After pausing and resuming, the camera reopens: watch for frames again.
            if (streaming && !active) { streaming = false; openedAt = 0L }
            main.postDelayed(this, 250)
        }
    }

    private fun failed(why: BindFailure, detail: String) {
        CameraDiag.error("bind ${ladder?.current?.name}", "$why $detail")
        val next = ladder?.fail(why, detail)
        publishAttempts()
        lens?.let { prefs.setGoodConfig(it.id, null) }
        if (next != null) {
            // give the HAL a moment to close the previous session before the next try
            main.postDelayed({ if (!released) attempt() }, 300)
        } else {
            provider?.let { teardown(it) }
            CameraDiag.update { it.copy(bindExhausted = true) }
            CameraDiag.event("all camera configurations failed")
            _status.value = _status.value.copy(phase = CamPhase.FAILED, camera = null)
        }
    }

    private fun publishAttempts() {
        val l = lens?.id ?: "?"
        val list = ladder?.attempts?.map { AttemptDiag(it.index, l, it.config.describe(), it.outcome.name, it.detail) } ?: emptyList()
        CameraDiag.update { it.copy(attempts = list) }
    }

    private fun teardown(p: ProcessCameraProvider) {
        main.removeCallbacks(tick)
        stateObserver?.let { o -> camera?.cameraInfo?.cameraState?.removeObserver(o) }
        stateObserver = null
        analysis?.clearAnalyzer()
        runCatching { p.unbindAll() }
        preview = null; analysis = null; camera = null
    }

    fun release() {
        released = true
        main.removeCallbacksAndMessages(null)
        provider?.let { teardown(it) }
    }

    companion object {
        /** The lens to open: the front one, or the chosen back lens (falling back to any back, then any). */
        fun pick(lenses: List<LensOption>, front: Boolean, backId: String?): LensOption? =
            if (front) lenses.firstOrNull { it.front } ?: lenses.firstOrNull()
            else lenses.firstOrNull { !it.front && it.id == backId } ?: lenses.firstOrNull { !it.front } ?: lenses.firstOrNull()

        fun errName(code: Int) = when (code) {
            CameraState.ERROR_MAX_CAMERAS_IN_USE -> "MAX_CAMERAS_IN_USE"
            CameraState.ERROR_CAMERA_IN_USE -> "CAMERA_IN_USE"
            CameraState.ERROR_OTHER_RECOVERABLE_ERROR -> "OTHER_RECOVERABLE_ERROR"
            CameraState.ERROR_STREAM_CONFIG -> "STREAM_CONFIG"
            CameraState.ERROR_CAMERA_DISABLED -> "CAMERA_DISABLED"
            CameraState.ERROR_CAMERA_FATAL_ERROR -> "CAMERA_FATAL_ERROR"
            CameraState.ERROR_DO_NOT_DISTURB_MODE_ENABLED -> "DO_NOT_DISTURB_MODE_ENABLED"
            else -> "ERROR_$code"
        }
    }
}

/** Phone, Android and app version for the diagnostics (no identifiers beyond the model name). */
fun initDeviceInfo(context: Context) {
    val app = runCatching {
        val pi = context.packageManager.getPackageInfo(context.packageName, 0)
        "${pi.versionName} (${if (android.os.Build.VERSION.SDK_INT >= 28) pi.longVersionCode else @Suppress("DEPRECATION") pi.versionCode.toLong()})"
    }.getOrDefault("?")
    CameraDiag.update {
        it.copy(device = "${android.os.Build.MANUFACTURER} ${android.os.Build.MODEL} (${android.os.Build.DEVICE})",
            android = "${android.os.Build.VERSION.RELEASE} (API ${android.os.Build.VERSION.SDK_INT})", app = app)
    }
}
