package studio.nigun.arranger

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import studio.nigun.arranger.ChordPadModel.Kind
import studio.nigun.model.ScaleType

/** The chord buttons' order, names, suggestions and maqam buttons (pure logic). */
class ChordPadModelTest {
    private fun names(root: Int, s: ScaleType, kind: Kind) = ChordPadModel.western(root, s).filter { it.kind == kind }.map { it.label }

    @Test fun degreesOfTheKeyComeFirstWithNumerals() {
        val pad = ChordPadModel.western(0, ScaleType.MAJOR)
        assertEquals(listOf("C", "Dm", "Em", "F", "G", "Am", "Bdim"), pad.take(7).map { it.label })
        assertEquals(listOf("I", "ii", "iii", "IV", "V", "vi", "vii°"), pad.take(7).map { it.sub })
        // then majors, minors, sevenths, diminished, in that order, no chord twice
        val kinds = pad.map { it.kind }
        assertEquals(listOf(Kind.DEGREE, Kind.MAJOR, Kind.MINOR, Kind.SEVENTH, Kind.DIMINISHED), kinds.distinct())
        assertEquals(kinds, kinds.sortedBy { it.ordinal })
        assertEquals(pad.size, pad.map { ChordDetector.pack(it.chord!!) }.distinct().size)
        assertEquals("the dominant seventh leads the sevenths", "G7", pad.first { it.kind == Kind.SEVENTH }.label)
        assertTrue("maj7 and m7 are there", pad.any { it.label == "Cmaj7" } && pad.any { it.label == "Dm7" })
        assertEquals("secondary dominant V/V first among the other majors", "D", names(0, ScaleType.MAJOR, Kind.MAJOR).first())
        println("  C major pad: " + pad.joinToString(" ") { it.label })
    }

    @Test fun changingTheKeyReordersAndRespells() {
        assertEquals(listOf("F", "Gm", "Am", "Bb", "C", "Dm", "Edim"), names(5, ScaleType.MAJOR, Kind.DEGREE))
        assertEquals(listOf("D", "Em", "F#m", "G", "A", "Bm", "C#dim"), names(2, ScaleType.MAJOR, Kind.DEGREE))
        assertEquals(listOf("Am", "Bdim", "C", "Dm", "Em", "F", "G"), names(9, ScaleType.MINOR, Kind.DEGREE))
        // harmonic minor has the major V
        assertEquals("E", names(9, ScaleType.HARMONIC_MINOR, Kind.DEGREE)[4])
        // Ahava Rabbah (freygish) on D: D Eb ... the Hasidic progression is on the first row
        val ar = names(2, ScaleType.SHTAYGER_AHAVA_RABBAH, Kind.DEGREE)
        println("  Ahava Rabbah on D: $ar")
        assertTrue(ar.containsAll(listOf("D", "Eb", "Gm", "Cm")))
    }

    @Test fun suggestionsFollowFunctionalHarmony() {
        val pad = ChordPadModel.western(0, ScaleType.MAJOR)
        fun sug(c: Chord?) = ChordPadModel.suggestions(c, 0, ScaleType.MAJOR, pad)
        assertTrue("V -> I", "C" in sug(Chord(7, ChordType.MAJ)))
        assertTrue("V -> vi (deceptive)", "Am" in sug(Chord(7, ChordType.MAJ)))
        assertTrue("ii -> V", "G" in sug(Chord(2, ChordType.MIN)))
        assertTrue("IV -> V and I", sug(Chord(5, ChordType.MAJ)).containsAll(listOf("G", "C")))
        assertTrue("vi -> ii and IV", sug(Chord(9, ChordType.MIN)).containsAll(listOf("Dm", "F")))
        assertTrue("V/V (D) -> G", "G" in sug(Chord(2, ChordType.MAJ)))
        assertTrue("A7 -> Dm", "Dm" in sug(Chord(9, ChordType.DOM7)))
        assertTrue("never the chord itself", "G" !in sug(Chord(7, ChordType.MAJ)))
    }

    @Test fun maqamPadIsTonicGhammazCentresAndModulations() {
        val rast = TakhtMaqam.byId("rast")!!
        val tuning = studio.nigun.model.Project(id = "x", name = "x", keyRoot = 0, scale = ScaleType.MAQAM_RAST).tuning()
        val pad = ChordPadModel.maqam(rast, 0, tuning, hebrew = false, modulations = TakhtMaqam.modulations(rast))
        println("  Rast pad: " + pad.joinToString(" | ") { it.label + " (" + it.sub + ")" })
        assertEquals(Kind.TONIC, pad[0].kind); assertEquals(0, pad[0].chord!!.root); assertEquals(ChordType.ROOT, pad[0].chord!!.type)
        assertTrue(pad[0].sub, pad[0].sub.startsWith("Tonic · Rast"))
        assertEquals(Kind.GHAMMAZ, pad[1].kind); assertEquals(7, pad[1].chord!!.root)
        assertTrue("the centre on E half-flat is named so", pad.any { it.kind == Kind.CENTRE && it.label == "E½♭" && it.sub.contains("Sikah") })
        val mods = pad.filter { it.kind == Kind.MODULATION }
        assertTrue("modulations offered", mods.isNotEmpty() && mods.all { it.chord == null && it.modulateTo != null && it.label.startsWith("→") })
        // Hebrew
        val he = ChordPadModel.maqam(TakhtMaqam.byId("bayati")!!, 2, null, hebrew = true, modulations = emptyList())
        assertTrue(he[0].sub, he[0].sub.startsWith("טוניקה · דוקה"))
        assertTrue(he[1].sub, he[1].sub.startsWith("ע'מאז · נווא"))
        // suggestions: tonic -> ghammaz, ghammaz -> tonic
        assertTrue("maqam.ghammaz" in ChordPadModel.maqamSuggestions(Chord(0, ChordType.ROOT), pad))
        assertEquals(setOf("maqam.tonic"), ChordPadModel.maqamSuggestions(Chord(7, ChordType.ROOT), pad))
    }
}
