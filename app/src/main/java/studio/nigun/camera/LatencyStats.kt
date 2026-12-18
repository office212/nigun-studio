package studio.nigun.camera

/** Timings of one processed frame, in nanoseconds. [captureToEntryNs] is -1 when the camera clock is unusable. */
class FrameTiming(val frameNs: Long, val captureToEntryNs: Long, val detectNs: Long, val gestureNs: Long)

/** Smoothed latency figures for display. */
data class LatencyView(
    val fps: Float = 0f,
    val captureToAppMs: Float = -1f,
    val detectMs: Float = 0f,
    val gestureMs: Float = 0f,
    val frames: Int = 0,
) {
    /** Total motion-to-sound estimate: the measured stages plus the audio output latency. */
    fun totalMs(audioMs: Float): Float = maxOf(0f, captureToAppMs) + detectMs + gestureMs + maxOf(0f, audioMs)
}

/** Exponential moving averages over frames; thread-confined to the tracking thread. */
class LatencyStats(private val alpha: Float = 0.1f) {
    private var lastFrame = Long.MIN_VALUE
    private var fps = 0f
    private var cap = -1f
    private var det = 0f
    private var ges = 0f
    private var n = 0

    fun add(t: FrameTiming): LatencyView {
        if (lastFrame != Long.MIN_VALUE && t.frameNs > lastFrame) {
            val inst = 1e9f / (t.frameNs - lastFrame)
            fps = if (fps == 0f) inst else fps + alpha * (inst - fps)
        }
        lastFrame = t.frameNs
        fun ema(old: Float, ns: Long) = if (n == 0 || old < 0f) ns / 1e6f else old + alpha * (ns / 1e6f - old)
        cap = if (t.captureToEntryNs < 0) -1f else ema(cap, t.captureToEntryNs)
        det = ema(det, t.detectNs)
        ges = ema(ges, t.gestureNs)
        n++
        return LatencyView(fps, cap, det, ges, n)
    }

    fun reset() { lastFrame = Long.MIN_VALUE; fps = 0f; cap = -1f; det = 0f; ges = 0f; n = 0 }
}
