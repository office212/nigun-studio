package studio.nigun.composer

import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import com.github.takahirom.roborazzi.RoborazziOptions
import com.github.takahirom.roborazzi.RoborazziTaskType
import com.github.takahirom.roborazzi.captureRoboImage
import java.io.File
import org.junit.After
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
import studio.nigun.ui.StudioApp
import studio.nigun.ui.StudioHarness
import studio.nigun.ui.screens.ContinuePhrase
import studio.nigun.ui.screens.TraditionState
import studio.nigun.ui.theme.LiveUi
import studio.nigun.ui.theme.NigunTheme

/**
 * The composer by touch (round 6): the Compose screen's traditional-form panel (form, maqam, "another
 * one", write it), the new song opening in the studio, and "continue my phrase" from the piano roll.
 * Screenshots: docs/screenshots/composer/.
 */
@RunWith(RobolectricTestRunner::class) @GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "iw-w411dp-h891dp-port-xxhdpi")
class ComposerScreenTest {
    @get:Rule val rule = createComposeRule()
    @After fun restore() { LiveUi.enabled = true; TraditionState.mode.value = false; TraditionState.spec.value = TraditionSpec(ComposerForm.TAQSIM); ContinuePhrase.request.value = null }
    private val out = File("../docs/screenshots/composer").apply { mkdirs() }
    private fun snap(name: String) { rule.waitForIdle(); rule.onRoot().captureRoboImage(File(out, "$name.png").path, roborazziOptions = RoborazziOptions(taskType = RoborazziTaskType.Record)) }
    private fun tap(tag: String) { val n = rule.onNodeWithTag(tag); runCatching { n.performScrollTo() }; n.performClick(); rule.waitForIdle() }

    @Test fun writeASamaiThenContinueAPhrase() {
        LiveUi.enabled = false
        val h = StudioHarness()
        h.vm.prefs.onboardingDone = true
        rule.setContent { NigunTheme(true) { StudioApp(h.vm) } }
        TraditionState.mode.value = true
        h.vm.navigate(Screen.COMPOSE); rule.waitForIdle()
        snap("he-1-taqsim")
        tap("trad.form.SAMAI"); tap("trad.maqam.rast")
        assertTrue("the plan shows the sama'i's 10/8", rule.onAllNodesWithText("10/8", substring = true).fetchSemanticsNodes().size >= 4)
        snap("he-2-samai-plan")
        tap("trad.another"); tap("trad.another")
        rule.onNodeWithTag("trad.seed").assertTextContains("3", substring = true)
        val before = h.vm.projects.value.size
        val oldId = h.project.id
        tap("trad.build"); h.idle(); rule.waitForIdle()
        val p = h.project
        assertTrue("a new song", p.id != oldId)
        assertTrue(h.vm.projects.value.size >= before)
        assertEquals(ScaleType.MAQAM_RAST, p.scale)
        assertEquals("opens in the studio", Screen.ARRANGE, h.vm.ui.value.screen)
        val expected = Tradition.piece(TraditionState.spec.value)
        assertEquals("the song is the piece the panel showed (seed 3)", expected.notes, p.tracks.last().clips.single().notes)
        snap("he-3-samai-in-studio")

        // the freylekhs and the slow nigun on the panel
        h.vm.navigate(Screen.COMPOSE); rule.waitForIdle()
        tap("trad.form.FREYLEKHS"); tap("trad.scale.SHTAYGER_MI_SHEBERACH"); snap("he-4-freylekhs")

        // continue a phrase from the piano roll: the first ten notes of the sama'i's melody
        val mel = h.project.tracks.last()
        val clip = mel.clips.single()
        h.vm.selectClip(mel.id, clip.id); h.vm.navigate(Screen.EDIT); rule.waitForIdle()
        ContinuePhrase.open(mel.id, clip.id, (0 until 10).toSet()); rule.waitForIdle()
        rule.onNodeWithTag("cont.sheet").assertExists()
        snap("he-5-continue-sheet")
        val tracks = h.project.tracks.size
        tap("cont.more"); tap("cont.insert.1"); h.idle()
        assertEquals("the continuation is a new track", tracks + 1, h.project.tracks.size)
        val added = h.project.tracks.last().clips.single()
        assertTrue("named with its seed", added.name.contains("5"))
        snap("he-6-continued")
    }
}
