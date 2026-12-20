package studio.nigun.camera

import java.nio.ByteBuffer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** The numbers behind the Air screen's readiness strip: light and contrast, fps, detection time, hand, keyboard. */
class DiagnosticsReadinessTest {
    private fun frame(w: Int, h: Int, px: (Int, Int) -> Int): ByteBuffer {
        val b = ByteBuffer.allocate(w * h * 4)
        for (y in 0 until h) for (x in 0 until w) { val v = px(x, y).toByte(); val i = (y * w + x) * 4; b.put(i, v); b.put(i + 1, v); b.put(i + 2, v); b.put(i + 3, -1) }
        return b
    }

    @Test fun contrastTellsAFlatPictureFromAStructuredOne() {
        val flat = lumaStats(frame(96, 96) { _, _ -> 120 }, 96, 96, 96 * 4)
        assertEquals(120f, flat.mean, 0.5f); assertEquals(0f, flat.contrast, 0.5f)
        // half dark, half bright: mean ~ 120, spread ~ 80
        val split = lumaStats(frame(96, 96) { x, _ -> if (x < 48) 40 else 200 }, 96, 96, 96 * 4)
        assertEquals(120f, split.mean, 1f); assertEquals(80f, split.contrast, 1.5f)
        assertEquals(meanLuma(frame(96, 96) { x, _ -> if (x < 48) 40 else 200 }, 96, 96, 96 * 4), split.mean, 0.01f)
    }

    @Test fun lightingVerdicts() {
        assertEquals(Lighting.UNKNOWN, LightingRules.assess(-1f, -1f))
        assertEquals(Lighting.BLACK, LightingRules.assess(1f, 0f))
        assertEquals(Lighting.DARK, LightingRules.assess(20f, 10f))
        assertEquals(Lighting.DIM, LightingRules.assess(55f, 30f))
        assertEquals(Lighting.GOOD, LightingRules.assess(120f, 40f))
        assertEquals(Lighting.FLAT, LightingRules.assess(120f, 8f))
        assertEquals(Lighting.BRIGHT, LightingRules.assess(240f, 20f))
    }

    @Test fun fpsAndDetectionTimeFromFrameTimings() {
        val s = LatencyStats()
        var v = LatencyView()
        // 30 fps, 2 ms from capture to the app, 18 ms in the hand model
        for (i in 0 until 100) v = s.add(FrameTiming(i * 33_333_333L, 2_000_000L, 18_000_000L, 100_000L))
        assertEquals(30f, v.fps, 0.1f); assertEquals(18f, v.detectMs, 0.01f); assertEquals(2f, v.captureToAppMs, 0.01f)
        assertEquals(20.1f + 25f, v.totalMs(25f), 0.01f)
    }

    private val now = 100_000L
    private val streaming = DiagState(permission = PermState.GRANTED, providerReady = true,
        lenses = listOf(LensDiag("1", true, 2f, "FULL", "15-30", false, true)), boundAtMs = now - 5000,
        firstFrameAtMs = now - 4000, lastFrameAtMs = now - 30, model = ModelState.READY, framesSent = 100, results = 100,
        lastResultAtMs = now - 30, luma = 110f, contrast = 40f, inFps = 30f, hands = 1, lastHandAtMs = now - 30)
    private fun hand(score: Float) = HandView(0, FloatArray(42), score, false)

    @Test fun readinessAllGreenWhenEverythingWorks() {
        val snap = AirSnapshot(listOf(hand(0.93f), HandView(1, FloatArray(42), 0f, true)), null, CalibState.DONE, 1f, 0.75f, ready = true)
        val items = AirReadiness.compute(streaming, LatencyView(30f, 2f, 20f, 0.1f, 50), snap, keysSelected = true, now)
        assertEquals(ReadyCheck.entries.toList(), items.map { it.check })
        items.forEach { assertEquals("${it.check}", ReadyLevel.OK, it.level) }
        val h = items.first { it.check == ReadyCheck.HAND }
        assertEquals(0.93f, h.a, 0f); assertEquals(1f, h.b, 0f)
        assertTrue(AirReadiness.canPlay(items))
    }

    @Test fun readinessNamesTheWeakPoint() {
        val lat = LatencyView(30f, 2f, 20f, 0.1f, 50)
        val noHand = AirSnapshot(emptyList(), null, CalibState.DONE, 1f, 0.75f, ready = true)
        fun level(d: DiagState, l: LatencyView, s: AirSnapshot?, c: ReadyCheck) = AirReadiness.compute(d, l, s, true, now).first { it.check == c }.level
        assertEquals(ReadyLevel.WARN, level(streaming, lat, noHand, ReadyCheck.HAND))
        assertEquals(ReadyLevel.WARN, level(streaming.copy(luma = 55f), lat, noHand, ReadyCheck.LIGHT))
        assertEquals(ReadyLevel.WARN, level(streaming.copy(contrast = 6f), lat, noHand, ReadyCheck.LIGHT))
        assertEquals(ReadyLevel.BAD, level(streaming.copy(luma = 20f), lat, noHand, ReadyCheck.LIGHT))
        assertEquals(ReadyLevel.WARN, level(streaming, lat.copy(fps = 20f), noHand, ReadyCheck.SPEED))
        assertEquals(ReadyLevel.BAD, level(streaming, lat.copy(fps = 12f), noHand, ReadyCheck.SPEED))
        assertEquals(ReadyLevel.BAD, level(streaming, lat.copy(detectMs = 90f), noHand, ReadyCheck.SPEED))
        assertEquals(ReadyLevel.BAD, level(streaming.copy(permission = PermState.DENIED_BLOCKED), lat, noHand, ReadyCheck.PERMISSION))
        val notPlaced = AirSnapshot(emptyList(), null, CalibState.NONE, 0f, 0.75f, ready = false)
        assertEquals(ReadyLevel.BAD, level(streaming, lat, notPlaced, ReadyCheck.KEYBOARD))
        assertFalse(AirReadiness.canPlay(AirReadiness.compute(streaming, lat, notPlaced, true, now)))
        // frames stopped: the camera and the light are no longer known
        val stalled = streaming.copy(lastFrameAtMs = now - 10_000)
        assertEquals(ReadyLevel.BAD, level(stalled, lat, noHand, ReadyCheck.CAMERA))
        assertEquals(ReadyLevel.WAIT, level(stalled, lat, noHand, ReadyCheck.LIGHT))
        // no keyboard item for the other instruments
        assertTrue(AirReadiness.compute(streaming, lat, noHand, false, now).none { it.check == ReadyCheck.KEYBOARD })
    }
}
