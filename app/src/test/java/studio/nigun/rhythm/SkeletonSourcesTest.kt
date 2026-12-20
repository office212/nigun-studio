package studio.nigun.rhythm

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The core rhythms against their sources. Each reference is the dum/tek skeleton as the named
 * source teaches it (written from the published method books and reference sites named in the
 * table; no URLs are claimed). The library's MAIN A variation must reduce to exactly that skeleton.
 * If this fails, fix the rhythm in rhythm/Lib*.kt, not the reference.
 *
 * Darbuka rhythms are reduced with [RhythmAnalysis.skeleton] (doum = D, tek/slap = T, ka = k; ka is
 * ignored unless the reference writes it). Kit and klezmer rhythms are reduced by drum role, as the
 * "Structure" column of docs/RHYTHMS.md is: low strokes (kick, poyk) = D, back strokes (snare,
 * clap, rim) = T, strokes softer than [Ref.minVel] (ghost notes) are left out.
 */
class SkeletonSourcesTest {
    data class Ref(
        val id: String,
        val grid: Int,
        val skeleton: String,
        val source: String,
        /** reduce by drum role (kit / klezmer) instead of darbuka strokes */
        val byRole: Boolean = false,
        val minVel: Float = 0.55f,
        /** optional second layer for kit rhythms: the accented open metal (cymbal) on the same grid */
        val accents: String? = null,
    )

    private val maqamWorld = "MaqamWorld, Iqa'at pages"
    private val ramzy = "Hossam Ramzy, Rhythms of the Middle East (darbuka method)"
    private val turkish = "Turkish usul tables (TRT / standard makam theory texts)"
    private val klez = "Sapoznik, The Compleat Klezmer; Feldman, Klezmer: Music, History and Memory"

    private val refs = listOf(
        Ref("maqsum", 8, "D T - T D - T -", "$maqamWorld (Maqsum); $ramzy"),
        Ref("baladi", 8, "D D - T D - T -", "$maqamWorld (Baladi); $ramzy"),
        Ref("saidi", 8, "D T - D D - T -", "$maqamWorld (Sa'idi); $ramzy"),
        Ref("wahda", 8, "D - - T - - T -", "$ramzy (Wahda, Egyptian 3+3+2 usage)"),
        Ref("malfuf", 8, "D - - T - - T -", "$maqamWorld (Malfuf); $ramzy"),
        Ref("ayoub", 8, "D - - k D - T -", "$maqamWorld (Ayyub); $ramzy"),
        Ref("masmoudi_kabir", 8, "D D - T D - T T", "$maqamWorld (Masmudi Kabir), quarter-note grid"),
        Ref("samai_thaqil", 10, "D - - T - D D T - -", "$maqamWorld (Sama'i Thaqil)"),
        Ref("dawr_hindi", 7, "D T T D - T -", "$maqamWorld (Dawr Hindi)"),
        Ref("jurjina", 10, "D - T T - D - T - -", "$maqamWorld (Jurjina)"),
        // verified 2026-12 against the notation images of the MaqamWorld iqa' pages (maqamworld.com/en/iqaa/<name>.php)
        Ref("nawari", 8, "T D - T D - T -", "$maqamWorld (Nawari: T D s T | D s T s; Levantine folk and dabke)"),
        Ref("dabke_wedding", 8, "T D - T D - T -", "$maqamWorld (Nawari, the dabke skeleton) under the wedding tabl"),
        Ref("zaffa", 16, "D - T k T - T - D - T - T - - -", "$maqamWorld (Zaffa: D T-Ka T T | D T T s)"),
        Ref("zaffa_wedding", 16, "D - T k T - T - D - T - T - - -", "$maqamWorld (Zaffa) under the wedding tabl and sagat"),
        Ref("samai_darij", 3, "D T T", "$maqamWorld (Sama'i Darij 3/4: D T T)"),
        Ref("wahda_kabira", 16, "D - - T - - T - D - - - T - - -", "$maqamWorld (Wahda Kabira 8/4: D. T. T | D s T s)"),
        Ref("ciftetelli", 16, "D - - T - - T - D - D - T - - -", "$turkish (Çiftetelli 8/4, 3+3+2 then D D T)"),
        Ref("aqsaq", 9, "D - T - D - T - T", "$turkish (Aksak 9/8, 2+2+2+3); $maqamWorld (Aqsaq)"),
        Ref("laz", 7, "D - D - T - -", "Black Sea / Greek dance method books (Laz 7/8, 2+2+3)"),
        Ref("freylekhs", 4, "D T D T", "$klez (freylekhs: bass on the beat, afterbeat between)", byRole = true, minVel = 0.8f),
        Ref("bulgar", 8, "D - - - D - - -", "$klez (bulgar: bass on 1 and 3, 3+3+2 accents)", byRole = true, minVel = 0.8f,
            accents = "X - - X - - X -"),
        Ref("zhok", 3, "D - T", "$klez (hora / zhok: limping 3/8, long-short)", byRole = true, minVel = 0.8f),
        Ref("khosidl", 4, "D - T -", "$klez (khosidl: slow 2/4, bass and afterbeat)", byRole = true, minVel = 0.8f),
    )

