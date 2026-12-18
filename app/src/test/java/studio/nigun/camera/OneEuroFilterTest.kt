package studio.nigun.camera

import kotlin.math.abs
import kotlin.math.sqrt
import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class OneEuroFilterTest {
    private val dt = 33_333_333L

    @Test fun firstSamplePassesThroughAndConstantStaysConstant() {
        val f = OneEuroFilter(1.0, 0.5)
        assertEquals(0.42, f.filter(0.42, 0), 1e-12)
        for (i in 1..100) assertEquals(0.42, f.filter(0.42, i * dt), 1e-9)
    }

    @Test fun reducesJitterOnAStillSignal() {
        val rnd = Random(7)
        val f = OneEuroFilter(1.0, 0.0)
        val raw = DoubleArray(300) { 0.5 + (rnd.nextDouble() - 0.5) * 0.02 }
        val out = raw.mapIndexed { i, v -> f.filter(v, i * dt) }
        fun sd(a: List<Double>): Double { val m = a.average(); return sqrt(a.sumOf { (it - m) * (it - m) } / a.size) }
        val sdRaw = sd(raw.drop(30)); val sdOut = sd(out.drop(30))
        assertTrue("filtered sd $sdOut should be well below raw $sdRaw", sdOut < sdRaw * 0.5)
    }

    @Test fun speedCoefficientCutsLagOnFastMotion() {
        val slow = OneEuroFilter(1.0, 0.0)
        val fast = OneEuroFilter(1.0, 5.0)
        var lagSlow = 0.0; var lagFast = 0.0
        for (i in 0..30) {
            val x = i * 0.03   // 0.9 units per second
            lagSlow = x - slow.filter(x, i * dt)
            lagFast = x - fast.filter(x, i * dt)
        }
        assertTrue("beta should reduce lag ($lagFast vs $lagSlow)", lagFast < lagSlow * 0.5)
        assertTrue(lagFast >= 0)
    }

    @Test fun resetForgetsHistory() {
        val f = OneEuroFilter(1.0, 0.0)
        f.filter(0.0, 0); f.filter(0.0, dt)
        f.reset()
        assertEquals(1.0, f.filter(1.0, 2 * dt), 1e-12)
    }

    @Test fun nonIncreasingTimeKeepsValue() {
        val f = OneEuroFilter()
        f.filter(0.1, 100)
        assertTrue(abs(f.filter(0.9, 100) - 0.1) < 1e-12)
    }
}

class LatencyStatsTest {
    @Test fun averagesAndTotal() {
        val s = LatencyStats(alpha = 1f)
        var v = s.add(FrameTiming(0, 20_000_000, 12_000_000, 100_000))
        v = s.add(FrameTiming(16_666_667, 20_000_000, 12_000_000, 100_000))
        assertEquals(60f, v.fps, 0.1f)
        assertEquals(20f, v.captureToAppMs, 1e-3f)
        assertEquals(12f, v.detectMs, 1e-3f)
        assertEquals(20f + 12f + 0.1f + 10f, v.totalMs(10f), 1e-3f)
        // unknown camera clock: that stage is left out of the total
        val u = LatencyStats().add(FrameTiming(0, -1, 12_000_000, 0))
        assertEquals(-1f, u.captureToAppMs, 0f)
        assertEquals(12f, u.totalMs(-1f), 1e-3f)
    }
}
