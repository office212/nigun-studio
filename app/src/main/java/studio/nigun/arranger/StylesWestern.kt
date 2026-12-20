package studio.nigun.arranger

import studio.nigun.arranger.Gen.byEnergy
import studio.nigun.arranger.StyleContent.GTR
import studio.nigun.arranger.StyleContent.PAD
import studio.nigun.arranger.StyleContent.POWER
import studio.nigun.arranger.StyleContent.SHELL
import studio.nigun.arranger.StyleContent.TRIAD
import studio.nigun.arranger.StyleContent.drums
import studio.nigun.arranger.StyleContent.meta
import studio.nigun.arranger.StyleContent.rhythm

/** Pop, rock, jazz, Latin, dance, reggae and country. */
internal object Western {
    fun all(): List<BandStyle> = listOf(pop8(), popBallad(), rock(), swing(), bossa(), salsa(), house(), reggae(), country())

    private fun bassPart(preset: String, db: Float = -1f) = part(PartRole.BASS, preset, "Bass", "בס", 28, 60, db)
    private fun padPart(preset: String, en: String = "Pad", he: String = "משטח", db: Float = -8f) = part(PartRole.PAD, preset, en, he, 43, 84, db)

    private fun pop8(): BandStyle {
        val r = rhythm("pop")
        val t = "E4+G4+C5"
        val g = "E3+G3+C4+E4+G4"
        val gu = "G3+C4+E4"
        val parts = listOf(
            PartSpec(bassPart("bass.finger"), main = byEnergy(
                // the pop push: root, the and of two, three
                "0 1.4 C2; 1.5 .45 C2 .6; 2 1.9 C2 .72",
                "0 1 C2; 1.5 .5 C2 .6; 2 1 C2 .75; 3.5 .5 G2 .6",
                "0 .5 C2; .5 .45 C2 .55; 1.5 .45 C2 .6; 2 .5 C2 .75; 2.5 .45 C2 .55; 3 .45 G2 .65; 3.5 .45 B1 .6",
                "0 .45 C2; .5 .45 C3 .6; 1 .45 C2 .65; 1.5 .45 C2 .6; 2 .45 C2 .75; 2.5 .45 C3 .6; 3 .45 G2 .65; 3.5 .45 A2 .6")),
            PartSpec(part(PartRole.CHORD, "piano.bright", "Piano", "פסנתר", 52, 84, -3f, -0.2f), TRIAD, main = byEnergy(
                "0 3.9 C4+E4+G4 .5",
                "0 1.4 $t .65; 1.5 1 $t .55; 3 .9 $t .55",
                "0 .45 $t .7; 1 .45 $t .55; 1.5 .45 $t .6; 2 .45 $t .65; 3 .45 $t .55; 3.5 .45 $t .6",
                "0 .45 $t .72; .5 .45 $t .5; 1 .45 $t .58; 1.5 .45 $t .62; 2 .45 $t .68; 2.5 .45 $t .5; 3 .45 $t .58; 3.5 .45 $t .62")),
            PartSpec(part(PartRole.CHORD, "gtr.clean", "Guitar", "גיטרה", 50, 79, -6f, 0.3f), GTR, main = byEnergy(
                "",
                "0 1.9 $g .55; 2 1.9 $g .5",
                "0 .9 $g .6; 1 .45 $g .5; 1.5 .45 $gu .45; 2.5 .45 $gu .45; 3 .45 $g .55; 3.5 .45 $gu .45",
                "0 .45 $g .62; .5 .2 $gu .4; .75 .2 $gu .4; 1 .45 $g .55; 1.5 .45 $gu .45; 2 .45 $g .6; 2.5 .2 $gu .4; 2.75 .2 $gu .4; 3 .45 $g .55; 3.5 .45 $gu .45")),
            PartSpec(padPart("pad.warm"), PAD, main = Gen.pad(PAD, 0.42f)),
            PartSpec(part(PartRole.PHRASE, "synth.pluck", "Hook", "מוטיב", 60, 96, -6f, 0.2f), main = byEnergy(
                "", "",
                "|2 .5 E5 .6; 2.5 .5 D5 .55; 3 .9 C5 .6",
                "0 .5 G4 .6; .5 .5 C5 .6; 1 .5 E5 .62; 1.5 .5 D5 .58; 2 .5 C5 .6; 3 .5 D5 .58; 3.5 .5 E5 .6|0 1 G5 .62; 1 .5 E5 .6; 1.5 .5 D5 .58; 2 1.4 C5 .6; 3.5 .5 D5 .55")),
        )
        val m = meta(StyleContent.DEFAULT_ID, "Pop 8-beat", "פופ 8 פעמות", StyleGroup.POP, r,
            descEn = "Straight-eighths pop: bass, piano, strummed guitar and a warm pad, with a hook at D.",
            descHe = "פופ בשמיניות ישרות: בס, פסנתר, גיטרה פורטת ומשטח חם, ומוטיב ב-D.", tags = listOf("pop", "8 beat", "default"), feel = 70)
        // modern pop: the electronic 808 kit (round 5: "electronic for modern pop")
        return Assembler.build(m, drums("pop", "drums.808"), parts)
    }

