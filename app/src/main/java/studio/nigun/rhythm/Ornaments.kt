package studio.nigun.rhythm

/**
 * The ornament layers a darbuka (riq, sagat, tabl) player adds over a skeleton, derived from the
 * skeleton itself so that they are exactly specified and testable:
 *
 * - **ka** — a soft ka on every free eighth ("walking" the rhythm).
 * - **tekka** — tek-ka sixteenths: a soft tek on the off-sixteenth of every second eighth, a ghost ka on the others.
 * - **roll** — a darbuka roll on the last eighth of the cycle, into the one.
 * - **riq** — riq jingle shakes: eighths accented, sixteenths ghosted (a separate instrument: always added).
 * - **sagat** — finger cymbals: closed on the beats, softer on the off-eighths.
 * - **claps** — the wedding hand-claps on the backbeats ("yalla" claps of a Levantine dabke line).
 *
 * The darbuka strokes are added only on steps the skeleton leaves free (see [OrnamentLayer.overlay]).
 */
object Ornaments {
    /** grid steps per eighth note */
    fun stepsPerEighth(stepsPerBar: Int, num: Int, den: Int) = maxOf(1, stepsPerBar * den / (num * 8))
    /** grid steps per counted beat (quarter in x/4, eighth in x/8) */
    fun stepsPerBeat(stepsPerBar: Int, num: Int) = maxOf(1, stepsPerBar / num)

    private fun line(len: Int, f: (Int) -> Char) = String(CharArray(len) { f(it) })

    fun ka(on: String) = { a: RhythmPart, spb: Int, num: Int, den: Int ->
        val e = stepsPerEighth(spb, num, den)
        OrnamentLayer("ka", "Ka fills", "מילוי קה", mapOf(Dn.KA to line(a.steps) { if (it % e == 0) 'o' else '-' }), on.set())
    }

    fun tekka(on: String) = { a: RhythmPart, spb: Int, num: Int, den: Int ->
        val e = stepsPerEighth(spb, num, den)
        val half = e / 2
        val tek = line(a.steps) { i -> if (e >= 2 && i % e == half && (i / e) % 2 == 1) 'o' else '-' }
        val ka = line(a.steps) { i -> if (e >= 2 && i % e == half && (i / e) % 2 == 0) '.' else '-' }
        OrnamentLayer("tekka", "Tek-ka 16ths", "טק-קה בשש-עשריות", mapOf(Dn.TEK to tek, Dn.KA to ka), on.set())
    }

    fun roll(on: String) = { a: RhythmPart, spb: Int, num: Int, den: Int ->
        val e = stepsPerEighth(spb, num, den)
        OrnamentLayer("roll", "Rolls", "גלגולים", mapOf(Dn.DARBUKA_ROLL to line(a.steps) { if (it == a.steps - e) 'x' else '-' }), on.set())
    }

    fun riq(on: String) = { a: RhythmPart, spb: Int, num: Int, den: Int ->
        val e = stepsPerEighth(spb, num, den)
        OrnamentLayer("riq", "Riq shakes", "ניעור ריק", mapOf(Dn.RIQ to line(a.steps) { i -> when { i % e == 0 -> 'o'; e >= 2 && i % e == e / 2 -> '.'; else -> '-' } }), on.set())
    }

    fun sagat(on: String) = { a: RhythmPart, spb: Int, num: Int, den: Int ->
        val b = stepsPerBeat(spb, num)
        val e = stepsPerEighth(spb, num, den)
        OrnamentLayer("sagat", "Sagat", "צאגאת", mapOf(Dn.SAGAT_CLOSED to line(a.steps) { i -> when { i % b == 0 -> 'x'; i % e == 0 -> 'o'; else -> '-' } }), on.set())
    }

    fun claps(on: String) = { a: RhythmPart, spb: Int, num: Int, den: Int ->
        val b = stepsPerBeat(spb, num)
        OrnamentLayer("claps", "Hand claps", "מחיאות כפיים", mapOf(Dn.CLAP to line(a.steps) { i -> if (i % b == 0 && (i / b) % 2 == 1) 'x' else '-' }), on.set())
    }

    private fun String.set() = map { it.toString() }.toSet()
}

/**
 * The usual darbuka layers: ka fills on A-D (a step softer on A), tek-ka sixteenths on C-D, a roll on D,
 * riq shakes on B-D. (Round 5: A had none, and the bare skeleton is what Start plays.)
 */
fun RhythmBuilder.darbukaLayers(ka: String = "ABCD", tekka: String = "CD", roll: String = "D", riq: String = "BCD", sagat: String = "") {
    layer(Ornaments.ka(ka)); layer(Ornaments.tekka(tekka)); layer(Ornaments.roll(roll)); layer(Ornaments.riq(riq)); layer(Ornaments.sagat(sagat))
}
