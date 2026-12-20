package studio.nigun.model

import java.text.Normalizer
import kotlin.random.Random

/**
 * Working with maqamat beyond the data: pitches of degrees in either form, steps that know their
 * direction, the roles of degrees, the sayr as a path of stations, search in Hebrew / Arabic / English,
 * the project's tuning (school + the player's own fine tuning) and qanun mandals.
 *
 * For the takht / forms work: everything here is pure (no Android), use it from the composer, arranger
 * and the taqsim / longa builders.
 */

/** Pitches (MIDI) and roles. Degree indices: 0 = tonic, 7 (for a heptatonic maqam) = octave, negative = below. */
fun Maqamat.size(m: MaqamInfo): Int = m.ascending.size

/** Semitones above the tonic of [degree] (any integer) in the ascending or descending form. */
fun Maqamat.semiOf(m: MaqamInfo, degree: Int, descending: Boolean = false): Int {
    val degs = if (descending) m.descending ?: m.ascending else m.ascending
    val n = degs.size
    return Math.floorDiv(degree, n) * 12 + degs[Math.floorMod(degree, n)].semi
}

/** MIDI note of [degree] with the maqam on [root] (pitch class) in the octave starting at [base] (C of that octave). */
fun Maqamat.pitch(m: MaqamInfo, root: Int, degree: Int, base: Int = 60, descending: Boolean = false): Int =
    base + Math.floorMod(root, 12) + semiOf(m, degree, descending)

/** Degree (0 until size, plus octave * size) of a MIDI note in either form, or null when it is not in the maqam. */
fun Maqamat.degreeOf(m: MaqamInfo, root: Int, pitch: Int, base: Int = 60): Int? {
    val rel = pitch - base - Math.floorMod(root, 12)
    val oct = Math.floorDiv(rel, 12); val pc = Math.floorMod(rel, 12)
    val i = m.ascending.indexOfFirst { it.semi == pc }.takeIf { it >= 0 } ?: m.descending?.indexOfFirst { it.semi == pc }?.takeIf { it >= 0 } ?: return null
    return oct * m.ascending.size + i
}

/**
 * The note [steps] degrees from [pitch] (snapped into the maqam first): an upward step uses the ascending
 * form, a downward step the descending one — "the melody knows which way it goes".
 */
fun Maqamat.stepTo(m: MaqamInfo, root: Int, pitch: Int, steps: Int): Int {
    val base = m.scale.snap(root, pitch, Descent.AUTO)
    val d = degreeOf(m, root, base, 0) ?: return base
    return pitch(m, root, d + steps, 0, descending = steps < 0)
}

fun Maqamat.ghammazDegree(m: MaqamInfo): Int = m.ascending.indexOfFirst { it.ghammaz }.coerceAtLeast(0)
fun Maqamat.emphasisDegrees(m: MaqamInfo): List<Int> = m.ascending.indices.filter { m.ascending[it].emphasis }
fun Maqamat.passingDegrees(m: MaqamInfo): List<Int> = m.ascending.indices.filter { m.ascending[it].passing }

/** A jins as it sits in a maqam: which degrees it covers (indices in the ascending form, may reach the octave). */
data class JinsRegion(val jins: JinsSpec, val fromDegree: Int, val toDegree: Int)

/** The ajnas of [m] in order, lower first (ascending form, or the descending form's where it differs). */
fun Maqamat.regions(m: MaqamInfo, descending: Boolean = false): List<JinsRegion> =
    (if (descending && m.descending != null) MaqamContent.descPlacements(m.id) else MaqamContent.placements(m.id)).mapNotNull { (id, at) ->
        jinsById(id)?.let { JinsRegion(it, at, at + it.semis.size - 1) }
    }

/** Maqamat to modulate to from [m], most common first; [root] is where [m] sits, the result is where each target sits. */
fun Maqamat.modulationTargets(m: MaqamInfo, root: Int = m.tonic): List<Pair<MaqamInfo, Int>> =
    m.modulations.mapNotNull { byId(it) }.map { t -> t to Math.floorMod(t.tonic + root - m.tonic, 12) }

/** Pitches and lengths (beats) of a characteristic phrase; a step down takes the descending form. */
fun Maqamat.phraseNotes(m: MaqamInfo, root: Int, phrase: MaqamPhrase, base: Int = 60): List<Pair<Int, Float>> {
    var prev = phrase.degrees.firstOrNull() ?: 0
    return phrase.degrees.mapIndexed { i, d ->
        val desc = i > 0 && d < prev
        prev = d
        pitch(m, root, d, base, desc) to phrase.beats.getOrElse(i) { 0.5f }
    }
}

/** The scale up to the octave and back, each direction in its own form (for the "play the scale" button). */
fun Maqamat.scaleRun(m: MaqamInfo, root: Int, base: Int = 60): List<Int> {
    val n = m.ascending.size
    val up = (0..n).map { pitch(m, root, it, base, false) }
    val down = (n - 1 downTo 0).map { pitch(m, root, it, base, true) }
    return up + down
}

