package studio.nigun.model

import studio.nigun.model.TuningSchool.EGYPTIAN
import studio.nigun.model.TuningSchool.IRAQI
import studio.nigun.model.TuningSchool.LEVANTINE
import studio.nigun.model.TuningSchool.TURKISH

/**
 * The maqam library: ajnas with cents per tuning school, and maqamat built from them.
 *
 * How the numbers were made (full tables and comparison with the sources in docs/MAQAMAT.md, written by
 * MaqamDocTest):
 *  - LEVANTINE: MaqamWorld (Johnny Farraj and Sami Abu Shumays, maqamworld.com, pages fetched 2026-12-20).
 *    Each MaqamWorld maqam and jins page plays its notes at stated frequencies (C4 = 260.74 Hz, A4 = 440 Hz,
 *    neutral notes "variable", Hijaz steps "tuned up/down"); the cents below are computed from those Hz.
 *  - TURKISH: the Arel-Ezgi-Uzdilek (AEU) system, 53 Holdrian commas per octave (22.64 c each); comma
 *    positions from the AEU table (as reproduced in Wikipedia "Turkish makam"). AEU is the written
 *    theory; Turkish players often play segah/eviç lower than AEU [noted in the docs].
 *  - EGYPTIAN [uncertain]: the 24-tone norm adopted for notation at the Cairo Congress (1932) for the
 *    neutral steps, with Scott Marcus's observation (Arab Music Theory in the Modern Period, UCLA 1989;
 *    "The Interface between Theory and Practice: Intonation in Arab Music", Asian Music 24/2, 1993) that
 *    the neutral second of Bayati is played lower than the one in Rast. No measured table was available
 *    to us; other steps are the Levantine ones.
 *  - IRAQI [uncertain]: no measured table was available to us. The neutral steps are placed between the
 *    Levantine and the Turkish ones, after the common description of Iraqi (and Aleppine) intonation as
 *    closer to the Turkish (a higher sikah). Treat as a starting point and tune by ear.
 *  - Saba is cross-checked with Habib Hassan Touma, The Music of the Arabs (1996), p. 45: D-E½♭ and E½♭-F
 *    are two medium seconds of about 160 and 140 c, F-G♭ a minor second of about 95 c.
 *
 * A maqam's degrees come from its ajnas: each jins is placed with its tonic on a degree; a degree takes
 * its cents from the first jins that reaches it (the lower jins keeps its own notes where an upper one
 * overlaps it). A degree no jins reaches is given explicitly with its source ([fixed]).
 */
internal object MaqamContent {
    private fun aeu(vararg commas: Int): List<Float> = commas.map { it * 1200f / 53f }
    private fun l(vararg c: Double): List<Float> = c.map { it.toFloat() }

    private fun jins(id: String, en: String, ar: String, he: String, semis: List<Int>, lev: List<Float>, tur: List<Float>,
                     egy: List<Float> = lev, irq: List<Float> = lev, note: String = "") =
        JinsSpec(id, en, ar, he, semis, mapOf(LEVANTINE to lev, EGYPTIAN to egy, IRAQI to irq, TURKISH to tur), note)

    private val JINS: List<JinsSpec> = listOf(
        jins("rast", "Rast", "راست", "ראסט", listOf(0, 2, 4, 5, 7), l(0.0, 203.9, 354.6, 498.0, 702.0), aeu(0, 9, 17, 22, 31),
            egy = l(0.0, 203.9, 350.0, 498.0, 702.0), irq = l(0.0, 203.9, 366.0, 498.0, 702.0),
            note = "MaqamWorld Jins/Maqam Rast: E½♭ 320 Hz over C 260.74 Hz = 354.6 c (\"variable\"). Egyptian: the 24-tone 350 c [uncertain]. " +
                "Iraqi: 366 c [uncertain, interpolated]. Turkish: segah, 17 commas = 384.9 c (in Turkish Rast it is a near-major third)."),
        jins("upper_rast", "Upper Rast", "راست", "ראסט עליון", listOf(0, 2, 4, 5), l(0.0, 203.9, 361.6, 498.0), aeu(0, 9, 17, 22),
            egy = l(0.0, 203.9, 350.0, 498.0), irq = l(0.0, 203.9, 370.0, 498.0),
            note = "MaqamWorld Jins Upper Rast: G A B½♭ C with B½♭ 482 Hz over G 391.11 Hz = 361.6 c (a little higher than Rast's E½♭). " +
                "Turkish: eviç, 1086.8 c over rast = 384.9 c over neva."),
        jins("bayati", "Bayati", "بياتي", "ביאתי", listOf(0, 2, 3, 5), l(0.0, 150.7, 294.1, 498.1), aeu(0, 8, 13, 22),
            egy = l(0.0, 140.0, 294.1, 498.1), irq = l(0.0, 160.0, 294.1, 498.1),
            note = "MaqamWorld Jins/Maqam Bayati: E½♭ 320 Hz over D 293.33 Hz = 150.7 c; F 347.65 Hz = 294.1 c (the maqam page tunes F down to 345 Hz, 281 c). " +
                "Egyptian 140 c: Marcus (1989, 1993) — the Bayati E½♭ is lower than Rast's [uncertain value]. Turkish: Uşşak, 8+5+9 commas."),
        jins("hijaz", "Hijaz", "حجاز", "חיג'אז", listOf(0, 1, 4, 5), l(0.0, 123.4, 397.3, 498.0), aeu(0, 5, 17, 22),
            note = "MaqamWorld: \"the interval between the 2nd and 3rd degrees is usually played smaller than notated by raising the 2nd a little and lowering the 3rd\". " +
                "Its pages play the 2nd at 98.5 c (on F, Saba), 104.8 c (on C, Hijazkar), 123.4 c (on D, Maqam Hijaz), 135.7 c (on G, Suznak/Nahawand/Huzam), " +
                "the 3rd at 396-397 c (F, C, G) and 425 c on the Maqam Hijaz page (which reuses Nikriz's F♯). We use the Maqam Hijaz 2nd (123.4 c) and the " +
                "3rd its other pages agree on (397.3 c). [uncertain: variable in practice]. Turkish: Hicaz 5+12+5 commas."),
        jins("kurd", "Kurd", "كرد", "כורד", listOf(0, 1, 3, 5), l(0.0, 85.9, 294.1, 498.1), aeu(0, 4, 13, 22),
            note = "MaqamWorld Maqam Kurd: E♭ 308.25 Hz over D = 85.9 c. Turkish: Kürdi 4+9+9 commas."),
        jins("nahawand", "Nahawand", "نهاوند", "נהוונד", listOf(0, 2, 3, 5, 7), l(0.0, 203.9, 294.1, 498.0, 702.0), aeu(0, 9, 13, 22, 31),
            note = "MaqamWorld: the minor third 294.1 c (B♭ 463.54 Hz over G, F over D); the Jins Nahawand page itself plays E♭ at 308.25 Hz = 289.8 c over C. Turkish: Bûselik 9+4+9(+9)."),
        jins("ajam", "Ajam", "عجم", "עג'ם", listOf(0, 2, 4, 5, 7), l(0.0, 203.9, 397.3, 498.0, 702.0), aeu(0, 9, 18, 22, 31),
            note = "MaqamWorld Maqam Ajam: E 328 Hz \"Ajam 3rd, tuned down from 330\" = 397.3 c over C. Turkish: Çârgâh 9+9+4(+9)."),
        jins("upper_ajam", "Upper Ajam", "عجم", "עג'ם עליון", listOf(0, 2, 4, 5), l(0.0, 203.9, 407.8, 498.0), aeu(0, 9, 18, 22),
            note = "MaqamWorld Jins Upper Ajam: G A B C with B 495 Hz = 407.8 c over G (a Pythagorean major third)."),
        jins("saba", "Saba", "صبا", "צבא", listOf(0, 2, 3, 4), l(0.0, 150.7, 294.1, 392.6), aeu(0, 8, 13, 18),
            egy = l(0.0, 140.0, 294.1, 392.6), irq = l(0.0, 160.0, 294.1, 400.0),
            note = "MaqamWorld Maqam Saba: E½♭ 320 Hz, F 347.65 Hz, G♭ 368 Hz (\"tuned up from 365.32\") over D 293.33 Hz. Touma (1996, p. 45): seconds of about 160, 140 and 95 c. " +
                "Egyptian/Iraqi [uncertain]. Turkish: Saba 8+5+5 commas."),
        jins("saba_zamzam", "Saba Zamzam", "صبا زمزم", "צבא זמזם", listOf(0, 1, 3, 4), l(0.0, 85.9, 294.1, 392.6), aeu(0, 4, 13, 18),
            note = "MaqamWorld Maqam Saba Zamzam: E♭ 308.25 Hz, F, G♭ 368 Hz over D."),
        jins("sikah", "Sikah", "سيكاه", "סיכא", listOf(0, 1, 3), l(0.0, 132.7, 336.6), aeu(0, 5, 14),
            egy = l(0.0, 148.0, 352.0), irq = l(0.0, 128.0, 332.0),
            note = "MaqamWorld Maqam Sikah/Huzam: the tonic E½♭ at 322 Hz (\"variable 318~324\"), F 347.65 Hz = 132.7 c, G 391.11 Hz = 336.6 c. " +
                "Egyptian: tonic at the 24-tone 350 c over C, so F is 148 c above it [uncertain]. Iraqi: tonic near 370 c [uncertain]. Turkish: segah, 5+9 commas."),
        jins("mustaar", "Mustaar", "مستعار", "מוסתעאר", listOf(0, 2, 3), l(0.0, 274.6, 347.4), aeu(0, 10, 14),
            egy = l(0.0, 279.0, 352.0), irq = l(0.0, 259.0, 332.0),
            note = "MaqamWorld Maqam Mustaar: E½♭ 320 Hz, F♯ 375 Hz (274.6 c), G 391.11 Hz (347.4 c). Egyptian/Iraqi follow their sikah tonic [uncertain]. " +
                "Turkish: Müsteâr has no exact AEU jins; F♯ as hicâz (27 commas over rast) [uncertain]."),
        jins("jiharkah", "Jiharkah", "جهاركاه", "ג'יהארכה", listOf(0, 2, 4, 5, 7), l(0.0, 203.9, 380.0, 462.0, 702.0), l(0.0, 203.9, 380.0, 462.0, 702.0),
            note = "MaqamWorld Jins Jiharkah on F: A 433 Hz (\"variable down from 440\") = 380 c, B♭ 454 Hz (\"variable down from 463.53\") = 462 c — " +
                "\"the 3rd and 4th degrees are usually played lower than notated\". No AEU counterpart: the Turkish table repeats the Levantine values (stated, not silent)."),
        jins("nikriz", "Nikriz", "نكريز", "ניכריז", listOf(0, 2, 3, 6, 7), l(0.0, 203.9, 327.3, 629.1, 702.0), aeu(0, 9, 13, 26, 31),
            note = "MaqamWorld Maqam Nikriz/Nawa Athar on C: E♭ 315 Hz (\"Nikriz 3rd\") = 327.3 c, F♯ 375 Hz (\"Nikriz 4th\") = 629.1 c. " +
                "Turkish: Nikrîz pentachord 9+4+13+5 commas [uncertain: AEU writes the augmented second as 12 or 13 commas]."),
        jins("athar_kurd", "Athar Kurd", "أثر كرد", "את'ר כורד", listOf(0, 1, 3, 6, 7), l(0.0, 85.9, 289.8, 629.1, 702.0), aeu(0, 4, 13, 26, 31),
            note = "MaqamWorld Maqam Athar Kurd on C: D♭ 274 Hz, E♭ 308.25 Hz, F♯ 375 Hz. Turkish: no AEU name; built from Kürdi and Nikrîz steps [uncertain]."),
    )

