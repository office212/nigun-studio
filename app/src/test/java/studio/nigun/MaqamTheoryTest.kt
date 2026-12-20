package studio.nigun

import java.io.File
import kotlin.math.abs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import studio.nigun.data.ProjectIo
import studio.nigun.model.Descent
import studio.nigun.model.MaqamContent
import studio.nigun.model.MaqamSearch
import studio.nigun.model.MaqamTuning
import studio.nigun.model.Maqamat
import studio.nigun.model.Project
import studio.nigun.model.ScaleFamily
import studio.nigun.model.ScaleType
import studio.nigun.model.TuningSchool
import studio.nigun.model.TuningSchool.EGYPTIAN
import studio.nigun.model.TuningSchool.IRAQI
import studio.nigun.model.TuningSchool.LEVANTINE
import studio.nigun.model.TuningSchool.TURKISH
import studio.nigun.model.ghammazDegree
import studio.nigun.model.modulationTargets
import studio.nigun.model.phraseNotes
import studio.nigun.model.sayrStations
import studio.nigun.model.scaleRun
import studio.nigun.model.stepTo
import studio.nigun.model.withMaqamOffset
import studio.nigun.model.withPitchClassCents

/** The maqam library: content, ajnas consistency, schools, tuning tables, search; writes docs/MAQAMAT.md. */
class MaqamTheoryTest {
    private val required = listOf("rast", "bayati", "hijaz", "nahawand", "kurd", "sikah", "saba", "ajam", "husseini", "muhayyar", "suznak",
        "nikriz", "nawa_athar", "hijaz_kar", "shadd_araban", "farahfaza", "bastanikar", "huzam", "iraq", "awj_iraq", "jiharkah", "mustaar")

    private fun m(id: String) = Maqamat.byId(id)!!

    @Test fun libraryCoversTheRequiredMaqamatWithNamesAndSources() {
        val ids = Maqamat.all.map { it.id }
        assertEquals("ids are unique", ids.size, ids.toSet().size)
        for (id in required) assertNotNull("missing $id", Maqamat.byId(id))
        // every maqam ScaleType has its MaqamInfo and the reverse
        ScaleType.entries.filter { it.family == ScaleFamily.MAQAM }.forEach { s -> assertNotNull("no info for $s", Maqamat.forScale(s)) }
        assertEquals(Maqamat.all.size, Maqamat.all.map { it.scale }.toSet().size)
        for (x in Maqamat.all) {
            assertTrue("${x.id} arabic", x.nameAr.any { it in '\u0600'..'\u06FF' })
            assertTrue("${x.id} hebrew", x.nameHe.any { it in '\u05D0'..'\u05EA' })
            assertTrue("${x.id} source", x.source.contains("MaqamWorld") || x.source.contains("Touma"))
            assertTrue("${x.id} sayr", x.sayrEn.length > 40 && x.sayrHe.length > 30)
            assertTrue("${x.id} phrase", x.phrases.isNotEmpty())
            assertTrue("${x.id} modulations", x.modulations.isNotEmpty())
            assertTrue(x.accompaniment in setOf("drone", "melodic", "light-chords"))
            assertEquals(x.scale.defaultRoot, x.tonic)
            assertTrue("${x.id} one ghammaz", x.ascending.count { it.ghammaz } == 1)
            assertTrue("${x.id} emphasis", x.ascending.any { it.emphasis })
            val n = x.ascending.size
            x.phrases.forEach { p -> assertEquals(p.degrees.size, p.beats.size); assertTrue(p.degrees.all { it in -n..2 * n }) }
        }
        // the drone / melodic families the takht needs
        for (id in listOf("sikah", "huzam", "saba", "hijaz")) assertEquals(id, "drone", m(id).accompaniment)
    }

