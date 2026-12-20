package studio.nigun

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import studio.nigun.edit.RecordMode
import studio.nigun.edit.Takes
import studio.nigun.model.Clip
import studio.nigun.model.ClipKind
import studio.nigun.model.Note
import studio.nigun.model.Track
import studio.nigun.model.TrackType

class TakesTest {
    private val bar = 3840L
    private fun midi(start: Long, len: Long, vararg pitches: Int) =
        Clip("c$start", ClipKind.MIDI, start, len, notes = pitches.mapIndexed { i, p -> Note(p, i * 960L, 480, 0.8f) })
    private fun track(vararg c: Clip) = Track("t", "T", TrackType.INSTRUMENT, 0, clips = c.toList())

    @Test fun loopPassesBecomeSeparateTakes() {
        val ev = listOf(Triple(0L, 60 or 256, 0.8f), Triple(400L, 60, 0f), Triple(3000L, 62 or 256, 0.8f), Triple(3400L, 62, 0f),
            Triple(100L, 64 or 256, 0.8f), Triple(500L, 64, 0f))   // time jumps back: second pass
        val passes = Takes.splitPasses(ev)
        assertEquals(2, passes.size)
        assertEquals(4, passes[0].size); assertEquals(2, passes[1].size)
    }

    @Test fun replaceKeepsTheOldMaterialAsATakeAndCutsAtTheEdges() {
        val old = midi(0, 2 * bar, 60, 62, 64, 65, 67, 69, 71, 72)
        val take = midi(bar, bar, 70).copy(id = "new")
        val t = Takes.land(track(old), take, RecordMode.REPLACE, 12.5)
        // first bar of the old clip stays, the new take covers bar 2, the old bar 2 is a take
        assertEquals(listOf(0L to bar, bar to bar), t.clips.map { it.start to it.length }.sortedBy { it.first })
        assertEquals(1, t.takes.size)
        assertEquals(bar, t.takes[0].start)
        assertEquals(listOf(67, 69, 71, 72), t.takes[0].notes.map { it.pitch })
        assertEquals(listOf(60, 62, 64, 65), t.clips.first { it.start == 0L }.notes.map { it.pitch })
    }

    @Test fun choosingATakeSwapsItBack() {
        val old = midi(0, bar, 60, 62)
        val take = midi(0, bar, 70).copy(id = "new")
        val t1 = Takes.land(track(old), take, RecordMode.REPLACE, 12.5)
        assertEquals(listOf(70), t1.clips.single().notes.map { it.pitch })
        val t2 = Takes.use(t1, t1.takes.single().id, 12.5)
        assertEquals(listOf(60, 62), t2.clips.single().notes.map { it.pitch })
        assertEquals(listOf(70), t2.takes.single().notes.map { it.pitch })
    }

    @Test fun overdubMergesNotes() {
        val old = midi(0, bar, 60)
        val t = Takes.land(track(old), midi(0, bar, 67).copy(id = "new"), RecordMode.OVERDUB, 12.5)
        assertEquals(1, t.clips.size)
        assertEquals(setOf(60, 67), t.clips.single().notes.map { it.pitch }.toSet())
        assertTrue(t.takes.isEmpty())
    }

    @Test fun audioPunchKeepsTheSampleAligned() {
        val audio = Clip("a", ClipKind.AUDIO, 0, 2 * bar, sampleId = 1, sampleOffset = 100)
        val part = Takes.slice(audio, bar, 2 * bar, 12.5)!!
        assertEquals(bar, part.start)
        assertEquals(100 + (bar * 12.5).toLong(), part.sampleOffset)
    }

    @Test fun gentleQuantizeMovesHalfWay() {
        val n = listOf(Note(60, 1000, 200, 0.7f))     // 40 ticks after the 1/16 at 960
        val q = Takes.gentleQuantize(n, 240, 0.5f)
        assertEquals(980L, q.single().start)
        assertEquals(200L, q.single().length)
        assertEquals(0.7f, q.single().velocity)
    }
}
