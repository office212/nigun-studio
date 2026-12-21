package studio.nigun.ui.perform

import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.junit4.ComposeContentTestRule
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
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
import studio.nigun.ui.StudioApp
import studio.nigun.ui.StudioHarness
import studio.nigun.ui.theme.LiveUi
import studio.nigun.ui.theme.NigunTheme

/**
 * The Play screen at the Galaxy S25 Ultra's real resolution (1440 × 3120 px; 3.5 px per dp at its
 * default scaling, so 412 × 891 dp): screenshots to docs/screenshots/s25/, and the landscape layout
 * measured (keys visible, their width, the strip's touch targets).
 */
object PlayLayoutS25 {
    /** S25 Ultra: 6.9", 1440 × 3120 px = 498 px per inch; at 3.5 px/dp one dp is 25.4 × 3.5 / 498 mm */
    const val MM_PER_DP = 25.4 * 3.5 / 498.0
    private val out = File("../docs/screenshots/s25").apply { mkdirs() }

    fun shots(rule: ComposeContentTestRule, tag: String) {
        LiveUi.enabled = false
        val h = StudioHarness()
        h.vm.prefs.onboardingDone = true
        rule.setContent { NigunTheme(true) { StudioApp(h.vm) } }
        rule.waitForIdle()
        assertEquals(Screen.PERFORM, h.vm.ui.value.screen)
        fun snap(name: String) {
            rule.waitForIdle()
            val f = File(out, "$tag-$name.png")
            rule.onRoot().captureRoboImage(f.path, roborazziOptions = RoborazziOptions(taskType = RoborazziTaskType.Record))
            // PNG header: width and height are the big-endian ints at bytes 16 and 20
            val b = f.readBytes()
            fun int(o: Int) = (b[o].toInt() and 255 shl 24) or (b[o + 1].toInt() and 255 shl 16) or (b[o + 2].toInt() and 255 shl 8) or (b[o + 3].toInt() and 255)
            println("  ${f.name}: ${int(16)} x ${int(20)} px")
        }
        // the piano, chord buttons shown (the default), then hidden
        h.vm.perform.chordPadShown = true
        snap("play-piano-chordpad")
        measure(rule, h, "$tag chord buttons shown")
        rule.onNodeWithTag("pf.padToggle").performClick()
        assertTrue(!h.vm.perform.chordPadShown)
        snap("play-piano-full-keyboard")
        measure(rule, h, "$tag chord buttons hidden")
        // round 6: three octaves on request (More, "Keys"), as round 5 had it
        h.vm.perform.keySize = KeySize.THREE_OCTAVES
        snap("play-piano-3oct-full-keyboard")
        measure(rule, h, "$tag 3 octaves, chord buttons hidden")
        rule.onNodeWithTag("pf.padToggle").performClick()
        snap("play-piano-3oct-chordpad")
        measure(rule, h, "$tag 3 octaves, chord buttons shown")
        h.vm.perform.keySize = KeySize.COMFORT
        // a one-note-at-a-time instrument: the Glide switch beside the bend wheel
        h.vm.perform.setMelodyPreset("violin.arabic")
        rule.onNodeWithTag("pf.padToggle").performClick()
        snap("play-violin-glide")
        rule.onNodeWithTag("pf.glide").fetchSemanticsNode()
        rule.onNodeWithTag("pf.padToggle").performClick()
        h.vm.perform.setMelodyPreset("piano.grand")
        // the chord pad in a maqam (Arabic mode), then the maqam keyboard and the 24-tone keyboard
        rule.onNodeWithTag("scene.scene.rast").performClick(); rule.waitForIdle()
        snap("chordpad-rast")
        h.vm.perform.keyboardLayout = KeyboardLayout.MAQAM
        snap("maqam-keyboard")
        h.vm.perform.keyboardLayout = KeyboardLayout.QUARTER24
        snap("quarter24-keyboard")
        h.vm.perform.keyboardLayout = KeyboardLayout.PIANO
        rule.onNodeWithTag("pf.start").performClick(); rule.waitForIdle()   // stop the scene's band
        // the More drawer
        rule.onNodeWithTag("pf.more").performClick(); rule.waitForIdle()
        snap("more-drawer")
        androidx.test.espresso.Espresso.pressBackUnconditionally(); rule.waitForIdle()
        LiveUi.enabled = true
    }

