package studio.nigun.ui.wizard

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import com.github.takahirom.roborazzi.RoborazziOptions
import com.github.takahirom.roborazzi.RoborazziTaskType
import com.github.takahirom.roborazzi.captureRoboImage
import java.io.File
import java.io.RandomAccessFile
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
import studio.nigun.arranger.StyleLibrary
import studio.nigun.audio.NativeEngine
import studio.nigun.model.SnapshotEncoder
import studio.nigun.model.TrackType
import studio.nigun.ui.StudioApp
import studio.nigun.ui.StudioHarness
import studio.nigun.ui.theme.LiveUi
import studio.nigun.ui.theme.NigunTheme

/** A whole song through the guided flow, by touch, to a WAV that plays outside the app. */
@RunWith(RobolectricTestRunner::class) @GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "he-w891dp-h411dp-land-xxhdpi")
class SongWizardTest {
    @get:Rule val rule = createComposeRule()
    @After fun restoreLiveUi() { LiveUi.enabled = true }
    private val out = File("../docs/screenshots/wizard").apply { mkdirs() }
    private var shot = 0
    private fun snap(name: String) { rule.waitForIdle(); rule.onRoot().captureRoboImage(File(out, String.format("%02d-%s.png", ++shot, name)).path, roborazziOptions = RoborazziOptions(taskType = RoborazziTaskType.Record)) }
    private fun tap(tag: String) { val n = rule.onNodeWithTag(tag); runCatching { n.performScrollTo() }; n.performClick(); rule.waitForIdle() }

    @Test fun guidedSongFromStyleToWav() {
        LiveUi.enabled = false
        val h = StudioHarness()
        h.vm.prefs.onboardingDone = true
        rule.setContent { NigunTheme(true) { StudioApp(h.vm) } }
        h.vm.navigate(Screen.SONGWIZARD); rule.waitForIdle()
        val before = h.vm.projects.value.size
        tap("wiz.group.HASIDIC"); tap("wiz.style.hasidic.wedding"); snap("style")
        tap("wiz.next"); snap("chords")
        tap("wiz.next"); snap("parts")
        tap("wiz.next"); tap("wiz.suggest"); snap("melody")
        tap("wiz.next"); tap("wiz.build"); h.idle(); snap("built")
        val p = h.project
        val style = StyleLibrary.byId("hasidic.wedding")!!
        println("  tracks: " + p.tracks.joinToString { "${it.name} (${it.clips.sumOf { c -> c.notes.size }} notes)" })
        assertTrue("a new project", h.vm.projects.value.size > before)
        assertTrue("every band part with notes, plus a melody", p.tracks.count { t -> t.clips.any { it.notes.isNotEmpty() } } >= style.parts.size)
        assertEquals("the style's meter", style.beatsPerBar, p.timeSigNum)
        // the bass follows the verse progression bar by bar (the first suggested progression, on the song's key)
        val bassPart = style.parts.first { it.role == studio.nigun.arranger.PartRole.BASS }
        val bass = p.tracks.first { it.presetId == bassPart.presetId && it.type != TrackType.DRUMS }
        val bar = style.barTicks.toLong()
        val introBars = (style.section(studio.nigun.arranger.SectionKind.INTRO, 1) ?: style.section(studio.nigun.arranger.SectionKind.INTRO))?.bars ?: 0
        val plan = Progressions.forStyle(style, p.keyRoot)[0].chords
        var checked = 0
        for (k in 0 until 4) {
            val from = (introBars + k) * bar; val to = from + bar
            val pcs = bass.clips.flatMap { c -> c.notes.filter { c.start + it.start in from until to }.map { Math.floorMod(it.pitch, 12) } }
            if (pcs.isEmpty()) continue
            assertTrue("bar ${k + 1}: bass on ${plan[k].name()} ($pcs)", plan[k].root in pcs)
            checked++
        }
        assertTrue("bars checked", checked >= 3)
        // export: the same renderer as the Export screen; read it back like any player would
        val wav = File(h.app.cacheDir, "song.wav")
        val frames = NativeEngine.nativeRenderWav(SnapshotEncoder.encode(p), wav.path, 0, p.contentEnd(), -1, true, 1.5f, 16)
        RandomAccessFile(wav, "r").use { f -> val head = ByteArray(12); f.readFully(head); assertEquals("RIFF", String(head, 0, 4)); assertEquals("WAVE", String(head, 8, 4)) }
        val seconds = frames / 48000.0
        println(String.format("  WAV: %.1f s (%d bars at %.0f BPM), %d bytes", seconds, p.contentEnd() / bar, p.tempo, wav.length()))
        assertTrue("a whole song: ${seconds}s", seconds > 50)
        wav.copyTo(File("build/guided-song.wav"), overwrite = true)
    }
}
