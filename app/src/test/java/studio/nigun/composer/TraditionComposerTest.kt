package studio.nigun.composer

import kotlin.math.abs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import studio.nigun.arranger.TakhtMaqam
import studio.nigun.model.Descent
import studio.nigun.model.MaqamInfo
import studio.nigun.model.Note
import studio.nigun.model.PPQ
import studio.nigun.model.ScaleType

/**
 * Round 6: the composer's forms measured as music, not as "it runs". Each test prints what it
 * measured (the numbers in the report come from here).
 */
class TraditionComposerTest {
    private fun maqam(id: String) = TakhtMaqam.byId(id)!!
    private fun rel(p: Int, root: Int) = Math.floorMod(p - root, 12)

    /** absolute scale degrees of [notes] in [scale] on [root] (octave * size + degree) */
    private fun degrees(notes: List<Note>, scale: ScaleType, root: Int): List<Int> = notes.map { n ->
        val d = scale.degreeOfAny(Math.floorMod(root, 12), n.pitch)
        val iv = if (scale.degreeOf(Math.floorMod(root, 12), n.pitch) >= 0) scale.intervals[d] else scale.intervals(true)[d]
        Math.floorDiv(n.pitch - Math.floorMod(root, 12) - iv, 12) * scale.intervals.size + d
    }

    /** share of 4-note step patterns heard more than once (motifs developed) and of distinct ones (novelty) */
    private fun motivic(degs: List<Int>): Pair<Double, Double> {
        val steps = degs.zipWithNext { a, b -> b - a }
        val windows = steps.windowed(3)
        if (windows.isEmpty()) return 0.0 to 0.0
        val counts = windows.groupingBy { it }.eachCount()
        val repeated = windows.count { counts.getValue(it) >= 2 }.toDouble() / windows.size
        val novelty = counts.size.toDouble() / windows.size
        return repeated to novelty
    }

    private fun breathRatio(pc: FormPiece): Double = pc.rests.sumOf { it.second }.toDouble() / pc.endTick

    @Test fun taqsimIsAPathWithPhrasesBreathAndDevelopment() {
        val cases = listOf("bayati" to 2, "rast" to 0, "hijaz" to 2, "saba" to 2, "nahawand" to 0, "sikah" to 4, "kurd" to 2)
        var graces = 0; var legato = 0
        for ((id, root) in cases) for (seed in 1L..4L) {
            val m = maqam(id)
            val t = Forms.taqsim(m, root, seed = seed, modulations = 2)
            val kinds = t.sections.map { it.kind }
            val mods = t.section("modulation")
            assertEquals("$id/$seed: the path in order", listOf("opening", "ghammaz", "upper") + List(mods.size) { "modulation" } + "return", kinds)
            assertTrue("$id: at least one modulation", mods.isNotEmpty())
            assertEquals("$id: two different modulations when two are playable", minOf(2, Forms.playableModulations(m, root).size), mods.map { it.maqamId }.distinct().size)
            for (s in t.sections) for (n in t.notesIn(s)) assertTrue("$id ${s.kind}: ${n.pitch} in ${s.maqamId}", TakhtMaqam.byId(s.maqamId)!!.scale.contains(s.root, n.pitch, Descent.AUTO))
            // the regions climb: opening below the ghammaz section below the upper jins
            fun mean(k: String) = t.notesIn(t.section(k)[0]).map { it.pitch }.average()
            assertTrue("$id: opening < ghammaz < upper (${mean("opening")}, ${mean("ghammaz")}, ${mean("upper")})", mean("opening") < mean("ghammaz") && mean("ghammaz") < mean("upper"))
            // each modulation is entered on a pivot both maqamat play at the same pitch
            var prev: MaqamInfo = m; var prevRoot = root
            for (s in mods + t.section("return")) {
                val tm = maqam(s.maqamId)
                val first = t.notesIn(s).first().pitch
                assertTrue("$id: ${s.kind} enters on a note of ${prev.id}", prev.scale.contains(prevRoot, first, Descent.AUTO))
                assertEquals("$id: the pivot is in tune in both", prev.scale.tuningCents(prevRoot)[Math.floorMod(first, 12)], tm.scale.tuningCents(s.root)[Math.floorMod(first, 12)], 0.5f)
                prev = tm; prevRoot = s.root
            }
            // returns home with the qafla: the last note the tonic, held
            assertEquals(0, rel(t.notes.last().pitch, root)); assertTrue(t.notes.last().length >= 3 * PPQ)
            // breath: rests are a real part of it
            val br = breathRatio(t)
            assertTrue("$id/$seed breath ratio %.2f".format(br), br in 0.06..0.30)
            // phrases of different lengths
            val lens = t.phrases.map { (a, b) -> Math.round((b - a) / (PPQ / 2.0)) }
            assertTrue("$id: phrase lengths vary ($lens)", lens.distinct().size >= 4 && t.phrases.size >= 8)
            // motifs come back (repetition, sequence) but it is not a loop
            val homeNotes = t.sections.filter { it.maqamId == m.id }.flatMap { t.notesIn(it) }
            val (rep, nov) = motivic(degrees(homeNotes, m.scale, root))
            assertTrue("$id/$seed: developed motifs %.2f, novelty %.2f".format(rep, nov), rep >= 0.2 && nov >= 0.3)
            graces += t.notes.zipWithNext().count { (a, b) -> a.length <= PPQ / 8 && b.start - a.start <= PPQ / 8 && abs(a.pitch - b.pitch) in 1..3 }
            legato += t.notes.zipWithNext().count { (a, b) -> a.end > b.start && a.pitch != b.pitch }
            if (seed == 1L) println("taqsim $id: ${t.sections.joinToString(" -> ") { "${it.kind}(${it.maqamId}) %.0fs".format((it.endTick - it.startTick) / PPQ.toDouble()) }}" +
                "; ${t.notes.size} notes, ${t.phrases.size} phrases, breath %.2f, developed %.2f, novelty %.2f".format(br, rep, nov))
        }
        println("taqsim ornaments over ${cases.size * 4} pieces: $graces grace notes/mordents, $legato legato (slide) joins")
        assertTrue(graces >= cases.size * 4 && legato >= cases.size)
    }

