package studio.nigun.ui.live

import androidx.compose.ui.test.junit4.ComposeContentTestRule
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import com.github.takahirom.roborazzi.RoborazziOptions
import com.github.takahirom.roborazzi.RoborazziTaskType
import com.github.takahirom.roborazzi.captureRoboImage
import java.io.File
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import studio.nigun.Screen
import studio.nigun.ui.StudioApp
import studio.nigun.ui.StudioHarness
import studio.nigun.ui.theme.LiveUi
import studio.nigun.ui.theme.NigunTheme

/**
 * The live screen on the Galaxy S25 Ultra (891 x 411 dp landscape, 560 dpi), Hebrew and English, dark and
 * light: screenshots to docs/screenshots/live/, and the stage controls measured (every one at least 48 dp
 * high, the big ones bigger).
 */
@RunWith(RobolectricTestRunner::class) @GraphicsMode(GraphicsMode.Mode.NATIVE)
class LiveScreenshotsTest {
    @get:Rule val rule = createComposeRule()
    @After fun restore() { LiveUi.enabled = true }
    private val out = File("../docs/screenshots/live").apply { mkdirs() }

    private fun snap(name: String) {
        rule.waitForIdle()
        val f = File(out, "$name.png")
        rule.onRoot().captureRoboImage(f.path, roborazziOptions = RoborazziOptions(taskType = RoborazziTaskType.Record))
        println("  ${f.name}")
    }

    private fun shots(tag: String, dark: Boolean = true) {
        LiveUi.enabled = false
        val app = androidx.test.core.app.ApplicationProvider.getApplicationContext<android.app.Application>()
        listOf("setlists.json", "setlists.json.bak").forEach { File(app.filesDir, it).delete() }
        val h = StudioHarness()
        h.vm.prefs.onboardingDone = true
        rule.setContent { NigunTheme(dark) { StudioApp(h.vm) } }
        rule.waitForIdle()
        h.vm.navigate(Screen.LIVE); rule.waitForIdle()
        val live = h.vm.live
        live.goTo(0); rule.waitForIdle()
        // a second memory on song 1 so the row shows a recalled one and an empty one
        live.store(1, if (h.vm.ui.value.hebrew) "כינור" else "Violin")
        live.recall(0); rule.waitForIdle()
        snap("$tag-live")
        if (tag.endsWith("land")) measure(rule, tag)
        // in a maqam song: the quarter-tone row and the maqam's chord buttons
        live.goTo(1); rule.waitForIdle()
        snap("$tag-live-rast")
        live.goTo(0); rule.waitForIdle()
        // Back asks before leaving the stage; Stay keeps it
        androidx.test.espresso.Espresso.pressBackUnconditionally(); rule.waitForIdle()
        rule.onNodeWithTag("live.exit.question").fetchSemanticsNode()
        assertTrue(h.vm.ui.value.screen == Screen.LIVE)
        snap("$tag-exit-question")
        rule.onNodeWithTag("live.exit.stay").performClick(); rule.waitForIdle()
        assertTrue(h.vm.ui.value.screen == Screen.LIVE)
        rule.onNodeWithTag("live.setlist").performClick(); rule.waitForIdle()
        snap("$tag-setlist")
        androidx.test.espresso.Espresso.pressBackUnconditionally(); rule.waitForIdle()
        // take the live screen off before the frame loops may run again (@After turns LiveUi back on)
        h.vm.tab(Screen.PERFORM); rule.waitForIdle()
        settlePacks(h, h.vm)
    }

    private fun measure(rule: ComposeContentTestRule, tag: String) {
        val d = rule.density.density
        for (t in listOf("live.next", "live.start", "live.mem0", "live.mem7", "live.varA", "live.fill", "live.ending", "live.exit", "live.setlist", "live.prev")) {
            val s = rule.onNodeWithTag(t).fetchSemanticsNode().size
            val w = s.width / d; val hgt = s.height / d
            println("  $tag $t: %.0f x %.0f dp".format(w, hgt))
            assertTrue("$t at least 44 x 48 dp: $w x $hgt", w >= 44f && hgt >= 48f)
        }
        val keys = rule.onNodeWithTag("live.keys").fetchSemanticsNode().size
        println("  $tag keyboard: %.0f x %.0f dp".format(keys.width / d, keys.height / d))
    }

    @Test @Config(sdk = [34], qualifiers = "he-w891dp-h411dp-land-560dpi") fun hebrewLandscape() = shots("s25-he-land")
    @Test @Config(sdk = [34], qualifiers = "en-w891dp-h411dp-land-560dpi") fun englishLandscape() = shots("s25-en-land")
    @Test @Config(sdk = [34], qualifiers = "en-w891dp-h411dp-land-560dpi") fun englishLandscapeLight() = shots("s25-en-land-light", dark = false)
    @Test @Config(sdk = [34], qualifiers = "he-w411dp-h891dp-port-560dpi") fun hebrewPortrait() = shots("s25-he-port")
}
