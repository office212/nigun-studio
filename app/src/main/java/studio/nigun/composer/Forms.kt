package studio.nigun.composer

import kotlin.math.abs
import kotlin.random.Random
import studio.nigun.arranger.ModulationBridge
import studio.nigun.arranger.TakhtMaqam
import studio.nigun.model.Descent
import studio.nigun.model.MaqamInfo
import studio.nigun.model.Note
import studio.nigun.model.PPQ
import studio.nigun.model.ScaleType

/**
 * Arabic instrumental and vocal forms as starting points to edit (docs/TAKHT.md, "Forms"). How sure
 * each structure is, and from where, is in [certainty]; nothing here claims to be a historical piece.
 */
enum class ArabicForm(val en: String, val he: String, val styleId: String?, val certainty: String) {
    TAQSIM("Taqsim", "תקסים", "taqsim.", "Free improvisation: opening on the tonic, the ghammaz, the upper jins, a modulation and the return with a qafla (cadence). " +
        "Path per MaqamWorld's sayr descriptions; the order is the common one, not a rule."),
    SAMAI("Sama'i", "סמאעי", "takht.samai", "Four khanat, each followed by the taslim (refrain), in sama'i thaqil 10/8 (3+2+2+3); the fourth khana in a lighter " +
        "triple meter (here 3/4, sama'i darij). Wikipedia 'Saz semai': \"The teslim and the first three hane are usually in rhythm structure 10/8\"; the fourth " +
        "hane is \"commonly 6/4, 3/4, or 6/8\". Khana 2 modulating and khana 3 in the upper register is the common plan, not a rule [uncertain]."),
    LONGA("Longa", "לונגה", "takht.longa", "Fast 2/4 khanat with sixteenth-note runs, each followed by the taslim; the last khana in 3/4. Wikipedia " +
        "'Longa (Middle Eastern music)': \"It generally uses an iqa' equivalent to 2/4\", \"The last khana is generally in 3/4\" (generally: not every longa)."),
    BASHRAF("Bashraf", "בשרף", "takht.classic", "Four khanat, each followed by the taslim, like the sama'i. Real bashraf are on long iqa'at " +
        "(muhajjar 14/4, fakhit 20/4...); here the melody is in 4/4 bars over the takht on maqsum [uncertain: a simplification]."),
    MUWASHSHAH("Muwashshah", "מוושח", "takht.muwashshah", "Dawr (sung twice), khana (higher, often modulating), qafla (the dawr's melody returns). " +
        "Common description of the form; iqa' here dawr hindi 7/8 (many muwashshahat use other iqa'at)."),
    DULAB("Dulab", "דולאב", "takht.classic", "A short instrumental prelude that sets the maqam: one phrase repeated, ending on the tonic. Simple and well attested."),
}

data class FormSection(
    val name: String,
    /** opening, ghammaz, upper, modulation, return (taqsim); khana, taslim (sama'i, longa, bashraf); dawr, khana, qafla (muwashshah); dulab */
    val kind: String,
    val startTick: Long,
    val endTick: Long,
    val maqamId: String,
    /** tonic of the section's maqam (pitch class) */
    val root: Int,
    val num: Int,
    val den: Int,
)

/**
 * Every form the composer writes (round 6): the Arabic ones ([arabic]) and the Hasidic / klezmer ones.
 * [styleId]: the band that plays it (null = none; the taqsim gets a drone instead, see FormBuilder).
 */
enum class ComposerForm(val en: String, val he: String, val arabic: ArabicForm?, val styleId: String?, val jewish: Boolean = false) {
    TAQSIM("Taqsim", "תקסים", ArabicForm.TAQSIM, null),
    SAMAI("Sama'i", "סמאעי", ArabicForm.SAMAI, ArabicForm.SAMAI.styleId),
    LONGA("Longa", "לונגה", ArabicForm.LONGA, ArabicForm.LONGA.styleId),
    BASHRAF("Bashraf", "בשרף", ArabicForm.BASHRAF, ArabicForm.BASHRAF.styleId),
    MUWASHSHAH("Muwashshah", "מוושח", ArabicForm.MUWASHSHAH, ArabicForm.MUWASHSHAH.styleId),
    DULAB("Dulab", "דולאב", ArabicForm.DULAB, ArabicForm.DULAB.styleId),
    FREYLEKHS("Freylekhs", "פריילך", null, "hasidic.freylekhs", jewish = true),
    SLOW_NIGUN("Slow nigun", "ניגון איטי", null, "hasidic.slow_nigun", jewish = true);
    companion object { fun of(f: ArabicForm): ComposerForm = entries.first { it.arabic == f } }
}

