package studio.nigun.model

import kotlin.math.abs

/*
 * Quarter tones in the hands (round 5). The engine tunes per pitch class (Project.tuning(): 12 offsets in
 * cents from equal temperament), so a quarter tone is a pitch class retuned by about 50 cents, exactly what
 * the quarter-tone buttons of an oriental arranger keyboard do. Everything here goes through the same
 * project fields the maqam tuning already uses (maqamOffsets for a maqam, scaleOffsets for any other scale,
 * customCents when the player has a hand-made table), so recording, MIDI export (pitch bends) and quantize
 * keep the quarter tones (QuarterToneChainTest).
 */
object QuarterTones {
    /** half-flat / natural / half-sharp, as one quarter-tone button shows it */
    const val HALF_FLAT = -1
    const val NATURAL = 0
    const val HALF_SHARP = 1

    /** a pitch class within this many cents of a target counts as already there (schools differ by up to ~15 c) */
    const val NEAR = 20f

    /** English names, with the flats an oriental keyboardist reads (E♭, B♭), not A♯. */
    val NAMES_EN = arrayOf("C", "C♯", "D", "E♭", "E", "F", "F♯", "G", "A♭", "A", "B♭", "B")
    /** Hebrew solfège names (as Israeli players say them). */
    val NAMES_HE = arrayOf("דו", "דו♯", "רה", "מי♭", "מי", "פה", "פה♯", "סול", "לה♭", "לה", "סי♭", "סי")

    fun isNatural(pc: Int) = Math.floorMod(pc, 12) in intArrayOf(0, 2, 4, 5, 7, 9, 11)

    /**
     * A neutral (quarter-tone) degree: 30..75 c from equal temperament. The smallest neutral in the tables is
     * Sikah's E at -32.7 c (Levantine); Hijaz's raised flats (+25..+27 c, MaqamWorld's "tuned up") are
     * inflections of a flat, not quarter tones, and stay unmarked.
     */
    fun isQuarter(cents: Float) = abs(cents) in 30f..75f

    /** The button state of a pitch class tuned [cents] from equal temperament. */
    fun stateOf(cents: Float): Int = when {
        cents <= -30f -> HALF_FLAT
        cents >= 30f -> HALF_SHARP
        else -> NATURAL
    }

    /** One tap on a button: natural -> half-flat -> half-sharp -> natural. */
    fun next(state: Int): Int = when (state) { NATURAL -> HALF_FLAT; HALF_FLAT -> HALF_SHARP; else -> NATURAL }

    /** "½♭" / "½♯" / "" (half-flat and half-sharp: a quarter tone down / up). */
    fun mark(state: Int): String = when (state) { HALF_FLAT -> "½♭"; HALF_SHARP -> "½♯"; else -> "" }

    /** The sign for a tuning offset: "½♭" from -30 to -75 c, "½♯" from +30 to +75 c, else "". */
    fun markFor(cents: Float): String = if (isQuarter(cents)) mark(stateOf(cents)) else ""

    /** Name of a pitch class with its quarter-tone sign: "E½♭" / "מי½♭". */
    fun name(pc: Int, cents: Float, hebrew: Boolean): String {
        val k = Math.floorMod(pc, 12)
        // a natural lowered a quarter tone is "E half-flat"; a flat raised one is still read from the natural above
        // (E♭ + 50 c = E½♭), and a sharp lowered one from the natural below (F♯ - 50 c = F½♯)
        val st = stateOf(cents)
        if (isQuarter(cents) && !isNatural(k)) {
            if (st == HALF_SHARP) return name(k + 1, cents - 100f, hebrew)
            if (st == HALF_FLAT) return name(k - 1, cents + 100f, hebrew)
        }
        return (if (hebrew) NAMES_HE else NAMES_EN)[k] + markFor(cents)
    }

    /** Name with the octave (English) for key labels: "E5½♭"; Hebrew has no octave number. */
    fun noteLabel(note: Int, cents: Float, hebrew: Boolean): String {
        val n = name(note, cents, hebrew)
        return if (hebrew) n else {
            // put the octave after the letter: "E♭5", "E5½♭"
            val letterEnd = if (n.length > 1 && (n[1] == '♯' || n[1] == '♭')) 2 else 1
            val oct = Math.floorDiv(note + (if (isQuarter(cents) && !isNatural(note)) (if (cents > 0) 1 else -1) else 0), 12) - 1
            n.substring(0, letterEnd) + oct + n.substring(letterEnd)
        }
    }
}

/** The quarter-tone state of each pitch class C..B as the project plays now (the buttons show this). */
fun Project.quarterToneStates(): IntArray { val t = tuning(); return IntArray(12) { QuarterTones.stateOf(t[it]) } }

/**
 * Sets pitch class [pc] to [cents] from equal temperament, through the field that owns the tuning now: the
 * hand-made table if there is one, else the maqam's offsets (kept per maqam), else the scale's offsets.
 */
fun Project.withPitchClassAbsolute(pc: Int, cents: Float): Project {
    val k = Math.floorMod(pc, 12)
    val c = cents.coerceIn(-150f, 150f)
    customCents?.takeIf { it.size == 12 }?.let { cc -> return copy(customCents = cc.toMutableList().also { it[k] = c }) }
    maqam?.let { return withMaqamOffset(k - keyRoot, c - baseTuning()[k]) }
    val cur = (scaleOffsets[scale.name]?.takeIf { it.size == 12 } ?: List(12) { 0f }).toMutableList()
    cur[Math.floorMod(k - keyRoot, 12)] = c - baseTuning()[k]
    val next = if (cur.all { abs(it) < 0.01f }) scaleOffsets - scale.name else scaleOffsets + (scale.name to cur.toList())
    return copy(scaleOffsets = next)
}

