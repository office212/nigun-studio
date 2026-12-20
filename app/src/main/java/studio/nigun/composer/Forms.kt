package studio.nigun.composer

import kotlin.math.abs
import kotlin.random.Random
import studio.nigun.arranger.TakhtMaqam
import studio.nigun.model.MaqamInfo
import studio.nigun.model.Note
import studio.nigun.model.PPQ

/**
 * Arabic instrumental and vocal forms as starting points to edit (docs/TAKHT.md, "Forms"). How sure
 * each structure is, and from where, is in [certainty]; nothing here claims to be a historical piece.
 */
enum class ArabicForm(val en: String, val he: String, val styleId: String?, val certainty: String) {
    TAQSIM("Taqsim", "תקסים", "taqsim.", "Free improvisation: opening on the tonic, the ghammaz, the upper jins, a modulation and the return with a qafla (cadence). " +
        "Path per MaqamWorld's sayr descriptions; the order is the common one, not a rule."),
    SAMAI("Sama'i", "סמאעי", "takht.samai", "Four khanat, each followed by the taslim (refrain), in sama'i thaqil 10/8; the fourth khana in a lighter " +
        "triple meter (here 3/4, sama'i darij). Well documented (MaqamWorld 'Sama'i'); the fourth khana's meter varies between pieces (6/8 or 3/4)."),
    LONGA("Longa", "לונגה", "takht.longa", "Fast 2/4 (malfuf-like) khanat each followed by the taslim; a last khana in 3/4 is common but not universal [uncertain]."),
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

data class FormPiece(
    val form: ArabicForm,
    val maqamId: String,
    val root: Int,
    val tempo: Int,
    val notes: List<Note>,
    val sections: List<FormSection>,
) {
    fun section(kind: String) = sections.filter { it.kind == kind }
    fun notesIn(s: FormSection) = notes.filter { it.start >= s.startTick && it.start < s.endTick }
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
    fun playableModulation(home: MaqamInfo, root: Int): Pair<MaqamInfo, Int>? {
        val homeT = home.scale.tuningCents(root)
        val homeMask = home.scale.mask(studio.nigun.model.Descent.AUTO)
        for (t in TakhtMaqam.modulations(home)) {
            val r = TakhtMaqam.modulationRoot(home, root, t)
            val tt = t.scale.tuningCents(r)
            val ok = (0 until 12).all { pc ->
                val inT = t.scale.contains(r, pc, studio.nigun.model.Descent.AUTO)
                val inHome = homeMask and (1 shl Math.floorMod(pc - root, 12)) != 0
                !inT || abs(tt[pc] - homeT[pc]) < 0.5f || (!inHome && tt[pc] == 0f)
            }
            if (ok) return t to r
        }
        return null
    }

    // ------------------------------------------------------------------ melodic writing

    /** Degrees from [from] to [to] in [n] notes: mostly steps toward the target, a neighbour turn now and then. */
    private fun walk(rnd: Random, from: Int, to: Int, n: Int, lo: Int, hi: Int): List<Int> {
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

    /**
     * A taqsim on [m] (tonic [root]): opening on the tonic area with a qafla, the ghammaz, the upper
     * jins up to the octave, a modulation to a related maqam (playable in the project's tuning) and the
     * return down to the tonic with a closing qafla. Free rhythm: notes on a 60 BPM pulse with long
     * held notes on the anchors and quick runs between (no meter; bar lines mean nothing here).
     */
    fun taqsim(m: MaqamInfo, root: Int, seed: Long = 1): FormPiece {
        val rnd = Random(seed)
        val gh = TakhtMaqam.ghammaz(m)
        val anchors = TakhtMaqam.anchors(m)
        val notes = ArrayList<Note>()
        val sections = ArrayList<FormSection>()
        var t = 0L
        fun run(info: MaqamInfo, r: Int, from: Int, to: Int, n: Int, lo: Int, hi: Int, holdEnd: Long) {
            val degs = walk(rnd, from, to, n, lo, hi)
            degs.forEachIndexed { i, d ->
                val last = i == degs.size - 1
                val anchor = d in TakhtMaqam.anchors(info)
                val len = when {
                    last -> holdEnd
                    anchor && rnd.nextFloat() < 0.5f -> PPQ.toLong() * (1 + rnd.nextInt(2))
                    rnd.nextFloat() < 0.6f -> PPQ / 4L
                    else -> PPQ / 2L
                }
                val desc = i > 0 && d < degs[i - 1]
                notes += Note(pitch(info, r, d, desc), t, (len * 0.95).toLong(), if (anchor) 0.8f else 0.65f)
                t += len
            }
        }
        fun section(name: String, kind: String, info: MaqamInfo, r: Int, body: () -> Unit) {
            val s = t; body(); sections += FormSection(name, kind, s, t, info.id, r, 4, 4)
            t += PPQ   // a breath between sections
        }
        val phrases = TakhtMaqam.phrases(m)
        section("Opening on the tonic", "opening", m, root) {
            val p = phrases.first()
            p.degrees.forEachIndexed { i, d -> notes += Note(pitch(m, root, d, i > 0 && d < p.degrees[i - 1]), t, (p.beats[i] * PPQ * 0.95).toLong(), 0.75f); t += (p.beats[i] * PPQ).toLong() }
            run(m, root, p.degrees.last(), 0, 7, -2, gh, 3L * PPQ)
        }
        section("The ghammaz", "ghammaz", m, root) {
            run(m, root, 0, gh, 6, -1, gh + 2, PPQ.toLong())
            run(m, root, gh, anchors.firstOrNull { it in 1 until gh } ?: (gh - 1), 5, 0, gh + 2, PPQ / 2L)
            run(m, root, gh - 1, gh, 4, 0, gh + 3, 3L * PPQ)
        }
        section("The upper jins", "upper", m, root) {
            run(m, root, gh, m.ascending.size, 8, gh - 1, m.ascending.size + 2, 2L * PPQ)
            run(m, root, m.ascending.size, gh, 7, gh - 1, m.ascending.size + 2, 3L * PPQ)
        }
        val mod = playableModulation(m, root)
        if (mod != null) {
            val (tm, tr) = mod
            val tgh = TakhtMaqam.ghammaz(tm)
            section("Modulation to ${tm.nameEn}", "modulation", tm, tr) {
                run(tm, tr, 2, 0, 6, -1, tgh + 1, PPQ.toLong())
                run(tm, tr, 0, tgh, 5, -1, tgh + 1, PPQ.toLong())
                run(tm, tr, tgh, 0, 6, -1, tgh + 1, 3L * PPQ)
            }
        }
        section("Return and qafla", "return", m, root) {
            run(m, root, gh + 1, gh, 4, 0, gh + 2, PPQ.toLong())
            run(m, root, gh, -1, 6, -2, gh + 1, PPQ / 2L)
            notes += Note(pitch(m, root, 0), t, 4L * PPQ - 20, 0.85f); t += 4L * PPQ
        }
        return FormPiece(ArabicForm.TAQSIM, m.id, root, 60, notes, sections)
    }

    // ------------------------------------------------------------------ khana / taslim forms

    private class Meter(val num: Int, val den: Int) { val eighths get() = num * 8 / den; val ticks get() = PPQ * 4L * num / den }

    /**
     * Khanat and taslim: [khanat] khanat of [khanaBars] bars, each followed by the same taslim
     * ([taslimBars] bars, written once and repeated note for note); khana 3 rises and modulates when
     * a related maqam is playable; the last khana may take [lastMeter].
     */
    private fun khanaTaslim(form: ArabicForm, m: MaqamInfo, root: Int, tempo: Int, meter: Meter, lastMeter: Meter?, khanat: Int, khanaBars: Int, taslimBars: Int, seed: Long): FormPiece {
        val rnd = Random(seed)
        val gh = TakhtMaqam.ghammaz(m)
        val notes = ArrayList<Note>()
        val sections = ArrayList<FormSection>()
        var t = 0L
        // the taslim, written once: rises to the ghammaz and closes on the tonic
        val taslim = ArrayList<Note>()
        run {
            var at = 0L; var d = 0
            val targets = (0 until taslimBars).map { b -> when { b == taslimBars - 1 -> 0; b % 2 == 0 -> gh; else -> gh - 1 } }
            for (tg in targets) { val (ns, last) = bar(rnd, m, root, at, meter.eighths, d, tg, 0.8f); taslim += ns; d = last; at += meter.ticks }
        }
        val mod = playableModulation(m, root)
        for (k in 1..khanat) {
            val last = k == khanat && lastMeter != null
            val mt = if (last) lastMeter!! else meter
            val (info, r) = if (k == 3 && mod != null) mod else m to root
            val igh = TakhtMaqam.ghammaz(info)
            val s = t
            var d = if (k == 3) igh else 0
            for (b in 0 until khanaBars) {
                val tg = when {
                    b == khanaBars - 1 -> 0
                    k == 3 -> listOf(igh + 2, igh + 1, igh, igh + 3)[b % 4]
                    k == 2 -> listOf(igh, igh + 1, igh - 1)[b % 3]
                    else -> listOf(2, igh, 1)[b % 3]
                }
                val (ns, lastDeg) = bar(rnd, info, r, t, mt.eighths, d, tg)
                notes += ns; d = lastDeg; t += mt.ticks
            }
            sections += FormSection("Khana $k" + (if (info.id != m.id) " (${info.nameEn})" else ""), "khana", s, t, info.id, r, mt.num, mt.den)
            val ts = t
            notes += taslim.map { it.copy(start = it.start + ts) }
            t += taslimBars * meter.ticks
            sections += FormSection("Taslim", "taslim", ts, t, m.id, root, meter.num, meter.den)
        }
        return FormPiece(form, m.id, root, tempo, notes, sections)
    }

    fun samai(m: MaqamInfo, root: Int, seed: Long = 1) = khanaTaslim(ArabicForm.SAMAI, m, root, 110, Meter(10, 8), Meter(3, 4), 4, 4, 4, seed)
    fun longa(m: MaqamInfo, root: Int, seed: Long = 1) = khanaTaslim(ArabicForm.LONGA, m, root, 152, Meter(2, 4), Meter(3, 4), 4, 8, 8, seed)
    fun bashraf(m: MaqamInfo, root: Int, seed: Long = 1) = khanaTaslim(ArabicForm.BASHRAF, m, root, 96, Meter(4, 4), null, 4, 4, 4, seed)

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
        return FormPiece(ArabicForm.MUWASHSHAH, m.id, root, 104, notes, sections)
    }

    /** Dulab: one short phrase, played twice, ending on the tonic. */
    fun dulab(m: MaqamInfo, root: Int, seed: Long = 1): FormPiece {
        val rnd = Random(seed)
        val meter = Meter(4, 4)
        val gh = TakhtMaqam.ghammaz(m)
        val phrase = ArrayList<Note>()
        run { var at = 0L; var d = 0; for (tg in listOf(gh, gh - 1, 1, 0)) { val (ns, l) = bar(rnd, m, root, at, meter.eighths, d, tg); phrase += ns; d = l; at += meter.ticks } }
        val notes = phrase + phrase.map { it.copy(start = it.start + 4 * meter.ticks) }
        return FormPiece(ArabicForm.DULAB, m.id, root, 100, notes, listOf(FormSection("Dulab", "dulab", 0, 8 * meter.ticks, m.id, root, 4, 4)))
    }

    fun build(form: ArabicForm, m: MaqamInfo, root: Int, seed: Long = 1): FormPiece = when (form) {
        ArabicForm.TAQSIM -> taqsim(m, root, seed)
        ArabicForm.SAMAI -> samai(m, root, seed)
        ArabicForm.LONGA -> longa(m, root, seed)
        ArabicForm.BASHRAF -> bashraf(m, root, seed)
        ArabicForm.MUWASHSHAH -> muwashshah(m, root, seed)
        ArabicForm.DULAB -> dulab(m, root, seed)
    }
}
