package studio.nigun.arranger

import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import studio.nigun.model.ScaleType
import studio.nigun.rhythm.Autogen
import studio.nigun.rhythm.Dn
import studio.nigun.rhythm.DrumRole
import studio.nigun.rhythm.PartKind
import studio.nigun.rhythm.Rhythm
import studio.nigun.rhythm.RhythmPart

/*
 * The toolkit the style content is written with. A style is a drum groove from the rhythm library
 * plus band parts; every part is a [PartSpec] whose `main` writes one bar of its groove at an energy
 * level (0 = Main A, sparse ... 3 = Main D, full). Fills, intro, break and ending have idiomatic
 * defaults per role (bass walk-ups, chord kicks, phrase runs, held final chords) that a style can
 * override. Positions and lengths are in quarter notes ([Q] ticks); everything is written over a
 * C major chord in C (see [BandStyle]).
 */

internal const val Q = 960

/** One note while writing: position and length in quarter notes, MIDI note (or Dn drum), velocity. */
internal data class N(val q: Double, val len: Double, val note: Int, val v: Float)

/**
 * Mini notation: "pos len note [vel]; ..." with notes as names (C4 = 60, sharps '#', flats 'b') or
 * numbers, chords joined by '+'. Example: `pat("0 1 C2; 1.5 .5 G2 .6; 3 1 E4+G4+C5")`.
 */
internal fun pat(s: String, v: Float = 0.8f): List<N> = s.split(';').map { it.trim() }.filter { it.isNotEmpty() }.flatMap { tok ->
    val f = tok.split(Regex("\\s+"))
    require(f.size >= 3) { "bad token '$tok'" }
    val vel = f.getOrNull(3)?.toFloat() ?: v
    f[2].split('+').map { N(f[0].toDouble(), f[1].toDouble(), noteOf(it), vel) }
}

private val letter = mapOf('C' to 0, 'D' to 2, 'E' to 4, 'F' to 5, 'G' to 7, 'A' to 9, 'B' to 11)
internal fun noteOf(s: String): Int {
    s.toIntOrNull()?.let { return it }
    var i = 1
    var pc = letter[s[0]] ?: error("bad note $s")
    while (i < s.length && (s[i] == '#' || s[i] == 'b')) { pc += if (s[i] == '#') 1 else -1; i++ }
    return 12 * (s.substring(i).toInt() + 1) + pc
}

/** The same notes shifted by [dq] quarters. */
internal fun List<N>.at(dq: Double) = map { it.copy(q = it.q + dq) }
internal fun List<N>.vel(f: Float) = map { it.copy(v = (it.v * f).coerceIn(0.05f, 1f)) }
internal fun List<N>.up(semi: Int) = map { it.copy(note = it.note + semi) }

/** A chord struck at [q] (a strum when [spread] > 0: lowest string first). */
internal fun hit(q: Double, len: Double, voicing: IntArray, v: Float, spread: Double = 0.0): List<N> =
    voicing.mapIndexed { i, n -> N(q + i * spread, max(0.05, len - i * spread), n, v) }

/** What a part generator knows about the section it writes. */
internal class Ctx(
    val kind: SectionKind,
    val index: Int,
    /** 0..3: Main A..D (fills use their variation's energy) */
    val energy: Int,
    val bars: Int,
    val num: Int,
    val den: Int,
    /** the low (doum, kick, poyk) and back (tek, snare) strokes of one bar of the section's groove, in quarters */
    val lows: List<Double>,
    val backs: List<Double>,
    /** which MAIN alternate is being written (0..Vary.ALTERNATES-1; 0 outside the mains) */
    val alt: Int = 0,
    /** how the style ends (the ending's final stroke: short for [EndingKind.STOP], held otherwise) */
    val endKind: EndingKind = EndingKind.HELD,
) {
    val barQ: Double = 4.0 * num / den
    val compound: Boolean = den == 8 && num % 3 == 0 && num > 3
    /** the counted beat: a quarter in x/4, a dotted quarter in compound meters, an eighth otherwise */
    val beatQ: Double = when { den <= 4 -> 4.0 / den; compound -> 1.5; else -> 4.0 / den }
    /** beat positions of a bar: even in simple and compound meters, the groove's strong strokes in additive ones */
    val beats: List<Double> = when {
        den <= 4 || compound || num <= 3 -> (0 until (barQ / beatQ).roundToInt()).map { it * beatQ }
        else -> (lows + backs).filter { it < barQ }.distinct().sorted().ifEmpty { listOf(0.0) }.let { if (it.first() > 0.0) listOf(0.0) + it else it }
    }
    /** where the fill figure of fill [idx] starts: the last beat for A/B, the last two beats (at most half a bar) for C/D */
    fun fillFrom(idx: Int): Double {
        val last = beats.last()
        if (idx < 2 || beats.size < 2) return last
        return min(last, max(barQ / 2, beats[beats.size - 2]))
    }
    fun with(kind: SectionKind = this.kind, energy: Int = this.energy) = Ctx(kind, index, energy, bars, num, den, lows, backs, alt, endKind)
}

internal typealias BarGen = (Ctx, Int) -> List<N>
internal typealias SecGen = (Ctx) -> List<N>

