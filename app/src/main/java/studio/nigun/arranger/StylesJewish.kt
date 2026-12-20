package studio.nigun.arranger

import studio.nigun.arranger.Gen.byEnergy
import studio.nigun.arranger.StyleContent.ACC
import studio.nigun.arranger.StyleContent.PAD
import studio.nigun.arranger.StyleContent.TRIAD
import studio.nigun.arranger.StyleContent.drums
import studio.nigun.arranger.StyleContent.meta
import studio.nigun.arranger.StyleContent.rhythm

/**
 * Hasidic wedding band, klezmer and Israeli dances. The accordion plays the afterbeats (oom-pah),
 * the bass the beats with walk-ups into the next chord, the clarinet answers with krekhts-like
 * phrases (a quick grace from above that falls onto the note, written as real notes).
 */
internal object Jewish {
    private fun bass(preset: String = "klezmer.bass") = part(PartRole.BASS, preset, "Bass", "בס", 28, 60, -1f)
    private fun accordion(preset: String = "klezmer.accordion") = part(PartRole.CHORD, preset, "Accordion", "אקורדיון", 52, 81, -3f, -0.25f)
    private fun clarinet() = part(PartRole.PHRASE, "klezmer.clarinet", "Clarinet", "קלרינט", 55, 91, -2f, 0.25f)
    private fun strings(preset: String = "str.ensemble") = part(PartRole.PAD, preset, "Strings", "כלי קשת", 48, 84, -8f, 0.1f)

    fun all(): List<BandStyle> = listOf(wedding(), freylekhs(), bulgar(), hora(), waltz(), slowNigun(), slowNigunRubato())

    /** Hasidic wedding: two-step on the wedding kit, offbeat accordion, clarinet and trumpet. */
    private fun wedding(): BandStyle {
        val r = rhythm("hasidic_two_step")
        val parts = listOf(
            PartSpec(bass(), main = byEnergy(
                // the wedding bass bounces short on one and three, the fifth and the third answering
                "0 .7 C2; 2 .7 G1|0 .7 C2; 2 .7 E2",
                "0 .8 C2; 2 .8 G1|0 .8 C2; 2 .8 E2",
                "0 .8 C2; 2 .8 G1; 3 .4 A1 .65; 3.5 .4 B1 .7|0 .8 C2; 2 .8 G1; 3 .8 G1 .6",
                "0 .8 C2; 1 .8 E2 .7; 2 .8 G1; 3 .8 B1 .7|0 .8 C2; 1 .8 G2 .7; 2 .8 E2; 3 .4 D2 .65; 3.5 .4 B1 .7")),
            PartSpec(accordion(), ACC, main = byEnergy(
                "1 .4 G4+C5+E5 .6; 3 .4 G4+C5+E5 .6",
                ".5 .3 G4+C5+E5 .6; 1.5 .3 G4+C5+E5 .6; 2.5 .3 G4+C5+E5 .6; 3.5 .3 G4+C5+E5 .6",
                ".5 .3 G4+C5+E5 .6; 1 .3 G4+C5+E5 .5; 1.5 .3 G4+C5+E5 .62; 2.5 .3 G4+C5+E5 .6; 3 .3 G4+C5+E5 .5; 3.5 .3 G4+C5+E5 .62",
                "0 .3 G4+C5+E5 .5; .5 .3 G4+C5+E5 .66; 1 .3 G4+C5+E5 .5; 1.5 .3 G4+C5+E5 .66; 2 .3 G4+C5+E5 .5; 2.5 .3 G4+C5+E5 .66; 3 .3 G4+C5+E5 .5; 3.5 .3 G4+C5+E5 .66")),
            PartSpec(strings(), PAD, main = byEnergy("", "0 7.9 C4+E4+G4 .4|", "0 3.9 C4+E4+G4 .45", "0 3.9 C4+E4+G4+C5 .5")),
            PartSpec(clarinet(), main = byEnergy(
                "",
                "|2 .5 E5 .6; 2.5 .5 D5 .6; 3 .9 C5 .65",
                // krekhts: a grace from above falling onto the note
                "0 .08 F5 .45; .08 .9 E5 .68; 1 .5 D5 .6; 1.5 .5 C5 .6; 2 1.9 E5 .65|0 .5 G5 .65; .5 .5 F5 .6; 1 .5 E5 .6; 1.5 .5 D5 .6; 2 .08 D5 .45; 2.08 1.8 C5 .68",
                "0 .5 C5 .65; .5 .5 D5 .6; 1 .5 E5 .62; 1.5 .5 F5 .62; 2 .5 G5 .68; 2.5 .5 F5 .6; 3 .5 E5 .62; 3.5 .5 D5 .6|" +
                    "0 .5 E5 .65; .5 .5 C5 .6; 1 .5 D5 .62; 1.5 .5 B4 .6; 2 .08 D5 .45; 2.08 1.4 C5 .7; 3.5 .5 G4 .6")),
            PartSpec(part(PartRole.PHRASE, "klezmer.trumpet", "Trumpet", "חצוצרה", 55, 86, -5f, -0.3f), main = byEnergy(
                "", "", "",
                "|0 .5 G4 .6; .5 .5 C5 .62; 1 1 E5 .66; 2 1.9 G5 .68")),
        )
        val m = meta("hasidic.wedding", "Hasidic wedding", "חתונה חסידית", StyleGroup.HASIDIC, r,
            descEn = "The wedding band: two-step on the kit, bass on the beats, accordion on the offbeats, clarinet answers and a trumpet call at D.",
            descHe = "תזמורת החתונה: שתי-צעד בתופים, בס על הפעמות, אקורדיון על ההקשות, תשובות קלרינט וקריאת חצוצרה ב-D.",
            tags = listOf("wedding", "simcha", "freylekhs"), feel = 80)
        // the wedding drummer's poyk (bass drum with its plate) in the kit: on one and three, the plate on two and four from B
        return Assembler.build(m, drums("hasidic_two_step", "drums.wedding", add = { i ->
            mapOf(studio.nigun.rhythm.Dn.POYK to "X-------x-------") + (if (i >= 1) mapOf(studio.nigun.rhythm.Dn.POYK_CYMBAL to "----o-------o---") else emptyMap())
        }), parts)
    }

