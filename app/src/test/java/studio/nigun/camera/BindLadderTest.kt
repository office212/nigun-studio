package studio.nigun.camera

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BindLadderTest {
    private val ns30 = 33_333_333L
    private val ns60 = 16_666_666L
    /** A typical phone front camera: advertises [60,60] but its streams only reach 30 fps at our sizes. */
    private val fakes60 = LensCaps(listOf(15 to 30, 30 to 30, 60 to 60), yuvMinFrameNs = ns30, previewMinFrameNs = ns30)
    private val real60 = LensCaps(listOf(15 to 30, 30 to 30, 30 to 60, 60 to 60), yuvMinFrameNs = ns60, previewMinFrameNs = ns60)
    private val no30 = LensCaps(listOf(7 to 24, 10 to 24))

    @Test fun sixtyIsOfferedOnlyWhenTheStreamsCanDeliverIt() {
        assertFalse(BindPlanner.supports60(fakes60))
        assertTrue(BindPlanner.supports60(real60))
        assertFalse("unknown frame durations count as no", BindPlanner.supports60(LensCaps(listOf(60 to 60))))
        assertEquals(60 to 60, BindPlanner.range60(real60))
    }

    @Test fun planIsThirtyFirstAndCapsThePreview() {
        val p = BindPlanner.plan(fakes60, want60 = true)
        assertEquals(listOf("30fps", "auto-fps", "camera-defaults", "analysis-only"), p.map { it.name })
        assertEquals(30 to 30, p[0].fps)
        assertEquals(Dim(1280, 960), p[0].previewMax)
        assertEquals(Dim(640, 480), p[0].analysisSize)
        assertNull("second step forces no frame rate", p[1].fps)
        assertFalse(p.last().withPreview)
    }

    @Test fun sixtyComesFirstOnlyWhenAskedAndSupported() {
        assertEquals("60fps", BindPlanner.plan(real60, want60 = true).first().name)
        assertEquals("30fps", BindPlanner.plan(real60, want60 = false).first().name)
    }

    @Test fun lensWithoutAThirtyRangeSkipsTheFixedRateStep() {
        assertEquals(listOf("auto-fps", "camera-defaults", "analysis-only"), BindPlanner.plan(no30, false).map { it.name })
    }

    @Test fun ladderWalksDownOnEveryKindOfFailureAndRecordsIt() {
        val l = BindLadder(BindPlanner.plan(fakes60, false))
        l.begin()
        assertEquals("auto-fps", l.fail(BindFailure.BIND_EXCEPTION, "IllegalArgumentException: No supported surface combination")?.name)
        l.begin()
        assertEquals("camera-defaults", l.fail(BindFailure.STREAM_CONFIG, "STREAM_CONFIG")?.name)
        l.begin()
        assertEquals("analysis-only", l.fail(BindFailure.NO_FRAMES, "no frame")?.name)
        l.begin()
        assertNull(l.fail(BindFailure.CAMERA_ERROR, "CAMERA_FATAL_ERROR"))
        assertTrue(l.exhausted)
        assertEquals(4, l.attempts.size)
        assertTrue(l.attempts.all { it.outcome == BindLadder.Outcome.FAILED })
        assertEquals("BIND_EXCEPTION: IllegalArgumentException: No supported surface combination", l.attempts[0].detail)
    }

    @Test fun streamingMarksTheAttemptAndReset() {
        val l = BindLadder(BindPlanner.plan(fakes60, false))
        l.begin(); l.bound(); l.streaming()
        assertEquals(BindLadder.Outcome.STREAMING, l.attempts.single().outcome)
        l.fail(BindFailure.NO_FRAMES, null)
        l.reset()
        assertEquals(0, l.index); assertFalse(l.exhausted)
        assertEquals("camera-defaults", l.safest().name)
        l.startAt(1); assertEquals("auto-fps", l.current.name)
        l.startAt(99); assertEquals("auto-fps", l.current.name)
    }

    /**
     * Simulated HAL like the suspected S25 failure: any forced frame-rate range makes the session produce no
     * frames, and previews above 1920x1440 are refused. The ladder must end on a streaming configuration.
     */
    @Test fun simulatedHalThatRefusesForcedFpsEndsStreaming() {
        fun hal(c: BindConfig): BindFailure? = when {
            c.fps != null -> BindFailure.NO_FRAMES
            c.previewMax != null && c.previewMax.pixels > 1920L * 1440 -> BindFailure.STREAM_CONFIG
            else -> null
        }
        val l = BindLadder(BindPlanner.plan(real60, want60 = true))
        var cfg: BindConfig? = l.begin()
        var guard = 0
        while (cfg != null && guard++ < 10) {
            val f = hal(cfg)
            if (f == null) { l.bound(); l.streaming(); break }
            cfg = l.fail(f, null)?.also { l.begin() }
        }
        assertFalse(l.exhausted)
        assertEquals("auto-fps", l.current.name)
        assertEquals(listOf("FAILED", "FAILED", "STREAMING"), l.attempts.map { it.outcome.name })
    }
}
