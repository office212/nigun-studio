package studio.nigun.arranger

import studio.nigun.model.MaqamInfo
import studio.nigun.rhythm.Dn

/**
 * The takht styles, the free taqsim band and the wedding bands. Every one is built for a maqam; the
 * same style for another maqam is "<id>@<maqam id>" (built on demand, what a modulation switches to),
 * the taqsim band for a maqam is "taqsim.<maqam id>".
 */
internal object TakhtStyles {
    val specs: List<Takht.Spec> = listOf(
        Takht.Spec("takht.classic", "Classical takht", "טאח'ת קלאסי", "maqsum", "bayati",
            "Qanun holding the melody, oud ornaments, violins in unison, cello on the maqam's anchors, a drone of tonic and ghammaz, darbuka and riq leading.",
            "קאנון שמחזיק את המלודיה, עוד שמקשט, כינורות באוניסון, צ'לו על עוגני המקאם, דרון של טוניקה וע'מאז, דרבוקה וריק מובילים.",
            // the classical takht's percussion is the riq: the maqsum on its skin and jingles
            tempo = 96, tags = listOf("classical", "tarab"), drumPreset = "perc.riq", drumRemap = StyleContent.TO_RIQ, drumEn = "Riq", drumHe = "ריק", feel = 110),
        Takht.Spec("takht.samai", "Sama'i", "סמאעי", "samai_thaqil", "rast",
            "The sama'i's 10/8 (sama'i thaqil) with the takht: qanun and violins on the khana's phrases, cello on the anchors.",
            "ה-10/8 של הסמאעי (סמאעי ת'קיל) עם הטאח'ת: קאנון וכינורות על משפטי הח'אנה, צ'לו על העוגנים.",
            tempo = 110, tags = listOf("classical", "samai", "form"), drumPreset = "perc.riq", drumRemap = StyleContent.TO_RIQ, drumEn = "Riq", drumHe = "ריק", feel = 115),
        Takht.Spec("takht.muwashshah", "Muwashshah", "מוושח", "dawr_hindi", "hijaz",
            "Muwashshah accompaniment on dawr hindi (7/8): the takht in heterophony with the singer.",
            "ליווי מוושח בדאוור הינדי (7/8): הטאח'ת בהטרופוניה עם הזמר.",
            // the clay darbuka (a separate riq would be a seventh part)
            tempo = 104, tags = listOf("classical", "muwashshah", "form"), drumPreset = "perc.darbuka", feel = 110),
        Takht.Spec("takht.longa", "Longa", "לונגה", "malfuf", "nahawand",
            "Fast 2/4 for a longa: qanun runs, violins in unison, cello on the anchors, riq driving.",
            "2/4 מהיר ללונגה: ריצות קאנון, כינורות באוניסון, צ'לו על העוגנים, ריק דוחף.",
            tempo = 152, tags = listOf("classical", "longa", "form"), drumPreset = "perc.riq", drumRemap = StyleContent.TO_RIQ, drumEn = "Riq", drumHe = "ריק", feel = 90),
        Takht.Spec("takht.wahda", "Takht (wahda, Saba)", "טאח'ת (וחדה, צבא)", "wahda", "saba",
            "Slow wahda for a song in Saba: the drone holds tonic and ghammaz, the qanun answers, no chords at all.",
            "וחדה איטית לשיר בצבא: הדרון מחזיק טוניקה וע'מאז, הקאנון עונה, בלי אקורדים בכלל.",
            // a slow song: the def (frame drum with rings) instead of the darbuka
            tempo = 76, tags = listOf("classical", "saba"), drumPreset = "perc.daf", drumRemap = StyleContent.TO_DAF, drumEn = "Def", drumHe = "דף", feel = 125),
        Takht.Spec("takht.sikah", "Takht (baladi, Sikah)", "טאח'ת (בלדי, סיכא)", "baladi", "sikah",
            "Baladi in Sikah: everything melodic and droned, the qanun and violins on the Sikah phrases.",
            "בלדי בסיכא: הכול מלודי ודרוני, הקאנון והכינורות על משפטי הסיכא.",
            // the Egyptian aluminium darbuka (its riq layer on top)
            tempo = 92, tags = listOf("sikah"), drumPreset = "perc.darbuka.egyptian"),
    )

