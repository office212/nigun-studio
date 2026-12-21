package studio.nigun.composer

import kotlin.random.Random
import studio.nigun.model.Descent
import studio.nigun.model.Note
import studio.nigun.model.PPQ
import studio.nigun.model.ScaleType

/**
 * Hasidic / klezmer forms (round 6): the freylekhs and the slow nigun, as starting points to edit.
 *
 * What is documented and what is this app's reading:
 * - Freylekhs: "simplest and most widespread type of klezmer dance tunes", in 2/4 (Wikipedia
 *   'Freylekhs'); its modes freygish / Ahava Rabbah ("a flat second but also a permanent raised
 *   third") and Mi Sheberakh ("altered Dorian", "a minor mode which has a raised fourth") (same page).
 *   Sections A / B (/ C), each repeated, built of 4- and 8-bar phrases, B higher than A, C on sequences:
 *   the common shape of klezmer dance tunes in the published collections [uncertain: no single source
 *   here states it as a rule; many tunes have other plans].
 * - Slow nigun: a wordless melody sung on vocables ("bim-bim-bam", "lai-lai-lai", "yai-yai-yai";
 *   Wikipedia 'Nigun'); here in 3/4 (the gas-nign / waltz-like slow tunes; a free-rhythm nigun is
 *   equally common), long notes with pick-ups ("ya-ba-BAM"), a breath at the end of each phrase, a
 *   repeated first part, a higher second part that rises to the climax and the return of the first
 *   part [uncertain: the common description of a multi-part nigun, not a rule].
 */
object Nigunim {
    private val TWO_FOUR = Forms.Meter(2, 4)
    private val THREE_FOUR = Forms.Meter(3, 4)

    /** klezmer bar rhythms in 2/4 (sixteenths): eighth + two sixteenths, the bulgar's 3+3+2, running sixteenths */
    private val FREYLEKHS_CELLS = listOf(
        listOf(2, 1, 1, 2, 2), listOf(1, 1, 1, 1, 2, 2), listOf(3, 3, 2), listOf(2, 2, 2, 2), listOf(1, 1, 2, 1, 1, 2), listOf(2, 1, 1, 1, 1, 2),
    )
    private val FREYLEKHS_CADENCE = listOf(listOf(2, 2, 4), listOf(2, 1, 1, 4), listOf(4, 4))

    /** the slow nigun's bar rhythms in 3/4: the held note with its "ya-ba" pick-ups, the long-short, the even beats */
    private val NIGUN_CELLS = listOf(listOf(8, 2, 2), listOf(4, 4, 2, 2), listOf(6, 2, 4), listOf(4, 2, 2, 4), listOf(8, 4))

    /**
     * Freylekhs on [scale] (a shtayger, Hijaz or any) on [root]: A A B B (C C) (A A), each section two
     * four-bar phrases (a half cadence, then the tonic), repeated note for note; krekhts-like grace
     * notes from above on some long notes. [length]: 0 AABB, 1 AABBCC, 2 AABBCCAA.
     */
    fun freylekhs(scale: ScaleType = ScaleType.SHTAYGER_AHAVA_RABBAH, root: Int = 2, seed: Long = 1, length: Int = 1, tempo: Int = 138): FormPiece {
        val rnd = Random(seed)
        val n = scale.intervals.size
        class Sec(val name: String, val start: Int, val half: Int, val lo: Int, val hi: Int, val vel: Float)
        val a = Sec("A", 0, 4, -2, 5, 0.74f)
        val b = Sec("B", 4, n - 1, 0, n + 2, 0.8f)
        val c = Sec("C", n, 3, 0, n + 2, 0.78f)
        val order = when (length) { 0 -> listOf(a, a, b, b); 2 -> listOf(a, a, b, b, c, c, a, a); else -> listOf(a, a, b, b, c, c) }
        val bar = TWO_FOUR.ticks
        // each section written once
        val written = HashMap<String, Pair<List<Note>, List<Pair<Long, Long>>>>()
        for (s in listOf(a, b, c).distinct()) {
            if (order.none { it === s }) continue
            val p = Pen(scale, root)
            val ph = ArrayList<Pair<Long, Long>>()
            var t0 = p.t
            val mo = Forms.meteredPhrase(rnd, p, TWO_FOUR, s.start, s.half, s.lo, s.hi, true, s.vel, null, FREYLEKHS_CELLS, FREYLEKHS_CADENCE)
            ph += t0 to p.t; t0 = p.t
            Forms.meteredPhrase(rnd, p, TWO_FOUR, s.start + if (s.half > s.start) 1 else -1, 0, minOf(0, s.lo), s.hi, true, s.vel, mo.varied(rnd), FREYLEKHS_CELLS, FREYLEKHS_CADENCE)
            ph += t0 to p.t
            written[s.name] = krekhts(rnd, scale, root, p.notes) to ph
        }
        val notes = ArrayList<Note>(); val sections = ArrayList<FormSection>(); val phrases = ArrayList<Pair<Long, Long>>()
        var t = 0L
        for (s in order) {
            val (ns, ph) = written.getValue(s.name)
            val off = t
            notes += ns.map { it.copy(start = it.start + off) }
            phrases += ph.map { (x, y) -> x + off to y + off }
            t += 8 * bar
            sections += FormSection(s.name, s.name, off, t, scale.name, root, 2, 4)
        }
        val chords = harmonize(scale, root, notes, bar, (t / bar).toInt())
        return FormPiece(ComposerForm.FREYLEKHS, scale.name, root, tempo, notes, sections, scale, chords, phrases, emptyList(), seed)
    }

