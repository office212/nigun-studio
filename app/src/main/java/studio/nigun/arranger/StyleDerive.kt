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

    // ------------------------------------------------------------ the family's own bass and comping
    //
    // Round 5: every rhythm-derived band played the same bass (on the low strokes) and the same comping
    // (on the back strokes), so a freylekhs, a bossa and a rock beat shared one bass line. Each family now
    // plays its own idiom in 4/4 (2/4 is the same figure in half the time, 3/4 the waltz's), written
    // over C as everywhere; odd and compound meters and the oriental families keep following the drums.

    /** Bass per energy (A, B, C; D = C) in 4/4 quarters. */
    private fun bass44(s: Style): List<String>? = when (s) {
        Style.HASIDIC, Style.KLEZMER -> listOf("0 .7 C2; 2 .7 G1|0 .7 C2; 2 .7 E2", "0 .7 C2; 1 .4 E2 .55; 2 .7 G1; 3 .4 B1 .55",
            "0 .45 C2; 1 .45 G1 .7; 2 .45 C2; 3 .45 G1 .7|0 .45 C2; 1 .45 E2 .7; 2 .45 G1; 3 .45 B1 .7")
        Style.JAZZ -> listOf("0 .9 C2 .7; 1 .9 E2 .58; 2 .9 G2 .64; 3 .9 Bb1 .58|0 .9 A1 .7; 1 .9 G1 .58; 2 .9 E2 .64; 3 .9 Db2 .58",
            "0 .9 C2; 1 .9 D2 .62; 2 .9 E2 .66; 3 .9 G2 .62|0 .9 A2; 1 .9 G2 .62; 2 .9 E2 .66; 3 .9 B1 .62",
            "0 .9 C2; 1 .6 E2 .62; 1.67 .3 F2 .5; 2 .9 G2 .66; 3 .9 A2 .62|0 .9 C3; 1 .9 B2 .62; 2 .9 A2 .66; 3 .6 G2 .62; 3.67 .3 Db2 .5")
        Style.LATIN -> listOf("1.5 1.4 C2 .7; 3 .9 G1 .65", "0 .4 C2 .5; 1.5 1.4 C2 .72; 3 .9 G1 .68",
            "0 .4 C2 .5; 1.5 1.4 C2 .75; 3 .45 G1 .7; 3.5 .45 A1 .65")
        Style.POP -> listOf("0 .9 C2 .8; 1.5 .4 C2 .55; 2 .9 G1 .7; 3.5 .4 C2 .55", "0 .45 C2; .5 .45 C2 .55; 1.5 .45 C2 .6; 2 .45 G1 .72; 2.5 .45 G1 .55; 3.5 .45 C2 .6",
            "0 .45 C2; .5 .45 C2 .55; 1 .45 C3 .6; 1.5 .45 C2 .6; 2 .45 G1 .72; 2.5 .45 G1 .55; 3 .45 A1 .62; 3.5 .45 B1 .6")
        Style.ROCK, Style.METAL -> listOf("0 .45 C2 .8; .5 .45 C2 .6; 1 .45 C2 .65; 1.5 .45 C2 .6; 2 .45 C2 .75; 2.5 .45 C2 .6; 3 .45 C2 .65; 3.5 .45 C2 .6",
            "0 .45 C2 .8; .5 .45 C2 .6; 1 .45 C2 .65; 1.5 .45 C2 .6; 2 .45 C2 .75; 2.5 .45 C2 .6; 3 .45 G1 .65; 3.5 .45 Bb1 .6",
            "0 .2 C2 .8; .25 .2 C2 .55; .5 .2 C2 .6; .75 .2 C2 .55; 1 .45 C2 .7; 1.5 .45 C2 .6; 2 .2 C2 .78; 2.25 .2 C2 .55; 2.5 .45 C2 .6; 3 .45 G1 .7; 3.5 .45 Bb1 .62")
        Style.FUNK -> listOf("0 .3 C2 .85; .75 .2 C2 .55; 1.5 .3 C3 .65; 2.5 .3 G1 .7; 3.25 .2 Bb1 .6; 3.5 .3 C2 .65",
            "0 .3 C2 .85; .75 .2 C2 .55; 1 .2 C3 .6; 1.5 .3 C3 .65; 2.5 .3 G1 .7; 2.75 .2 A1 .55; 3.25 .2 Bb1 .6; 3.5 .3 B1 .65",
            "0 .2 C2 .85; .25 .15 C2 .4; .75 .2 C2 .55; 1 .2 C3 .62; 1.5 .3 C3 .65; 2 .2 Eb2 .6; 2.5 .3 G1 .7; 2.75 .2 A1 .55; 3.25 .2 Bb1 .6; 3.5 .3 B1 .65")
        Style.ELECTRONIC -> listOf(".5 .4 C2; 1.5 .4 C2 .7; 2.5 .4 C2; 3.5 .4 C2 .7", ".5 .4 C2; 1.5 .4 C3 .65; 2.5 .4 C2; 3.5 .4 C3 .65",
            ".25 .2 C2 .55; .5 .2 C2; .75 .2 C2 .55; 1.5 .3 C3 .65; 2.25 .2 C2 .55; 2.5 .2 C2; 2.75 .2 C2 .55; 3.5 .3 C3 .65")
        Style.HIPHOP -> listOf("0 1.4 C2 .85; 2.5 1.4 C2 .7", "0 1.4 C2 .85; 1.75 .5 C2 .6; 2.5 1.2 G1 .7", "0 .9 C2 .85; 1 .3 C3 .55; 1.75 .5 C2 .6; 2.5 .9 G1 .72; 3.5 .4 Bb1 .6")
        Style.REGGAE -> listOf(".5 .9 C2 .7; 2 .4 E2 .6; 2.5 .9 G1 .65", ".5 .4 C2 .72; 1 .4 C2 .6; 2 .4 E2 .62; 2.5 .4 G1 .66; 3.5 .4 A1 .6",
            ".5 .4 C2 .72; 1 .4 C3 .6; 1.5 .4 B1 .55; 2 .4 G1 .62; 2.5 .4 E2 .66; 3 .4 G1 .6; 3.5 .4 A1 .6")
        Style.AFRICAN -> listOf("0 .9 C2; 1.5 .4 G1 .6; 2 .9 C2 .7; 3.5 .4 E2 .6", "0 .45 C2; .5 .4 E2 .55; 1.5 .4 G1 .6; 2 .45 C2 .7; 2.5 .4 E2 .55; 3.5 .4 G1 .6",
            "0 .45 C2; .5 .4 E2 .55; 1 .4 G2 .6; 1.5 .4 G1 .6; 2 .45 C2 .7; 2.5 .4 E2 .55; 3 .4 F2 .6; 3.5 .4 G2 .6")
        Style.FOLK -> listOf("0 .9 C2; 2 .9 G1|0 .9 C2; 2 .9 E2; 3 .45 F2 .5; 3.5 .45 G2 .55", "0 .9 C2; 1 .4 E2 .5; 2 .9 G1; 3 .45 A1 .55; 3.5 .45 B1 .6",
            "0 .45 C2; 1 .45 E2 .6; 2 .45 G1 .7; 3 .45 E2 .6; 3.5 .45 F2 .55")
        else -> null
    }

    /** Chord strokes per energy (A, B, C): (positions in 4/4 quarters, length). */
    private fun comp44(s: Style): List<Pair<List<Double>, Double>>? = when (s) {
        Style.HASIDIC, Style.KLEZMER -> listOf(listOf(1.0, 3.0) to 0.4, listOf(0.5, 1.5, 2.5, 3.5) to 0.3, listOf(0.5, 1.0, 1.5, 2.5, 3.0, 3.5) to 0.3)
        Style.JAZZ -> listOf(listOf(0.0, 1.5) to 0.5, listOf(0.0, 1.5, 3.0) to 0.45, listOf(0.5, 1.5, 2.0, 3.5) to 0.4)
        Style.LATIN -> listOf(listOf(0.0, 1.5, 3.0) to 0.4, listOf(0.5, 1.5, 2.5, 3.5) to 0.35, listOf(0.0, 0.5, 1.5, 2.5, 3.0, 3.5) to 0.35)
        Style.POP -> listOf(listOf(0.0, 2.0) to 1.9, listOf(0.0, 1.5, 2.0, 3.0) to 0.9, listOf(0.0, 0.5, 1.0, 1.5, 2.0, 2.5, 3.0, 3.5) to 0.45)
        Style.ROCK, Style.METAL -> listOf(listOf(0.0) to 3.9, listOf(0.0, 1.5, 2.0, 3.5) to 0.45, listOf(0.0, 0.5, 1.0, 1.5, 2.0, 2.5, 3.0, 3.5) to 0.4)
        Style.FUNK -> listOf(listOf(0.25, 0.75, 1.75, 2.25, 3.75) to 0.15, listOf(0.25, 0.75, 1.25, 1.75, 2.25, 2.75, 3.75) to 0.15,
            listOf(0.0, 0.25, 0.75, 1.25, 1.75, 2.0, 2.25, 2.75, 3.25, 3.75) to 0.12)
        Style.ELECTRONIC -> listOf(listOf(1.5, 3.5) to 0.3, listOf(0.5, 1.5, 2.5, 3.5) to 0.3, listOf(0.5, 1.5, 1.75, 2.5, 3.5, 3.75) to 0.25)
        Style.HIPHOP -> listOf(listOf(0.0) to 3.9, listOf(0.0, 2.5) to 1.4, listOf(0.0, 1.75, 2.5) to 0.9)
        Style.REGGAE -> listOf(listOf(1.0, 3.0) to 0.25, listOf(1.0, 1.5, 3.0, 3.5) to 0.2, listOf(1.0, 1.25, 3.0, 3.25) to 0.2)
        Style.AFRICAN -> listOf(listOf(0.0, 0.5, 1.5, 2.5, 3.5) to 0.3, listOf(0.0, 0.5, 1.0, 1.5, 2.5, 3.0, 3.5) to 0.3, listOf(0.0, 0.5, 1.0, 1.5, 2.0, 2.5, 3.0, 3.5) to 0.3)
        Style.FOLK -> listOf(listOf(1.0, 3.0) to 0.45, listOf(1.0, 2.5, 3.0) to 0.4, listOf(0.5, 1.0, 1.5, 2.5, 3.0, 3.5) to 0.35)
        else -> null
    }

    /** 4/4 notes for a bar in [num]/4: 2/4 takes the figure in half the time, other meters null. */
    private fun fit(ns: List<N>, num: Int): List<N>? = when (num) {
        4 -> ns
        2 -> ns.map { it.copy(q = it.q / 2, len = it.len / 2) }
        else -> null
    }

    private fun simple(c: Ctx) = c.den == 4 && !c.compound && c.num in setOf(2, 3, 4) && c.beats.size == c.num

    fun bassFor(s: Style): BarGen {
        val follow = Gen.bassOnLows()
        if (s.oriental) return follow
        val gen = bass44(s)?.let { Gen.byEnergy(*it.toTypedArray()) } ?: return follow
        val waltz = Gen.byEnergy("0 .9 C2|0 .9 G1", "0 .9 C2; 2 .9 G1 .6|0 .9 G1; 2 .9 E2 .6", "0 .9 C2; 1 .9 E2 .6; 2 .9 G2 .62|0 .9 G1; 1 .9 B1 .6; 2 .9 D2 .62")
        val walk3 = Gen.byEnergy("0 .9 C2 .7; 1 .9 E2 .58; 2 .9 G2 .62|0 .9 A1 .7; 1 .9 G1 .58; 2 .9 Db2 .62")
        return { c, bar ->
            when {
                !simple(c) -> follow(c, bar)
                c.num == 3 -> if (s == Style.JAZZ) walk3(c, bar) else waltz(c, bar)
                else -> fit(gen(c, bar).let { ns ->
                    // Main D: an octave pickup into beat three and into the next bar where the line leaves room
                    if (c.energy < 3) ns else ns + listOf(1.75, 3.75).filter { q -> ns.none { kotlin.math.abs(it.q - q) < 0.2 } }.map { N(it, 0.2, 48, 0.52f) }
                }, c.num) ?: follow(c, bar)
            }
        }
    }

    fun compFor(s: Style, v: IntArray): BarGen {
        val follow = if (s.oriental && s != Style.MIZRAHI) Gen.oud() else Gen.compOnBacks(v)
        if (s.oriental) return follow
        val levels = comp44(s) ?: return follow
        val strum = if (s == Style.FOLK || s == Style.AFRICAN || s == Style.LATIN) 0.015 else 0.0
        return { c, bar ->
            when {
                !simple(c) -> follow(c, bar)
                c.num == 3 -> listOf(1.0, 2.0).flatMap { hit(it, if (c.energy >= 2) 0.4 else 0.6, v, 0.55f + 0.04f * c.energy) } +
                    if (c.energy >= 2) listOf(1.5, 2.5).flatMap { hit(it, 0.3, v, 0.42f) } else emptyList()
                else -> {
                    val (p0, len) = levels[minOf(c.energy, levels.size - 1)]
                    // Main D: the C strokes and the pushes (the sixteenth before two and before the next bar)
                    val pos = if (c.energy < 3) p0 else (p0 + listOf(1.75, 3.75).filter { q -> p0.none { kotlin.math.abs(it - q) < 0.2 } }).sorted()
                    fit(pos.flatMapIndexed { i, q -> hit(q, len, v, (if (i == 0) 0.66f else 0.56f) + 0.03f * c.energy, strum) }, c.num) ?: follow(c, bar)
                }
            }
        }
    }

    /** The family's human feel (BandStyle.feel): machines tight, swing and reggae laid back. */
    private fun feel(s: Style): Int = when (s) {
        Style.ELECTRONIC -> 35; Style.HIPHOP -> 80; Style.JAZZ -> 135; Style.REGGAE -> 150; Style.LATIN -> 110
        Style.ARABIC, Style.TURKISH -> 110; Style.FUNK -> 90; Style.POP -> 80; else -> 100
    }

    fun band(r: Rhythm): BandStyle {
        val b = band(r.style)
        val barQ = 4.0 * r.num / r.den
        val parts = ArrayList<PartSpec>()
        parts += PartSpec(part(PartRole.BASS, b.bass, "Bass", "בס", 28, 60, -1f), main = bassFor(r.style))
        parts += PartSpec(part(PartRole.CHORD, b.chord, b.chordEn, b.chordHe, 43, 84, -4f, -0.2f), b.voicing, main = compFor(r.style, b.voicing))
        b.pad?.let { parts += PartSpec(part(PartRole.PAD, it, b.padEn, b.padHe, 43, 84, -9f, 0.2f), StyleContent.PAD, main = Gen.pad(StyleContent.PAD, 0.42f)) }
        val chordName = if (b.chordEn.isNotEmpty()) b.chordEn.lowercase() else "chords"
        val m = StyleMeta(
            StyleContent.rhythmStyleId(r), r.en, r.he, b.group, r.tempo, r.tempoMin, r.tempoMax, r.num, r.den,
            scale = null, chordFollow = true, rubato = false,
            descEn = "The ${r.en} groove with a band: bass on the low strokes, $chordName on the back strokes" + (if (b.pad != null) ", and a held pad." else "."),
            descHe = "הגרוב של ${r.he} עם להקה: בס על המכות הנמוכות, ${b.chordHe} על המכות הגבוהות" + (if (b.pad != null) " ומשטח מתמשך." else "."),
            tags = listOf("rhythm", r.style.en.lowercase()), swing = swing(r), feel = feel(r.style),
        )
        val drums = RhythmDrums(r, r.kit, DrumKit.mains(r), r.parts(PartKind.INTRO).first(), r.parts(PartKind.ENDING).first())
        val long = barQ >= 6.0
        return Assembler.build(m, drums, parts, mainBars = if (long) 1 else 2, introBars = if (long) 1 else 2)
    }
}