    private fun spec(id: String) = specs.firstOrNull { it.id == id }

    /** Levantine dabke: tabl and darbuka with the claps, a mijwiz-like reed, bass on the anchors, keyboard dyads on the teks. */
    private fun dabke(id: String, en: String, he: String, info: MaqamInfo, wedding: Boolean): BandStyle {
        val m = Takht.M(info)
        val r = StyleContent.rhythm("dabke_wedding")
        val parts = ArrayList<PartSpec>()
        // the wedding band's bass bounces: the tonic on the doums with its octave on the off-eighth, the ghammaz on the teks
        // (the dabke line keeps the takht's bass on the maqam's anchors)
        parts += PartSpec(part(PartRole.BASS, "bass.finger", "Bass", "בס", 28, 60, -1f), main = if (!wedding) Takht.bass(m) else { c, bar ->
            val lows = c.lows.filter { it < c.barQ }.ifEmpty { listOf(0.0) }
            val backs = c.backs.filter { it < c.barQ && lows.none { l -> kotlin.math.abs(l - it) < 0.1 } }
            lows.flatMap { q -> listOf(N(q, 0.4, m.p(0, 36), 0.85f)) + (if (lows.none { kotlin.math.abs(it - q - 0.5) < 0.1 } && backs.none { kotlin.math.abs(it - q - 0.5) < 0.1 } && q + 0.5 < c.barQ)
                listOf(N(q + 0.5, 0.35, m.p(0, 48), 0.55f)) else emptyList()) } +
                backs.map { N(it, 0.35, m.p(if (bar % 2 == 1 && it == backs.last()) m.n - 1 else m.gh, 36), 0.62f) }
        }).also { it.vary = false }
        if (wedding) parts += PartSpec(part(PartRole.DRUMS, "drums.world", "Claps", "מחיאות כפיים", 0, 127, -6f, 0.25f), main = Gen.claps())
        if (wedding) parts += PartSpec(part(PartRole.PHRASE, "organ.mizrahi", "Keyboard", "קלידים", 48, 84, -5f, -0.25f), scale = m.s, main = { c, bar ->
            // offbeat dyads (tonic + ghammaz), never a triad
            c.backs.filter { it < c.barQ }.flatMap { q -> listOf(N(q, 0.3, m.p(0, 60), 0.6f), N(q, 0.3, m.p(m.gh, 60), 0.5f)) } +
                if (c.energy >= 2) c.beats.map { it + c.beatQ / 2 }.filter { q -> q < c.barQ && c.backs.none { kotlin.math.abs(it - q) < 0.1 } }
                    .map { N(it, 0.2, m.p(if (bar % 2 == 0) 0 else m.gh, 72), 0.42f) } else emptyList()
        })
        parts += PartSpec(part(PartRole.PHRASE, "mizmar", if (wedding) "Mizmar" else "Mijwiz (reed)", if (wedding) "מזמאר" else "מיג'וויז (קנה)", 60, 91, -2f, 0.2f), scale = m.s, main = Takht.qanun(m))
        if (wedding) parts += PartSpec(part(PartRole.PHRASE, "violin.arabic.tarab", "Violins", "כינורות", 55, 88, -6f, -0.15f), scale = m.s, main = Takht.strings(m))
        else parts += PartSpec(part(PartRole.PAD, "str.slow", "Drone", "דרון", 40, 72, -12f, 0.1f).copy(lagMs = 12), voicing = intArrayOf(48, m.p(m.gh, 48)), main = Takht.drone(m))
        val meta = StyleContent.meta(id, en, he, StyleGroup.ORIENTAL, r, if (wedding) 132 else 124, m.s, chordFollow = false,
            descEn = if (wedding) "A Levantine wedding: tabl and darbuka with the hand claps, a mizmar on the maqam's phrases, keyboard dyads on the teks, violins in unison."
                else "Dabke line dance: tabl and darbuka on nawari, claps, a reed on the maqam's phrases, the bass on the maqam's anchors.",
            descHe = if (wedding) "חתונה לבנטינית: תבל ודרבוקה עם מחיאות כפיים, מזמאר על משפטי המקאם, קלידים בצמדים על הטק, כינורות באוניסון."
                else "ריקוד דבקה: תבל ודרבוקה בנוארי, מחיאות כפיים, כלי נשיפה על משפטי המקאם, בס על עוגני המקאם.",
            tags = listOf("dabke", "wedding", "levant", "maqam:" + info.id, "acc:" + m.kind))
        // the wedding band starts a step up (its Main A is the rhythm's B, with the hand claps) on the aluminium darbuka
        return Assembler.build(meta, if (wedding) StyleContent.drums("dabke_wedding", "drums.oriental", listOf("B", "C", "D"), "Tabl & darbuka", "תבל ודרבוקה")
            else StyleContent.drums("dabke_wedding", r.kit, null, "Tabl & darbuka", "תבל ודרבוקה"), parts, 2, 2)
    }

