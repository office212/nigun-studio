package studio.nigun.model

/**
 * Maqam knowledge beyond a list of notes. CONTRACT shared by: the maqam theory work (content,
 * tuning schools, learning screen) and the takht/forms work (accompaniment, taqsim, modulation).
 * Change only together. Every number here must come with a source (see Maqamat.SOURCES and
 * docs/MAQAMAT.md); uncertain values are marked [uncertain] in their note.
 */

/** Tuning traditions: they do not tune the neutral degrees the same, and must never be mixed silently. */
@kotlinx.serialization.Serializable
enum class TuningSchool(val en: String, val he: String) {
    LEVANTINE("Levantine / Syrian", "לבנטינית / סורית"),
    EGYPTIAN("Egyptian", "מצרית"),
    IRAQI("Iraqi", "עיראקית"),
    TURKISH("Turkish (makam)", "טורקית (מקאם)"),
}

/** A jins (tetrachord/pentachord/trichord): the building block of a maqam. */
data class JinsSpec(
    val id: String,
    val nameEn: String,
    val nameAr: String,
    val nameHe: String,
    /** steps above the jins tonic in 12-TET semitones (the key on a keyboard); index 0 is the tonic itself (0) */
    val semis: List<Int>,
    /** cents of each step above the jins tonic (same indices as [semis], so index 0 = 0), per school (falls back to LEVANTINE) */
    val cents: Map<TuningSchool, List<Float>>,
    val note: String = "",
)

/** One degree of a maqam: its keyboard step from the tonic and its role. */
data class MaqamDegree(
    /** semitones above the tonic (the MIDI key that plays it) */
    val semi: Int,
    /** true for the ghammaz (dominant: where the upper jins starts) */
    val ghammaz: Boolean = false,
    /** emphasised in the sayr (melodic path): phrases rest here */
    val emphasis: Boolean = false,
    /** passed over quickly, not dwelt on */
    val passing: Boolean = false,
)

/** A short characteristic phrase: degree indices (0 = tonic; negative = below; may exceed 7) with lengths in beats. */
data class MaqamPhrase(val degrees: List<Int>, val beats: List<Float>, val en: String = "", val he: String = "")

data class MaqamInfo(
    val id: String,
    /** the app's scale entry that plays it (ScaleType) */
    val scale: ScaleType,
    val nameEn: String,
    val nameAr: String,
    val nameHe: String,
    /** other spellings for search: transliterations, Turkish names, common misspellings */
    val aliases: List<String>,
    /** family (the lower jins family, as in MaqamWorld: Rast, Bayati, Sikah, Hijaz, Saba, Nahawand, Kurd, Ajam, Nikriz, Nawa Athar, Mukhalif…) */
    val family: String,
    /** conventional tonic (pitch class, C = 0) */
    val tonic: Int,
    val lowerJins: String,
    val upperJins: String,
    /** ascending degrees (one octave, 7 for heptatonic maqamat) */
    val ascending: List<MaqamDegree>,
    /** descending degrees where they differ from the ascending ones, else null */
    val descending: List<MaqamDegree>? = null,
    /** cents of each degree above the tonic, per school, ascending / descending (falls back to LEVANTINE, then the jins tables) */
    val centsAsc: Map<TuningSchool, List<Float>> = emptyMap(),
    val centsDesc: Map<TuningSchool, List<Float>> = emptyMap(),
    /** the sayr in words */
    val sayrEn: String = "",
    val sayrHe: String = "",
    val phrases: List<MaqamPhrase> = emptyList(),
    /** maqamat it usually modulates to (ids), most common first */
    val modulations: List<String> = emptyList(),
    /** how the takht accompanies it: harmony-light ("drone", "melodic") vs. chords that can work ("light-chords") */
    val accompaniment: String = "melodic",
    /** source(s) for this entry (book, website page, recording), and [uncertain] notes */
    val source: String = "",
    /**
     * Offset of the tonic itself from equal temperament, per school (cents): non-zero only where the
     * tonic is a neutral note (Sikah family: E or B half-flat). Added to every degree by [Maqamat.tuningCents].
     */
    val tonicCents: Map<TuningSchool, Float> = emptyMap(),
)

/** The maqam library (content filled by the maqam theory work). */
object Maqamat {
    val all: List<MaqamInfo> by lazy { MaqamContent.build() }
    private val byId by lazy { all.associateBy { it.id } }
    fun byId(id: String?): MaqamInfo? = id?.let { byId[it] }
    fun forScale(s: ScaleType): MaqamInfo? = all.firstOrNull { it.scale == s }
    val jins: List<JinsSpec> by lazy { MaqamContent.jins() }
    fun jinsById(id: String): JinsSpec? = jins.firstOrNull { it.id == id }
    /** cents of each of the 12 pitch classes above [root] for this maqam and school, ascending or descending */
    fun tuningCents(m: MaqamInfo, root: Int, school: TuningSchool, descending: Boolean): FloatArray = MaqamContent.tuning(m, root, school, descending)
}
