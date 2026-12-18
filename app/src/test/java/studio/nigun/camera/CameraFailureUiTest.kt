package studio.nigun.camera

import android.Manifest
import android.content.pm.PackageManager
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import studio.nigun.ui.StudioHarness
import studio.nigun.ui.screens.CameraDiagnosticsScreen
import studio.nigun.ui.theme.NigunTheme

/**
 * On the JVM there is no camera hardware and no MediaPipe native library, so the real pipeline fails at
 * every stage. That is the point: the diagnostics screen must name the failure, never stay blank or spin.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w412dp-h915dp-xhdpi")
class CameraFailureUiTest {
    @get:Rule val rule = createComposeRule()

    private fun texts(): List<String> {
        val out = ArrayList<String>()
        fun walk(n: SemanticsNode) {
            n.config.getOrNull(SemanticsProperties.Text)?.forEach { out += it.text }
            n.children.forEach { walk(it) }
        }
        walk(rule.onRoot().fetchSemanticsNode())
        return out
    }

    @Test fun failingPipelineIsExplainedNotBlank() {
        val h = StudioHarness()
        shadowOf(h.app.packageManager).setSystemFeature(PackageManager.FEATURE_CAMERA_ANY, true)
        shadowOf(h.app).grantPermissions(Manifest.permission.CAMERA)
        CameraDiag.resetForTest()
        rule.setContent { NigunTheme(true) { CameraDiagnosticsScreen(h.vm) } }
        // let the camera provider and the model loader fail on their threads
        val deadline = System.currentTimeMillis() + 20_000
        var problems: List<Problem> = emptyList()
        while (System.currentTimeMillis() < deadline) {
            rule.mainClock.advanceTimeBy(500)
            rule.waitForIdle()
            Thread.sleep(100)
            val s = CameraDiag.state.value
            problems = DiagRules.problems(s, System.currentTimeMillis())
            if (s.model == ModelState.FAILED && problems.any { it.blocking }) break
        }
        val s = CameraDiag.state.value
        val report = DiagReport.format(s, System.currentTimeMillis())
        println(report)
        assertTrue("a blocking problem is named: $problems\n$report", problems.any { it.blocking })
        assertTrue("model failure recorded with its exception:\n$report", s.model == ModelState.FAILED && s.modelError != null)
        assertTrue("permission recorded", s.permission == PermState.GRANTED)
        rule.mainClock.advanceTimeBy(1_000)
        rule.waitForIdle()
        val shown = texts()
        val ctx = h.app
        val titles = Problem.values().filter { it.blocking }.map { ctx.getString(studio.nigun.ui.screens.problemTitle(it)) }
        assertTrue("the screen shows a problem title, got $shown", shown.any { it in titles })
        assertTrue("the exact error is on screen", shown.any { it.contains("Error") || it.contains("Exception") })
        CameraDiag.resetForTest()
    }

    /** The Air screen itself shows the failure inline, links to the diagnostics, and keys can still be made playable. */
    @Test fun airScreenExplainsFailureInlineAndOffersSkip() {
        val h = StudioHarness()
        shadowOf(h.app.packageManager).setSystemFeature(PackageManager.FEATURE_CAMERA_ANY, true)
        shadowOf(h.app).grantPermissions(Manifest.permission.CAMERA)
        CameraDiag.resetForTest()
        AirSettings.update { it.copy(kind = AirKind.KEYS) }
        rule.setContent { NigunTheme(false) { studio.nigun.ui.screens.AirScreen(h.vm) } }
        val deadline = System.currentTimeMillis() + 20_000
        while (System.currentTimeMillis() < deadline) {
            rule.mainClock.advanceTimeBy(500); rule.waitForIdle(); Thread.sleep(100)
            if (CameraDiag.state.value.model == ModelState.FAILED && CameraDiag.state.value.providerReady == true) break
        }
        rule.mainClock.advanceTimeBy(1_000); rule.waitForIdle()
        val ctx = h.app
        val shown = texts()
        assertTrue("inline problem on the Air screen: $shown", shown.contains(ctx.getString(studio.nigun.R.string.diag_p_NO_CAMERA_t)))
        assertTrue("diagnostics link", shown.contains(ctx.getString(studio.nigun.R.string.air_diag_open)))
        val skip = ctx.getString(studio.nigun.R.string.air_skip_calib)
        assertTrue("skip calibration offered: $shown", shown.contains(skip))
        rule.onNodeWithText(skip).performClick()
        rule.waitForIdle()
        assertTrue("default keyboard explained", texts().contains(ctx.getString(studio.nigun.R.string.air_calib_default)))
        rule.onRoot().captureRoboImage("build/outputs/roborazzi/air_failure_light.png",
            roborazziOptions = com.github.takahirom.roborazzi.RoborazziOptions(taskType = com.github.takahirom.roborazzi.RoborazziTaskType.Record))
        CameraDiag.resetForTest()
    }
}
