package studio.nigun.rhythm

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import studio.nigun.model.Clip
import studio.nigun.model.ClipKind
import studio.nigun.model.DemoProject
import studio.nigun.model.Note
import studio.nigun.model.PPQ
import studio.nigun.model.TrackType

class RhythmOpsTest {
    private val demo = DemoProject.build(false)
    private val drums = demo.tracks.first { it.type == TrackType.DRUMS }

    @Test fun replaceWritesTheGrooveAsALoopingClip() {
        val r = RhythmLibrary.byId("saidi")!!
        val res = RhythmOps.apply(demo, r, r.mains[1], RhythmOps.Options(), drums.id, null, 0, false)!!
        val c = res.project.track(drums.id)!!.clips.single()
        assertEquals(r.notes(r.mains[1]), c.notes)
        assertEquals(r.cycleTicks(), c.loopLength)
        assertEquals(drums.clips.single().length, c.length)
        assertEquals(demo.tempo, res.project.tempo)              // tempo untouched unless asked
    }

    @Test fun addAtPlayheadTrimsWhatWasThereAndKeepsTheRest() {
        val r = RhythmLibrary.byId("aqsaq")!!   // 9/8 in a 4/4 song
        val playhead = demo.barTicks * 2 + PPQ   // inside bar 3
        val res = RhythmOps.apply(demo, r, r.main, RhythmOps.Options(mode = RhythmOps.Mode.ADD_AT_PLAYHEAD, bars = 2), drums.id, null, playhead, false)!!
        val clips = res.project.track(drums.id)!!.clips.sortedBy { it.start }
        val added = clips.first { it.id == res.clipId }
        assertEquals(demo.barTicks * 2, added.start)
        assertEquals(0L, added.length % r.cycleTicks())
        assertTrue(added.length >= demo.barTicks * 2)
        // no two clips overlap, and the original groove survives before and after
        for (i in 1 until clips.size) assertTrue(clips[i].start >= clips[i - 1].end)
        assertTrue(clips.any { it.start == 0L && it.end == added.start })
        val after = clips.last()
        assertEquals(drums.clips.single().end, after.end)
        // the remainder still plays the demo's notes at the same absolute times
        val orig = drums.clips.single()
        val origAbs = orig.notes.map { it.start }.filter { it >= after.start }.toSet()
        val afterAbs = after.notes.map { after.start + it.start }.filter { it < after.end }.toSet()
        assertEquals(origAbs, afterAbs)
    }

    @Test fun introAndFillAreWrittenOutAndTempoMeterKitOnRequest() {
        val r = RhythmLibrary.byId("dawr_hindi")!!
        val res = RhythmOps.apply(demo, r, r.main, RhythmOps.Options(intro = true, fill = true, tempo = true, meter = true, kit = true), drums.id, null, 0, true)!!
        val p = res.project
        assertEquals(r.tempo.toFloat(), p.tempo)
        assertEquals(7, p.timeSigNum); assertEquals(8, p.timeSigDen)
        val t = p.track(drums.id)!!
        assertEquals(r.kit, t.presetId)
        val c = t.clips.single()
        assertEquals(c.length, c.loopLength)                    // written out, not looped
        val intro = r.notes(r.parts(PartKind.INTRO).first())
        assertTrue(intro.all { n -> c.notes.any { it.pitch == n.pitch && it.start == n.start } })
        val fill = r.notes(r.parts(PartKind.FILL).first())
        val fillStart = c.length - r.cycleTicks()
        assertTrue(fill.all { n -> c.notes.any { it.pitch == n.pitch && it.start == fillStart + n.start } })
    }

    @Test fun noDrumTrackMeansANewOneWithTheSuggestedKit() {
        val p0 = demo.copy(tracks = demo.tracks.filter { it.type != TrackType.DRUMS })
        val r = RhythmLibrary.byId("maqsum")!!
        val res = RhythmOps.apply(p0, r, r.main, RhythmOps.Options(), null, null, 0, false)!!
        val t = res.project.track(res.trackId)!!
        assertEquals(TrackType.DRUMS, t.type)
        assertEquals("drums.world", t.presetId)
        assertEquals(p0.tracks.size + 1, res.project.tracks.size)
    }

    @Test fun previewOverlayIsPhaseAlignedAndLeavesOtherTracksAlone() {
        val r = RhythmLibrary.byId("malfuf")!!
        val (notes, cycle) = RhythmOps.previewSequence(r, r.main, null)
        val anchor = demo.barTicks * 3
        val f = RhythmOps.previewOverlay(demo, drums.id, r, notes, cycle, anchor, false)
        val out = f(demo)
        val clip = out.track(drums.id)!!.clips.single()
        // a cycle starts exactly at the anchor bar
        val atAnchor = clip.notes.filter { it.start in anchor until anchor + cycle }.map { it.copy(start = it.start - anchor) }
        assertEquals(r.notes(r.main), atAnchor)
        assertTrue(clip.notes.any { it.start < anchor })        // and it also plays before (loops back)
        for (t in demo.tracks) if (t.id != drums.id) assertTrue(out.track(t.id)!!.clips === t.clips)
        // applying the transform twice reuses the same clip list (no re-encode on every fader move)
        assertTrue(f(demo).track(drums.id)!!.clips === clip.let { out.track(drums.id)!!.clips })
    }

    @Test fun fillAndIntroForAnyClipInTheStepSequencer() {
        // a hand-made two-step groove: not from the library
        val notes = (0 until 4).flatMap { b -> listOf(Note(36, b * PPQ.toLong(), 100, 0.9f), Note(42, b * PPQ + PPQ / 2L, 100, 0.6f)) } +
            listOf(Note(38, PPQ.toLong(), 100, 0.9f), Note(38, PPQ * 3L, 100, 0.9f))
        val c = Clip("c", ClipKind.MIDI, 0, demo.barTicks, name = "mine", notes = notes)
        val withFill = ClipRhythm.insert(c, demo, PartKind.FILL, PPQ / 4L)
        assertEquals(demo.barTicks * 2, withFill.length)
        val firstBar = withFill.notes.filter { it.start < demo.barTicks }
        assertEquals(notes.sortedWith(compareBy({ it.start }, { it.pitch })), firstBar)
        val lastBar = withFill.notes.filter { it.start >= demo.barTicks }.map { it.copy(start = it.start - demo.barTicks) }
        assertNotEquals(firstBar, lastBar)
        assertTrue("fill uses toms or a snare run", lastBar.any { it.pitch in listOf(38, 41, 45, 47, 50) && it.start >= PPQ * 3L })
        val withIntro = ClipRhythm.insert(c, demo, PartKind.INTRO, PPQ / 4L)
        assertTrue(withIntro.notes.filter { it.start < demo.barTicks }.none { it.pitch == 42 })
        // a library clip gets its own hand-written fill
        val maq = RhythmLibrary.byId("maqsum")!!
        val lib = Clip("m", ClipKind.MIDI, 0, maq.cycleTicks(), name = maq.en, notes = maq.notes(maq.main))
        val f2 = ClipRhythm.insert(lib, demo, PartKind.FILL, PPQ / 4L)
        val expectedFill = maq.notes(maq.parts(PartKind.FILL).first()).map { it.copy(start = it.start + maq.cycleTicks()) }
        assertEquals(expectedFill, f2.notes.filter { it.start >= maq.cycleTicks() })
    }
}
