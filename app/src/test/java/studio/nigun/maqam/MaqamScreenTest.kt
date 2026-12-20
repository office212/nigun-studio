package studio.nigun.maqam

import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import com.github.takahirom.roborazzi.RoborazziOptions
import com.github.takahirom.roborazzi.RoborazziTaskType
import com.github.takahirom.roborazzi.captureRoboImage
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import studio.nigun.Screen
import studio.nigun.model.ScaleType
import studio.nigun.model.TuningSchool
import studio.nigun.tuningPresets
import studio.nigun.ui.StudioApp
import studio.nigun.ui.StudioHarness
import studio.nigun.ui.screens.MaqamFocus
import studio.nigun.ui.search.Hit
import studio.nigun.ui.search.Search
import studio.nigun.ui.theme.LiveUi
import studio.nigun.ui.theme.NigunTheme

/** The Maqam screen through the real app: search in three scripts, play buttons, school, fine tuning, modulation; global search hits. */
@RunWith(RobolectricTestRunner::class) @GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "iw-w411dp-h891dp-port-xxhdpi")
class MaqamScreenTest {
    @get:Rule val rule = createComposeRule()

    @Test fun learnAMaqamByPlayingIt() {
        LiveUi.enabled = false
        try {
            val h = StudioHarness()
            h.vm.setKey(0, ScaleType.MAQAM_RAST)
            rule.setContent { NigunTheme(true) { StudioApp(h.vm) } }
            MaqamFocus.id = null
            h.vm.navigate(Screen.MAQAM); rule.waitForIdle()
            rule.onNodeWithTag("maqam.name").assertTextContains("ראסט")
            val out = File("../docs/screenshots/maqam").apply { mkdirs() }
            rule.onRoot().captureRoboImage(File(out, "he-rast.png").path, roborazziOptions = RoborazziOptions(taskType = RoborazziTaskType.Record))

            // the scale button plays through the engine
            rule.onNodeWithTag("maqam.play.scale").performScrollTo().performClick(); rule.waitForIdle()
            assertTrue(h.vm.scalePreview.value)
            val x = h.render(1.0).first
            assertTrue("the scale is heard", StudioHarness.rms(x) > 0.002)

            // fine tuning a degree is kept per maqam, and can be saved as my tuning
            h.vm.edit { it.copy(maqamOffsets = mapOf("rast" to List(12) { k -> if (k == 4) 6f else 0f })) }; rule.waitForIdle()
            assertEquals(-39.4f, h.project.tuning()[4], 0.05f)
            rule.onNodeWithTag("maqam.preset.name").performScrollTo().performTextInput("הראסט שלי")
            rule.onNodeWithTag("maqam.preset.save").performClick(); rule.waitForIdle()
            assertTrue(h.vm.tuningPresets().any { it.name == "הראסט שלי" && it.offsets[4] == 6f })

            // the school changes the neutral notes
            h.vm.edit { it.copy(school = TuningSchool.TURKISH) }; rule.waitForIdle()
            assertEquals(-15.1f + 6f, h.project.tuning()[4], 0.1f)

            // search by Arabic script, then switch the song by a modulation chip
            rule.onNodeWithTag("maqam.search").performTextInput("صبا"); rule.waitForIdle()
            rule.onNodeWithTag("maqam.hit.saba").performClick(); rule.waitForIdle()
            rule.onNodeWithTag("maqam.name").assertTextContains("צבא")
            rule.onNodeWithTag("maqam.use").performScrollTo().performClick(); rule.waitForIdle()
            assertEquals(ScaleType.MAQAM_SABA, h.project.scale); assertEquals(2, h.project.keyRoot)
            rule.onRoot().captureRoboImage(File(out, "he-saba.png").path, roborazziOptions = RoborazziOptions(taskType = RoborazziTaskType.Record))
            rule.onNodeWithTag("maqam.mod.bayati").performScrollTo().performClick(); rule.waitForIdle()
            assertEquals(ScaleType.MAQAM_BAYATI, h.project.scale)

            // global search: Hebrew, Arabic and Latin spellings find the maqam and open this screen on it
            val ctx = h.app
            for (q in listOf("Houzam", "هزام", "הוזאם")) {
                val hit = Search.hits(h.vm, ctx, q).firstOrNull { it.kind == Hit.Kind.MAQAM }
                assertEquals(q, "huzam", hit?.key)
            }
            h.vm.navigate(Screen.HOME); rule.waitForIdle()
            Search.hits(h.vm, ctx, "Houzam").first { it.kind == Hit.Kind.MAQAM }.action(); rule.waitForIdle()
            assertEquals(Screen.MAQAM, h.vm.ui.value.screen)
            rule.onNodeWithTag("maqam.name").assertTextContains("הוזאם")
        } finally { LiveUi.enabled = true }
    }
}