    @Test fun degreesMatchScaleTypeAndTheirAjnas() {
        for (x in Maqamat.all) {
            assertEquals(x.id, x.scale.intervals.toList(), x.ascending.map { it.semi })
            assertEquals(x.id, x.scale.descIntervals?.toList(), x.descending?.map { it.semi })
            for (s in TuningSchool.entries) {
                for ((desc, place) in listOf(false to MaqamContent.placements(x.id), true to MaqamContent.descPlacements(x.id))) {
                    if (desc && x.descending == null) continue
                    val degs = if (desc) x.descending!! else x.ascending
                    val cents = (if (desc) x.centsDesc else x.centsAsc)[s]!!
                    assertEquals(0f, cents[0])
                    val owner = arrayOfNulls<Float>(degs.size); owner[0] = 0f
                    for ((jid, at) in place) {
                        val j = Maqamat.jinsById(jid)!!
                        val jc = j.cents[s]!!
                        assertEquals("${x.id} $jid steps vs semis", j.semis.size, jc.size)
                        for (k in 1 until j.semis.size) {
                            val d = at + k
                            if (d >= degs.size) break
                            assertEquals("${x.id} key of degree $d", degs[at].semi + j.semis[k], degs[d].semi)
                            if (owner[d] == null) owner[d] = cents[at] + jc[k]
                        }
                    }
                    for (d in degs.indices) {
                        val o = owner[d]
                        if (o == null) assertTrue("${x.id} degree $d has no jins and is not a sourced fixed degree", d in MaqamContent.fixedDegrees(x.id))
                        else assertEquals("${x.id} $s ${if (desc) "desc" else "asc"} degree $d from its jins", o, cents[d], 0.01f)
                    }
                    // rising, inside the octave, each step between a quarter tone and an augmented second (+ Awj's leading tone)
                    for (d in 1 until degs.size) assertTrue("${x.id} $s step $d", cents[d] - cents[d - 1] in 60f..345f)
                    assertTrue(cents.last() < 1200f - 40f)
                }
            }
        }
    }

    @Test fun neutralDegreesAreNotQuarterTonesAndSchoolsDiffer() {
        val rast = m("rast")
        val t = Maqamat.tuningCents(rast, 0, LEVANTINE, false)
        assertEquals(-45.4f, t[4], 0.05f)          // E half-flat: 354.6 c over C (MaqamWorld), not 350
        assertEquals(-36.3f, t[11], 0.15f)         // B half-flat: 361.6 c over G
        assertEquals(3.9f, t[2], 0.05f)            // D: a Pythagorean whole tone
        assertEquals(-15.1f, Maqamat.tuningCents(rast, 0, TURKISH, false)[4], 0.1f)   // AEU segah 17 commas
        assertEquals(-50f, Maqamat.tuningCents(rast, 0, EGYPTIAN, false)[4], 0.05f)
        assertTrue(Maqamat.tuningCents(rast, 0, IRAQI, false)[4] > t[4])
        // Bayati's second is lower in Egypt than in the Levant, higher in Turkey
        val bay = m("bayati")
        assertTrue(bay.centsAsc[EGYPTIAN]!![1] < bay.centsAsc[LEVANTINE]!![1] && bay.centsAsc[LEVANTINE]!![1] < bay.centsAsc[TURKISH]!![1])
        // Sikah: the tonic itself is low, by a different amount in each school
        val sik = m("sikah")
        val tonics = TuningSchool.entries.map { Maqamat.tuningCents(sik, 4, it, false)[4] }
        assertEquals(tonics.size, tonics.toSet().size)
        tonics.forEach { assertTrue(it < -10f && it > -55f) }
        // Saba: Touma's seconds (about 160 + 140, then 95)
        val saba = m("saba").centsAsc[LEVANTINE]!!
        assertEquals(294f, saba[2], 6f); assertEquals(95f, saba[3] - saba[2], 6f)
        // Hijaz: same in the Arabic schools (no source says otherwise), AEU in Turkish
        val hij = m("hijaz")
        assertEquals(hij.centsAsc[LEVANTINE], hij.centsAsc[EGYPTIAN])
        assertNotEquals(hij.centsAsc[LEVANTINE], hij.centsAsc[TURKISH])
        // within 30 c of MaqamWorld's own pages everywhere (the docs list every difference over 10 c)
        for (x in Maqamat.all) {
            val page = MaqamContent.maqamWorldPage[x.id] ?: continue
            val ours = x.centsAsc[LEVANTINE]!!
            page.forEachIndexed { i, c -> if (c != null) assertTrue("${x.id} degree ${i + 1}: ours ${ours[i]}, page $c", abs(ours[i] - c) <= 30f) }
        }
    }

