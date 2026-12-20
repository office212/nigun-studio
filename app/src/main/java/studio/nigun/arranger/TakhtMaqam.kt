package studio.nigun.arranger

import studio.nigun.model.MaqamDegree
import studio.nigun.model.MaqamInfo
import studio.nigun.model.MaqamPhrase
import studio.nigun.model.Maqamat
import studio.nigun.model.ScaleType

/**
 * The maqam knowledge the takht, the taqsim drone and the modulation sheet use: [MaqamInfo] from the
 * maqam library (model/MaqamContent, filled by the maqam theory work) when it has the maqam, else a
 * small built-in table for the 14 maqamat the app plays (ScaleType), so the band works before that
 * content lands. The built-in values: ghammaz (where the upper jins starts) and the families per
 * MaqamWorld's maqam pages (maqamworld.com/en/maqam/<name>.php); the emphasis degrees, phrases and
 * the ORDER of the modulations are this app's reading of those pages and of common practice
 * [uncertain: a starting point, replaced by MaqamContent entries when present].
 */
object TakhtMaqam {
    /** "drone": harmony-free (Sikah, Saba, Hijaz, Huzam); "melodic": lines, no chords; "light-chords": dyads may sound (Rast, Nahawand, Ajam) */
    const val DRONE = "drone"; const val MELODIC = "melodic"; const val LIGHT = "light-chords"

    private fun degs(s: ScaleType, ghammaz: Int, emphasis: List<Int>, passing: List<Int> = emptyList()) =
        s.intervals.mapIndexed { i, semi -> MaqamDegree(semi, ghammaz = i == ghammaz, emphasis = i == 0 || i == ghammaz || i in emphasis, passing = i in passing) }

    private fun ph(vararg d: Int, beats: Float = 0.5f, last: Float = 1f) = MaqamPhrase(d.toList(), List(d.size) { if (it == d.size - 1) last else beats })

    private class F(
        val id: String, val s: ScaleType, val en: String, val ar: String, val he: String, val aliases: List<String>, val family: String,
        val lower: String, val upper: String, val gh: Int, val emph: List<Int>, val passing: List<Int>, val phrases: List<MaqamPhrase>,
        val mods: List<String>, val acc: String,
    )