    /** A jins placed with its tonic on degree [at] of a maqam form. */
    private class P(val jins: String, val at: Int)

    /** A degree no jins reaches: cents above the tonic per school, with its source. */
    private class Fixed(val degree: Int, val cents: Map<TuningSchool, Float>, val note: String)

    private fun ph(deg: List<Int>, beats: List<Double>, en: String = "", he: String = "") = MaqamPhrase(deg, beats.map { it.toFloat() }, en, he)
    private fun ph(vararg deg: Int, beat: Double = 0.5, last: Double = 1.5, en: String = "", he: String = "") =
        MaqamPhrase(deg.toList(), deg.indices.map { if (it == deg.size - 1) last.toFloat() else beat.toFloat() }, en, he)

    private fun mw(page: String) = "MaqamWorld, page \"Maqam $page\" (maqamworld.com/en/maqam/${page.lowercase().replace(" ", "_").replace("‘", "")}.php): scale, ajnas and the notes' frequencies"

    private class Def(
        val id: String, val scale: ScaleType, val en: String, val ar: String, val he: String, val aliases: List<String>, val family: String,
        val asc: List<P>, val desc: List<P>? = null, val ghammaz: Int, val emphasis: Set<Int>, val passing: Set<Int> = emptySet(),
        /** for a neutral tonic: the degree whose note is a natural one (the tonic is placed so that it lands on equal temperament) */
        val anchor: Int = -1, val fixed: List<Fixed> = emptyList(),
        val sayrEn: String, val sayrHe: String, val phrases: List<MaqamPhrase>, val modulations: List<String>, val acc: String, val source: String,
    )

