package studio.nigun.camera

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Matrix
import android.os.SystemClock
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import com.google.mediapipe.framework.image.BitmapImageBuilder
import com.google.mediapipe.tasks.core.BaseOptions
import com.google.mediapipe.tasks.core.Delegate
import com.google.mediapipe.tasks.vision.core.RunningMode
import com.google.mediapipe.tasks.vision.handlandmarker.HandLandmarker
import com.google.mediapipe.tasks.vision.handlandmarker.HandLandmarkerResult
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * Camera frames to hand landmarks with MediaPipe Hand Landmarker (LIVE_STREAM mode, two hands),
 * entirely on the device.
 *
 * Runs on the CPU unless the person turned the GPU on; a GPU that fails to start, fails on a frame, or
 * killed the app last time falls back to the CPU and says so. Every stage is counted for the diagnostics:
 * frames in, frames dropped because the model is not ready, conversion and detection failures, results.
 *
 * Frames arrive from CameraX [analyzer] (RGBA_8888, keep-only-latest); each is rotated upright,
 * timestamped and handed to MediaPipe; results come back on MediaPipe's thread and are passed to
 * [onFrame] as a [HandFrame] (mirrored for the front camera) with its [FrameTiming] stages.
 */
class HandTracker(
    private val context: Context,
    private val onFrame: (HandFrame, captureToEntryNs: Long, detectNs: Long) -> Unit,
) {
    private val prefs = CameraPrefs(context)

    private val _accel = MutableStateFlow<Accel?>(null)
    /** Active delegate, null while loading. */
    val accel: StateFlow<Accel?> = _accel
    private val _error = MutableStateFlow<String?>(null)
    /** Why the model could not start (null while fine or loading). */
    val error: StateFlow<String?> = _error

    /** Mirror x (front camera, so the picture behaves like a mirror). */
    @Volatile var mirror = false
    /** The camera reports capture time on SystemClock.elapsedRealtimeNanos (SENSOR_INFO_TIMESTAMP_SOURCE_REALTIME). */
    @Volatile var realtimeClock = false
    private val _clockUsable = MutableStateFlow(true)
    /** False once frames showed that the capture timestamp cannot be compared with the system clock. */
    val clockUsable: StateFlow<Boolean> = _clockUsable

    private val worker: ExecutorService = Executors.newSingleThreadExecutor { Thread(it, "nigun-hands-init") }
    @Volatile private var landmarker: HandLandmarker? = null
    @Volatile private var generation = 0
    @Volatile private var closed = false
    @Volatile private var wantGpu = false
    @Volatile private var confidence = 0.5f
    private var builtConfidence = -1f
    private val clock = MonotonicMs()
    private val matrix = Matrix()

    // counters (read by the diagnostics ticker)
    val framesIn = AtomicLong(); val framesSent = AtomicLong(); val results = AtomicLong()
    val droppedNoModel = AtomicLong(); val convertErrors = AtomicLong(); val detectErrors = AtomicLong()
    @Volatile var lastFrameAtMs = 0L; private set
    @Volatile var lastResultAtMs = 0L; private set
    @Volatile var lastHandAtMs = 0L; private set
    @Volatile var luma = -1f; private set
    @Volatile var contrast = -1f; private set
    @Volatile var hands = 0; private set
    @Volatile var bestScore = 0f; private set
    @Volatile var frameSize: String? = null; private set
    @Volatile var rotation = 0; private set
    private var firstFrameReported = false

    // Small ring of in-flight frames keyed by the MediaPipe timestamp (LIVE_STREAM may drop frames).
    private val ringTs = LongArray(16)
    private val ringCapture = LongArray(16)
    private val ringEntry = LongArray(16)
    private val ringAspect = FloatArray(16)
    private val ringMirror = BooleanArray(16)
    private var ringPos = 0

    /** Starts loading the model. [gpu]: the person's choice; ignored (CPU) after a GPU crash. */
    fun start(gpu: Boolean = prefs.useGpu, minConfidence: Float = confidence) {
        confidence = minConfidence
        if (prefs.gpuStarting) {
            // The app died while the GPU delegate was starting or running its first frame last time.
            prefs.gpuStarting = false
            prefs.gpuCrashed = true
            prefs.useGpu = false
            CameraDiag.event("GPU delegate crashed the app last time: switched to CPU")
        }
        wantGpu = gpu && !prefs.gpuCrashed
        CameraDiag.update { it.copy(gpuRequested = gpu) }
        worker.execute { create(if (wantGpu) Accel.GPU else Accel.CPU, null) }
    }

    /** Switch between GPU and CPU (the person's toggle). */
    fun setGpu(gpu: Boolean) {
        prefs.useGpu = gpu
        if (gpu) prefs.gpuCrashed = false
        wantGpu = gpu
        CameraDiag.update { it.copy(gpuRequested = gpu) }
        runCatching { worker.execute { create(if (gpu) Accel.GPU else Accel.CPU, null) } }
    }

    /**
     * Minimum detection and presence confidence for MediaPipe itself. Rebuilding the landmarker takes a moment,
     * so small changes are ignored and the rebuild waits until the slider settles.
     */
    fun setConfidence(c: Float) {
        confidence = c
        debounce.removeCallbacks(rebuild)
        debounce.postDelayed(rebuild, 500)
    }

    private val debounce = android.os.Handler(android.os.Looper.getMainLooper())
    private val rebuild = Runnable {
        runCatching {
            worker.execute {
                val acc = _accel.value
                if (!closed && acc != null && kotlin.math.abs(builtConfidence - confidence) > 0.02f) create(acc, null)
            }
        }
    }

    /** Model asset: size and whether it is stored uncompressed (openFd only works then). */
    private fun probeModel() {
        var bytes = -1L; var stored: Boolean? = null
        try {
            context.assets.openFd(MODEL).use { bytes = it.length; stored = true }
        } catch (e: Exception) {
            stored = false
            runCatching { context.assets.open(MODEL).use { s -> var n = 0L; val b = ByteArray(65536); while (true) { val r = s.read(b); if (r < 0) break; n += r }; bytes = n } }
                .onFailure { stored = null; CameraDiag.error("model", "asset $MODEL missing: ${it.message}") }
        }
        CameraDiag.update { it.copy(modelBytes = bytes, modelStored = stored) }
    }

    private fun create(accel: Accel, note: String?) {
        if (closed) return
        val gen = ++generation
        _accel.value = null
        val old = landmarker
        landmarker = null
        runCatching { old?.close() }
        val t0 = SystemClock.elapsedRealtime()
        CameraDiag.update { it.copy(model = ModelState.LOADING, modelStartedAtMs = CameraDiag.clock(), modelError = null, delegate = null) }
        if (gen == 1) probeModel()
        CameraDiag.event("loading hand model on $accel")
        try {
            if (accel == Accel.GPU) prefs.gpuStarting = true
            val c = confidence
            val base = BaseOptions.builder()
                .setModelAssetPath(MODEL)
                .setDelegate(if (accel == Accel.GPU) Delegate.GPU else Delegate.CPU)
                .build()
            val opts = HandLandmarker.HandLandmarkerOptions.builder()
                .setBaseOptions(base)
                .setRunningMode(RunningMode.LIVE_STREAM)
                .setNumHands(2)
                .setMinHandDetectionConfidence(c)
                .setMinHandPresenceConfidence(c)
                .setMinTrackingConfidence(0.5f)
                .setResultListener { r, _ -> onResult(r, gen) }
                .setErrorListener { e -> onError(accel, gen, e) }
                .build()
            val lm = HandLandmarker.createFromOptions(context, opts)
            if (closed || gen != generation) { runCatching { lm.close() }; return }
            builtConfidence = c
            landmarker = lm
            _accel.value = accel
            _error.value = null
            val ms = SystemClock.elapsedRealtime() - t0
            CameraDiag.update { it.copy(model = ModelState.READY, delegate = accel, modelInitMs = ms, delegateNote = note) }
            CameraDiag.event("hand model ready on $accel in $ms ms")
            if (accel == Accel.CPU) prefs.gpuStarting = false
        } catch (e: Throwable) {
            prefs.gpuStarting = false
            val msg = describe(e)
            if (accel == Accel.GPU) {
                CameraDiag.error("model GPU", msg)
                create(Accel.CPU, "GPU failed to start: $msg")
            } else {
                _error.value = msg
                CameraDiag.update { it.copy(model = ModelState.FAILED, modelError = msg) }
                CameraDiag.error("model", msg)
            }
        }
    }

    private fun onError(accel: Accel, gen: Int, e: RuntimeException) {
        if (closed || gen != generation) return
        val msg = describe(e)
        detectErrors.incrementAndGet()
        CameraDiag.error("detect $accel", msg)
        // A GPU delegate can build but fail on the first frames on some drivers: retry on the CPU once.
        if (accel == Accel.GPU) {
            prefs.gpuStarting = false
            runCatching { worker.execute { if (generation == gen) create(Accel.CPU, "GPU failed while running: $msg") } }
        }
    }

    val analyzer = ImageAnalysis.Analyzer { image -> analyze(image) }

    private fun analyze(image: ImageProxy) {
        val entry = SystemClock.elapsedRealtimeNanos()
        val n = framesIn.incrementAndGet()
        lastFrameAtMs = CameraDiag.clock()
        if (!firstFrameReported) {
            firstFrameReported = true
            CameraDiag.event("first camera frame ${image.width}x${image.height}, format ${image.format}, rotation ${image.imageInfo.rotationDegrees}")
        }
        frameSize = "${image.width}x${image.height}"
        rotation = image.imageInfo.rotationDegrees
        // brightness every 8th frame, from the raw RGBA plane (tells black frames from a dark room)
        if (n % 8 == 1L) runCatching {
            val p = image.planes[0]
            val st = lumaStats(p.buffer, image.width, image.height, p.rowStride, p.pixelStride)
            luma = st.mean; contrast = st.contrast
        }
        val lm = landmarker
        if (lm == null || closed) { droppedNoModel.incrementAndGet(); image.close(); return }
        val gen = generation
        val capture = image.imageInfo.timestamp
        val rot = image.imageInfo.rotationDegrees
        val bitmap: Bitmap
        try {
            bitmap = image.toBitmap()
        } catch (e: Throwable) {
            convertErrors.incrementAndGet()
            CameraDiag.error("convert", describe(e))
            return
        } finally {
            image.close()
        }
        val upright = if (rot == 0) bitmap else {
            matrix.reset(); matrix.postRotate(rot.toFloat())
            Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, false)
        }
        val ts = clock.next(entry)
        synchronized(ringTs) {
            val i = ringPos; ringPos = (ringPos + 1) % ringTs.size
            ringTs[i] = ts; ringCapture[i] = capture; ringEntry[i] = entry
            ringAspect[i] = upright.width.toFloat() / upright.height; ringMirror[i] = mirror
        }
        try {
            lm.detectAsync(BitmapImageBuilder(upright).build(), ts)
            framesSent.incrementAndGet()
        } catch (e: Throwable) {
            // A landmarker being replaced (GPU -> CPU, new confidence) rejects frames: that is not a failure.
            if (gen == generation && !closed) {
                val c = detectErrors.incrementAndGet()
                if (c <= 3 || c % 50 == 0L) CameraDiag.error("detectAsync", describe(e))
            }
        }
    }

    private fun onResult(result: HandLandmarkerResult, gen: Int) {
        if (gen != generation) return
        val now = SystemClock.elapsedRealtimeNanos()
        val r = results.incrementAndGet()
        lastResultAtMs = CameraDiag.clock()
        if (r == 1L) {
            CameraDiag.event("first hand-model result")
            // The GPU survived its first frame: it does not crash this device.
            prefs.gpuStarting = false
        }
        val ts = result.timestampMs()
        var capture = 0L; var entry = now; var aspect = 0.75f; var mir = mirror
        synchronized(ringTs) {
            for (i in ringTs.indices) if (ringTs[i] == ts) {
                capture = ringCapture[i]; entry = ringEntry[i]; aspect = ringAspect[i]; mir = ringMirror[i]; break
            }
        }
        // The capture timestamp is only comparable when the camera uses the realtime clock; even then check it is plausible.
        val camDelay = entry - capture
        val clockOk = realtimeClock && camDelay in 0..500_000_000L
        if (_clockUsable.value != clockOk) _clockUsable.value = clockOk
        val out = ArrayList<HandObs>(2)
        val lms = result.landmarks()
        val hd = result.handedness()
        var best = 0f
        for (h in lms.indices) {
            val pts = lms[h]
            if (pts.size < Lm.COUNT) continue
            val xy = FloatArray(Lm.COUNT * 2)
            for (i in 0 until Lm.COUNT) {
                val x = pts[i].x()
                xy[i * 2] = if (mir) 1f - x else x
                xy[i * 2 + 1] = pts[i].y()
            }
            // MediaPipe already gated detection and presence; this score is its left/right certainty, shown only.
            val score = hd.getOrNull(h)?.firstOrNull()?.score() ?: 1f
            best = maxOf(best, score)
            out += HandObs(xy, score)
        }
        hands = out.size; bestScore = best
        if (out.isNotEmpty()) lastHandAtMs = lastResultAtMs
        // Gestures are timed by capture time when that clock is usable, so frame-to-frame jitter in processing does not distort speeds.
        val t = if (clockOk) capture else entry
        onFrame(HandFrame(t, out, aspect), if (clockOk) camDelay else -1L, now - entry)
    }

    /** Copies the live counters into the diagnostics (called a few times a second by the UI). */
    fun publish(inMeter: RateMeter, outMeter: RateMeter) {
        val t = SystemClock.elapsedRealtimeNanos()
        val inFps = inMeter.sample(framesIn.get(), t)
        val outFps = outMeter.sample(results.get(), t)
        CameraDiag.update {
            it.copy(
                framesIn = framesIn.get(), framesSent = framesSent.get(), results = results.get(),
                droppedNoModel = droppedNoModel.get(), convertErrors = convertErrors.get(), detectErrors = detectErrors.get(),
                inFps = inFps, resultFps = outFps, lastFrameAtMs = lastFrameAtMs, lastResultAtMs = lastResultAtMs,
                lastHandAtMs = lastHandAtMs, luma = luma, contrast = contrast, hands = hands, bestScore = bestScore,
                frameSize = frameSize, rotation = rotation,
                firstFrameAtMs = if (it.firstFrameAtMs == 0L && lastFrameAtMs > 0) lastFrameAtMs else it.firstFrameAtMs,
            )
        }
    }

    /** New camera binding: frame counters start over so "first frame" means this binding. */
    fun newBinding() { firstFrameReported = false; lastFrameAtMs = 0L; luma = -1f; contrast = -1f; hands = 0 }

    fun close() {
        closed = true
        debounce.removeCallbacks(rebuild)
        // Leaving the screen normally is not a GPU crash (a native crash never gets here).
        prefs.gpuStarting = false
        generation++
        worker.execute { runCatching { landmarker?.close() }; landmarker = null }
        worker.shutdown()
    }

    companion object {
        const val MODEL = "hand_landmarker.task"

        /** Exception text with its class and the first cause, for people who send the report to a developer. */
        fun describe(e: Throwable): String {
            val own = "${e.javaClass.simpleName}: ${e.message ?: "(no message)"}"
            val cause = e.cause?.takeIf { it !== e }?.let { " / caused by ${it.javaClass.simpleName}: ${it.message}" } ?: ""
            return (own + cause).take(400)
        }
    }
}
