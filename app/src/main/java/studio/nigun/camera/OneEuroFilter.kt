package studio.nigun.camera

import kotlin.math.PI
import kotlin.math.abs

/**
 * The 1€ filter (Casiez, Roussel, Vogel, CHI 2012): a low-pass filter whose cutoff rises with speed,
 * so a still hand stops jittering while a fast hand is followed with little lag.
 *
 * @param minCutoff cutoff in Hz when the signal is still. Lower = less jitter, more lag at slow speeds.
 * @param beta how fast the cutoff grows with speed (units: Hz per signal unit per second).
 * @param dCutoff cutoff in Hz for the derivative estimate.
 */
class OneEuroFilter(var minCutoff: Double = 1.0, var beta: Double = 0.0, var dCutoff: Double = 1.0) {
    private var xHat = 0.0
    private var dxHat = 0.0
    private var tPrev = 0L
    private var initialized = false

    val value: Double get() = xHat
    /** Filtered derivative of the signal (units per second). */
    val derivative: Double get() = dxHat

    fun reset() { initialized = false; dxHat = 0.0 }

    /** Filters sample [x] taken at [tNanos] (any monotonic clock). */
    fun filter(x: Double, tNanos: Long): Double {
        if (!initialized) {
            initialized = true
            xHat = x; dxHat = 0.0; tPrev = tNanos
            return x
        }
        val dt = (tNanos - tPrev) / 1e9
        if (dt <= 0.0) return xHat
        tPrev = tNanos
        val dx = (x - xHat) / dt
        dxHat += alpha(dt, dCutoff) * (dx - dxHat)
        val cutoff = minCutoff + beta * abs(dxHat)
        xHat += alpha(dt, cutoff) * (x - xHat)
        return xHat
    }

    private fun alpha(dt: Double, cutoff: Double): Double {
        val tau = 1.0 / (2.0 * PI * cutoff)
        return 1.0 / (1.0 + tau / dt)
    }
}