    @Test fun projectTuningUsesSchoolDescentAndOffsets() {
        val p = Project(id = "p", name = "n", scale = ScaleType.MAQAM_RAST)
        assertEquals(TuningSchool.LEVANTINE, p.school)
        assertEquals(-45.4f, p.tuning()[4], 0.05f)
        assertEquals(-3.9f, p.tuning()[10], 0.05f)   // B-flat of the descent is in the table too
        assertEquals(-15.1f, p.copy(school = TURKISH).tuning()[4], 0.1f)
        // the player's fine tuning per degree, kept per maqam
        val q = p.withMaqamOffset(4, 8f)
        assertEquals(-37.4f, q.tuning()[4], 0.05f)
        assertEquals(-37.4f, q.copy(scale = ScaleType.MAQAM_BAYATI).copy(scale = ScaleType.MAQAM_RAST).tuning()[4], 0.05f)
        // a mandal sets an absolute pitch
        assertEquals(-50f, p.withPitchClassCents(4, -50f).tuning()[4], 0.01f)
        // Nahawand's A-flat: one pitch class tuned two ways; DESCENDING takes the Kurd one
        val nah = Project(id = "n", name = "n", scale = ScaleType.MAQAM_NAHAWAND)
        val conflicts = MaqamTuning.sharedConflicts(Maqamat.forScale(ScaleType.MAQAM_NAHAWAND)!!, LEVANTINE)
        assertTrue(8 in conflicts)
        assertNotEquals(nah.tuning()[8], nah.copy(descent = Descent.DESCENDING).tuning()[8], 0.1f)
        // old projects (no school, no offsets) load unchanged
        val json = ProjectIo.toJson(p)
        val old = json.replace(",\"school\":\"LEVANTINE\"", "").replace(",\"maqamOffsets\":{}", "")
        assertFalse(old.contains("school") || old.contains("maqamOffsets"))
        assertEquals(p, ProjectIo.fromJson(old))
        val q2 = q.copy(school = TURKISH)
        assertEquals(q2, ProjectIo.fromJson(ProjectIo.toJson(q2)))
    }

    @Test fun pathPrimitivesKnowTheirDirection() {
        val rast = m("rast")
        assertEquals(70, Maqamat.stepTo(rast, 0, 72, -1))     // C5 down: B-flat
        assertEquals(71, Maqamat.stepTo(rast, 0, 69, 1))      // A4 up: B half-flat
        assertEquals(listOf(60, 62, 64, 65, 67, 69, 71, 72, 70, 69, 67, 65, 64, 62, 60), Maqamat.scaleRun(rast, 0))
        val ph = Maqamat.phraseNotes(rast, 0, rast.phrases[1])
        assertTrue(ph.map { it.first }.contains(71) && ph.map { it.first }.contains(70))
        assertEquals(4, Maqamat.ghammazDegree(rast))
        val st = Maqamat.sayrStations(rast, 8)
        assertEquals(0, st.first()); assertEquals(0, st.last()); assertTrue(4 in st)
        assertEquals(8, st.size)
        assertEquals(7, Maqamat.sayrStations(m("muhayyar"), 6).first())
        // modulation targets sit on the maqam's own notes: Bayati from Rast on C is on D
        assertEquals(2, Maqamat.modulationTargets(rast, 0).first { it.first.id == "bayati" }.second)
        assertEquals(4, Maqamat.modulationTargets(rast, 2).first { it.first.id == "bayati" }.second)
    }

    @Test fun searchFindsHebrewArabicLatinAndAliases() {
        fun first(q: String) = MaqamSearch.search(q).firstOrNull()?.id
        assertEquals("rast", first("rast")); assertEquals("rast", first("ראסט")); assertEquals("rast", first("راست"))
        assertEquals("saba", first("Sabah")); assertEquals("saba", first("صَبا")); assertEquals("saba", first("צבא"))
        assertEquals("sikah", first("Segah")); assertEquals("sikah", first("sika")); assertEquals("sikah", first("סיכה"))
        assertEquals("huzam", first("Houzam")); assertEquals("huzam", first("Hüzzam")); assertEquals("huzam", first("هُزام"))
        assertEquals("hijaz_kar", first("Hijazkar")); assertEquals("hijaz_kar", first("hijaz kar")); assertEquals("hijaz_kar", first("Hicazkar"))
        assertEquals("bayati", first("Bayyati")); assertEquals("bayati", first("Beyati")); assertEquals("bayati", first("بياتى"))
        assertEquals("ajam", first("אג'ם")); assertEquals("ajam", first("עגם")); assertEquals("ajam", first("'Ajam"))
        assertEquals("nawa_athar", first("نوا أثر")); assertEquals("nawa_athar", first("נווה אתר"))
        assertEquals("bastanikar", first("Bustanikar")); assertEquals("bastanikar", first("בסתא ניגאר")); assertEquals("bastanikar", first("Bestenigâr"))
        assertEquals("awj_iraq", first("אווג'")); assertEquals("iraq", first("עיראק")); assertEquals("mustaar", first("Musta‘ar"))
        assertEquals("jiharkah", first("ג'יחארקאה")); assertEquals("farahfaza", first("Ferahfeza")); assertEquals("husseini", first("Hüseyni"))
        assertTrue(MaqamSearch.search("zzzz").isEmpty())
    }

