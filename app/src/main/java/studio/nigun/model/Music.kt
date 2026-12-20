package studio.nigun.model

import kotlinx.serialization.Serializable

const val PPQ = 960

enum class ScaleFamily { WESTERN, MAQAM, JEWISH }

/**
 * Which form of a scale to use when it descends differently than it ascends (Rast descends with
 * B-flat instead of B-half-flat, Nahawand with the Kurd upper tetrachord A-flat B-flat). Stored per
 * project. [AUTO] (the default) chooses by melodic direction: a line moving down uses the
 * descending form, a line moving up the ascending one; both forms count as "in the scale".
 */
@Serializable
enum class Descent { ASCENDING, DESCENDING, AUTO }

/**
 * Scales and maqamat. `intervals` are the keyboard keys (semitones above the root) that belong to
 * the scale; `cents` (same order, optional) shifts each degree off equal temperament — quarter
 * tones are -50 / +50. Everything is relative to the root, so a maqam transposes to any key.
 * `defaultRoot` is the maqam's traditional tonic (pitch class).
 */
@Serializable
enum class ScaleType(
    val intervals: IntArray,
    val cents: FloatArray? = null,
    val family: ScaleFamily = ScaleFamily.WESTERN,
    val defaultRoot: Int = 0,
    /**
     * The descending form, degree by degree (same count and order as [intervals]), when it differs
     * from the ascending one; null = the scale descends as it ascends. [descCents] are its tuning
     * offsets (null = all 0). The two forms never give one pitch class two different tunings, so the
     * engine's 12-entry tuning table holds both (checked by a test).
     */
    val descIntervals: IntArray? = null,
    val descCents: FloatArray? = null,
) {
    MAJOR(intArrayOf(0, 2, 4, 5, 7, 9, 11)),
    MINOR(intArrayOf(0, 2, 3, 5, 7, 8, 10)),
    HARMONIC_MINOR(intArrayOf(0, 2, 3, 5, 7, 8, 11)),
    DORIAN(intArrayOf(0, 2, 3, 5, 7, 9, 10)),
    MIXOLYDIAN(intArrayOf(0, 2, 4, 5, 7, 9, 10)),
    PHRYGIAN(intArrayOf(0, 1, 3, 5, 7, 8, 10)),
    /** Phrygian dominant: the Hijaz / Freygish scale of Middle Eastern and Jewish music. */
    HIJAZ(intArrayOf(0, 1, 4, 5, 7, 8, 10)),
    PENTATONIC_MAJOR(intArrayOf(0, 2, 4, 7, 9)),
    PENTATONIC_MINOR(intArrayOf(0, 3, 5, 7, 10)),
    BLUES(intArrayOf(0, 3, 5, 6, 7, 10)),
    CHROMATIC(IntArray(12) { it }),

    // ---- Arabic maqamat (24-tone system: -50 cents = half-flat). Traditional tonics in defaultRoot.
    /** Rast: C D E-half-flat F G A B-half-flat; descending from the octave with B-flat (MaqamWorld: Rast) */
    MAQAM_RAST(intArrayOf(0, 2, 4, 5, 7, 9, 11), floatArrayOf(0f, 0f, -50f, 0f, 0f, 0f, -50f), ScaleFamily.MAQAM, 0,
        descIntervals = intArrayOf(0, 2, 4, 5, 7, 9, 10), descCents = floatArrayOf(0f, 0f, -50f, 0f, 0f, 0f, 0f)),
    /** Bayati: D E-half-flat F G A Bb C */
    MAQAM_BAYATI(intArrayOf(0, 2, 3, 5, 7, 8, 10), floatArrayOf(0f, -50f, 0f, 0f, 0f, 0f, 0f), ScaleFamily.MAQAM, 2),
    /** Hijaz: D Eb F# G A Bb C */
    MAQAM_HIJAZ(intArrayOf(0, 1, 4, 5, 7, 8, 10), floatArrayOf(0f, 0f, 0f, 0f, 0f, 0f, 0f), ScaleFamily.MAQAM, 2),
    /** Saba: D E-half-flat F Gb A Bb C */
    MAQAM_SABA(intArrayOf(0, 2, 3, 4, 7, 8, 10), floatArrayOf(0f, -50f, 0f, 0f, 0f, 0f, 0f), ScaleFamily.MAQAM, 2),
    /** Nahawand: C D Eb F G Ab B (jins Hijaz on G); descending with jins Kurd on G: Ab Bb (MaqamWorld: Nahawand) */
    MAQAM_NAHAWAND(intArrayOf(0, 2, 3, 5, 7, 8, 11), floatArrayOf(0f, 0f, 0f, 0f, 0f, 0f, 0f), ScaleFamily.MAQAM, 0,
        descIntervals = intArrayOf(0, 2, 3, 5, 7, 8, 10)),
    /** Kurd: D Eb F G A Bb C */
    MAQAM_KURD(intArrayOf(0, 1, 3, 5, 7, 8, 10), floatArrayOf(0f, 0f, 0f, 0f, 0f, 0f, 0f), ScaleFamily.MAQAM, 2),
    /** Ajam: Bb C D Eb F G A */
    MAQAM_AJAM(intArrayOf(0, 2, 4, 5, 7, 9, 11), floatArrayOf(0f, 0f, 0f, 0f, 0f, 0f, 0f), ScaleFamily.MAQAM, 10),
    /** Sikah: E-half-flat F G A B-half-flat C D (the tonic itself is a quarter tone low) */
    MAQAM_SIKAH(intArrayOf(0, 1, 3, 5, 7, 8, 10), floatArrayOf(-50f, 0f, 0f, 0f, -50f, 0f, 0f), ScaleFamily.MAQAM, 4),
    /** Huzam: E-half-flat F G Ab B C D */
    MAQAM_HUZAM(intArrayOf(0, 1, 3, 4, 7, 8, 10), floatArrayOf(-50f, 0f, 0f, 0f, 0f, 0f, 0f), ScaleFamily.MAQAM, 4),
    /** Suznak: C D E-half-flat F G Ab B */
    MAQAM_SUZNAK(intArrayOf(0, 2, 4, 5, 7, 8, 11), floatArrayOf(0f, 0f, -50f, 0f, 0f, 0f, 0f), ScaleFamily.MAQAM, 0),
    /** Nakriz: C D Eb F# G A Bb */
    MAQAM_NAKRIZ(intArrayOf(0, 2, 3, 6, 7, 9, 10), floatArrayOf(0f, 0f, 0f, 0f, 0f, 0f, 0f), ScaleFamily.MAQAM, 0),
    /** Nawa Athar: C D Eb F# G Ab B */
    MAQAM_NAWA_ATHAR(intArrayOf(0, 2, 3, 6, 7, 8, 11), floatArrayOf(0f, 0f, 0f, 0f, 0f, 0f, 0f), ScaleFamily.MAQAM, 0),
    /** Hijaz Kar (Shahnaz): C Db E F G Ab B */
    MAQAM_HIJAZ_KAR(intArrayOf(0, 1, 4, 5, 7, 8, 11), floatArrayOf(0f, 0f, 0f, 0f, 0f, 0f, 0f), ScaleFamily.MAQAM, 0),
    /**
     * Jiharkah: F G A B-flat(low) C D E-half-flat (jins Jiharkah on F, Upper Rast on C; MaqamWorld: Jiharkah).
     * Was (0,2,4,5,7,9,10) with -50 on the 7th, which sounded E-flat-half-flat (950 c): the 7th is E
     * half-flat, a key E (11) played about 40 c low; the 4th is a B-flat played low (MaqamWorld 454 Hz).
     */
    MAQAM_JIHARKAH(intArrayOf(0, 2, 4, 5, 7, 9, 11), floatArrayOf(0f, 0f, 0f, -50f, 0f, 0f, -50f), ScaleFamily.MAQAM, 5),

    // ---- Jewish prayer modes (shtaygers) used in Hasidic and klezmer music
    /** Ahava Rabbah / Freygish */
    SHTAYGER_AHAVA_RABBAH(intArrayOf(0, 1, 4, 5, 7, 8, 10), null, ScaleFamily.JEWISH, 2),
    /** Mi Sheberach (Ukrainian Dorian) */
    SHTAYGER_MI_SHEBERACH(intArrayOf(0, 2, 3, 6, 7, 9, 10), null, ScaleFamily.JEWISH, 2),
    /** Adonai Malach */
    SHTAYGER_ADONAI_MALACH(intArrayOf(0, 2, 4, 5, 7, 9, 10), null, ScaleFamily.JEWISH, 0),
    /** Magen Avot */
    SHTAYGER_MAGEN_AVOT(intArrayOf(0, 2, 3, 5, 7, 8, 10), null, ScaleFamily.JEWISH, 2),

    // ---- More maqamat (appended; names stay stable). Cents here are the 24-tone approximation used for
    // display; the sounding tuning comes from model/MaqamContent.kt per school (docs/MAQAMAT.md).
    /** Husseini: D E¼♭ F G A B¼♭ C, descending with B-flat (Bayati on D, Bayati/Rast on A and G) */
    MAQAM_HUSSEINI(intArrayOf(0, 2, 3, 5, 7, 9, 10), floatArrayOf(0f, -50f, 0f, 0f, 0f, -50f, 0f), ScaleFamily.MAQAM, 2,
        descIntervals = intArrayOf(0, 2, 3, 5, 7, 8, 10), descCents = floatArrayOf(0f, -50f, 0f, 0f, 0f, 0f, 0f)),
    /** Muhayyar: Bayati whose sayr starts on the octave; Rast on G going up, Nahawand on G coming down */
    MAQAM_MUHAYYAR(intArrayOf(0, 2, 3, 5, 7, 9, 10), floatArrayOf(0f, -50f, 0f, 0f, 0f, -50f, 0f), ScaleFamily.MAQAM, 2,
        descIntervals = intArrayOf(0, 2, 3, 5, 7, 8, 10), descCents = floatArrayOf(0f, -50f, 0f, 0f, 0f, 0f, 0f)),
    /** Shadd Araban: Hijaz Kar on G (G Ab B C D Eb F#) */
    MAQAM_SHADD_ARABAN(intArrayOf(0, 1, 4, 5, 7, 8, 11), null, ScaleFamily.MAQAM, 7),
    /** Farahfaza: Nahawand on G; descending with the Kurd upper jins */
    MAQAM_FARAHFAZA(intArrayOf(0, 2, 3, 5, 7, 8, 11), null, ScaleFamily.MAQAM, 7, descIntervals = intArrayOf(0, 2, 3, 5, 7, 8, 10)),
    /** Bastanikar (Basta Nigar): B¼♭ C D E¼♭ F G♭ A B♭ — Sikah, then Saba on D; no octave of the tonic */
    MAQAM_BASTANIKAR(intArrayOf(0, 1, 3, 5, 6, 7, 10, 11), floatArrayOf(-50f, 0f, 0f, -50f, 0f, 0f, 0f, 0f), ScaleFamily.MAQAM, 11),
    /** Iraq: B¼♭ C D E¼♭ F G A (Sikah, Bayati on D, Rast on G) */
    MAQAM_IRAQ(intArrayOf(0, 1, 3, 5, 6, 8, 10), floatArrayOf(-50f, 0f, 0f, -50f, 0f, 0f, 0f), ScaleFamily.MAQAM, 11),
    /** Awj Iraq: B¼♭ C D E♭ F♯ G A♯ (Sikah, Hijaz on D), sung from the octave down */
    MAQAM_AWJ_IRAQ(intArrayOf(0, 1, 3, 4, 7, 8, 11), floatArrayOf(-50f, 0f, 0f, 0f, 0f, 0f, 0f), ScaleFamily.MAQAM, 11),
    /** Mustaar: E¼♭ F♯ G A B♭ C D (jins Mustaar, Nahawand on G) */
    MAQAM_MUSTAAR(intArrayOf(0, 2, 3, 5, 6, 8, 10), floatArrayOf(-50f, 0f, 0f, 0f, 0f, 0f, 0f), ScaleFamily.MAQAM, 4),
    /** Bayati Shuri: D E¼♭ F G A♭ B C (Bayati, Hijaz on G) */
    MAQAM_BAYATI_SHURI(intArrayOf(0, 2, 3, 5, 6, 9, 10), floatArrayOf(0f, -50f, 0f, 0f, 0f, 0f, 0f), ScaleFamily.MAQAM, 2),
    /** Nairuz: C D E¼♭ F G A¼♭ B♭ (Rast, Bayati on G) */
    MAQAM_NAIRUZ(intArrayOf(0, 2, 4, 5, 7, 9, 10), floatArrayOf(0f, 0f, -50f, 0f, 0f, -50f, 0f), ScaleFamily.MAQAM, 0),
    /** Mahur: C D E¼♭ F G A B (Rast, Upper Ajam on G) */
    MAQAM_MAHUR(intArrayOf(0, 2, 4, 5, 7, 9, 11), floatArrayOf(0f, 0f, -50f, 0f, 0f, 0f, 0f), ScaleFamily.MAQAM, 0),
    /** Zanjaran: C D♭ E F G A B♭ (Hijaz, Ajam on F) */
    MAQAM_ZANJARAN(intArrayOf(0, 1, 4, 5, 7, 9, 10), null, ScaleFamily.MAQAM, 0),
    /** Shawq Afza: C D E F G A♭ B (Ajam, Hijaz on G) */
    MAQAM_SHAWQ_AFZA(intArrayOf(0, 2, 4, 5, 7, 8, 11), null, ScaleFamily.MAQAM, 0),
    /** Ushaq Masri: D E F G A B¼♭ C (Nahawand, Bayati on A) */
    MAQAM_USHAQ_MASRI(intArrayOf(0, 2, 3, 5, 7, 9, 10), floatArrayOf(0f, 0f, 0f, 0f, 0f, -50f, 0f), ScaleFamily.MAQAM, 2),
    /** Saba Zamzam: D E♭ F G♭ A B♭ C */
    MAQAM_SABA_ZAMZAM(intArrayOf(0, 1, 3, 4, 7, 8, 10), null, ScaleFamily.MAQAM, 2),
    /** Athar Kurd: C D♭ E♭ F♯ G A♭ B */
    MAQAM_ATHAR_KURD(intArrayOf(0, 1, 3, 6, 7, 8, 11), null, ScaleFamily.MAQAM, 0);

    val isMaqam get() = family == ScaleFamily.MAQAM
    val hasQuarterTones get() = cents?.any { it != 0f } == true
    /** True when the scale descends differently than it ascends (Rast, Nahawand). */
    val hasDescent get() = descIntervals != null

    /** The keys of one form: the descending one if [descending] and the scale has one. */
    fun intervals(descending: Boolean): IntArray = if (descending) descIntervals ?: intervals else intervals

    /**
     * Cents offset per absolute pitch class (C..B) for this scale on `root`. Holds both forms: the
     * descending form's own degrees (e.g. Rast's B-flat) get their tuning too.
     */
    fun tuningCents(root: Int): FloatArray {
        val out = FloatArray(12)
        descIntervals?.let { d -> val dc = descCents; d.forEachIndexed { i, iv -> out[Math.floorMod(root + iv, 12)] = dc?.get(i) ?: 0f } }
        val c = cents ?: return out
        intervals.forEachIndexed { i, iv -> out[Math.floorMod(root + iv, 12)] = c[i] }
        return out
    }

    fun mask(): Int = intervals.fold(0) { m, i -> m or (1 shl i) }
    /** Keys (bit per semitone above the root) of the form(s) [descent] allows; AUTO = both forms. */
    fun mask(descent: Descent): Int {
        val desc = (descIntervals ?: intervals).fold(0) { m, i -> m or (1 shl i) }
        return when (descent) { Descent.ASCENDING -> mask(); Descent.DESCENDING -> desc; Descent.AUTO -> mask() or desc }
    }
    fun contains(root: Int, pitch: Int): Boolean = mask() and (1 shl Math.floorMod(pitch - root, 12)) != 0
    fun contains(root: Int, pitch: Int, descent: Descent): Boolean = mask(descent) and (1 shl Math.floorMod(pitch - root, 12)) != 0

    /** Nearest pitch in the scale (ties resolve downward). */
    fun snap(root: Int, pitch: Int): Int = snapToMask(root, pitch, mask())
    /** Nearest pitch in the form(s) [descent] allows (ties resolve downward). */
    fun snap(root: Int, pitch: Int, descent: Descent): Int = snapToMask(root, pitch, mask(descent))

    private fun snapToMask(root: Int, pitch: Int, m: Int): Int {
        fun ok(p: Int) = m and (1 shl Math.floorMod(p - root, 12)) != 0
        if (ok(pitch)) return pitch
        for (d in 1..6) {
            if (ok(pitch - d)) return pitch - d
            if (ok(pitch + d)) return pitch + d
        }
        return pitch
    }

    /** Pitch of scale degree `degree` (0-based, may exceed the octave or be negative). */
    fun degreeToPitch(root: Int, degree: Int, octaveBase: Int = 60): Int = degreeToPitch(root, degree, octaveBase, false)

    /** Same, in the descending form when [descending] (and the scale has one). */
    fun degreeToPitch(root: Int, degree: Int, octaveBase: Int, descending: Boolean): Int {
        val iv = intervals(descending)
        val n = iv.size
        val oct = Math.floorDiv(degree, n)
        val d = Math.floorMod(degree, n)
        return octaveBase + root + oct * 12 + iv[d]
    }

    /** Scale degree of a pitch, or -1 if outside the scale. */
    fun degreeOf(root: Int, pitch: Int): Int = intervals.indexOf(Math.floorMod(pitch - root, 12))

    /** Scale degree of a pitch in either form (Rast's B and B-flat are both degree 6), or -1. */
    fun degreeOfAny(root: Int, pitch: Int): Int {
        val rel = Math.floorMod(pitch - root, 12)
        val d = intervals.indexOf(rel)
        return if (d >= 0) d else descIntervals?.indexOf(rel) ?: -1
    }

    /**
     * The pitch [steps] scale degrees away from [pitch] (snapped into the scale first). The form
     * follows [descent]: AUTO takes the descending form for a downward step and the ascending form
     * for an upward one, which is how Rast and Nahawand melodies are played.
     */
    fun step(root: Int, pitch: Int, steps: Int, descent: Descent = Descent.ASCENDING): Int {
        val descending = when (descent) { Descent.ASCENDING -> false; Descent.DESCENDING -> true; Descent.AUTO -> steps < 0 }
        val base = snap(root, pitch, descent)
        val d = degreeOfAny(root, base).coerceAtLeast(0)
        val octave = Math.floorDiv(base - root, 12)
        return degreeToPitch(root, d + steps, octave * 12, descending)
    }
}

