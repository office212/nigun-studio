package studio.nigun.ui.perform

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import com.github.takahirom.roborazzi.RoborazziOptions
import com.github.takahirom.roborazzi.RoborazziTaskType
import com.github.takahirom.roborazzi.captureRoboImage
import java.io.File
import java.io.RandomAccessFile
import kotlin.math.pow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import studio.nigun.RecState
import studio.nigun.Screen
import studio.nigun.arranger.ArrangerApi
import studio.nigun.arranger.ArrangerControllerImpl
import studio.nigun.arranger.BandStyle
import studio.nigun.arranger.PartRole
import studio.nigun.arranger.StyleGroup
import studio.nigun.arranger.StyleLibrary
import studio.nigun.audio.NativeEngine
import studio.nigun.audio.TrackParam
import studio.nigun.model.ScaleType
import studio.nigun.model.SnapshotEncoder
import studio.nigun.ui.StudioApp
import studio.nigun.ui.StudioHarness
import studio.nigun.ui.StudioHarness.Companion.rms
import studio.nigun.ui.StudioHarness.Companion.tone
import studio.nigun.ui.theme.LiveUi
import studio.nigun.ui.theme.NigunTheme

/**
 * The round's acceptance tests, through the real app on the JVM (UI -> ViewModel -> JNI -> engine,
 * audio rendered by the engine's own callback), at Galaxy S25 Ultra landscape size. Screenshots of
 * each step go to docs/screenshots/flow/.
 */
@RunWith(RobolectricTestRunner::class) @GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "he-w891dp-h411dp-land-xxhdpi")
class PerformFlowTest {
    @get:Rule val rule = createComposeRule()
    private lateinit var h: StudioHarness
    private val arr get() = h.vm.arranger as ArrangerControllerImpl
    private val out = File("../docs/screenshots/flow").apply { mkdirs() }
    private var shot = 0
    private fun snap(name: String) {
        rule.waitForIdle()
        rule.onRoot().captureRoboImage(File(out, String.format("%02d-%s.png", ++shot, name)).path, roborazziOptions = RoborazziOptions(taskType = RoborazziTaskType.Record))
    }
    private fun report(s: String) = println("  $s")

    private fun open() {
        LiveUi.enabled = false
        h = StudioHarness()
        rule.setContent { NigunTheme(true) { StudioApp(h.vm) } }
        rule.waitForIdle()
    }

    /** x of the key [note] on the Play screen keyboard (what the player's finger would touch). */
    private fun keyX(note: Int, widthPx: Float): Float {
        // the keyboard shows window.visible white keys from the window start; find the note's white index
        val win = h.vm.perform.windowForTests ?: error("keyboard not shown")
        val ww = widthPx / win.visible
        val wi = Piano88.whiteIndex(note) - win.first
        return (wi + 0.5f) * ww
    }
    private fun press(note: Int) = rule.onNodeWithTag("perform.keys").performTouchInput { down(note.toLong().toInt(), Offset(keyX(note, width.toFloat()), height * 0.85f)) }
    private fun releaseKey(note: Int) = rule.onNodeWithTag("perform.keys").performTouchInput { up(note) }
    private fun tapKey(note: Int) { press(note); rule.waitForIdle(); releaseKey(note); rule.waitForIdle() }

    private fun white(n: Int) = Piano88.whites.first { it >= n }

    /** 10 ms windows: the longest run of (near) silence, in ms */
    private fun longestSilenceMs(x: FloatArray, threshold: Double = 1e-4): Int {
        val w = 480; var run = 0; var best = 0
        for (i in 0 until x.size / w) { if (rms(x, i * w, (i + 1) * w) < threshold) { run++; best = maxOf(best, run) } else run = 0 }
        return best * 10
    }