    /** docs/MAQAMAT.md: the full cents tables per school, the sources, and every difference from MaqamWorld's pages. */
    @Test fun writeDocs() {
        val root = generateSequence(File("").absoluteFile) { it.parentFile }.firstOrNull { File(it, "settings.gradle.kts").exists() } ?: return
        val sb = StringBuilder()
        fun f(x: Float) = String.format("%.1f", x)
        sb.appendLine("# Maqamat: tuning tables and sources\n")
        sb.appendLine("Generated by `MaqamTheoryTest` from `app/src/main/java/studio/nigun/model/MaqamContent.kt`. Do not edit by hand.\n")
        sb.appendLine("${Maqamat.all.size} maqamat, ${Maqamat.jins.size} ajnas, 4 tuning schools. Cents are above the tonic (1200 = octave); " +
            "\"ET\" columns are the offsets from equal temperament the engine plays (per pitch class, with the maqam on its traditional tonic).\n")
        sb.appendLine("## How the numbers were made\n")
        sb.appendLine("""- **Levantine / Syrian (default)**: MaqamWorld (Johnny Farraj and Sami Abu Shumays, maqamworld.com, pages fetched 2026-12-20). Every MaqamWorld maqam and jins page plays its notes at stated frequencies (C4 = 260.74 Hz, A4 = 440 Hz, neutral notes marked "variable", Hijaz steps "tuned up/down"); our cents are computed from those Hz. Natural notes are therefore Pythagorean (whole tone 203.9 c, fourth 498.0 c, fifth 702.0 c), as an oud tuned in fourths gives them.
- **Egyptian** [uncertain]: the 24-tone values adopted for notation at the Cairo Congress of Arab Music (1932) for the neutral steps (350 c over the tonic for Rast's third), with Scott Marcus's finding (*Arab Music Theory in the Modern Period*, PhD UCLA 1989; "The Interface between Theory and Practice: Intonation in Arab Music", *Asian Music* 24/2, 1993) that Bayati's neutral second is played lower than Rast's. We had no measured Egyptian table; values not named in the jins notes are the Levantine ones.
- **Iraqi** [uncertain]: no measured table was available to us. The neutral steps are placed between the Levantine and the Turkish ones, following the usual description of Iraqi (and Aleppine) intonation as closer to the Turkish, with a higher sikah. A starting point to tune by ear.
- **Turkish (makam)**: the Arel-Ezgi-Uzdilek system: 53 Holdrian commas per octave (22.64 c); tetrachords in commas (Rast 9+8+5, Uşşak 8+5+9, Hicaz 5+12+5, Kürdi 4+9+9, Bûselik 9+4+9, Çârgâh 9+9+4, Saba 8+5+5, Segah 5+9). AEU is the written theory; many Turkish players play segah and eviç lower than AEU.
- **Saba** is cross-checked with Habib Hassan Touma, *The Music of the Arabs* (1996), p. 45: seconds of about 160 and 140 c, then a minor second of about 95 c.
- A quarter tone is an approximation, never the value: nothing in the app tunes to 24-tone equal temperament unless you choose those cents yourself.
- A maqam's degrees are built from its ajnas: each jins is placed with its tonic on a degree, a degree takes its cents from the first (lowest) jins that reaches it. A test (`degreesMatchScaleTypeAndTheirAjnas`) recomputes every degree from the ajnas.
- Sikah-family tonics (E or B half-flat) are placed so that the natural note above them (F, C; G for Mustaar) stays in equal temperament.
""")
        sb.appendLine("## Ajnas\n")
        sb.appendLine("| Jins | Arabic | Hebrew | Keys | Levantine | Egyptian | Iraqi | Turkish |")
        sb.appendLine("|---|---|---|---|---|---|---|---|")
        for (j in Maqamat.jins) sb.appendLine("| ${j.nameEn} | ${j.nameAr} | ${j.nameHe} | ${j.semis.joinToString(" ")} | " +
            TuningSchool.entries.joinToString(" | ") { s -> j.cents[s]!!.joinToString(" ") { f(it) } } + " |")
        sb.appendLine()
        for (j in Maqamat.jins) sb.appendLine("- **${j.nameEn}**: ${j.note}")
        sb.appendLine("\n## Maqamat\n")
        sb.appendLine("| Maqam | Arabic | Hebrew | Family | Tonic | Ajnas | Descends differently | Accompaniment |")
        sb.appendLine("|---|---|---|---|---|---|---|---|")
        val names = arrayOf("C", "C#", "D", "D#", "E", "F", "F#", "G", "G#", "A", "A#", "B")
        for (x in Maqamat.all) sb.appendLine("| ${x.nameEn} | ${x.nameAr} | ${x.nameHe} | ${x.family} | ${names[x.tonic]} | " +
            "${Maqamat.jinsById(x.lowerJins)!!.nameEn} + ${Maqamat.jinsById(x.upperJins)!!.nameEn} | ${if (x.descending != null) "yes" else ""} | ${x.accompaniment} |")
        for (x in Maqamat.all) {
            sb.appendLine("\n### ${x.nameEn} · ${x.nameAr} · ${x.nameHe}\n")
            sb.appendLine("Also: ${x.aliases.joinToString(", ")}.\n")
            sb.appendLine("${x.sayrEn}\n")
            sb.appendLine("Ghammaz: degree ${Maqamat.ghammazDegree(x) + 1}. Emphasised: ${x.ascending.indices.filter { x.ascending[it].emphasis }.joinToString { "${it + 1}" }}." +
                " Passing: ${x.ascending.indices.filter { x.ascending[it].passing }.joinToString { "${it + 1}" }.ifEmpty { "—" }}." +
                " Modulates to: ${x.modulations.mapNotNull { Maqamat.byId(it)?.nameEn }.joinToString()}.\n")
            sb.appendLine("| Degree | Key | " + TuningSchool.entries.joinToString(" | ") { "${it.en} (c)" } + " | Levantine ET | MaqamWorld page (c) |")
            sb.appendLine("|---|---|---|---|---|---|---|---|")
            val tl = Maqamat.tuningCents(x, x.tonic, LEVANTINE, false)
            val page = MaqamContent.maqamWorldPage[x.id]
            x.ascending.forEachIndexed { i, d ->
                val pc = Math.floorMod(x.tonic + d.semi, 12)
                val pg = page?.getOrNull(i)
                val diff = if (pg != null && abs(pg - x.centsAsc[LEVANTINE]!![i]) > 10f) " (differs by ${f(x.centsAsc[LEVANTINE]!![i] - pg)})" else ""
                sb.appendLine("| ${i + 1}${if (d.ghammaz) " (gh)" else ""} | ${names[pc]} | " + TuningSchool.entries.joinToString(" | ") { s -> f(x.centsAsc[s]!![i]) } +
                    " | ${String.format("%+.1f", tl[pc])} | ${pg?.let { f(it) + diff } ?: "—"} |")
            }
            if (x.descending != null) {
                sb.appendLine("\nDescending:\n")
                sb.appendLine("| Degree | Key | " + TuningSchool.entries.joinToString(" | ") { "${it.en} (c)" } + " |")
                sb.appendLine("|---|---|---|---|---|---|")
                x.descending!!.forEachIndexed { i, d ->
                    sb.appendLine("| ${i + 1} | ${names[Math.floorMod(x.tonic + d.semi, 12)]} | " + TuningSchool.entries.joinToString(" | ") { s -> f(x.centsDesc[s]!![i]) } + " |")
                }
                for (s in TuningSchool.entries) {
                    val c = MaqamTuning.sharedConflicts(x, s)
                    if (c.isNotEmpty()) sb.appendLine("\n${s.en}: the same key is tuned differently going down: " + c.entries.joinToString { (semi, d) ->
                        "${names[Math.floorMod(x.tonic + semi, 12)]} ${String.format("%+.1f", d)} c" } +
                        ". The engine holds one value per pitch class: the project's Descent choice decides (Descending = the descending value, otherwise the ascending one).")
                }
            }
            sb.appendLine("\nSource: ${x.source}")
        }
        sb.appendLine("\n## Not included\n")
        sb.appendLine("- Sikah Baladi: MaqamWorld says none of its intervals match just or equal intonation and it cannot be notated; left out rather than guessed.")
        sb.appendLine("- Kirdan, Sazkar, Dalanshin, Suzdalara, Ajam Ushayran, Hijazkar Kurd, Nahawand Murassa', Lami: MaqamWorld pages exist; not added in this round (several are sayr variants of maqamat above).")
        sb.appendLine("- Rahat al-Arwah (Huzam on B), Shahnaz and Suzidil (Hijazkar on D and A), Yakah (Nairuz on G): named transpositions, found by search under the maqam they transpose.")
        sb.appendLine("- \"Bustanikar\" and \"Bastanigar\" are two spellings of one maqam (بسته نكار), counted once.")
        File(root, "docs").mkdirs()
        File(root, "docs/MAQAMAT.md").writeText(sb.toString())
    }
}
