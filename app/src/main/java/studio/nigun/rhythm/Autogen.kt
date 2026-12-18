package studio.nigun.rhythm

import studio.nigun.rhythm.Dn.CLAP
import studio.nigun.rhythm.Dn.CRASH
import studio.nigun.rhythm.Dn.DARBUKA_ROLL
import studio.nigun.rhythm.Dn.DOUM
import studio.nigun.rhythm.Dn.HAT
import studio.nigun.rhythm.Dn.KA
import studio.nigun.rhythm.Dn.KICK
import studio.nigun.rhythm.Dn.OPEN_HAT
import studio.nigun.rhythm.Dn.POYK
import studio.nigun.rhythm.Dn.POYK_CYMBAL
import studio.nigun.rhythm.Dn.RIM
import studio.nigun.rhythm.Dn.SLAP
import studio.nigun.rhythm.Dn.SNARE
import studio.nigun.rhythm.Dn.TEK
import studio.nigun.rhythm.Dn.TOM_FLOOR
import studio.nigun.rhythm.Dn.TOM_HIGH
import studio.nigun.rhythm.Dn.TOM_LOW
import studio.nigun.rhythm.Dn.TOM_MID

/**
 * Completes a rhythm with the parts its author did not write by hand: an ornamented B variation,
 * a fill, an intro and an ending. What is generated depends on the instrument family the rhythm
 * is played on, so a Maqsum gets tek-ka rolls and a slap, a rock beat a tom run and a crash, a
 * freylekhs a snare roll into the poyk.
 */
object Autogen {
    enum class Family { DARBUKA, FRAME, KIT, KLEZMER, ELECTRONIC, HAND }

    fun family(r: Rhythm): Family {
        val notes = r.parts.flatMap { it.lines.keys }.toSet()
        return when {
            notes.any { it in 84..87 || it == 107 || it == 108 } && KICK !in notes -> Family.DARBUKA
            notes.any { it in 96..104 || it == 89 || it == 90 } && KICK !in notes && SNARE !in notes -> Family.FRAME
            POYK in notes || r.style == Style.KLEZMER -> Family.KLEZMER
            r.style == Style.ELECTRONIC || r.kit == "drums.909" || r.kit == "drums.808" -> Family.ELECTRONIC
            KICK in notes || SNARE in notes || HAT in notes || Dn.RIDE in notes || Dn.PEDAL in notes || OPEN_HAT in notes -> Family.KIT
            else -> Family.HAND
        }
    }

    private class Grid(val steps: Int) {
        val m = LinkedHashMap<Int, CharArray>()
        fun row(n: Int) = m.getOrPut(n) { CharArray(steps) { '-' } }
        fun has(n: Int, i: Int) = m[n]?.get(i)?.let { it != '-' } == true
        fun any(i: Int, notes: Collection<Int>) = notes.any { has(it, i) }
        fun set(n: Int, i: Int, c: Char) { if (i in 0 until steps) row(n)[i] = c }
        fun clear(i: Int, keep: (Int) -> Boolean = { false }) { m.forEach { (n, a) -> if (!keep(n)) a[i] = '-' } }
        fun toLines(): Map<Int, String> = m.filterValues { a -> a.any { it != '-' } }.mapValues { String(it.value) }
        companion object {
            fun of(p: RhythmPart) = Grid(p.steps).also { g -> p.lines.forEach { (n, s) -> g.m[n] = s.toCharArray() } }
        }
    }

    private val drumStrokes = setOf(DOUM, TEK, KA, SLAP)
    private fun ramp(k: Int, n: Int): Char = when ((k * 4) / maxOf(1, n)) { 0 -> '.'; 1 -> 'o'; 2 -> 'x'; else -> 'X' }

    /** Steps where the beats fall (dotted quarters in compound meters, the written groups in additive ones). */
    fun beatSteps(r: Rhythm, steps: Int): List<Int> {
        val perBar = r.stepsPerBar
        val beats = when {
            r.den == 8 && r.num % 3 == 0 -> r.num / 3
            r.den >= 8 -> -1
            else -> r.num
        }
        if (beats <= 0) {
            // additive meter: the beats are where the skeleton strokes fall
            val g = Grid.of(r.main)
            val low = (0 until r.main.steps).filter { i -> g.m.keys.any { DrumRole.of(it) != DrumRole.TIME && g.has(it, i) } }
            val firstBar = low.filter { it < perBar }.ifEmpty { listOf(0) }
            return (0 until steps / perBar).flatMap { b -> firstBar.map { it + b * perBar } }
        }
        val per = perBar / beats
        return (0 until steps step maxOf(1, per)).toList()
    }

    fun complete(r: Rhythm): Rhythm {
        val parts = r.parts.toMutableList()
        val fam = family(r)
        if (r.mains.size == 1) {
            val b = ornament(r, r.main, fam)
            if (b.lines != r.main.lines) parts.add(1, b)
        }
        if (r.parts(PartKind.FILL).isEmpty()) parts += fill(r, r.main, fam)
        if (r.parts(PartKind.INTRO).isEmpty()) parts += intro(r, fam)
        if (r.parts(PartKind.ENDING).isEmpty()) parts += ending(r, fam)
        return r.copy(parts = parts)
    }

