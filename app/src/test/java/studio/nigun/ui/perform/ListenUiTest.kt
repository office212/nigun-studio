package studio.nigun.ui.perform

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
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
import studio.nigun.arranger.ArrangerApi
import studio.nigun.audio.NativeEngine
import studio.nigun.model.ScaleType
import studio.nigun.ui.StudioApp
import studio.nigun.ui.StudioHarness
import studio.nigun.ui.theme.LiveUi
import studio.nigun.ui.theme.NigunTheme

/**
 * The accompanist through the Play screen itself (S25 Ultra landscape, Hebrew): a fresh install, the
 * quarter-tone button E tapped to E half-flat, a Bayati melody on D played by touches on the keyboard;
 * the Listen chip shows what it hears, the card offers the takht, one tap on it starts the band on a
 * bar line in Bayati on D. Screenshots: docs/screenshots/listen/.
 */
@RunWith(RobolectricTestRunner::class) @GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "he-w891dp-h411dp-land-xxhdpi")
class ListenUiTest {
    @get:Rule val rule = createComposeRule()
    private lateinit var h: StudioHarness
    private val out = File("../docs/screenshots/listen").apply { mkdirs() }
    private var now = 0L

    @After fun cleanUp() {
        if (::h.isInitialized) {
            NativeEngine.nativeArrCommand(ArrangerApi.CMD_STOP, 0, 0)
            NativeEngine.nativeArrCommand(ArrangerApi.CMD_TUNE_CLEAR, 0, 0)
            NativeEngine.nativeLive(NativeEngine.LIVE_ALL_OFF, 0, 0, 0f)
            h.render(0.1); h.vm.audio.stop()
        }
        LiveUi.enabled = true
    }

    private fun snap(name: String) {
        (h.vm.arranger as studio.nigun.arranger.ArrangerControllerImpl).refreshState()
        rule.waitForIdle()
        rule.onRoot().captureRoboImage(File(out, "$name.png").path, roborazziOptions = RoborazziOptions(taskType = RoborazziTaskType.Record))
    }

    /** the simulated clock moves on, the audio is rendered and the screen's frame loop ticks (every 20 ms) */
    private fun pass(ms: Long) {
        var left = ms
        while (left > 0) { val d = minOf(20L, left); now += d; h.render(d / 1000.0); h.vm.perform.listenTick(); left -= d }
    }

    private fun keyX(note: Int, widthPx: Float): Float {
        val win = h.vm.perform.windowForTests ?: error("keyboard not shown")
        return (Piano88.whiteIndex(note) - win.first + 0.5f) * (widthPx / win.visible)
    }

    private fun touch(note: Int, ms: Long) {
        rule.onNodeWithTag("perform.keys").performTouchInput { down(note, Offset(keyX(note, width.toFloat()), height * 0.85f)) }
        rule.waitForIdle()
        pass((ms * 0.85).toLong())
        rule.onNodeWithTag("perform.keys").performTouchInput { up(note) }
        rule.waitForIdle()
        pass(ms - (ms * 0.85).toLong())
    }

    @Test fun playABayatiMelodyAndTapStart() {
        LiveUi.enabled = false
        h = StudioHarness()
        h.vm.perform.clock = { now }
        h.vm.perform.listen.runner = { it() }
        rule.setContent { NigunTheme(true) { StudioApp(h.vm) } }
        rule.waitForIdle()
        rule.onNodeWithTag("pf.listen").assertIsDisplayed()
        assertTrue("listening by default", h.vm.perform.listen.enabled)
        // E half-flat: one tap on the quarter-tone button E
        rule.onNodeWithTag("qt.4").performClick(); rule.waitForIdle()
        assertTrue(h.project.tuning()[4] < -40f)
        h.vm.perform.revealForTests(57); h.vm.perform.revealForTests(72); rule.waitForIdle()
        val q = 625L   // 96 BPM
        val melody = listOf(62 to 2, 64 to 1, 65 to 1, 67 to 2, 65 to 1, 64 to 1, 62 to 4, 0 to 2, 57 to 2,
            62 to 2, 65 to 2, 64 to 1, 65 to 1, 67 to 2, 69 to 4, 67 to 2, 65 to 2,
            64 to 2, 65 to 1, 67 to 1, 65 to 2, 64 to 2, 62 to 6, 0 to 2,
            69 to 2, 67 to 1, 65 to 1, 67 to 2, 65 to 2, 64 to 2, 65 to 1, 64 to 1, 62 to 4)
        var round = 0
        while (h.vm.perform.listen.suggestion == null && round < 3) {
            for ((n, e) in melody) if (n == 0) pass(e * q / 2) else touch(n, e * q / 2)
            round++
        }
        val s = h.vm.perform.listen.suggestion
        println("  after $round rounds of the tune by touch: card $s; chip heard ${h.vm.perform.listen.heard} at ${h.vm.perform.listen.heardBpm} BPM")
        rule.onNodeWithTag("listen.card").assertIsDisplayed()
        assertEquals(ScaleType.MAQAM_BAYATI, s?.scale)
        assertEquals(2, s?.root)
        snap("01-card-bayati-he")
        rule.onNodeWithTag("listen.accept").performClick(); rule.waitForIdle()
        // the player goes on; the band comes in on their next bar line
        for ((n, e) in melody.take(12)) if (n == 0) pass(e * q / 2) else touch(n, e * q / 2)
        val st = IntArray(16).also { NativeEngine.nativeArrState(it) }
        println("  band: running ${st[ArrangerApi.ST_RUNNING]}, style ${h.vm.arranger.ui.value.styleId}, project ${h.project.scale} on ${h.project.keyRoot}")
        assertEquals("the band plays", 1, st[ArrangerApi.ST_RUNNING])
        assertTrue(h.vm.arranger.ui.value.styleId.startsWith("takht."))
        assertEquals(ScaleType.MAQAM_BAYATI, h.project.scale)
        snap("02-band-started-he")
    }
}
