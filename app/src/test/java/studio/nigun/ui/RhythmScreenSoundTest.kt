package studio.nigun.ui

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import studio.nigun.audio.NativeEngine
import studio.nigun.model.TrackType
import studio.nigun.rhythm.Dn
import studio.nigun.rhythm.RhythmLibrary
import studio.nigun.rhythm.RhythmPreview
import studio.nigun.ui.screens.RhythmScreen
import studio.nigun.ui.theme.NigunTheme

/**
 * From the finger to the sound: the real RhythmScreen drives the real view model, audio controller,
 * JNI and C++ engine (host build). The test plays the audio thread's role and reads the engine's
 * own per-track peak meters every 10 ms block.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class RhythmScreenSoundTest {
    @get:Rule val compose = createComposeRule()

    init { RhythmPreview.livePlayhead = false }

    private class Block(val startTick: Double, val endTick: Double, val peaks: FloatArray)

    /** Renders [seconds] and returns, per 10 ms block, the transport position and every track's peak. */
    private fun record(h: StudioHarness, seconds: Double): List<Block> {
        h.vm.audio.flush()
        val l = FloatArray(480); val r = FloatArray(480)
        val meters = FloatArray(64 * 3 + 7)
        NativeEngine.nativeMeters(meters) // reset
        val out = ArrayList<Block>()
        repeat((seconds * 100).toInt()) {
            val a = h.vm.audio.position
            check(NativeEngine.nativeRenderBlock(l, r, null))
            val b = h.vm.audio.position
            NativeEngine.nativeMeters(meters)
            out += Block(a, b, FloatArray(64) { s -> maxOf(meters[s * 3], meters[s * 3 + 1]) })
        }
        return out
    }

    /** Blocks where the track's peak jumps (a new hit), as transport ticks. */
    private fun onsets(blocks: List<Block>, slot: Int): List<Double> {
        val out = ArrayList<Double>()
        for (i in 1 until blocks.size) {
            val prev = maxOf(blocks[i - 1].peaks[slot], if (i >= 2) blocks[i - 2].peaks[slot] * 0.6f else 0f)
            val cur = blocks[i].peaks[slot]
            if (cur > 0.02f && cur > prev * 1.6f) out += blocks[i].startTick
        }
        return out
    }

    data class Match(val expected: Int, val heard: Int, val detected: Int, val stray: Int, val oldOnly: Int, val oldHeard: Int)

    /**
     * Compares detected onsets (10 ms blocks) with the note times the engine should be playing.
     * Ticks are folded into the loop. `old` are times of a pattern that should NOT be heard.
     */
    private fun matchOnsets(blocks: List<Block>, slot: Int, want: List<Long>, old: List<Long>, loopEnd: Long): Match {
        val l = loopEnd.toDouble()
        fun contains(b: Block, t: Long): Boolean {
            val x = t.toDouble() % l
            return if (b.endTick >= b.startTick) x >= b.startTick && x < b.endTick else x >= b.startTick || x < b.endTick
        }
        val wantSet = want.map { it % loopEnd }.distinct()
        val expected = blocks.indices.filter { i -> i in 2 until blocks.size - 2 && wantSet.any { contains(blocks[i], it) } }
        val got = onsets(blocks, slot).let { ticks -> blocks.indices.filter { blocks[it].startTick in ticks } }
        fun nearAny(i: Int, set: List<Int>, d: Int) = set.any { kotlin.math.abs(it - i) <= d }
        val oldOnly = blocks.indices.filter { i -> i in 2 until blocks.size - 2 && old.any { contains(blocks[i], it % loopEnd) } && !nearAny(i, expected, 4) }
        return Match(expected.size, expected.count { nearAny(it, got, 2) }, got.size, got.count { !nearAny(it, expected, 2) },
            oldOnly.size, oldOnly.count { nearAny(it, got, 1) })
    }

    @Test fun previewIsHeardOverTheSongSwapsLiveAndApplyWritesTheClip() {
        val h = StudioHarness()
        val vm = h.vm
        compose.setContent { NigunTheme(dark = true) { RhythmScreen(vm) } }
        compose.waitForIdle()
        val drums = h.project.tracks.first { it.type == TrackType.DRUMS }
        val others = h.project.tracks.filter { it.id != drums.id }.map { it.slot }
        val originalNotes = drums.clips.first().notes

        h.playFromStart()
        record(h, 1.0)
        assertTrue(vm.audio.playing)

        // ---- preview Malfuf from the search results while the demo plays. Round 5: Main A plays a soft ka on
        // every free eighth by default, which lands on the demo's own strokes too; the check below needs strokes
        // only the demo has, so the preview plays malfuf's bare skeleton (the player's switch, reset at the end)
        studio.nigun.rhythm.RhythmLayers.set("malfuf", "ka", false)
        compose.onNodeWithTag("rhythm_search").performTextInput("malfuf")
        compose.waitForIdle()
        compose.onNodeWithTag("rhythm_preview_malfuf").performScrollTo().performClick()
        compose.waitForIdle()
        val malfuf = RhythmLibrary.byId("malfuf")!!
        assertEquals("malfuf", RhythmPreview.of(vm).state.value?.rhythmId)
        assertTrue("transport kept playing when the preview started", vm.audio.playing)

        val blocks = record(h, 6.0)
        val loopEnd = h.project.loopEnd
        // what the engine was told to play on the drum track (absolute ticks, folded into the loop)
        val playedNotes = vm.audio.overlay!!.invoke(vm.project.value!!).track(drums.id)!!.clips.single().notes
        val check = matchOnsets(blocks, drums.slot, playedNotes.map { it.start }, originalNotes.map { it.start }, loopEnd)
        println("preview: $check")
        assertTrue("malfuf onsets heard on the drum track: $check", check.heard >= check.expected * 0.85 && check.expected >= 8)
        assertTrue("no other drum pattern on the track: $check", check.stray <= check.detected * 0.1)
        assertTrue("the demo's own drum hits are gone: $check", check.oldHeard <= check.oldOnly * 0.1 && check.oldOnly >= 4)
        // the rest of the band kept playing through the preview
        for (s in others) assertTrue("track slot $s audible during preview", blocks.maxOf { it.peaks[s] } > 0.003f)
        // the transport never stopped: position always advanced (or wrapped at the loop end)
        assertTrue(blocks.all { it.endTick > it.startTick || it.endTick < it.startTick - loopEnd / 2.0 })
        assertTrue(vm.audio.playing)
        // the saved project was not touched by the preview
        assertEquals(originalNotes, vm.project.value!!.track(drums.id)!!.clips.first().notes)

        studio.nigun.rhythm.RhythmLayers.set("malfuf", "ka", null)   // back to the default for the rest

        // ---- swap to another rhythm without stopping: Maqsum
        RhythmPreview.of(vm).filter.value = RhythmLibrary.Filter(query = "maqsum")
        compose.waitForIdle()
        compose.onNodeWithTag("rhythm_preview_maqsum").performScrollTo().performClick()
        compose.waitForIdle()
        val b2 = record(h, 3.0)
        assertTrue(vm.audio.playing)
        assertTrue(b2.all { it.endTick > it.startTick || it.endTick < it.startTick - loopEnd / 2.0 })
        val maqsumNotes = vm.audio.overlay!!.invoke(vm.project.value!!).track(drums.id)!!.clips.single().notes
        assertTrue(maqsumNotes.any { it.pitch == Dn.DOUM } && maqsumNotes.count { it.pitch == Dn.TEK } > maqsumNotes.count { it.pitch == Dn.DOUM })

        // ---- Apply (replace the drum clip) while playing
        RhythmPreview.of(vm).filter.value = RhythmLibrary.Filter(query = "malfuf")
        compose.waitForIdle()
        RhythmPreview.of(vm).expandedId.value = "malfuf"
        compose.waitForIdle()
        compose.onNodeWithTag("rhythm_apply_malfuf").performScrollTo().performClick()
        compose.waitForIdle()
        assertTrue("still playing after Apply", vm.audio.playing)
        assertEquals(null, RhythmPreview.of(vm).state.value)
        assertEquals(null, vm.audio.overlay)
        val clip = vm.project.value!!.track(drums.id)!!.clips.first()
        assertEquals(malfuf.notes(malfuf.main), clip.notes)
        assertEquals(malfuf.cycleTicks(), clip.loopLength)
        vm.saveNow()
        val saved = vm.repo.load(vm.project.value!!.id)
        assertEquals("saved project has the rhythm", malfuf.notes(malfuf.main), saved.track(drums.id)!!.clips.first().notes)
        // and the applied clip is what sounds now
        val b3 = record(h, 3.0)
        val appliedTicks = run {
            val c = clip; val out = ArrayList<Long>()
            var t = c.start
            while (t < c.end) { c.notes.forEach { n -> if (t + n.start < c.end) out += t + n.start }; t += c.loopLength }
            out
        }
        val check3 = matchOnsets(b3, drums.slot, appliedTicks, emptyList(), loopEnd)
        println("after apply: $check3")
        assertTrue("applied rhythm heard: $check3", check3.heard >= check3.expected * 0.85 && check3.stray <= check3.detected * 0.1)
        // one undo restores the demo groove
        vm.undo()
        assertEquals(originalNotes, vm.project.value!!.track(drums.id)!!.clips.first().notes)
    }

    @Test fun previewFromStoppedStartsAndEndsTheTransport() {
        val h = StudioHarness()
        val vm = h.vm
        vm.audio.stopTransport(); h.render(0.05) // the native engine is shared by every test in this JVM
        compose.setContent { NigunTheme(dark = false) { RhythmScreen(vm) } }
        compose.waitForIdle()
        assertFalse(vm.audio.playing)
        RhythmPreview.of(vm).filter.value = RhythmLibrary.Filter(query = "baladi")
        compose.waitForIdle()
        compose.onNodeWithTag("rhythm_preview_baladi").performScrollTo().performClick()
        compose.waitForIdle()
        h.render(0.05)
        assertTrue("preview started playback", vm.audio.playing)
        val blocks = record(h, 2.0)
        val drums = h.project.tracks.first { it.type == TrackType.DRUMS }
        assertTrue("baladi audible: ${blocks.maxOf { it.peaks[drums.slot] }}", blocks.maxOf { it.peaks[drums.slot] } > 0.02f)
        compose.onNodeWithTag("rhythm_preview_baladi").performClick() // tap again = stop
        compose.waitForIdle()
        h.render(0.05)
        assertFalse("preview stopped what it started", vm.audio.playing)
        assertEquals(null, vm.audio.overlay)
    }
}
