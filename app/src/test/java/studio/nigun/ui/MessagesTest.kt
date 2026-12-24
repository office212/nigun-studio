package studio.nigun.ui

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import org.junit.After
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import studio.nigun.R
import studio.nigun.Screen
import studio.nigun.ui.theme.LiveUi
import studio.nigun.ui.theme.NigunTheme

/** What the app says around its screens: how long a message stays, and the line that explains a screen. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "en-w412dp-h915dp-xxhdpi")
class MessagesTest {
    @get:Rule val rule = createComposeRule()
    @Before fun off() { LiveUi.enabled = false }
    @After fun on() { LiveUi.enabled = true }

    private fun shown(text: String) = rule.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty()

    /** What an import brought is long to read; over the keys it would block them. */
    @Test fun aLongMessageStaysLongerExceptOverTheKeys() {
        val vm = StudioHarness().vm
        val text = "Imported 12 projects as new projects · Added: Setlists (2), My rhythms (3), My scenes (1), My instruments (4), Settings"
        rule.setContent { NigunTheme(true) { StudioApp(vm) } }
        fun untilGone(what: String = text): Long {
            var ms = 0L
            while (shown(what) && ms < 20_000) { rule.mainClock.advanceTimeBy(250); rule.waitForIdle(); ms += 250 }
            return ms
        }
        fun say(what: String = text) { vm.toast(R.string.msg_plain, what); rule.waitForIdle(); assertTrue(shown(what)) }
        vm.tab(Screen.PROJECTS); rule.waitForIdle()
        say()
        val onProjects = untilGone()
        assertTrue("on Projects: $onProjects ms", onProjects in 8_000..12_000)
        say(); rule.mainClock.advanceTimeBy(1000); rule.waitForIdle()
        vm.tab(Screen.PERFORM); rule.waitForIdle()
        val afterMove = untilGone()
        assertTrue("after a move to the keys: $afterMove ms", afterMove in 1..5_000)
        say()
        val overKeys = untilGone()
        assertTrue("over the keys: $overKeys ms", overKeys in 1..5_000)
        // a short one just goes on when the player moves
        say("Saved"); rule.mainClock.advanceTimeBy(3000); rule.waitForIdle()
        vm.tab(Screen.PROJECTS); rule.waitForIdle()
        val short = untilGone("Saved")
        assertTrue("a short one: 3000 + $short ms", short in 1..2_000)
        assertNull(vm.ui.value.message)
    }

    /** The line on Projects says that the songs are only on this phone. Those who put the old line away see it once more. */
    @Test fun theNewLineOnProjectsShowsOnceMore() {
        val vm = StudioHarness().vm
        val text = vm.getApplication<android.app.Application>().getString(R.string.hint_PROJECTS)
        vm.prefs.hiddenHints = setOf("PROJECTS")
        rule.setContent { NigunTheme(true) { StudioApp(vm) } }
        vm.tab(Screen.PROJECTS); rule.waitForIdle()
        rule.onNodeWithText(text).performClick(); rule.waitForIdle()
        assertTrue("a tap puts it away", !shown(text))
        vm.tab(Screen.PERFORM); rule.waitForIdle(); vm.tab(Screen.PROJECTS); rule.waitForIdle()
        assertTrue("for good", !shown(text) && "PROJECTS.2" in vm.prefs.hiddenHints)
    }
}