    private val table: List<F> = listOf(
        F("rast", ScaleType.MAQAM_RAST, "Rast", "راست", "ראסט", listOf("rost", "rust"), "Rast", "rast", "rast", 4, listOf(2), listOf(6),
            listOf(ph(0, 1, 2, 3, 4), ph(4, 3, 2, 1, 0, beats = 0.5f, last = 1.5f), ph(2, 3, 4, 5, 4, 3, 2), ph(7, 6, 5, 4, 3, 4)),
            listOf("bayati", "sikah", "nahawand", "suznak", "hijaz", "ajam"), LIGHT),
        F("bayati", ScaleType.MAQAM_BAYATI, "Bayati", "بياتي", "ביאתי", listOf("bayat", "bayyati", "beyati"), "Bayati", "bayati", "nahawand", 3, listOf(2), listOf(1),
            listOf(ph(0, 1, 2, 1, 0), ph(3, 2, 1, 2, 1, 0, last = 1.5f), ph(2, 3, 4, 3, 2), ph(5, 4, 3, 2, 3)),
            listOf("saba", "hijaz", "rast", "nahawand", "kurd", "sikah"), MELODIC),
        F("hijaz", ScaleType.MAQAM_HIJAZ, "Hijaz", "حجاز", "חיג'אז", listOf("hejaz", "hicaz", "higaz"), "Hijaz", "hijaz", "nahawand", 3, listOf(2), listOf(1),
            listOf(ph(0, 1, 2, 1, 0), ph(3, 2, 1, 2, 1, 0, last = 1.5f), ph(2, 3, 4, 3, 2, 1), ph(5, 4, 3, 2, 1, 0)),
            listOf("bayati", "rast", "saba", "nahawand", "kurd"), DRONE),
        F("saba", ScaleType.MAQAM_SABA, "Saba", "صبا", "צבא", listOf("sabah", "saba"), "Saba", "saba", "hijaz", 2, listOf(3), listOf(1),
            listOf(ph(0, 1, 2, 1, 0), ph(2, 3, 2, 1, 2, 1, 0, last = 1.5f), ph(3, 4, 3, 2), ph(1, 2, 3, 2, 1, 0)),
            listOf("bayati", "hijaz", "ajam", "nahawand"), DRONE),
        F("nahawand", ScaleType.MAQAM_NAHAWAND, "Nahawand", "نهاوند", "נהוואנד", listOf("nahavend", "nihavend", "nahawend"), "Nahawand", "nahawand", "hijaz", 4, listOf(2), listOf(6),
            listOf(ph(0, 1, 2, 3, 4), ph(4, 3, 2, 1, 0, last = 1.5f), ph(2, 3, 4, 5, 6, 7), ph(7, 6, 5, 4, 3, 2)),
            listOf("hijaz", "kurd", "rast", "bayati", "ajam"), LIGHT),
        F("kurd", ScaleType.MAQAM_KURD, "Kurd", "كرد", "כורד", listOf("kurdi", "kürdi"), "Kurd", "kurd", "nahawand", 3, listOf(2), listOf(1),
            listOf(ph(0, 1, 2, 1, 0), ph(3, 2, 1, 0, last = 1.5f), ph(2, 3, 4, 3, 2), ph(4, 5, 4, 3, 2, 1)),
            listOf("bayati", "hijaz", "nahawand", "saba"), MELODIC),
        F("ajam", ScaleType.MAQAM_AJAM, "Ajam", "عجم", "עג'ם", listOf("ajam ushayran", "acem"), "Ajam", "ajam", "ajam", 4, listOf(2), listOf(6),
            listOf(ph(0, 1, 2, 3, 4), ph(4, 3, 2, 1, 0, last = 1.5f), ph(2, 4, 5, 4, 2), ph(7, 6, 5, 4)),
            listOf("nahawand", "rast", "kurd", "jiharkah"), LIGHT),
        F("sikah", ScaleType.MAQAM_SIKAH, "Sikah", "سيكاه", "סיכא", listOf("segah", "sika", "seekah"), "Sikah", "sikah", "rast", 2, listOf(4), listOf(1),
            listOf(ph(0, 1, 2, 1, 0), ph(2, 3, 4, 3, 2, 1, 0, last = 1.5f), ph(-1, 0, 1, 0), ph(4, 3, 2, 1, 0)),
            listOf("rast", "huzam", "bayati", "hijaz"), DRONE),
        F("huzam", ScaleType.MAQAM_HUZAM, "Huzam", "هزام", "הוזאם", listOf("hozam", "huzzam", "hüzzam"), "Sikah", "sikah", "hijaz", 2, listOf(4), listOf(1),
            listOf(ph(0, 1, 2, 1, 0), ph(2, 3, 4, 3, 2, 1, 0, last = 1.5f), ph(4, 5, 4, 3, 2)),
            listOf("sikah", "rast", "hijaz"), DRONE),
        F("suznak", ScaleType.MAQAM_SUZNAK, "Suznak", "سوزناك", "סוזנאכ", listOf("suzinak", "suzinak"), "Rast", "rast", "hijaz", 4, listOf(2), listOf(6),
            listOf(ph(0, 1, 2, 3, 4), ph(4, 5, 6, 5, 4, 3, 2), ph(4, 3, 2, 1, 0, last = 1.5f)),
            listOf("rast", "hijaz", "nahawand"), MELODIC),
        F("nakriz", ScaleType.MAQAM_NAKRIZ, "Nikriz", "نكريز", "ניכריז", listOf("nakriz", "nikris", "nikriz"), "Nikriz", "nikriz", "nahawand", 4, listOf(3), listOf(1),
            listOf(ph(0, 1, 2, 3, 2, 1, 0), ph(3, 4, 3, 2, 1, 0, last = 1.5f), ph(4, 5, 6, 5, 4)),
            listOf("nahawand", "rast", "nawa_athar"), MELODIC),
        F("nawa_athar", ScaleType.MAQAM_NAWA_ATHAR, "Nawa Athar", "نوا أثر", "נווה את'ר", listOf("nawa athar", "neveser", "nawather"), "Nikriz", "nikriz", "hijaz", 4, listOf(3), listOf(1),
            listOf(ph(0, 1, 2, 3, 2, 1, 0), ph(4, 5, 6, 5, 4, 3), ph(3, 2, 1, 0, last = 1.5f)),
            listOf("nakriz", "nahawand", "hijaz"), MELODIC),
        F("hijaz_kar", ScaleType.MAQAM_HIJAZ_KAR, "Hijaz Kar", "حجاز كار", "חיג'אז כאר", listOf("hijazkar", "hicazkar", "shahnaz", "shehnaz"), "Hijaz", "hijaz", "hijaz", 4, listOf(2), listOf(1),
            listOf(ph(0, 1, 2, 1, 0), ph(4, 5, 6, 5, 4, 3, 2), ph(3, 2, 1, 0, last = 1.5f)),
            listOf("nahawand", "kurd", "hijaz"), DRONE),
        F("jiharkah", ScaleType.MAQAM_JIHARKAH, "Jiharkah", "جهاركاه", "ג'יחארקאה", listOf("jaharkah", "cargah", "çargah"), "Ajam", "jiharkah", "rast", 4, listOf(2), listOf(6),
            listOf(ph(0, 1, 2, 3, 4), ph(4, 3, 2, 1, 0, last = 1.5f), ph(2, 3, 4, 3, 2)),
            listOf("rast", "ajam", "nahawand"), LIGHT),
    )