/** A band part: its mixer entry, the groove per bar and optional section overrides. */
internal class PartSpec(
    val part: StylePart,
    /** CHORD / PAD: the voicing defaults (fills, breaks, endings) strike */
    val voicing: IntArray = intArrayOf(60, 64, 67),
    /** PHRASE: the scale runs are written in (on C; maqam phrases use their maqam, descending form going down) */
    val scale: ScaleType = ScaleType.MAJOR,
    val main: BarGen,
    val fill: SecGen? = null,
    val intro: SecGen? = null,
    val ending: SecGen? = null,
    val brk: SecGen? = null,
) {
    /** false: the part writes its own alternates (from [Ctx.alt]); true: [Vary] varies the written groove */
    var vary: Boolean = true
    /** set by the assembler: the first PHRASE part leads the default intro, fill, break and ending phrases; the others lay out or hold */
    var lead: Boolean = true
}

internal fun part(
    role: PartRole, preset: String, en: String, he: String, low: Int, high: Int, db: Float = 0f, pan: Float = 0f,
) = StylePart(role, preset, low, high, db, pan, en, he)

// ---------------------------------------------------------------- drums from the rhythm library

/** The style's main drum part: the four mains (sparse to full), intro and ending, all from one library rhythm. */
internal class RhythmDrums(
    val rhythm: Rhythm,
    val preset: String,
    val mains: List<RhythmPart>,
    val intro: RhythmPart,
    val ending: RhythmPart,
    val nameEn: String = "Drums",
    val nameHe: String = "תופים",
    val volumeDb: Float = 0f,
) {
    val family: Autogen.Family = Autogen.family(rhythm)
    init { require(mains.size == 4) }
    /**
     * Fill per main: the rhythm's own hand-written fills (their last bar) take A and B where the
     * library has them; the rest are written from their main by [DrumKit.fill].
     */
    val fills: List<RhythmPart> = run {
        val hand = rhythm.parts(PartKind.FILL).filter { !it.generated }.map { DrumKit.lastBar(rhythm, it) }
        (0..3).map { i -> hand.getOrNull(i)?.takeIf { i < 2 } ?: DrumKit.fill(rhythm, mains[i], i) }
    }
}

internal object DrumKit {
    fun count(p: RhythmPart) = p.lines.values.sumOf { l -> l.count { it != '-' } }

    /**
     * Four mains, sparse to full: the rhythm's own variations ordered by how many strokes they have,
     * completed with the ornaments a player adds (Autogen) and a time layer where the rhythm has fewer
     * than four. [order] picks and orders variations by label instead.
     */
    fun mains(r: Rhythm, order: List<String>? = null): List<RhythmPart> {
        val src = if (order != null) order.map { l -> r.mains.first { it.label == l } } else r.mains.sortedBy { count(it) }
        val out = ArrayList<RhythmPart>()
        for (p in src) if (out.size < 4 && (out.isEmpty() || count(p) > count(out.last()))) out += p
        while (out.size < 4) out += intensify(r, out.last(), out.size)
        return out.mapIndexed { i, p -> p.copy(label = "ABCD"[i].toString()) }
    }

    /** A busier version of [p]: the idiomatic ornaments first, then a time layer, then accents. Always adds strokes. */
    fun intensify(r: Rhythm, p: RhythmPart, level: Int): RhythmPart {
        val fam = Autogen.family(r)
        val orn = Autogen.ornament(r, p, fam)
        if (count(orn) > count(p)) return orn.copy(kind = PartKind.MAIN)
        val g = p.lines.mapValues { it.value.toCharArray() }.toMutableMap()
        val n = p.steps
        val time = g.keys.firstOrNull { DrumRole.of(it) == DrumRole.TIME } ?: when (fam) {
            Autogen.Family.DARBUKA -> Dn.KA; Autogen.Family.FRAME -> Dn.DAF_JINGLE; Autogen.Family.KLEZMER -> Dn.TAMB
            Autogen.Family.HAND -> Dn.SHAKER; else -> Dn.HAT
        }
        val row = g.getOrPut(time) { CharArray(n) { '-' } }
        val stride = if (r.stepsPerBar >= 12 && level < 3) 2 else 1
        var added = 0
        for (i in 0 until n step stride) if (g.values.none { it[i] != '-' }) { row[i] = if (i % (stride * 2) == 0) 'o' else '.'; added++ }
        if (added == 0) for (i in 0 until n) if (row[i] == '-') { row[i] = '.'; added++ }
        if (added == 0) {
            val acc = when (fam) { Autogen.Family.DARBUKA -> Dn.SLAP; Autogen.Family.KLEZMER -> Dn.POYK_CYMBAL; Autogen.Family.FRAME -> Dn.DAF_JINGLE; else -> Dn.CRASH }
            g.getOrPut(acc) { CharArray(n) { '-' } }.let { a -> (0 until n step max(1, r.stepsPerBar)).forEach { a[it] = 'x' }; if (n > 1) a[n - 1] = 'o' }
        }
        return RhythmPart(PartKind.MAIN, p.label + "+", g.mapValues { String(it.value) }, generated = true)
    }

    private fun ramp(k: Int, n: Int): Char = when ((k * 4) / max(1, n)) { 0 -> '.'; 1 -> 'o'; 2 -> 'x'; else -> 'X' }

    /** Beat steps of one bar of the rhythm (simple, compound or the additive groups). */
    private fun beatSteps(r: Rhythm): List<Int> = Autogen.beatSteps(r, r.stepsPerBar).filter { it < r.stepsPerBar }.ifEmpty { listOf(0) }