/** A chord of a composed piece (for the band): at [tick], [root] pitch class, an arranger ChordType name. */
data class PieceChord(val tick: Long, val root: Int, val type: String)

data class FormPiece(
    val form: ComposerForm,
    /** the home maqam's id (Arabic forms), or the ScaleType name (Hasidic forms on a shtayger) */
    val maqamId: String,
    val root: Int,
    val tempo: Int,
    val notes: List<Note>,
    val sections: List<FormSection>,
    /** the home scale (the project's tuning) */
    val scale: ScaleType = TakhtMaqam.byId(maqamId)?.scale ?: runCatching { ScaleType.valueOf(maqamId) }.getOrDefault(ScaleType.MAJOR),
    /** the band's chords (empty = the band holds the section's tonic, as for the takht) */
    val chords: List<PieceChord> = emptyList(),
    /** phrases (start, end) in ticks: where the melody breathes */
    val phrases: List<Pair<Long, Long>> = emptyList(),
    /** breaths (start, length) in ticks */
    val rests: List<Pair<Long, Long>> = emptyList(),
    /** the seed it was written with: the same seed writes the same piece */
    val seed: Long = 0,
) {
    fun section(kind: String) = sections.filter { it.kind == kind }
    fun notesIn(s: FormSection) = notes.filter { it.start >= s.startTick && it.start < s.endTick }
    val endTick: Long get() = maxOf(sections.maxOfOrNull { it.endTick } ?: 0L, notes.maxOfOrNull { it.end } ?: 0L)
}

object Forms {
    private const val E = PPQ / 2L   // an eighth

    /** Pitch of degree [d] of [m] on [root] around middle C (descending form when [desc]). */
    fun pitch(m: MaqamInfo, root: Int, d: Int, desc: Boolean = false, base: Int = 60): Int {
        val oct = if (Math.floorMod(root, 12) >= 7) base - 12 else base
        return m.scale.degreeToPitch(Math.floorMod(root, 12), d, oct, desc)
    }

    /**
     * A related maqam the piece can modulate to without retuning the project: every pitch class it
     * uses has the same cents in the home maqam's tuning (one tuning table per project), most usual first.
     */
    fun playableModulation(home: MaqamInfo, root: Int): Pair<MaqamInfo, Int>? = playableModulations(home, root).firstOrNull()

    /** Every such modulation, most usual first. */
    fun playableModulations(home: MaqamInfo, root: Int): List<Pair<MaqamInfo, Int>> {
        val homeT = home.scale.tuningCents(root)
        val homeMask = home.scale.mask(Descent.AUTO)
        val out = ArrayList<Pair<MaqamInfo, Int>>()
        for (t in TakhtMaqam.modulations(home)) {
            val r = TakhtMaqam.modulationRoot(home, root, t)
            val tt = t.scale.tuningCents(r)
            val ok = (0 until 12).all { pc ->
                val inT = t.scale.contains(r, pc, Descent.AUTO)
                val inHome = homeMask and (1 shl Math.floorMod(pc - root, 12)) != 0
                !inT || abs(tt[pc] - homeT[pc]) < 0.5f || (!inHome && tt[pc] == 0f)
            }
            if (ok) out += t to r
        }
        return out
    }

    // ------------------------------------------------------------------ melodic writing

    /** Degrees from [from] to [to] in [n] notes: mostly steps toward the target, a neighbour turn now and then. */
    internal fun walk(rnd: Random, from: Int, to: Int, n: Int, lo: Int, hi: Int): List<Int> {
        if (n <= 1) return listOf(to)
        val out = ArrayList<Int>()
        var cur = from
        for (i in 0 until n - 1) {
            val left = n - 1 - i
            val dist = to - cur
            cur = when {
                abs(dist) >= left -> cur + Integer.signum(dist)
                rnd.nextFloat() < 0.25f -> cur + if (rnd.nextBoolean()) 1 else -1
                dist == 0 -> cur + if (rnd.nextBoolean()) 1 else -1
                else -> cur + Integer.signum(dist)
            }.coerceIn(lo, hi)
            out += cur
        }
        out += to
        return out
    }

