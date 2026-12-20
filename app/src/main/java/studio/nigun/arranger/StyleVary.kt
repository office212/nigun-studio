package studio.nigun.arranger

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import studio.nigun.rhythm.Autogen
import studio.nigun.rhythm.Dn
import studio.nigun.rhythm.DrumRole
import studio.nigun.rhythm.Ornaments
import studio.nigun.rhythm.PartKind
import studio.nigun.rhythm.Rhythm
import studio.nigun.rhythm.RhythmPart

/**
 * Bar-to-bar life for every style: each MAIN is written as several ALTERNATES (the engine lets every
 * part pick one per cycle on its own, never the same twice running, see engine/Arranger.h), and
 * inside each alternate the last bar is never a copy of the first:
 *
 * - drums: the groove, then the groove with a lead-in on its last eighth (a pickup taken from the
 *   family's own fill language: tek-ka for a darbuka, a snare drag for a kit); alternates add the
 *   player's ornaments (Autogen) or a different pickup;
 * - bass: a line, not only roots: approach notes into the next bar (scale step from above, leading
 *   step from below), a passing note between low strokes, octave answers;
 * - chords / pad: an anticipated last stroke, a re-strike or an inversion change;
 * - phrases: the answering figure moved by an eighth, a neighbour-note turn.
 *
 * All of it is written over C (the engine maps it to the held chord or, for maqam styles, snaps it
 * into the maqam), so the passing notes are scale notes there.
 */
internal object Vary {
    const val ALTERNATES = 4

    // ------------------------------------------------------------------ drums from the rhythm

    /** The rhythm part [m] laid over [bars] bars for alternate [alt], its last bar always varied. */
    fun drumBars(r: Rhythm, m: RhythmPart, bars: Int, alt: Int, energy: Int): RhythmPart {
        val spb = r.stepsPerBar
        val cyc = m.steps
        val total = bars * spb
        val lines = LinkedHashMap<Int, CharArray>()
        for ((n, s) in m.lines) lines[n] = CharArray(total) { s[it % cyc] }
        fun bar(b: Int): Map<Int, String> = lines.mapValues { String(it.value, b * spb, spb) }
        fun put(b: Int, l: Map<Int, String>) {
            for (a in lines.values) for (i in 0 until spb) a[b * spb + i] = '-'
            for ((n, s) in l) { val a = lines.getOrPut(n) { CharArray(total) { '-' } }; for (i in 0 until spb) a[b * spb + i] = s[i] }
        }
        val fam = Autogen.family(r)
        // the ornamented bar (alternates 1 and 2: what the player adds on the repeat; on Main A a step softer)
        if (alt >= 1 && bars >= 2) {
            val b0 = RhythmPart(PartKind.MAIN, "x", bar(alt % (bars - 1)))
            val orn = Autogen.ornament(r, b0, fam)
            if (orn.lines != b0.lines) put(alt % (bars - 1), if (energy > 0) orn.lines else orn.lines.mapValues { (n, l) ->
                val was = b0.lines[n]
                String(CharArray(l.length) { i -> if (was != null && was[i] == l[i]) l[i] else studio.nigun.rhythm.OrnamentLayer.soften(l[i]) })
            })
        }
        // call and response (round 6): in the fourth alternate of a darbuka groove with a riq, the
        // darbuka calls in the second half of one bar (a tek-ka run where it rested, the riq silent)
        // and the riq answers in the next (its jingles in sixteenths, the darbuka only on the doums)
        if (alt == 3 && bars >= 2 && fam == Autogen.Family.DARBUKA) callAndResponse(r, lines, bars)
        // the last bar leads in: a pickup on its last eighth (a different one per alternate)
        val last = bars - 1
        val cur = bar(last)
        val lead = pickup(r, cur, alt, fam)
        put(last, lead)
        return RhythmPart(PartKind.MAIN, m.label, lines.mapValues { String(it.value) }.filterValues { l -> l.any { it != '-' } }, generated = true)
    }

    private val RIQ_NOTES = setOf(Dn.RIQ, Dn.RIQ_TIK, Dn.RIQ_TAK, Dn.RIQ_SHAKE)