    /**
     * Fill [idx] (A..D) of main [m]: the last bar of the groove with its end turned into a fill. A and B
     * fill the last beat (B with a different figure), C and D the last two beats (D the strongest), so
     * the four fills differ and each leads back into its own main.
     */
    fun fill(r: Rhythm, m: RhythmPart, idx: Int): RhythmPart {
        val spb = r.stepsPerBar
        val startBar = (m.steps / spb - 1) * spb
        val g = LinkedHashMap<Int, CharArray>()
        for ((n, s) in m.lines) g[n] = s.substring(startBar, startBar + spb).toCharArray()
        fun row(n: Int) = g.getOrPut(n) { CharArray(spb) { '-' } }
        fun set(n: Int, i: Int, c: Char) { if (i in 0 until spb) row(n)[i] = c }
        val beats = beatSteps(r)
        val last = beats.last()
        val from = if (idx < 2 || beats.size < 2) last else min(last, max(spb / 2, beats[beats.size - 2]))
        val region = max(1, spb - from)
        val keepTime = idx < 2
        for ((n, a) in g) if (!(keepTime && DrumRole.of(n) == DrumRole.TIME)) for (i in from until spb) a[i] = '-'
        val fam = Autogen.family(r)
        val notes = m.lines.keys
        for (k in 0 until region) {
            val i = from + k
            val rp = ramp(k, region)
            when (fam) {
                Autogen.Family.DARBUKA -> when (idx) {
                    0 -> set(if (k % 2 == 0) Dn.TEK else Dn.KA, i, rp)
                    1 -> set(if (k >= region - 2) Dn.DOUM else if (k % 2 == 0) Dn.TEK else Dn.KA, i, if (k >= region - 2) 'x' else rp)
                    2 -> set(if (k == 0) Dn.DOUM else if (k % 2 == 0) Dn.KA else Dn.TEK, i, if (k == 0) 'X' else rp)
                    else -> { set(if (k % 2 == 0) Dn.TEK else Dn.KA, i, if (i in beats) 'X' else rp); if (k == 0) set(Dn.DARBUKA_ROLL, i, 'x') }
                }
                Autogen.Family.FRAME -> {
                    val lo = notes.firstOrNull { DrumRole.of(it) == DrumRole.LOW } ?: Dn.FRAME_LO
                    val hi = notes.firstOrNull { DrumRole.of(it) == DrumRole.BACK } ?: Dn.FRAME_HI
                    when (idx) {
                        0 -> set(if (k == region - 1) lo else hi, i, rp)
                        1 -> set(if (k % 2 == 0) lo else hi, i, rp)
                        2 -> set(if (k % 3 == 2) lo else hi, i, rp)
                        else -> set(if (k % 2 == 0) lo else hi, i, if (k % 2 == 0) 'X' else 'x')
                    }
                }
                Autogen.Family.KLEZMER -> when (idx) {
                    0 -> set(Dn.SNARE, i, rp)
                    1 -> if (k % 2 == 0) set(Dn.SNARE, i, 'x')
                    2 -> { set(Dn.SNARE, i, rp); if (i in beats) set(Dn.POYK, i, 'x') }
                    else -> { set(Dn.SNARE, i, if (k % 2 == 0) 'X' else 'x'); if (k % 2 == 0) set(Dn.POYK, i, 'x') }
                }
                Autogen.Family.ELECTRONIC -> {
                    val sn = if (Dn.CLAP in notes) Dn.CLAP else Dn.SNARE
                    when (idx) {
                        0 -> if (k % 2 == 0) set(sn, i, rp)
                        1 -> set(Dn.SNARE, i, rp)
                        2 -> { set(Dn.SNARE, i, rp); if (i in beats) set(Dn.KICK, i, 'x') }
                        else -> { set(Dn.SNARE, i, rp); set(Dn.CLAP, i, rp); if (k % 2 == 0) set(Dn.KICK, i, 'x') }
                    }
                }
                Autogen.Family.HAND -> {
                    val v = notes.filter { DrumRole.of(it) != DrumRole.TIME }.ifEmpty { listOf(Dn.CONGA_OPEN, Dn.CONGA_MUTE) }
                    when (idx) {
                        0 -> set(v[k % v.size], i, rp)
                        1 -> set(v[(v.size - 1) - k % v.size], i, rp)
                        2 -> set(if (i in beats) v.first() else v.last(), i, rp)
                        else -> if (k % 2 == 0) v.take(2).forEach { set(it, i, 'x') } else set(v.last(), i, 'o')
                    }
                }
                // a kit fills in its idiom: jazz comps with snare and kick "bombs" on the triplets, Latin plays the
                // timbales (toms) with the cowbell, Mizrahi kits hand the fill to the darbuka; the rest roll and run the toms
                Autogen.Family.KIT -> if (r.style == studio.nigun.rhythm.Style.JAZZ) {
                    val t = max(1, r.stepsPerBar / (r.num * 3)).let { if (r.stepsPerBar % (r.num * 3) == 0) it else max(1, r.stepsPerBar / (r.num * 2)) }
                    if (k % t == 0) when ((k / t + idx) % 3) {
                        0 -> set(Dn.SNARE, i, if (k == 0) 'o' else '.')
                        1 -> set(Dn.SNARE, i, 'o')
                        else -> { set(Dn.KICK, i, 'x'); if (idx >= 2) set(Dn.CRASH, i, 'o') }
                    }
                    if (k == region - 1) set(Dn.KICK, i, 'x')
                } else if (r.style == studio.nigun.rhythm.Style.LATIN) {
                    set(if ((k + idx) % 2 == 0) Dn.TOM_HIGH else Dn.TOM_MID, i, rp)
                    if (i in beats) set(Dn.COWBELL, i, 'x')
                    if (k == region - 1 && idx >= 2) set(Dn.CRASH, i, 'x')
                } else if (Dn.DOUM in notes || Dn.TEK in notes) {
                    set(if (k == region - 1) Dn.SLAP else if (k % 2 == 0) Dn.TEK else Dn.KA, i, rp)
                    if (k == 0) set(Dn.SNARE, i, 'x')
                    if (idx >= 2 && i in beats) set(Dn.KICK, i, 'x')
                } else {
                    val toms = listOf(Dn.TOM_HIGH, Dn.TOM_MID, Dn.TOM_LOW, Dn.TOM_FLOOR)
                    when (idx) {
                        0 -> { set(Dn.SNARE, i, rp); if (k == 0) set(Dn.KICK, i, 'x') }
                        1 -> set(toms[(k * toms.size) / region], i, ramp(k + region / 2, region + region / 2))
                        2 -> { set(if (k % 2 == 0) Dn.SNARE else toms[(k / 2) % 4], i, rp); if (i in beats) set(Dn.KICK, i, 'x') }
                        else -> if (k % 2 == 0) { set(Dn.SNARE, i, 'X'); set(Dn.TOM_FLOOR, i, 'x'); set(Dn.KICK, i, 'x') } else set(Dn.SNARE, i, 'o')
                    }
                }
            }
        }
        if (fam == Autogen.Family.DARBUKA && idx != 1) set(Dn.SLAP, spb - 1, 'X')
        if (fam == Autogen.Family.KLEZMER && idx >= 2) { set(Dn.POYK, spb - 1, 'X'); set(Dn.POYK_CYMBAL, spb - 1, 'x') }
        return RhythmPart(PartKind.FILL, "ABCD"[idx].toString(), g.filterValues { a -> a.any { it != '-' } }.mapValues { String(it.value) }, generated = true)
    }