    /** Durations (eighths) filling [total] eighths with 1-3 eighth notes, the last one long. */
    private fun cells(rnd: Random, total: Int): List<Int> {
        val out = ArrayList<Int>()
        var left = total
        while (left > 0) {
            val d = when { left <= 2 -> left; out.isEmpty() -> 2; else -> listOf(1, 1, 2, 2, 3)[rnd.nextInt(5)].coerceAtMost(left - 1).coerceAtLeast(1) }
            out += d; left -= d
        }
        if (out.size >= 2 && out.last() == 1) { out[out.size - 2] += 1; out.removeAt(out.size - 1) }
        return out
    }

    /** One bar ([eighths] long) of melody ending on [target]; returns the notes and the last degree. */
    private fun bar(rnd: Random, m: MaqamInfo, root: Int, at: Long, eighths: Int, from: Int, target: Int, vel: Float = 0.75f): Pair<List<Note>, Int> {
        val durs = cells(rnd, eighths)
        val degs = walk(rnd, from, target, durs.size, -2, 9)
        var t = at
        val notes = durs.mapIndexed { i, d ->
            val desc = i > 0 && degs[i] < degs[i - 1]
            Note(pitch(m, root, degs[i], desc), t, d * E - 20, if (i == 0) vel + 0.05f else vel).also { t += d * E }
        }
        return notes to degs.last()
    }

    // ------------------------------------------------------------------ taqsim

    /** taqsim rhythms (beats) for motifs: free, but with recognisable cells that come back */
    private val TAQSIM_RHYTHMS = listOf(
        listOf(0.5, 0.25, 0.25, 1.0), listOf(0.25, 0.25, 0.5, 0.75), listOf(0.75, 0.25, 0.5, 0.5),
        listOf(0.33, 0.33, 0.34, 1.0), listOf(1.0, 0.5, 0.5, 1.25), listOf(0.25, 0.25, 0.25, 0.25, 1.0),
    )