    private fun popBallad(): BandStyle {
        val r = rhythm("pop_ballad")
        val parts = listOf(
            PartSpec(part(PartRole.CHORD, "piano.grand", "Piano", "פסנתר", 43, 88, -2f, -0.1f), TRIAD_LOW_WIDE, main = byEnergy(
                "0 1.9 C3+G3+E4 .5; 2 1.9 G3+C4+E4 .45",
                "0 .5 C3 .55; .5 .5 G3 .45; 1 .5 C4 .48; 1.5 .5 E4 .48; 2 .5 G4 .5; 2.5 .5 E4 .45; 3 .5 C4 .45; 3.5 .5 G3 .45",
                "0 .5 C3 .55; .5 .5 G3 .45; 1 .5 C4 .48; 1.5 .5 E4 .48; 2 .5 G4 .5; 2.5 .5 E4 .45; 3 .5 C4 .45; 3.5 .5 G3 .45; 0 1.9 C5+E5 .42; 2 1.9 G4+C5 .42",
                "0 .25 C3 .55; .25 .25 G3 .45; .5 .25 C4 .45; .75 .25 E4 .45; 1 .25 G4 .48; 1.25 .25 E4 .45; 1.5 .25 C4 .45; 1.75 .25 G3 .45; " +
                    "2 .25 C3 .52; 2.25 .25 G3 .45; 2.5 .25 C4 .45; 2.75 .25 E4 .45; 3 .25 G4 .48; 3.25 .25 C5 .45; 3.5 .25 E5 .45; 3.75 .25 G4 .45; 0 3.9 C5+E5 .4")),
            PartSpec(bassPart("bass.finger", -2f), main = byEnergy(
                "0 3.9 C2 .6",
                "0 2.9 C2 .62; 3 .9 G2 .55",
                "0 1.5 C2 .65; 1.5 .45 C2 .55; 2 1.4 G2 .6; 3.5 .45 B1 .55",
                "0 .9 C2 .68; 1 .45 C2 .55; 1.5 .45 G2 .58; 2 .9 C3 .62; 3 .45 G2 .58; 3.5 .45 E2 .55")),
            PartSpec(padPart("str.slow", "Strings", "כלי קשת", -5f), PAD, main = byEnergy(
                "", "0 7.9 C4+G4 .4|", "0 3.9 E4+G4+C5 .48", "0 3.9 E4+G4+C5 .55; 0 3.9 C3 .45")),
            PartSpec(part(PartRole.PHRASE, "str.violin", "Violin", "כינור", 55, 91, -5f, 0.3f), main = byEnergy(
                "", "", "|2 .9 G4 .5; 3 .9 C5 .55", "|0 1.4 E5 .58; 1.5 .5 D5 .55; 2 1.9 C5 .58")),
        )
        val m = meta("pop.ballad", "Pop ballad", "בלדת פופ", StyleGroup.POP, r,
            descEn = "Slow ballad: flowing piano arpeggios, bass, strings joining at B and a violin line at C and D.",
            descHe = "בלדה איטית: ארפג'י פסנתר זורם, בס, כלי קשת מצטרפים ב-B וקו כינור ב-C ו-D.", tags = listOf("ballad", "slow"), feel = 120)
        return Assembler.build(m, drums("pop_ballad", "drums.acoustic"), parts)
    }