    /** The last bar of a (possibly longer) part. */
    fun lastBar(r: Rhythm, p: RhythmPart): RhythmPart {
        val spb = r.stepsPerBar
        val from = p.steps - spb
        return p.copy(lines = p.lines.mapValues { it.value.substring(from) }.filterValues { l -> l.any { it != '-' } })
    }

    /** One bar: a hit on the downbeat, silence, and a two-stroke pickup into the next bar. */
    fun breakBar(r: Rhythm, m: RhythmPart): RhythmPart {
        val spb = r.stepsPerBar
        val fam = Autogen.family(r)
        val notes = m.lines.keys
        val g = LinkedHashMap<Int, CharArray>()
        fun set(n: Int, i: Int, c: Char) { if (i in 0 until spb) g.getOrPut(n) { CharArray(spb) { '-' } }[i] = c }
        val low = notes.firstOrNull { DrumRole.of(it) == DrumRole.LOW } ?: Dn.KICK
        val back = notes.firstOrNull { DrumRole.of(it) == DrumRole.BACK } ?: Dn.SNARE
        set(low, 0, 'X')
        when (fam) {
            Autogen.Family.DARBUKA -> set(Dn.SLAP, 0, 'X')
            Autogen.Family.KLEZMER -> set(Dn.POYK_CYMBAL, 0, 'X')
            Autogen.Family.FRAME, Autogen.Family.HAND -> set(back, 0, 'x')
            else -> set(Dn.CRASH, 0, 'X')
        }
        set(back, spb - 2, 'o'); set(back, spb - 1, 'x')
        return RhythmPart(PartKind.MAIN, "break", g.mapValues { String(it.value) }, generated = true)
    }

    /** Notes of a part laid over [ticks] ticks (repeated), the bar [fromBar] of the part first. */
    fun notes(r: Rhythm, p: RhythmPart, ticks: Int, fromBar: Int = 0): List<PatternNote> {
        val cycle = r.cycleTicks(p).toInt()
        val base = r.notes(p)
        val out = ArrayList<PatternNote>()
        val shift = fromBar * r.barTicks.toInt()
        var t = -shift
        while (t < ticks) {
            for (n in base) {
                val at = t + n.start.toInt()
                if (at in 0 until ticks) out += PatternNote(at, min(n.length.toInt(), ticks - at), n.pitch, n.velocity)
            }
            t += cycle
        }
        return out
    }
}

// ---------------------------------------------------------------- default sections per role

internal object Defaults {
    private val upScale = intArrayOf(36, 38, 40, 41, 43, 45, 47)
    private val downFromOctave = intArrayOf(48, 47, 45, 43, 41, 40, 38)
    private val chromaticUp = intArrayOf(40, 41, 42, 43, 44, 45, 46, 47)
    private val octaves = intArrayOf(36, 48, 36, 48, 36, 48, 36, 47)

    /** The notes on a sixteenth grid, ending at the end of the region (leading notes dropped if they do not fit). */
    private fun spread(from: Double, region: Double, notes: List<Int>, v: Float, legato: Double = 0.9): List<N> {
        if (notes.isEmpty() || region <= 0) return emptyList()
        var ns = notes
        fun stepFor(k: Int) = kotlin.math.floor(region / k / 0.25) * 0.25
        while (ns.size > 1 && stepFor(ns.size) < 0.25) ns = ns.drop(1)
        val step = stepFor(ns.size).takeIf { it >= 0.25 } ?: region
        val start = from + region - ns.size * step
        return ns.mapIndexed { i, n -> N(start + i * step, step * legato, n, (v + 0.05f * i).coerceAtMost(1f)) }
    }