    /**
     * A taqsim on [m] (tonic [root]), built from the maqam's sayr (model data): the opening in the
     * lower jins closing on the tonic, the ghammaz (held, returned to), the upper jins up to the octave,
     * [modulations] (1 or 2) modulations to related maqamat playable in the project's tuning, each
     * entered on a pivot note both maqamat share (ModulationBridge's pivot rule), and the return
     * through a pivot to the home maqam's qafla (its cadence phrase, slowing, the tonic held).
     *
     * Each section is two to four phrases; a phrase states a motif (from the maqam's own phrases or a
     * neighbour-turn contour), develops it (repeated with a variation, or moved a step as a sequence,
     * once or twice), runs to its goal (sometimes a legato slide), holds the goal (sometimes with a
     * mordent or a grace note) and breathes (a rest). Free rhythm: every length is pushed off the
     * beat (rubato), runs speed up, goals are held. 60 BPM: a beat is a second; bar lines mean nothing.
     * [length]: 0 short, 1 normal, 2 long (more phrases).
     */
    fun taqsim(m: MaqamInfo, root: Int, seed: Long = 1, modulations: Int = 1, length: Int = 1): FormPiece {
        val rnd = Random(seed)
        val gh = TakhtMaqam.ghammaz(m)
        val n = m.ascending.size
        val sections = ArrayList<FormSection>()
        val phrases = ArrayList<Pair<Long, Long>>()
        val pens = LinkedHashMap<String, Pen>()
        var t = 0L
        fun pen(info: MaqamInfo, r: Int) = pens.getOrPut(info.id + "@" + Math.floorMod(r, 12)) { Pen(info.scale, r) }
        fun rub(b: Double) = beats(b * (0.88 + rnd.nextDouble() * 0.24))
        fun motifFrom(info: MaqamInfo): Motif {
            val ph = TakhtMaqam.phrases(info).filter { it.degrees.size >= 3 }
            val steps = if (ph.isNotEmpty() && rnd.nextFloat() < 0.5f) {
                val p = ph[rnd.nextInt(ph.size)].degrees
                val k = minOf(p.size, 3 + rnd.nextInt(3)); val from = rnd.nextInt(p.size - k + 1)
                p.subList(from, from + k).map { it - p[from] }
            } else Motif.CONTOURS[rnd.nextInt(Motif.CONTOURS.size)]
            val r = TAQSIM_RHYTHMS[rnd.nextInt(TAQSIM_RHYTHMS.size)]
            return Motif(steps, List(steps.size) { i -> beats(if (i == steps.size - 1) r.last() else r[i % (r.size - 1)]) })
        }
        fun play(p: Pen, mo: Motif, start: Int, lo: Int, hi: Int, vel: Float) =
            mo.steps.forEachIndexed { i, s -> p.note((start + s).coerceIn(lo, hi), rub(mo.durs[i] / PPQ.toDouble()), if (i == 0) vel + 0.06f else vel) }
        /** dev: 0 repeat with a variation, 1 sequence once, 2 sequence twice, 3 none */
        fun phrase(p: Pen, mo: Motif, start: Int, goal: Int, lo: Int, hi: Int, hold: Double, breath: Double, vel: Float, dev: Int) {
            val ps = p.t
            val ld = p.lastDeg
            if (ld != null && abs(start - ld) >= 3 && rnd.nextFloat() < 0.6f) p.slide(start, beats(0.1 * abs(start - ld)), vel)
            play(p, mo, start, lo, hi, vel)
            val dir = Integer.signum(goal - start).let { if (it == 0) (if (rnd.nextBoolean()) 1 else -1) else it }
            when (dev) {
                0 -> play(p, mo.varied(rnd).rhythmVaried(rnd, PPQ / 4L), start, lo, hi, vel - 0.03f)
                1 -> play(p, mo, start + dir, lo, hi, vel)
                2 -> { play(p, mo, start + dir, lo, hi, vel); play(p, mo, start + 2 * dir, lo, hi, vel + 0.03f) }
            }
            val cur = p.lastDeg ?: start
            val dist = abs(goal - cur)
            if (dist >= 3 && rnd.nextFloat() < 0.4f) p.slide(goal, beats(0.1 * dist), vel)
            else if (dist >= 1) {
                val path = walk(rnd, cur, goal, dist + (if (rnd.nextFloat() < 0.5f) 2 else 0), lo, hi).dropLast(1)
                path.forEachIndexed { i, d -> p.note(d, rub(0.3 - 0.1 * i / maxOf(1, path.size)), vel - 0.05f) }
            }
            val h = beats(hold)
            val orn = rnd.nextFloat()
            when {
                orn < 0.25f -> p.mordent(goal, h, vel + 0.05f)
                orn < 0.5f -> p.grace(goal, h, vel + 0.05f)
                else -> p.note(goal, h, vel + 0.05f)
            }
            phrases += ps to p.t
            p.rest(rub(breath))
        }
        fun section(name: String, kind: String, info: MaqamInfo, r: Int, body: (Pen) -> Unit) {
            val p = pen(info, r); p.t = t
            val s = t; body(p); t = p.t
            sections += FormSection(name, kind, s, t, info.id, r, 4, 4)
        }
        /** the degree of [info] on [r] that plays pitch class [pc], nearest to [near] */
        fun degreeOf(p: Pen, pc: Int, near: Int): Int =
            (-7..16).filter { d -> Math.floorMod(p.pitch(d, false), 12) == pc }.minByOrNull { abs(p.pitch(it, false) - near) } ?: 0
        fun pivot(from: MaqamInfo, fr: Int, to: MaqamInfo, tr: Int): Int = ModulationBridge.plan(Math.floorMod(fr, 12), from.scale.mask(Descent.AUTO),
            from.scale.tuningCents(Math.floorMod(fr, 12)), Math.floorMod(tr, 12), to.scale.mask(Descent.AUTO), to.scale.tuningCents(Math.floorMod(tr, 12)), to).pivot
        val lowAnchor = TakhtMaqam.anchors(m).filter { it in 1 until gh }.maxOrNull() ?: maxOf(1, gh - 1)
        val extra = length.coerceIn(0, 2)

        // 1. the opening: the lower jins, closing on the tonic
        val m1 = motifFrom(m)
        section("Opening on the tonic", "opening", m, root) { p ->
            phrase(p, m1, 0, lowAnchor, -2, gh, 1.25, 0.75, 0.66f, 0)
            if (extra >= 2) phrase(p, m1.rhythmVaried(rnd, PPQ / 4L), 1, lowAnchor, -2, gh, 1.0, 0.6, 0.68f, 2)
            phrase(p, m1, lowAnchor, 0, -2, gh, 2.5, 1.25, 0.66f, 1)
        }
        // 2. the ghammaz: reached, left for an emphasis below it, reached again and held
        val m2 = motifFrom(m)
        section("The ghammaz", "ghammaz", m, root) { p ->
            phrase(p, m2, 1, gh, -1, gh + 2, 2.5, 0.6, 0.72f, 1)
            if (extra >= 1) phrase(p, m2.varied(rnd), gh + 1, lowAnchor, -1, gh + 2, 0.75, 0.4, 0.7f, 0)
            phrase(p, m2, gh - 2, gh, -1, gh + 2, 3.5, 1.25, 0.74f, 2)
        }
        // 3. the upper jins, up to the octave (the climax), back to the ghammaz
        val m3 = motifFrom(m)
        section("The upper jins", "upper", m, root) { p ->
            phrase(p, m3, gh, n, gh - 1, n + 2, 2.0, 0.5, 0.82f, 2)
            if (extra >= 2) phrase(p, m3.varied(rnd), n, n + 1, gh - 1, n + 2, 1.0, 0.5, 0.84f, 0)
            phrase(p, m3.varied(rnd), n + 1, gh, gh - 1, n + 2, 2.5, 1.25, 0.78f, 1)
        }
        // 4. the modulation(s), each entered on a shared pivot note
        var cur: Pair<MaqamInfo, Int> = m to root
        var lastPitch = pen(m, root).let { it.pitch(it.lastDeg ?: gh, false) }
        for ((tm, tr) in playableModulations(m, root).take(modulations.coerceIn(1, 2))) {
            val tgh = TakhtMaqam.ghammaz(tm)
            val pv = pivot(cur.first, cur.second, tm, tr)
            val m4 = motifFrom(tm)
            section("Modulation to ${tm.nameEn}", "modulation", tm, tr) { p ->
                val pd = degreeOf(p, pv, lastPitch)
                p.note(pd, beats(1.75), 0.74f)          // the pivot: in tune in both maqamat
                phrase(p, m4, 1, tgh, -2, tgh + 2, 1.5, 0.6, 0.74f, 1)
                if (extra >= 1) phrase(p, m4.varied(rnd), tgh, 2, -2, tgh + 2, 0.75, 0.4, 0.72f, 0)
                phrase(p, m4.varied(rnd), tgh, 0, -2, tgh + 2, 2.5, 1.25, 0.72f, 0)
                lastPitch = p.pitch(0, false)
            }
            cur = tm to tr
        }
        // 5. the return: a pivot back, the opening motif recalled, the qafla
        section("Return and qafla", "return", m, root) { p ->
            if (cur.first.id != m.id) p.note(degreeOf(p, pivot(cur.first, cur.second, m, root), lastPitch), beats(1.5), 0.72f)
            phrase(p, m1, gh, lowAnchor, -2, gh + 2, 1.0, 0.5, 0.7f, 1)
            val cad = TakhtMaqam.phrases(m).firstOrNull { it.degrees.size >= 3 && it.degrees.last() == 0 && it.degrees.first() > 0 }?.degrees
                ?: (gh downTo 0).toList()
            val ps = p.t
            cad.dropLast(1).forEachIndexed { i, d -> p.note(d, rub(0.5 * (1.0 + 0.18 * i)), 0.7f - 0.02f * i) }
            p.note(0, beats(4.0), 0.66f)
            phrases += ps to p.t
        }
        val notes = pens.values.flatMap { it.notes }.sortedBy { it.start }
        val rests = pens.values.flatMap { it.rests }.sortedBy { it.first }
        return FormPiece(ComposerForm.TAQSIM, m.id, root, 60, notes, sections, phrases = phrases, rests = rests, seed = seed)
    }