    private fun callAndResponse(r: Rhythm, lines: LinkedHashMap<Int, CharArray>, bars: Int) {
        val riq = lines.keys.filter { it in RIQ_NOTES && lines[it]!!.any { c -> c != '-' } }
        if (riq.isEmpty()) return
        val spb = r.stepsPerBar
        val e = Ornaments.stepsPerEighth(spb, r.num, r.den)
        val s16 = maxOf(1, e / 2)
        val half = spb / 2
        fun line(n: Int) = lines.getOrPut(n) { CharArray(bars * spb) { '-' } }
        var b = 0
        while (b + 1 < bars) {
            // the call: bar b, second half
            for (i in half until spb) {
                val at = b * spb + i
                riq.forEach { line(it)[at] = '-' }
                val struck = lines.any { (n, l) -> n !in RIQ_NOTES && l[at] != '-' }
                if (!struck && (i - half) % s16 == 0) line(if (((i - half) / s16) % 2 == 0) Dn.TEK else Dn.KA)[at] = '.'
            }
            // the response: bar b + 1, second half (the last bar keeps its last eighth for the pickup)
            val end = if (b + 1 == bars - 1) spb - e else spb
            for (i in half until end) {
                val at = (b + 1) * spb + i
                for ((n, l) in lines) if (n !in RIQ_NOTES && DrumRole.of(n) != DrumRole.LOW) l[at] = '-'
                if ((i - half) % s16 == 0) line(riq.first())[at] = if (((i - half) / s16) % 2 == 0) 'o' else '.'
            }
            b += 2
        }
    }

    /**
     * The rhythm's own hand-written fills (their last bar), the source of its pickups: a maqsum leads in
     * with its own "t k S S", a dabke with the tabl, a bulgar with its own figure (round 5: before, every
     * style of a family took the same generic tek-ka).
     */
    private fun ownFills(r: Rhythm): List<Map<Int, String>> =
        r.parts(PartKind.FILL).filter { !it.generated }.map { DrumKit.lastBar(r, it).lines }.filter { it.isNotEmpty() }