    /** Moves phrase notes by octaves to the register the part plays its grooves in, inside its range. */
    private fun fit(spec: PartSpec, c: Ctx, notes: List<N>): List<N> {
        if (notes.isEmpty()) return notes
        val ref = (0..1).flatMap { spec.main(c.with(kind = SectionKind.MAIN, energy = 3), it) }.map { it.note }.ifEmpty { listOf((spec.part.low + spec.part.high) / 2) }.average()
        val mean = notes.map { it.note }.average()
        var shift = Math.round((ref - mean) / 12.0).toInt() * 12
        while (notes.maxOf { it.note } + shift > spec.part.high && notes.minOf { it.note } + shift - 12 >= spec.part.low) shift -= 12
        while (notes.minOf { it.note } + shift < spec.part.low && notes.maxOf { it.note } + shift + 12 <= spec.part.high) shift += 12
        if (notes.maxOf { it.note } + shift > spec.part.high || notes.minOf { it.note } + shift < spec.part.low) shift = 0
        return notes.map { it.copy(note = it.note + shift) }
    }

    /** Scale degree on C (0 = C4) in [s]; descending lines take the descending form. */
    fun deg(s: ScaleType, d: Int, descending: Boolean = false, base: Int = 60) = s.degreeToPitch(0, d, base, descending)

    /** The voicing an octave up, or its next inversion up, whichever stays under [high]. */
    fun brighter(v: IntArray, high: Int): IntArray = when {
        v.all { it + 12 <= high } -> v.map { it + 12 }.toIntArray()
        v.min() + 12 <= high -> (v.filter { it != v.min() } + (v.min() + 12)).sorted().toIntArray()
        else -> (v.filter { it != v.max() } + (v.max() - 12)).sorted().toIntArray()
    }

    fun cut(notes: List<N>, until: Double) = notes.filter { it.q < until - 1e-6 }.map { if (it.q + it.len > until) it.copy(len = until - it.q) else it }

    fun fill(spec: PartSpec, c: Ctx): List<N> {
        val idx = c.index
        val from = c.fillFrom(idx)
        val region = c.barQ - from
        val base = cut(spec.main(c, 0), from)
        val n8 = max(1, (region / 0.5).roundToInt())
        val n16 = max(2, (region / 0.25).roundToInt())
        val v = spec.voicing
        val tail: List<N> = when (spec.part.role) {
            PartRole.BASS -> when (idx) {
                0 -> spread(from, region, upScale.takeLast(min(n8, 7)).toList(), 0.75f)
                1 -> spread(from, region, downFromOctave.take(min(n8, 7)).toList(), 0.75f)
                2 -> spread(from, region, chromaticUp.takeLast(min(n8, 8)).toList(), 0.72f)
                else -> spread(from, region, octaves.takeLast(min(n8, 8)).toList(), 0.82f, 0.6)
            }
            PartRole.CHORD -> when (idx) {
                0 -> hit(from, region * 0.9, v, 0.9f)
                1 -> (0 until n8).flatMap { hit(from + it * 0.5, 0.35, v, 0.7f + 0.05f * it) }
                2 -> (0 until n8).filter { it % 2 == 1 || it == n8 - 1 }.flatMap { hit(from + it * 0.5, 0.4, v, 0.85f) }
                else -> (0 until n8).flatMap { hit(from + it * 0.5, 0.3, brighter(v, spec.part.high), 0.75f + 0.05f * it) }
            }
            PartRole.PAD -> when (idx) {
                0 -> hit(from, region, v, 0.7f)
                1 -> hit(from, region, brighter(v, spec.part.high), 0.75f)
                2 -> hit(from, region / 2, v, 0.65f) + hit(from + region / 2, region / 2, v, 0.8f)
                else -> (0 until max(1, (region / c.beatQ).roundToInt())).flatMap { hit(from + it * c.beatQ, c.beatQ, v, 0.7f + 0.08f * it) }
            }
            PartRole.PHRASE -> if (!spec.lead) emptyList() else fit(spec, c, {
                val s = spec.scale
                when (idx) {
                    0 -> spread(from, region, (7 - min(n16, 8) + 1..7).map { deg(s, it) }, 0.7f)
                    1 -> spread(from, region, (min(n16, 8) - 1 downTo 0).map { deg(s, it, true) }, 0.7f)
                    2 -> spread(from, region, (4 - min(n8, 8) + 1..4).map { deg(s, it) }, 0.72f)
                    else -> spread(from, region, (7 downTo 7 - min(n16, 8) + 1).map { deg(s, it, true) }, 0.75f)
                }
            }())
            PartRole.DRUMS -> {
                val note = spec.main(c, 0).firstOrNull()?.note ?: Dn.TEK
                (0 until n16).map { N(from + it * region / n16, 0.1, note, 0.4f + 0.5f * it / n16) }
            }
        }
        return base + tail
    }

