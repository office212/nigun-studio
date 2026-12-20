package studio.nigun.ui.perform

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.dp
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
import studio.nigun.arranger.ArrangerControllerImpl
import studio.nigun.arranger.BandStyle
import studio.nigun.arranger.ChordMode
import studio.nigun.arranger.PartRole
import studio.nigun.arranger.StyleGroup
import studio.nigun.arranger.StyleLibrary
import studio.nigun.audio.NativeEngine
import studio.nigun.model.ScaleType
import studio.nigun.ui.StudioHarness
import studio.nigun.ui.StudioHarness.Companion.rms
import studio.nigun.ui.theme.C
import studio.nigun.ui.theme.LiveUi
import studio.nigun.ui.theme.NigunTheme

/**
 * The chord buttons through the real stack (Compose pad -> PerformController/arranger -> JNI -> engine,
 * audio rendered by the engine's own callback): taps on the beat switch the band with no gap, the band's
 * bass and chord parts move to the new roots, in western styles and in a maqam (takht in Rast), and the
 * taps land in the project's chord track while recording. Screenshots: docs/screenshots/chordpad/.
 */
@RunWith(RobolectricTestRunner::class) @GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w891dp-h412dp-land-xxxhdpi")
class ChordPadTest {
    @get:Rule val rule = createComposeRule()
    private lateinit var h: StudioHarness
    private val arr get() = h.vm.arranger as ArrangerControllerImpl
    private val out = File("../docs/screenshots/chordpad").apply { mkdirs() }
    private fun report(s: String) = println("  $s")

    @After fun cleanUp() {
        if (::h.isInitialized) {
            NativeEngine.nativeArrCommand(ArrangerApi.CMD_STOP, 0, 0)
            NativeEngine.nativeArrCommand(ArrangerApi.CMD_TUNE_CLEAR, 0, 0)
            NativeEngine.nativeLive(NativeEngine.LIVE_ALL_OFF, 0, 0, 0f)
            h.render(0.1)
            h.vm.audio.stop()
        }
        ChordPadLogic.maqamView = null
        LiveUi.enabled = true
    }

    private fun open(vertical: Boolean = false) {
        LiveUi.enabled = false
        h = StudioHarness()
        rule.setContent { NigunTheme(true) { ChordPad(h.vm, vertical, Modifier.fillMaxWidth()) } }
        rule.waitForIdle()
    }

    private fun state(): IntArray = IntArray(16).also { NativeEngine.nativeArrState(it) }

    /** Renders in 10 ms steps until the band's bar counter moves on (the next "one"); returns the audio. */
    private fun renderToNextBar(maxSeconds: Double = 8.0): FloatArray {
        val outA = ArrayList<FloatArray>()
        val bar0 = state()[ArrangerApi.ST_BAR]
        var t = 0.0
        while (t < maxSeconds) {
            outA += h.render(0.01).first
            t += 0.01
            if (state()[ArrangerApi.ST_BAR] != bar0) break
        }
        return outA.fold(FloatArray(0)) { a, b -> a + b }
    }

    /** 10 ms windows: the longest run of (near) silence, in ms */
    private fun longestSilenceMs(x: FloatArray, threshold: Double = 1e-4): Int {
        val w = 480; var run = 0; var best = 0
        for (i in 0 until x.size / w) { if (rms(x, i * w, (i + 1) * w) < threshold) { run++; best = maxOf(best, run) } else run = 0 }
        return best * 10
    }

    private val names = "C C# D Eb E F F# G Ab A Bb B".split(' ')

    private fun tap(tag: String) {
        rule.onNodeWithTag("pad.$tag").performScrollTo().performClick()
        rule.waitForIdle()
    }

    private data class Step(val tag: String, val root: Int, val tones: Set<Int>)
    private data class Window(val step: Step, val tapTick: Long, val range: LongRange)