    /** Freylekhs in 2/4 on poyk and snare. */
    private fun freylekhs(): BandStyle {
        val r = rhythm("freylekhs")
        val parts = listOf(
            PartSpec(bass(), main = byEnergy(
                // the freylekhs' oom-pah from the start: root on one, the fifth (then the third) on two
                "0 .45 C2; 1 .45 G1 .65|0 .45 C2; 1 .45 E2 .65",
                "0 .8 C2; 1 .8 G1",
                "0 .8 C2; 1 .8 G1|0 .8 C2; 1 .4 A1 .65; 1.5 .4 B1 .7",
                "0 .4 C2; .5 .4 E2 .6; 1 .4 G2; 1.5 .4 E2 .6|0 .4 C2; .5 .4 G1 .6; 1 .4 A1; 1.5 .4 B1 .65")),
            PartSpec(accordion(), ACC, main = byEnergy(
                ".5 .3 G4+C5+E5 .55",
                ".5 .3 G4+C5+E5 .6; 1.5 .3 G4+C5+E5 .6",
                ".5 .3 G4+C5+E5 .62; 1 .2 G4+C5+E5 .45; 1.5 .3 G4+C5+E5 .62",
                "0 .2 G4+C5+E5 .45; .5 .3 G4+C5+E5 .65; 1 .2 G4+C5+E5 .45; 1.5 .3 G4+C5+E5 .65")),
            PartSpec(clarinet(), main = byEnergy(
                "",
                "|0 .5 E5 .6; .5 .5 D5 .6; 1 .9 C5 .65",
                "0 .25 C5 .6; .25 .25 D5 .6; .5 .5 E5 .65; 1 .5 G5 .65; 1.5 .5 E5 .6|0 .08 F5 .45; .08 .4 E5 .62; .5 .5 D5 .6; 1 .9 C5 .65",
                "0 .25 C5 .62; .25 .25 D5 .6; .5 .25 E5 .62; .75 .25 F5 .6; 1 .25 G5 .66; 1.25 .25 F5 .6; 1.5 .25 E5 .62; 1.75 .25 D5 .6|" +
                    "0 .25 E5 .64; .25 .25 D5 .6; .5 .25 C5 .62; .75 .25 B4 .6; 1 .5 C5 .66; 1.5 .5 G4 .6")),
            PartSpec(part(PartRole.PHRASE, "klezmer.violin", "Violin", "כינור", 55, 91, -4f, -0.25f), main = byEnergy(
                "", "", "0 1.9 G4 .5|0 1.9 E4 .5", "0 .5 A4 .55; .5 .5 B4 .55; 1 .5 C5 .58; 1.5 .5 B4 .55|0 .5 C5 .58; .5 .5 B4 .55; 1 .9 G4 .58")),
        )
        val m = meta("hasidic.freylekhs", "Freylekhs", "פריילך", StyleGroup.HASIDIC, r,
            descEn = "Klezmer freylekhs in 2/4: poyk and snare, oom-pah bass and accordion, clarinet and violin.",
            descHe = "פריילך כליזמרי ב-2/4: פויק וסנר, בס ואקורדיון באום-פה, קלרינט וכינור.", tags = listOf("klezmer", "wedding"), feel = 90)
        return Assembler.build(m, drums("freylekhs", "klezmer.drums"), parts)
    }