    fun intro(spec: PartSpec, c: Ctx): List<N> {
        val bars = c.bars
        val last = (bars - 1) * c.barQ
        val c0 = c.with(energy = 0)
        val v = spec.voicing
        return when (spec.part.role) {
            PartRole.BASS -> (0 until bars - 1).map { N(it * c.barQ, c.barQ * 0.95, 36, 0.7f) } +
                cut(spec.main(c0, 0), c.fillFrom(0)).at(last) + spread(last + c.fillFrom(0), c.barQ - c.fillFrom(0), listOf(43, 47), 0.75f)
            PartRole.CHORD -> (0 until bars - 1).flatMap { hit(it * c.barQ, c.barQ * 0.95, v, 0.55f, 0.03) } + spec.main(c0, 0).at(last)
            PartRole.PAD -> hit(0.0, bars * c.barQ, v, 0.55f)
            PartRole.PHRASE -> if (!spec.lead) emptyList() else fit(spec, c, {
                val s = spec.scale
                if (bars == 1) spread(0.0, c.barQ, (0..4).map { deg(s, it) }, 0.65f)
                else {
                    // a call on the dominant, answered lower, then a run up into the main
                    val call = listOf(N(0.0, c.barQ / 2, deg(s, 4), 0.7f), N(c.barQ / 2, c.barQ / 4, deg(s, 5), 0.65f), N(c.barQ * 3 / 4, c.barQ / 4, deg(s, 4), 0.65f))
                    val answer = listOf(N(0.0, c.barQ * 0.9, deg(s, 2), 0.62f))
                    (0 until bars - 1).flatMap { b -> (if (b % 2 == 0) call else answer).at(b * c.barQ) } +
                        spread(last, c.barQ, listOf(2, 3, 4, 5, 6).map { deg(s, it) } + deg(s, 4), 0.68f)
                }
            }())
            PartRole.DRUMS -> spec.main(c0, 0).at(last)
        }
    }

    fun breakBar(spec: PartSpec, c: Ctx): List<N> {
        val v = spec.voicing
        val lastBeat = c.beats.last()
        return when (spec.part.role) {
            PartRole.BASS -> listOf(N(0.0, 0.4, 36, 0.9f), N(lastBeat + (c.barQ - lastBeat) / 2, (c.barQ - lastBeat) / 2 * 0.9, 47, 0.7f))
            PartRole.CHORD -> hit(0.0, 0.4, v, 0.9f)
            PartRole.PAD -> hit(0.0, 0.6, v, 0.8f)
            PartRole.PHRASE -> if (!spec.lead) emptyList() else fit(spec, c, spread(lastBeat, c.barQ - lastBeat, listOf(deg(spec.scale, 5), deg(spec.scale, 6)), 0.7f))
            PartRole.DRUMS -> spec.main(c, 0).take(1).map { it.copy(q = 0.0) }
        }
    }

    fun ending(spec: PartSpec, c: Ctx): List<N> {
        val v = spec.voicing
        val end = c.bars * c.barQ
        val last = (c.bars - 1) * c.barQ
        // a dance band stops on one short unison stroke; the others hold the final chord
        val hold = if (c.endKind == EndingKind.STOP) c.beatQ * 0.7 else c.barQ * 0.98
        val pre: List<N> = if (c.bars < 2) emptyList() else {
            val c1 = c.with(energy = 1)
            when (spec.part.role) {
                PartRole.BASS -> {
                    val half = c.beats.getOrElse(c.beats.size / 2) { c.barQ / 2 }
                    listOf(N(0.0, half * 0.95, 36, 0.8f), N(half, (c.fillFrom(0) - half).coerceAtLeast(0.25) * 0.95, 43, 0.75f)) +
                        spread(c.fillFrom(0), c.barQ - c.fillFrom(0), listOf(45, 47), 0.75f)
                }
                PartRole.CHORD -> cut(spec.main(c1, 0), c.barQ)
                PartRole.PAD -> hit(0.0, c.barQ, v, 0.6f)
                PartRole.PHRASE -> if (!spec.lead) emptyList() else fit(spec, c, {
                    val b = c.beats
                    listOf(4, 3, 2, 1).mapIndexed { i, d -> val q = b.getOrElse(i) { c.barQ * i / 4 }; N(q, (b.getOrElse(i + 1) { c.barQ } - q) * 0.95, deg(spec.scale, d, true), 0.7f) } +
                        N(last, hold, deg(spec.scale, 0), 0.8f)
                }())
                PartRole.DRUMS -> cut(spec.main(c1, 0), c.barQ)
            }
        }
        val fin: List<N> = when (spec.part.role) {
            PartRole.BASS -> listOf(N(last, hold, 36, 0.9f))
            PartRole.CHORD, PartRole.PAD -> hit(last, hold, v, 0.85f, if (spec.part.role == PartRole.CHORD) 0.02 else 0.0)
            // the lead lands on the tonic (with its run in [pre]); other phrase parts hold the fifth under it
            PartRole.PHRASE -> if (c.bars >= 2 && spec.lead) emptyList()
                else fit(spec, c, listOf(N(last, hold, deg(spec.scale, if (spec.lead) 0 else 4), if (spec.lead) 0.8f else 0.6f)))
            PartRole.DRUMS -> spec.main(c, 0).take(1).map { N(last, 0.5, it.note, 0.9f) }
        }
        return (pre + fin).filter { it.q < end }
    }
}

// ---------------------------------------------------------------- assembling a style

internal class StyleMeta(
    val id: String, val nameEn: String, val nameHe: String, val group: StyleGroup,
    val tempo: Int, val tempoMin: Int, val tempoMax: Int, val num: Int, val den: Int,
    val scale: ScaleType? = null, val chordFollow: Boolean = true, val rubato: Boolean = false,
    val descEn: String = "", val descHe: String = "", val tags: List<String> = emptyList(),
    /** quarter-note swing of written band eighths (0 straight, 1 full triplet) */
    val swing: Float = 0f,
    /** human feel in percent (see [BandStyle.feel]) */
    val feel: Int = 100,
)

internal object Assembler {
    private data class Sec(val kind: SectionKind, val index: Int, val bars: Int, val alt: Int = 0)

