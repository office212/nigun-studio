package studio.nigun.audio

import android.os.SystemClock

/**
 * Touch-to-sound latency, measured on the phone in three parts:
 *  1. touch -> engine: from the touch event's own timestamp (when the panel reported the finger) to
 *     the moment the note is handed to the engine; measured for every key press;
 *  2. engine -> buffer: the note is picked up at the start of the next audio callback (at most one
 *     burst; on average half of it), then waits behind the buffered audio;
 *  3. buffer -> speaker: the output latency the audio driver reports (AAudio timestamps).
 * Parts 2 and 3 come from the running stream (AudioController.info).
 */
object TouchLatency {
    private val samples = FloatArray(64)
    private var count = 0
    private var next = 0

    /** Call right after a touch has been turned into a note for the engine. */
    @JvmStatic fun noteSent(eventUptimeMs: Long) {
        // round 6: to the microsecond where the system gives the touch's own nanosecond time (Android 14+);
        // otherwise whole milliseconds
        val ns = studio.nigun.ui.instruments.TouchSize.downNanos(eventUptimeMs)
        val d = if (ns > 0 && android.os.Build.VERSION.SDK_INT >= 34) (SystemClock.uptimeNanos() - ns) / 1e6f
            else (SystemClock.uptimeMillis() - eventUptimeMs).toFloat()
        if (d < 0f || d > 1000f) return
        synchronized(this) { samples[next] = d; next = (next + 1) % samples.size; if (count < samples.size) count++ }
    }

    data class Stats(val n: Int, val medianMs: Float, val p95Ms: Float)

    fun stats(): Stats = synchronized(this) {
        if (count == 0) return Stats(0, -1f, -1f)
        val s = samples.copyOf(count).sorted()
        Stats(count, s[count / 2], s[((count - 1) * 95) / 100])
    }

    fun reset() = synchronized(this) { count = 0; next = 0 }

    /** Total touch-to-sound estimate: touch->engine median + half a burst + the whole buffer + the reported output latency. */
    fun totalMs(info: AudioController.StreamInfo): Float {
        val st = stats()
        if (st.n == 0 || info.sampleRate <= 0) return -1f
        val burstMs = info.burst * 1000f / info.sampleRate
        val out = if (info.latencyMs >= 0f) info.latencyMs else info.bufferFrames * 1000f / info.sampleRate
        return st.medianMs + burstMs / 2f + out
    }
}
