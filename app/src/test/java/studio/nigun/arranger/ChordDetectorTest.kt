package studio.nigun.arranger

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ChordDetectorTest {
    private fun pcs(c: Chord) = c.type.intervals.map { (c.root + it) % 12 }.toSet()
    private fun fingered(vararg n: Int, inv: Boolean = false) = ChordDetector.fingered(n.toList(), inv)!!

    /** Chords whose inversions read back as the same chord (the others are inherently ambiguous: Cm7/Eb = Eb6, C6/E = Am7/E,
     *  dim7 and aug are symmetric); for those the test requires a reading with exactly the played notes. */
    private val unambiguous = setOf(ChordType.MAJ, ChordType.MIN, ChordType.DOM7, ChordType.MAJ7, ChordType.DIM,
        ChordType.MIN_MAJ7, ChordType.DOM7SUS4, ChordType.DOM9, ChordType.MIN9)

    @Test fun everyTypeInRootPositionAndEveryInversion() {
        var exact = 0; var equivalent = 0
        for (t in ChordType.entries) {
            if (t == ChordType.ROOT || t == ChordType.POWER) continue
            for (root in 0 until 12) {
                val base = t.intervals.map { 48 + root + it }
                // root position: always exactly this chord
                val c0 = ChordDetector.fingered(base)!!
                assertEquals("$t on $root root position", Chord(root, t), c0)
                for (inv in 1 until base.size) {
                    val notes = base.drop(inv) + base.take(inv).map { it + 12 }
                    val c = ChordDetector.fingered(notes)!!
                    if (t in unambiguous) {
                        assertEquals("$t on $root inversion $inv", root to t, c.root to c.type); exact++
                        // the band plays the root, except when the 9th is in the bass (C9/D, F/G)
                        assertEquals(if ((notes.min() - 48 - root + 120) % 12 == 2) notes.min() % 12 else root, c.bass)
                    } else {
                        // an equivalent reading: the same notes (C6/E reads as Am7, dim7 and aug are symmetric)
                        assertEquals("$t on $root inversion $inv read as ${c.name()}", t.intervals.map { (root + it) % 12 }.toSet(), pcs(c)); equivalent++
                    }
                    // with bass inversion the lowest key stays in the bass
                    val ci = ChordDetector.fingered(notes, bassInversion = true)!!
                    assertEquals(notes.min() % 12, ci.bass)
                }
            }
        }
        assertTrue(exact > 300 && equivalent > 100)
    }

    @Test fun simplestReadingWins() {
        assertEquals(Chord(0, ChordType.MAJ6), fingered(48, 52, 55, 57))          // C E G A, C in the bass
        assertEquals(Chord(9, ChordType.MIN7), fingered(45, 48, 52, 55))          // A C E G
        assertEquals(Chord(0, ChordType.SUS2), fingered(48, 50, 55))              // C D G
        assertEquals(Chord(7, ChordType.SUS4), fingered(43, 48, 50))              // G C D
        assertEquals(Chord(0, ChordType.DOM7), fingered(48, 52, 58))              // C E Bb: 7th without the fifth
        assertEquals(Chord(0, ChordType.MAJ), fingered(48, 52, 55, 60, 64))       // doubled notes
        assertEquals(Chord(0, ChordType.MAJ7), fingered(48, 52, 55, 59, 62))      // Cmaj9 has no type: maj7
    }

    @Test fun slashBass() {
        assertEquals(Chord(0, ChordType.MAJ, 6), fingered(42, 48, 52, 55))       // C/F#: bass not in the chord
        assertEquals(Chord(5, ChordType.ADD9, 7), fingered(43, 53, 57, 60))      // F/G: G is F's 9th, kept in the bass
        assertEquals(Chord(0, ChordType.MAJ), fingered(40, 48, 55))               // C/E reads as C (band plays the root) ...
        assertEquals(Chord(0, ChordType.MAJ, 4), fingered(40, 48, 55, inv = true)) // ... unless bass inversion is on
        assertEquals("C/F#", fingered(42, 48, 52, 55).name())
    }

    @Test fun twoAndOneNotes() {
        assertEquals(Chord(0, ChordType.POWER), fingered(48, 55))
        assertEquals(Chord(0, ChordType.POWER), fingered(43, 48))     // G C: a fourth = C power chord over its fifth
        assertEquals(Chord(5, ChordType.POWER), fingered(48, 53))     // C F: F power chord (inverted fifth)
        assertEquals(Chord(0, ChordType.MAJ), fingered(48, 52))
        assertEquals(Chord(0, ChordType.MAJ), fingered(52, 60))       // E C: major sixth -> C major
        assertEquals(Chord(9, ChordType.MIN), fingered(45, 48))
        assertEquals(Chord(9, ChordType.MIN), fingered(48, 57))       // C A: A minor
        assertEquals(Chord(0, ChordType.DOM7), fingered(48, 58))
        assertEquals(Chord(0, ChordType.ROOT), fingered(48, 50))      // C D: ambiguous -> the root only
        assertEquals(Chord(2, ChordType.ROOT), fingered(50))
        assertEquals(Chord(2, ChordType.ROOT), fingered(38, 50, 62))  // octaves
        assertNull(ChordDetector.fingered(emptyList()))
    }

    @Test fun singleFinger() {
        assertEquals(Chord(0, ChordType.MAJ), ChordDetector.singleFinger(listOf(48)))
        assertEquals(Chord(0, ChordType.DOM7), ChordDetector.singleFinger(listOf(45, 48)))       // + white key below
        assertEquals(Chord(0, ChordType.MIN), ChordDetector.singleFinger(listOf(46, 48)))        // + black key below
        assertEquals(Chord(0, ChordType.MIN7), ChordDetector.singleFinger(listOf(45, 46, 48)))   // + both
        assertEquals(Chord(6, ChordType.MIN), ChordDetector.singleFinger(listOf(44, 54)))        // F# with Ab below
        assertNull(ChordDetector.singleFinger(emptyList()))
        assertEquals(Chord(0, ChordType.MAJ), ChordDetector.detect(ChordMode.SINGLE_FINGER, listOf(48)))
        assertNull(ChordDetector.detect(ChordMode.OFF, listOf(48, 52, 55)))
    }

    @Test fun packRoundTrip() {
        for (t in ChordType.entries) for (r in 0 until 12) for (b in listOf(r, (r + 4) % 12)) {
            val c = Chord(r, t, b)
            assertEquals(c, ChordDetector.unpack(ChordDetector.pack(c)))
        }
        assertNull(ChordDetector.unpack(-1))
    }

    /** ChordType's ordinal is the engine id: engine/Arranger.cpp must list the same chords in the same order. */
    @Test fun chordTableMatchesEngine() {
        val root = generateSequence(File("").absoluteFile) { it.parentFile }.first { File(it, "app/src/main/cpp/engine").exists() }
        val re = Regex("""^\s*\{"(\w+)",\s*\{([-\d,\s]+)\}""")
        val rows = File(root, "app/src/main/cpp/engine/Arranger.cpp").readLines().mapNotNull { re.find(it)?.groupValues }
        assertEquals(ChordType.entries.size, rows.size)
        rows.forEachIndexed { i, g ->
            assertEquals(ChordType.entries[i].name, g[1])
            val iv = g[2].split(",").map { it.trim().toInt() }.takeWhile { it >= 0 }
            assertEquals("${g[1]} intervals", ChordType.entries[i].intervals.toList(), iv)
        }
    }
}