    fun build(meta: StyleMeta, drums: RhythmDrums?, parts: List<PartSpec>, mainBars: Int = 2, introBars: Int = 2, alternates: Int = Vary.ALTERNATES): BandStyle {
        val barTicks = Q * 4 * meta.num / meta.den
        drums?.let { require(it.rhythm.barTicks.toInt() == barTicks) { "${meta.id}: meter differs from ${it.rhythm.id}" } }
        val r = drums?.rhythm
        val cycleBars = drums?.mains?.maxOf { r!!.bars(it) } ?: 1
        val mBars = lcm(mainBars, cycleBars)
        val iBars = max(introBars, drums?.let { r!!.bars(it.intro) } ?: 1)
        val secs = listOf(Sec(SectionKind.INTRO, 0, 1), Sec(SectionKind.INTRO, 1, iBars)) +
            (0..3).flatMap { v -> (0 until alternates).map { Sec(SectionKind.MAIN, v, mBars, it) } } + (0..3).map { Sec(SectionKind.FILL, it, 1) } +
            listOf(Sec(SectionKind.BREAK, 0, 1), Sec(SectionKind.ENDING, 0, 1), Sec(SectionKind.ENDING, 1, 2))
        val styleParts = ArrayList<StylePart>()
        if (drums != null) styleParts += StylePart(PartRole.DRUMS, drums.preset, 0, 127, drums.volumeDb, 0f, drums.nameEn, drums.nameHe)
        styleParts += parts.map { it.part }
        require(styleParts.size <= ArrangerApi.MAX_PARTS) { "${meta.id}: too many parts" }
        parts.forEach { it.lead = true }
        parts.filter { it.part.role == PartRole.PHRASE }.drop(1).forEach { it.lead = false }
        val endKind = endingKind(meta)
        val sections = secs.map { s ->
            val ticks = s.bars * barTicks
            val grooveIdx = if (s.kind == SectionKind.MAIN || s.kind == SectionKind.FILL) s.index else if (s.kind == SectionKind.ENDING) 1 else 0
            val (lows, backs) = if (drums != null) strokes(r!!, drums.mains[grooveIdx]) else defaultStrokes(meta)
            val energy = when (s.kind) { SectionKind.MAIN, SectionKind.FILL -> s.index; SectionKind.INTRO -> 0; SectionKind.BREAK -> 1; SectionKind.ENDING -> 1 }
            val c = Ctx(s.kind, s.index, energy, s.bars, meta.num, meta.den, lows, backs, s.alt, endKind)
            val lists = ArrayList<List<PatternNote>>()
            if (drums != null) lists += drumNotes(drums, s, ticks)
            for (p in parts) {
                val ns: List<N> = when (s.kind) {
                    SectionKind.MAIN -> (0 until s.bars).flatMap { b -> (if (p.vary) Vary.bar(p.part.role, p.main(c, b), c, s.alt, b, s.bars) else p.main(c, b)).at(b * c.barQ) }
                    SectionKind.FILL -> (p.fill ?: { x -> Defaults.fill(p, x) })(c)
                    SectionKind.INTRO -> (p.intro ?: { x -> Defaults.intro(p, x) })(c)
                    SectionKind.BREAK -> (p.brk ?: { x -> Defaults.breakBar(p, x) })(c)
                    SectionKind.ENDING -> (p.ending ?: { x -> Defaults.ending(p, x) })(c)
                }
                lists += toPattern(ns, ticks, meta.swing)
            }
            StyleSection(s.kind, s.index, s.bars, lists)
        }
        return BandStyle(meta.id, meta.nameEn, meta.nameHe, meta.group, r?.id, meta.tempo, meta.tempoMin, meta.tempoMax,
            meta.num, meta.den, styleParts, sections, meta.scale, meta.chordFollow, meta.rubato, meta.descEn, meta.descHe, meta.tags,
            feel = if (meta.rubato) 0 else meta.feel, ending = endKind, qafla = !meta.chordFollow && meta.scale != null)
    }

    /** The idiomatic ending of a style (EndingKind): the takht's qafla, a slow song's broad ritardando, a dance band's stop. */
    fun endingKind(meta: StyleMeta): EndingKind = when {
        meta.rubato || "takht" in meta.tags || "classical" in meta.tags -> EndingKind.CLASSICAL
        meta.tempo < 92 && meta.group in setOf(StyleGroup.HASIDIC, StyleGroup.ORIENTAL, StyleGroup.POP, StyleGroup.ISRAELI, StyleGroup.JAZZ) -> EndingKind.BROAD
        meta.group in setOf(StyleGroup.HASIDIC, StyleGroup.ORIENTAL, StyleGroup.ISRAELI, StyleGroup.LATIN, StyleGroup.DANCE, StyleGroup.ROCK) -> EndingKind.STOP
        else -> EndingKind.HELD
    }

