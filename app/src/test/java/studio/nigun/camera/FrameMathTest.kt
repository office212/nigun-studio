package studio.nigun.camera

import java.nio.ByteBuffer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class FrameMathTest {
    @Test fun timestampsAreStrictlyIncreasingMilliseconds() {
        val m = MonotonicMs()
        val base = 1_000_000_000_000L
        // three frames inside one millisecond, a clock step back, then normal frames
        val ns = longArrayOf(base, base + 200_000, base + 900_000, base - 5_000_000, base + 33_000_000, base + 66_000_000)
        val out = ns.map { m.next(it) }
        for (i in 1 until out.size) assertTrue("ts $i ${out[i]} > ${out[i - 1]}", out[i] > out[i - 1])
        assertEquals(base / 1_000_000, out[0])
        assertEquals(base / 1_000_000 + 33, out[4])
    }

    @Test fun rateMeterMeasuresAndDropsToZeroWhenFramesStop() {
        val r = RateMeter()
        r.sample(0, 0)
        assertEquals(30f, r.sample(15, 500_000_000L), 0.01f)
        assertEquals(30f, r.sample(30, 1_000_000_000L), 0.01f)
        assertEquals(0f, r.sample(30, 1_500_000_000L), 0f)
    }

    private fun frame(w: Int, h: Int, stride: Int, v: Int): ByteBuffer {
        val b = ByteBuffer.allocate(stride * h)
        for (y in 0 until h) for (x in 0 until w) {
            val i = y * stride + x * 4
            b.put(i, v.toByte()); b.put(i + 1, v.toByte()); b.put(i + 2, v.toByte()); b.put(i + 3, 0xFF.toByte())
        }
        return b
    }

    @Test fun meanLumaTellsBlackFromGreyWithRowPadding() {
        assertEquals(0f, meanLuma(frame(640, 480, 640 * 4 + 64, 0), 640, 480, 640 * 4 + 64), 0.01f)
        assertEquals(128f, meanLuma(frame(640, 480, 640 * 4 + 64, 128), 640, 480, 640 * 4 + 64), 1f)
        assertEquals(0f, meanLuma(ByteBuffer.allocate(0), 0, 0, 0), 0f)
    }
}