    // ------------------------------------------------------------------ khana / taslim forms

    internal class Meter(val num: Int, val den: Int, groups: List<Int>? = null) {
        val eighths get() = num * 8 / den
        val ticks get() = PPQ * 4L * num / den
        /** the bar's groups in sixteenths (10/8 = 3+2+2+3 eighths) */
        val groups: List<Int> = groups ?: List(num) { 16 / den }
    }

    /** a one-bar motif over [rhythm] (sixteenths): a seed contour, continued by steps */
    internal fun contourMotif(rnd: Random, rhythm: List<Int>): Motif {
        val c = Motif.CONTOURS[rnd.nextInt(Motif.CONTOURS.size)]
        val steps = ArrayList<Int>(c.take(rhythm.size))
        while (steps.size < rhythm.size) {
            val r = rnd.nextFloat()
            steps += steps.last() + when { r < 0.38f -> 1; r < 0.76f -> -1; r < 0.86f -> 2; r < 0.95f -> -2; else -> 0 }
        }
        return Motif(steps, rhythm.map { it.toLong() })
    }

    /** Changes [mo]'s steps for a new rhythm of [len] notes (keeps the contour's start). */
    internal fun refit(rnd: Random, mo: Motif, rhythm: List<Int>): Motif {
        val s = ArrayList<Int>(mo.steps.take(rhythm.size))
        while (s.size < rhythm.size) s += s.last() + if (rnd.nextBoolean()) 1 else -1
        return Motif(s, rhythm.map { it.toLong() })
    }