    /** One bar with a lead-in on its last eighth (or quarter for C/D-like alternates); always differs from [bar]. */
    fun pickup(r: Rhythm, bar: Map<Int, String>, alt: Int, fam: Autogen.Family): Map<Int, String> {
        val spb = r.stepsPerBar
        val e = Ornaments.stepsPerEighth(spb, r.num, r.den)
        val from = (spb - e * (if (alt == 2) 2 else 1)).coerceAtLeast(0)
        val g = LinkedHashMap<Int, CharArray>()
        bar.forEach { (n, s) -> g[n] = s.toCharArray() }
        fun set(n: Int, i: Int, c: Char) { if (i in 0 until spb) g.getOrPut(n) { CharArray(spb) { '-' } }[i] = c }
        // keep the low strokes (the dancers' floor), replace the rest of the region
        for ((n, a) in g) if (DrumRole.of(n) != DrumRole.LOW) for (i in from until spb) a[i] = '-'
        val region = spb - from
        val notes = bar.keys
        // alternates 0 and 2: the end of the rhythm's own fill where it has one (alternate 2 its second fill, or a quarter of the first)
        val own = ownFills(r)
        val src = if (alt == 0) own.firstOrNull() else if (alt == 2) own.getOrNull(1) ?: own.firstOrNull() else null
        if (src != null) {
            for ((n, l) in src) if (l.length == spb) for (i in from until spb) if (l[i] != '-' && (DrumRole.of(n) != DrumRole.LOW || g[n]?.get(i) == '-' || g[n] == null)) set(n, i, l[i])
            val out = g.mapValues { String(it.value) }.filterValues { l -> l.any { it != '-' } }
            if (out != bar) return out
        }
        val st = r.style
        for (k in 0 until region) {
            val i = from + k
            val c = when { k == region - 1 -> 'x'; k % 2 == 0 -> 'o'; else -> '.' }
            when (fam) {
                Autogen.Family.DARBUKA -> {
                    val tabl = Dn.TABL_TAK in notes || Dn.TABL_DOUM in notes
                    when (alt) {
                        0 -> set(if (k % 2 == 0) Dn.TEK else Dn.KA, i, c)
                        1 -> set(if (k % 2 == 0) Dn.KA else Dn.TEK, i, c)
                        else -> { set(if (k == region - 1) Dn.SLAP else if (k % 2 == 0) Dn.TEK else Dn.KA, i, c); if (tabl && k % 2 == 0) set(Dn.TABL_TAK, i, 'o') }
                    }
                }
                Autogen.Family.FRAME -> {
                    val hi = notes.firstOrNull { DrumRole.of(it) == DrumRole.BACK } ?: Dn.FRAME_HI
                    set(hi, i, c)
                }
                Autogen.Family.KLEZMER -> set(Dn.SNARE, i, if (alt == 1 && k % 2 == 1) '-' else c)
                Autogen.Family.ELECTRONIC -> set(if (alt == 1) Dn.CLAP else Dn.SNARE, i, c)
                Autogen.Family.HAND -> {
                    val v = notes.filter { DrumRole.of(it) == DrumRole.HAND || DrumRole.of(it) == DrumRole.BACK }.ifEmpty { listOf(Dn.CONGA_OPEN) }
                    set(v[(k + alt) % v.size], i, c)
                }
                // a kit leads in the way its idiom does
                Autogen.Family.KIT -> when {
                    // Mizrahi kit with darbuka: the darbuka's tek-ka and a slap
                    Dn.DOUM in notes || Dn.TEK in notes -> set(if (k == region - 1) Dn.SLAP else if (k % 2 == 0) Dn.TEK else Dn.KA, i, c)
                    // jazz: a kick "bomb" answered by the snare, no rolls
                    st == studio.nigun.rhythm.Style.JAZZ -> if (k == 0) set(Dn.SNARE, i, 'o') else if (k == region - 1) set(Dn.KICK, i, 'x')
                    // Latin: timbale / tom strokes (abanico-like)
                    st == studio.nigun.rhythm.Style.LATIN -> set(if (k % 2 == 0) Dn.TOM_HIGH else Dn.TOM_MID, i, if (k == region - 1) 'x' else 'o')
                    // reggae: rim clicks into a tom
                    st == studio.nigun.rhythm.Style.REGGAE || st == studio.nigun.rhythm.Style.AFRICAN -> set(if (k == region - 1) Dn.TOM_LOW else Dn.RIM, i, c)
                    // rock and metal: toms down to the floor, with the kick
                    st == studio.nigun.rhythm.Style.ROCK || st == studio.nigun.rhythm.Style.METAL -> {
                        set(listOf(Dn.TOM_HIGH, Dn.TOM_MID, Dn.TOM_LOW, Dn.TOM_FLOOR)[(k * 4) / maxOf(1, region)], i, c); if (k == region - 1) set(Dn.KICK, i, 'x')
                    }
                    // funk and soul: ghost notes and an open hat
                    st == studio.nigun.rhythm.Style.FUNK -> { set(Dn.SNARE, i, if (k == region - 1) 'x' else '.'); if (k == region - 1) set(Dn.OPEN_HAT, i, 'o') }
                    // country and folk: a rim click and the snare
                    st == studio.nigun.rhythm.Style.FOLK -> set(if (k == region - 1) Dn.SNARE else Dn.RIM, i, c)
                    else -> when (alt) {
                        0 -> set(Dn.SNARE, i, if (k == region - 1) 'x' else '.')
                        1 -> set(if (k == region - 1) Dn.TOM_HIGH else Dn.SNARE, i, c)
                        else -> set(if (k % 2 == 0) Dn.TOM_MID else Dn.SNARE, i, c)
                    }
                }
            }
        }
        val out = g.mapValues { String(it.value) }.filterValues { l -> l.any { it != '-' } }
        if (out != bar) return out
        // the region already held exactly that: put a ghost stroke on the last step instead
        val t = when (fam) { Autogen.Family.DARBUKA -> Dn.KA; Autogen.Family.KIT -> Dn.HAT; else -> notes.first() }
        val alt2 = LinkedHashMap(out.mapValues { it.value.toCharArray() })
        val a = alt2.getOrPut(t) { CharArray(spb) { '-' } }
        a[spb - 1] = if (a[spb - 1] == '-') '.' else '-'
        if (a.all { it == '-' }) alt2.remove(t)
        return alt2.mapValues { String(it.value) }
    }