    /** B variation: the main groove with the ornaments a player adds on the repeat. */
    fun ornament(r: Rhythm, p: RhythmPart, fam: Family): RhythmPart {
        val g = Grid.of(p)
        val n = p.steps
        val perBeat = maxOf(1, r.stepsPerBar / maxOf(1, if (r.den == 8 && r.num % 3 == 0) r.num / 3 else r.num))
        when (fam) {
            Family.DARBUKA -> {
                // "walking" version: ka on the free eighths, a soft ka before a tek
                for (i in 0 until n) if (!g.any(i, drumStrokes)) {
                    val eighth = if (r.den == 4) i % 2 == 0 else true
                    if (eighth) g.set(KA, i, 'o')
                    else if (i + 1 < n && g.has(TEK, i + 1)) g.set(KA, i, '.')
                }
            }
            Family.FRAME -> {
                val low = g.m.keys.firstOrNull { DrumRole.of(it) == DrumRole.LOW } ?: Dn.FRAME_LO
                val high = g.m.keys.firstOrNull { DrumRole.of(it) == DrumRole.BACK } ?: Dn.FRAME_HI
                for (i in 0 until n) if (!g.has(low, i) && !g.has(high, i) && i % 2 == 1) g.set(high, i, '.')
                g.set(low, n - perBeat / 2 - 1, 'o')
            }
            Family.KIT, Family.ELECTRONIC, Family.HAND -> {
                val snare = listOf(SNARE, CLAP, RIM, Dn.CAJON_SLAP, Dn.CONGA_OPEN).firstOrNull { it in g.m } ?: SNARE
                val backs = (0 until n).filter { g.has(snare, it) && g.row(snare)[it] in "Xx" }
                for (s in backs) {
                    val gh = s - 1
                    if (gh >= 0 && !g.has(snare, gh) && (fam != Family.ELECTRONIC)) g.set(snare, gh, '.')
                }
                // a late kick and an open hat to lift into the next cycle
                val lastOff = n - maxOf(1, perBeat / 2)
                if (fam != Family.HAND && !g.has(KICK, lastOff) && KICK in g.m) g.set(KICK, lastOff, 'o')
                if (HAT in g.m && g.has(HAT, lastOff)) { g.row(HAT)[lastOff] = '-'; g.set(OPEN_HAT, lastOff, 'x') }
                if (backs.isEmpty() && KICK in g.m) g.set(KICK, n / 2 + perBeat / 2, 'o')
            }
            Family.KLEZMER -> {
                val sn = if (SNARE in g.m) SNARE else TEK
                for (i in 0 until n) if (i % 2 == 1 && !g.has(sn, i) && i + 1 < n && g.has(sn, i + 1)) g.set(sn, i, '.')
                g.set(POYK_CYMBAL, n - perBeat, 'o')
            }
        }
        return RhythmPart(PartKind.MAIN, "B", g.toLines(), generated = true)
    }

    /** The groove, with its last beat (half bar on long cycles) turned into a fill. */
    fun fill(r: Rhythm, p: RhythmPart, fam: Family): RhythmPart {
        val g = Grid.of(p)
        val n = p.steps
        val region = when {
            n > r.stepsPerBar -> r.stepsPerBar / 2
            n >= 12 -> n / 4 * (if (n >= 24) 2 else 1)
            else -> n / 2
        }.coerceAtLeast(2)
        val from = n - region
        val seed = r.id.hashCode().let { if (it < 0) -it else it }
        val lowNote = g.m.keys.firstOrNull { DrumRole.of(it) == DrumRole.LOW }
        for (i in from until n) g.clear(i) { it == lowNote && i == from }
        when (fam) {
            Family.DARBUKA -> {
                g.set(DARBUKA_ROLL, from, 'o')
                for (k in 0 until region - 1) g.set(if (k % 2 == 0) TEK else KA, from + k, ramp(k, region))
                g.set(SLAP, n - 1, 'X')
            }
            Family.FRAME -> {
                val low = lowNote ?: Dn.FRAME_LO
                val high = g.m.keys.firstOrNull { DrumRole.of(it) == DrumRole.BACK } ?: Dn.FRAME_HI
                for (k in 0 until region) g.set(if (k % 3 == 2) low else high, from + k, ramp(k, region))
            }
            Family.KLEZMER -> {
                for (k in 0 until region - 1) g.set(SNARE, from + k, ramp(k, region))
                g.set(POYK, n - 1, 'X'); g.set(POYK_CYMBAL, n - 1, 'x')
            }
            Family.ELECTRONIC -> {
                val v = if (CLAP in g.m) CLAP else SNARE
                for (k in 0 until region) g.set(v, from + k, ramp(k, region))
                g.set(KICK, from, 'x')
            }
            Family.HAND -> {
                val voices = g.m.keys.filter { DrumRole.of(it) != DrumRole.TIME }.ifEmpty { listOf(Dn.CONGA_OPEN) }
                for (k in 0 until region) g.set(voices[k % voices.size], from + k, ramp(k, region))
            }
            Family.KIT -> when (seed % 4) {
                0 -> { for (k in 0 until region) g.set(SNARE, from + k, ramp(k, region)); g.set(KICK, from, 'x') }
                1 -> {
                    val toms = listOf(TOM_HIGH, TOM_MID, TOM_LOW, TOM_FLOOR)
                    for (k in 0 until region) g.set(toms[(k * toms.size) / region], from + k, ramp(k + region / 2, region + region / 2))
                }
                2 -> for (k in 0 until region) g.set(if (k % 2 == 0) SNARE else listOf(TOM_HIGH, TOM_MID, TOM_LOW, TOM_FLOOR)[(k / 2) % 4], from + k, ramp(k, region))
                else -> {
                    for (k in 0 until region step 2) { g.set(SNARE, from + k, 'X'); g.set(TOM_FLOOR, from + k, 'x') }
                    g.set(KICK, from, 'x'); g.set(KICK, n - 1, 'x')
                }
            }
        }
        return RhythmPart(PartKind.FILL, "1", g.toLines(), generated = true)
    }