    private fun defs(): List<Def> = listOf(
        Def("rast", ScaleType.MAQAM_RAST, "Rast", "راست", "ראסט", listOf("Rast", "Rost", "Raast", "Rest", "Rast makam", "Rast makamı", "רסט", "ראסת"),
            "Rast", asc = listOf(P("rast", 0), P("upper_rast", 4)), desc = listOf(P("rast", 0), P("nahawand", 4)),
            ghammaz = 4, emphasis = setOf(0, 2, 4), passing = setOf(1, 3),
            sayrEn = "Starts around the tonic and leans on E half-flat, rises to the ghammaz G and on to the octave with B half-flat; comes down with B-flat (Nahawand on G) and closes on C through D and E half-flat.",
            sayrHe = "פותח סביב הטוניקה ונשען על מי חצי־במול, עולה לע'מז סול וממנו לאוקטבה עם סי חצי־במול; יורד עם סי במול (נהוונד על סול) ונסגר על דו דרך רה ומי חצי־במול.",
            phrases = listOf(ph(4, 5, 4, 3, 2, 1, 2, 0, en = "From G down to C, resting on E half-flat", he = "מסול אל דו, עם עצירה על מי חצי־במול"),
                ph(0, 1, 2, 3, 4, 5, 6, 7, 6, 5, 4, last = 2.0, en = "Up to the octave with B half-flat, back with B-flat", he = "עלייה לאוקטבה עם סי חצי־במול, וחזרה עם סי במול")),
            modulations = listOf("suznak", "bayati", "sikah", "farahfaza", "nairuz", "hijaz", "jiharkah", "mahur"), acc = "melodic",
            source = mw("Rast") + "; descent with B♭ shown on the same page (Nahawand on the 5th) and in AEU Rast (acem descending)."),
        Def("bayati", ScaleType.MAQAM_BAYATI, "Bayati", "بياتي", "ביאתי", listOf("Bayati", "Bayyati", "Bayat", "Beyati", "Bayyat", "Uşşak", "Ushshaq", "Ussak", "בייאתי", "ביאת", "באיאתי"),
            "Bayati", asc = listOf(P("bayati", 0), P("nahawand", 3)), ghammaz = 3, emphasis = setOf(0, 2, 3), passing = setOf(6),
            sayrEn = "Centres on D, F and G; the E half-flat is heard mostly on the way down to the tonic. It may climb to A and the octave with B-flat; touching B half-flat on the way up turns it toward Husseini.",
            sayrHe = "מתרכז ברה, פה וסול; מי חצי־במול נשמע בעיקר בירידה לטוניקה. יכול לטפס ללה ולאוקטבה עם סי במול; נגיעה בסי חצי־במול בעלייה מטה אותו לחוסייני.",
            phrases = listOf(ph(3, 2, 1, 2, 1, 0, en = "G F E½♭ F E½♭ D: the Bayati cadence", he = "סול פה מי½♭ פה מי½♭ רה: הקדנצה של ביאתי"),
                ph(0, 1, 2, 3, 4, 3, 2, 1, 0, last = 2.0, en = "Around the lower jins and the ghammaz", he = "סביב הג'נס התחתון והע'מז")),
            modulations = listOf("husseini", "saba", "rast", "bayati_shuri", "hijaz", "kurd", "muhayyar", "nahawand"), acc = "melodic",
            source = mw("Bayati") + "; the upper jins may also be Rast on G (same page)."),
        Def("hijaz", ScaleType.MAQAM_HIJAZ, "Hijaz", "حجاز", "חיג'אז", listOf("Hijaz", "Hejaz", "Hidjaz", "Hicaz", "Higaz", "Hijazi", "Freygish", "Ahava Rabbah", "חיג׳אז", "חג'אז", "היג'אז"),
            "Hijaz", asc = listOf(P("hijaz", 0), P("nahawand", 3)), ghammaz = 3, emphasis = setOf(0, 2, 3), passing = setOf(1, 6),
            sayrEn = "Lives in the lower jins: the wide step E-flat to F-sharp is the colour, F-sharp leans on G, E-flat falls to D. Goes up to G and A, then to the octave with B-flat (or B half-flat with Rast on G).",
            sayrHe = "חי בג'נס התחתון: הצעד הרחב מי במול–פה דיאז הוא הצבע, פה דיאז נשען על סול ומי במול נופל לרה. עולה לסול וללה, ומשם לאוקטבה עם סי במול (או סי חצי־במול עם ראסט על סול).",
            phrases = listOf(ph(3, 2, 1, 0, beat = 0.75, last = 2.0, en = "G F♯ E♭ D", he = "סול פה♯ מי♭ רה"),
                ph(0, 1, 2, 3, 4, 3, 2, 2, 1, 0, en = "Rise to A, fall back through the augmented second", he = "עלייה ללה וירידה דרך הסקונדה המוגדלת")),
            modulations = listOf("bayati", "saba", "kurd", "zanjaran", "farahfaza", "rast", "hijaz_kar"), acc = "drone",
            source = mw("Hijaz") + "; upper jins Nahawand or Rast on G (same page). The app keeps Nahawand both ways [uncertain: no direction rule found in our sources]."),
        Def("saba", ScaleType.MAQAM_SABA, "Saba", "صبا", "צבא", listOf("Saba", "Sabah", "Sabâ", "Sabba", "צאבא", "סבא", "צבה"),
            "Saba", asc = listOf(P("saba", 0), P("hijaz", 2), P("ajam", 5)), ghammaz = 2, emphasis = setOf(0, 2, 3), passing = setOf(4),
            sayrEn = "Stays close to the tonic: D, E half-flat and F, with the low G-flat pressing down on F. It has no perfect octave: above C the line goes to D-flat. Sad and intimate.",
            sayrHe = "נשאר קרוב לטוניקה: רה, מי חצי־במול ופה, וסול במול נמוך שלוחץ על פה. אין לו אוקטבה זכה: מעל דו הקו הולך לרה במול. עצוב ואינטימי.",
            phrases = listOf(ph(0, 1, 2, 3, 2, 1, 0, beat = 0.75, last = 2.0, en = "D E½♭ F G♭ F E½♭ D", he = "רה מי½♭ פה סול♭ פה מי½♭ רה"),
                ph(2, 3, 4, 3, 2, 1, 2, 0, en = "Through the Hijaz on F and back", he = "דרך חיג'אז על פה וחזרה")),
            modulations = listOf("bayati", "hijaz", "ajam", "saba_zamzam", "kurd", "nikriz"), acc = "drone",
            source = mw("Saba") + "; Touma (1996) p. 45 for the step sizes; the octave is D♭ (Nikriz on B♭), not D — kept out of the 7-degree scale and described in the sayr."),
        Def("nahawand", ScaleType.MAQAM_NAHAWAND, "Nahawand", "نهاوند", "נהוונד", listOf("Nahawand", "Nahavand", "Nihavend", "Nihavent", "Nahawend", "נהאוונד", "נהואנד", "נהוואנד"),
            "Nahawand", asc = listOf(P("nahawand", 0), P("hijaz", 4)), desc = listOf(P("nahawand", 0), P("kurd", 4)),
            ghammaz = 4, emphasis = setOf(0, 2, 4), passing = setOf(5),
            sayrEn = "Minor-like: settles on C, E-flat and G. Going up, the upper jins is Hijaz (A-flat, B natural leading to C); coming down it is Kurd (B-flat, A-flat).",
            sayrHe = "דומה למינור: נח על דו, מי במול וסול. בעלייה הג'נס העליון חיג'אז (לה במול, סי טבעי שמוביל לדו); בירידה כורד (סי במול, לה במול).",
            phrases = listOf(ph(4, 5, 6, 7, 6, 5, 4, last = 2.0, en = "G A♭ B C going up, C B♭ A♭ G coming down", he = "סול לה♭ סי דו בעלייה, דו סי♭ לה♭ סול בירידה"),
                ph(0, 1, 2, 3, 4, 3, 2, 1, 0, last = 2.0)),
            modulations = listOf("kurd", "ushaq_masri", "nikriz", "nawa_athar", "hijaz", "bayati", "rast"), acc = "light-chords",
            source = mw("Nahawand") + " (both upper ajnas shown: Hijaz up, Kurd down, A♭ \"tuned up\" only going up)."),
        Def("kurd", ScaleType.MAQAM_KURD, "Kurd", "كرد", "כורד", listOf("Kurd", "Kurdi", "Kürdi", "Kurdy", "Kord", "קורד", "כורדי"),
            "Kurd", asc = listOf(P("kurd", 0), P("nahawand", 3)), ghammaz = 3, emphasis = setOf(0, 2, 3), passing = setOf(5),
            sayrEn = "The half step E-flat to D is its signature; phrases circle D, F and G and fall back through E-flat. Often reaches the octave with B-flat and C.",
            sayrHe = "חצי הטון מי במול–רה הוא החתימה; משפטים סובבים את רה, פה וסול ונופלים חזרה דרך מי במול. מגיע לא פעם לאוקטבה עם סי במול ודו.",
            phrases = listOf(ph(3, 2, 1, 0, 1, 2, 1, 0, en = "G F E♭ D, the Kurd fall", he = "סול פה מי♭ רה, הנפילה של כורד")),
            modulations = listOf("bayati", "hijaz", "saba", "nahawand", "ajam", "saba_zamzam"), acc = "light-chords", source = mw("Kurd")),
        Def("ajam", ScaleType.MAQAM_AJAM, "Ajam", "عجم", "עג'ם", listOf("Ajam", "Ajem", "Acem", "Egyptian Ajam", "'Ajam", "עג׳ם", "אג'ם", "עגם"),
            "Ajam", asc = listOf(P("ajam", 0), P("upper_ajam", 4)), ghammaz = 4, emphasis = setOf(0, 2, 4), passing = setOf(3),
            sayrEn = "Major-like, bright: B-flat, D and F carry the phrases; the major third is played a little low (Ajam 3rd).",
            sayrHe = "דומה למז'ור, בהיר: סי במול, רה ופה נושאים את המשפטים; הטרצה הגדולה מנוגנת מעט נמוך (הטרצה של עג'ם).",
            phrases = listOf(ph(0, 1, 2, 3, 4, 3, 2, 1, 0, last = 2.0)), modulations = listOf("nahawand", "kurd", "bayati", "rast", "shawq_afza", "hijaz"),
            acc = "light-chords", source = mw("Ajam") + " (MaqamWorld notates it on C; the app keeps its traditional tonic B♭ as before)."),
        Def("sikah", ScaleType.MAQAM_SIKAH, "Sikah", "سيكاه", "סיכא", listOf("Sikah", "Sika", "Segah", "Sigah", "Seekah", "Sikkah", "סיקה", "סיכה", "סגאה"),
            "Sikah", asc = listOf(P("sikah", 0), P("upper_rast", 2), P("rast", 5)), ghammaz = 2, emphasis = setOf(0, 2, 5), passing = setOf(1), anchor = 1,
            sayrEn = "The tonic itself is a neutral note (E half-flat): phrases hover just above it and settle down onto it from F and G. C is a second resting point.",
            sayrHe = "הטוניקה עצמה היא תו ניטרלי (מי חצי־במול): המשפטים מרחפים מעליה ונוחתים עליה מפה ומסול. דו היא נקודת מנוחה שנייה.",
            phrases = listOf(ph(2, 1, 0, 1, 0, beat = 0.75, last = 2.0, en = "G F E½♭ F E½♭", he = "סול פה מי½♭ פה מי½♭"),
                ph(0, 1, 2, 3, 4, 5, 4, 3, 2, 1, 0, last = 2.0)),
            modulations = listOf("huzam", "rast", "mustaar", "iraq", "bastanikar"), acc = "drone",
            source = mw("Sikah") + " (tonic 322 Hz, \"variable 318~324\")."),
        Def("huzam", ScaleType.MAQAM_HUZAM, "Huzam", "هزام", "הוזאם", listOf("Huzam", "Houzam", "Hüzzam", "Huzzam", "Hozam", "Rahat al-Arwah", "Rahat el Arwah", "راحة الأرواح", "הוזם", "חוזאם"),
            "Sikah", asc = listOf(P("sikah", 0), P("hijaz", 2), P("rast", 5)), ghammaz = 2, emphasis = setOf(0, 2, 5), passing = setOf(3), anchor = 1,
            sayrEn = "Sikah below, Hijaz on G above: the A-flat to B step gives the colour. Phrases rise to C and fall back to the neutral tonic. On B half-flat the same maqam is called Rahat al-Arwah.",
            sayrHe = "סיכא למטה וחיג'אז על סול מעליו: הצעד לה במול–סי נותן את הצבע. המשפטים עולים לדו ונופלים חזרה לטוניקה הניטרלית. על סי חצי־במול אותו מקאם נקרא ראחת אל־ארואח.",
            phrases = listOf(ph(2, 3, 4, 5, 4, 3, 2, 1, 0, last = 2.0, en = "G A♭ B C B A♭ G F E½♭", he = "סול לה♭ סי דו סי לה♭ סול פה מי½♭")),
            modulations = listOf("sikah", "mustaar", "iraq", "awj_iraq", "farahfaza", "rast"), acc = "drone",
            source = mw("Huzam") + "; Rahat al-Arwah is its transposition to B (same page)."),
        Def("suznak", ScaleType.MAQAM_SUZNAK, "Suznak", "سوزناك", "סוזנאק", listOf("Suznak", "Sooznak", "Suzinak", "Suzinâk", "סוזנאכ", "סוזנק"),
            "Rast", asc = listOf(P("rast", 0), P("hijaz", 4)), ghammaz = 4, emphasis = setOf(0, 2, 4), passing = setOf(5),
            sayrEn = "Rast below and Hijaz on G above. The Hijaz on G is the expected turn in any Rast taqsim; it returns to Rast through Nahawand on G.",
            sayrHe = "ראסט למטה וחיג'אז על סול מעליו. החיג'אז על סול הוא הפנייה הצפויה בכל תקסים ראסט; חוזר לראסט דרך נהוונד על סול.",
            phrases = listOf(ph(4, 5, 6, 7, 6, 5, 4, 3, 2, last = 2.0)), modulations = listOf("rast", "nairuz", "farahfaza", "hijaz", "nahawand"), acc = "melodic",
            source = mw("Suznak")),
        Def("nikriz", ScaleType.MAQAM_NAKRIZ, "Nikriz", "نكريز", "ניכריז", listOf("Nikriz", "Nakriz", "Nikrîz", "Nekriz", "Nakreez", "נכריז", "ניקריז"),
            "Nikriz", asc = listOf(P("nikriz", 0), P("nahawand", 4)), ghammaz = 4, emphasis = setOf(0, 3, 4), passing = setOf(1),
            sayrEn = "The raised fourth (F-sharp) pulls to G and the E-flat falls back to D and C. Above G it continues with Nahawand (A, B-flat).",
            sayrHe = "הקוורטה המוגבהת (פה דיאז) מושכת לסול, ומי במול נופל חזרה לרה ולדו. מעל סול ממשיך בנהוונד (לה, סי במול).",
            phrases = listOf(ph(0, 1, 2, 3, 4, 3, 2, 1, 0, last = 2.0)), modulations = listOf("nawa_athar", "nahawand", "rast", "bayati", "hijaz", "kurd"),
            acc = "melodic", source = mw("Nikriz")),
        Def("nawa_athar", ScaleType.MAQAM_NAWA_ATHAR, "Nawa Athar", "نوى أثر", "נווה את'ר", listOf("Nawa Athar", "Nawathar", "Nawa Ather", "Neva Eser", "Nevaeser", "נווא אתר", "נוואתר", "נווה אתר"),
            "Nikriz", asc = listOf(P("nikriz", 0), P("hijaz", 4)), ghammaz = 4, emphasis = setOf(0, 4, 2), passing = setOf(5),
            sayrEn = "Nikriz below and Hijaz on G above: two augmented seconds, a dramatic colour. G is the pivot.",
            sayrHe = "ניכריז למטה וחיג'אז על סול מעליו: שתי סקונדות מוגדלות, צבע דרמטי. סול הוא הציר.",
            phrases = listOf(ph(4, 3, 2, 3, 4, 5, 6, 7, last = 2.0)), modulations = listOf("nikriz", "nahawand", "athar_kurd", "hijaz_kar", "rast"), acc = "melodic",
            source = mw("Nawa Athar")),
        Def("hijaz_kar", ScaleType.MAQAM_HIJAZ_KAR, "Hijaz Kar", "حجاز كار", "חיג'אז כאר", listOf("Hijazkar", "Hijaz Kar", "Hicazkar", "Hejazkar", "Shahnaz", "Suzidil", "شاهناز", "חיג'אזכאר", "חג'אז כאר"),
            "Hijaz", asc = listOf(P("hijaz", 0), P("nikriz", 3)), ghammaz = 3, emphasis = setOf(0, 3, 4), passing = setOf(1),
            sayrEn = "Hijaz on the tonic and again around the octave, Nikriz on the fourth in between. Bright and festive; the leading B pulls to C.",
            sayrHe = "חיג'אז על הטוניקה ושוב סביב האוקטבה, וניכריז על הקוורטה ביניהם. בהיר וחגיגי; הסי המוביל מושך לדו.",
            phrases = listOf(ph(0, 1, 2, 3, 4, 3, 2, 1, 0, last = 2.0)), modulations = listOf("hijaz", "nikriz", "nawa_athar", "kurd", "shadd_araban", "zanjaran"),
            acc = "melodic", source = mw("Hijazkar") + "; Shahnaz (on D) and Suzidil (on A) are named transpositions on the same page."),
        Def("jiharkah", ScaleType.MAQAM_JIHARKAH, "Jiharkah", "جهاركاه", "ג'יחארקאה", listOf("Jiharkah", "Jaharkah", "Jaharka", "Çargah", "Chahargah", "ג'הארכה", "ג'יהארכה", "גהארקה"),
            "Jiharkah", asc = listOf(P("jiharkah", 0), P("upper_rast", 4)), ghammaz = 4, emphasis = setOf(0, 4, 2), passing = setOf(3),
            sayrEn = "Major-like on F, but the A and B-flat are played low; above C the Rast colour returns with E half-flat.",
            sayrHe = "דומה למז'ור על פה, אבל לה וסי במול מנוגנים נמוך; מעל דו חוזר הצבע של ראסט עם מי חצי־במול.",
            phrases = listOf(ph(0, 1, 2, 3, 4, 5, 6, 7, 4, last = 2.0)), modulations = listOf("rast", "ajam", "bayati", "nahawand"), acc = "melodic",
            source = mw("Jiharkah") + " (not part of a family)."),
        Def("husseini", ScaleType.MAQAM_HUSSEINI, "Husseini", "حسيني", "חוסייני", listOf("Husseini", "Husayni", "Huseyni", "Hüseynî", "Hosseini", "Husaini", "Hussaini", "חוסיני", "חוסייני", "חוסיני"),
            "Bayati", asc = listOf(P("bayati", 0), P("rast", 3)), desc = listOf(P("bayati", 0), P("nahawand", 3)),
            ghammaz = 4, emphasis = setOf(4, 3, 0), passing = setOf(1),
            sayrEn = "Bayati that leans on the fifth: A is a note of tension resolving down to G. Going up, B half-flat (Bayati on A); coming down, B-flat.",
            sayrHe = "ביאתי שנשען על הקווינטה: לה הוא תו של מתח שנפתר מטה אל סול. בעלייה סי חצי־במול (ביאתי על לה); בירידה סי במול.",
            phrases = listOf(ph(4, 5, 4, 3, 4, 3, 2, 1, 0, last = 2.0, en = "A B½♭ A G A G F E½♭ D", he = "לה סי½♭ לה סול לה סול פה מי½♭ רה")),
            modulations = listOf("bayati", "muhayyar", "saba", "rast", "hijaz", "ushaq_masri"), acc = "melodic",
            source = mw("Husayni") + "; ascending eviç (B½♭) / descending acem (B♭) also in AEU Hüseynî (Wikipedia \"Turkish makam\")."),
        Def("muhayyar", ScaleType.MAQAM_MUHAYYAR, "Muhayyar", "محير", "מוחייר", listOf("Muhayyar", "Muhayyer", "Muhayer", "Mohayyar", "Muhayyir", "מוחיאר", "מחייר"),
            "Bayati", asc = listOf(P("bayati", 0), P("rast", 3)), desc = listOf(P("bayati", 0), P("nahawand", 3)),
            ghammaz = 3, emphasis = setOf(0, 3, 4), passing = setOf(1),
            sayrEn = "Bayati sung from the top: it opens on the octave D, dwells on Bayati there, then descends through the ajnas of Bayati with B-flat to the low D. Rast on G is used to climb.",
            sayrHe = "ביאתי שמתחיל מלמעלה: נפתח על רה של האוקטבה, שוהה בביאתי שם, ויורד דרך הג'נסים של ביאתי עם סי במול אל רה הנמוך. לטיפוס משתמשים בראסט על סול.",
            phrases = listOf(ph(7, 6, 5, 6, 7, 6, 5, 4, 3, 2, 1, 0, last = 2.0, en = "From the octave down", he = "מהאוקטבה למטה")),
            modulations = listOf("bayati", "husseini", "saba", "rast", "hijaz"), acc = "melodic",
            source = "MaqamWorld, page \"Maqam Bayati\" (Muhayyar paragraph: Rast on the 4th to ascend, Bayati on the octave, descends through Bayati's ajnas)."),
        Def("shadd_araban", ScaleType.MAQAM_SHADD_ARABAN, "Shadd Araban", "شد عربان", "שד ערבאן", listOf("Shadd Araban", "Shad Araban", "Shedd Araban", "Şedaraban", "Sedaraban", "Shadd 'Araban", "שד עראבן", "שדערבאן"),
            "Hijaz", asc = listOf(P("hijaz", 0), P("nikriz", 3)), ghammaz = 3, emphasis = setOf(0, 3, 4), passing = setOf(1),
            sayrEn = "Hijaz Kar on low G. Its name comes from the old note names; today it is played as Hijaz Kar there.",
            sayrHe = "חיג'אז כאר על סול נמוך. השם בא משמות התווים הישנים; היום מנגנים אותו כחיג'אז כאר שם.",
            phrases = listOf(ph(0, 1, 2, 3, 4, 3, 2, 1, 0, last = 2.0)), modulations = listOf("hijaz_kar", "farahfaza", "hijaz", "nahawand"), acc = "melodic",
            source = "MaqamWorld, page \"Maqam Hijazkar\": \"Maqam Shadd ‘Araban (Hijazkar on low G)\"; MaqamWorld says its own old sayr is no longer distinct. AEU Şedaraban differs [not used]."),
        Def("farahfaza", ScaleType.MAQAM_FARAHFAZA, "Farahfaza", "فرحفزا", "פרחפזה", listOf("Farahfaza", "Farahfaza", "Ferahfeza", "Farah Faza", "Farahfazah", "פרחפזא", "פרח פזה"),
            "Nahawand", asc = listOf(P("nahawand", 0), P("hijaz", 4)), desc = listOf(P("nahawand", 0), P("kurd", 4)),
            ghammaz = 4, emphasis = setOf(0, 2, 4), passing = setOf(5),
            sayrEn = "Nahawand on G, with Nahawand's two upper ajnas: Hijaz going up, Kurd coming down.",
            sayrHe = "נהוונד על סול, עם שני הג'נסים העליונים של נהוונד: חיג'אז בעלייה, כורד בירידה.",
            phrases = listOf(ph(4, 5, 6, 7, 6, 5, 4, 3, 2, 1, 0, last = 2.0)), modulations = listOf("nahawand", "rast", "kurd", "hijaz", "nikriz"), acc = "light-chords",
            source = "MaqamWorld, page \"Maqam Nahawand\": \"Maqam Farahfaza is Maqam Nahawand transposed to a tonic of G\"."),
        Def("bastanikar", ScaleType.MAQAM_BASTANIKAR, "Bastanikar", "بسته نكار", "בסתניכאר", listOf("Bastanikar", "Bustanikar", "Basta Nigar", "Bastanigar", "Basta Nikar", "Bestenigar", "Bestenigâr", "בוסתאניכאר", "בסתא ניגאר", "בסטניגאר"),
            "Sikah", asc = listOf(P("sikah", 0), P("saba", 2), P("hijaz", 4)), ghammaz = 2, emphasis = setOf(0, 2, 4), passing = setOf(1), anchor = 1,
            sayrEn = "Sikah on B half-flat, then the Saba colour on D: in effect Saba with a Sikah ending. Like Saba it has no octave of its tonic (B-flat above A).",
            sayrHe = "סיכא על סי חצי־במול ואחריו צבע הצבא על רה: בעצם צבא עם סיום של סיכא. כמו צבא, אין לו אוקטבה של הטוניקה (סי במול מעל לה).",
            phrases = listOf(ph(2, 3, 4, 5, 4, 3, 2, 1, 0, last = 2.0)), modulations = listOf("saba", "sikah", "hijaz", "iraq", "nikriz"), acc = "drone",
            source = mw("Bastanikar") + " (Arabic title بَسته نِكار). Bustanikar and Basta Nigar are two spellings of this one maqam, counted once."),
        Def("iraq", ScaleType.MAQAM_IRAQ, "Iraq", "عراق", "עיראק", listOf("Iraq", "'Iraq", "Irak", "Eraq", "Iraqi", "ערק", "עירק"),
            "Sikah", asc = listOf(P("sikah", 0), P("bayati", 2), P("rast", 5)), ghammaz = 2, emphasis = setOf(0, 2, 5), passing = setOf(1), anchor = 1,
            sayrEn = "Sikah on B half-flat with Bayati on D above it: the lower Sikah gives way to a Bayati colour, and the line returns down to the neutral tonic.",
            sayrHe = "סיכא על סי חצי־במול עם ביאתי על רה מעליו: הסיכא התחתון מפנה מקום לצבע של ביאתי, והקו חוזר למטה אל הטוניקה הניטרלית.",
            phrases = listOf(ph(2, 3, 4, 5, 4, 3, 2, 1, 0, last = 2.0)), modulations = listOf("sikah", "bayati", "rast", "huzam", "awj_iraq", "saba"), acc = "drone",
            source = mw("Iraq") + " (rare alone; common inside Huzam)."),
        Def("awj_iraq", ScaleType.MAQAM_AWJ_IRAQ, "Awj Iraq", "أوج عراق", "אווג' עיראק", listOf("Awj Iraq", "Awj", "Awj 'Iraq", "Evc", "Eviç", "Awdj", "Auj", "אווג'", "אוג' עיראק", "אווג"),
            "Sikah", asc = listOf(P("sikah", 0), P("hijaz", 2)), ghammaz = 2, emphasis = setOf(0, 2, 6), passing = setOf(3), anchor = 1,
            fixed = listOf(Fixed(6, mapOf(LEVANTINE to 1132.3f, EGYPTIAN to 1132.3f, IRAQI to 1132.3f, TURKISH to 1109.4f),
                "MaqamWorld Awj Iraq: A♯ 463.54 Hz under the octave B½♭ 482 Hz = 1132.3 c over the tonic; Turkish: acem under eviç, 1109.4 c [uncertain]")),
            sayrEn = "Shares Huzam's ajnas but its path starts at the octave B half-flat (Sikah on top) and descends through Hijaz on D to the tonic.",
            sayrHe = "חולק את הג'נסים של הוזאם, אבל המסלול מתחיל בסי חצי־במול של האוקטבה (סיכא למעלה) ויורד דרך חיג'אז על רה אל הטוניקה.",
            phrases = listOf(ph(7, 6, 5, 4, 3, 2, 1, 0, last = 2.0, en = "From the octave down", he = "מהאוקטבה למטה")),
            modulations = listOf("iraq", "huzam", "sikah", "hijaz", "rast"), acc = "drone", source = mw("Awj Iraq")),
        Def("mustaar", ScaleType.MAQAM_MUSTAAR, "Mustaar", "مستعار", "מוסתעאר", listOf("Mustaar", "Musta'ar", "Mustaʿar", "Müsteâr", "Mustear", "Mostaar", "מוסטעאר", "מוסתאר"),
            "Sikah", asc = listOf(P("mustaar", 0), P("nahawand", 2), P("rast", 5)), ghammaz = 2, emphasis = setOf(0, 2), passing = setOf(1), anchor = 2,
            sayrEn = "A Sikah tonic with a raised F-sharp just above it: the F-sharp rubs against G. Rare as a maqam of its own, common as a passing colour inside Sikah and Huzam.",
            sayrHe = "טוניקה של סיכא עם פה דיאז מוגבה מעליה: הפה דיאז מתחכך בסול. נדיר כמקאם עצמאי, נפוץ כצבע חולף בתוך סיכא והוזאם.",
            phrases = listOf(ph(2, 1, 2, 1, 0, beat = 0.75, last = 2.0)), modulations = listOf("sikah", "huzam", "nahawand", "rast"), acc = "drone", source = mw("Mustaar")),
        Def("bayati_shuri", ScaleType.MAQAM_BAYATI_SHURI, "Bayati Shuri", "بياتي شوري", "ביאתי שורי", listOf("Bayati Shuri", "Bayati Shoori", "Karcığar", "Karcigar", "Shuri", "ביאתי שורי"),
            "Bayati", asc = listOf(P("bayati", 0), P("hijaz", 3)), ghammaz = 3, emphasis = setOf(0, 3, 2), passing = setOf(4),
            sayrEn = "Bayati below with Hijaz on G: the fifth is lowered to A-flat. Common in muwashahat.",
            sayrHe = "ביאתי למטה עם חיג'אז על סול: הקווינטה מונמכת ללה במול. נפוץ במוושחאת.",
            phrases = listOf(ph(3, 4, 5, 6, 5, 4, 3, 2, 1, 0, last = 2.0)), modulations = listOf("bayati", "hijaz", "husseini", "saba"), acc = "melodic", source = mw("Bayati Shuri")),
        Def("nairuz", ScaleType.MAQAM_NAIRUZ, "Nairuz", "نيروز", "נירוז", listOf("Nairuz", "Nayruz", "Nevruz", "Nowruz", "Yakah", "Yegah", "נאירוז"),
            "Rast", asc = listOf(P("rast", 0), P("bayati", 4)), ghammaz = 4, emphasis = setOf(0, 4, 2), passing = setOf(5),
            sayrEn = "Rast below, Bayati on G above (A half-flat). Rare on its own, familiar as a passage inside Rast and Suznak.",
            sayrHe = "ראסט למטה, ביאתי על סול מעליו (לה חצי־במול). נדיר כשלעצמו, מוכר כמעבר בתוך ראסט וסוזנאק.",
            phrases = listOf(ph(4, 5, 6, 5, 4, 3, 2, 1, 0, last = 2.0)), modulations = listOf("rast", "bayati", "suznak"), acc = "melodic",
            source = mw("Nairuz") + "; Yakah is its archaic form on low G (same page)."),
        Def("mahur", ScaleType.MAQAM_MAHUR, "Mahur", "ماهور", "מאהור", listOf("Mahur", "Mahour", "Mâhur", "Mahoor", "מהור"),
            "Rast", asc = listOf(P("rast", 0), P("upper_ajam", 4)), ghammaz = 4, emphasis = setOf(0, 4, 2), passing = setOf(5),
            sayrEn = "Rast below, Ajam above: the B is natural, so the upper half sounds major while E stays half-flat.",
            sayrHe = "ראסט למטה ועג'ם למעלה: הסי טבעי, ולכן החצי העליון נשמע מז'ורי בעוד המי נשאר חצי־במול.",
            phrases = listOf(ph(4, 5, 6, 7, 6, 5, 4, 2, 0, last = 2.0)), modulations = listOf("rast", "ajam", "nairuz"), acc = "light-chords", source = mw("Mahur")),
        Def("zanjaran", ScaleType.MAQAM_ZANJARAN, "Zanjaran", "زنجران", "זנג'ראן", listOf("Zanjaran", "Zencir", "Zanjiran", "Zinjiran", "זנגראן"),
            "Hijaz", asc = listOf(P("hijaz", 0), P("ajam", 3)), ghammaz = 3, emphasis = setOf(0, 3, 2), passing = setOf(1),
            sayrEn = "Hijaz on the tonic with Ajam on the fourth: after the Hijaz colour the upper part opens into major.",
            sayrHe = "חיג'אז על הטוניקה ועג'ם על הקוורטה: אחרי צבע החיג'אז החלק העליון נפתח למז'ור.",
            phrases = listOf(ph(3, 4, 5, 6, 5, 4, 3, 2, 1, 0, last = 2.0)), modulations = listOf("hijaz", "ajam", "hijaz_kar", "nahawand"), acc = "melodic", source = mw("Zanjaran")),
        Def("shawq_afza", ScaleType.MAQAM_SHAWQ_AFZA, "Shawq Afza", "شوق أفزا", "שוק אפזא", listOf("Shawq Afza", "Shawq Afzah", "Şevkefza", "Shevk Efza", "Shauq Afza", "שוק אפזה"),
            "Ajam", asc = listOf(P("ajam", 0), P("hijaz", 4)), ghammaz = 4, emphasis = setOf(0, 4, 2), passing = setOf(5),
            sayrEn = "Ajam below with Hijaz on G: the major lower half meets an A-flat above.",
            sayrHe = "עג'ם למטה עם חיג'אז על סול: החצי התחתון המז'ורי פוגש לה במול מעליו.",
            phrases = listOf(ph(4, 5, 6, 7, 6, 5, 4, 2, 0, last = 2.0)), modulations = listOf("ajam", "nahawand", "suznak"), acc = "light-chords", source = mw("Shawq Afza")),
        Def("ushaq_masri", ScaleType.MAQAM_USHAQ_MASRI, "Ushaq Masri", "عشاق مصري", "עושאק מסרי", listOf("Ushaq Masri", "'Ushaq Masri", "Ushshaq Masri", "Oshaq Masri", "עשאק מצרי", "עושאק מצרי"),
            "Nahawand", asc = listOf(P("nahawand", 0), P("bayati", 4)), ghammaz = 4, emphasis = setOf(0, 4, 2), passing = setOf(5),
            sayrEn = "Nahawand below with Bayati on A: a minor lower half with a neutral B half-flat above.",
            sayrHe = "נהוונד למטה עם ביאתי על לה: חצי תחתון מינורי עם סי חצי־במול ניטרלי מעליו.",
            phrases = listOf(ph(4, 5, 4, 3, 2, 1, 0, last = 2.0)), modulations = listOf("nahawand", "bayati", "husseini"), acc = "melodic", source = mw("Ushaq Masri")),
        Def("saba_zamzam", ScaleType.MAQAM_SABA_ZAMZAM, "Saba Zamzam", "صبا زمزم", "צבא זמזם", listOf("Saba Zamzam", "Sabah Zamzam", "Zamzam", "צבא זמזאם"),
            "Saba", asc = listOf(P("saba_zamzam", 0), P("hijaz", 2), P("ajam", 5)), ghammaz = 2, emphasis = setOf(0, 2, 3), passing = setOf(4),
            sayrEn = "Saba with an E-flat instead of E half-flat: darker and more tense.",
            sayrHe = "צבא עם מי במול במקום מי חצי־במול: כהה ומתוח יותר.",
            phrases = listOf(ph(0, 1, 2, 3, 2, 1, 0, beat = 0.75, last = 2.0)), modulations = listOf("saba", "kurd", "hijaz"), acc = "drone", source = mw("Saba Zamzam")),
        Def("athar_kurd", ScaleType.MAQAM_ATHAR_KURD, "Athar Kurd", "أثر كرد", "את'ר כורד", listOf("Athar Kurd", "Athar Kurdi", "Eserkürdi", "Athar Kord", "אתר כורד"),
            "Nikriz", asc = listOf(P("athar_kurd", 0), P("hijaz", 4)), ghammaz = 4, emphasis = setOf(0, 4, 3), passing = setOf(1),
            sayrEn = "A rare 20th-century hybrid of Nawa Athar and Kurd: D-flat and E-flat below the raised F-sharp.",
            sayrHe = "הכלאה נדירה מהמאה ה־20 של נווה את'ר וכורד: רה במול ומי במול מתחת לפה דיאז המוגבה.",
            phrases = listOf(ph(4, 3, 2, 1, 0, last = 2.0)), modulations = listOf("nawa_athar", "kurd", "nikriz", "hijaz_kar"), acc = "melodic", source = mw("Athar Kurd")),
    )