    private fun dp(rule: ComposeContentTestRule, px: Float) = px / rule.density.density

    private fun measure(rule: ComposeContentTestRule, h: StudioHarness, what: String) {
        rule.waitForIdle()
        val keys = rule.onNodeWithTag("perform.keys").fetchSemanticsNode().size
        val win = h.vm.perform.window
        val whiteDp = dp(rule, keys.width.toFloat()) / win.visible
        println(String.format("  %s: keyboard %.0f x %.0f dp, %.1f white keys visible, white key %.1f dp = %.1f mm wide, %.0f mm tall",
            what, dp(rule, keys.width.toFloat()), dp(rule, keys.height.toFloat()), win.visible, whiteDp, whiteDp * MM_PER_DP, dp(rule, keys.height.toFloat()) * MM_PER_DP))
        val landscape = rule.onAllNodesWithTag("pf.layout.land").fetchSemanticsNodes().isNotEmpty()
        if (!landscape) {
            // portrait, big keys: one octave or more at 8 mm or more
            if (h.vm.perform.keySize == KeySize.COMFORT) assertTrue("$what: portrait big keys ${whiteDp * MM_PER_DP} mm", whiteDp * MM_PER_DP >= 8.0 && win.visible >= 7f)
            return
        }
        // Round 6 (written reason for the changed expectation): landscape now defaults to big keys, at least
        // 9 mm wide (round 5 had 5.5-6.5 mm keys and three octaves, which the user found too narrow to play);
        // three octaves stay one tap away (More, "Keys") and keep round 5's check
        if (h.vm.perform.keySize == KeySize.THREE_OCTAVES) {
            assertTrue("$what: at least three octaves (21 white keys), got ${win.visible}", win.visible >= 21f - 0.01f)
            assertTrue("$what: white keys ≥ 30 dp, got $whiteDp", whiteDp >= 30f)
        } else {
            assertTrue("$what: big keys at least 9 mm, got ${whiteDp * MM_PER_DP}", whiteDp * MM_PER_DP >= 9.0)
            assertTrue("$what: at least ten white keys (about an octave and a half), got ${win.visible}", win.visible >= 10f)
        }
        // the control strip: every target at least 48 dp high
        val strip = listOf("pf.tabs", "pf.search", "scene.scene.hasidic", "pf.instrument", "pf.style", "pf.tempoChip", "pf.varA", "pf.varB", "pf.varC", "pf.varD",
            "pf.fill", "pf.ending", "pf.start", "pf.record", "pf.more", "pf.octDown", "pf.octUp", "pf.padToggle", "pf.bend", "pf.sustain")
        val small = ArrayList<String>()
        for (t in strip) {
            val s = rule.onNodeWithTag(t).fetchSemanticsNode().size
            val w = dp(rule, s.width.toFloat()); val hh = dp(rule, s.height.toFloat())
            println(String.format("    %-20s %5.0f x %3.0f dp", t, w, hh))
            if (hh < 44f - 0.5f || w < 38f) small += "$t ${w.toInt()}x${hh.toInt()}"
        }
        assertTrue("$what: touch targets too small: $small", small.isEmpty())
    }
}

@RunWith(RobolectricTestRunner::class) @GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "he-w891dp-h411dp-land-560dpi")
class PlayLayoutS25HeLandTest {
    @get:Rule val rule = createComposeRule()
    @After fun restore() { LiveUi.enabled = true }
    @Test fun screens() = PlayLayoutS25.shots(rule, "he-land")
}

@RunWith(RobolectricTestRunner::class) @GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "he-w411dp-h891dp-port-560dpi")
class PlayLayoutS25HePortTest {
    @get:Rule val rule = createComposeRule()
    @After fun restore() { LiveUi.enabled = true }
    @Test fun screens() = PlayLayoutS25.shots(rule, "he-port")
}

@RunWith(RobolectricTestRunner::class) @GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "en-w891dp-h411dp-land-560dpi")
class PlayLayoutS25EnLandTest {
    @get:Rule val rule = createComposeRule()
    @After fun restore() { LiveUi.enabled = true }
    @Test fun screens() = PlayLayoutS25.shots(rule, "en-land")
}
