package studio.nigun.arranger

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import studio.nigun.instruments.Presets
import studio.nigun.model.TrackType
import studio.nigun.rhythm.Dn
import studio.nigun.rhythm.RhythmLibrary

class StyleLibraryTest {
    private val named = StyleLibrary.all

    private fun checkComplete(s: BandStyle, named: Boolean) {
        val id = s.id
        assertTrue("$id parts", s.parts.size in 2..ArrangerApi.MAX_PARTS)
        if (named) assertTrue("$id: 2-6 parts", s.parts.size in 2..6)
        assertEquals("$id bar ticks are whole", 0, (960 * 4 * s.beatsPerBar) % s.beatUnit)
        assertTrue("$id tempo", s.tempo in s.tempoMin..s.tempoMax)
        for (p in s.parts) {
            val preset = Presets.byId(p.presetId)
            assertNotNull("$id: preset ${p.presetId}", preset)
            assertEquals("$id ${p.presetId}: drum part <-> drum preset", p.role == PartRole.DRUMS, preset!!.trackType == TrackType.DRUMS)
            assertTrue("$id part names", p.nameEn.isNotBlank() && p.nameHe.isNotBlank())
        }
        assertNotNull("$id intro", s.sections.firstOrNull { it.kind == SectionKind.INTRO && it.index == 1 })
        assertNotNull("$id break", s.sections.firstOrNull { it.kind == SectionKind.BREAK })
        assertNotNull("$id ending", s.sections.firstOrNull { it.kind == SectionKind.ENDING && it.index == 1 })
        for (v in 0..3) {
            assertNotNull("$id main $v", s.sections.firstOrNull { it.kind == SectionKind.MAIN && it.index == v })
            assertNotNull("$id fill $v", s.sections.firstOrNull { it.kind == SectionKind.FILL && it.index == v })
        }
        for (sec in s.sections) {
            assertEquals("$id ${sec.kind}${sec.index}: a list per part", s.parts.size, sec.parts.size)
            assertTrue("$id ${sec.kind}${sec.index} bars", sec.bars >= 1)
            val len = sec.bars * s.barTicks
            assertTrue("$id ${sec.kind}${sec.index} has notes", sec.parts.any { it.isNotEmpty() })
            sec.parts.forEachIndexed { i, notes ->
                val p = s.parts[i]
                for (n in notes) {
                    assertTrue("$id ${sec.kind}${sec.index} ${p.presetId}: inside the section ($n)", n.tick in 0 until len && n.length >= 1 && n.tick + n.length <= len)
                    assertTrue("$id velocity", n.velocity > 0f && n.velocity <= 1f)
                    if (p.role == PartRole.DRUMS) assertTrue("$id drum note ${n.note}", n.note in Dn.names)
                    else assertTrue("$id ${sec.kind}${sec.index} ${p.presetId}: ${n.note} in ${p.low}..${p.high}", n.note in p.low..p.high)
                }
            }
        }
        // the band plays in Main A (not only the drums)
        if (!s.rubato) assertTrue("$id: band in main A", s.section(SectionKind.MAIN, 0)!!.parts.withIndex().any { (i, l) -> s.parts[i].role != PartRole.DRUMS && l.isNotEmpty() })
        // the ending's final stroke: held (half a bar or more), or for a dance band (EndingKind.STOP, round 6)
        // one short unison stroke of the pitched parts together on the last bar line
        val end = s.section(SectionKind.ENDING, 1)!!
        val lastBar = (end.bars - 1) * s.barTicks
        if (s.ending == EndingKind.STOP) assertTrue("$id: ending stops on a unison stroke", end.parts.withIndex().count { (i, l) -> s.parts[i].role != PartRole.DRUMS && l.any { it.tick == lastBar } } >= 2 ||
            end.parts.withIndex().any { (i, l) -> s.parts[i].role != PartRole.DRUMS && l.any { it.tick >= lastBar && it.length >= s.barTicks / 2 } })
        else assertTrue("$id: ending holds a chord", end.parts.withIndex().any { (i, l) -> s.parts[i].role != PartRole.DRUMS && l.any { it.tick >= lastBar && it.length >= s.barTicks / 2 } })
    }

    private fun density(s: BandStyle, v: Int): Double = s.section(SectionKind.MAIN, v)!!.let { sec -> sec.parts.sumOf { it.size }.toDouble() / sec.bars }

    private fun checkRising(s: BandStyle) {
        val d = (0..3).map { density(s, it) }
        for (i in 1..3) assertTrue("${s.id}: Main ${"ABCD"[i - 1]} < ${"ABCD"[i]} in density $d", d[i] > d[i - 1])
    }

    private fun checkFills(s: BandStyle) {
        val fills = (0..3).map { s.section(SectionKind.FILL, it)!!.parts }
        for (v in 0..3) {
            val main = s.section(SectionKind.MAIN, v)!!
            val lastBar = (main.bars - 1) * s.barTicks
            val mainBar = main.parts.map { l -> l.filter { it.tick >= lastBar }.map { it.copy(tick = it.tick - lastBar) } }
            assertNotEquals("${s.id}: fill $v differs from its main", mainBar, fills[v])
            for (w in v + 1..3) assertNotEquals("${s.id}: fill $v differs from fill $w", fills[v], fills[w])
        }
    }

