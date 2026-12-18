package studio.nigun.camera

/**
 * MediaPipe LIVE_STREAM timestamps must be strictly increasing milliseconds, or detectAsync throws.
 * Converts a nanosecond clock reading into such a timestamp: two frames within the same millisecond, or a
 * clock that steps back, still get increasing values.
 */
class MonotonicMs {
    private var last = Long.MIN_VALUE
    @Synchronized fun next(nanos: Long): Long {
        var ms = nanos / 1_000_000L
        if (last != Long.MIN_VALUE && ms <= last) ms = last + 1
        last = ms
        return ms
    }
}

/** Events per second from a running counter, measured over the time between two [sample] calls. */
class RateMeter {
    private var lastCount = -1L
    private var lastNanos = 0L
    var rate = 0f; private set

    /** Feed the counter's current value; returns the rate since the previous call (smoothed lightly). */
    fun sample(count: Long, nanos: Long): Float {
        if (lastCount >= 0 && nanos > lastNanos) {
            val inst = (count - lastCount).coerceAtLeast(0) * 1e9f / (nanos - lastNanos)
            rate = if (rate == 0f) inst else rate * 0.5f + inst * 0.5f
            if (count == lastCount) rate = 0f
        }
        lastCount = count; lastNanos = nanos
        return rate
    }

    fun reset() { lastCount = -1L; rate = 0f }
}

/**
 * Average brightness (0..255) of an RGBA_8888 frame, sampled on a coarse grid so it costs microseconds.
 * Used to tell "the camera delivers black frames" (privacy toggle, covered lens) from "no hand in view".
 */
fun meanLuma(buf: java.nio.ByteBuffer, width: Int, height: Int, rowStride: Int, pixelStride: Int = 4, grid: Int = 24): Float {
    if (width <= 0 || height <= 0) return 0f
    var sum = 0L; var n = 0
    for (gy in 0 until grid) {
        val y = (gy * 2 + 1) * height / (grid * 2)
        for (gx in 0 until grid) {
            val x = (gx * 2 + 1) * width / (grid * 2)
            val i = y * rowStride + x * pixelStride
            if (i + 2 >= buf.limit()) continue
            val r = buf.get(i).toInt() and 0xFF
            val g = buf.get(i + 1).toInt() and 0xFF
            val b = buf.get(i + 2).toInt() and 0xFF
            sum += (r * 299 + g * 587 + b * 114) / 1000
            n++
        }
    }
    return if (n == 0) 0f else sum.toFloat() / n
}