    @Test fun rastTakesTheDescendingFormOnlyOnTheWayDown() {
        val rast = maqam("rast")
        var bflat = 0; var bhalf = 0
        for (seed in 1L..6L) {
            val t = Forms.taqsim(rast, 0, seed = seed)
            for (s in t.sections.filter { it.maqamId == "rast" }) {
                val ns = t.notesIn(s)
                ns.zipWithNext().forEach { (a, b) ->
                    if (rel(b.pitch, 0) == 10) { bflat++; assertTrue("seed $seed: B-flat reached from above (${a.pitch} -> ${b.pitch})", a.pitch >= b.pitch) }
                    if (rel(b.pitch, 0) == 11) { bhalf++; assertTrue("seed $seed: B half-flat reached from below (${a.pitch} -> ${b.pitch})", a.pitch <= b.pitch) }
                    // never the two forms of one degree back to back
                    assertTrue("seed $seed: no B-flat <-> B half-flat flip", setOf(rel(a.pitch, 0), rel(b.pitch, 0)) != setOf(10, 11) || a.pitch / 12 != b.pitch / 12)
                }
            }
        }
        println("rast taqsim: $bflat B-flats (all descending), $bhalf B half-flats (all ascending)")
        assertTrue(bflat > 0 && bhalf > 0)
    }