    /**
     * The roll into an ending's final stroke (round 6): the last beat (at most half a bar) before it, in
     * 32nds, crescendo, on the family's own roll sound: tek-ka on a darbuka, the jingles of a riq or a def,
     * the snare of a kit; the low strokes stay. A kit adds its crash to the final stroke.
     */
    private fun endingRoll(r: Rhythm, notes: List<PatternNote>, bar: Int, finalAt: Int): List<PatternNote> {
        val fam = Autogen.family(r)
        val have = r.parts.flatMap { it.lines.keys }.toSet()
        val rollLen = min(960, bar / 2)
        val from = finalAt - rollLen
        val sounds: List<Int> = when (fam) {
            Autogen.Family.DARBUKA -> listOf(Dn.TEK, Dn.KA)
            Autogen.Family.FRAME -> listOf(Dn.RIQ_TIK, Dn.DAF_JINGLE, Dn.FRAME_HI, Dn.BENDIR_TAK, Dn.RIQ_TAK, Dn.DAF_TAK).filter { it in have }.take(2)
                .ifEmpty { listOf(have.firstOrNull { DrumRole.of(it) == DrumRole.BACK } ?: Dn.FRAME_HI) }
            Autogen.Family.KIT, Autogen.Family.KLEZMER, Autogen.Family.ELECTRONIC -> listOf(if (Dn.SNARE in have || fam != Autogen.Family.ELECTRONIC) Dn.SNARE else Dn.CLAP)
            Autogen.Family.HAND -> have.filter { DrumRole.of(it) == DrumRole.HAND || DrumRole.of(it) == DrumRole.BACK }.take(2).ifEmpty { listOf(Dn.CONGA_OPEN) }
        }
        val keep = notes.filter { it.tick < from || it.tick >= finalAt || DrumRole.of(it.note) == DrumRole.LOW }
        val step = 120
        val n = rollLen / step
        val roll = (0 until n).map { k -> PatternNote(from + k * step, step - 10, sounds[k % sounds.size], 0.38f + 0.57f * k / max(1, n - 1)) }
        val crash = if (fam == Autogen.Family.KIT || fam == Autogen.Family.KLEZMER || fam == Autogen.Family.ELECTRONIC)
            notes.none { it.tick == finalAt && (it.note == Dn.CRASH || it.note == Dn.CRASH2) }.let { if (it) listOf(PatternNote(finalAt, 960, Dn.CRASH, 0.9f)) else emptyList() }
        else emptyList()
        return keep + roll + crash
    }

    private fun lcm(a: Int, b: Int): Int { var x = a; var y = b; while (y != 0) { val t = x % y; x = y; y = t }; return a / x * b }

    private fun drumNotes(d: RhythmDrums, s: Sec, ticks: Int): List<PatternNote> {
        val r = d.rhythm
        val bar = r.barTicks.toInt()
        return when (s.kind) {
            // the crash marks the start of a section: none in the sparse Main A, only on the first bar of the others
            SectionKind.MAIN -> DrumKit.notes(r, Vary.drumBars(r, d.mains[s.index], s.bars, s.alt, s.index), ticks).filter { n ->
                n.note != Dn.CRASH && n.note != Dn.CRASH2 || (s.index > 0 && n.tick < bar)
            }
            SectionKind.FILL -> DrumKit.notes(r, d.fills[s.index], ticks)
            SectionKind.BREAK -> DrumKit.notes(r, DrumKit.breakBar(r, d.mains[0]), ticks)
            SectionKind.INTRO -> {
                val introBars = r.bars(d.intro)
                if (s.bars <= introBars) DrumKit.notes(r, d.intro, ticks, introBars - s.bars)
                else {
                    val lead = (s.bars - introBars) * bar
                    DrumKit.notes(r, d.mains[0], lead).map { it.copy(velocity = it.velocity * 0.8f) } +
                        DrumKit.notes(r, d.intro, introBars * bar).map { it.copy(tick = it.tick + lead) }
                }
            }
            SectionKind.ENDING -> {
                val hit = DrumKit.notes(r, d.ending, bar).filter { it.tick < bar / 2 }
                if (s.bars == 1) hit
                else endingRoll(r, DrumKit.notes(r, DrumKit.fill(r, d.mains[1], 0), bar) + hit.map { it.copy(tick = it.tick + (s.bars - 1) * bar) }, bar, (s.bars - 1) * bar)
            }
        }.sortedWith(compareBy({ it.tick }, { it.note }))
    }

    /** Low and back strokes of the first bar of a drum part, in quarters. */
    fun strokes(r: Rhythm, p: RhythmPart): Pair<List<Double>, List<Double>> {
        val bar = r.barTicks
        val notes = r.notes(p).filter { it.start < bar && it.velocity >= 0.5f }
        fun of(role: DrumRole) = notes.filter { DrumRole.of(it.pitch) == role }.map { it.start.toDouble() / Q }.distinct().sorted()
        val lows = of(DrumRole.LOW).ifEmpty { listOf(0.0) }
        return lows to of(DrumRole.BACK).filter { it !in lows }
    }

    private fun defaultStrokes(m: StyleMeta): Pair<List<Double>, List<Double>> {
        val barQ = 4.0 * m.num / m.den
        val beat = if (m.den == 8 && m.num % 3 == 0) 1.5 else 4.0 / m.den
        val beats = (0 until (barQ / beat).roundToInt()).map { it * beat }
        return beats.filterIndexed { i, _ -> i % 2 == 0 } to beats.filterIndexed { i, _ -> i % 2 == 1 }
    }

    private fun toPattern(ns: List<N>, ticks: Int, swing: Float): List<PatternNote> = ns.mapNotNull { n ->
        var q = n.q
        if (swing > 0f) { val f = q - kotlin.math.floor(q); if (kotlin.math.abs(f - 0.5) < 1e-6) q += swing / 6.0 }
        val t = (q * Q).roundToInt()
        if (t < 0 || t >= ticks) null
        else PatternNote(t, ((n.len * Q).roundToInt()).coerceIn(1, ticks - t), n.note, n.v.coerceIn(0.05f, 1f))
    }.sortedWith(compareBy({ it.tick }, { it.note }))
}