    // ------------------------------------------------------------------------------------------ build

    private val jinsById by lazy { JINS.associateBy { it.id } }
    private fun jc(j: JinsSpec, s: TuningSchool): List<Float> = j.cents[s] ?: j.cents.getValue(LEVANTINE)

    /** Cents of each degree of a form, per school, from its ajnas (first jins to reach a degree wins). */
    private fun formCents(d: Def, semis: IntArray, placements: List<P>, s: TuningSchool): List<Float> {
        val n = semis.size
        val out = FloatArray(n) { Float.NaN }; out[0] = 0f
        for (p in placements) {
            val j = jinsById[p.jins] ?: error("${d.id}: unknown jins ${p.jins}")
            val base = out[p.at]
            check(!base.isNaN()) { "${d.id}: jins ${p.jins} placed on degree ${p.at} before that degree has a pitch" }
            val c = jc(j, s)
            for (k in 1 until j.semis.size) {
                val deg = p.at + k
                if (deg >= n) break
                check(semis[deg] == semis[p.at] + j.semis[k]) { "${d.id}: jins ${p.jins} on degree ${p.at} puts step $k on key ${semis[p.at] + j.semis[k]}, scale has ${semis[deg]}" }
                if (out[deg].isNaN()) out[deg] = base + c[k]
            }
        }
        for (f in d.fixed) if (f.degree < n && out[f.degree].isNaN()) out[f.degree] = f.cents[s] ?: f.cents.getValue(LEVANTINE)
        check(out.none { it.isNaN() }) { "${d.id}: degrees without a jins: ${out.indices.filter { out[it].isNaN() }}" }
        return out.toList()
    }