    /** Bulgar: 3+3+2 accents across the bar. */
    private fun bulgar(): BandStyle {
        val r = rhythm("bulgar")
        val v = ACC
        val parts = listOf(
            PartSpec(bass(), main = byEnergy(
                // the bass takes the 3+3+2 from Main A on
                "0 1.4 C2; 1.5 1.4 C2 .7; 3 .9 G1|0 1.4 C2; 1.5 1.4 G1 .7; 3 .9 C2",
                "0 1.4 C2; 1.5 1.4 C2 .7; 3 .9 G1",
                "0 1.4 C2; 1.5 1.4 G1 .7; 3 .9 C2|0 1.4 C2; 1.5 1.4 G1 .7; 3 .4 A1 .65; 3.5 .4 B1 .7",
                "0 .9 C2; 1 .4 E2 .6; 1.5 .9 G2 .7; 2.5 .4 E2 .6; 3 .4 C2; 3.5 .4 B1 .65")),
            PartSpec(accordion(), v, main = byEnergy(
                "0 .4 G4+C5+E5 .5; 1.5 .4 G4+C5+E5 .62; 3 .4 G4+C5+E5 .62",
                "0 .4 G4+C5+E5 .5; 1 .3 G4+C5+E5 .45; 1.5 .4 G4+C5+E5 .65; 2.5 .3 G4+C5+E5 .45; 3 .4 G4+C5+E5 .65",
                "0 .4 G4+C5+E5 .5; 1 .3 G4+C5+E5 .45; 1.5 .4 G4+C5+E5 .66; 2.5 .3 G4+C5+E5 .45; 3 .4 G4+C5+E5 .66; 3.5 .3 G4+C5+E5 .45",
                "0 .3 G4+C5+E5 .66; .5 .3 G4+C5+E5 .45; 1 .3 G4+C5+E5 .45; 1.5 .3 G4+C5+E5 .66; 2 .3 G4+C5+E5 .45; 2.5 .3 G4+C5+E5 .45; 3 .3 G4+C5+E5 .66; 3.5 .3 G4+C5+E5 .5")),
            PartSpec(clarinet(), main = byEnergy(
                "",
                "|2 .5 E5 .6; 2.5 .5 D5 .6; 3 .9 C5 .65",
                "0 1.4 E5 .62; 1.5 1.4 D5 .6; 3 .9 C5 .62|0 .5 G4 .58; .5 .5 A4 .58; 1 .5 B4 .6; 1.5 .5 C5 .62; 2 .08 E5 .45; 2.08 1.8 D5 .64",
                "0 .5 C5 .64; .5 .5 E5 .6; 1 .5 G5 .64; 1.5 .5 F5 .66; 2 .5 E5 .6; 2.5 .5 D5 .6; 3 .5 E5 .66; 3.5 .5 C5 .6|" +
                    "0 .5 D5 .64; .5 .5 B4 .6; 1 .5 G4 .6; 1.5 .5 A4 .64; 2 .5 B4 .6; 2.5 .5 C5 .6; 3 .08 E5 .45; 3.08 .8 D5 .64")),
            PartSpec(part(PartRole.PHRASE, "klezmer.trombone", "Trombone", "טרומבון", 40, 72, -5f, -0.3f), main = byEnergy(
                "", "", "0 3.9 E3 .45|0 3.9 D3 .45",
                "0 1.4 C4 .55; 1.5 1.4 B3 .52; 3 .9 A3 .52|0 1.4 G3 .55; 1.5 1.4 A3 .52; 3 .9 B3 .52")),
        )
        val m = meta("klezmer.bulgar", "Klezmer bulgar", "בולגר כליזמר", StyleGroup.HASIDIC, r,
            descEn = "Bulgar with its 3+3+2 accents in drums, bass and accordion; clarinet lead and trombone counter-line.",
            descHe = "בולגר עם הדגשות 3+3+2 בתופים, בבס ובאקורדיון; קלרינט מוביל וקו נגדי של טרומבון.", tags = listOf("klezmer", "bulgar", "3+3+2"))
        return Assembler.build(m, drums("bulgar", "klezmer.drums"), parts)
    }