    @Test fun coldStartToMelodyOverRhythmInTwoTaps() {
        open()
        snap("cold-start")
        assertEquals("the app opens on the Play screen", Screen.PERFORM, h.vm.ui.value.screen)
        // tap 1: Start
        rule.onNodeWithTag("pf.start").performClick(); rule.waitForIdle()
        val afterStart = h.render(1.0).first
        var firstSound = afterStart.indexOfFirst { kotlin.math.abs(it) > 0.01f }
        report(String.format("first band sound %.0f ms after Start (audio frames)", firstSound * 1000.0 / 48000))
        assertTrue("band audible after Start", rms(afterStart) > 0.003)
        assertTrue("the band starts within one beat", firstSound in 0..(48000 * 60 / h.project.tempo).toInt())
        // tap 2: a melody key right of the split
        val melodyNote = white(arr.ui.value.split + 12)
        h.vm.perform.revealForTests(melodyNote)
        press(melodyNote)
        val withMelody = h.render(0.5).first
        NativeEngine.nativeSetTrackParam(ArrangerApi.LIVE_SLOT, TrackParam.MUTE.id, 1f)
        val bandOnly = h.render(0.5).first
        NativeEngine.nativeSetTrackParam(ArrangerApi.LIVE_SLOT, TrackParam.MUTE.id, 0f)
        releaseKey(melodyNote)
        val f = 440.0 * 2.0.pow((melodyNote - 69) / 12.0)
        report(String.format("melody %d (%.1f Hz): %.2e with the melody, %.2e band alone", melodyNote, f, tone(withMelody, f), tone(bandOnly, f)))
        assertTrue("the right hand sounds over the band", tone(withMelody, f) > 3 * tone(bandOnly, f))
        snap("playing-over-the-band")
        report("taps from cold start to melody over the rhythm: 2 (Start, a key)")
    }

    @Test fun sectionsChangeOnTheBeatWithoutAGap() {
        open()
        h.vm.prefs.onboardingDone = true
        rule.onNodeWithTag("pf.start").performClick(); rule.waitForIdle()
        listOf(48, 52, 55).forEach { press(it) }; rule.waitForIdle()
        val parts = ArrayList<FloatArray>()
        parts += h.render(2.0).first
        for (tag in listOf("pf.varB", "pf.fill", "pf.varC", "pf.break", "pf.varD", "pf.fill")) {
            rule.onNodeWithTag(tag).performClick(); rule.waitForIdle()
            parts += h.render(2.3).first
            arr.refreshState(); report("$tag -> ${arr.ui.value.section} ${arr.ui.value.sectionIndex} (variation ${"ABCD"[arr.ui.value.variation]})")
        }
        snap("sections")
        val all = parts.fold(FloatArray(0)) { a, b -> a + b }
        val gap = longestSilenceMs(all)
        report("longest silence across 6 section changes: $gap ms (break bars included)")
        // a Break is a deliberate one-bar stop of the drums; the pitched parts keep the chord, so
        // even there the audio must not drop out
        assertTrue("no hole in the music: $gap ms", gap <= 30)
        listOf(48, 52, 55).forEach { releaseKey(it) }
    }

    /** Holds a chord with the left hand, keeps only [role]'s part audible, returns the audio. */
    private fun partAudio(style: BandStyle, role: PartRole, chord: List<Int>): FloatArray {
        chord.forEach { press(it) }; rule.waitForIdle()
        h.render(0.6)
        style.parts.forEachIndexed { i, p -> NativeEngine.nativeSetTrackParam(ArrangerApi.FIRST_SLOT + i, TrackParam.MUTE.id, if (p.role == role) 0f else 1f) }
        val x = h.render(2.0).first
        style.parts.indices.forEach { NativeEngine.nativeSetTrackParam(ArrangerApi.FIRST_SLOT + it, TrackParam.MUTE.id, 0f) }
        chord.forEach { releaseKey(it) }; rule.waitForIdle()
        return x
    }
    private fun pitchClass(x: FloatArray) = (0 until 12).maxBy { pc -> (1..4).sumOf { o -> val f = 16.3516 * 2.0.pow(o + pc / 12.0); tone(x, f) + 0.5 * tone(x, 2 * f) } }

