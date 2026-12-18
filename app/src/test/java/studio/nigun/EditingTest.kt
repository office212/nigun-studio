package studio.nigun

import org.junit.Assert.*
import org.junit.Test
import studio.nigun.edit.NoteOps
import studio.nigun.edit.UndoStack
import studio.nigun.model.*

class EditingTest {
    @Test fun quantizeSwingHumanize() {
        val notes = listOf(Note(60, 230, 100, 0.8f), Note(62, 505, 100, 0.8f))
        assertEquals(listOf(240L, 480L), NoteOps.quantize(notes, 240).map { it.start })
        assertEquals(listOf(235L, 493L), NoteOps.quantize(notes, 240, 0.5f).map { it.start })
        val swung = NoteOps.swing(listOf(Note(60, 0, 10, 1f), Note(60, 480, 10, 1f), Note(60, 960, 10, 1f)), 480, 0.5f)
        assertEquals(listOf(0L, 600L, 960L), swung.map { it.start })
        val h1 = NoteOps.humanize(notes, 20, 0.1f, 7)
        assertEquals(h1, NoteOps.humanize(notes, 20, 0.1f, 7))
        h1.zip(notes).forEach { (a, b) -> assertTrue(kotlin.math.abs(a.start - b.start) <= 20) }
    }

    @Test fun scaleLockAndChords() {
        assertEquals(60, ScaleType.MAJOR.snap(0, 61).let { if (it == 60 || it == 62) 60 else it })
        assertTrue(ScaleType.HIJAZ.contains(2, 3))       // D hijaz has Eb
        assertFalse(ScaleType.MINOR.contains(9, 61))      // A minor has no C#
        assertEquals(listOf(62, 65, 69), NoteOps.diatonicChordAt(62, 0, ScaleType.MAJOR, false))      // Dm in C
        assertEquals(listOf(67, 71, 74, 77), NoteOps.diatonicChordAt(67, 0, ScaleType.MAJOR, true))  // G7 in C
        assertEquals("Bdim", diatonicChord(0, ScaleType.MAJOR, 6).name())
    }

    @Test fun arpeggiator() {
        val chord = listOf(Note(60, 0, 960, 1f), Note(64, 0, 960, 1f), Note(67, 0, 960, 1f))
        val up = NoteOps.arpeggiate(chord, 240, NoteOps.ArpMode.UP)
        assertEquals(listOf(60, 64, 67, 60), up.map { it.pitch })
        assertEquals(listOf(0L, 240L, 480L, 720L), up.map { it.start })
        assertEquals(listOf(67, 64, 60, 67), NoteOps.arpeggiate(chord, 240, NoteOps.ArpMode.DOWN).map { it.pitch })
    }

    @Test fun undoRedoIsExactAndGesturesCoalesce() {
        val u = UndoStack<Int>()
        var s = 0
        fun edit(v: Int) { u.push(s); s = v }
        edit(1); edit(2); edit(3)
        s = u.undo(s)!!; assertEquals(2, s)
        s = u.undo(s)!!; assertEquals(1, s)
        s = u.redo(s)!!; assertEquals(2, s)
        u.beginGesture(s); s = 10; s = 11; s = 12; u.endGesture(s)
        s = u.undo(s)!!; assertEquals(2, s)
        s = u.redo(s)!!; assertEquals(12, s)
        edit(5); assertFalse(u.canRedo)
    }
}