    @Test fun samaiAndLongaStructureIsExact() {
        val bar = { num: Int, den: Int -> PPQ * 4L * num / den }
        val samai = Forms.samai(maqam("bayati"), 2, seed = 5)
        val longa = Forms.longa(maqam("nahawand"), 0, seed = 5)
        for ((pc, expect) in listOf(
            samai to listOf("khana 10/8 4", "taslim 10/8 4", "khana 10/8 4", "taslim 10/8 4", "khana 10/8 4", "taslim 10/8 4", "khana 3/4 8", "taslim 10/8 4"),
            longa to listOf("khana 2/4 8", "taslim 2/4 8", "khana 2/4 8", "taslim 2/4 8", "khana 2/4 8", "taslim 2/4 8", "khana 3/4 8", "taslim 2/4 8"))) {
            val got = pc.sections.map { "${it.kind} ${it.num}/${it.den} ${(it.endTick - it.startTick) / bar(it.num, it.den)}" }
            println("${pc.form}: $got")
            assertEquals(expect, got)
            for (s in pc.sections) {
                assertEquals("${s.name}: whole bars", 0L, (s.endTick - s.startTick) % bar(s.num, s.den))
                val ns = pc.notesIn(s)
                assertTrue("${s.name}: every note inside", ns.all { it.end <= s.endTick + 1 })
                assertTrue("${s.name}: on the sixteenth grid", ns.all { (it.start - s.startTick) % (PPQ / 4) == 0L })
                for (n in ns) assertTrue("${s.name}: ${n.pitch} in ${s.maqamId}", maqam(s.maqamId).scale.contains(s.root, n.pitch, Descent.AUTO))
                assertEquals("${s.name} ends on its tonic", Math.floorMod(s.root, 12), Math.floorMod(ns.last().pitch, 12))
                // the bar is full: notes and the last note's breath cover it
                val bars = (s.endTick - s.startTick) / bar(s.num, s.den)
                for (b in 0 until bars) assertTrue("${s.name} bar $b has a downbeat", ns.any { it.start == s.startTick + b * bar(s.num, s.den) })
            }
            val taslims = pc.section("taslim").map { s -> pc.notesIn(s).map { Triple(it.start - s.startTick, it.pitch, it.length) } }
            assertTrue("taslim note for note", taslims.all { it == taslims[0] })
            val k = pc.section("khana")
            assertNotEquals("khana 2 modulates", pc.maqamId, k[1].maqamId)
            val mean = k.map { s -> pc.notesIn(s).map { it.pitch }.average() }
            assertTrue("khana 3 is the highest (${mean})", mean[2] == mean.max())
            // the four khanat each have their own melody
            assertEquals(4, k.map { s -> pc.notesIn(s).map { it.pitch } }.distinct().size)
            // phrases are four bars
            for ((a, b) in pc.phrases) assertTrue("${pc.form}: phrase of 4 bars (${b - a})", listOf(bar(10, 8), bar(2, 4), bar(3, 4)).any { b - a == 4 * it })
        }
        // the longa runs in sixteenths, the sama'i walks
        fun sixteenthShare(pc: FormPiece) = pc.notes.zipWithNext().count { (a, b) -> b.start - a.start == PPQ / 4L }.toDouble() / pc.notes.size
        println("sixteenth share: longa %.2f, sama'i %.2f".format(sixteenthShare(longa), sixteenthShare(samai)))
        assertTrue(sixteenthShare(longa) > 0.3 && sixteenthShare(longa) > 2 * sixteenthShare(samai))
    }

    @Test fun freylekhsHasSectionsOfFourAndEightBarPhrases() {
        for (scale in listOf(ScaleType.SHTAYGER_AHAVA_RABBAH, ScaleType.SHTAYGER_MI_SHEBERACH)) for (seed in 1L..3L) {
            val f = Nigunim.freylekhs(scale, 2, seed)
            val bar = PPQ * 2L
            assertEquals(listOf("A", "A", "B", "B", "C", "C"), f.sections.map { it.kind })
            assertTrue(f.sections.all { it.num == 2 && it.den == 4 && it.endTick - it.startTick == 8 * bar })
            for ((a, b) in f.phrases) assertEquals("phrase of four bars", 4 * bar, b - a)
            assertEquals(12, f.phrases.size)
            for (n in f.notes) assertTrue("${n.pitch} in $scale", scale.contains(2, n.pitch))
            // each section repeats note for note; the section ends on the tonic, its first phrase does not
            for (k in listOf("A", "B", "C")) {
                val (s1, s2) = f.section(k)
                assertEquals(f.notesIn(s1).map { it.start - s1.startTick to it.pitch }, f.notesIn(s2).map { it.start - s2.startTick to it.pitch })
                assertEquals("$k ends on the tonic", 2, Math.floorMod(f.notesIn(s1).last().pitch, 12))
            }
            fun mean(k: String) = f.notesIn(f.section(k)[0]).map { it.pitch }.average()
            assertTrue("B is higher than A", mean("B") > mean("A"))
            // the band's chords are the mode's own triads, the tonic most of all
            assertTrue(f.chords.isNotEmpty() && f.chords.first().root == 2)
            assertTrue("more than one chord", f.chords.map { it.root to it.type }.distinct().size >= 2)
            if (seed == 1L) println("freylekhs $scale: ${f.notes.size} notes, chords ${f.chords.map { studio.nigun.model.NOTE_NAMES_SHARP[it.root] + (if (it.type == "MIN") "m" else "") }.distinct()}, " +
                "sixteenths ${f.notes.zipWithNext().count { (a, b) -> b.start - a.start == PPQ / 4L }}/${f.notes.size}")
        }
        // Ahava Rabbah on D harmonises with D major and G minor (and C minor / E-flat): the klezmer harmony
        val ch = Nigunim.freylekhs(ScaleType.SHTAYGER_AHAVA_RABBAH, 2, 1).chords.map { it.root to it.type }.toSet()
        assertTrue("D major", (2 to "MAJ") in ch)
        assertTrue("every chord a triad of the mode", ch.all { (r, t) -> (if (t == "MAJ") listOf(0, 4, 7) else listOf(0, 3, 7)).all { ScaleType.SHTAYGER_AHAVA_RABBAH.contains(2, r + it) } })
    }

