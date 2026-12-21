package studio.nigun.ui.screens

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.junit4.ComposeContentTestRule
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.text.TextLayoutResult
import com.github.takahirom.roborazzi.RoborazziOptions
import com.github.takahirom.roborazzi.RoborazziTaskType
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import studio.nigun.Screen
import studio.nigun.ui.StudioApp
import studio.nigun.ui.StudioHarness
import studio.nigun.ui.theme.LiveUi
import studio.nigun.ui.theme.NigunTheme

/**
 * Every screen of the app, in both themes, rendered at Galaxy S25 Ultra size: saves a PNG of each and
 * fails if any text on it is cut off (clipped to its box, ellipsized or over its line limit).
 */
object AppScreens {
    val screens = listOf(Screen.PERFORM, Screen.RECORD, Screen.HOME, Screen.ARRANGE, Screen.EDIT, Screen.PLAY, Screen.MIX, Screen.FX, Screen.SOUND,
        Screen.TUNING, Screen.RHYTHMS, Screen.COMPOSE, Screen.EXPORT, Screen.MORE, Screen.SETTINGS, Screen.ABOUT,
        Screen.PROJECTS, Screen.CAMERA_DIAG, Screen.MAQAM, Screen.SONGWIZARD, Screen.HUM, Screen.MY_INSTRUMENTS)

    fun check(rule: ComposeContentTestRule, tag: String) {
        LiveUi.enabled = false
        try { checkAll(rule, tag) } finally { LiveUi.enabled = true }
    }

    private fun checkAll(rule: ComposeContentTestRule, tag: String) {
        val h = StudioHarness()
        var dark by mutableStateOf(true)
        rule.setContent { NigunTheme(dark) { StudioApp(h.vm) } }
        val bad = ArrayList<String>()
        // screens, then overlays of the Play screen: the More drawer and the search sheet
        val states: List<Pair<String, () -> Unit>> = screens.map { s -> s.name.lowercase() to { h.vm.navigate(s) } } + listOf(
            "perform-drawer" to { h.vm.navigate(Screen.PERFORM); rule.waitForIdle(); rule.onNodeWithTag("pf.more").performClick() },
            "perform-search" to { h.vm.navigate(Screen.PERFORM); rule.waitForIdle(); rule.onNodeWithTag("pf.search").performClick() },
        )
        for (d in listOf(true, false)) for ((name, show) in states) {
            dark = d
            show()
            rule.waitForIdle()
            // the search sheet is a dialog: its own (last) root
            rule.onAllNodes(androidx.compose.ui.test.isRoot()).onLast().captureRoboImage("build/outputs/roborazzi/screens/$tag-${if (d) "dark" else "light"}-$name.png",
                roborazziOptions = RoborazziOptions(taskType = RoborazziTaskType.Record))
            if (d) {  // layout is identical in both themes
                val nodes = rule.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsActions.GetTextLayoutResult)).fetchSemanticsNodes()
                for (n in nodes) {
                    val results = ArrayList<TextLayoutResult>()
                    n.config.getOrNull(SemanticsActions.GetTextLayoutResult)?.action?.invoke(results)
                    val text = n.config.getOrNull(SemanticsProperties.Text)?.joinToString() ?: "?"
                    if (results.any { r -> r.multiParagraph.maxIntrinsicWidth > r.size.width + 1.5f && r.lineCount == 1 || r.multiParagraph.didExceedMaxLines || (0 until r.lineCount).any { r.isLineEllipsized(it) } })
                        bad += "$name: \"$text\" " + results.joinToString { "need ${it.multiParagraph.maxIntrinsicWidth} got ${it.size} lines ${it.lineCount}" }
                }
            }
            // close an overlay the way a player would: Back
            if (name.startsWith("perform-")) { androidx.test.espresso.Espresso.pressBackUnconditionally(); rule.waitForIdle() }
        }
        assertTrue("cut-off text ($tag):\n" + bad.distinct().joinToString("\n"), bad.isEmpty())
    }
}

@RunWith(RobolectricTestRunner::class) @GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "en-w411dp-h891dp-port-xxhdpi")
class AppScreensEnPortTest { @get:Rule val rule = createComposeRule(); @Test fun screens() = AppScreens.check(rule, "en-port") }

@RunWith(RobolectricTestRunner::class) @GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "iw-w411dp-h891dp-port-xxhdpi")
class AppScreensHePortTest { @get:Rule val rule = createComposeRule(); @Test fun screens() = AppScreens.check(rule, "he-port") }

@RunWith(RobolectricTestRunner::class) @GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "en-w891dp-h411dp-land-xxhdpi")
class AppScreensEnLandTest { @get:Rule val rule = createComposeRule(); @Test fun screens() = AppScreens.check(rule, "en-land") }

@RunWith(RobolectricTestRunner::class) @GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "iw-w891dp-h411dp-land-xxhdpi")
class AppScreensHeLandTest { @get:Rule val rule = createComposeRule(); @Test fun screens() = AppScreens.check(rule, "he-land") }