    private const val SRC = "Ghammaz and family: MaqamWorld maqam pages; emphasis, phrases, modulation order: app's built-in reading [uncertain] (until MaqamContent has this maqam)"

    private val fallback: List<MaqamInfo> by lazy {
        table.map { f ->
            MaqamInfo(f.id, f.s, f.en, f.ar, f.he, f.aliases, f.family, f.s.defaultRoot, f.lower, f.upper,
                degs(f.s, f.gh, f.emph, f.passing),
                f.s.descIntervals?.let { d -> d.mapIndexed { i, semi -> MaqamDegree(semi, ghammaz = i == f.gh, emphasis = i == 0 || i == f.gh || i in f.emph) } },
                phrases = f.phrases, modulations = f.mods, accompaniment = f.acc, source = SRC)
        }
    }

    /** Every maqam the takht knows (the library's first, the built-in ones it lacks after). */
    val all: List<MaqamInfo> get() = Maqamat.all + fallback.filter { fb -> Maqamat.all.none { it.scale == fb.scale } }

    fun byId(id: String?): MaqamInfo? = id?.let { Maqamat.byId(it) ?: fallback.firstOrNull { f -> f.id == it } ?: all.firstOrNull { m -> m.aliases.any { a -> a.equals(it, true) } } }
    fun forScale(s: ScaleType?): MaqamInfo? = s?.let { Maqamat.forScale(it) ?: fallback.firstOrNull { f -> f.scale == it } }

    /** degree index of the ghammaz (the fifth degree when the entry does not mark one) */
    fun ghammaz(m: MaqamInfo): Int = m.ascending.indexOfFirst { it.ghammaz }.takeIf { it > 0 } ?: minOf(4, m.ascending.size - 1)
    fun ghammazSemi(m: MaqamInfo): Int = m.ascending[ghammaz(m)].semi
    /** tonic, ghammaz and the emphasised degrees (indices) */
    fun anchors(m: MaqamInfo): List<Int> = (listOf(0, ghammaz(m)) + m.ascending.indices.filter { m.ascending[it].emphasis }).distinct().sorted()
    fun phrases(m: MaqamInfo): List<MaqamPhrase> = m.phrases.ifEmpty { fallback.firstOrNull { it.scale == m.scale }?.phrases.orEmpty() }.ifEmpty {
        listOf(ph(0, 1, 2, 1, 0), ph(4, 3, 2, 1, 0, last = 1.5f))
    }
    fun accompaniment(m: MaqamInfo): String = when (m.accompaniment) { DRONE, MELODIC, LIGHT -> m.accompaniment; else -> MELODIC }

    /** Modulations from [m] the app can play (known maqamat), most common first. */
    fun modulations(m: MaqamInfo): List<MaqamInfo> = m.modulations.mapNotNull { byId(it) }.filter { it.id != m.id }.distinctBy { it.scale }

    /**
     * Where the new maqam's tonic goes when modulating from [from] on [root]: the new maqam keeps its
     * conventional tonic relative to the old one (Rast C -> Bayati D, Bayati D -> Saba D, Rast C ->
     * Sikah E half-flat ...). [uncertain: some modulations sit elsewhere, e.g. Nahawand on G inside
     * Rast; the conventional-tonic rule is a reasonable default the player can change].
     */
    fun modulationRoot(from: MaqamInfo?, root: Int, to: MaqamInfo): Int =
        if (from == null) to.tonic else Math.floorMod(root + to.tonic - from.tonic, 12)
}
