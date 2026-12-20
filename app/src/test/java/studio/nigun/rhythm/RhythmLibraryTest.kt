package studio.nigun.rhythm

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import studio.nigun.model.PPQ

class RhythmLibraryTest {
    private val lib = RhythmLibrary.all

    @Test fun everyRhythmIsWellFormed() {
        for (r in lib) {
            assertTrue("${r.id} has a main part", r.mains.isNotEmpty())
            assertTrue("${r.id} tempo range", r.tempo in r.tempoMin..r.tempoMax)
            assertTrue("${r.id} has fill/intro/ending",
                r.parts(PartKind.FILL).isNotEmpty() && r.parts(PartKind.INTRO).isNotEmpty() && r.parts(PartKind.ENDING).isNotEmpty())
            for (p in r.parts) {
                assertTrue("${r.id} ${p.kind} ${p.label} not empty", p.lines.isNotEmpty() && p.lines.values.any { l -> l.any { it != '-' } })
                assertEquals("${r.id} ${p.kind} steps are whole bars", 0, p.steps % r.stepsPerBar)
                if (p.kind == PartKind.MAIN || p.kind == PartKind.FILL) assertEquals("${r.id} ${p.kind} ${p.label} length", r.main.steps, p.steps)
                val notes = r.notes(p)
                val cycle = r.cycleTicks(p)
                assertTrue("${r.id} notes inside the cycle", notes.all { it.start in 0 until cycle && it.length > 0 })
            }
            // every step lands on a whole tick
            assertEquals("${r.id} grid", 0L, (r.barTicks * 1000 / r.stepsPerBar) % 1000)
            // the main variations differ from each other
            val shapes = r.mains.map { it.lines }
            assertEquals("${r.id} variations are distinct", shapes.size, shapes.toSet().size)
        }
        assertEquals("ids unique", lib.size, lib.map { it.id }.toSet().size)
    }

    /** The defining iqa'at, checked stroke by stroke on an eighth-note grid. */
    @Test fun coreIqaatHaveTheirRealStructure() {
        fun sk(id: String, grid: Int) = RhythmAnalysis.skeleton(RhythmLibrary.byId(id)!!, grid = grid)
        assertEquals("D T - T D - T -", sk("maqsum", 8))
        assertEquals("D D - T D - T -", sk("baladi", 8))
        assertEquals("D T - D D - T -", sk("saidi", 8))
        assertEquals("D - - T - - T -", sk("malfuf", 8))                 // 2/4 in 16ths
        assertEquals("D - - k D - T -", sk("ayoub", 8))                 // 2/4 in 16ths: D--kD-T-
        assertEquals("D - - T - - T -", sk("wahda", 8))
        assertEquals("T D - T D - T -", sk("nawari", 8))
        assertEquals("D T T D - T -", sk("dawr_hindi", 7))
        assertEquals("D - T - D - T - T", sk("aqsaq", 9))
        assertEquals("D - - T - D D T - -", sk("samai_thaqil", 10))
        assertEquals("D - T T - D - T - -", sk("jurjina", 10))
        assertEquals("D - T - T -", sk("samai_darij", 6))
        assertEquals("D T T D T -", sk("yuruk_semai", 6))
        // 8/4: quarter-note grid
        assertEquals("D D - T D - T T", sk("masmoudi_kabir", 8))
        // chiftetelli: two doums in the second half (eighth grid of the 8/4 bar); A is the clean
        // 3+3+2 skeleton, B the MaqamWorld form with more teks
        assertEquals("D - - T - - T - D - D - T - k -", sk("ciftetelli", 16))
        RhythmLibrary.byId("ciftetelli")!!.let { assertEquals("D - T T - T T - D - D - T - - -", RhythmAnalysis.skeleton(it, it.mains[1], grid = 16)) }
        assertEquals("D - - T - - T - D - - - T - - -", sk("wahda_kabira", 16))
        // wahda w-nuss / sombati: 3+3+2 then one doum
        assertEquals("D - - T - - T - D - - - T - - -", sk("wahda_w_nuss", 16))
        // the darbuka variations keep the doums of the basic form (ornaments go between the strokes)
        for (id in listOf("maqsum", "baladi", "saidi", "malfuf", "ayoub", "ciftetelli", "nawari")) {
            val r = RhythmLibrary.byId(id)!!
            fun doums(p: RhythmPart) = p.lines[Dn.DOUM]?.mapIndexedNotNull { i, c -> if (c != '-') i else null }?.toSet()
            val base = doums(r.main)!!
            r.mains.drop(1).forEach { p -> doums(p)?.let { assertTrue("$id ${p.label} keeps the doums", it.containsAll(base)) } }
        }
    }

