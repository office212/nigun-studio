package studio.nigun.ui.instruments

import androidx.compose.ui.geometry.Offset
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

/**
 * Finger velocity on simulated touches (round 5, "every press sounds equally loud"): light taps
 * (contact 0-0.3), medium (0.35-0.65) and firm strikes (0.7-1), each landing anywhere on the key
 * (position 0.32 + 0.68 x U(0.25, 0.95), as the keyboards call [strikeVelocity]). The medians must
 * span a musical range (the engine turns 0.28 -> 0.79 into 17.0 dB on the grand piano), and the
 * Settings curves must keep their order.
 */
class TouchVelocityTest {
    private fun median(xs: List<Float>) = xs.sorted()[xs.size / 2]

    private fun sim(curve: Int, lo: Float, hi: Float): Float {
        val r = Random(7)
        return median(List(4000) {
            val pos = 0.32f + 0.68f * (0.25f + 0.7f * r.nextFloat())
            val c = lo + (hi - lo) * r.nextFloat()
            strikeVelocity(pos, Tp(1, Offset.Zero, 0f, false, 0L, c), curve)
        })
    }

    @Test fun light_and_firm_strikes_are_far_apart() {
        val soft = sim(TouchCurve.NORMAL, 0f, 0.3f)
        val med = sim(TouchCurve.NORMAL, 0.35f, 0.65f)
        val hard = sim(TouchCurve.NORMAL, 0.7f, 1f)
        println("normal curve: light %.2f, medium %.2f, firm %.2f".format(soft, med, hard))
        assertTrue("light taps must be soft: $soft", soft in 0.2f..0.36f)
        assertTrue("medium in the middle: $med", med in 0.42f..0.62f)
        assertTrue("firm strikes must be loud: $hard", hard >= 0.7f)
        // v0.1.16's mapping gave 0.51 / 0.81 for the same touches
        assertTrue(hard / soft > 2.4f)
    }

    @Test fun curves_keep_their_order_and_every_touch_sounds() {
        for ((lo, hi) in listOf(0f to 0.3f, 0.35f to 0.65f, 0.7f to 1f)) {
            val s = sim(TouchCurve.SOFT, lo, hi); val n = sim(TouchCurve.NORMAL, lo, hi); val h = sim(TouchCurve.HARD, lo, hi)
            println("contact $lo-$hi: light curve %.2f, normal %.2f, firm curve %.2f".format(s, n, h))
            assertTrue(s > n && n > h)
        }
        for (c in 0..20) {
            val v = strikeVelocity(0.32f, Tp(1, Offset.Zero, 0f, false, 0L, c / 20f), TouchCurve.HARD)
            assertTrue(v >= 0.08f && v <= 1f)
        }
        // stylus: pressure is the velocity, through the same curve
        val pen = strikeVelocity(1f, Tp(1, Offset.Zero, 1f, true, 0L), TouchCurve.NORMAL)
        assertTrue(pen > 0.99f)
    }
}