    /**
     * Records a take: Start, then each step's button tapped on a bar line ("on the beat"), two bars each.
     * Returns the audio from the first tap on, the windows, and the take's new tracks.
     */
    private fun playTake(style: BandStyle, steps: List<Step>, bars: Int = 2): Triple<FloatArray, List<Window>, List<studio.nigun.model.Track>> {
        val before = h.project.tracks.size
        h.vm.perform.toggleRecord(); h.idle()
        h.vm.perform.start(intro = false); h.idle()
        h.render(0.3)
        renderToNextBar()
        val audio = ArrayList<FloatArray>()
        val windows = ArrayList<Window>()
        for (s in steps) {
            val tapTick = h.vm.audio.position.toLong()
            tap(s.tag)
            arr.refreshState(); h.idle()
            assertEquals("${style.id} ${s.tag}: the band runs", 1, state()[ArrangerApi.ST_RUNNING])
            val from = h.vm.audio.position.toLong()
            // the UI's state polling is off in tests: read the band's state after each bar, as the poll would
            repeat(bars) { audio += renderToNextBar(); arr.refreshState(); h.idle() }
            windows += Window(s, tapTick, from until h.vm.audio.position.toLong())
        }
        h.vm.perform.toggleRecord(); h.idle()
        h.vm.perform.stop(false); h.render(0.3); h.idle()
        return Triple(audio.fold(FloatArray(0)) { a, b -> a + b }, windows, h.project.tracks.drop(before))
    }

    private fun notesOf(t: studio.nigun.model.Track) = t.clips.flatMap { c -> c.notes.map { n -> (c.start + n.start) to Math.floorMod(n.pitch, 12) } }

    /** Asserts that the [role] parts' notes in each window are mostly on the step's chord tones, and the root is played. */
    private fun checkParts(style: BandStyle, tracks: List<studio.nigun.model.Track>, windows: List<Window>, role: PartRole, minShare: Double): String {
        val presets = style.parts.filter { it.role == role }.map { it.presetId }.toSet()
        val ts = tracks.filter { it.presetId in presets }
        if (ts.isEmpty()) return "$role: none"
        val played = ts.flatMap { notesOf(it) }
        val seen = ArrayList<String>()
        for (w in windows) {
            // skip the first 16th after the switch (notes struck just before the tap ring into it)
            val inWin = played.filter { it.first in (w.range.first + 120) until w.range.last }.map { it.second }
            val share = inWin.count { it in w.step.tones }.toDouble() / maxOf(1, inWin.size)
            seen += "${w.step.tag}: ${inWin.groupingBy { names[it] }.eachCount().entries.sortedByDescending { it.value }.joinToString(" ") { "${it.key}x${it.value}" }} (${(share * 100).toInt()}% chord tones)"
            assertTrue("${style.id} $role follows ${w.step.tag}: $inWin", inWin.isNotEmpty() && w.step.root in inWin && share >= minShare)
        }
        return "$role: " + seen.joinToString("; ")
    }

    private fun major(r: Int) = setOf(r, (r + 4) % 12, (r + 7) % 12)

    private fun westernTake(style: BandStyle) {
        h.vm.perform.selectStyle(style.id)
        h.vm.setKey(0, ScaleType.MAJOR)
        h.idle()
        assertEquals("a new install: the keyboard is all melody, the pad steers the band", ChordMode.OFF, arr.ui.value.chordMode)
        val steps = listOf(Step("C", 0, major(0)), Step("F", 5, major(5)), Step("G", 7, major(7)))
        val (audio, windows, tracks) = playTake(style, steps)
        val gap = longestSilenceMs(audio)
        report(String.format("%s: %d bars from the first tap, longest silence %d ms", style.id, windows.size * 2, gap))
        assertTrue("${style.id}: no gap when the chords change ($gap ms)", gap <= 10)
        report(checkParts(style, tracks, windows, PartRole.BASS, 0.6))
        report(checkParts(style, tracks, windows, PartRole.CHORD, 0.75))
        // the chord track: one mark per tap, at the song tick where the band switched
        val marks = h.project.chordTrack.marks
        report("chord track: " + marks.joinToString { "${names[it.root]}${it.type}@${it.tick}" } + "; taps at " + windows.joinToString { it.tapTick.toString() })
        assertEquals(listOf(0, 5, 7), marks.map { it.root })
        assertEquals(windows.map { it.tapTick }, marks.map { it.tick })
        assertTrue("the take is kept for re-arranging", h.project.chordTrack.takes.single().styleId == style.id)
    }

    @Test fun padSwitchesThePopBandOnTheBeatWithoutAGap() {
        open()
        westernTake(StyleLibrary.byId("pop.8beat")!!)
    }

    @Test fun padSwitchesTheHasidicBandOnTheBeatWithoutAGap() {
        open()
        westernTake(StyleLibrary.all.first { it.group == StyleGroup.HASIDIC && !it.rubato && it.parts.any { p -> p.role == PartRole.BASS } })
    }

