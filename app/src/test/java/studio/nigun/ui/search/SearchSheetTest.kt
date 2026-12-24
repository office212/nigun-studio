package studio.nigun.ui.search

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import studio.nigun.ui.StudioHarness
import studio.nigun.ui.theme.LiveUi
import studio.nigun.ui.theme.NigunTheme

/** Common words typed letter by letter. The Edit screen is a result under two names; both rows once had one key, which crashed the app. */
@RunWith(RobolectricTestRunner::class) @GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "iw-w411dp-h891dp-port-xxhdpi")
class SearchSheetTest {
    @get:Rule val rule = createComposeRule()

    @Before fun start() { LiveUi.enabled = false }
    @After fun end() { LiveUi.enabled = true }

    private fun type(vararg words: String) {
        val h = StudioHarness()
        rule.setContent { NigunTheme(true) { SearchSheet(h.vm) {} } }
        for (word in words) {
            for (n in 1..word.length) {
                val hits = Search.hits(h.vm, h.app, word.take(n))
                assertEquals("two rows look the same for \"${word.take(n)}\"", hits.size, hits.distinctBy { Triple(it.kind, it.key, it.title) }.size)
                rule.onNodeWithTag("search.field").performTextInput(word[n - 1].toString()); rule.waitForIdle()
            }
            rule.onNodeWithTag("search.field").performTextClearance(); rule.waitForIdle()
        }
    }

    @Test fun hebrewWords() = type("תופים", "תווים", "עריכה", "ציור", "אודיו")

    @Test @Config(sdk = [34], qualifiers = "en-w411dp-h891dp-port-xxhdpi")
    fun englishWords() = type("edit", "notes", "audio", "drums", "pen draw")
}
