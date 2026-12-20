package studio.nigun.ui.perform

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.click
import androidx.compose.ui.test.onAllNodesWithTag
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
    /** LiveUi is a process-wide switch: put it back so later test classes keep their frame loops */
    @org.junit.After fun restoreLiveUi() { studio.nigun.ui.theme.LiveUi.enabled = true }
    @get:Rule val rule = createComposeRule()
    private lateinit var h: StudioHarness
    private val arr get() = h.vm.arranger as ArrangerControllerImpl
    private val out = File("../docs/screenshots/flow").apply { mkdirs() }
    private var shot = 0
    private fun snap(name: String) {
        arr.refreshState()          // the UI's state polling is off in tests (LiveUi.enabled = false)
        rule.waitForIdle()
        rule.onRoot().captureRoboImage(File(out, String.format("%02d-%s.png", ++shot, name)).path, roborazziOptions = RoborazziOptions(taskType = RoborazziTaskType.Record))
    }
    private fun report(s: String) = println("  $s")

    private fun open() {
        LiveUi.enabled = false
        h = StudioHarness()
        // these tests play chords with the left hand: a fresh install starts with the chord buttons (ChordMode.OFF)
        h.vm.arranger.setChordMode(studio.nigun.arranger.ChordMode.FINGERED)
        // round 6 (written reason): big keys are the new default; these tests play left-hand chords from F2 and a
        // melody above the split on one keyboard at once, which is what the 3-octave layout (More, "Keys") is for
        h.vm.perform.keySize = KeySize.THREE_OCTAVES
        h.vm.perform.window.first = Piano88.whiteIndex(36).toFloat()   // where a start with 3 octaves chosen puts it (C2)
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
        assertTrue("the right hand sounds over the band", tone(withMelody, f) > 2 * tone(bandOnly, f))
        snap("playing-over-the-band")
        report("taps from cold start to melody over the rhythm: 2 (Start, a key)")
    }

    @Test fun coldStartToBandInOneSceneTap() {
        open()
        assertEquals(Screen.PERFORM, h.vm.ui.value.screen)
        for (id in listOf("scene.hasidic", "scene.rast", "scene.dabke")) {
            val sc = "scene.$id"
            rule.onNodeWithTag(sc).performClick(); rule.waitForIdle()
            val a = h.render(1.5).first
            arr.refreshState()   // the UI's state polling is off in tests
            val first = a.indexOfFirst { kotlin.math.abs(it) > 0.01f }
            report(String.format("%s: band %s, first sound %.0f ms after the tap, rms %.4f, tempo %.0f, preset %s",
                sc, arr.ui.value.running, first * 1000.0 / 48000, rms(a), h.project.tempo, h.vm.perform.melodyPresetId))
            assertTrue("$sc: the band plays after one tap", arr.ui.value.running != 0 && rms(a) > 0.003)
            assertTrue("$sc: sound within one beat", first in 0..(48000 * 60 / h.project.tempo).toInt())
            snap("scene-" + id.removePrefix("scene."))  // the chip tag is "scene." + the scene id
            rule.onNodeWithTag("pf.start").performClick(); rule.waitForIdle()   // stop before the next scene
            h.render(0.5)
        }
    }

    @Test fun modulateFromThePlayScreenWithoutStopping() {
        open()
        rule.onNodeWithTag("scene.scene.takht").performClick(); rule.waitForIdle()
        h.render(1.0)
        arr.refreshState(); rule.waitForIdle()
        assertTrue("the takht plays", arr.ui.value.running != 0)
        val from = h.vm.perform.currentMaqam()?.id
        val to = h.vm.perform.modulationSuggestions().first().id
        report("takht in $from, suggestions " + h.vm.perform.modulationSuggestions().joinToString { it.id })
        rule.onNodeWithTag("pf.modulate").performClick(); rule.waitForIdle()
        rule.onNodeWithTag("mod.to.$to").performClick(); rule.waitForIdle()
        report("modulating to " + h.vm.perform.modulatingTo)
        // two bars at the scene tempo: the band lands on the next bar line and never goes silent
        val a = h.render(2 * 4 * 60.0 / h.project.tempo + 0.2).first
        rule.waitForIdle()
        arr.refreshState()
        val silent = longestSilenceMs(a)
        report(String.format("longest silence across the modulation %d ms; scale now %s on %d", silent, h.vm.project.value?.scale, h.vm.project.value?.keyRoot))
        assertTrue("the band keeps playing", arr.ui.value.running != 0)
        assertTrue("no gap at the bar line", silent <= 20)
        assertEquals("the project follows the band into the new maqam", to, h.vm.perform.currentMaqam()?.id)
        snap("modulated")
        rule.onNodeWithTag("pf.start").performClick(); rule.waitForIdle()
    }

    @Test fun sectionsChangeOnTheBeatWithoutAGap() {
        open()
        h.vm.prefs.onboardingDone = true
        rule.onNodeWithTag("pf.start").performClick(); rule.waitForIdle()
        listOf(48, 52, 55).forEach { press(it) }; rule.waitForIdle()
        val parts = ArrayList<FloatArray>()
        parts += h.render(2.0).first
        for (tag in listOf("pf.varB", "pf.fill", "pf.varC", "pf.break", "pf.varD", "pf.fill")) {
            if (tag == "pf.break") {
                // Break lives in the More drawer: open it, press Break, close it (as a player would)
                rule.onNodeWithTag("pf.more").performClick(); rule.waitForIdle()
                rule.onNodeWithTag(tag).performClick(); rule.waitForIdle()
                if (rule.onAllNodesWithTag("pf.drawer.scrim").fetchSemanticsNodes().isNotEmpty()) { rule.onNodeWithTag("pf.drawer.scrim").performTouchInput { click(androidx.compose.ui.geometry.Offset(4f, 4f)) }; rule.waitForIdle() }
            } else { rule.onNodeWithTag(tag).performClick(); rule.waitForIdle() }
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

    private fun chordAndSolo(style: BandStyle, keep: Int, chord: List<Int>) {
        chord.forEach { press(it) }; rule.waitForIdle(); h.render(0.6)
        style.parts.indices.forEach { NativeEngine.nativeSetTrackParam(ArrangerApi.FIRST_SLOT + it, TrackParam.MUTE.id, if (it == keep) 0f else 1f) }
    }
    private fun unsolo(style: BandStyle) = style.parts.indices.forEach { NativeEngine.nativeSetTrackParam(ArrangerApi.FIRST_SLOT + it, TrackParam.MUTE.id, 0f) }

    /** Holds a chord with the left hand, keeps only [role]'s part audible, returns the audio. */
    private fun partAudio(style: BandStyle, role: PartRole, chord: List<Int>): FloatArray {
        chord.forEach { press(it) }; rule.waitForIdle()
        h.render(0.6)
        style.parts.forEachIndexed { i, p -> NativeEngine.nativeSetTrackParam(ArrangerApi.FIRST_SLOT + i, TrackParam.MUTE.id, if (p.role == role) 0f else 1f) }
        val x = h.render(4.0).first
        style.parts.indices.forEach { NativeEngine.nativeSetTrackParam(ArrangerApi.FIRST_SLOT + it, TrackParam.MUTE.id, 0f) }
        chord.forEach { releaseKey(it) }; rule.waitForIdle()
        return x
    }
    private fun pcEnergy(x: FloatArray) = DoubleArray(12) { pc -> (1..4).sumOf { o -> val f = 16.3516 * 2.0.pow(o + pc / 12.0); tone(x, f) + 0.5 * tone(x, 2 * f) } }
    private fun pitchClass(x: FloatArray) = (0 until 12).maxBy { pc -> (1..4).sumOf { o -> val f = 16.3516 * 2.0.pow(o + pc / 12.0); tone(x, f) + 0.5 * tone(x, 2 * f) } }

    @Test fun leftHandChordsMoveTheBandInThreeStyles() {
        open()
        h.vm.prefs.onboardingDone = true
        val styles = listOf(
            StyleLibrary.all.first { it.group == StyleGroup.HASIDIC && !it.rubato && it.parts.any { p -> p.role == PartRole.BASS } },
            StyleLibrary.all.first { it.group == StyleGroup.ORIENTAL && it.scale == ScaleType.MAQAM_RAST && it.parts.any { p -> p.role == PartRole.BASS } }
                .let { it },
            StyleLibrary.byId(StyleLibrary.defaultId)!!,
        )
        val names = "C C# D Eb E F F# G Ab A Bb B".split(' ')
        for (st in styles) {
            h.vm.perform.selectStyle(st.id)
            if (st.scale != null) h.vm.setKey(0, st.scale!!)
            h.idle()
            val before = h.project.tracks.size
            // record a take: C, F, G held for two bars each; the band's notes land in the project exactly as played
            arr.refreshState(); rule.waitForIdle()
            rule.onNodeWithTag("pf.record").performClick(); rule.waitForIdle()
            // (state polling is off in tests: refresh so the button shows Start, as it does on the phone)
            arr.refreshState(); rule.waitForIdle()
            rule.onNodeWithTag("pf.start").performClick(); rule.waitForIdle()
            h.render(0.5)
            val bar = 60.0 / h.project.tempo * st.beatsPerBar * 4.0 / st.beatUnit
            val windows = ArrayList<Triple<String, Int, LongRange>>()
            for ((name, notes, root) in listOf(Triple("C", listOf(48, 52, 55), 0), Triple("F", listOf(41, 45, 48), 5), Triple("G", listOf(43, 47, 50), 7))) {
                notes.forEach { press(it) }; rule.waitForIdle()
                h.render(0.05)
                arr.refreshState()
                assertTrue("${st.id} $name: band running (${arr.ui.value.running}) and song playing (${h.vm.playing}) during the take", arr.ui.value.running == 1 && h.vm.playing)
                val from = h.vm.audio.position.toLong()
                h.render(2 * bar)
                windows += Triple(name, root, from until h.vm.audio.position.toLong())
                notes.forEach { releaseKey(it) }; rule.waitForIdle()
            }
            rule.onNodeWithTag("pf.record").performClick(); rule.waitForIdle()
            arr.refreshState(); rule.waitForIdle()
            rule.onNodeWithTag("pf.start").performClick(); rule.waitForIdle(); h.render(1.0)
            arr.refreshState(); assertEquals("band stopped", 0, arr.ui.value.running)
            val bassPreset = st.parts.first { it.role == PartRole.BASS }.presetId
            val bass = h.project.tracks.drop(before).firstOrNull { it.presetId == bassPreset } ?: error("no bass track ($bassPreset) in take: " + h.project.tracks.drop(before).joinToString { "${it.name}:${it.presetId}" } + " rec=${h.vm.ui.value.rec}")
            val played = bass.clips.flatMap { c -> c.notes.map { n -> (c.start + n.start) to n.pitch } }
            val seen = ArrayList<String>()
            for ((name, root, range) in windows) {
                val inWin = played.filter { it.first in range }.map { Math.floorMod(it.second, 12) }
                val tones = setOf(root, (root + 4) % 12, (root + 7) % 12)
                val share = inWin.count { it in tones }.toDouble() / maxOf(1, inWin.size)
                seen += "$name: bass ${inWin.joinToString(" ") { names[it] }} (${(share * 100).toInt()}% chord tones)"
                // the root is played, and most bass notes are chord tones (oom-pah and walking basses pass through others)
                assertTrue("${st.id}: bass follows $name: $inWin (window $range, bass notes ${played.map { it.first }.let { if (it.isEmpty()) "none" else "${it.min()}..${it.max()} (${it.size})" }}, take ${bass.clips.map { it.start..it.end }})", root in inWin && share >= 0.6)
            }
            report("${st.id}: ${seen.joinToString("; ")}")
            snap("chords-${st.id}")
        }

    }

    /** Reads a 16-bit PCM WAV (as rendered by the export path) into mono floats. */
    private fun readWav16(f: File): FloatArray {
        val b = f.readBytes()
        var i = 12; var data = -1; var len = 0; var ch = 2
        while (i + 8 <= b.size) {
            val id = String(b, i, 4); val n = java.nio.ByteBuffer.wrap(b, i + 4, 4).order(java.nio.ByteOrder.LITTLE_ENDIAN).int
            if (id == "fmt ") ch = java.nio.ByteBuffer.wrap(b, i + 10, 2).order(java.nio.ByteOrder.LITTLE_ENDIAN).short.toInt()
            if (id == "data") { data = i + 8; len = n; break }
            i += 8 + n + (n and 1)
        }
        val bb = java.nio.ByteBuffer.wrap(b, data, len).order(java.nio.ByteOrder.LITTLE_ENDIAN)
        return FloatArray(len / 2 / ch) { var acc = 0f; repeat(ch) { acc += bb.short / 32768f }; acc / ch }
    }

    @Test fun rastBandPlaysTheQuarterToneMeasured() {
        open()
        h.vm.prefs.onboardingDone = true
        val rast = StyleLibrary.all.first { it.group == StyleGroup.ORIENTAL && it.scale == ScaleType.MAQAM_RAST }
        h.vm.perform.selectStyle(rast.id); h.vm.setKey(0, ScaleType.MAQAM_RAST); h.idle()
        val before = h.project.tracks.size
        rule.onNodeWithTag("pf.record").performClick(); rule.waitForIdle()
        rule.onNodeWithTag("pf.start").performClick(); rule.waitForIdle()
        listOf(48, 52, 55).forEach { press(it) }; rule.waitForIdle()
        h.render(8.0)
        listOf(48, 52, 55).forEach { releaseKey(it) }
        listOf(43, 47, 50).forEach { press(it) }; rule.waitForIdle()   // G: the band's B is half-flat too
        h.render(6.0)
        rule.onNodeWithTag("pf.record").performClick(); rule.waitForIdle()
        listOf(43, 47, 50).forEach { releaseKey(it) }
        rule.onNodeWithTag("pf.start").performClick(); rule.waitForIdle()
        val p = h.project
        var measured = 0
        for (t in p.tracks.drop(before)) {
            if (t.type == studio.nigun.model.TrackType.DRUMS) continue
            // the half-flats as the project tunes them (MaqamWorld's E 354.6 c over C and B 361.6 c over G), not 24-tone -50
            val tun = p.tuning()
            for ((pc, name, expected, natural) in listOf(Quad(4, "E", 329.63 * 2.0.pow(tun[4] / 1200.0), 329.63), Quad(11, "B", 493.88 * 2.0.pow(tun[11] / 1200.0), 493.88))) {
                val notes = t.clips.flatMap { c -> c.notes.filter { Math.floorMod(it.pitch, 12) == pc }.map { n -> n.copy(start = n.start + c.start) } }
                if (notes.isEmpty()) continue
                // one octave of the note, alone, through the export renderer
                val oct = notes.groupBy { it.pitch }.maxBy { it.value.size }.key
                val only = notes.filter { it.pitch == oct }
                val clip = studio.nigun.model.Clip("m", studio.nigun.model.ClipKind.MIDI, 0, only.maxOf { it.end } + 960,
                    notes = only.mapIndexed { k, n -> n.copy(start = k * 1920L, length = 1800) })
                val solo = p.copy(tracks = listOf(t.copy(clips = listOf(clip.copy(length = only.size * 1920L + 960)))))
                val wav = File(h.app.cacheDir, "rast-$pc.wav")
                NativeEngine.nativeRenderWav(SnapshotEncoder.encode(solo), wav.path, 0, solo.contentEnd(), -1, false, 0.5f, 16)
                val x = readWav16(wav)
                val k = 2.0.pow((oct - (if (pc == 4) 64 else 71)) / 12.0)
                var best = 0.0; var bestHz = 0.0; var f = natural * k * 0.955
                while (f < natural * k * 1.02) { val v = tone(x, f); if (v > best) { best = v; bestHz = f }; f += 0.02 * k }
                val cents = 1200 * kotlin.math.ln(bestHz / (expected * k)) / kotlin.math.ln(2.0)
                report(String.format("Rast %s plays %s%d at %.2f Hz: %.1f cents from the half-flat (%.2f Hz), %.1f cents below natural",
                    t.name, name, oct / 12 - 1, bestHz, cents, expected * k, 1200 * kotlin.math.ln(natural * k / bestHz) / kotlin.math.ln(2.0)))
                // ensemble strings and the qanun's paired courses are detuned a few cents on purpose
                assertTrue("${t.name} $name half-flat: ${"%.1f".format(cents)} cents", kotlin.math.abs(cents) < 15)
                measured++
            }
        }
        assertTrue("the band played E or B in Rast", measured > 0)
    }
    private data class Quad(val a: Int, val b: String, val c: Double, val d: Double)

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