/**
 * The sayr as a path of stations (degrees the melody heads for, phrase by phrase) over [phrases]
 * phrases: start in the lower jins around the tonic, lean on the emphasised degrees, reach the
 * ghammaz, open the upper jins (and the octave for a long path), then come down through the
 * descending form and close on the tonic. Maqamat sung from the top (Muhayyar, Awj Iraq) start high.
 */
fun Maqamat.sayrStations(m: MaqamInfo, phrases: Int, r: Random = Random(0)): List<Int> {
    val n = m.ascending.size
    val g = ghammazDegree(m)
    val emph = emphasisDegrees(m).filter { it in 1 until g }.ifEmpty { listOf((g / 2).coerceAtLeast(1)) }
    val fromTop = m.id == "muhayyar" || m.id == "awj_iraq"
    val climb = buildList {
        add(0)
        add(emph[r.nextInt(emph.size)])
        add(g)
        if (phrases >= 5) add(if (r.nextBoolean()) n else (g + n) / 2)
        add(g)
        add(emph.last())
        add(0)
    }
    val path = if (fromTop) listOf(n, (g + n) / 2, g) + climb.drop(3) else climb
    if (phrases <= path.size) return path.take(phrases - 1) + 0
    // longer: dwell on the middle stations
    val out = ArrayList<Int>()
    val extra = phrases - path.size
    path.forEachIndexed { i, s -> out += s; if (i in 1 until path.size - 1 && out.size - i <= extra) out += s }
    return out.take(phrases - 1) + 0
}

// ------------------------------------------------------------------------------------- search

object MaqamSearch {
    private val arabicMarks = Regex("[\\u064B-\\u065F\\u0670\\u0640]")        // harakat, superscript alif, tatweel
    private val hebrewMarks = Regex("[\\u0591-\\u05C7]")                       // niqqud and cantillation

    /** Folds case, diacritics (Latin, Arabic harakat, Hebrew niqqud), hamza and alif forms, apostrophes and geresh. */
    fun norm(s: String): String {
        var t = Normalizer.normalize(s.lowercase(), Normalizer.Form.NFD).replace(Regex("[\\u0300-\\u036f]"), "")
        t = t.replace(arabicMarks, "").replace(hebrewMarks, "")
        t = t.replace('أ', 'ا').replace('إ', 'ا').replace('آ', 'ا').replace('ٱ', 'ا').replace('ى', 'ي').replace('ة', 'ه').replace('ؤ', 'و').replace('ئ', 'ي').replace("ء", "")
        t = t.replace('ך', 'כ').replace('ם', 'מ').replace('ן', 'נ').replace('ף', 'פ').replace('ץ', 'צ')
        t = t.replace(Regex("['’‘ʿʾ`´׳״\"]"), "").replace('-', ' ').replace('_', ' ')
        // Latin spelling variants: ı (Turkish dotless i), ş, ç, double letters, "kh"/"h", "ou"/"u", "ee"/"i"
        t = t.replace('ı', 'i').replace("sh", "s").replace("ş", "s").replace("ç", "c").replace("ch", "c").replace("kh", "h").replace("ou", "u").replace("ee", "i")
        t = t.replace(Regex("([a-z])\\1"), "$1")
        return t.replace(Regex("\\s+"), " ").trim()
    }

    private fun squash(s: String) = s.replace(" ", "")

    /**
     * Consonant skeleton for spellings that differ in vowels: Latin vowels and h, Hebrew matres lectionis
     * (א ה ו י) and ע, Arabic long vowels (ا و ي) and ه / ع. "Rest" ~ "Rast", "אג'ם" ~ "עג'ם", "סיקה" ~ "סיכה" (with ק/כ).
     */
    fun skeleton(s: String) = squash(norm(s)).replace(Regex("[aeiouyhאהויעاويهع]"), "").replace('ק', 'כ').replace('ט', 'ת').replace('q', 'k')

    /** Every name and alias of a maqam, normalised. */
    fun keys(m: MaqamInfo): List<String> = (listOf(m.id, m.nameEn, m.nameAr, m.nameHe, m.family) + m.aliases).map { norm(it) }

    /** Maqamat whose names or aliases contain the query (Hebrew, Arabic script or Latin), best first. */
    fun search(query: String): List<MaqamInfo> {
        val q = norm(query)
        if (q.isEmpty()) return Maqamat.all
        val qs = squash(q)
        val sk = skeleton(query)
        fun score(m: MaqamInfo): Int {
            val ks = keys(m)
            return when {
                ks.any { it == q || squash(it) == qs } -> 0
                ks.any { it.startsWith(q) || squash(it).startsWith(qs) } -> 1
                ks.any { squash(it).contains(qs) } -> 2
                sk.length >= 2 && ks.any { skeleton(it).startsWith(sk) } -> 3
                else -> 9
            }
        }
        return Maqamat.all.map { it to score(it) }.filter { it.second < 9 }.sortedBy { it.second }.map { it.first }
    }
}

// ------------------------------------------------------------------------------------- tuning

