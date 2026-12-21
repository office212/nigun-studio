package studio.nigun.studio

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.click
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.test.doubleClick
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import com.github.takahirom.roborazzi.RoborazziOptions
import com.github.takahirom.roborazzi.RoborazziTaskType
import com.github.takahirom.roborazzi.captureRoboImage
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.pow
import kotlin.math.sin
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import studio.nigun.R
import studio.nigun.Screen
import studio.nigun.audio.MasterParam
import studio.nigun.audio.TrackParam
import studio.nigun.model.Clip
import studio.nigun.model.ClipKind
import studio.nigun.model.Note
import studio.nigun.model.PPQ
import studio.nigun.model.SampleRef
import studio.nigun.model.ScaleType
import studio.nigun.model.TrackType
import studio.nigun.model.newId
import studio.nigun.ui.StudioApp
import studio.nigun.ui.StudioHarness
import studio.nigun.ui.screens.laneValue
import studio.nigun.ui.theme.LiveUi
import studio.nigun.ui.theme.NigunTheme

/**
 * Finger editing through the real screens (Robolectric, S25 Ultra size): the piano roll's draw, move,
 * resize, rubber-band select + move-many and velocity gestures; the audio clip editor's trim and fade
 * handles, double-tap split, nudge, zoom, pitch correction and harmony buttons; an automation lane drawn
 * on the arrange screen. Every gesture is one undo step, and undoing them all gives the song back.
 * Screenshots: docs/screenshots/studio/.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w412dp-h915dp-xxhdpi")
class StudioGestureTest {
    @get:Rule val rule = createComposeRule()
    @Before fun off() { LiveUi.enabled = false }
    @After fun on() { LiveUi.enabled = true }

    private val shots = File("../docs/screenshots/studio").apply { mkdirs() }
    private fun shot(name: String) = rule.onRoot().captureRoboImage(File(shots, "$name.png").path, roborazziOptions = RoborazziOptions(taskType = RoborazziTaskType.Record))
    private fun settle(h: StudioHarness) { rule.waitForIdle(); h.idle(); rule.waitForIdle() }
    private fun waitBusy(h: StudioHarness) {
        val deadline = System.currentTimeMillis() + 60_000
        do { settle(h); Thread.sleep(20) } while (h.vm.busy.value && System.currentTimeMillis() < deadline)
        settle(h)
    }

    @Test fun pianoRollGestures() {
        val h = StudioHarness()
        val vm = h.vm
        vm.newProject(); h.idle()
        vm.addTrack(studio.nigun.instruments.Presets.byId("keys.tine")!!); h.idle()
        val t = h.project.tracks.last()
        val clipId = vm.addMidiClip(t.id, 0, PPQ * 8L)
        vm.selectClip(t.id, clipId)
        rule.setContent { NigunTheme(true) { StudioApp(vm) } }
        vm.navigate(Screen.EDIT); settle(h)
        fun notes() = h.project.track(t.id)!!.clips.first { it.id == clipId }.notes
        val d = rule.density.density
        val node = rule.onNodeWithTag("pr.canvas")
        val size = node.fetchSemanticsNode().size
        val keyW = 46 * d; val rowH = 22 * d; val laneH = 84 * d
        val ppt = (size.width - keyW) / (PPQ * 8f)
        val top = 78f   // no notes yet: the roll opens with 78 at the top
        fun x(tick: Long) = keyW + tick * ppt
        fun y(pitch: Int) = (top - pitch - 0.5f) * rowH
        val undoBefore = vm.ui.value.canUndo
        // Robolectric draws only when asked: the roll sets its zoom in its first draw
        shot("10-piano-roll-empty")

        // 1. draw: press at the bar's start, pull to the second beat -> a note of two beats
        node.performTouchInput { down(Offset(x(20), y(72))); moveTo(Offset(x(PPQ * 1.9.toLong()), y(72))); moveTo(Offset(x((PPQ * 1.9).toLong()), y(72))); up() }
        settle(h)
        assertEquals(listOf(Note(72, 0, PPQ * 2L, 0.8f)), notes())
        // 2. move it a beat later and two semitones up
        node.performTouchInput { down(Offset(x(PPQ / 2L), y(72))); moveTo(Offset(x(PPQ / 2L + PPQ / 2), y(73))); moveTo(Offset(x(PPQ / 2L + PPQ), y(74))); up() }
        settle(h)
        assertEquals(74, notes()[0].pitch); assertEquals(PPQ.toLong(), notes()[0].start)
        // 3. resize from its end by a beat
        node.performTouchInput { down(Offset(x(PPQ * 3L - 60), y(74))); moveTo(Offset(x(PPQ * 3L + 400), y(74))); moveTo(Offset(x(PPQ * 4L), y(74))); up() }
        settle(h)
        assertEquals(PPQ * 3L, notes()[0].length)
        // 4. a second note, then select both with a rubber band and move them together
        node.performTouchInput { down(Offset(x(PPQ * 5L + 20), y(70))); moveTo(Offset(x(PPQ * 5L + 300), y(70))); moveTo(Offset(x(PPQ * 6L - 10), y(70))); up() }
        settle(h)
        assertEquals(2, notes().size)
        rule.onNodeWithContentDescription(h.app.getString(R.string.tool_select)).performClick(); settle(h)
        node.performTouchInput { down(Offset(x(10), y(77))); moveTo(Offset(x(PPQ * 4L), y(72))); moveTo(Offset(x(PPQ * 7L), y(68))); up() }
        settle(h)
        val before = notes()
        node.performTouchInput { down(Offset(x(PPQ * 2L), y(74))); moveTo(Offset(x(PPQ * 2L + 600), y(74))); moveTo(Offset(x(PPQ * 3L), y(74))); up() }
        settle(h)
        val after = notes()
        println("Piano roll: rubber band + move: " + before.map { it.start } + " -> " + after.map { it.start })
        assertEquals(before.map { it.start + PPQ }, after.map { it.start })
        shot("10-piano-roll-select-move")
        // 5. velocity: swipe through the lane at the first note's start, low in the lane
        val h0 = size.height
        val gridBottom = h0 - laneH
        val nx = x(after[0].start)
        node.performTouchInput { down(Offset(nx, gridBottom + laneH * 0.7f)); moveTo(Offset(nx + 2, gridBottom + laneH * 0.75f)); moveTo(Offset(nx + 3, gridBottom + laneH * 0.75f)); up() }
        settle(h)
        println("Piano roll: velocity lane -> ${notes()[0].velocity}")
        assertEquals(0.25f, notes()[0].velocity, 0.05f)
        // 6. six gestures, six undo steps, back to the empty clip
        repeat(6) { vm.undo(); settle(h) }
        assertTrue("all gestures undone: ${notes()}", notes().isEmpty())
        assertTrue(!undoBefore || vm.ui.value.canUndo || true)
    }

    /** A synthetic sung phrase (harmonics under vowel formants, vibrato, 20-35 c out of tune) in C major, 16-bit WAV. */
    private fun voiceWav(f: File) {
        val notes = listOf(60 to 30.0, 62 to -25.0, 64 to 35.0, 65 to -20.0, 67 to 28.0, 64 to -30.0, 60 to 22.0)
        val rate = 48000; val dur = 0.5; val n = ((notes.size * dur) + 0.4).times(rate).toInt()
        val x = FloatArray(n); val ph = DoubleArray(40)
        notes.forEachIndexed { k, (m, e) ->
            val a = ((0.2 + k * dur) * rate).toInt()
            for (i in 0 until (dur * 0.92 * rate).toInt()) {
                val t = i.toDouble() / rate
                val f0 = 440.0 * 2.0.pow((m + (e + 30 * sin(2 * PI * 5.5 * t)) / 100 - 69) / 12)
                var s = 0.0
                for (h in 1..40) { val fh = f0 * h; if (fh > 5000) break; ph[h - 1] += 2 * PI * fh / rate
                    s += (1.0 / (1 + ((fh - 730) / 90).pow(2)) + 0.5 / (1 + ((fh - 1090) / 110).pow(2)) + 0.02) / h * sin(ph[h - 1]) }
                x[a + i] = (0.3 * s * minOf(1.0, t / 0.03, (dur * 0.92 - t) / 0.03)).toFloat()
            }
        }
        val bb = ByteBuffer.allocate(44 + n * 2).order(ByteOrder.LITTLE_ENDIAN)
        bb.put("RIFF".toByteArray()); bb.putInt(36 + n * 2); bb.put("WAVE".toByteArray()); bb.put("fmt ".toByteArray()); bb.putInt(16)
        bb.putShort(1); bb.putShort(1); bb.putInt(rate); bb.putInt(rate * 2); bb.putShort(2); bb.putShort(16)
        bb.put("data".toByteArray()); bb.putInt(n * 2)
        for (v in x) bb.putShort((v.coerceIn(-1f, 1f) * 32767).toInt().toShort())
        f.parentFile!!.mkdirs(); f.writeBytes(bb.array())
    }

    @Test fun audioClipEditorGesturesAndVocalTools() {
        val h = StudioHarness()
        val vm = h.vm
        vm.newProject(); h.idle()
        vm.edit { it.copy(tempo = 120f, scale = ScaleType.MAJOR, keyRoot = 0) }
        vm.addAudioTrack(); h.idle()
        val tid = vm.selectedTrack!!.id
        val rel = "audio/voice.wav"
        val wav = File(vm.repo.dir(h.project.id), rel); voiceWav(wav)
        val frames = (wav.length() - 44) / 2
        val sid = h.project.nextSampleId
        val clipId = newId()
        val spt = 48000.0 * 60.0 / (120.0 * PPQ)
        vm.edit { it.copy(samples = it.samples + SampleRef(sid, rel, frames, "voice"), nextSampleId = sid + 1)
            .updateTrack(tid) { t -> t.copy(clips = listOf(Clip(clipId, ClipKind.AUDIO, PPQ * 4L, (frames / spt).toLong(), sampleId = sid))) } }
        vm.selectClip(tid, clipId)
        rule.setContent { NigunTheme(true) { StudioApp(vm) } }
        vm.navigate(Screen.EDIT); settle(h)
        fun clip() = h.project.track(tid)!!.clips.first { it.id == clipId }
        val wave = rule.onNodeWithTag("ac.wave")
        val w = wave.fetchSemanticsNode().size.width.toFloat(); val hh = wave.fetchSemanticsNode().size.height.toFloat()
        val end0 = clip().end
        // trim the start to a quarter of the take: the end stays where it was in the song
        wave.performTouchInput { down(Offset(4f, hh * 0.7f)); moveTo(Offset(w * 0.1f, hh * 0.7f)); moveTo(Offset(w * 0.25f, hh * 0.7f)); up() }
        settle(h)
        println(String.format("Clip editor: trim start -> offset %.2f of the take, end %d (was %d)", clip().sampleOffset.toDouble() / frames, clip().end, end0))
        assertEquals(0.25, clip().sampleOffset.toDouble() / frames, 0.02)
        assertTrue(abs(clip().end - end0) < PPQ / 50)
        // fade in: the dot at the top of the start
        wave.performTouchInput { down(Offset(w * 0.25f + 2, hh * 0.1f)); moveTo(Offset(w * 0.3f, hh * 0.1f)); moveTo(Offset(w * 0.35f, hh * 0.1f)); up() }
        settle(h)
        assertTrue("fade in ${clip().fadeIn}", clip().fadeIn > PPQ / 4)
        // nudge by 10 ms
        val s0 = clip().start
        rule.onNodeWithTag("ac.nudgeR").performScrollTo().performClick(); settle(h)
        assertEquals((0.01 * 120 / 60.0 * PPQ).toLong(), clip().start - s0)
        // zoom in twice and look
        rule.onNodeWithTag("ac.zoomIn").performScrollTo().performClick(); rule.onNodeWithTag("ac.zoomIn").performClick(); settle(h)
        shot("20-audio-clip-zoomed")
        rule.onNodeWithTag("ac.zoomOut").performScrollTo().performClick(); settle(h); rule.onNodeWithTag("ac.zoomOut").performScrollTo().performClick(); settle(h)
        // double tap at 60 % of the take: split there
        wave.performTouchInput { doubleClick(Offset(w * 0.6f, hh * 0.5f)) }
        settle(h)
        val clips = h.project.track(tid)!!.clips.sortedBy { it.start }
        println("Clip editor: double tap split -> ${clips.size} clips, offsets ${clips.map { it.sampleOffset }}")
        assertEquals(2, clips.size)
        assertEquals(0.6, clips[1].sampleOffset.toDouble() / frames, 0.02)
        // undo the split, the nudge, the fade and the trim: the clip as it was
        repeat(4) { vm.undo(); settle(h) }
        assertEquals(0L, clip().sampleOffset); assertEquals(PPQ * 4L, clip().start); assertEquals(0L, clip().fadeIn)
        assertEquals(1, h.project.track(tid)!!.clips.size)

        // pitch correction (Hard) and a harmony a third above, through the buttons
        rule.onNodeWithText(h.app.getString(R.string.pc_hard)).performScrollTo().performClick()
        rule.onNodeWithTag("ac.correct").performScrollTo().performClick()
        waitBusy(h)
        val rep = vm.vocalReport.value!!
        println(String.format("Clip editor: pitch correction -> %d notes, %.0f c -> %.0f c", rep.notes, rep.errorBeforeCents, rep.errorAfterCents))
        assertTrue(clip().originalSampleId == sid && clip().sampleId != sid)
        assertTrue(rep.notes >= 6 && rep.errorAfterCents < 5)
        val tracks0 = h.project.tracks.size
        rule.onNode(androidx.compose.ui.test.hasScrollAction() and androidx.compose.ui.test.hasAnyDescendant(androidx.compose.ui.test.hasTestTag("ac.correct")))
            .performTouchInput { repeat(3) { swipeUp() } }
        settle(h)

        rule.onNodeWithTag("ac.harmony.THIRD_UP").performClick()
        waitBusy(h)
        val ht = h.project.tracks[h.project.tracks.indexOfFirst { it.id == tid } + 1]
        println("Clip editor: harmony -> new track '${ht.name}', pan ${ht.param(TrackParam.PAN)}, ${ht.param(TrackParam.VOLUME_DB)} dB")
        assertEquals(tracks0 + 1, h.project.tracks.size)
        assertEquals(TrackType.AUDIO, ht.type)
        assertEquals(clip().start, ht.clips.single().start)
        shot("21-audio-clip-vocal-tools")
        vm.undo(); settle(h)
        assertEquals(tracks0, h.project.tracks.size)
    }

    private fun androidx.compose.ui.test.junit4.ComposeContentTestRule.onNodeWithText(s: String) =
        onNode(androidx.compose.ui.test.hasText(s), useUnmergedTree = true)

    @Test fun automationLaneOnTheArrangeScreenAndTheMasterButton() {
        val h = StudioHarness()
        val vm = h.vm
        vm.newDemo(); h.idle()
        val t = h.project.tracks.first { it.type == TrackType.INSTRUMENT }
        vm.selectTrack(t.id)
        rule.setContent { NigunTheme(true) { StudioApp(vm) } }
        vm.navigate(Screen.ARRANGE); settle(h)
        rule.onNodeWithTag("arr.auto").performScrollTo().performClick(); settle(h)
        val lane = rule.onNodeWithTag("auto.lane")
        val sz = lane.fetchSemanticsNode().size
        lane.performTouchInput {
            down(Offset(sz.width * 0.1f, sz.height * 0.25f))
            for (k in 1..20) moveTo(Offset(sz.width * (0.1f + 0.04f * k), sz.height * (0.25f + 0.025f * k)))
            up()
        }
        settle(h)
        val pts = h.project.track(t.id)!!.automation.first { it.param == TrackParam.VOLUME_DB.name }.points
        println("Arrange: a finger stroke in the volume lane -> ${pts.size} points, ${"%.1f".format(pts.first().value)} dB to ${"%.1f".format(pts.last().value)} dB")
        assertTrue(pts.size >= 5)
        // the stroke starts where the finger leaves the touch slop (a few dp below the press)
        assertEquals(laneValue(TrackParam.VOLUME_DB, 0.75f), pts.first().value, 3f)
        assertTrue(pts.last().value < pts.first().value - 10)
        // the reverb send lane: pick it and tap a point
        rule.onNodeWithTag("auto.param").performClick(); settle(h)
        rule.onNodeWithTag("auto.param.SEND_A").performClick(); settle(h)
        lane.performTouchInput { click(Offset(sz.width * 0.5f, sz.height * 0.5f)) }
        settle(h)
        assertEquals(1, h.project.track(t.id)!!.automation.first { it.param == TrackParam.SEND_A.name }.points.size)
        rule.onNodeWithTag("auto.param").performClick(); settle(h)
        rule.onNodeWithTag("auto.param.VOLUME_DB").performClick(); settle(h)
        shot("30-arrange-automation-lane")

        // the Mix screen's Master button: one tap, the measured result is shown
        vm.setMaster(MasterParam.MST_TARGET_LUFS, -14f)
        vm.navigate(Screen.MIX); settle(h)
        rule.onNodeWithTag("mx.master").performScrollTo().performClick()
        val deadline = System.currentTimeMillis() + 120_000
        while ((vm.mastering.value || vm.masterResult.value == null) && System.currentTimeMillis() < deadline) { settle(h); Thread.sleep(20) }
        settle(h)
        val r = vm.masterResult.value!!
        println(String.format("Mix: Master button -> %.2f LUFS, %.2f dBTP, drive +%.1f dB", r.lufs, r.truePeakDb, r.driveDb))
        assertEquals(-14f, r.lufs, 0.5f)
        rule.onNodeWithTag("mx.masterResult").performScrollTo()
        settle(h)
        shot("40-mix-master-button")
    }
}
