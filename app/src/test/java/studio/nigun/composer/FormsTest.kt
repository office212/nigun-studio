package studio.nigun.composer

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import studio.nigun.arranger.TakhtMaqam
import studio.nigun.arranger.TaqsimFollower
import studio.nigun.model.Descent

/** The forms as structures: the taqsim's maqam path, the khana/taslim forms, the muwashshah, the dulab; and the taqsim follower. */
class FormsTest {
    private val bayati = TakhtMaqam.byId("bayati")!!
    private val rast = TakhtMaqam.byId("rast")!!

    private fun inMaqam(id: String, root: Int, pitch: Int) = TakhtMaqam.byId(id)!!.scale.contains(root, pitch, Descent.AUTO)

    @Test fun taqsimWalksTheMaqamPath() {
        for ((m, root) in listOf(bayati to 2, rast to 0, TakhtMaqam.byId("hijaz")!! to 2, TakhtMaqam.byId("saba")!! to 2, TakhtMaqam.byId("sikah")!! to 4)) {
            val t = Forms.taqsim(m, root, seed = 3)
            val kinds = t.sections.map { it.kind }
            println("${m.id}: " + t.sections.joinToString(" -> ") { "${it.kind}(${it.maqamId})" })
            assertEquals("${m.id} path", listOf("opening", "ghammaz", "upper", "modulation", "return"), kinds)
            val gh = TakhtMaqam.ghammazSemi(m)
            fun rel(p: Int) = Math.floorMod(p - root, 12)
            // every section in its maqam
            for (s in t.sections) for (n in t.notesIn(s)) assertTrue("${m.id} ${s.kind}: ${n.pitch} in ${s.maqamId}", inMaqam(s.maqamId, s.root, n.pitch))
            // the opening closes on the tonic; the ghammaz section dwells on and ends on the ghammaz
            assertEquals(0, rel(t.notesIn(t.section("opening")[0]).last().pitch))
            val ghs = t.notesIn(t.section("ghammaz")[0])
            assertEquals("${m.id}: ghammaz section ends on the ghammaz", gh, rel(ghs.last().pitch))
            val ghDwell = ghs.filter { rel(it.pitch) == gh }.sumOf { it.length }.toDouble() / ghs.sumOf { it.length }
            assertTrue("${m.id}: the ghammaz is held longest there (${"%.2f".format(ghDwell)})", ghDwell >= 0.3)
            // the upper jins goes higher than the ghammaz section
            assertTrue(t.notesIn(t.section("upper")[0]).maxOf { it.pitch } > ghs.maxOf { it.pitch })
            // the modulation is to one of the maqam's usual modulations and ends on its tonic
            val mod = t.section("modulation")[0]
            assertTrue("${m.id}: modulates to a related maqam (${mod.maqamId})", mod.maqamId in m.modulations && mod.maqamId != m.id)
            assertEquals(Math.floorMod(mod.root, 12), Math.floorMod(t.notesIn(mod).last().pitch, 12))
            // and returns: the last note is the home tonic, held (a qafla)
            val last = t.notes.last()
            assertEquals(0, rel(last.pitch)); assertTrue("qafla held", last.length >= 3 * 960)
            // free rhythm: several different note lengths
            assertTrue(t.notes.map { it.length / 100 }.distinct().size >= 4)
        }
    }