    @Test fun slowNigunBreathesRisesAndReturns() {
        for (seed in 1L..5L) {
            val n = Nigunim.slowNigun(ScaleType.SHTAYGER_AHAVA_RABBAH, 2, seed)
            val bar = PPQ * 3L
            assertEquals(listOf("A", "A2", "B", "A"), n.sections.map { it.kind })
            assertTrue(n.sections.all { it.num == 3 && it.den == 4 && it.endTick - it.startTick == 8 * bar })
            for ((a, b) in n.phrases) assertEquals("phrase of four bars", 4 * bar, b - a)
            for (x in n.notes) assertTrue(ScaleType.SHTAYGER_AHAVA_RABBAH.contains(2, x.pitch))
            val (a1, a2) = n.section("A")
            assertEquals("the first part returns", n.notesIn(a1).map { it.start - a1.startTick to it.pitch }, n.notesIn(a2).map { it.start - a2.startTick to it.pitch })
            val top = n.notes.maxOf { it.pitch }
            val b = n.section("B")[0]
            assertTrue("the climax is in B", n.notesIn(b).any { it.pitch == top } && n.notes.filter { it.pitch == top }.all { it.start >= b.startTick && it.start < b.endTick })
            assertEquals("ends on the tonic", 2, Math.floorMod(n.notes.last().pitch, 12))
            assertTrue("the last note is held", n.notes.last().length >= 2 * PPQ)
            val br = breathRatio(n)
            assertTrue("breath %.2f".format(br), br in 0.05..0.25)
            // "ya-ba-BAM": two short notes into a long one
            val yabam = n.notes.windowed(3).count { (x, y, z) -> x.length <= PPQ / 2 && y.length <= PPQ / 2 && z.length >= 2 * PPQ * 0.9 && y.start - x.start <= PPQ / 2 }
            val (rep, nov) = motivic(degrees(n.notes, ScaleType.SHTAYGER_AHAVA_RABBAH, 2))
            println("slow nigun seed $seed: ${n.notes.size} notes, breath %.2f, ya-ba-BAM %d, peak %d in B, developed %.2f, novelty %.2f".format(br, yabam, top, rep, nov))
            assertTrue(rep >= 0.3 && nov >= 0.2)
        }
    }