    /**
     * Uniqueness: for every pair of rhythms, compare their onset patterns per drum role, each cut to
     * its minimal period and normalised to a common grid, under every rotation. Two rhythms that are
     * identical, or one a shift / tempo-scaled copy of the other, have distance 0. We require >= 2.
     */
    @Test fun everyRhythmIsReallyDifferent() {
        val shapes = lib.map { it to RhythmAnalysis.shape(it) }
        val nearest = IntArray(shapes.size) { Int.MAX_VALUE }
        val nearestId = arrayOfNulls<String>(shapes.size)
        val bad = ArrayList<String>()
        val sameAtOtherSpeed = ArrayList<String>()
        val closePairs = ArrayList<String>()
        var pairs = 0
        for (i in shapes.indices) for (j in i + 1 until shapes.size) {
            pairs++
            val (ra, a) = shapes[i]; val (rb, b) = shapes[j]
            val d = RhythmAnalysis.distance(a, b)
            if (d < nearest[i]) { nearest[i] = d; nearestId[i] = rb.id }
            if (d < nearest[j]) { nearest[j] = d; nearestId[j] = ra.id }
            if (d < 2) bad += "${ra.id} ~ ${rb.id} (distance $d)"
            if (d == 2) closePairs += "${ra.id}~${rb.id}"
            else if (RhythmAnalysis.lowerBound(a, b) == 0 && RhythmAnalysis.scaleDistance(a, b) == 0) sameAtOtherSpeed += "${ra.id} = ${rb.id} x speed"
        }
        val hist = nearest.groupBy { minOf(it, 8) }.toSortedMap().map { (k, v) -> "${if (k == 8) ">=8" else k}: ${v.size}" }
        println("rhythms ${lib.size}, pairs compared $pairs, nearest-neighbour distance histogram $hist")
        println("same pattern at another speed: $sameAtOtherSpeed")
        println("distance-2 pairs (${closePairs.size}): $closePairs")
        writeDoc(nearest, nearestId, pairs, sameAtOtherSpeed)
        assertTrue("too similar:\n" + bad.joinToString("\n"), bad.isEmpty())
        assertTrue("hundreds of rhythms (${lib.size})", lib.size >= 250)
    }

    @Test fun searchFindsByAnyNameAndFilters() {
        fun ids(q: String, f: RhythmLibrary.Filter = RhythmLibrary.Filter()) = RhythmLibrary.search(f.copy(query = q)).map { it.id }
        assertTrue("maqsum" in ids("maqsoum"))
        assertTrue("maqsum" in ids("מקסום"))
        assertTrue("maqsum" in ids("مقسوم"))
        assertTrue("samai_thaqil" in ids("sama'i"))
        assertTrue("samai_thaqil" in ids("samai thaqil"))
        assertTrue("ayoub" in ids("Ayyub"))
        assertTrue("ciftetelli" in ids("çiftetelli"))
        assertTrue("freylekhs" in ids("פריילך"))
        assertTrue("nawari" in ids("dabke"))
        val sevenEight = RhythmLibrary.search(RhythmLibrary.Filter(meters = setOf("7/8")))
        assertTrue(sevenEight.size >= 4 && sevenEight.all { it.meter == "7/8" })
        val slow = RhythmLibrary.search(RhythmLibrary.Filter(tempoLo = 40, tempoHi = 70))
        assertTrue(slow.isNotEmpty() && slow.all { it.tempoMin <= 70 })
        val arabic = RhythmLibrary.search(RhythmLibrary.Filter(styles = setOf(Style.ARABIC)))
        assertTrue(arabic.size >= 30)
        assertFalse(RhythmLibrary.search(RhythmLibrary.Filter(query = "zzzqqq")).isNotEmpty())
    }

    @Test fun arrangeMakesNormalNotesWithIntroAndFill() {
        val r = RhythmLibrary.byId("maqsum")!!
        val len = r.barTicks * 4
        val notes = RhythmOps.arrange(r, r.main, len, intro = true, fill = true)
        assertTrue(notes.all { it.start in 0 until len })
        // last bar is the fill (ends with a slap), first bar is the intro (no doum in the main's place at beat 3)
        val lastBar = notes.filter { it.start >= len - r.barTicks }
        assertTrue(lastBar.any { it.pitch == Dn.SLAP })
        val firstBar = notes.filter { it.start < r.barTicks }
        assertFalse(firstBar.any { it.pitch == Dn.DOUM && it.start == PPQ * 2L })
    }