    /** Israeli hora. */
    private fun hora(): BandStyle {
        val r = rhythm("hora_israeli")
        val parts = listOf(
            PartSpec(bass("bass.finger"), main = byEnergy(
                // the hora's steady quarters: root and fifth on every beat
                "0 .9 C2; 1 .9 G1 .6; 2 .9 C2 .75; 3 .9 G1 .6|0 .9 C2; 1 .9 E2 .6; 2 .9 G1 .75; 3 .9 E2 .6",
                "0 .9 C2; 2 .9 G1|0 .9 C2; 2 .9 E2",
                "0 .9 C2; 2 .9 G1; 3 .45 A1 .65|0 .9 C2; 2 .9 G1; 3 .45 A1 .65; 3.5 .45 B1 .7",
                "0 .9 C2; 1 .9 E2 .7; 2 .9 G2; 3 .9 E2 .7|0 .9 C2; 1 .9 G1 .7; 2 .9 A1; 3 .9 B1 .7")),
            PartSpec(accordion("wind.accordion"), ACC, main = byEnergy(
                "1 .4 G4+C5+E5 .6; 3 .4 G4+C5+E5 .6",
                "1 .4 G4+C5+E5 .62; 2.5 .3 G4+C5+E5 .45; 3 .4 G4+C5+E5 .62",
                ".5 .3 G4+C5+E5 .45; 1 .4 G4+C5+E5 .64; 1.5 .3 G4+C5+E5 .45; 2.5 .3 G4+C5+E5 .45; 3 .4 G4+C5+E5 .64; 3.5 .3 G4+C5+E5 .45",
                "0 .3 G4+C5+E5 .5; .5 .3 G4+C5+E5 .5; 1 .4 G4+C5+E5 .68; 1.5 .3 G4+C5+E5 .5; 2 .3 G4+C5+E5 .5; 2.5 .3 G4+C5+E5 .5; 3 .4 G4+C5+E5 .68; 3.5 .3 G4+C5+E5 .5")),
            PartSpec(part(PartRole.CHORD, "world.mandolin", "Mandolin", "מנדולינה", 55, 84, -6f, 0.3f), TRIAD, main = byEnergy(
                "", "",
                "0 .2 E4+G4+C5 .5; .25 .2 E4+G4+C5 .4; .5 .2 E4+G4+C5 .45; .75 .2 E4+G4+C5 .4",
                "0 .2 E4+G4+C5 .55; .25 .2 E4+G4+C5 .42; .5 .2 E4+G4+C5 .48; .75 .2 E4+G4+C5 .42; 2 .2 E4+G4+C5 .55; 2.25 .2 E4+G4+C5 .42; 2.5 .2 E4+G4+C5 .48; 2.75 .2 E4+G4+C5 .42")),
            PartSpec(clarinet(), main = byEnergy(
                "", "",
                "|2 .5 E5 .6; 2.5 .5 F5 .6; 3 .9 E5 .64",
                "0 .5 E5 .64; .5 .5 F5 .6; 1 .9 E5 .64; 2 .5 D5 .6; 2.5 .5 E5 .6; 3 .9 D5 .62|0 .5 C5 .62; .5 .5 D5 .6; 1 .9 C5 .62; 2 1.9 G4 .6")),
        )
        val m = meta("israeli.hora", "Hora", "הורה", StyleGroup.ISRAELI, r,
            descEn = "Israeli circle-dance hora: oom-pah bass and accordion, mandolin tremolo and clarinet as the band lifts.",
            descHe = "הורה של מעגל ריקוד: בס ואקורדיון באום-פה, טרמולו מנדולינה וקלרינט כשהלהקה עולה.", tags = listOf("israeli", "folk dance"))
        return Assembler.build(m, drums("hora_israeli", "drums.acoustic"), parts)
    }

