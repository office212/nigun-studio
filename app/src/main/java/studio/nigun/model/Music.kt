package studio.nigun.model

import kotlinx.serialization.Serializable

const val PPQ = 960

enum class ScaleFamily { WESTERN, MAQAM, JEWISH }

/**
 * Scales and maqamat. `intervals` are the keyboard keys (semitones above the root) that belong to
 * the scale; `cents` (same order, optional) shifts each degree off equal temperament — quarter
 * tones are -50 / +50. Everything is relative to the root, so a maqam transposes to any key.
 * `defaultRoot` is the maqam's traditional tonic (pitch class).
 */
@Serializable
enum class ScaleType(val intervals: IntArray, val cents: FloatArray? = null, val family: ScaleFamily = ScaleFamily.WESTERN, val defaultRoot: Int = 0) {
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
    /** Rast: C D E-half-flat F G A B-half-flat */
    MAQAM_RAST(intArrayOf(0, 2, 4, 5, 7, 9, 11), floatArrayOf(0f, 0f, -50f, 0f, 0f, 0f, -50f), ScaleFamily.MAQAM, 0),
    /** Bayati: D E-half-flat F G A Bb C */
    MAQAM_BAYATI(intArrayOf(0, 2, 3, 5, 7, 8, 10), floatArrayOf(0f, -50f, 0f, 0f, 0f, 0f, 0f), ScaleFamily.MAQAM, 2),
    /** Hijaz: D Eb F# G A Bb C */
    MAQAM_HIJAZ(intArrayOf(0, 1, 4, 5, 7, 8, 10), floatArrayOf(0f, 0f, 0f, 0f, 0f, 0f, 0f), ScaleFamily.MAQAM, 2),
    /** Saba: D E-half-flat F Gb A Bb C */
    MAQAM_SABA(intArrayOf(0, 2, 3, 4, 7, 8, 10), floatArrayOf(0f, -50f, 0f, 0f, 0f, 0f, 0f), ScaleFamily.MAQAM, 2),
    /** Nahawand: C D Eb F G Ab B */
    MAQAM_NAHAWAND(intArrayOf(0, 2, 3, 5, 7, 8, 11), floatArrayOf(0f, 0f, 0f, 0f, 0f, 0f, 0f), ScaleFamily.MAQAM, 0),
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
    /** Jiharkah: F G A B-half-flat C D E-half-flat (a Rast-like ajnas on F) */
    MAQAM_JIHARKAH(intArrayOf(0, 2, 4, 5, 7, 9, 10), floatArrayOf(0f, 0f, 0f, 0f, 0f, 0f, -50f), ScaleFamily.MAQAM, 5),

    // ---- Jewish prayer modes (shtaygers) used in Hasidic and klezmer music
    /** Ahava Rabbah / Freygish */
    SHTAYGER_AHAVA_RABBAH(intArrayOf(0, 1, 4, 5, 7, 8, 10), null, ScaleFamily.JEWISH, 2),
    /** Mi Sheberach (Ukrainian Dorian) */
    SHTAYGER_MI_SHEBERACH(intArrayOf(0, 2, 3, 6, 7, 9, 10), null, ScaleFamily.JEWISH, 2),
    /** Adonai Malach */
    SHTAYGER_ADONAI_MALACH(intArrayOf(0, 2, 4, 5, 7, 9, 10), null, ScaleFamily.JEWISH, 0),
    /** Magen Avot */
    SHTAYGER_MAGEN_AVOT(intArrayOf(0, 2, 3, 5, 7, 8, 10), null, ScaleFamily.JEWISH, 2);

    val isMaqam get() = family == ScaleFamily.MAQAM
    val hasQuarterTones get() = cents?.any { it != 0f } == true

    /** Cents offset per absolute pitch class (C..B) for this scale on `root`. */
    fun tuningCents(root: Int): FloatArray {
        val out = FloatArray(12)
        val c = cents ?: return out
        intervals.forEachIndexed { i, iv -> out[Math.floorMod(root + iv, 12)] = c[i] }
        return out
    }

    fun mask(): Int = intervals.fold(0) { m, i -> m or (1 shl i) }
    fun contains(root: Int, pitch: Int): Boolean = mask() and (1 shl Math.floorMod(pitch - root, 12)) != 0

    /** Nearest pitch in the scale (ties resolve downward). */
    fun snap(root: Int, pitch: Int): Int {
        if (contains(root, pitch)) return pitch
        for (d in 1..6) {
            if (contains(root, pitch - d)) return pitch - d
            if (contains(root, pitch + d)) return pitch + d
        }
        return pitch
    }

    /** Pitch of scale degree `degree` (0-based, may exceed the octave or be negative). */
    fun degreeToPitch(root: Int, degree: Int, octaveBase: Int = 60): Int {
        val n = intervals.size
        val oct = Math.floorDiv(degree, n)
        val d = Math.floorMod(degree, n)
        return octaveBase + root + oct * 12 + intervals[d]
    }

    /** Scale degree of a pitch, or -1 if outside the scale. */
    fun degreeOf(root: Int, pitch: Int): Int = intervals.indexOf(Math.floorMod(pitch - root, 12))
}

val NOTE_NAMES_SHARP = arrayOf("C", "C#", "D", "D#", "E", "F", "F#", "G", "G#", "A", "A#", "B")
fun noteName(pitch: Int): String = NOTE_NAMES_SHARP[Math.floorMod(pitch, 12)] + (Math.floorDiv(pitch, 12) - 1)

/** Accidental mark for a tuning offset: half-flat / half-sharp shown with a quarter sign. */
fun centsMark(cents: Float): String = when {
    cents <= -75f -> "♭"
    cents <= -25f -> "¼♭"
    cents >= 75f -> "♯"
    cents >= 25f -> "¼♯"
    cents != 0f -> String.format("%+.0f¢", cents)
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