object MaqamTuning {
    /**
     * The engine's 12-entry table for [m] on [root]: both forms (ascending and descending) and the player's
     * offsets ([offsets]: 12 entries, by semitone above the tonic). Where the two forms tune the SAME pitch
     * class differently (Nahawand's A-flat: raised in the Hijaz going up, plain in the Kurd coming down) the
     * engine has one value per pitch class: [descent] DESCENDING takes the descending one, otherwise the
     * ascending one (documented in docs/MAQAMAT.md, with the size of each such difference).
     */
    fun table(m: MaqamInfo, root: Int, school: TuningSchool, descent: Descent, offsets: List<Float>? = null): FloatArray {
        val asc = Maqamat.tuningCents(m, root, school, false)
        val out = asc.copyOf()
        if (m.descending != null) {
            val desc = Maqamat.tuningCents(m, root, school, true)
            val ascPcs = m.ascending.map { Math.floorMod(root + it.semi, 12) }.toSet()
            m.descending.forEach { d ->
                val pc = Math.floorMod(root + d.semi, 12)
                if (pc !in ascPcs || descent == Descent.DESCENDING) out[pc] = desc[pc]
            }
        }
        if (offsets != null && offsets.size == 12) for (k in 0 until 12) out[Math.floorMod(root + k, 12)] += offsets[k]
        return out
    }

    /** Pitch classes whose ascending and descending tunings differ (and by how much, cents). */
    fun sharedConflicts(m: MaqamInfo, school: TuningSchool): Map<Int, Float> {
        val d = m.descending ?: return emptyMap()
        val ca = m.centsAsc[school] ?: return emptyMap(); val cd = m.centsDesc[school] ?: return emptyMap()
        val out = HashMap<Int, Float>()
        d.forEachIndexed { i, deg ->
            val k = m.ascending.indexOfFirst { it.semi == deg.semi }
            if (k >= 0 && kotlin.math.abs(ca[k] - cd[i]) > 0.05f) out[deg.semi] = cd[i] - ca[k]
        }
        return out
    }
}

/** The maqam the project plays in, if its scale is one. */
val Project.maqam: MaqamInfo? get() = Maqamat.forScale(scale)

/** The project's own fine tuning for its maqam (12 entries by semitone above the tonic), or null. */
fun Project.maqamOffsetsFor(m: MaqamInfo?): List<Float>? = m?.let { maqamOffsets[it.id] }?.takeIf { it.size == 12 }

/** The tuning before the player's own fine tuning (maqam + school), for comparison and for mandal home positions. */
fun Project.baseTuning(): FloatArray = maqam?.let { MaqamTuning.table(it, keyRoot, school, descent) } ?: scale.tuningCents(keyRoot)

/** Sets the player's offset (cents) of the degree [semi] semitones above the tonic. */
fun Project.withMaqamOffset(semi: Int, cents: Float): Project {
    val m = maqam ?: return this
    val cur = (maqamOffsetsFor(m) ?: List(12) { 0f }).toMutableList()
    cur[Math.floorMod(semi, 12)] = cents.coerceIn(-150f, 150f)
    val next = if (cur.all { it == 0f }) maqamOffsets - m.id else maqamOffsets + (m.id to cur.toList())
    return copy(maqamOffsets = next)
}

/** Sets a pitch class to an absolute offset from equal temperament (what a mandal does). */
fun Project.withPitchClassCents(pc: Int, cents: Float): Project {
    val m = maqam ?: run {
        val t = tuning().copyOf(); t[Math.floorMod(pc, 12)] = cents
        return copy(customCents = t.toList())
    }
    val base = baseTuning()[Math.floorMod(pc, 12)]
    return withMaqamOffset(pc - keyRoot, cents - base).let { if (customCents != null) it.copy(customCents = null) else it }
}

/**
 * Qanun mandals. A real qanun has a row of small levers under each course that raise or lower it by
 * fixed steps; the player flips them while playing to change a degree (and so the maqam). Arabic qanuns
 * step by about a quarter tone; Turkish kanuns have more, smaller steps. Here: [positions] are the
 * lever stops of one course (absolute cents from equal temperament): for the Arabic schools the
 * quarter-tone stops from -100 to +100 plus the maqam's own tuning of that course ("home"); for the
 * Turkish school every Holdrian comma (22.64 c) from -100 to +100 plus home. The engine tunes per pitch
 * class, so one lever moves every octave of that course (on the instrument each octave has its own row).
 */
object Mandals {
    private const val COMMA = 1200f / 53f

    fun positions(school: TuningSchool, home: Float): List<Float> {
        val grid = if (school == TuningSchool.TURKISH) (-4..4).map { it * COMMA } else listOf(-100f, -50f, 0f, 50f, 100f)
        return (grid.filter { kotlin.math.abs(it - home) > 12f } + home).sorted()
    }

    /** The next stop up ([dir] > 0) or down from [current]. */
    fun step(school: TuningSchool, home: Float, current: Float, dir: Int): Float {
        val p = positions(school, home)
        return if (dir > 0) p.firstOrNull { it > current + 0.5f } ?: current else p.lastOrNull { it < current - 0.5f } ?: current
    }
}
