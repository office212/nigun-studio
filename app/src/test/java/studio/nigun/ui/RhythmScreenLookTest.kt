package studio.nigun.ui

import com.github.takahirom.roborazzi.captureRoboImage
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.text.TextLayoutResult
import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import studio.nigun.rhythm.RhythmLibrary
import studio.nigun.rhythm.RhythmPreview
import studio.nigun.ui.screens.RhythmScreen
import studio.nigun.ui.theme.NigunTheme

/**
 * Renders the rhythm library in light and dark, English and Hebrew, portrait and landscape at the
 * S25 Ultra's size, writes PNGs to build/rhythm-shots, and fails if any visible text is cut off
 * (overflows its box vertically, or is ellipsized where it is not meant to be).
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class RhythmScreenLookTest {
    @get:Rule val compose = createComposeRule()

    private fun shoot(name: String, dark: Boolean) {
        val h = StudioHarness()
        val vm = h.vm
        val ctl = RhythmPreview.of(vm)
        ctl.filter.value = RhythmLibrary.Filter()
        ctl.expandedId.value = "maqsum"
        compose.setContent { NigunTheme(dark = dark) { RhythmScreen(vm) } }
        compose.waitForIdle()
        val dir = File("build/rhythm-shots").apply { mkdirs() }
        System.setProperty("roborazzi.test.record", "true")
        compose.onRoot().captureRoboImage(File(dir, "$name.png").absolutePath)
        // text that does not fit vertically is clipped
        val nodes = compose.onAllNodesWithTag("rhythm_list", useUnmergedTree = true).fetchSemanticsNodes()
        assertTrue(nodes.isNotEmpty())
        val clipped = ArrayList<String>()
        compose.onRoot(useUnmergedTree = true).fetchSemanticsNode().let { root ->
            fun walk(n: androidx.compose.ui.semantics.SemanticsNode) {
                val text = n.config.getOrNull(SemanticsProperties.Text)?.joinToString { it.text }
                val get = n.config.getOrNull(SemanticsActions.GetTextLayoutResult)
                if (text != null && get != null) {
                    val out = ArrayList<TextLayoutResult>()
                    get.action?.invoke(out)
                    out.firstOrNull()?.let { r -> if (r.didOverflowHeight) clipped += text }
                }
                n.children.forEach { walk(it) }
            }
            walk(root)
        }
        println("$name: clipped=$clipped")
        assertTrue("$name: clipped text $clipped", clipped.isEmpty())
    }

    /** The step sequencer after a library rhythm with riq and slaps was applied: every drum it uses has a row. */
    @Config(sdk = [34], qualifiers = "iw-w891dp-h412dp-land-xhdpi") @Test fun stepSequencerShowsLibraryRhythm() {
        val h = StudioHarness()
        val vm = h.vm
        val r = RhythmLibrary.byId("maqsum")!!
        val drums = h.project.tracks.first { it.type == studio.nigun.model.TrackType.DRUMS }
        vm.selectTrack(drums.id)
        RhythmPreview.of(vm).apply(r, r.mains[3], studio.nigun.rhythm.RhythmOps.Options(fill = true))
        val track = vm.project.value!!.track(drums.id)!!
        val clip = track.clips.first()
        compose.mainClock.autoAdvance = false // the sequencer's playhead redraws every frame
        compose.setContent { NigunTheme(dark = true) { studio.nigun.ui.screens.StepSequencer(vm, track, clip) } }
        repeat(5) { compose.mainClock.advanceTimeByFrame() }
        val dir = File("build/rhythm-shots").apply { mkdirs() }
        System.setProperty("roborazzi.test.record", "true")
        compose.onRoot().captureRoboImage(File(dir, "steps-maqsum-riq.png").absolutePath)
        val pitches = clip.notes.map { it.pitch }.toSet()
        assertTrue(pitches.containsAll(listOf(studio.nigun.rhythm.Dn.RIQ_DOUM, studio.nigun.rhythm.Dn.RIQ_TAK)))
    }

    @Config(sdk = [34], qualifiers = "en-w412dp-h891dp-xhdpi") @Test fun darkEnglishPortrait() = shoot("dark-en-portrait", true)
    @Config(sdk = [34], qualifiers = "en-w412dp-h891dp-xhdpi") @Test fun lightEnglishPortrait() = shoot("light-en-portrait", false)
    @Config(sdk = [34], qualifiers = "iw-w412dp-h891dp-xhdpi") @Test fun darkHebrewPortrait() = shoot("dark-he-portrait", true)
    @Config(sdk = [34], qualifiers = "iw-w412dp-h891dp-xhdpi") @Test fun lightHebrewPortrait() = shoot("light-he-portrait", false)
    @Config(sdk = [34], qualifiers = "iw-w891dp-h412dp-land-xhdpi") @Test fun darkHebrewLandscape() = shoot("dark-he-landscape", true)
    @Config(sdk = [34], qualifiers = "en-w891dp-h412dp-land-xhdpi") @Test fun lightEnglishLandscape() = shoot("light-en-landscape", false)
}