    /** Wedding waltz in 3/4. */
    private fun waltz(): BandStyle {
        val r = rhythm("klezmer_waltz")
        val parts = listOf(
            PartSpec(bass(), main = byEnergy(
                // oom-pah-pah: the bass on one, short, root then fifth
                "0 .9 C2|0 .9 G1",
                "0 .9 C2|0 .9 G1; 2 .9 B1 .6",
                "0 .9 C2; 2 .9 E2 .65|0 .9 G1; 2 .9 B1 .65",
                "0 .9 C2; 1 .9 E2 .62; 2 .9 G2 .65|0 .9 C3; 1 .9 G2 .62; 2 .9 E2 .65")),
            PartSpec(accordion(), ACC, main = byEnergy(
                "1 1.9 G4+C5+E5 .5",
                "1 .4 G4+C5+E5 .6; 2 .4 G4+C5+E5 .55",
                "1 .4 G4+C5+E5 .6; 1.5 .3 G4+C5+E5 .42; 2 .4 G4+C5+E5 .55",
                "1 .4 G4+C5+E5 .62; 1.5 .3 G4+C5+E5 .45; 2 .4 G4+C5+E5 .58; 2.5 .3 G4+C5+E5 .45")),
            PartSpec(strings(), PAD, main = byEnergy("0 5.9 C4+E4+G4 .4|", "0 5.9 C4+E4+G4 .42|", "0 2.9 C4+E4+G4 .45", "0 2.9 C4+E4+G4+C5 .5")),
            PartSpec(part(PartRole.PHRASE, "klezmer.violin", "Violin", "כינור", 55, 91, -2f, 0.25f), main = byEnergy(
                "", "",
                "0 .9 E5 .6; 1 .9 G5 .6; 2 .9 E5 .58|0 1.9 C5 .6; 2 .9 G4 .58",
                "0 .5 C5 .62; .5 .5 D5 .6; 1 .9 E5 .64; 2 .9 G5 .64|0 1.4 E5 .64; 1.5 .5 D5 .6; 2 .9 C5 .62")),
        )
        val m = meta("hasidic.waltz", "Waltz", "ואלס", StyleGroup.HASIDIC, r,
            descEn = "Wedding waltz in 3/4: bass on one, accordion on two and three, strings and a singing violin.",
            descHe = "ואלס חתונות ב-3/4: בס על אחת, אקורדיון על שתיים ושלוש, כלי קשת וכינור שר.", tags = listOf("waltz", "wedding"), feel = 110)
        return Assembler.build(m, drums("klezmer_waltz", "drums.wedding"), parts)
    }