    /**
     * A four-bar metered phrase: the motif stated from [start], sequenced a step toward [goal], varied
     * (new rhythm, a note moved) on its way, and a cadence bar landing on [goal] with a long last note
     * (shortened: the breath). Returns the motif so the next phrase can develop it.
     */
    internal fun meteredPhrase(rnd: Random, p: Pen, meter: Meter, start: Int, goal: Int, lo: Int, hi: Int, fast: Boolean, vel: Float, motif: Motif?,
                               pool: List<List<Int>>? = null, cadPool: List<List<Int>>? = null): Motif {
        val sx = PPQ / 4L
        fun barRhythm() = pool?.let { it[rnd.nextInt(it.size)] } ?: Cells.bar(rnd, meter.groups, fast)
        val mo = motif ?: contourMotif(rnd, barRhythm())
        fun barOf(m: Motif, s: Int, v: Float) = m.steps.forEachIndexed { i, st -> p.note((s + st).coerceIn(lo, hi), m.durs[i] * sx, if (i == 0) v + 0.08f else v, 0.92f) }
        val dir = Integer.signum(goal - start).let { if (it == 0) 1 else it }
        barOf(mo, start, vel)                                   // statement
        barOf(mo, start + dir, vel)                             // sequence
        val mid = ((p.lastDeg ?: start) + goal) / 2
        barOf(refit(rnd, mo.varied(rnd), barRhythm()), mid - (mo.steps.lastOrNull() ?: 0) / 2, vel - 0.03f)   // variation
        val rr = cadPool?.let { it[rnd.nextInt(it.size)] } ?: Cells.cadence(rnd, meter.groups, fast)
        val path = walk(rnd, p.lastDeg ?: goal, goal, rr.size, lo, hi)
        rr.forEachIndexed { i, d16 -> p.note(path[i], d16 * sx, if (i == rr.size - 1) vel + 0.05f else vel, if (i == rr.size - 1) 0.78f else 0.92f) }
        return mo
    }

    /** [goal]: where the khana closes (its tonic, or the tonic's octave for the high khana) */
    private class KhanaPlan(val info: MaqamInfo, val root: Int, val start: Int, val half: Int, val lo: Int, val hi: Int, val vel: Float, val goal: Int = 0)