    private fun writeDoc(nearest: IntArray, nearestId: Array<String?>, pairs: Int, sameAtOtherSpeed: List<String>) {
        val root = generateSequence(File("").absoluteFile) { it.parentFile }.firstOrNull { File(it, "settings.gradle.kts").exists() } ?: return
        val sb = StringBuilder()
        sb.appendLine("# Rhythm library")
        sb.appendLine()
        sb.appendLine("Generated by `RhythmLibraryTest` from the code in `app/src/main/java/studio/nigun/rhythm`. Do not edit by hand.")
        sb.appendLine()
        val mains = lib.sumOf { it.mains.size }
        sb.appendLine("- **${lib.size} distinct rhythms**, ${mains} main variations, ${lib.sumOf { it.parts(PartKind.FILL).size }} fills, " +
            "${lib.sumOf { it.parts(PartKind.INTRO).size }} intros, ${lib.sumOf { it.parts(PartKind.ENDING).size }} endings.")
        sb.appendLine("- Hand-written parts: ${lib.sumOf { r -> r.parts.count { !it.generated } }}; derived in the rhythm's idiom (Autogen): ${lib.sumOf { r -> r.parts.count { it.generated } }}.")
        sb.appendLine("- Meters: ${RhythmLibrary.meters.joinToString(", ")}.")
        sb.appendLine()
        sb.appendLine("## Per style")
        sb.appendLine()
        sb.appendLine("| Style | Rhythms |")
        sb.appendLine("|---|---|")
        for (s in Style.entries) sb.appendLine("| ${s.en} | ${lib.count { it.style == s }} |")
        sb.appendLine()
        sb.appendLine("## How uniqueness is measured")
        sb.appendLine()
        sb.appendLine("Each rhythm's main groove is reduced to its onsets per drum role (low: kick/doum/bass strokes; back: snare/clap/rim/tek/slap; " +
            "time: closed hats/ride/riq jingles/ka/shakers; open: open hat/crash/open sagat/poyk cymbal; hand: toms/congas/bongos/tabla; " +
            "bell: cowbell/agogo/claves/triangle), velocities ignored; several instruments in one role count as one onset. The pattern is cut to its shortest " +
            "repeating period, both are laid on a common grid in musical time (the gcd of their step sizes over the lcm of their " +
            "periods, so a 2/4 pattern repeats twice against a 4/4 bar and a 7/8 one against 4/4 until both cycles meet), and the number " +
            "of differing onsets is taken at the best of every possible rotation (so a time-shifted copy counts as identical). " +
            "$pairs pairs were compared; the test fails if any pair is closer than 2 onsets.")
        sb.appendLine()
        sb.appendLine("A stricter, tempo-invariant check (each period stretched to the same length) finds ${sameAtOtherSpeed.size} pairs " +
            "that are the same pattern at another speed" + (if (sameAtOtherSpeed.isEmpty()) "." else ": " + sameAtOtherSpeed.joinToString(", ") +
            ". They are kept: at a given tempo they are different grooves, as half-time and double-time feels are."))
        sb.appendLine()
        val hist = nearest.toList().groupBy { minOf(it, 8) }.toSortedMap()
        sb.appendLine("Nearest-neighbour distance (onsets) per rhythm: " + hist.map { (k, v) -> "${if (k == 8) "8+" else "$k"}: ${v.size}" }.joinToString(", ") + ".")
        sb.appendLine()
        sb.appendLine("## Oriental rhythms (Arabic, Turkish/Greek/Balkan, Mizrahi)")
        sb.appendLine()
        sb.appendLine("| Name | עברית | Arabic | Meter | Tempo | Structure (dum/tek) | Variations | Nearest other rhythm |")
        sb.appendLine("|---|---|---|---|---|---|---|---|")
        lib.forEachIndexed { i, r ->
            if (!r.style.oriental) return@forEachIndexed
            val low = r.main.lines.keys.filter { DrumRole.of(it) == DrumRole.LOW }.toSet()
            val back = r.main.lines.keys.filter { DrumRole.of(it) == DrumRole.BACK }.toSet()
            val struct = (r.structure ?: RhythmAnalysis.skeleton(r, r.main, r.main.steps, doum = low, tek = back).replace("k", "-") + " (low/back strokes, ${r.stepsPerBar} steps per bar)")
                .replace("|", "\\|")
            val tr = r.translit?.takeIf { it != r.en && !r.en.startsWith(it) }?.let { " ($it)" } ?: ""
            sb.appendLine("| ${r.en}$tr | ${r.he} | ${r.arabic ?: ""} | ${r.meter} | ${r.tempoMin}–${r.tempoMax} | " +
                "`$struct` | ${r.mains.joinToString("/") { it.label }} | ${nearestId[i]} (${nearest[i]}) |")
        }
        sb.appendLine()
        sb.appendLine("## All rhythms")
        sb.appendLine()
        for (s in Style.entries) {
            val list = lib.filter { it.style == s }
            if (list.isEmpty()) continue
            sb.appendLine("**${s.en}** (${list.size}): " + list.joinToString(", ") { "${it.en} ${it.meter}" })
            sb.appendLine()
        }
        File(root, "docs").mkdirs()
        File(root, "docs/RHYTHMS.md").writeText(sb.toString())
    }
}