    private fun degrees(d: Def, semis: IntArray) = semis.mapIndexed { i, s ->
        MaqamDegree(s, ghammaz = i == d.ghammaz, emphasis = i in d.emphasis, passing = i in d.passing)
    }

    fun build(): List<MaqamInfo> = defs().map { d ->
        val asc = d.scale.intervals
        val desc = d.scale.descIntervals
        check((desc == null) == (d.desc == null)) { "${d.id}: descending placements and ScaleType descent must agree" }
        val schools = TuningSchool.entries
        val ca = schools.associateWith { formCents(d, asc, d.asc, it) }
        val cd = if (desc != null) schools.associateWith { formCents(d, desc, d.desc!!, it) } else emptyMap()
        val tonic = if (d.anchor > 0) schools.associateWith { s -> d.scale.intervals[d.anchor] * 100f - ca.getValue(s)[d.anchor] } else emptyMap()
        MaqamInfo(
            id = d.id, scale = d.scale, nameEn = d.en, nameAr = d.ar, nameHe = d.he, aliases = d.aliases.distinct(), family = d.family,
            tonic = d.scale.defaultRoot, lowerJins = d.asc[0].jins, upperJins = d.asc[1].jins,
            ascending = degrees(d, asc), descending = desc?.let { degrees(d, it) },
            centsAsc = ca, centsDesc = cd, sayrEn = d.sayrEn, sayrHe = d.sayrHe, phrases = d.phrases, modulations = d.modulations,
            accompaniment = d.acc, source = d.source + (d.fixed.joinToString("") { "; degree ${it.degree + 1}: ${it.note}" }), tonicCents = tonic,
        )
    }.also { list ->
        val ids = list.map { it.id }.toSet()
        list.forEach { m -> m.modulations.forEach { check(it in ids) { "${m.id}: modulation to unknown $it" } } }
    }