    @Test fun samaiAndLongaHaveKhanatAndTaslim() {
        for (f in listOf(Forms.samai(bayati, 2), Forms.longa(TakhtMaqam.byId("nahawand")!!, 0), Forms.bashraf(rast, 0))) {
            val kinds = f.sections.map { it.kind }
            println("${f.form}: " + f.sections.joinToString(" | ") { "${it.name} ${it.num}/${it.den} ${(it.endTick - it.startTick) / (960 * 4 * it.num / it.den)} bars" })
            assertEquals("${f.form}: khana, taslim x4", List(4) { listOf("khana", "taslim") }.flatten(), kinds)
            // the taslim is the same music every time
            val taslims = f.section("taslim").map { s -> f.notesIn(s).map { Triple(it.start - s.startTick, it.pitch, it.length) } }
            assertTrue("${f.form}: taslim repeated note for note", taslims.all { it == taslims[0] } && taslims[0].isNotEmpty())
            // khanat differ from each other
            val khanat = f.section("khana").map { s -> f.notesIn(s).map { it.pitch } }
            assertEquals(4, khanat.distinct().size)
            // every khana and taslim ends on the tonic of its maqam
            for (s in f.sections) assertEquals("${f.form} ${s.name} ends on its tonic", Math.floorMod(s.root, 12), Math.floorMod(f.notesIn(s).last().pitch, 12))
        }
        val samai = Forms.samai(bayati, 2)
        assertTrue("sama'i in 10/8", samai.section("khana").take(3).all { it.num == 10 && it.den == 8 })
        assertTrue("the fourth khana in a triple meter", samai.section("khana")[3].let { it.num == 3 && it.den == 4 })
        // round 6: khana 2 modulates, khana 3 goes up (the common plan; Forms.khanaTaslim)
        assertTrue("the second khana modulates", samai.section("khana")[1].maqamId != bayati.id)
        assertTrue("the third khana is higher than the first", samai.notesIn(samai.section("khana")[2]).map { it.pitch }.average() > samai.notesIn(samai.section("khana")[0]).map { it.pitch }.average())
        val longa = Forms.longa(TakhtMaqam.byId("nahawand")!!, 0)
        assertTrue("longa in 2/4", longa.section("taslim").all { it.num == 2 && it.den == 4 })
    }

    @Test fun muwashshahAndDulab() {
        val m = Forms.muwashshah(TakhtMaqam.byId("hijaz")!!, 2)
        assertEquals(listOf("dawr", "dawr", "khana", "qafla"), m.sections.map { it.kind })
        val d1 = m.notesIn(m.sections[0]).map { it.pitch }; val q = m.notesIn(m.sections[3]).map { it.pitch }
        assertEquals("the qafla brings the dawr back", d1, q)
        assertTrue("the khana goes higher", m.notesIn(m.sections[2]).maxOf { it.pitch } >= d1.max())
        val dul = Forms.dulab(rast, 0)
        assertEquals(1, dul.sections.size)
        val half = dul.notes.size / 2
        assertEquals("a dulab repeats its phrase", dul.notes.take(half).map { it.pitch }, dul.notes.drop(half).map { it.pitch })
    }

    @Test fun theDroneFollowsTheTaqsim() {
        val f = TaqsimFollower(bayati, 2)
        var t = 0L
        val changes = ArrayList<Pair<Long, Int>>()
        fun play(note: Int, ms: Long) { f.noteOn(note, t)?.let { changes += t to it.root }; t += ms }
        // tonic area: D E F E D C D (MIDI 62...)
        for (n in listOf(62, 64, 65, 64, 62, 60, 62)) play(n, 600)
        assertEquals("stays on the tonic in the opening", TaqsimFollower.Region.TONIC, f.region)
        // dwelling on the upper jins: G A Bb A G (ghammaz G = 67)
        for (n in listOf(67, 69, 70, 69, 67, 69, 67, 70, 69, 67)) play(n, 700)
        assertEquals("moved to the ghammaz", TaqsimFollower.Region.GHAMMAZ, f.region)
        assertEquals(7, changes.last().second)   // G
        // a quick passing tonic does not bring it home
        play(62, 150); play(67, 800)
        assertEquals(TaqsimFollower.Region.GHAMMAZ, f.region)
        // a long tonic (qafla) does
        play(62, 2000); play(64, 300)
        assertEquals(TaqsimFollower.Region.TONIC, f.region)
        assertEquals(2, changes.last().second)
        println("drone changes (ms -> root): $changes")
    }
}
