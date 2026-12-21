package studio.nigun.ui.theme

import studio.nigun.model.MaqamInfo

/**
 * One way to show a name with its Arabic original, everywhere a maqam, jins or iqa' is named:
 * "Rast · راست" / "ראסט · راست". The Arabic always comes from the data (Maqamat, rhythm library),
 * never from a translated string, so every screen spells it the same way.
 */
object Names {
    const val SEP = " · "
    private val arabicScript = Regex("[\\u0600-\\u06FF]")
    /** " (رست)" style suffixes some older strings carried: dropped so the data's spelling is the only one */
    private val arabicParen = Regex("\\s*\\([^)]*[\\u0600-\\u06FF][^)]*\\)")

    fun hasArabic(s: String) = arabicScript.containsMatchIn(s)

    /** [local] followed by [arabic] when there is one and [local] does not already carry Arabic. */
    fun withArabic(local: String, arabic: String?): String {
        val base = local.replace(arabicParen, "").trim()
        return if (arabic.isNullOrBlank() || hasArabic(base)) base else base + SEP + arabic
    }

    /** The local name alone (no Arabic): for tight chips that show the Arabic on a second line. */
    fun local(m: MaqamInfo, hebrew: Boolean) = if (hebrew) m.nameHe else m.nameEn

    fun maqam(m: MaqamInfo, hebrew: Boolean) = withArabic(local(m, hebrew), m.nameAr)
}
