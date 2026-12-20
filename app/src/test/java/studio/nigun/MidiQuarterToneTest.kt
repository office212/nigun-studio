package studio.nigun

import java.io.ByteArrayOutputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import studio.nigun.data.ProjectIo
import studio.nigun.model.DemoProject
import studio.nigun.model.ScaleType
import studio.nigun.model.TrackType

/** A Rast song exported as MIDI keeps its quarter tones: E and B half-flat play on a channel bent -50 cents. */
class MidiQuarterToneTest {
    private data class Ev(val track: Int, val status: Int, val d1: Int, val d2: Int)

    private fun parse(b: ByteArray): List<Ev> {
        val out = ArrayList<Ev>()
        var i = 14; var t = 0
        while (i + 8 <= b.size) {
            val len = ((b[i + 4].toInt() and 0xFF) shl 24) or ((b[i + 5].toInt() and 0xFF) shl 16) or ((b[i + 6].toInt() and 0xFF) shl 8) or (b[i + 7].toInt() and 0xFF)
            var j = i + 8; val end = j + len
            while (j < end) {
                while (b[j].toInt() and 0x80 != 0) j++; j++          // delta
                val st = b[j].toInt() and 0xFF
                if (st == 0xFF) { val l = b[j + 2].toInt() and 0xFF; j += 3 + l; continue }
                val two = st and 0xF0 == 0xC0
                out += Ev(t, st, b[j + 1].toInt() and 0xFF, if (two) 0 else b[j + 2].toInt() and 0xFF)
                j += if (two) 2 else 3
            }
            i = end; t++
        }
        return out
    }

    @Test fun rastQuarterTonesSurviveMidiExport() {
        val p = DemoProject.build(false).copy(keyRoot = 0, scale = ScaleType.MAQAM_RAST)
        val out = ByteArrayOutputStream().also { ProjectIo.writeMidi(p, it) }.toByteArray()
        val ev = parse(out)
        val tuning = p.tuning()
        // bends are set (per channel, in each track's own order) before the notes that need them
        val bendOf = HashMap<Int, Int>()
        var checked = 0; var notes = 0
        for (e in ev) {
            val ch = e.status and 0x0F
            if (e.status and 0xF0 == 0xE0) bendOf[ch] = e.d1 or (e.d2 shl 7)
            if (e.status and 0xF0 == 0x90 && e.d2 > 0 && ch != 9) {
                val cents = tuning[Math.floorMod(e.d1, 12)]
                val expected = Math.round(8192 + cents / 200f * 8192f)
                assertEquals("note ${e.d1} on channel ${ch + 1}", expected, bendOf[ch])
                notes++
                if (Math.floorMod(e.d1, 12) == 4 || Math.floorMod(e.d1, 12) == 11) checked++
            }
        }
        assertTrue("the demo has notes", notes > 0)
        assertTrue("some E/B half-flats were exported ($checked)", checked > 0)
        // E half-flat is MaqamWorld's 354.6 c over C (-45.4 c), not a rounded quarter tone
        assertEquals(8192 - 1860, Math.round(8192 + tuning[4] / 200f * 8192f))
        // every channel sets its bend range to 2 semitones (RPN 0, data entry 2)
        val rangeSet = ev.filter { it.status and 0xF0 == 0xB0 && it.d1 == 6 && it.d2 == 2 }.map { it.status and 0x0F }.toSet()
        assertTrue(bendOf.keys.all { it in rangeSet })
        assertTrue(p.tracks.any { it.type == TrackType.INSTRUMENT })
    }
}