    private fun roleSkeleton(r: Rhythm, p: RhythmPart, grid: Int, minVel: Float, d: (Int) -> Boolean, t: (Int) -> Boolean): String {
        require(p.steps % grid == 0)
        val f = p.steps / grid
        // the written skeleton (round 5: Main A plays soft ornament layers by default; they are not the skeleton)
        val lines = p.base ?: p.lines
        fun hit(sel: (Int) -> Boolean, s: Int) = lines.any { (n, l) -> sel(n) && (Rhythm.velocity(l[s]) ?: 0f) >= minVel }
        return (0 until grid).joinToString(" ") { i ->
            // the first bar's cycle only: skeletons are one cycle long
            val s = i * f
            when { hit(d, s) -> "D"; hit(t, s) -> "T"; else -> "-" }
        }
    }

    private fun skeletonOf(ref: Ref): String {
        val r = RhythmLibrary.byId(ref.id) ?: error("no rhythm ${ref.id}")
        val a = r.main
        val s = if (ref.byRole) roleSkeleton(r, a, ref.grid, ref.minVel, { DrumRole.of(it) == DrumRole.LOW }, { DrumRole.of(it) == DrumRole.BACK })
        else RhythmAnalysis.skeleton(r, a, grid = ref.grid)
        return if ('k' in ref.skeleton) s else s.replace('k', '-')
    }

    @Test fun coreSkeletonsMatchTheirSources() {
        val report = StringBuilder()
        val failures = ArrayList<String>()
        for (ref in refs) {
            val got = skeletonOf(ref)
            val ok = got == ref.skeleton
            report.appendLine("${if (ok) "ok  " else "FAIL"} ${ref.id.padEnd(15)} ${ref.skeleton.padEnd(32)} ${ref.source}")
            if (!ok) failures += "${ref.id}: library A = '$got', source = '${ref.skeleton}' (${ref.source})"
            ref.accents?.let { acc ->
                val r = RhythmLibrary.byId(ref.id)!!
                val gotAcc = roleSkeleton(r, r.main, ref.grid, ref.minVel, { DrumRole.of(it) == DrumRole.OPEN }, { false }).replace('D', 'X')
                if (gotAcc != acc) failures += "${ref.id} accents: library '$gotAcc', source '$acc'"
            }
        }
        println(report)
        assertTrue(failures.joinToString("\n"), failures.isEmpty())
    }

    /** Every core rhythm names its source in the library itself (shown with the rhythm). */
    @Test fun coreRhythmsNameTheirSource() {
        for (ref in refs.filter { !it.byRole }) {
            val r = RhythmLibrary.byId(ref.id)!!
            assertTrue("${ref.id} names its source", !r.source.isNullOrBlank())
        }
    }

    /** Where a rhythm declares its structure string, it says the same as the source. */
    @Test fun declaredStructuresAgree() {
        for (ref in refs) {
            val decl = RhythmLibrary.byId(ref.id)!!.structure ?: continue
            val clean = decl.substringBefore('(').replace("|", " ").split(' ').filter { it.isNotBlank() }.joinToString(" ")
            assertEquals("${ref.id} structure string", ref.skeleton, clean)
        }
    }

    /** Clean by default: chiftetelli A has no more strokes than any other variation, and only doum/tek plus at most one ka. */
    @Test fun chiftetelliIsCleanByDefault() {
        val r = RhythmLibrary.byId("ciftetelli")!!
        fun count(p: RhythmPart) = p.lines.values.sumOf { l -> l.count { it != '-' } }
        r.mains.drop(1).forEach { assertTrue("A is the sparsest (${it.label})", count(r.main) < count(it)) }
        assertTrue("A: at most one ka", (r.main.lines[Dn.KA]?.count { it != '-' } ?: 0) <= 1)
        assertTrue("A: only doum, tek and ka", r.main.lines.keys.all { it in setOf(Dn.DOUM, Dn.TEK, Dn.KA) })
    }
}