    @Test fun continuationStartsFromThePhraseAndLandsOnTheTonicOrGhammaz() {
        val bayati = maqam("bayati")
        // a Bayati phrase on D: D E½♭ F G F E½♭ (eighths) then F held
        val e = PPQ / 2L
        val phrase = listOf(62, 64, 65, 67, 65, 64, 65).mapIndexed { i, p -> Note(p, i * e, if (i == 6) 2 * e - 20 else e - 20, 0.7f) }
        val bar = PPQ * 4L
        val outs = HashSet<List<Int>>()
        for (seed in 1L..12L) for (ending in Continuation.Ending.entries) {
            val s = Continuation.suggest(phrase, bayati.scale, 2, bar, bars = 2, seed = seed, ending = ending)
            assertTrue(s.notes.isNotEmpty())
            assertTrue("starts after the phrase", s.notes.first().start >= phrase.last().start + 1)
            assertTrue("fits in two bars", s.notes.last().end <= s.start + 2 * bar)
            val first = degrees(listOf(s.notes.first()), bayati.scale, 2)[0]
            val last0 = degrees(listOf(phrase.last()), bayati.scale, 2)[0]
            assertTrue("seed $seed: starts from the phrase's last note (${phrase.last().pitch} -> ${s.notes.first().pitch})", abs(first - last0) <= 2)
            val endRel = rel(s.notes.last().pitch, 2)
            val want = if (s.ending == Continuation.Ending.TONIC) 0 else TakhtMaqam.ghammazSemi(bayati)
            assertEquals("seed $seed ${s.ending}: lands on it", want, endRel)
            assertTrue("held", s.notes.last().length >= PPQ)
            for (n in s.notes) assertTrue("${n.pitch} in Bayati", bayati.scale.contains(2, n.pitch, Descent.AUTO))
            // mostly steps, like the phrase
            val steps = degrees(s.notes, bayati.scale, 2).zipWithNext { a, b -> abs(b - a) }
            assertTrue("seed $seed: stepwise (${steps})", steps.count { it <= 2 } >= 0.8 * steps.size)
            // deterministic
            assertEquals(s.notes, Continuation.suggest(phrase, bayati.scale, 2, bar, bars = 2, seed = seed, ending = ending).notes)
            outs += s.notes.map { it.pitch }
        }
        println("continuation: ${outs.size} different melodies from 36 requests")
        assertTrue("seeds give different continuations", outs.size >= 15)
        // the player's rhythm carries on: the onsets are the phrase's eighths (or their halves/doubles)
        val s = Continuation.suggest(phrase, bayati.scale, 2, bar, bars = 2, seed = 3)
        val iois = s.notes.zipWithNext { a, b -> b.start - a.start }
        println("continuation seed 3: ${s.notes.map { studio.nigun.model.noteName(it.pitch) }} onsets $iois")
        assertTrue(iois.all { it % (PPQ / 4) == 0L })
        // Rast: the descending form on the way down only
        val rast = maqam("rast")
        val rp = listOf(67, 69, 71, 72, 71, 69).mapIndexed { i, p -> Note(p, i * e, e - 20, 0.7f) }
        for (seed in 1L..10L) {
            val c = Continuation.suggest(rp, rast.scale, 0, bar, bars = 2, seed = seed)
            (rp.takeLast(1) + c.notes).zipWithNext().forEach { (a, b) ->
                if (rel(b.pitch, 0) == 10) assertTrue("B-flat from above", a.pitch >= b.pitch)
                if (rel(b.pitch, 0) == 11) assertTrue("B half-flat from below", a.pitch <= b.pitch)
            }
        }
        // a freygish phrase continues in freygish (no maqam: the fifth is its "ghammaz")
        val fr = listOf(62, 63, 66, 67, 69, 67, 66, 63).mapIndexed { i, p -> Note(p, i * e, e - 20, 0.7f) }
        for (seed in 1L..6L) {
            val c = Continuation.suggest(fr, ScaleType.SHTAYGER_AHAVA_RABBAH, 2, bar, bars = 2, seed = seed)
            assertTrue(c.notes.all { ScaleType.SHTAYGER_AHAVA_RABBAH.contains(2, it.pitch) })
            assertTrue(rel(c.notes.last().pitch, 2) in listOf(0, 7))
        }
    }

    @Test fun everyFormThroughTheSpecIsReproducible() {
        for (f in ComposerForm.entries) {
            val spec = TraditionSpec(f, maqamId = "hijaz", seed = 42)
            val a = Tradition.piece(spec); val b = Tradition.piece(spec)
            assertEquals("$f: same seed, same piece", a.notes, b.notes)
            assertNotEquals("$f: another seed, another piece", a.notes, Tradition.piece(spec.copy(seed = 43)).notes)
            assertTrue(a.notes.isNotEmpty() && a.sections.isNotEmpty())
            println("$f: ${a.sections.size} sections, ${a.notes.size} notes, %.0f s".format(a.endTick * 60.0 / (a.tempo * PPQ)))
        }
    }

    @Test fun everyMaqamOnThePanelWritesEveryForm() {
        var count = 0
        for (m in Tradition.maqamat()) for (f in ComposerForm.entries.filter { !it.jewish }) for (len in 0..2) {
            val pc = Tradition.piece(TraditionSpec(f, maqamId = m.id, length = len, modulations = 2, seed = 7))
            assertTrue("${m.id} $f", pc.notes.isNotEmpty())
            for (s in pc.sections) for (n in pc.notesIn(s)) assertTrue("${m.id} $f ${s.kind}: ${n.pitch}", maqam(s.maqamId).scale.contains(s.root, n.pitch, Descent.AUTO))
            assertEquals("${m.id} $f ends on the tonic", Math.floorMod(pc.root, 12), Math.floorMod(pc.notes.maxByOrNull { it.start }!!.pitch, 12))
            count++
        }
        for (sc in Tradition.jewishScales()) for (f in listOf(ComposerForm.FREYLEKHS, ComposerForm.SLOW_NIGUN)) for (len in 0..2) {
            val pc = Tradition.piece(TraditionSpec(f, scale = sc, length = len, seed = 7))
            assertTrue(pc.notes.all { sc.contains(pc.root, it.pitch) }); count++
        }
        println("panel combinations written and checked: $count")
    }
}