    private val TRIAD_LOW_WIDE = intArrayOf(48, 55, 64)

    private fun rock(): BandStyle {
        val r = rhythm("rock")
        val p = "C3+G3+C4"
        val parts = listOf(
            PartSpec(bassPart("bass.pick"), main = byEnergy(
                // rock: driving eighths on the root from the start, the fifth leading back
                "0 .45 C2 .8; .5 .45 C2 .6; 1 .45 C2 .65; 1.5 .45 C2 .6; 2 .45 C2 .75; 2.5 .45 C2 .6; 3 .45 G1 .65; 3.5 .45 G1 .6",
                "0 .9 C2; 1 .9 C2 .7; 2 .9 C2 .75; 3 .9 C2 .7",
                "0 .45 C2 .8; .5 .45 C2 .6; 1 .45 C2 .65; 1.5 .45 C2 .6; 2 .45 C2 .75; 2.5 .45 C2 .6; 3 .45 C2 .65; 3.5 .45 C2 .6",
                "0 .45 C2 .82; .5 .45 C2 .6; 1 .45 C3 .66; 1.5 .45 C2 .6; 2 .45 C2 .76; 2.5 .45 C2 .6; 3 .45 G2 .66; 3.5 .45 Bb1 .62")),
            PartSpec(part(PartRole.CHORD, "gtr.crunch", "Guitar", "גיטרה", 40, 76, -4f, -0.3f), POWER, main = byEnergy(
                "0 3.9 $p .6",
                "0 1.4 $p .7; 1.5 .45 $p .6; 2 1.4 $p .7; 3.5 .45 $p .6",
                "0 .4 $p .75; .5 .4 $p .55; 1 .4 $p .6; 1.5 .4 $p .55; 2 .4 $p .72; 2.5 .4 $p .55; 3 .4 $p .6; 3.5 .4 $p .55",
                "0 .4 $p .78; .5 .4 $p .58; 1 .4 G3+C4+G4 .7; 1.5 .4 $p .58; 2 .4 $p .75; 2.5 .4 $p .58; 3 .4 G3+C4+G4 .7; 3.5 .4 $p .6")),
            PartSpec(part(PartRole.PAD, "organ.rock", "Organ", "אורגן", 48, 84, -9f, 0.25f), PAD, main = byEnergy(
                "", "", "0 3.9 C4+E4+G4 .45", "0 1.9 C4+E4+G4 .5; 2 1.9 C4+E4+G4 .48")),
            PartSpec(part(PartRole.PHRASE, "gtr.lead", "Lead guitar", "גיטרה סולו", 55, 91, -5f, 0.3f), main = byEnergy(
                "", "", "",
                "|2 .5 E5 .62; 2.5 .5 D5 .6; 3 .5 C5 .62; 3.5 .5 A4 .6")),
        )
        val m = meta("rock.8beat", "Rock", "רוק", StyleGroup.ROCK, r,
            descEn = "Rock: eighth-note bass, power chords that open up from A to D, organ and a lead lick at D.",
            descHe = "רוק: בס בשמיניות, אקורדי פאוור שנפתחים מ-A ל-D, אורגן וליק סולו ב-D.", tags = listOf("rock"), feel = 90)
        return Assembler.build(m, drums("rock", "drums.rock"), parts)
    }