    @Test fun leftHandChordsMoveTheBandInThreeStyles() {
        open()
        h.vm.prefs.onboardingDone = true
        val styles = listOf(
            StyleLibrary.byId(StyleLibrary.defaultId)!!,
            StyleLibrary.all.first { it.group == StyleGroup.HASIDIC && !it.rubato && it.parts.any { p -> p.role == PartRole.BASS } },
            StyleLibrary.all.first { it.group == StyleGroup.ORIENTAL && it.scale == ScaleType.MAQAM_RAST && it.parts.any { p -> p.role == PartRole.BASS } }
                .let { it },
        )
        for (st in styles) {
            h.vm.perform.selectStyle(st.id)
            if (st.scale != null) h.vm.setKey(0, st.scale!!)
            h.idle()
            rule.onNodeWithTag("pf.start").performClick(); rule.waitForIdle()
            val seen = ArrayList<String>()
            for ((name, notes, root) in listOf(Triple("C", listOf(48, 52, 55), 0), Triple("F", listOf(48, 53, 57), 5), Triple("G", listOf(47, 50, 55), 7))) {
                val bass = partAudio(st, PartRole.BASS, notes)
                val pc = pitchClass(bass)
                seen += "$name->bass ${"C C# D Eb E F F# G Ab A Bb B".split(' ')[pc]}"
                assertEquals("${st.id}: bass follows $name", root, pc)
            }
            report("${st.id}: ${seen.joinToString()}")
            snap("chords-${st.id}")
            rule.onNodeWithTag("pf.start").performClick(); rule.waitForIdle(); h.render(1.0)
        }
        // Rast: E is a quarter tone flat (320.24 Hz above middle C) in the band too
        val rast = styles[2]
        h.vm.perform.selectStyle(rast.id); h.vm.setKey(0, ScaleType.MAQAM_RAST); h.idle()
        rule.onNodeWithTag("pf.start").performClick(); rule.waitForIdle()
        val pitched = rast.parts.withIndex().filter { it.value.role != PartRole.DRUMS && it.value.role != PartRole.BASS }
        var best = 0.0; var bestHz = 0.0
        for (r in listOf(PartRole.PHRASE, PartRole.CHORD, PartRole.PAD)) if (pitched.any { it.value.role == r }) {
            val x = partAudio(rast, r, listOf(48, 52, 55))
            for (oct in listOf(0.5, 1.0, 2.0)) {
                // fine scan around E half-flat and E natural
                var f = 310.0 * oct
                while (f < 335.0 * oct) { val t = tone(x, f); if (t > best) { best = t; bestHz = f / oct }; f += 0.05 * oct }
            }
        }
        report(String.format("Rast band E: strongest pitch near E4 at %.2f Hz (E half-flat 320.24, E natural 329.63)", bestHz))
        assertEquals("the band plays Rast's E half-flat", 320.24, bestHz, 1.0)
    }

    @Test fun recordAWholeTakeAndExportIt() {
        open()
        h.vm.prefs.onboardingDone = true
        val before = h.project.tracks.size
        rule.onNodeWithTag("pf.record").performClick(); rule.waitForIdle()
        assertEquals(RecState.MIDI, h.vm.ui.value.rec)
        rule.onNodeWithTag("pf.start").performClick(); rule.waitForIdle()
        listOf(48, 52, 55).forEach { press(it) }; rule.waitForIdle()
        h.render(1.0)
        val tune = Piano88.whites.filter { it >= arr.ui.value.split + 7 }.take(3)
        h.vm.perform.revealForTests(tune.last())
        repeat(6) { tapKey(tune[it % 3]); h.render(0.4) }
        h.render(3.0)
        rule.onNodeWithTag("pf.record").performClick(); rule.waitForIdle()
        listOf(48, 52, 55).forEach { releaseKey(it) }
        rule.onNodeWithTag("pf.start").performClick(); rule.waitForIdle()
        val p = h.project
        val added = p.tracks.drop(before)
        report("new tracks: " + added.joinToString { "${it.name} (${it.clips.sumOf { c -> c.notes.size }} notes)" })
        assertTrue("band parts and melody became tracks", added.size >= 3)
        assertTrue("every new track has notes", added.all { t -> t.clips.any { it.notes.isNotEmpty() } })
        h.vm.tab(Screen.ARRANGE); snap("take-in-the-studio")
        // export to WAV with the same renderer as the Export screen and read the file back
        val wav = File(h.app.cacheDir, "take.wav")
        val frames = NativeEngine.nativeRenderWav(SnapshotEncoder.encode(p), wav.path, 0, p.contentEnd(), -1, true, 1f, 24)
        assertTrue("rendered", frames > 48000)
        RandomAccessFile(wav, "r").use { f ->
            val head = ByteArray(12); f.readFully(head)
            assertEquals("RIFF", String(head, 0, 4)); assertEquals("WAVE", String(head, 8, 4))
        }
        report(String.format("WAV %.1f s, %d bytes, RIFF/WAVE header", frames / 48000.0, wav.length()))
        wav.copyTo(File("build/take-export.wav"), overwrite = true)
    }
}