    /** Egyptian zaffa: tabl, darbuka and sagat leading the procession, mizmar and trumpet on the maqam. */
    private fun zaffa(info: MaqamInfo): BandStyle {
        val m = Takht.M(info)
        val r = StyleContent.rhythm("zaffa_wedding")
        val parts = listOf(
            PartSpec(part(PartRole.DRUMS, "perc.sagat", "Sagat", "צאגאת", 0, 127, -6f, 0.3f).copy(lagMs = 0), main = { c, _ ->
                (0 until (c.barQ / 0.5).toInt()).map { k -> N(k * 0.5, 0.1, if (k % 2 == 0) Dn.SAGAT_CLOSED else Dn.SAGAT_OPEN, if (k % 2 == 0) 0.6f else 0.42f) } }),
            // the procession's bass walks on every beat: tonic, ghammaz, tonic, the anchor below
            PartSpec(part(PartRole.BASS, "bass.finger", "Bass", "בס", 28, 60, -1f), main = { c, bar ->
                c.beats.filter { it < c.barQ }.mapIndexed { i, q -> N(q, c.beatQ * 0.8, m.p(when (i % 4) { 0, 2 -> 0; 1 -> m.gh; else -> if (bar % 2 == 0) m.gh else -1 }, 36), if (i == 0) 0.85f else 0.68f) }
            }).also { it.vary = false },
            PartSpec(part(PartRole.PHRASE, "mizmar", "Mizmar", "מזמאר", 60, 91, -2f, 0.2f), scale = m.s, main = Takht.qanun(m)),
            PartSpec(part(PartRole.PHRASE, "wind.trumpet", "Trumpet", "חצוצרה", 58, 84, -6f, -0.2f), scale = m.s, main = Takht.strings(m)),
            PartSpec(part(PartRole.PAD, "str.slow", "Drone", "דרון", 40, 72, -12f, 0.1f).copy(lagMs = 12), voicing = intArrayOf(48, m.p(m.gh, 48)), main = Takht.drone(m)),
        )
        val meta = StyleContent.meta("wedding.zaffa", "Zaffa (wedding)", "זפה (חתונה)", StyleGroup.ORIENTAL, r, 104, m.s, chordFollow = false,
            descEn = "The wedding procession: tabl, darbuka and sagat leading, mizmar and trumpet on the maqam, the bass on its anchors.",
            descHe = "תהלוכת החתונה: תבל, דרבוקה וצאגאת מובילים, מזמאר וחצוצרה על המקאם, הבס על עוגניו.",
            tags = listOf("zaffa", "wedding", "egypt", "maqam:" + info.id, "acc:" + m.kind))
        return Assembler.build(meta, StyleContent.drums("zaffa_wedding", r.kit, null, "Tabl & darbuka", "תבל ודרבוקה"), parts, 2, 2)
    }