    private fun swing(): BandStyle {
        val r = rhythm("swing")
        val s = "E4+G4+B4"
        val gs = "E3+G3+B3"
        val parts = listOf(
            // the brush sweep: one circle of the left hand's brush per half bar (the drum kit's snare 2 on the jazz kit)
            PartSpec(part(PartRole.DRUMS, "drums.jazz", "Brushes", "מברשות", 0, 127, -3f, -0.1f), main = { c, _ ->
                (0 until (c.barQ / 2.0).toInt()).map { N(it * 2.0, 1.8, studio.nigun.rhythm.Dn.SNARE2, if (c.energy >= 2) 0.6f else 0.5f) } }),
            PartSpec(part(PartRole.BASS, "bass.upright", "Bass", "בס", 28, 60, -1f), main = byEnergy(
                // walking from the start (lighter at A): chord tones on the quarters, a chromatic approach into the next bar
                "0 .9 C2 .7; 1 .9 E2 .58; 2 .9 G2 .64; 3 .9 B1 .58|0 .9 A1 .7; 1 .9 C2 .58; 2 .9 E2 .64; 3 .9 Db2 .58",
                "0 .9 C2; 1 .9 E2; 2 .9 G2; 3 .9 A2|0 .9 C3; 1 .9 A2; 2 .9 G2; 3 .9 Db2",
                "0 .9 C2; 1 .9 D2; 2 .9 E2; 3 .9 G2|0 .9 A2; 1 .9 G2; 2 .9 E2; 3 .9 B1",
                "0 .9 C2; 1 .9 E2; 2 .9 G2; 2.5 .4 G2 .5; 3 .9 A2|0 .9 C3; 1 .9 B2; 2 .9 A2; 3 .5 G2; 3.5 .4 B1 .55")),
            PartSpec(part(PartRole.CHORD, "piano.grand", "Piano", "פסנתר", 52, 84, -4f, -0.2f), SHELL, main = byEnergy(
                "0 1.9 $s .5|",
                "0 .6 $s .6; 1.5 .5 $s .55",
                "0 .6 $s .6; 1.5 .5 $s .55; 3 .5 $s .5|.5 .5 $s .5; 2 .6 $s .58; 3.5 .5 $s .52",
                "0 .5 $s .62; 1 .3 $s .45; 1.5 .5 $s .58; 2.5 .5 $s .52; 3.5 .5 $s .55|0 .5 $s .6; 1.5 .5 $s .55; 2 .5 $s .5; 3 .5 $s .55; 3.5 .5 $s .5")),
            PartSpec(part(PartRole.CHORD, "gtr.jazz", "Guitar", "גיטרה", 50, 76, -8f, 0.3f), SHELL, main = byEnergy(
                "", "",
                "0 .4 $gs .48; 1 .4 $gs .5; 2 .4 $gs .48; 3 .4 $gs .5",
                "0 .4 $gs .5; 1 .4 $gs .56; 2 .4 $gs .5; 3 .4 $gs .56")),
            PartSpec(part(PartRole.PHRASE, "wind.sax", "Sax", "סקסופון", 55, 91, -4f, 0.25f), main = byEnergy(
                "", "",
                "|2.5 .5 G4 .55; 3 .9 E4 .58",
                "|1.5 .5 E5 .6; 2 .5 G5 .62; 2.5 .5 A5 .6; 3 .9 G5 .62")),
        )
        val m = meta("jazz.swing", "Jazz swing", "סווינג ג'אז", StyleGroup.JAZZ, r, swing = 1f,
            descEn = "Medium swing on brushes: walking bass (lighter at A), piano comping, rhythm guitar on the quarters and sax riffs.",
            descHe = "סווינג בינוני במברשות: בס מהלך (קל יותר ב-A), פסנתר מלווה, גיטרת קצב ברבעים וריפים של סקסופון.", tags = listOf("jazz", "swing", "walking bass"), feel = 135)
        return Assembler.build(m, drums("swing", "drums.jazz"), parts)
    }