    /** grace notes from the scale degree above into some long notes (the klezmer sob, roughly) */
    private fun krekhts(rnd: Random, scale: ScaleType, root: Int, notes: List<Note>): List<Note> = notes.flatMap { nt ->
        if (nt.length >= PPQ * 0.9 && rnd.nextFloat() < 0.4f) {
            val g = PPQ / 8L
            val up = scale.step(Math.floorMod(root, 12), nt.pitch, 1, Descent.ASCENDING)
            listOf(Note(up, nt.start, g, nt.velocity * 0.75f), nt.copy(start = nt.start + g, length = nt.length - g))
        } else listOf(nt)
    }

    /**
     * Slow nigun in 3/4 on [scale]/[root]: A (two four-bar phrases: a half cadence, then the tonic,
     * a breath after each), A again with a variation, B higher, rising to the climax (the highest note
     * of the piece) and coming down, and A returning note for note, the tonic held at the end.
     * [length]: 0 A B A, 1 A A' B A, 2 A A' B B' A.
     */
    fun slowNigun(scale: ScaleType = ScaleType.SHTAYGER_AHAVA_RABBAH, root: Int = 2, seed: Long = 1, length: Int = 1, tempo: Int = 66): FormPiece {
        val rnd = Random(seed)
        val n = scale.intervals.size
        val sx = PPQ / 4L
        val bar = THREE_FOUR.ticks
        val notes = ArrayList<Note>(); val sections = ArrayList<FormSection>(); val phrases = ArrayList<Pair<Long, Long>>(); val rests = ArrayList<Pair<Long, Long>>()
        /** a four-bar phrase: statement, sequence, approach, the goal held with a breath after it */
        fun phrase(p: Pen, mo: Motif, start: Int, goal: Int, lo: Int, hi: Int, vel: Float, peak: Int? = null) {
            val ps = p.t
            fun barOf(m: Motif, s: Int, v: Float) = m.steps.forEachIndexed { i, st -> p.note((s + st).coerceIn(lo, hi), m.durs[i] * sx, if (i == 0) v + 0.06f else v, 0.97f) }
            val dir = Integer.signum((peak ?: goal) - start).let { if (it == 0) 1 else it }
            barOf(mo, start, vel)
            barOf(mo, start + dir, vel + 0.03f)
            if (peak != null) {
                // the climax: up to the peak, held
                val r3 = listOf(4, 4, 2, 2)
                val path = Forms.walk(rnd, p.lastDeg ?: start, peak, r3.size, lo, maxOf(hi, peak))
                r3.forEachIndexed { i, d -> p.note(path[i], d * sx, vel + 0.08f + 0.02f * i, 0.97f) }
            } else {
                val r3 = NIGUN_CELLS[rnd.nextInt(NIGUN_CELLS.size)]
                val path = Forms.walk(rnd, p.lastDeg ?: start, goal + if ((p.lastDeg ?: start) > goal) 1 else -1, r3.size, lo, hi)
                r3.forEachIndexed { i, d -> p.note(path[i], d * sx, vel, 0.97f) }
            }
            // the goal, held, then the breath
            if (peak != null) {
                // and down from it by step to the goal
                val down = Forms.walk(rnd, p.lastDeg ?: peak, goal, 4, lo, maxOf(hi, peak))
                p.note(down[0], 2 * sx, vel + 0.06f); p.note(down[1], 2 * sx, vel + 0.02f); p.note(down[2], 2 * sx, vel); p.note(goal, 4 * sx, vel - 0.02f, 0.98f)
                p.rest(2 * sx)
            } else {
                p.note(goal, 8 * sx, vel + 0.02f, 0.98f)
                p.rest(4 * sx)
            }
            phrases += ps to p.t
        }
        val aRhythm = NIGUN_CELLS[rnd.nextInt(NIGUN_CELLS.size)]
        val aMotif = Forms.contourMotif(rnd, aRhythm)
        val bMotif = Forms.contourMotif(rnd, NIGUN_CELLS[rnd.nextInt(NIGUN_CELLS.size)])
        // A written once (it returns note for note at the end)
        val aPen = Pen(scale, root)
        val aStart = phrases.size
        phrase(aPen, aMotif, 0, 4, -3, 5, 0.6f)
        phrase(aPen, aMotif.varied(rnd), 2, 0, -3, 5, 0.6f)
        val aNotes = aPen.notes.toList(); val aRests = aPen.rests.toList(); val aPhrases = phrases.subList(aStart, phrases.size).toList()
        phrases.clear()
        var t = 0L
        fun placeA(name: String) {
            val off = t
            notes += aNotes.map { it.copy(start = it.start + off) }
            rests += aRests.map { (x, y) -> x + off to y }
            phrases += aPhrases.map { (x, y) -> x + off to y + off }
            t += 8 * bar
            sections += FormSection(name, "A", off, t, scale.name, root, 3, 4)
        }
        fun write(name: String, kind: String, body: (Pen) -> Unit) {
            val p = Pen(scale, root); p.t = t
            val off = t; body(p)
            notes += p.notes; rests += p.rests
            t = off + 8 * bar
            sections += FormSection(name, kind, off, t, scale.name, root, 3, 4)
        }
        placeA("A")
        if (length >= 1) write("A'", "A2") { p ->
            phrase(p, aMotif.rhythmVaried(rnd, 2 * sx), 1, 4, -3, 5, 0.64f)
            phrase(p, aMotif.varied(rnd), 2, 0, -3, 5, 0.64f)
        }
        write("B", "B") { p ->
            phrase(p, bMotif, 4, n, 0, n + 1, 0.7f)
            phrase(p, bMotif.varied(rnd), n - 2, 4, 0, n, 0.76f, peak = n + 1)
        }
        if (length >= 2) write("B'", "B2") { p ->
            phrase(p, bMotif.varied(rnd), 5, n, 0, n + 1, 0.74f)
            phrase(p, bMotif, n - 2, 4, 0, n, 0.8f, peak = n + 1)
        }
        placeA("A (return)")
        // the last note of the return held longer: the end
        val lastIdx = notes.indices.maxByOrNull { notes[it].start }!!
        notes[lastIdx] = notes[lastIdx].copy(length = notes[lastIdx].length + 4 * sx)
        val chords = harmonize(scale, root, notes, bar, (t / bar).toInt())
        return FormPiece(ComposerForm.SLOW_NIGUN, scale.name, root, tempo, notes.sortedBy { it.start }, sections, scale, chords, phrases, rests, seed)
    }

