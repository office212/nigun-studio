package studio.nigun.model

import kotlinx.serialization.Serializable

const val PPQ = 960

/** Musical scales. `intervals` are semitones above the root. */
@Serializable
enum class ScaleType(val intervals: IntArray) {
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
    CHROMATIC(IntArray(12) { it });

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