    private fun bossa(): BandStyle {
        val r = rhythm("bossa")
        val c = "E4+G4+B4"
        val parts = listOf(
            PartSpec(part(PartRole.BASS, "bass.upright", "Bass", "בס", 28, 60, -2f), main = byEnergy(
                // bossa: root and fifth, the fifth anticipated on the and of two
                "0 1.4 C2 .7; 1.5 .45 G1 .55; 2 1.9 G1 .65",
                "0 1.4 C2; 1.5 .45 G1 .6; 2 1.4 G1; 3.5 .45 C2 .6",
                "0 1.4 C2; 1.5 .45 G1 .6; 2 1.4 G1; 3.5 .45 C2 .6|0 1.4 C2; 1.5 .45 G2 .6; 2 1.4 G2; 3.5 .45 C2 .6",
                "0 .9 C2; 1 .45 C2 .5; 1.5 .45 G1 .6; 2 1.4 G1; 3.5 .45 C2 .6|0 .9 C2; 1 .45 E2 .5; 1.5 .45 G2 .6; 2 1.4 G2; 3.5 .45 B1 .6")),
            PartSpec(part(PartRole.CHORD, "gtr.nylon", "Guitar", "גיטרה", 50, 79, -3f, -0.2f), SHELL, main = byEnergy(
                "0 3.9 $c .45",
                "0 .7 $c .55; 1.5 .7 $c .5; 3 .7 $c .5|1 .7 $c .5; 2.5 1.2 $c .52",
                "0 .7 $c .56; 1.5 .7 $c .5; 2 .3 $c .4; 3 .7 $c .52|1 .7 $c .52; 2 .3 $c .4; 2.5 1.2 $c .52",
                "0 .5 $c .58; .75 .5 $c .45; 1.5 .7 $c .52; 2.5 .4 $c .45; 3 .7 $c .54|.5 .4 $c .45; 1 .7 $c .54; 2 .4 $c .45; 2.5 .7 $c .54; 3.5 .4 $c .48")),
            PartSpec(padPart("str.slow", "Strings", "כלי קשת", -10f), PAD, main = byEnergy("", "", "0 7.9 C4+E4+G4 .38|", "0 3.9 C4+E4+G4 .42")),
            PartSpec(part(PartRole.PHRASE, "wind.flute", "Flute", "חליל", 60, 96, -5f, 0.3f), main = byEnergy(
                "", "",
                "|2 .9 E5 .52; 3 .9 D5 .5",
                "0 1.4 E5 .56; 1.5 .5 D5 .52; 2 1.9 C5 .55|0 .5 A4 .5; .5 .5 C5 .52; 1 .9 D5 .54; 2 1.9 E5 .56")),
        )
        val m = meta("latin.bossa", "Bossa nova", "בוסה נובה", StyleGroup.LATIN, r,
            descEn = "Bossa nova: rim-click groove, nylon guitar on the bossa syncopation, root-fifth bass and a flute at D.",
            descHe = "בוסה נובה: גרוב רים, גיטרה קלאסית בסינקופה של הבוסה, בס יסוד-קווינטה וחליל ב-D.", tags = listOf("brazil", "bossa"), feel = 115)
        // brushes and the cross-stick, as a bossa is played
        return Assembler.build(m, drums("bossa", "drums.jazz"), parts)
    }