    /**
     * Khanat and taslim (sama'i, longa, bashraf): [khanat] khanat of [khanaBars] bars (the last one
     * [lastBars] bars in [lastMeter] when given), each followed by the same taslim ([taslimBars] bars,
     * written once, repeated note for note). Each khana has its own motif and its own place: khana 1 in
     * the lower jins around the tonic, khana 2 modulates (to a related maqam playable in the project's
     * tuning, else it moves to the ghammaz), khana 3 in the upper register (the ghammaz to above the
     * octave, closing on the upper tonic), the last khana back home. Phrases are four bars: statement, sequence, variation,
     * cadence; an eight-bar khana is a half cadence then the tonic.
     */
    private fun khanaTaslim(form: ArabicForm, m: MaqamInfo, root: Int, tempo: Int, meter: Meter, lastMeter: Meter?, khanat: Int,
                            khanaBars: Int, lastBars: Int, taslimBars: Int, fast: Boolean, seed: Long): FormPiece {
        val rnd = Random(seed)
        val gh = TakhtMaqam.ghammaz(m)
        val n = m.ascending.size
        val low = TakhtMaqam.anchors(m).filter { it in 1 until gh }.maxOrNull() ?: maxOf(1, gh - 1)
        val sections = ArrayList<FormSection>()
        val phrases = ArrayList<Pair<Long, Long>>()
        val notes = ArrayList<Note>()
        var t = 0L
        fun phrasesOf(p: Pen, plan: KhanaPlan, mt: Meter, bars: Int, first: Motif?): Motif? {
            var mo = first
            val count = maxOf(1, bars / 4)
            for (j in 0 until count) {
                val ps = p.t
                val lastOne = j == count - 1
                val start = if (j % 2 == 1) plan.half + if (plan.half > plan.start) 0 else 1 else plan.start
                mo = meteredPhrase(rnd, p, mt, start, if (lastOne) plan.goal else plan.half, plan.lo, plan.hi, fast, plan.vel, mo?.let { if (j > 0) it.varied(rnd) else it })
                phrases += ps to p.t
            }
            return mo
        }
        // the taslim, written once from tick 0
        val tp = Pen(m.scale, root)
        val taslimPhrases = ArrayList<Pair<Long, Long>>()
        run {
            val plan = KhanaPlan(m, root, gh, low, -1, n + 1, 0.8f)
            val before = phrases.size
            phrasesOf(tp, plan, meter, taslimBars, null)
            taslimPhrases += phrases.subList(before, phrases.size); repeat(phrases.size - before) { phrases.removeAt(phrases.size - 1) }
        }
        val taslim = tp.notes.toList()
        val mods = playableModulations(m, root)
        for (k in 1..khanat) {
            val last = k == khanat && lastMeter != null
            val mt = if (last) lastMeter!! else meter
            val bars = if (last) lastBars else khanaBars
            val plan = when {
                k == 2 && mods.isNotEmpty() -> { val (tm, tr) = mods.first(); val tgh = TakhtMaqam.ghammaz(tm); KhanaPlan(tm, tr, 2, tgh, -1, tgh + 2, 0.75f) }
                k == 2 -> KhanaPlan(m, root, 1, gh, -1, gh + 2, 0.75f)
                k == 3 -> KhanaPlan(m, root, gh + 1, n + 2, gh - 1, n + 3, 0.82f, goal = n)
                k == khanat -> KhanaPlan(m, root, 2, gh, -2, gh + 2, 0.78f)
                else -> KhanaPlan(m, root, 0, low, -2, gh + 1, 0.72f)
            }
            val p = Pen(plan.info.scale, plan.root); p.t = t
            val s = t
            phrasesOf(p, plan, mt, bars, null)
            notes += p.notes
            t = s + bars * mt.ticks
            sections += FormSection("Khana $k" + (if (plan.info.id != m.id) " (${plan.info.nameEn})" else ""), "khana", s, t, plan.info.id, plan.root, mt.num, mt.den)
            val ts = t
            notes += taslim.map { it.copy(start = it.start + ts) }
            phrases += taslimPhrases.map { (a, b) -> a + ts to b + ts }
            t += taslimBars * meter.ticks
            sections += FormSection("Taslim", "taslim", ts, t, m.id, root, meter.num, meter.den)
        }
        return FormPiece(ComposerForm.of(form), m.id, root, tempo, notes.sortedBy { it.start }, sections, phrases = phrases, seed = seed)
    }

    private val SAMAI_THAQIL = Meter(10, 8, listOf(6, 4, 4, 6))
    private val TWO_FOUR = Meter(2, 4)
    private val THREE_FOUR = Meter(3, 4)

    /**
     * Sama'i: four khanat and the taslim in sama'i thaqil 10/8 (3+2+2+3), the fourth khana in 3/4
     * (sama'i darij). Saz semai (Wikipedia): "The teslim and the first three hane are usually in rhythm
     * structure 10/8"; the fourth hane's meter differs, "commonly 6/4, 3/4, or 6/8". [length] 2 doubles the khanat.
     */
    fun samai(m: MaqamInfo, root: Int, seed: Long = 1, length: Int = 1) =
        khanaTaslim(ArabicForm.SAMAI, m, root, 100, SAMAI_THAQIL, THREE_FOUR, 4, if (length >= 2) 8 else 4, if (length >= 2) 16 else 8, 4, false, seed)