val NOTE_NAMES_SHARP = arrayOf("C", "C#", "D", "D#", "E", "F", "F#", "G", "G#", "A", "A#", "B")
fun noteName(pitch: Int): String = NOTE_NAMES_SHARP[Math.floorMod(pitch, 12)] + (Math.floorDiv(pitch, 12) - 1)

/** Accidental mark for a tuning offset: half-flat / half-sharp shown with a quarter sign. */
fun centsMark(cents: Float): String = when {
    cents <= -75f -> "♭"
    cents <= -25f -> "¼♭"
    cents >= 75f -> "♯"
    cents >= 25f -> "¼♯"
    // comma-sized deviations (a Pythagorean whole tone is 3.9 c above equal temperament) are not accidentals
    kotlin.math.abs(cents) >= 10f -> String.format("%+.0f¢", cents)
    else -> ""
}

/** Note name including the tuning offset of its pitch class, e.g. "E4¼♭". */
fun tunedNoteName(pitch: Int, cents: FloatArray?): String {
    val c = cents?.getOrNull(Math.floorMod(pitch, 12)) ?: 0f
    return noteName(pitch) + centsMark(c)
}

enum class ChordQuality(val intervals: IntArray, val symbol: String) {
    MAJOR(intArrayOf(0, 4, 7), ""),
    MINOR(intArrayOf(0, 3, 7), "m"),
    DIM(intArrayOf(0, 3, 6), "dim"),
    AUG(intArrayOf(0, 4, 8), "aug"),
    SUS2(intArrayOf(0, 2, 7), "sus2"),
    SUS4(intArrayOf(0, 5, 7), "sus4"),
    MAJ7(intArrayOf(0, 4, 7, 11), "maj7"),
    MIN7(intArrayOf(0, 3, 7, 10), "m7"),
    DOM7(intArrayOf(0, 4, 7, 10), "7"),
    MIN7B5(intArrayOf(0, 3, 6, 10), "m7b5"),
    ADD9(intArrayOf(0, 4, 7, 14), "add9"),
    MIN9(intArrayOf(0, 3, 7, 10, 14), "m9");
}