    private fun salsa(): BandStyle {
        val r = rhythm("salsa")
        val parts = listOf(
            PartSpec(part(PartRole.BASS, "bass.upright", "Bass", "בס", 28, 60, -1f), main = byEnergy(
                // tumbao from the start: the and of two and four, no downbeat
                "1.5 1.45 C2 .7; 3 .95 G1 .65",
                "1.5 1.45 C2 .75; 3 .95 G1 .7; 3.5 .45 C2 .6",
                "0 .4 C2 .5; 1.5 1.45 C2 .75; 3 .95 G1 .7",
                "0 .4 C2 .5; 1.5 1.45 C2 .78; 3 .45 G1 .7; 3.5 .45 A1 .65")),
            PartSpec(part(PartRole.CHORD, "piano.bright", "Piano montuno", "פסנתר מונטונו", 55, 88, -3f, -0.2f), TRIAD, main = byEnergy(
                "0 .5 E4+G4+C5 .55|1 .5 E4+G4+C5 .5; 2 .5 E4+G4+C5 .5",
                ".5 .4 E4+C5 .6; 1.5 .4 E4+C5 .6; 2.5 .4 G4+E5 .6; 3.5 .4 G4+E5 .6|.5 .4 C5+E5 .6; 1.5 .4 E4+C5 .6; 2.5 .4 E4+C5 .6; 3.5 .4 G4+E5 .6",
                ".5 .4 E4+C5 .62; 1 .4 G4 .5; 1.5 .4 E4+C5 .62; 2.5 .4 G4+E5 .62; 3 .4 C5 .5; 3.5 .4 G4+E5 .62|" +
                    ".5 .4 C5+E5 .62; 1 .4 G4 .5; 1.5 .4 E4+C5 .62; 2 .4 G4 .5; 2.5 .4 E4+C5 .62; 3.5 .4 G4+E5 .62",
                "0 .4 C4+C5 .55; .5 .4 E4+C5 .65; 1 .4 G4+G5 .52; 1.5 .4 E4+C5 .65; 2.5 .4 G4+E5 .65; 3 .4 C5+C6 .52; 3.5 .4 G4+E5 .65|" +
                    ".5 .4 C5+E5 .65; 1 .4 G4+G5 .52; 1.5 .4 E4+C5 .65; 2 .4 G4 .52; 2.5 .4 E4+C5 .65; 3 .4 C5 .5; 3.5 .4 G4+E5 .65")),
            PartSpec(part(PartRole.PHRASE, "wind.brass", "Brass", "כלי נשיפה", 55, 91, -4f, 0.25f), main = byEnergy(
                "", "",
                "|2.5 .4 E5 .62; 3 .4 G5 .64; 3.5 .9 E5 .62",
                "0 .4 C5 .64; .5 .4 E5 .62; 1.5 .4 G5 .66; 2.5 .9 E5 .64|.5 .4 D5 .62; 1 .4 E5 .62; 2 .4 G5 .66; 2.5 1 A5 .66")),
        )
        val m = meta("latin.salsa", "Salsa", "סלסה", StyleGroup.LATIN, r,
            descEn = "Salsa on son clave 3-2: tumbao bass, piano montuno, congas and cowbell, mambo brass at C and D.",
            descHe = "סלסה על קלאבה 3-2: בס טומבאו, פסנתר מונטונו, קונגות ופעמון, כלי נשיפה של מאמבו ב-C ו-D.", tags = listOf("cuba", "salsa", "clave"), feel = 105)
        return Assembler.build(m, drums("salsa", "drums.world"), parts)
    }

    private fun house(): BandStyle {
        val r = rhythm("house")
        val st = "E4+G4+C5"
        val parts = listOf(
            PartSpec(part(PartRole.BASS, "bass.synth", "Bass", "בס", 28, 60, -1f), main = byEnergy(
                ".5 .4 C2; 2.5 .4 C2",
                ".5 .4 C2; 1.5 .4 C2; 2.5 .4 C2; 3.5 .4 C2",
                ".5 .4 C2; 1.5 .4 C3 .7; 2.5 .4 C2; 3.5 .4 C3 .7",
                ".25 .2 C2 .6; .5 .2 C2; .75 .2 C2 .6; 1.25 .2 C2 .6; 1.5 .2 C3 .7; 1.75 .2 C2 .6; 2.25 .2 C2 .6; 2.5 .2 C2; 2.75 .2 C2 .6; 3.25 .2 C2 .6; 3.5 .2 C3 .7; 3.75 .2 C2 .6")),
            PartSpec(part(PartRole.CHORD, "synth.stab", "Stabs", "סטאבים", 52, 84, -6f, -0.2f), TRIAD, main = byEnergy(
                "",
                "1.5 .3 $st .6; 3.5 .3 $st .6",
                ".5 .25 $st .6; 1.5 .25 $st .6; 2.5 .25 $st .6; 3.5 .25 $st .6",
                ".5 .25 $st .62; 1.5 .25 $st .62; 1.75 .2 $st .5; 2.5 .25 $st .62; 3.25 .2 $st .5; 3.5 .25 $st .62")),
            PartSpec(padPart("pad.warm", db = -9f), PAD, main = Gen.pad(PAD, 0.45f)),
            PartSpec(part(PartRole.PHRASE, "synth.pluck", "Arp", "ארפג'יו", 60, 96, -8f, 0.25f), main = byEnergy(
                "", "",
                "0 .25 C5 .5; .5 .25 G4 .45; 1 .25 E5 .5; 1.5 .25 G4 .45; 2 .25 C5 .5; 2.5 .25 G4 .45; 3 .25 E5 .5; 3.5 .25 D5 .45",
                "0 .2 C5 .52; .25 .2 G4 .45; .5 .2 E5 .5; .75 .2 G5 .48; 1 .2 C5 .52; 1.25 .2 G4 .45; 1.5 .2 E5 .5; 1.75 .2 G5 .48; " +
                    "2 .2 D5 .52; 2.25 .2 G4 .45; 2.5 .2 E5 .5; 2.75 .2 G5 .48; 3 .2 C6 .52; 3.25 .2 G5 .45; 3.5 .2 E5 .5; 3.75 .2 D5 .48")),
        )
        val m = meta("dance.house", "Electronic / house", "אלקטרוני / האוס", StyleGroup.DANCE, r,
            descEn = "Four-on-the-floor house: offbeat synth bass, chord stabs, a warm pad and a plucked arpeggio at C and D.",
            descHe = "האוס ארבע ברצפה: בס סינתי על ההקשות, סטאבים, משטח חם וארפג'יו פלאק ב-C ו-D.", tags = listOf("house", "edm", "dance"), feel = 35)
        return Assembler.build(m, drums("house", "drums.909"), parts)
    }