    // ------------------------------------------------------------------ band parts

    /**
     * The notes [ns] of one bar of a pitched or hand-drum part, varied for alternate [alt] and bar
     * [b] of [bars]. Alternate 0's first bar is the written groove.
     */
    fun bar(role: PartRole, ns: List<N>, c: Ctx, alt: Int, b: Int, bars: Int): List<N> {
        if (ns.isEmpty()) return ns
        val lastBar = b == bars - 1
        val out = when (role) {
            // the fourth alternate combines: octave answers with the passing note
            PartRole.BASS -> if (alt == 3) bass(bass(ns, c, 2, false), c, 1, lastBar) else bass(ns, c, alt, lastBar)
            PartRole.CHORD -> if (alt == 3) chord(chord(ns, c, 2, false), c, 0, lastBar) else chord(ns, c, alt, lastBar)
            PartRole.PAD -> if (alt == 3) pad(pad(ns, c, 1, false), c, 0, lastBar) else pad(ns, c, alt, lastBar)
            PartRole.PHRASE -> if (alt == 3) phrase(phrase(ns, c, 1, false), c, 2, lastBar) else phrase(ns, c, alt, lastBar)
            PartRole.DRUMS -> drums(ns, c, alt % 3, lastBar)
        }
        return out.sortedWith(compareBy({ it.q }, { it.note }))
    }

    private fun weak(q: Double, c: Ctx) = c.beats.none { abs(it - q) < 1e-6 }

    /** Bass lines: approach notes into the next bar, a passing note, octave answers. */
    private fun bass(ns: List<N>, c: Ctx, alt: Int, lastBar: Boolean): List<N> {
        val out = ns.toMutableList()
        val end = c.barQ
        fun approach(note: Int, v: Float) {
            // shorten whatever is sounding at the last eighth and add the approach note there
            val at = end - 0.5
            if (at <= 0.0) return
            for (i in out.indices) { val n = out[i]; if (n.q < at && n.q + n.len > at) out[i] = n.copy(len = max(0.1, at - n.q - 0.02)) }
            out.removeAll { it.q >= at - 1e-6 }
            out += N(at, 0.45, note, v)
        }
        val lows = ns.filter { it.note % 12 == 0 }
        when {
            // alternate 0: the written groove, with an approach from the scale step above at the end of the block
            alt == 0 -> if (lastBar) approach(38, 0.66f)
            // alternate 1: a passing note (third of the scale) between two low strokes, the leading step below at the end
            alt == 1 -> {
                val gaps = lows.zipWithNext().filter { (a, b) -> b.q - a.q >= 1.0 }
                gaps.firstOrNull()?.let { (a, b) ->
                    val mid = ((a.q + b.q) / 2 * 2).roundToInt() / 2.0
                    if (out.none { abs(it.q - mid) < 0.2 }) {
                        val i = out.indexOf(a); if (i >= 0) out[i] = a.copy(len = min(a.len, mid - a.q - 0.02))
                        out += N(mid, min(0.9, b.q - mid - 0.05), 40, a.v * 0.85f)
                    }
                }
                if (lastBar) approach(35, 0.64f) else approach(43, 0.6f)
            }
            // alternate 2: octave answers on the weak low strokes, a fifth-to-root approach at the end
            else -> {
                for (i in out.indices) { val n = out[i]; if (n.note % 12 == 0 && weak(n.q, c) && n.q > 0) out[i] = n.copy(note = n.note + 12, v = n.v * 0.9f) }
                if (lastBar) approach(43, 0.66f)
            }
        }
        return out
    }

    /** Chords: the written strokes, a pushed (anticipated) last stroke, or a re-voicing an inversion up. */
    private fun chord(ns: List<N>, c: Ctx, alt: Int, lastBar: Boolean): List<N> = when (alt) {
        0 -> if (lastBar) push(ns, c) else ns
        1 -> if (lastBar) push(ns, c) else invert(ns)
        else -> if (lastBar) push(invert(ns), c) else ns.map { if (weak(it.q, c)) it.copy(v = it.v * 0.82f) else it }
    }

