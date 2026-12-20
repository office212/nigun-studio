package studio.nigun.ui.instruments

/**
 * The real playing range of every drawn instrument (MIDI notes, C4 = 60) and the octave-button
 * limits that keep the drawn instrument inside it. InstrumentRangeTest checks both by touch.
 */
object InstrumentRanges {
    fun real(id: String): IntRange = when (id) {
        "piano", "harpsichord" -> 29..96
        "epiano", "synth" -> 36..96
        "organ.tonewheel", "organ.church" -> 36..96
        "mallets" -> 53..89
        "accordion" -> 53..89
        "guitar" -> 40..84
        "bass" -> 28..60
        "bouzouki" -> 48..84
        "saz", "buzuq" -> 50..84
        "oud" -> 40..74
        "qanun" -> 43..89
        "santur" -> 52..88
        "harp" -> 36..96
        "violin", "violin.arabic" -> 55..91
        "cello" -> 36..76
        "rebab" -> 55..79
        "ney", "kawala" -> 60..84
        "mizmar" -> 60..79
        "clarinet" -> 50..91
        "flute" -> 60..96
        "sax" -> 49..81
        "trumpet" -> 54..82
        else -> 24..108
    }

    /** where the octave buttons start for the instrument */
    fun home(id: String): Int = 4.coerceIn(octaves(id)).let { if (octaves(id).first >= 5) octaves(id).first else it }

    /** octave-button limits (Player.octave) for the drawn instrument */
    fun octaves(id: String): IntRange = when (id) {
        "piano", "harpsichord", "epiano", "synth", "organ.tonewheel", "organ.church" -> 2..6
        "mallets", "accordion" -> 3..5
        "qanun", "santur", "harp" -> 2..6
        "guitar", "bass", "bouzouki", "saz", "buzuq", "oud", "violin", "violin.arabic", "cello", "rebab" -> 3..5
        // winds sit an octave above the keyboard's home octave (the ney's lowest note is C4, not C3)
        "ney", "kawala", "mizmar", "sax", "trumpet" -> 5..6
        "clarinet", "flute" -> 5..7
        else -> 1..7
    }
}
