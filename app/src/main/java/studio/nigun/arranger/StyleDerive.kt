package studio.nigun.arranger

import studio.nigun.rhythm.PartKind
import studio.nigun.rhythm.Rhythm
import studio.nigun.rhythm.Style

/**
 * A whole band for any rhythm of the library. The drums are the rhythm itself (its variations ordered
 * sparse to full, completed where it has fewer than four, a fill per variation). The band comes from
 * the rhythm's family and follows its strokes, so it works in any meter, 7/8, 9/8 and 10/8 included:
 * the bass plays on the low strokes (doum, kick, poyk), the chord instrument on the back strokes
 * (tek, snare, clap), a pad holds the harmony. Chords follow the player.
 */
internal object Derived {
    private data class Band(
        val group: StyleGroup, val bass: String, val chord: String, val chordEn: String, val chordHe: String,
        val voicing: IntArray, val pad: String?, val padEn: String = "Pad", val padHe: String = "משטח",
    )

    private fun band(s: Style): Band = when (s) {
        Style.ARABIC -> Band(StyleGroup.ORIENTAL, "bass.upright", "world.oud", "Oud", "עוד", intArrayOf(55, 60, 64), "str.ensemble", "Strings", "כלי קשת")
        Style.TURKISH -> Band(StyleGroup.ORIENTAL, "bass.upright", "saz", "Saz", "סאז", intArrayOf(55, 60, 64), "str.ensemble", "Strings", "כלי קשת")
        Style.MIZRAHI -> Band(StyleGroup.ORIENTAL, "bass.finger", "organ.mizrahi", "Organ", "אורגן", StyleContent.TRIAD, "str.ensemble", "Strings", "כלי קשת")
        Style.HASIDIC -> Band(StyleGroup.HASIDIC, "klezmer.bass", "klezmer.accordion", "Accordion", "אקורדיון", StyleContent.ACC, "str.ensemble", "Strings", "כלי קשת")
        Style.KLEZMER -> Band(StyleGroup.HASIDIC, "klezmer.bass", "klezmer.accordion", "Accordion", "אקורדיון", StyleContent.ACC, "klezmer.organ", "Organ", "אורגן")
        Style.POP -> Band(StyleGroup.POP, "bass.finger", "piano.bright", "Piano", "פסנתר", StyleContent.TRIAD, "pad.warm")
        Style.FUNK -> Band(StyleGroup.POP, "bass.finger", "keys.clav", "Clavinet", "קלבינט", StyleContent.TRIAD, "organ.soft", "Organ", "אורגן")
        Style.HIPHOP -> Band(StyleGroup.POP, "bass.808", "keys.tine", "Electric piano", "פסנתר חשמלי", StyleContent.TRIAD, "pad.dark")
        Style.ROCK, Style.METAL -> Band(StyleGroup.ROCK, "bass.pick", "gtr.crunch", "Guitar", "גיטרה", StyleContent.POWER, "organ.rock", "Organ", "אורגן")
        Style.JAZZ -> Band(StyleGroup.JAZZ, "bass.upright", "piano.grand", "Piano", "פסנתר", StyleContent.SHELL, null)
        Style.LATIN -> Band(StyleGroup.LATIN, "bass.upright", "gtr.nylon", "Guitar", "גיטרה", StyleContent.TRIAD, "str.slow", "Strings", "כלי קשת")
        Style.ELECTRONIC -> Band(StyleGroup.DANCE, "bass.synth", "synth.stab", "Stabs", "סטאבים", StyleContent.TRIAD, "pad.warm")
        Style.REGGAE -> Band(StyleGroup.WORLD, "bass.finger", "gtr.mute", "Skank guitar", "גיטרת סקאנק", StyleContent.TRIAD, "organ.reggae", "Organ", "אורגן")
        Style.AFRICAN -> Band(StyleGroup.WORLD, "bass.finger", "gtr.clean", "Guitar", "גיטרה", StyleContent.TRIAD, "pad.warm")
        Style.FOLK -> Band(StyleGroup.ISRAELI, "bass.upright", "gtr.steel", "Guitar", "גיטרה", StyleContent.TRIAD, "organ.soft", "Organ", "אורגן")
    }

    /** Swing of the band's eighths: the rhythm's own swing, or a full triplet on a triplet grid. */
    private fun swing(r: Rhythm): Float = when {
        r.swing > 0f -> r.swing
        r.den == 4 && r.stepsPerBar == r.num * 3 -> 1f
        else -> 0f
    }

    fun band(r: Rhythm): BandStyle {
        val b = band(r.style)
        val barQ = 4.0 * r.num / r.den
        val parts = ArrayList<PartSpec>()
        parts += PartSpec(part(PartRole.BASS, b.bass, "Bass", "בס", 28, 60, -1f), main = Gen.bassOnLows())
        parts += PartSpec(part(PartRole.CHORD, b.chord, b.chordEn, b.chordHe, 43, 84, -4f, -0.2f), b.voicing, main = Gen.compOnBacks(b.voicing))
        b.pad?.let { parts += PartSpec(part(PartRole.PAD, it, b.padEn, b.padHe, 43, 84, -9f, 0.2f), StyleContent.PAD, main = Gen.pad(StyleContent.PAD, 0.42f)) }
        val chordName = if (b.chordEn.isNotEmpty()) b.chordEn.lowercase() else "chords"
        val m = StyleMeta(
            StyleContent.rhythmStyleId(r), r.en, r.he, b.group, r.tempo, r.tempoMin, r.tempoMax, r.num, r.den,
            scale = null, chordFollow = true, rubato = false,
            descEn = "The ${r.en} groove with a band: bass on the low strokes, $chordName on the back strokes" + (if (b.pad != null) ", and a held pad." else "."),
            descHe = "הגרוב של ${r.he} עם להקה: בס על המכות הנמוכות, ${b.chordHe} על המכות הגבוהות" + (if (b.pad != null) " ומשטח מתמשך." else "."),
            tags = listOf("rhythm", r.style.en.lowercase()), swing = swing(r),
        )
        val drums = RhythmDrums(r, r.kit, DrumKit.mains(r), r.parts(PartKind.INTRO).first(), r.parts(PartKind.ENDING).first())
        val long = barQ >= 6.0
        return Assembler.build(m, drums, parts, mainBars = if (long) 1 else 2, introBars = if (long) 1 else 2)
    }
}
