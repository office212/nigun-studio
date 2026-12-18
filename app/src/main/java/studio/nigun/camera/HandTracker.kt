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
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * Camera frames to hand landmarks with MediaPipe Hand Landmarker (LIVE_STREAM mode, two hands),
 * entirely on the device. Tries the GPU delegate first and falls back to the CPU.
 *
 * Frames arrive from CameraX [analyzer] (RGBA_8888, keep-only-latest); each is rotated upright,
 * timestamped and handed to MediaPipe; results come back on MediaPipe's thread and are passed to
 * [onFrame] as a [HandFrame] (mirrored for the front camera) with its [FrameTiming] stages.
 */
class HandTracker(
    private val context: Context,
    private val onFrame: (HandFrame, captureToEntryNs: Long, detectNs: Long) -> Unit,
) {
    enum class Accel { GPU, CPU }

    private val _accel = MutableStateFlow<Accel?>(null)
    /** Active delegate, null while loading. */
    val accel: StateFlow<Accel?> = _accel
    private val _error = MutableStateFlow<String?>(null)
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
    @Volatile private var closed = false
    private var lastTsMs = 0L
    private val matrix = Matrix()

    // Small ring of in-flight frames keyed by the MediaPipe timestamp (LIVE_STREAM may drop frames).
    private val ringTs = LongArray(16)
    private val ringCapture = LongArray(16)
    private val ringEntry = LongArray(16)
    private val ringAspect = FloatArray(16)
    private val ringMirror = BooleanArray(16)
    private var ringPos = 0

    fun start() { worker.execute { create(Accel.GPU) } }

    private fun create(accel: Accel) {
        if (closed) return
        _accel.value = null
        landmarker?.close(); landmarker = null
        try {
            val base = BaseOptions.builder()
                .setModelAssetPath("hand_landmarker.task")
                .setDelegate(if (accel == Accel.GPU) Delegate.GPU else Delegate.CPU)
                .build()
            val opts = HandLandmarker.HandLandmarkerOptions.builder()
                .setBaseOptions(base)
                .setRunningMode(RunningMode.LIVE_STREAM)
                .setNumHands(2)
                // Detection gates are kept permissive; the app applies its own adjustable threshold.
                .setMinHandDetectionConfidence(0.4f)
                .setMinHandPresenceConfidence(0.4f)
                .setMinTrackingConfidence(0.4f)
                .setResultListener(::onResult)
                .setErrorListener { e -> onError(accel, e) }
                .build()
            landmarker = HandLandmarker.createFromOptions(context, opts)
            _accel.value = accel
            _error.value = null
        } catch (e: Throwable) {
            if (accel == Accel.GPU) create(Accel.CPU) else _error.value = e.message ?: e.javaClass.simpleName
        }
    }

    private fun onError(accel: Accel, e: RuntimeException) {
        // A GPU delegate can build but fail on the first frames on some drivers: retry on the CPU once.
        if (accel == Accel.GPU && !closed) runCatching { worker.execute { create(Accel.CPU) } }
        else _error.value = e.message ?: e.javaClass.simpleName
    }

    val analyzer = ImageAnalysis.Analyzer { image -> analyze(image) }

    private fun analyze(image: ImageProxy) {
        val entry = SystemClock.elapsedRealtimeNanos()
        val lm = landmarker
        if (lm == null || closed) { image.close(); return }
        val capture = image.imageInfo.timestamp
        val rot = image.imageInfo.rotationDegrees
        val bitmap: Bitmap
        try {
            bitmap = image.toBitmap()
        } finally {
            image.close()
        }
        val upright = if (rot == 0) bitmap else {
            matrix.reset(); matrix.postRotate(rot.toFloat())
            Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, false)
        }
        var ts = entry / 1_000_000
        if (ts <= lastTsMs) ts = lastTsMs + 1
        lastTsMs = ts
        synchronized(ringTs) {
            val i = ringPos; ringPos = (ringPos + 1) % ringTs.size
            ringTs[i] = ts; ringCapture[i] = capture; ringEntry[i] = entry
            ringAspect[i] = upright.width.toFloat() / upright.height; ringMirror[i] = mirror
        }
        try {
            lm.detectAsync(BitmapImageBuilder(upright).build(), ts)
        } catch (e: Throwable) {
            // closed while a frame was in flight, or the graph rejected the frame: skip it
        }
    }

    private fun onResult(result: HandLandmarkerResult, @Suppress("UNUSED_PARAMETER") input: com.google.mediapipe.framework.image.MPImage) {
        val now = SystemClock.elapsedRealtimeNanos()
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
        val hands = ArrayList<HandObs>(2)
        val lms = result.landmarks()
        val hd = result.handedness()
        for (h in lms.indices) {
            val pts = lms[h]
            if (pts.size < Lm.COUNT) continue
            val xy = FloatArray(Lm.COUNT * 2)
            for (i in 0 until Lm.COUNT) {
                val x = pts[i].x()
                xy[i * 2] = if (mir) 1f - x else x
                xy[i * 2 + 1] = pts[i].y()
            }
            val score = hd.getOrNull(h)?.firstOrNull()?.score() ?: 1f
            hands += HandObs(xy, score)
        }
        // Gestures are timed by capture time when that clock is usable, so frame-to-frame jitter in processing does not distort speeds.
        val t = if (clockOk) capture else entry
        onFrame(HandFrame(t, hands, aspect), if (clockOk) camDelay else -1L, now - entry)
    }

    fun close() {
        closed = true
        worker.execute { landmarker?.close(); landmarker = null }
        worker.shutdown()
    }
}
