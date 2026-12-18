package studio.nigun.camera

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DiagnosticsTest {
    private val t0 = 1_000_000L

    /** A pipeline that works: permission, provider, bound, streaming, model ready, results, a hand. */
    private fun healthy(now: Long) = DiagState(
        permission = PermState.GRANTED, providerReady = true,
        lenses = listOf(LensDiag("1", true, 2.2f, "FULL", "[15,30] [30,30]", false, true)),
        lensId = "1", lensFront = true, config = "30fps: preview ≤ 1280x960, analysis 640x480, fps 30-30",
        boundAtMs = now - 5_000, firstFrameAtMs = now - 4_800, lastFrameAtMs = now - 30,
        model = ModelState.READY, delegate = Accel.CPU, modelInitMs = 140, modelBytes = 7_819_105, modelStored = true,
        framesIn = 150, framesSent = 140, results = 138, inFps = 30f, resultFps = 29f, lastResultAtMs = now - 40,
        luma = 110f, hands = 1, bestScore = 0.97f, lastHandAtMs = now - 40,
    )

    @Test fun healthyPipelineHasNoProblems() {
        assertEquals(emptyList<Problem>(), DiagRules.problems(healthy(t0), t0))
        assertTrue(DiagRules.pipelineOk(healthy(t0), t0))
    }

    @Test fun permissionProblemsHideEverythingElse() {
        assertEquals(listOf(Problem.PERMISSION_BLOCKED), DiagRules.problems(healthy(t0).copy(permission = PermState.DENIED_BLOCKED), t0))
        assertEquals(listOf(Problem.PERMISSION_DENIED), DiagRules.problems(healthy(t0).copy(permission = PermState.DENIED_CAN_ASK), t0))
    }

    @Test fun cameraThatBindsButNeverSendsAFrameIsReportedAfterTimeout() {
        val s = healthy(t0).copy(firstFrameAtMs = 0, lastFrameAtMs = 0, framesIn = 0, framesSent = 0, results = 0, boundAtMs = t0 - 1_000)
        assertFalse(Problem.STARTING_SLOW in DiagRules.problems(s, t0))
        assertTrue(Problem.STARTING_SLOW in DiagRules.problems(s, t0 + DiagRules.START_SLOW_MS))
    }

    @Test fun framesStoppingBlackFramesAndDarkness() {
        assertTrue(Problem.NO_FRAMES in DiagRules.problems(healthy(t0).copy(lastFrameAtMs = t0 - 3_500), t0))
        val black = DiagRules.problems(healthy(t0).copy(luma = 0.5f, hands = 0), t0)
        assertEquals(Problem.BLACK_FRAMES, black.first())
        assertTrue(Problem.DARK in DiagRules.problems(healthy(t0).copy(luma = 20f), t0))
    }

    @Test fun modelFailuresAndSilence() {
        assertTrue(Problem.MODEL_FAILED in DiagRules.problems(healthy(t0).copy(model = ModelState.FAILED, modelError = "x"), t0))
        assertTrue(Problem.MODEL_SLOW in DiagRules.problems(healthy(t0).copy(model = ModelState.LOADING, modelStartedAtMs = t0 - 16_000), t0))
        assertTrue(Problem.NO_RESULTS in DiagRules.problems(healthy(t0).copy(lastResultAtMs = t0 - 4_000), t0))
        assertTrue(Problem.DETECT_ERRORS in DiagRules.problems(healthy(t0).copy(detectErrors = 30), t0))
        assertTrue(Problem.GPU_FALLBACK in DiagRules.problems(healthy(t0).copy(gpuRequested = true, delegate = Accel.CPU), t0))
        assertTrue(Problem.MODEL_COMPRESSED in DiagRules.problems(healthy(t0).copy(modelStored = false), t0))
    }

    @Test fun cameraErrorsAndExhaustedLadder() {
        assertTrue(Problem.CAMERA_IN_USE in DiagRules.problems(healthy(t0).copy(cameraErrorCode = DiagRules.CAM_ERR_IN_USE), t0))
        assertTrue(Problem.CAMERA_DISABLED in DiagRules.problems(healthy(t0).copy(cameraErrorCode = DiagRules.CAM_ERR_DISABLED), t0))
        assertTrue(Problem.BIND_FAILED in DiagRules.problems(healthy(t0).copy(bindExhausted = true), t0))
        assertTrue(Problem.NO_CAMERA in DiagRules.problems(healthy(t0).copy(lenses = emptyList()), t0))
        assertTrue(Problem.PROVIDER_FAILED in DiagRules.problems(healthy(t0).copy(providerReady = false), t0))
    }

    @Test fun noHandIsOnlyAHintAndWaitsFiveSeconds() {
        val s = healthy(t0).copy(hands = 0, lastHandAtMs = 0, firstFrameAtMs = t0 - 6_000)
        assertEquals(listOf(Problem.NO_HAND), DiagRules.problems(s, t0))
        assertTrue(DiagRules.pipelineOk(s, t0))
        assertEquals(emptyList<Problem>(), DiagRules.problems(s.copy(firstFrameAtMs = t0 - 1_000), t0))
    }

    @Test fun reportHasEverySectionTheExactErrorsAndNoNulls() {
        val s = healthy(t0).copy(
            device = "samsung SM-S938B (pa3q)", android = "15 (API 35)", app = "0.1.6 (16)",
            attempts = listOf(
                AttemptDiag(1, "1", "30fps: ...", "FAILED", "BIND_EXCEPTION: IllegalArgumentException: No supported surface combination"),
                AttemptDiag(2, "1", "auto-fps: ...", "STREAMING", null)),
            lastError = "bind 30fps: BIND_EXCEPTION IllegalArgumentException", lastErrorAtMs = t0 - 2_000,
            events = listOf(DiagEvent(t0 - 3_000, "bind lens 1"), DiagEvent(t0 - 1_000, "first camera frame 640x480")),
            frameSize = "640x480", rotation = 270,
        )
        val r = DiagReport.format(s, t0)
        for (k in listOf("[Permission]", "[Camera]", "[Hand model]", "[Frames]", "[Errors]", "samsung SM-S938B", "15 (API 35)",
            "Problems: none", "Camera permission: GRANTED", "1. lens 1 30fps: ... -> FAILED (BIND_EXCEPTION: IllegalArgumentException: No supported surface combination)",
            "2. lens 1 auto-fps: ... -> STREAMING", "7819105 bytes, stored", "Runs on: CPU", "Init time: 140 ms", "Camera fps: 30.0",
            "Frames in / sent / results: 150 / 140 / 138", "640x480, rotation 270", "Hands: 1, best 97%",
            "Last error: bind 30fps: BIND_EXCEPTION IllegalArgumentException (2000 ms ago)", "-1s first camera frame 640x480"))
            assertTrue("report should contain <$k>:\n$r", r.contains(k))
        assertFalse("no 'null' in the report:\n$r", r.contains("null"))
        val broken = DiagReport.format(s.copy(bindExhausted = true, model = ModelState.FAILED, modelError = "UnsatisfiedLinkError: x"), t0)
        assertTrue(broken.contains("Problems: BIND_FAILED, MODEL_FAILED"))
        assertTrue(broken.contains("all configurations failed"))
        assertTrue(broken.contains("State: FAILED: UnsatisfiedLinkError: x"))
    }

    @Test fun emptyStateFormatsWithoutCrashing() {
        val r = DiagReport.format(DiagState(), t0)
        assertTrue(r.contains("Bind attempts:\n  (none)"))
        assertFalse(r.contains("null"))
    }

    @Test fun recorderKeepsTheEventLogAcrossSessionsAndCapsIt() {
        CameraDiag.resetForTest()
        CameraDiag.clock = { t0 }
        try {
            CameraDiag.update { it.copy(device = "d", permission = PermState.GRANTED, framesIn = 9, providerReady = true) }
            repeat(70) { CameraDiag.event("e$it") }
            CameraDiag.error("bind", "boom")
            CameraDiag.newSession()
            val s = CameraDiag.state.value
            assertEquals(60, s.events.size)
            assertEquals("ERROR bind: boom", s.events.last().text)
            assertEquals("bind: boom", s.lastError)
            assertEquals("d", s.device)
            assertEquals(true, s.providerReady)
            assertEquals(0L, s.framesIn)
        } finally { CameraDiag.clock = { System.currentTimeMillis() }; CameraDiag.resetForTest() }
    }
}