    private fun reggae(): BandStyle {
        val r = rhythm("one_drop")
        val sk = "E4+G4+C5"
        val ob = "C4+E4+G4"
        val parts = listOf(
            PartSpec(bassPart("bass.finger"), main = byEnergy(
                ".5 .9 C2 .7; 2 1.4 C2 .7",
                "0 .75 C2 .75; 1 .4 C2 .6; 1.5 .4 E2 .65; 2.5 .9 G2 .7; 3.5 .4 A2 .6",
                "0 .75 C2 .75; 1 .4 C2 .6; 1.5 .4 E2 .65; 2.5 .9 G2 .7; 3.5 .4 A2 .6|0 .75 C2 .75; 1 .4 C2 .6; 1.5 .4 E2 .65; 2 .4 G2 .6; 2.5 .4 A2 .62; 3 .9 G2 .65",
                "0 .5 C2 .78; .5 .4 C2 .55; 1 .4 C2 .6; 1.5 .4 E2 .65; 2 .4 G2 .6; 2.5 .9 G2 .7; 3.5 .4 A2 .62|0 .5 C2 .78; 1 .4 C3 .6; 1.5 .4 B2 .6; 2 .4 G2 .62; 2.5 .4 E2 .6; 3 .9 D2 .62")),
            PartSpec(part(PartRole.CHORD, "gtr.mute", "Skank guitar", "גיטרת סקאנק", 55, 84, -5f, 0.3f), TRIAD, main = byEnergy(
                "1 .25 $sk .6; 3 .25 $sk .6",
                "1 .25 $sk .62; 3 .25 $sk .62",
                "1 .25 $sk .64; 1.5 .2 $sk .4; 3 .25 $sk .64; 3.5 .2 $sk .4",
                ".5 .2 $sk .45; 1 .25 $sk .66; 1.5 .2 $sk .45; 2.5 .2 $sk .45; 3 .25 $sk .66; 3.5 .2 $sk .45")),
            PartSpec(part(PartRole.CHORD, "organ.reggae", "Organ bubble", "אורגן באבל", 48, 79, -8f, -0.3f), TRIAD_LOW_ORG, main = byEnergy(
                "", "1 1.9 $ob .38",
                ".5 .2 $ob .42; .75 .2 $ob .35; 2.5 .2 $ob .42; 2.75 .2 $ob .35",
                ".5 .2 $ob .45; .75 .2 $ob .38; 1.5 .2 $ob .45; 1.75 .2 $ob .38; 2.5 .2 $ob .45; 2.75 .2 $ob .38; 3.5 .2 $ob .45; 3.75 .2 $ob .38")),
            PartSpec(part(PartRole.PHRASE, "wind.melodica", "Melodica", "מלודיקה", 60, 91, -6f, 0.2f), main = byEnergy(
                "", "", "", "|2 .5 G4 .55; 2.5 .5 A4 .55; 3 .9 C5 .58")),
        )
        val m = meta("world.reggae", "Reggae one drop", "רגאיי וואן דרופ", StyleGroup.WORLD, r,
            descEn = "One drop: the kick on three, melodic bass, skank guitar on two and four and the organ bubble.",
            descHe = "וואן דרופ: הבס-תוף על שלוש, בס מלודי, גיטרת סקאנק על שתיים וארבע ובועות אורגן.", tags = listOf("reggae", "jamaica"), feel = 150)
        // reggae: the tight, high-tuned kit with its rim clicks
        return Assembler.build(m, drums("one_drop", "drums.tight"), parts)
    }

