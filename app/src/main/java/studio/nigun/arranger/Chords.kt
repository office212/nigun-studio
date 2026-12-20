package studio.nigun.arranger

/**
 * Chord qualities the arranger recognises. CONTRACT: the ordinal is sent to the engine
 * (engine/Arranger.h keeps the same table, checked by a test), so only append.
 */
enum class ChordType(val intervals: IntArray, val symbol: String) {
    MAJ(intArrayOf(0, 4, 7), ""),
    MIN(intArrayOf(0, 3, 7), "m"),
    DOM7(intArrayOf(0, 4, 7, 10), "7"),
    MAJ7(intArrayOf(0, 4, 7, 11), "maj7"),
    MIN7(intArrayOf(0, 3, 7, 10), "m7"),
    DIM(intArrayOf(0, 3, 6), "dim"),
    AUG(intArrayOf(0, 4, 8), "aug"),
    SUS4(intArrayOf(0, 5, 7), "sus4"),
    SUS2(intArrayOf(0, 2, 7), "sus2"),
    MAJ6(intArrayOf(0, 4, 7, 9), "6"),
    MIN6(intArrayOf(0, 3, 7, 9), "m6"),
    DIM7(intArrayOf(0, 3, 6, 9), "dim7"),
    M7B5(intArrayOf(0, 3, 6, 10), "m7b5"),
    ADD9(intArrayOf(0, 2, 4, 7), "add9"),
    MIN_MAJ7(intArrayOf(0, 3, 7, 11), "m(maj7)"),
    DOM7SUS4(intArrayOf(0, 5, 7, 10), "7sus4"),
    DOM9(intArrayOf(0, 2, 4, 7, 10), "9"),
    MIN9(intArrayOf(0, 2, 3, 7, 10), "m9"),
    POWER(intArrayOf(0, 7), "5"),
    /** a single note: play the style on that root without a third (oriental drones, one-finger root) */
    ROOT(intArrayOf(0), "");
}

/** root and bass are pitch classes 0..11; bass = root unless a slash chord was played. */
data class Chord(val root: Int, val type: ChordType, val bass: Int = root) {
    fun name(hebrewNames: Boolean = false): String {
        val n = NOTE_NAMES[root] + type.symbol
        return if (bass != root) n + "/" + NOTE_NAMES[bass] else n
    }
    companion object {
        val NOTE_NAMES = arrayOf("C", "C#", "D", "Eb", "E", "F", "F#", "G", "Ab", "A", "Bb", "B")
    }
}

/** How the left hand (below the split) is read. */
enum class ChordMode {
    /** chords are played with all their notes */ FINGERED,
    /** one finger = major; + a white key below = 7; + a black key below = minor; + both = m7 (arranger-keyboard convention) */ SINGLE_FINGER,
    /** no chord detection; the whole keyboard plays the instrument and the band stays on its chord */ OFF,
}