/**
 * The cents a pitch class takes for button state [state]: the scale's own value when that is already this
 * state (Rast's E is -45.4 c in the Levantine school, not -50), else exactly -50 / 0 / +50.
 */
fun Project.quarterToneCents(pc: Int, state: Int): Float {
    val base = baseTuning()[Math.floorMod(pc, 12)]
    return if (QuarterTones.stateOf(base) == state && abs(base) < 75f) base else state * 50f
}

/** A quarter-tone button: pitch class [pc] half-flat / natural / half-sharp. */
fun Project.withQuarterTone(pc: Int, state: Int): Project = withPitchClassAbsolute(pc, quarterToneCents(pc, state))

/** Back to the scale's (or maqam's) own pattern: the player's offsets for it and any hand-made table go. */
fun Project.withoutQuarterTones(): Project {
    val m = maqam
    return copy(customCents = null, maqamOffsets = if (m != null) maqamOffsets - m.id else maqamOffsets,
        scaleOffsets = if (m == null) scaleOffsets - scale.name else scaleOffsets)
}

/** The player's changes to the scale's own tuning, 12 offsets by semitone above the key, or null when none (scenes keep this). */
fun Project.quarterToneOffsets(): List<Float>? {
    val t = tuning(); val b = baseTuning()
    val o = List(12) { k -> t[Math.floorMod(keyRoot + k, 12)] - b[Math.floorMod(keyRoot + k, 12)] }
    return o.takeIf { l -> l.any { abs(it) >= 0.01f } }
}

/** Applies offsets saved by [quarterToneOffsets] (null = leave the project as it is). */
fun Project.withQuarterToneOffsets(offsets: List<Float>?): Project {
    if (offsets == null || offsets.size != 12) return this
    val o = offsets.map { it.coerceIn(-150f, 150f) }
    val none = o.all { abs(it) < 0.01f }
    val m = maqam
    return if (m != null) copy(customCents = null, maqamOffsets = if (none) maqamOffsets - m.id else maqamOffsets + (m.id to o))
    else copy(customCents = null, scaleOffsets = if (none) scaleOffsets - scale.name else scaleOffsets + (scale.name to o))
}

/**
 * The 24-tone keyboard: quarter-tone step [q] (MIDI note x 2, +1 for the quarter tone above it) as the key
 * the engine plays and the cents its pitch class must have. [retune] is false when the project's tuning
 * already gives that pitch (within [QuarterTones.NEAR]): then nothing changes, the key just plays.
 */
data class QuarterKey(val note: Int, val cents: Float, val retune: Boolean)

fun Project.quarterKey(q: Int): QuarterKey {
    val t = tuning(); val b = baseTuning()
    fun target(pc: Int, nominal: Float): Float = b[Math.floorMod(pc, 12)].takeIf { abs(it - nominal) <= QuarterTones.NEAR } ?: nominal
    if (q % 2 == 0) {
        val n = q / 2
        val k = Math.floorMod(n, 12)
        return if (abs(t[k]) <= QuarterTones.NEAR) QuarterKey(n, t[k], false) else QuarterKey(n, target(k, 0f), true)
    }
    val lo = Math.floorDiv(q, 2); val hi = lo + 1
    val tl = t[Math.floorMod(lo, 12)]; val th = t[Math.floorMod(hi, 12)]
    if (abs(tl - 50f) <= QuarterTones.NEAR) return QuarterKey(lo, tl, false)
    if (abs(th + 50f) <= QuarterTones.NEAR) return QuarterKey(hi, th, false)
    // retune the natural (E½♭ is E lowered, F½♯ is F raised); between two naturals (E/F, B/C) the one the
    // scale does not use, else the lower
    val loNat = QuarterTones.isNatural(lo); val hiNat = QuarterTones.isNatural(hi)
    val useHi = when {
        hiNat && !loNat -> true
        loNat && !hiNat -> false
        else -> inScale(lo) && !inScale(hi)
    }
    return if (useHi) QuarterKey(hi, target(hi, -50f), true) else QuarterKey(lo, target(lo, 50f), true)
}

/** Name of quarter-tone step [q] on the 24-tone keyboard: "E½♭", "C½♯". */
fun quarterStepName(q: Int, hebrew: Boolean): String {
    val n = Math.floorDiv(q, 2)
    if (q % 2 == 0) return QuarterTones.name(n, 0f, hebrew)
    // between n and n+1: named from the natural that moves (as [quarterKey] chooses for an untouched scale)
    return if (QuarterTones.isNatural(n + 1) && !QuarterTones.isNatural(n)) QuarterTones.name(n + 1, -50f, hebrew)
    else QuarterTones.name(n, 50f, hebrew)
}

/** One key of the maqam keyboard: a note of the scale and its role. */
data class ScaleKey(val note: Int, val degree: Int, val tonic: Boolean, val ghammaz: Boolean, val descentOnly: Boolean)

/**
 * The notes of the project's scale (both forms of a maqam that descends differently, as the project's
 * descent choice allows) from [from] up to [to], with the tonic and the ghammaz marked.
 */
fun Project.scaleKeys(from: Int, to: Int): List<ScaleKey> {
    val mask = scale.mask(descent)
    val asc = scale.mask()
    val m = maqam
    val ghammaz = m?.ascending?.firstOrNull { it.ghammaz }?.semi
    val degrees = (0 until 12).filter { mask and (1 shl it) != 0 }
    return (from..to).mapNotNull { n ->
        val k = Math.floorMod(n - keyRoot, 12)
        if (mask and (1 shl k) == 0) null
        else ScaleKey(n, degrees.indexOf(k), k == 0, ghammaz != null && k == ghammaz % 12, asc and (1 shl k) == 0)
    }
}