    @Test fun maqamPadMovesTheTakhtTonicGhammazAndModulates() {
        open()
        val id = StyleLibrary.inMaqam("takht.classic", "rast") ?: error("no takht in Rast")
        h.vm.setKey(0, ScaleType.MAQAM_RAST); h.idle()
        h.vm.perform.selectStyle(id); h.idle()
        val style = arr.style!!
        report("style ${style.id}: " + style.parts.joinToString { "${it.role}:${it.presetId}" })
        assertTrue("the takht pad is the maqam pad", ChordPadLogic.isMaqam(h.vm))
        rule.waitForIdle()
        val target = h.vm.perform.modulationSuggestions().first { it.id == "bayati" }
        val steps = listOf(Step("maqam.tonic", 0, setOf(0, 7)), Step("maqam.ghammaz", 7, setOf(7, 2)), Step("mod.${target.id}", 2, setOf(2, 9)))
        val (audio, windows, tracks) = playTake(style, steps, bars = 3)
        val gap = longestSilenceMs(audio)
        report(String.format("takht Rast: tonic -> ghammaz -> %s, longest silence %d ms; maqam now %s on %s", target.id, gap, h.project.scale, names[h.project.keyRoot]))
        assertTrue("the band never stops ($gap ms)", gap <= 10)
        assertEquals("the band landed in the new maqam", ScaleType.MAQAM_BAYATI, h.project.scale)
        assertEquals(2, h.project.keyRoot)
        // the modulation lands on the next bar line: its window starts one bar later
        val mod = windows.last()
        val landed = h.project.chordTrack.marks.first { it.maqam == target.id }
        val bar = h.project.barTicks
        assertEquals("the modulation lands on a bar line", 0L, Math.floorMod(landed.tick - windows.first().tapTick, bar))
        val ws = windows.dropLast(1) + mod.copy(range = landed.tick until mod.range.last)
        // the bass (cello) and the drone sit on the new centre, time-weighted and clipped to each window
        for (role in listOf(PartRole.BASS, PartRole.PAD)) {
            val presets = style.parts.filter { it.role == role }.map { it.presetId }.toSet()
            val notes = tracks.filter { it.presetId in presets }.flatMap { t -> t.clips.flatMap { c -> c.notes.map { n -> Triple(c.start + n.start, c.start + n.end, Math.floorMod(n.pitch, 12)) } } }
            for (w in ws) {
                val from = w.range.first + 120; val to = w.range.last
                val dur = HashMap<Int, Long>()
                for ((s0, e0, pc) in notes) { val d = minOf(e0, to) - maxOf(s0, from); if (d > 0) dur[pc] = (dur[pc] ?: 0L) + d }
                val top = dur.maxByOrNull { it.value }?.key
                report("${w.step.tag} $role: " + dur.entries.sortedByDescending { it.value }.joinToString(" ") { "${names[it.key]} ${it.value * 100 / maxOf(1L, dur.values.sum())}%" })
                // the bass rests on the centre most; the drone holds the centre with its fifth (about half each)
                if (role == PartRole.BASS) assertEquals("${w.step.tag}: the bass centres on ${names[w.step.root]}", w.step.root, top)
                else assertTrue("${w.step.tag}: the drone holds ${names[w.step.root]}", (dur[w.step.root] ?: 0L) >= 0.4 * dur.values.sum())
            }
        }
        report("chord track: " + h.project.chordTrack.marks.joinToString { "${names[it.root]}${it.type}${it.maqam?.let { m -> "->$m" } ?: ""}@${it.tick}" })
        assertEquals(listOf(0, 7, 2), h.project.chordTrack.marks.map { it.root })
    }

    @Test fun padChordsAreRecordedAndTheChordTrackCanBeEditedAndReplayed() {
        open()
        val style = StyleLibrary.byId("pop.8beat")!!
        h.vm.perform.selectStyle(style.id); h.vm.setKey(0, ScaleType.MAJOR); h.idle()
        val (_, windows, tracks) = playTake(style, listOf(Step("C", 0, major(0)), Step("F", 5, major(5)), Step("G", 7, major(7))))
        val ct = h.project.chordTrack
        val take = ct.takes.single()
        assertEquals("the take's band parts are linked to their tracks", tracks.filter { t -> style.parts.any { it.presetId == t.presetId } }.map { it.id }.toSet(), take.parts.values.toSet())
        // edit: F becomes Am, then the band is arranged again from the chord track
        val edited = ct.marks.map { if (it.root == 5) it.copy(root = 9, type = "MIN") else it }
        h.vm.setChordMarks(edited)
        assertEquals(1, h.vm.rearrangeBandFromChords())
        val bassTrack = h.project.track(take.parts.entries.first { style.parts[it.key].role == PartRole.BASS }.value)!!
        val w = windows[1]
        val inWin = notesOf(bassTrack).filter { it.first in (w.range.first + 120) until w.range.last }.map { it.second }
        report("after editing F -> Am: bass ${inWin.map { names[it] }}")
        assertTrue("the band follows the edited chord track", 9 in inWin && inWin.count { it in setOf(9, 0, 4) } >= inWin.size * 0.6)
        // the project round-trips through its file format with the chord track
        val json = studio.nigun.data.ProjectIo.toJson(h.project)
        assertEquals(h.project.chordTrack, studio.nigun.data.ProjectIo.fromJson(json).chordTrack)
        // an older project file without a chord track still loads (empty)
        val obj = kotlinx.serialization.json.Json.parseToJsonElement(json) as kotlinx.serialization.json.JsonObject
        val old = studio.nigun.data.ProjectIo.fromJson(kotlinx.serialization.json.JsonObject(obj - "chordTrack").toString())
        assertTrue("an older file loads with an empty chord track", old.chordTrack.marks.isEmpty() && old.tracks.size == h.project.tracks.size)
    }