    /** One cycle (two for very short ones) that counts the band in. */
    fun intro(r: Rhythm, fam: Family): RhythmPart {
        val cycle = r.main.steps
        val n = if (r.cycleTicks() < studio.nigun.model.PPQ * 3L) cycle * 2 else cycle
        val g = Grid(n)
        val beats = beatSteps(r, n).filter { it < n }
        val lastBeat = beats.lastOrNull() ?: 0
        when (fam) {
            Family.DARBUKA, Family.FRAME -> {
                val (lo, hi) = if (fam == Family.DARBUKA) DOUM to TEK else Dn.FRAME_LO to Dn.FRAME_HI
                beats.forEachIndexed { k, s -> if (s < lastBeat) g.set(if (k == 0) lo else hi, s, if (k == 0) 'X' else 'x') }
                for (i in lastBeat until n) g.set(if ((i - lastBeat) % 2 == 0) hi else if (fam == Family.DARBUKA) KA else hi, i, ramp(i - lastBeat, n - lastBeat))
                if (fam == Family.DARBUKA) g.set(DARBUKA_ROLL, lastBeat, 'o')
            }
            Family.KLEZMER -> {
                g.set(POYK, 0, 'X'); g.set(POYK_CYMBAL, 0, 'x')
                for (i in beats.getOrElse(1) { n / 2 } until n) g.set(SNARE, i, ramp(i, n))
            }
            Family.ELECTRONIC -> {
                beats.forEach { g.set(KICK, it, 'x') }
                for (i in 0 until n) if (i % 2 == 1) g.set(HAT, i, ramp(i, n))
                for (i in lastBeat until n) g.set(SNARE, i, ramp(i - lastBeat, n - lastBeat))
            }
            Family.KIT, Family.HAND -> {
                val click = if (fam == Family.KIT) RIM else Dn.CLAVES
                beats.forEach { if (it < lastBeat) g.set(click, it, 'x') }
                g.set(click, lastBeat, 'x')
                if (fam == Family.KIT) for (i in lastBeat + 1 until n) if ((i - lastBeat) % 2 == 0 || n - i <= 2) g.set(SNARE, i, ramp(i - lastBeat, n - lastBeat))
            }
        }
        return RhythmPart(PartKind.INTRO, "1", g.toLines(), generated = true)
    }

    /** A final hit on the downbeat. */
    fun ending(r: Rhythm, fam: Family): RhythmPart {
        val n = r.main.steps
        val g = Grid(n)
        when (fam) {
            Family.DARBUKA -> { g.set(DOUM, 0, 'X'); g.set(SLAP, 0, 'X') }
            Family.FRAME -> { g.set(Dn.FRAME_LO, 0, 'X'); g.set(Dn.FRAME_HI, 0, 'x') }
            Family.KLEZMER -> { g.set(POYK, 0, 'X'); g.set(POYK_CYMBAL, 0, 'X'); g.set(SNARE, 0, 'x') }
            Family.HAND -> { Grid.of(r.main).m.keys.filter { DrumRole.of(it) != DrumRole.TIME }.take(2).forEach { g.set(it, 0, 'X') } }
            else -> { g.set(KICK, 0, 'X'); g.set(CRASH, 0, 'X'); if (fam == Family.KIT) g.set(SNARE, 0, 'x') }
        }
        if (g.toLines().isEmpty()) r.main.lines.keys.firstOrNull()?.let { g.set(it, 0, 'X') }
        return RhythmPart(PartKind.ENDING, "1", g.toLines(), generated = true)
    }
}