    /** Slow nigun in 3/4 with a soft groove. */
    private fun slowNigun(): BandStyle {
        val r = rhythm("slow_nigun_34")
        val parts = listOf(
            PartSpec(part(PartRole.CHORD, "piano.grand", "Piano", "פסנתר", 43, 88, -2f, -0.15f), intArrayOf(55, 60, 64), main = byEnergy(
                "0 2.9 C3+G3+E4 .45",
                "0 .5 C3 .5; .5 .5 G3 .45; 1 .5 C4 .45; 1.5 .5 E4 .45; 2 .9 G4 .45",
                "0 .5 C3 .52; .5 .5 G3 .46; 1 .5 E4 .48; 1.5 .5 G4 .46; 2 .5 C5 .48; 2.5 .5 G4 .45",
                "0 .5 C3 .55; .5 .5 G3 .48; 1 .5 E4 .5; 1.5 .5 G4 .48; 2 .5 C5 .5; 2.5 .5 G4 .46; 0 2.9 E5 .4")),
            PartSpec(part(PartRole.BASS, "bass.upright", "Bass", "בס", 28, 60, -2f), main = byEnergy(
                // held, sung: the root, then the third falling to the fifth below
                "0 2.9 C2|0 1.9 E2 .6; 2 .9 G1 .55", "0 2.9 C2|0 2.9 G1", "0 1.9 C2; 2 .9 G1", "0 .9 C2; 1 .9 E2 .6; 2 .9 G2 .62")),
            PartSpec(strings("str.slow"), PAD, main = byEnergy("", "0 5.9 C4+E4+G4 .4|", "0 2.9 C4+E4+G4 .45", "0 2.9 C4+E4+G4+C5 .5")),
            PartSpec(part(PartRole.PHRASE, "klezmer.violin", "Violin", "כינור", 55, 91, -3f, 0.25f), main = byEnergy(
                "", "",
                "|0 .9 E5 .55; 1 .9 D5 .52; 2 .9 C5 .55",
                "0 1.4 G5 .58; 1.5 .5 F5 .54; 2 .9 E5 .56|0 .9 D5 .55; 1 .5 E5 .52; 1.5 .5 D5 .52; 2 .9 C5 .56")),
        )
        val m = meta("hasidic.slow_nigun", "Slow nigun 3/4", "ניגון איטי 3/4", StyleGroup.HASIDIC, r,
            descEn = "A slow nigun in 3/4: piano arpeggios, bowed bass, strings and a violin answering, the drums barely there.",
            descHe = "ניגון איטי ב-3/4: ארפג'ים בפסנתר, בס, כלי קשת וכינור שעונה, והתופים כמעט לא שם.", tags = listOf("nigun", "slow", "kumzitz"), feel = 140)
        // brushes: a slow nigun's drummer plays them, not sticks
        return Assembler.build(m, drums("slow_nigun_34", "drums.jazz", db = -4f), parts)
    }

    /**
     * Rubato slow nigun: no drums and no clock. The band holds the chords the left hand plays (pad
     * and bass only), so the melody can breathe freely, as a nigun is sung.
     */
    private fun slowNigunRubato(): BandStyle {
        val parts = listOf(
            PartSpec(part(PartRole.PAD, "str.slow", "Strings", "כלי קשת", 43, 84, -3f), PAD, main = byEnergy(
                "0 7.9 C4+E4+G4 .45|",
                "0 3.9 C4+E4+G4 .5",
                "0 3.9 C4+E4+G4 .5; 2 1.9 C5 .4",
                "0 3.9 G3+C4+E4+G4 .55; 2 1.9 C5 .45")),
            PartSpec(part(PartRole.BASS, "str.contrabass", "Bass", "בס", 28, 60, -4f), main = byEnergy(
                "0 7.9 C2 .5|", "0 3.9 C2 .55", "0 1.9 C2 .55; 2 1.9 G1 .5", "0 1.9 C2 .58; 2 1.9 G1 .52|0 1.9 C2 .58; 2 .9 G1 .52; 3 .9 B1 .5")),
        )
        val m = StyleMeta("hasidic.slow_nigun_rubato", "Slow nigun (rubato)", "ניגון איטי (רובאטו)", StyleGroup.HASIDIC,
            60, 40, 84, 4, 4, rubato = true,
            descEn = "Free time, no drums: strings and bass hold every chord you play, so the nigun breathes at its own pace.",
            descHe = "בלי קצב ובלי תופים: כלי קשת ובס מחזיקים כל אקורד שתנגנו, והניגון נושם בקצב שלו.", tags = listOf("nigun", "rubato", "free time"))
        return Assembler.build(m, null, parts)
    }
}