    /** the last stroke an eighth early, tied over (the comping "push" into the next bar) */
    private fun push(ns: List<N>, c: Ctx): List<N> {
        val lastQ = ns.maxOf { it.q }
        val early = lastQ - 0.5
        if (early < 0 || ns.any { abs(it.q - early) < 1e-6 }) return ns.map { if (abs(it.q - lastQ) < 1e-6) it.copy(len = max(0.1, it.len * 0.5), v = it.v * 0.75f) else it }
        return ns.map { if (abs(it.q - lastQ) < 1e-6) it.copy(q = early, len = it.len + 0.5) else it }
    }

    /** the lowest note of each stroke moved an octave up (next inversion) */
    private fun invert(ns: List<N>): List<N> = ns.groupBy { it.q }.flatMap { (_, g) ->
        if (g.size < 2) g else { val lo = g.minBy { it.note }; g.map { if (it === lo) it.copy(note = it.note + 12) else it } }
    }

    private fun pad(ns: List<N>, c: Ctx, alt: Int, lastBar: Boolean): List<N> = fixOverlaps(when (alt) {
        // a soft re-strike half way through the block's last bar
        0 -> if (lastBar) ns + ns.filter { it.q < 1e-6 && it.len > c.barQ / 2 + 0.1 }.map { N(c.barQ / 2, c.barQ / 2 - 0.05, it.note, it.v * 0.7f) } else ns
        1 -> invert(ns)
        else -> if (lastBar) invert(ns).map { it.copy(v = it.v * 1.05f) } else ns.map { it.copy(v = it.v * 0.92f) }
    })

    private fun fixOverlaps(l: List<N>): List<N> {
        // a re-strike cuts the held note of the same pitch
        val out = l.sortedBy { it.q }.toMutableList()
        for (i in out.indices) for (j in i + 1 until out.size) if (out[j].note == out[i].note && out[j].q > out[i].q && out[i].q + out[i].len > out[j].q)
            out[i] = out[i].copy(len = max(0.05, out[j].q - out[i].q - 0.02))
        return out
    }

    /** Phrases: the figure an eighth later (or earlier), or a neighbour-note turn on its longest note. */
    private fun phrase(ns: List<N>, c: Ctx, alt: Int, lastBar: Boolean): List<N> = when {
        alt == 0 && !lastBar -> ns
        alt == 1 -> {
            val shift = if (ns.maxOf { it.q + it.len } + 0.5 <= c.barQ) 0.5 else if (ns.minOf { it.q } >= 0.5) -0.5 else 0.0
            if (shift != 0.0) ns.map { it.copy(q = it.q + shift) } else turn(ns)
        }
        else -> turn(ns)
    }

    /** the longest note starts with its upper neighbour (a written grace, snapped into the maqam/chord scale) */
    private fun turn(ns: List<N>): List<N> {
        val long = ns.maxBy { it.len }
        if (long.len < 0.5) return ns.map { it.copy(v = it.v * 0.88f) }
        val g = 0.125
        return ns.filter { it !== long } + listOf(N(long.q, g, long.note + 2, long.v * 0.75f), N(long.q + g, long.len - g, long.note, long.v))
    }

    /** Hand drums written as a part (riq, tabl): a jingle pickup on the last eighth of the block, softer weak strokes otherwise. */
    private fun drums(ns: List<N>, c: Ctx, alt: Int, lastBar: Boolean): List<N> {
        val out = ns.toMutableList()
        if (lastBar || alt == 2) {
            val at = c.barQ - 0.5
            out.removeAll { it.q > at - 1e-6 && DrumRole.of(it.note) != DrumRole.LOW }
            val note = ns.firstOrNull { DrumRole.of(it.note) == DrumRole.TIME }?.note ?: ns.first().note
            out += N(at, 0.1, note, 0.5f); out += N(at + 0.25, 0.1, note, 0.7f)
        }
        if (alt == 1) return out.map { if (weak(it.q, c)) it.copy(v = it.v * 0.85f) else it }
        return out
    }
}