data class Chord(val root: Int, val quality: ChordQuality) {
    fun name() = NOTE_NAMES_SHARP[Math.floorMod(root, 12)] + quality.symbol
    /** Voicing near `center` (MIDI note), close position. */
    fun voicing(center: Int = 60): List<Int> {
        val base = center - 6 + Math.floorMod(root - (center - 6), 12)
        return quality.intervals.map { base + it }
    }
}

/** Diatonic triad (or seventh) on a scale degree. */
fun diatonicChord(root: Int, scale: ScaleType, degree: Int, seventh: Boolean = false): Chord {
    val sc = if (scale.intervals.size == 7) scale else ScaleType.MAJOR
    val p0 = sc.degreeToPitch(root, degree, 0)
    val third = sc.degreeToPitch(root, degree + 2, 0) - p0
    val fifth = sc.degreeToPitch(root, degree + 4, 0) - p0
    val sev = sc.degreeToPitch(root, degree + 6, 0) - p0
    val q = when {
        third == 4 && fifth == 7 -> if (!seventh) ChordQuality.MAJOR else if (sev == 11) ChordQuality.MAJ7 else ChordQuality.DOM7
        third == 3 && fifth == 7 -> if (!seventh) ChordQuality.MINOR else ChordQuality.MIN7
        third == 3 && fifth == 6 -> if (!seventh) ChordQuality.DIM else ChordQuality.MIN7B5
        third == 4 && fifth == 8 -> ChordQuality.AUG
        else -> ChordQuality.MAJOR
    }
    return Chord(Math.floorMod(p0, 12), q)
}