    @Test fun namedStylesAreComplete() {
        assertTrue(named.size >= 20)
        assertEquals("ids unique", named.size, named.map { it.id }.toSet().size)
        for (s in named) {
            checkComplete(s, true)
            checkRising(s)
            checkFills(s)
            assertTrue("${s.id} names", s.nameEn.isNotBlank() && s.nameHe.isNotBlank())
            assertTrue("${s.id} descriptions", s.descriptionEn.isNotBlank() && s.descriptionHe.isNotBlank())
            assertTrue("${s.id}: Hebrew name is Hebrew", s.nameHe.any { it in '\u0590'..'\u05FF' })
        }
        assertNotNull("default style", StyleLibrary.byId(StyleLibrary.defaultId))
        assertEquals("pop.8beat", StyleLibrary.defaultId)
    }

    @Test fun requiredStylesExist() {
        val ids = listOf(
            "mizrahi.maqsum", "hasidic.wedding", "hasidic.freylekhs", "israeli.hora", "hasidic.waltz", "hasidic.slow_nigun_rubato",
            "hasidic.slow_nigun", "oriental.baladi", "oriental.saidi", "oriental.dabke", "oriental.hijaz", "oriental.maqsum_pop",
            "oriental.chiftetelli", "pop.8beat", "pop.ballad", "rock.8beat", "jazz.swing", "latin.bossa", "latin.salsa", "dance.house",
            "world.reggae", "folk.country", "klezmer.bulgar",
        )
        for (id in ids) assertNotNull("style $id", StyleLibrary.byId(id))
        val miz = StyleLibrary.byId("mizrahi.maqsum")!!
        val presets = miz.parts.map { it.presetId }
        assertTrue("mizrahi: darbuka, riq, qanun, strings", listOf("perc.riq", "world.qanun", "str.ensemble").all { it in presets } && miz.rhythmId == "maqsum")
        val wed = StyleLibrary.byId("hasidic.wedding")!!
        assertTrue(wed.parts.map { it.presetId }.containsAll(listOf("drums.wedding", "klezmer.accordion", "klezmer.clarinet")))
        assertEquals("ciftetelli", StyleLibrary.byId("oriental.chiftetelli")!!.rhythmId)
    }

    @Test fun maqamStylesFollowTheMaqam() {
        val maqam = named.filter { it.scale?.isMaqam == true }
        assertTrue(maqam.size >= 6)
        for (s in maqam) {
            assertFalse("${s.id}: chordFollow off on a maqam", s.chordFollow)
            if (!s.rubato) assertTrue("${s.id}: a maqam phrase", s.parts.any { it.role == PartRole.PHRASE })
        }
        assertEquals(studio.nigun.model.ScaleType.MAQAM_HIJAZ, StyleLibrary.byId("oriental.hijaz")!!.scale)
    }

    /** Phrases written in Rast and Nahawand take the descending form on descending lines. */
    @Test fun rastAndNahawandPhrasesUseTheirDescent() {
        for ((id, down, up) in listOf(Triple("mizrahi.wedding_rast", 10, 11), Triple("oriental.ballad_nahawand", 10, 11))) {
            val s = StyleLibrary.byId(id)!!
            var downs = 0; var bad = 0
            for (sec in s.sections) sec.parts.forEachIndexed { i, l ->
                if (s.parts[i].role != PartRole.PHRASE) return@forEachIndexed
                val notes = l.sortedBy { it.tick }
                for (k in 1 until notes.size) {
                    val pc = Math.floorMod(notes[k].note, 12)
                    if (pc == down) { downs++; if (notes[k - 1].note <= notes[k].note) bad++ }
                    if (pc == up && notes[k - 1].note > notes[k].note) bad++
                }
            }
            assertTrue("$id: descending form used", downs > 0)
            assertEquals("$id: descending degree only on the way down, ascending only on the way up", 0, bad)
        }
    }

    @Test fun rubatoSlowNigun() {
        val s = StyleLibrary.byId("hasidic.slow_nigun_rubato")!!
        assertTrue(s.rubato)
        assertEquals(StyleGroup.HASIDIC, s.group)
        assertTrue("no drums", s.parts.none { it.role == PartRole.DRUMS })
        assertEquals(setOf(PartRole.PAD, PartRole.BASS), s.parts.map { it.role }.toSet())
        assertTrue("only the rubato nigun and the taqsim bands are rubato", named.count { it.rubato && "taqsim" !in it.tags } == 1)
        assertFalse("the 3/4 slow nigun keeps time", StyleLibrary.byId("hasidic.slow_nigun")!!.rubato)
    }

