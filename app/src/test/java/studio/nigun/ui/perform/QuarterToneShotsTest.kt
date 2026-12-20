package studio.nigun.ui.perform

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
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
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import studio.nigun.model.Maqamat
import studio.nigun.model.ScaleType
import studio.nigun.switchMaqam
import studio.nigun.ui.StudioApp
import studio.nigun.ui.StudioHarness
import studio.nigun.ui.instruments.Player
import studio.nigun.ui.theme.C
import studio.nigun.ui.theme.LiveUi
import studio.nigun.ui.theme.NigunTheme

/**
 * Screenshots at the Galaxy S25 Ultra's size (412 x 891 dp at 3.5x (560 dpi) = 1442 x 3118 px), portrait and
 * landscape: the Play screen's piano with Rast's marked keys, the maqam keyboard, the 24-tone keyboard,
 * and the quarter-tone buttons over each (docs/screenshots/quartertones).
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class QuarterToneShotsTest {
    @get:Rule val rule = createComposeRule()
    @After fun restore() { LiveUi.enabled = true }
    private val out = File("../docs/screenshots/quartertones").apply { mkdirs() }
    private fun shot(name: String) {
        rule.waitForIdle()
        rule.onRoot().captureRoboImage(File(out, "$name.png").path, roborazziOptions = RoborazziOptions(taskType = RoborazziTaskType.Record))
    }

    /** The Play screen as it is, with the quarter-tone buttons and the keyboard switch above it. */
    private fun playScreen(name: String) {
        LiveUi.enabled = false
        val h = StudioHarness()
        rule.setContent {
            NigunTheme(true) {
                Column(Modifier.fillMaxSize().background(C.bg)) {
                    QuarterToneRow(h.vm, Modifier.padding(4.dp))
                    KeyboardLayoutSwitch(h.vm, Modifier.fillMaxWidth().padding(horizontal = 4.dp))
                    Box(Modifier.weight(1f)) { StudioApp(h.vm) }
                }
            }
        }
        rule.waitForIdle()
        rule.onNodeWithTag("scene.scene.rast").performClick(); rule.waitForIdle()
        h.vm.arranger.stop(false); rule.waitForIdle()
        h.vm.perform.revealForTests(76); h.vm.perform.revealForTests(64); rule.waitForIdle()
        shot(name)
    }

    /** The maqam / 24-tone keyboard as the Play screen will hold it: buttons, switch, the keyboard. */
    private fun layoutHost(name: String, layout: KeyboardLayout, scale: ScaleType, firstNote: Int, buttons: List<Int> = emptyList()) {
        LiveUi.enabled = false
        val h = StudioHarness()
        val m = Maqamat.forScale(scale)!!
        h.vm.switchMaqam(m, m.tonic)
        h.vm.perform.keyboardLayout = layout
        h.vm.perform.window.first = Piano88.whiteIndex(firstNote).toFloat()
        rule.setContent {
            NigunTheme(true) {
                Column(Modifier.fillMaxSize().background(C.bg).padding(4.dp)) {
                    QuarterToneRow(h.vm)
                    KeyboardLayoutSwitch(h.vm, Modifier.fillMaxWidth().padding(vertical = 4.dp))
                    BendRangeSetting(h.vm, Modifier.fillMaxWidth().padding(bottom = 4.dp))
                    Box(Modifier.weight(1f)) {
                        val pc = remember { Player(h.vm, PerformSink(h.vm), null) }
                        val p by h.vm.project.collectAsState()
                        pc.project = p!!
                        MaqamKeyboard(h.vm, pc, h.vm.perform.keyboardLayout)
                    }
                }
            }
        }
        rule.waitForIdle()
        buttons.forEach { rule.onNodeWithTag("qt.$it").performClick() }
        shot(name)
    }

    @Test @Config(sdk = [34], qualifiers = "w412dp-h891dp-port-560dpi")
    fun pianoPortrait() = playScreen("piano-rast-port")

    @Test @Config(sdk = [34], qualifiers = "w891dp-h412dp-land-560dpi")
    fun pianoLandscape() = playScreen("piano-rast-land")

    @Test @Config(sdk = [34], qualifiers = "iw-w891dp-h412dp-land-560dpi")
    fun pianoLandscapeHebrew() = playScreen("he-piano-rast-land")

    @Test @Config(sdk = [34], qualifiers = "w412dp-h891dp-port-560dpi")
    fun maqamPortrait() = layoutHost("maqam-rast-port", KeyboardLayout.MAQAM, ScaleType.MAQAM_RAST, 55)

    @Test @Config(sdk = [34], qualifiers = "w891dp-h412dp-land-560dpi")
    fun maqamLandscape() = layoutHost("maqam-rast-land", KeyboardLayout.MAQAM, ScaleType.MAQAM_RAST, 55)

    @Test @Config(sdk = [34], qualifiers = "iw-w891dp-h412dp-land-560dpi")
    fun maqamSikahLandscapeHebrew() = layoutHost("he-maqam-sikah-land", KeyboardLayout.MAQAM, ScaleType.MAQAM_SIKAH, 52)

    @Test @Config(sdk = [34], qualifiers = "w412dp-h891dp-port-560dpi")
    fun q24Portrait() = layoutHost("q24-bayati-port", KeyboardLayout.QUARTER24, ScaleType.MAQAM_BAYATI, 60)

    @Test @Config(sdk = [34], qualifiers = "w891dp-h412dp-land-560dpi")
    fun q24Landscape() = layoutHost("q24-bayati-land", KeyboardLayout.QUARTER24, ScaleType.MAQAM_BAYATI, 60)

    /** the buttons changed by hand: Rast with its E back to natural and F half-sharp (ringed: changed from Rast's own) */
    @Test @Config(sdk = [34], qualifiers = "w891dp-h412dp-land-560dpi")
    fun buttonsChangedLandscape() {
        layoutHost("buttons-changed-land", KeyboardLayout.MAQAM, ScaleType.MAQAM_RAST, 55, buttons = listOf(4, 4, 5, 5))
        assertTrue(File(out, "buttons-changed-land.png").exists())
    }
}
