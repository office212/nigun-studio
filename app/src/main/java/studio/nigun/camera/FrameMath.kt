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
fun meanLuma(buf: java.nio.ByteBuffer, width: Int, height: Int, rowStride: Int, pixelStride: Int = 4, grid: Int = 24): Float =
    lumaStats(buf, width, height, rowStride, pixelStride, grid).mean

/** Brightness of a frame: [mean] 0..255 and [contrast], the standard deviation of the sampled luma (0..~128). */
data class LumaStats(val mean: Float, val contrast: Float)

/**
 * Mean and spread of the luma on the same coarse grid as [meanLuma]. A low spread means a flat, washed-out or
 * fogged picture in which the hand does not stand out from the background, even when the mean looks fine.
 */
fun lumaStats(buf: java.nio.ByteBuffer, width: Int, height: Int, rowStride: Int, pixelStride: Int = 4, grid: Int = 24): LumaStats {
    if (width <= 0 || height <= 0) return LumaStats(0f, 0f)
    var sum = 0L; var sq = 0L; var n = 0
    for (gy in 0 until grid) {
        val y = (gy * 2 + 1) * height / (grid * 2)
        for (gx in 0 until grid) {
            val x = (gx * 2 + 1) * width / (grid * 2)
            val i = y * rowStride + x * pixelStride
            if (i + 2 >= buf.limit()) continue
            val r = buf.get(i).toInt() and 0xFF
            val g = buf.get(i + 1).toInt() and 0xFF
            val b = buf.get(i + 2).toInt() and 0xFF
            val l = (r * 299 + g * 587 + b * 114) / 1000
            sum += l; sq += l.toLong() * l
            n++
        }
    }
    if (n == 0) return LumaStats(0f, 0f)
    val mean = sum.toDouble() / n
    val v = (sq.toDouble() / n - mean * mean).coerceAtLeast(0.0)
    return LumaStats(mean.toFloat(), Math.sqrt(v).toFloat())
}

/** How usable the light is for hand tracking, from [LumaStats]. */
enum class Lighting { UNKNOWN, BLACK, DARK, DIM, GOOD, BRIGHT, FLAT }

object LightingRules {
    /** Below: the lens is covered or the privacy switch is on. Same as [DiagRules.BLACK_LUMA]. */
    const val BLACK = 3f
    /** Below: tracking mostly fails (MediaPipe loses fingers). Same as [DiagRules.DARK_LUMA]. */
    const val DARK = 35f
    /** Below: works, but fast moves blur (longer exposure); more light helps. */
    const val DIM = 70f
    /** Above: blown out, the hand's edges disappear. */
    const val BRIGHT = 225f
    /** Spread below this: a flat picture (backlight, fog, a hand against a same-coloured wall). */
    const val FLAT_CONTRAST = 14f

    fun assess(mean: Float, contrast: Float): Lighting = when {
        mean < 0f -> Lighting.UNKNOWN
        mean <= BLACK -> Lighting.BLACK
        mean < DARK -> Lighting.DARK
        mean > BRIGHT -> Lighting.BRIGHT
        contrast in 0f..FLAT_CONTRAST -> Lighting.FLAT
        mean < DIM -> Lighting.DIM
        else -> Lighting.GOOD
    }
}