    /**
     * Longa: fast 2/4 khanat with runs of sixteenths, each followed by the taslim; the last khana in 3/4.
     * Wikipedia (Longa, Middle Eastern music): "It generally uses an iqa' equivalent to 2/4" ... "The last
     * khana is generally in 3/4". [length]: 0 four-bar khanat, 1 eight, 2 sixteen.
     */
    fun longa(m: MaqamInfo, root: Int, seed: Long = 1, length: Int = 1): FormPiece {
        val kb = when (length) { 0 -> 4; 2 -> 16; else -> 8 }
        return khanaTaslim(ArabicForm.LONGA, m, root, 132, TWO_FOUR, THREE_FOUR, 4, kb, kb, 8, true, seed)
    }
    fun bashraf(m: MaqamInfo, root: Int, seed: Long = 1) = khanaTaslim(ArabicForm.BASHRAF, m, root, 96, Meter(4, 4), null, 4, 4, 4, 4, false, seed)

    /** Muwashshah: the dawr twice, the khana (higher, modulating when playable), the qafla (the dawr returns). */
    fun muwashshah(m: MaqamInfo, root: Int, seed: Long = 1): FormPiece {
        val rnd = Random(seed)
        val meter = Meter(7, 8)
        val gh = TakhtMaqam.ghammaz(m)
        val dawr = ArrayList<Note>()
        run { var at = 0L; var d = 0; for (tg in listOf(2, gh, gh - 1, 0)) { val (ns, l) = bar(rnd, m, root, at, meter.eighths, d, tg); dawr += ns; d = l; at += meter.ticks } }
        val notes = ArrayList<Note>(); val sections = ArrayList<FormSection>()
        var t = 0L
        for (rep in 1..2) { val s = t; notes += dawr.map { it.copy(start = it.start + s) }; t += 4 * meter.ticks; sections += FormSection("Dawr $rep", "dawr", s, t, m.id, root, 7, 8) }
        val (info, r) = playableModulation(m, root) ?: (m to root)
        val igh = TakhtMaqam.ghammaz(info)
        run { val s = t; var d = igh; for (tg in listOf(igh + 2, igh + 3, igh + 1, 0)) { val (ns, l) = bar(rnd, info, r, t, meter.eighths, d, tg); notes += ns; d = l; t += meter.ticks }
            sections += FormSection("Khana" + (if (info.id != m.id) " (${info.nameEn})" else ""), "khana", s, t, info.id, r, 7, 8) }
        run { val s = t; notes += dawr.map { it.copy(start = it.start + s) }; t += 4 * meter.ticks; sections += FormSection("Qafla", "qafla", s, t, m.id, root, 7, 8) }
        return FormPiece(ComposerForm.MUWASHSHAH, m.id, root, 104, notes, sections)
    }

    /** Dulab: one short phrase, played twice, ending on the tonic. */
    fun dulab(m: MaqamInfo, root: Int, seed: Long = 1): FormPiece {
        val rnd = Random(seed)
        val meter = Meter(4, 4)
        val gh = TakhtMaqam.ghammaz(m)
        val phrase = ArrayList<Note>()
        run { var at = 0L; var d = 0; for (tg in listOf(gh, gh - 1, 1, 0)) { val (ns, l) = bar(rnd, m, root, at, meter.eighths, d, tg); phrase += ns; d = l; at += meter.ticks } }
        val notes = phrase + phrase.map { it.copy(start = it.start + 4 * meter.ticks) }
        return FormPiece(ComposerForm.DULAB, m.id, root, 100, notes, listOf(FormSection("Dulab", "dulab", 0, 8 * meter.ticks, m.id, root, 4, 4)))
    }

    /** [length] 0 short, 1 normal, 2 long; [modulations] 1 or 2 (taqsim). */
    fun build(form: ArabicForm, m: MaqamInfo, root: Int, seed: Long = 1, length: Int = 1, modulations: Int = 1): FormPiece = when (form) {
        ArabicForm.TAQSIM -> taqsim(m, root, seed, modulations, length)
        ArabicForm.SAMAI -> samai(m, root, seed, length)
        ArabicForm.LONGA -> longa(m, root, seed, length)
        ArabicForm.BASHRAF -> bashraf(m, root, seed)
        ArabicForm.MUWASHSHAH -> muwashshah(m, root, seed)
        ArabicForm.DULAB -> dulab(m, root, seed)
    }
}