    fun jins(): List<JinsSpec> = JINS

    /** Ajnas placed in a maqam's ascending form: (jins id, degree its tonic is on). */
    fun placements(id: String): List<Pair<String, Int>> = defs().firstOrNull { it.id == id }?.asc?.map { it.jins to it.at } ?: emptyList()
    fun descPlacements(id: String): List<Pair<String, Int>> = defs().firstOrNull { it.id == id }?.desc?.map { it.jins to it.at } ?: emptyList()
    /** Degrees given explicitly (no jins reaches them), with their sources. */
    fun fixedDegrees(id: String): Set<Int> = defs().firstOrNull { it.id == id }?.fixed?.map { it.degree }?.toSet() ?: emptySet()

    /**
     * Cents of every degree (ascending form) as MaqamWorld's own page plays them (from its playNote Hz, relative
     * to the tonic), for comparison in docs/MAQAMAT.md. null = the page does not show that degree.
     */
    val maqamWorldPage: Map<String, List<Float?>> = mapOf(
        "rast" to listOf(0f, 203.9f, 354.6f, 498.0f, 702.0f, 905.9f, 1063.7f),
        "bayati" to listOf(0f, 150.7f, 280.9f, 498.1f, 702.0f, 792.2f, 996.1f),
        "hijaz" to listOf(0f, 123.4f, 425.2f, 498.1f, 702.0f, 792.2f, 996.1f),
        "saba" to listOf(0f, 150.7f, 294.1f, 392.6f, 690.1f, 792.2f, 996.1f),
        "nahawand" to listOf(0f, 203.9f, 289.8f, 498.0f, 702.0f, 837.7f, 1099.3f),
        "kurd" to listOf(0f, 85.9f, 294.1f, 498.1f, 702.0f, 792.2f, 996.1f),
        "ajam" to listOf(0f, 203.9f, 397.3f, 498.0f, 702.0f, 905.9f, 1109.8f),
        "sikah" to listOf(0f, 132.7f, 336.6f, 540.5f, 698.4f, 834.7f, 1038.6f),
        "huzam" to listOf(0f, 132.7f, 336.6f, 472.3f, 733.9f, 834.7f, 1038.6f),
        "suznak" to listOf(0f, 203.9f, 354.6f, 498.0f, 702.0f, 837.7f, 1099.3f),
        "nikriz" to listOf(0f, 203.9f, 327.3f, 629.1f, 702.0f, 905.9f, 996.1f),
        "nawa_athar" to listOf(0f, 203.9f, 327.3f, 629.1f, 702.0f, 837.7f, 1099.3f),
        "hijaz_kar" to listOf(0f, 104.8f, 397.3f, 498.0f, 702.0f, 825.3f, 1103.9f),
        "jiharkah" to listOf(0f, 203.9f, 380.0f, 462.0f, 702.0f, 905.9f, 1063.7f),
        "husseini" to listOf(0f, 150.7f, 294.1f, 498.0f, 702.0f, 852.6f, 996.1f),
        "muhayyar" to listOf(0f, 150.7f, 280.9f, 498.1f, 702.0f, 859.8f, 996.1f),
        "shadd_araban" to listOf(0f, 104.8f, 397.3f, 498.0f, 702.0f, 825.3f, 1103.9f),
        "farahfaza" to listOf(0f, 203.9f, 289.8f, 498.0f, 702.0f, 837.7f, 1099.3f),
        "bastanikar" to listOf(0f, 122.0f, 325.9f, 476.5f, 620.0f, 718.5f, 1016.0f, 1118.1f),
        "iraq" to listOf(0f, 136.3f, 340.2f, 490.8f, 634.3f, 838.2f, 1042.2f),
        "awj_iraq" to listOf(0f, 136.3f, 340.2f, 447.0f, 751.6f, 838.2f, 1132.3f),
        "mustaar" to listOf(0f, 274.6f, 347.4f, 551.3f, 641.5f, 845.4f, 1049.3f),
        "bayati_shuri" to listOf(0f, 150.7f, 294.1f, 498.1f, 633.8f, 895.4f, 996.1f),
        "nairuz" to listOf(0f, 203.9f, 354.6f, 498.0f, 702.0f, 852.6f, 996.1f),
        "mahur" to listOf(0f, 203.9f, 354.6f, 498.0f, 702.0f, 905.9f, 1109.8f),
        "zanjaran" to listOf(0f, 104.8f, 397.3f, 498.0f, 702.0f, 905.9f, 996.1f),
        "shawq_afza" to listOf(0f, 203.9f, 397.3f, 498.0f, 702.0f, 837.7f, 1099.3f),
        "ushaq_masri" to listOf(0f, 203.9f, 294.1f, 498.1f, 702.0f, 852.6f, 996.1f),
        "saba_zamzam" to listOf(0f, 85.9f, 294.1f, 392.6f, 690.1f, 792.2f, 996.1f),
        "athar_kurd" to listOf(0f, 85.9f, 289.8f, 629.1f, 702.0f, 837.7f, 1099.3f),
    )

    /**
     * Cents per absolute pitch class (C..B, offset from equal temperament) of one form of [m] on [root]:
     * pitch classes outside the form are 0.
     */
    fun tuning(m: MaqamInfo, root: Int, school: TuningSchool, descending: Boolean): FloatArray {
        val out = FloatArray(12)
        val degs = if (descending) m.descending ?: m.ascending else m.ascending
        val cents = (if (descending && m.descending != null) m.centsDesc else m.centsAsc).let { it[school] ?: it[LEVANTINE] } ?: return m.scale.tuningCents(root)
        val t = m.tonicCents[school] ?: m.tonicCents[LEVANTINE] ?: 0f
        degs.forEachIndexed { i, d -> out[Math.floorMod(root + d.semi, 12)] = t + cents[i] - 100f * d.semi }
        return out
    }
}
