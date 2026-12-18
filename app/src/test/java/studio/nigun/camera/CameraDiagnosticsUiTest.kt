package studio.nigun.camera

import android.content.res.Configuration
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.github.takahirom.roborazzi.captureRoboImage
import java.util.Locale
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.ParameterizedRobolectricTestRunner
import org.robolectric.annotation.Config
import studio.nigun.ui.StudioHarness
import studio.nigun.ui.screens.CameraDiagnosticsScreen
import studio.nigun.ui.theme.NigunTheme

/**
 * Renders the diagnostics screen with a full, failing pipeline state (long exception texts, many attempts)
 * in Hebrew and English, light and dark, portrait and landscape at the S25 Ultra's size, and checks that no
 * text is cut. Images go to build/outputs/roborazzi for a visual check.
 */
@RunWith(ParameterizedRobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w915dp-h915dp-xhdpi")
class CameraDiagnosticsUiTest(private val hebrew: Boolean, private val dark: Boolean, private val landscape: Boolean) {
    companion object {
        @JvmStatic
        @ParameterizedRobolectricTestRunner.Parameters(name = "he={0} dark={1} land={2}")
        fun params() = listOf(true, false).flatMap { h -> listOf(true, false).flatMap { d -> listOf(false, true).map { l -> arrayOf<Any>(h, d, l) } } }
    }

    @get:Rule val rule = createComposeRule()

    private fun richState(now: Long) = DiagState(
        device = "samsung SM-S938B (pa3q)", android = "15 (API 35)", app = "0.1.6 (16)",
        permission = PermState.DENIED_BLOCKED, providerReady = true,
        lenses = listOf(
            LensDiag("0", false, 6.3f, "LEVEL_3", "[15,15] [24,24] [10,30] [15,30] [24,30] [30,30] [60,60]", true, true),
            LensDiag("1", true, 2.2f, "FULL", "[15,15] [10,30] [15,30] [24,30] [30,30]", false, true)),
        lensId = "1", lensFront = true, lensFocalMm = 2.2f,
        config = "auto-fps: preview ≤ 1280x960, analysis 640x480, fps auto",
        previewSize = "1280x960", analysisSize = "640x480", cameraState = "OPEN",
        attempts = listOf(
            AttemptDiag(1, "1", "30fps: preview ≤ 1280x960, analysis 640x480, fps 30-30", "FAILED",
                "BIND_EXCEPTION: IllegalArgumentException: No supported surface combination is found for camera device - Id : 1. May be attempting to bind too many use cases."),
            AttemptDiag(2, "1", "auto-fps: preview ≤ 1280x960, analysis 640x480, fps auto", "STREAMING", null)),
        model = ModelState.FAILED, modelBytes = 7_819_105, modelStored = true, delegate = null, gpuRequested = true,
        delegateNote = "GPU failed to start: IllegalStateException: Unable to initialize the GPU delegate",
        modelError = "UnsatisfiedLinkError: dlopen failed: library \"libmediapipe_tasks_vision_jni.so\" not found",
        frameSize = "640x480", rotation = 270, framesIn = 12345, framesSent = 0, results = 0, droppedNoModel = 12345,
        inFps = 29.6f, lastFrameAtMs = now, firstFrameAtMs = now - 9_000, boundAtMs = now - 9_500, luma = 1.2f,
        lastError = "model: UnsatisfiedLinkError: dlopen failed: library \"libmediapipe_tasks_vision_jni.so\" not found",
        lastErrorAtMs = now - 3_000,
        events = (1..25).map { DiagEvent(now - it * 700L, "camera state OPEN error CAMERA_IN_USE event $it") },
    )

    @Test fun rendersWithoutCutText() {
        val h = StudioHarness()
        val ctx = h.app
        val cfg = Configuration(ctx.resources.configuration).apply {
            setLocale(if (hebrew) Locale("iw") else Locale.ENGLISH)
            setLayoutDirection(if (hebrew) Locale("iw") else Locale.ENGLISH)
            orientation = if (landscape) Configuration.ORIENTATION_LANDSCAPE else Configuration.ORIENTATION_PORTRAIT
            screenWidthDp = if (landscape) 915 else 412
            screenHeightDp = if (landscape) 412 else 915
        }
        val local = ctx.createConfigurationContext(cfg)
        rule.setContent {
            val registry = androidx.activity.compose.LocalActivityResultRegistryOwner.current!!
            CompositionLocalProvider(androidx.activity.compose.LocalActivityResultRegistryOwner provides registry, LocalContext provides local, LocalConfiguration provides cfg,
                LocalLayoutDirection provides if (hebrew) LayoutDirection.Rtl else LayoutDirection.Ltr) {
                NigunTheme(dark) {
                    Box(Modifier.size(cfg.screenWidthDp.dp, cfg.screenHeightDp.dp).background(studio.nigun.ui.theme.C.bg).testTag("diag-root")) { CameraDiagnosticsScreen(h.vm) }
                }
            }
        }
        rule.waitForIdle()
        CameraDiag.update { richState(System.currentTimeMillis()) }
        rule.mainClock.advanceTimeBy(1_000)
        rule.waitForIdle()
        val name = "diag_${if (hebrew) "he" else "en"}_${if (dark) "dark" else "light"}_${if (landscape) "land" else "port"}"
        rule.onNodeWithTag("diag-root").captureRoboImage("build/outputs/roborazzi/$name.png",
            roborazziOptions = com.github.takahirom.roborazzi.RoborazziOptions(taskType = com.github.takahirom.roborazzi.RoborazziTaskType.Record))
        val cut = ArrayList<String>()
        fun walk(n: SemanticsNode) {
            n.config.getOrNull(SemanticsActions.GetTextLayoutResult)?.action?.let { get ->
                val out = ArrayList<TextLayoutResult>()
                get(out)
                out.firstOrNull()?.let { r ->
                    // A cut text: lines beyond maxLines, an ellipsis, a line wider than the text box, or taller than allowed.
                    // (hasVisualOverflow alone flags wrap-content texts whose paragraph was laid out at the maximum width.)
                    val wide = (0 until r.lineCount).any { l -> r.getLineRight(l) - r.getLineLeft(l) > r.size.width + 1f }
                    val ell = (0 until r.lineCount).any { l -> r.isLineEllipsized(l) }
                    if (r.multiParagraph.didExceedMaxLines || r.didOverflowHeight || wide || ell) cut += r.layoutInput.text.text
                }
            }
            n.children.forEach { walk(it) }
        }
        walk(rule.onRoot().fetchSemanticsNode())
        assertTrue("$name: text cut: $cut", cut.isEmpty())
        // the screen names the problem in the chosen language
        val texts = ArrayList<String>()
        fun collect(n: SemanticsNode) {
            n.config.getOrNull(androidx.compose.ui.semantics.SemanticsProperties.Text)?.forEach { texts += it.text }
            n.children.forEach { collect(it) }
        }
        collect(rule.onRoot().fetchSemanticsNode())
        val expect = if (hebrew) "אבחון מצלמה" else "Camera diagnostics"
        assertTrue("$name: title missing in $texts", texts.any { it == expect })
        CameraDiag.resetForTest()
    }
}