    /** Modern Mizrahi: a tight kit on maqsum, synth bass on the anchors, a synth lead with the maqam's quarter tones, a synth drone. */
    private fun modern(info: MaqamInfo): BandStyle {
        val m = Takht.M(info)
        val r = StyleContent.rhythm("mizrahi_pop_maqsum")
        val parts = listOf(
            PartSpec(part(PartRole.BASS, "bass.synth", "Synth bass", "בס סינתי", 28, 60, -1f), main = Takht.bass(m)).also { it.vary = false },
            PartSpec(part(PartRole.PHRASE, "lead.mizrahi", "Synth lead", "סולו סינתי", 60, 96, -3f, 0.25f), scale = m.s, main = Takht.qanun(m)),
            PartSpec(part(PartRole.PHRASE, "synth.pluck", "Pluck", "פלאק", 43, 84, -7f, -0.25f), scale = m.s, main = Takht.oud(m)),
            PartSpec(part(PartRole.PAD, "pad.warm", "Synth drone", "דרון סינתי", 40, 76, -10f), voicing = intArrayOf(48, m.p(m.gh, 48)), main = Takht.drone(m)),
        )
        val meta = StyleContent.meta("mizrahi.synth_maqam", "Modern Mizrahi (synth, quarter tones)", "מזרחי מודרני (סינתי, רבעי טונים)", StyleGroup.ORIENTAL, r, 104, m.s,
            chordFollow = false,
            descEn = "Modern Mizrahi pop on maqsum with synths that play the maqam itself: quarter tones in the lead, the bass on the maqam's anchors, a drone instead of chords.",
            descHe = "פופ מזרחי מודרני במקסום עם סינתים שמנגנים את המקאם עצמו: רבעי טונים בסולו, הבס על עוגני המקאם, דרון במקום אקורדים.",
            tags = listOf("mizrahi", "synth", "quarter tones", "maqam:" + info.id, "acc:" + m.kind))
        // electronic: the 909 kit, starting from the rhythm's fuller B (the maqsum pop band is the tight kit on its A)
        return Assembler.build(meta, StyleContent.drums("mizrahi_pop_maqsum", "drums.909", listOf("B")), parts)
    }

    private fun info(id: String) = TakhtMaqam.byId(id) ?: error("no maqam $id")

    fun all(): List<BandStyle> = specs.map { Takht.build(it) } + listOf(
        dabke("wedding.dabke", "Dabke (tabl and reed)", "דבקה (תבל וכלי נשיפה)", info("bayati"), wedding = false),
        dabke("wedding.levant", "Levantine wedding", "חתונה לבנטינית", info("rast"), wedding = true),
        zaffa(info("rast")),
        modern(info("rast")),
        taqsimFor(info("bayati")),
        taqsimFor(info("rast")),
    )

    fun taqsimFor(info: MaqamInfo): BandStyle = Takht.taqsim("taqsim." + info.id, "Taqsim (${info.nameEn})", "תקסים (${info.nameHe})", info,
        "Free time: no drums, a cello on the tonic and a soft drone of tonic and ghammaz that follows your taqsim (it moves to the ghammaz when you dwell on the upper jins).",
        "זמן חופשי: בלי תופים, צ'לו על הטוניקה ודרון רך של טוניקה וע'מאז שעוקב אחרי התקסים שלך (עובר לע'מאז כשאתה שוהה בג'נס העליון).")

    /** "taqsim.<maqam>", "<takht or wedding id>@<maqam>": the band for another maqam, built on demand. */
    fun dynamic(id: String): BandStyle? {
        if (id.startsWith("taqsim.")) return TakhtMaqam.byId(id.removePrefix("taqsim."))?.let { taqsimFor(it) }
        val at = id.indexOf('@').takeIf { it > 0 } ?: return null
        val base = id.substring(0, at)
        val info = TakhtMaqam.byId(id.substring(at + 1)) ?: return null
        spec(base)?.let { return Takht.build(it, info, "@" + info.id) }
        return when (base) {
            "wedding.dabke" -> dabke(id, "Dabke (tabl and reed)", "דבקה (תבל וכלי נשיפה)", info, false)
            "wedding.levant" -> dabke(id, "Levantine wedding", "חתונה לבנטינית", info, true)
            else -> null
        }
    }

    /** The id of [styleId]'s band in maqam [maqamId] (null when the style is not a maqam band that can be rebuilt). */
    fun idFor(styleId: String, maqamId: String): String? {
        val base = styleId.substringBefore('@')
        return when {
            base.startsWith("taqsim.") -> "taqsim.$maqamId"
            spec(base) != null || base == "wedding.dabke" || base == "wedding.levant" -> "$base@$maqamId"
            else -> null
        }
    }
}