    private val TRIAD_LOW_ORG = intArrayOf(60, 64, 67)

    private fun country(): BandStyle {
        val r = rhythm("country_two_step")
        val g = "C3+G3+C4+E4+G4"
        val gu = "G3+C4+E4"
        val parts = listOf(
            PartSpec(bassPart("bass.upright"), main = byEnergy(
                // the country two-beat: root on one, fifth on three, a walk-up into the next bar
                "0 .9 C2; 2 .9 G1; 3 .45 A1 .55; 3.5 .45 B1 .6|0 .9 C2; 2 .9 G2 .7",
                "0 .9 C2; 2 .9 G1|0 .9 C2; 2 .9 G1; 3 .9 E2 .6",
                "0 .9 C2; 2 .9 G1; 3 .45 A1 .62; 3.5 .45 B1 .65",
                "0 .9 C2; 1.5 .4 C2 .55; 2 .9 G1; 3 .45 A1 .62; 3.5 .45 B1 .65")),
            PartSpec(part(PartRole.CHORD, "gtr.steel", "Acoustic guitar", "גיטרה אקוסטית", 43, 84, -3f, -0.25f), GTR, main = byEnergy(
                "0 1.9 $g .5; 2 1.9 $g .48",
                "0 .9 C3 .55; 1 .4 $gu .55; 2 .9 G2+G3 .5; 3 .4 $gu .55",
                "0 .9 C3 .55; 1 .4 $gu .56; 1.5 .4 $gu .45; 2 .9 G2+G3 .5; 3 .4 $gu .56; 3.5 .4 $gu .45",
                "0 .45 $g .6; 1 .45 $g .55; 1.5 .2 $gu .42; 1.75 .2 $gu .42; 2 .45 $g .58; 2.5 .45 $gu .45; 3 .45 $g .55; 3.5 .45 $gu .45")),
            PartSpec(part(PartRole.PHRASE, "str.fiddle", "Fiddle", "כינור כפרי", 55, 91, -4f, 0.3f), main = byEnergy(
                "", "",
                "|2 .5 C5 .55; 2.5 .5 D5 .55; 3 .9 E5 .58",
                "0 .5 G4 .58; .5 .5 A4 .56; 1 .5 C5 .58; 1.5 .5 D5 .56; 2 .9 E5 .6; 3 .5 D5 .56; 3.5 .5 C5 .56|0 1.9 E5 .6; 2 .5 D5 .56; 2.5 .5 C5 .56; 3 .9 A4 .56")),
        )
        val m = meta("folk.country", "Country / folk", "קאנטרי / פולק", StyleGroup.ISRAELI, r,
            descEn = "Country two-step: boom-chick bass and acoustic guitar with walk-ups, fiddle fills at C and D.",
            descHe = "קאנטרי שתי-צעד: בס וגיטרה אקוסטית בבום-צ'יק עם עליות, מילויי כינור ב-C ו-D.", tags = listOf("country", "folk"))
        return Assembler.build(m, drums("country_two_step", "drums.acoustic"), parts)
    }
}