    /**
     * One chord a bar for the band, from the scale's own triads (major or minor ones only): the triad
     * that holds most of the bar's melody (the downbeat counting double), the tonic preferred, a
     * change only when it holds clearly more. Freygish on D gives D, Gm, Cm, E-flat: the klezmer
     * harmony of the mode.
     */
    fun harmonize(scale: ScaleType, root: Int, notes: List<Note>, barTicks: Long, bars: Int): List<PieceChord> {
        val r = Math.floorMod(root, 12)
        val iv = scale.intervals
        val k = iv.size
        val triads = (0 until k).mapNotNull { d ->
            val a = iv[d]; val b = iv[(d + 2) % k] + if (d + 2 >= k) 12 else 0; val c = iv[(d + 4) % k] + if (d + 4 >= k) 12 else 0
            val type = when (listOf(b - a, c - a)) { listOf(4, 7) -> "MAJ"; listOf(3, 7) -> "MIN"; else -> null } ?: return@mapNotNull null
            Triple(d, Math.floorMod(r + a, 12), type)
        }
        if (triads.isEmpty()) return emptyList()
        fun pcs(t: Triple<Int, Int, String>) = (if (t.third == "MAJ") listOf(0, 4, 7) else listOf(0, 3, 7)).map { Math.floorMod(t.second + it, 12) }
        val out = ArrayList<PieceChord>()
        var prev: Triple<Int, Int, String>? = null
        for (b in 0 until bars) {
            val s = b * barTicks; val e = s + barTicks
            val inBar = notes.filter { it.start >= s && it.start < e }
            val best = triads.maxByOrNull { tr ->
                val ps = pcs(tr)
                var score = inBar.sumOf { n -> if (Math.floorMod(n.pitch, 12) in ps) n.length.toDouble() * (if (n.start == s) 2.0 else 1.0) else 0.0 } / barTicks
                if (tr.first == 0) score += 0.35
                if (tr == prev) score += 0.25
                score
            } ?: continue
            if (best != prev) out += PieceChord(s, best.second, best.third)
            prev = best
        }
        return out
    }
}