    @Test fun everyRhythmGetsABand() {
        val all = RhythmLibrary.all
        assertEquals(272, all.size)
        for (r in all) {
            val s = StyleLibrary.forRhythm(r)
            assertEquals(r.id, s.rhythmId)
            assertEquals("${r.id} meter", r.num to r.den, s.beatsPerBar to s.beatUnit)
            assertEquals("${r.id} bar", r.barTicks.toInt(), s.barTicks)
            checkComplete(s, false)
            checkRising(s)
            checkFills(s)
            // the bass lands on the first low stroke (doum, kick, poyk) of Main A, or (round 5: every family plays its
            // own bass idiom in simple meters) on the downbeat; the families whose bass idiom avoids the one
            // (Latin tumbao, reggae one drop, the house offbeat bass) play in the first beat
            val a = s.section(SectionKind.MAIN, 0)!!
            val bassIdx = s.parts.indexOfFirst { it.role == PartRole.BASS }
            val firstLow = a.parts[0].filter { studio.nigun.rhythm.DrumRole.of(it.note) == studio.nigun.rhythm.DrumRole.LOW && it.velocity >= 0.5f }.minOfOrNull { it.tick } ?: 0
            val offbeat = r.style in setOf(studio.nigun.rhythm.Style.LATIN, studio.nigun.rhythm.Style.REGGAE, studio.nigun.rhythm.Style.ELECTRONIC)
            val beat = 960 * 4 / r.den
            assertTrue("${r.id} bass on the first low stroke ($firstLow) or the downbeat", a.parts[bassIdx].any {
                kotlin.math.abs(it.tick - firstLow) <= 1 || it.tick == 0 || (offbeat && it.tick < 2 * beat) })
        }
    }

    @Test fun writeStylesDoc() {
        val root = generateSequence(File(".").absoluteFile) { it.parentFile }.first { File(it, "settings.gradle.kts").exists() }
        val sb = StringBuilder()
        sb.appendLine("# Accompaniment styles")
        sb.appendLine()
        sb.appendLine("Generated by `StyleLibraryTest` from `app/src/main/java/studio/nigun/arranger`. Do not edit by hand.")
        sb.appendLine()
        val derived = RhythmLibrary.all.count { r -> StyleLibrary.all.none { it.id == StyleContent.rhythmStyleId(r) } }
        sb.appendLine("- **${named.size} named styles**, written by hand, each with Intro (short and normal), Main A-D (sparse to full), " +
            "a different Fill for each main, Break and Ending (short and normal).")
        sb.appendLine("- **$derived rhythm-derived styles**: every rhythm of the library also plays with a band built from its family and meter " +
            "(bass on the low strokes, chords on the back strokes, a pad), in any meter.")
        sb.appendLine("- Patterns are written over C major (bass: root C; chords: chord tones; phrases: scale degrees). The engine moves them to the chord " +
            "the left hand holds. Maqam styles (chord-follow off) keep their phrases in the maqam and take the project's quarter tones; " +
            "Rast and Nahawand phrases use the descending form going down.")
        sb.appendLine()
        sb.appendLine("| Style | סגנון | Group | Meter | Tempo | Drums | Parts (instrument) | Maqam | Notes |")
        sb.appendLine("|---|---|---|---|---|---|---|---|---|")
        for (s in named) {
            val parts = s.parts.joinToString(", ") { "${it.nameEn} (`${it.presetId}`)" }
            val notes = listOfNotNull(if (s.rubato) "rubato, no clock" else null, if (!s.chordFollow) "follows the maqam" else null).joinToString("; ")
            sb.appendLine("| ${s.nameEn} | ${s.nameHe} | ${s.group.en} | ${s.beatsPerBar}/${s.beatUnit} | ${s.tempo} (${s.tempoMin}–${s.tempoMax}) | " +
                "${s.rhythmId ?: "—"} | $parts | ${s.scale?.name?.removePrefix("MAQAM_")?.lowercase() ?: ""} | $notes |")
        }
        sb.appendLine()
        sb.appendLine("## Descriptions")
        sb.appendLine()
        for (s in named) {
            sb.appendLine("- **${s.nameEn}** (`${s.id}`): ${s.descriptionEn}  ")
            sb.appendLine("  ${s.descriptionHe}")
        }
        sb.appendLine()
        sb.appendLine("## Rhythm-derived bands per family")
        sb.appendLine()
        sb.appendLine("| Rhythm family | Rhythms | Group | Bass | Chords | Pad |")
        sb.appendLine("|---|---|---|---|---|---|")
        for ((style, list) in RhythmLibrary.all.groupBy { it.style }) {
            val s = StyleLibrary.forRhythm(list.first())
            fun preset(role: PartRole) = s.parts.firstOrNull { it.role == role }?.presetId?.let { "`$it`" } ?: "—"
            sb.appendLine("| ${style.en} | ${list.size} | ${s.group.en} | ${preset(PartRole.BASS)} | ${preset(PartRole.CHORD)} | ${preset(PartRole.PAD)} |")
        }
        File(root, "docs/STYLES.md").writeText(sb.toString())
    }
}
