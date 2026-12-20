package studio.nigun.rhythm

import java.nio.file.Files
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import studio.nigun.arranger.SectionKind
import studio.nigun.arranger.StyleLibrary
import studio.nigun.model.Clip
import studio.nigun.model.ClipKind
import studio.nigun.model.DemoProject
import studio.nigun.model.TrackType

/** A drum clip saved as "my rhythm" comes back with the same hits, is in the library and gets a band. */
class MyRhythmsTest {
    @Test fun savedRhythmRoundTripsAndPlaysWithABand() {
        val dir = Files.createTempDirectory("myr").toFile()
        val src = RhythmLibrary.byId("maqsum")!!
        val p = DemoProject.build(false)
        val drums = p.tracks.first { it.type == TrackType.DRUMS }
        val clip = Clip("c", ClipKind.MIDI, 0, src.cycleTicks(), notes = src.notes(src.main))
        val stored = MyRhythms.fromClip(p, drums, clip, "My maqsum")
        val list = MyRhythms.save(dir, stored)
        assertEquals(1, list.size)
        val back = MyRhythms.load(dir).single()
        // the same hits, on the same steps
        assertEquals(src.notes(src.main).map { it.pitch to it.start }.toSet(), back.notes(back.mains.first { it.label == "A" }).map { it.pitch to it.start }.toSet())
        assertEquals("My maqsum", back.en)
        assertTrue(RhythmLibrary.all.first() == back && RhythmLibrary.isMine(back))
        assertEquals(back, RhythmLibrary.byId(back.id))
        assertTrue(RhythmLibrary.search(RhythmLibrary.Filter(mineOnly = true)).single() == back)
        val band = StyleLibrary.forRhythm(back)
        assertTrue("a whole band", band.parts.size >= 3 && band.section(SectionKind.MAIN, 3) != null && band.section(SectionKind.FILL, 0) != null)
        MyRhythms.delete(dir, back.id)
        assertTrue(RhythmLibrary.mine.isEmpty())
    }
}