    @Test fun existingLeftHandPlayersKeepFingeredChords() {
        LiveUi.enabled = false
        h = StudioHarness()
        h.vm.prefs.chordMode = null
        h.vm.prefs.performStyle = "pop.8beat"     // an install used before round 5
        assertEquals(ChordMode.FINGERED, ArrangerControllerImpl.initialChordMode(h.vm.prefs))
        h.vm.prefs.chordMode = null; h.vm.prefs.performStyle = null; h.vm.prefs.onboardingDone = false
        assertEquals(ChordMode.OFF, ArrangerControllerImpl.initialChordMode(h.vm.prefs))
        // a scene's mode is for the moment; the player's own choice stays
        h.vm.arranger.setChordMode(ChordMode.FINGERED)
        h.vm.perform.applyScene(Scenes.builtIn.first { it.id == "scene.dabke" }); h.idle()
        assertEquals(ChordMode.OFF, h.vm.arranger.ui.value.chordMode)
        h.vm.perform.applyScene(Scenes.builtIn.first { it.id == "scene.pop" }); h.idle()
        assertEquals(ChordMode.FINGERED, h.vm.arranger.ui.value.chordMode)
        h.vm.perform.stop(false)
    }

    // ------------------------------------------------------------------ screenshots (S25 Ultra size)
    private fun screen(vertical: Boolean, setup: () -> Unit, name: String, tapTag: String?) {
        LiveUi.enabled = false
        h = StudioHarness()
        setup()
        rule.setContent {
            NigunTheme(true) {
                if (vertical) Row(Modifier.fillMaxSize().background(C.bg)) {
                    ChordPad(h.vm, true, Modifier.width(236.dp).fillMaxHeight())
                    Box(Modifier.weight(1f).fillMaxHeight().background(C.surface), contentAlignment = Alignment.Center) { Text("keyboard", color = C.text3) }
                } else Column(Modifier.fillMaxSize().background(C.bg)) {
                    ChordPad(h.vm, false, Modifier.fillMaxWidth())
                    Box(Modifier.weight(1f).fillMaxWidth().background(C.surface), contentAlignment = Alignment.Center) { Text("keyboard", color = C.text3) }
                }
            }
        }
        rule.waitForIdle()
        tapTag?.let { tap(it) }
        rule.waitForIdle()
        rule.onRoot().captureRoboImage(File(out, "$name.png").path, roborazziOptions = RoborazziOptions(taskType = RoborazziTaskType.Record))
    }
    private val western = { h.vm.perform.selectStyle("pop.8beat"); h.vm.setKey(0, ScaleType.MAJOR); h.idle() }
    private val maqam = { h.vm.setKey(0, ScaleType.MAQAM_RAST); h.idle(); h.vm.perform.selectStyle(StyleLibrary.inMaqam("takht.classic", "rast")!!); h.idle() }

    @Config(qualifiers = "w412dp-h891dp-port-xxxhdpi") @Test fun shotWesternPortrait() = screen(false, western, "western-portrait-en", "G")
    @Config(qualifiers = "he-w891dp-h412dp-land-xxxhdpi") @Test fun shotWesternLandscape() = screen(true, western, "western-landscape-he", "G")
    @Config(qualifiers = "he-w412dp-h891dp-port-xxxhdpi") @Test fun shotMaqamPortrait() = screen(false, maqam, "maqam-portrait-he", "maqam.tonic")
    @Config(qualifiers = "w891dp-h412dp-land-xxxhdpi") @Test fun shotMaqamLandscape() = screen(true, maqam, "maqam-landscape-en", "maqam.tonic")
}
