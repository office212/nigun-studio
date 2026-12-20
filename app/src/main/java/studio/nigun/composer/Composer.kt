package studio.nigun.composer

import kotlin.math.abs
import kotlin.random.Random
import kotlinx.serialization.Serializable
import studio.nigun.edit.NoteOps
import studio.nigun.instruments.DrumKits
import studio.nigun.model.Chord
import studio.nigun.model.ChordQuality
import studio.nigun.model.Descent
import studio.nigun.model.Note
import studio.nigun.model.PPQ
import studio.nigun.model.ScaleType
import studio.nigun.model.diatonicChord
import studio.nigun.model.MaqamInfo
import studio.nigun.model.Maqamat
import studio.nigun.model.emphasisDegrees
import studio.nigun.model.ghammazDegree
import studio.nigun.model.passingDegrees
import studio.nigun.model.pitch
import studio.nigun.model.sayrStations

/**
 * Rule-based composition assistant. It runs entirely on the phone and is deterministic for a
 * given seed: chord progressions come from genre templates mixed with a Markov chain over scale
 * degrees, the bass and drums follow genre rhythm patterns, and melodies are built from a
 * rhythmic motif with chord tones on strong beats and mostly stepwise motion in between.
 * Every result is ordinary MIDI clips that the user can edit.
 */
@Serializable
enum class Genre(val tempo: Int, val swing: Float) {
    POP(104, 0f), ROCK(120, 0f), HIPHOP(90, 0.15f), EDM(124, 0f), LOFI(80, 0.22f), BALLAD(72, 0f),
    MIZRAHI(100, 0f), JAZZ(132, 0.33f), REGGAETON(95, 0f), CINEMATIC(84, 0f),
    /** Arabic tarab: maqam melody over drone and ostinato, iqa' on darbuka and riq */
    ARABIC(92, 0f),
    /** Hasidic and klezmer: shtayger melodies, oom-pah accompaniment, freylekhs and khosidl */
    HASIDIC(138, 0f)
}

@Serializable
enum class Mood { HAPPY, SAD, DARK, EPIC, CALM, ROMANTIC }

@Serializable
enum class Structure(val sections: List<Pair<String, Int>>) {
    LOOP(listOf("verse" to 8)),
    SHORT(listOf("verse" to 8, "chorus" to 8)),
    SONG(listOf("intro" to 4, "verse" to 8, "chorus" to 8, "verse" to 8, "chorus" to 8, "outro" to 4)),
    AABA(listOf("verse" to 8, "verse" to 8, "bridge" to 8, "verse" to 8)),
}

enum class Role(val key: String) { CHORDS("chords"), BASS("bass"), DRUMS("drums"), MELODY("melody"), PAD("pad") }

@Serializable
data class ComposeSettings(
    val genre: Genre = Genre.POP,
    val mood: Mood = Mood.HAPPY,
    val tempo: Int = Genre.POP.tempo,
    val structure: Structure = Structure.SHORT,
    /** -1 = choose a key (for maqamat: the maqam's traditional tonic) */
    val keyRoot: Int = -1,
    /** Maqam or shtayger to use; null = choose from genre and mood */
    val scale: ScaleType? = null,
    /**
     * Which form of a maqam that descends differently (Rast, Nahawand) melodies use; AUTO = the
     * descending form on descending lines. Pass the project's choice: `copy(descent = project.descent)`.
     */
    val descent: Descent = Descent.AUTO,
)

@Serializable
data class BarChord(val root: Int, val quality: String)

@Serializable
data class SectionPlan(val name: String, val startBar: Int, val bars: Int, val chords: List<BarChord>)

/** Stored in the project so variations keep the harmony. */
@Serializable
data class ComposerMeta(val settings: ComposeSettings, val keyRoot: Int, val scale: ScaleType, val sections: List<SectionPlan>)

data class Composition(
    val meta: ComposerMeta,
    /** notes per role per section index, in section-local ticks */
    val parts: Map<Role, List<List<Note>>>,
    val presets: Map<Role, String>,
    val drumPattern: String,
)

object Composer {
    const val BAR = PPQ * 4L

    fun scaleFor(genre: Genre, mood: Mood): ScaleType = when {
        genre == Genre.ARABIC -> when (mood) {
            Mood.HAPPY -> ScaleType.MAQAM_RAST; Mood.SAD -> ScaleType.MAQAM_SABA; Mood.DARK -> ScaleType.MAQAM_KURD
            Mood.EPIC -> ScaleType.MAQAM_HIJAZ; Mood.CALM -> ScaleType.MAQAM_BAYATI; Mood.ROMANTIC -> ScaleType.MAQAM_NAHAWAND
        }
        genre == Genre.HASIDIC -> when (mood) {
            Mood.HAPPY, Mood.EPIC -> ScaleType.SHTAYGER_AHAVA_RABBAH; Mood.SAD -> ScaleType.SHTAYGER_MI_SHEBERACH
            Mood.DARK -> ScaleType.SHTAYGER_MAGEN_AVOT; Mood.CALM -> ScaleType.SHTAYGER_ADONAI_MALACH; Mood.ROMANTIC -> ScaleType.SHTAYGER_MAGEN_AVOT
        }
        genre == Genre.MIZRAHI -> when (mood) { Mood.HAPPY -> ScaleType.MAQAM_HIJAZ; Mood.ROMANTIC -> ScaleType.MAQAM_NAHAWAND; Mood.CALM -> ScaleType.MAQAM_BAYATI
            Mood.SAD -> ScaleType.MAQAM_BAYATI; else -> ScaleType.MAQAM_KURD }
        mood == Mood.DARK -> if (genre == Genre.CINEMATIC) ScaleType.HARMONIC_MINOR else ScaleType.PHRYGIAN
        mood == Mood.SAD || mood == Mood.EPIC -> ScaleType.MINOR
        mood == Mood.CALM && (genre == Genre.LOFI || genre == Genre.JAZZ) -> ScaleType.DORIAN
        else -> ScaleType.MAJOR
    }

    fun compose(s: ComposeSettings, seed: Long = Random.nextLong()): Composition {
        val r = Random(seed)
        val scale = s.scale ?: scaleFor(s.genre, s.mood)
        val key = when {
            s.keyRoot in 0..11 -> s.keyRoot
            scale.family != studio.nigun.model.ScaleFamily.WESTERN -> scale.defaultRoot
            else -> listOf(0, 2, 4, 5, 7, 9, 10, 3).let { it[r.nextInt(it.size)] }
        }
        // one progression per distinct section name (verses share harmony, as in real songs)
        val progByName = HashMap<String, List<BarChord>>()
        var bar = 0
        val sections = s.structure.sections.map { (name, bars) ->
            val prog = progByName.getOrPut(name) { progression(r, s.genre, s.mood, scale, key, name, 4) }
            val chords = List(bars) { prog[it % prog.size] }
            SectionPlan(name, bar, bars, chords).also { bar += bars }
        }
        val meta = ComposerMeta(s, key, scale, sections)
        val parts = Role.entries.filter { hasRole(s.genre, it) }.associateWith { role -> sections.map { generate(role, meta, it, r.nextLong()) } }
        return Composition(meta, parts, presets(s.genre, s.mood, r), drumPatternFor(s.genre, s.mood, key))
    }

    fun hasRole(g: Genre, role: Role) = role != Role.PAD || g == Genre.BALLAD || g == Genre.CINEMATIC || g == Genre.EDM

    /** Maqam-based genres: no Western chord changes, the harmony is a drone and an ostinato on the tonic. */
    fun isMaqamGenre(g: Genre) = g == Genre.ARABIC

    /** Regenerates one role for every section with a fresh seed, keeping the chords. */
    fun vary(meta: ComposerMeta, role: Role, seed: Long = Random.nextLong()): List<List<Note>> {
        val r = Random(seed)
        return meta.sections.map { generate(role, meta, it, r.nextLong()) }
    }

    fun generate(role: Role, meta: ComposerMeta, sec: SectionPlan, seed: Long): List<Note> {
        val r = Random(seed)
        return when (role) {
            Role.CHORDS -> chordsPart(r, meta, sec)
            Role.PAD -> padPart(meta, sec)
            Role.BASS -> bassPart(r, meta, sec)
            Role.DRUMS -> drumPart(r, meta, sec)
            Role.MELODY -> melodyPart(r, meta, sec)
        }
    }

    // ------------------------------------------------------------------ harmony
    private val templates: Map<Genre, List<List<Int>>> = mapOf(
        Genre.POP to listOf(listOf(0, 4, 5, 3), listOf(5, 3, 0, 4), listOf(0, 5, 3, 4), listOf(3, 0, 4, 5)),
        Genre.ROCK to listOf(listOf(0, 6, 3, 0), listOf(0, 3, 4, 3), listOf(5, 3, 0, 4)),
        Genre.HIPHOP to listOf(listOf(0, 5, 3, 4), listOf(5, 3, 0, 0), listOf(1, 4, 0, 0)),
        Genre.EDM to listOf(listOf(5, 3, 0, 4), listOf(0, 4, 5, 3), listOf(5, 5, 3, 4)),
        Genre.LOFI to listOf(listOf(1, 4, 0, 5), listOf(0, 2, 5, 3), listOf(3, 2, 1, 0)),
        Genre.BALLAD to listOf(listOf(0, 4, 5, 3), listOf(0, 5, 3, 4), listOf(3, 4, 2, 5)),
        Genre.MIZRAHI to listOf(listOf(0, 1, 0, 0), listOf(0, 3, 1, 0), listOf(0, 6, 1, 0)),
        Genre.JAZZ to listOf(listOf(1, 4, 0, 5), listOf(0, 5, 1, 4), listOf(2, 5, 1, 4)),
        Genre.REGGAETON to listOf(listOf(5, 3, 0, 4), listOf(0, 4, 5, 3)),
        Genre.CINEMATIC to listOf(listOf(0, 5, 2, 6), listOf(0, 3, 5, 4), listOf(5, 3, 0, 4)),
        Genre.ARABIC to listOf(listOf(0, 0, 3, 0), listOf(0, 3, 4, 0), listOf(0, 0, 4, 0)),
        // freygish: I - iv - I - bVII ; other shtaygers: i - iv - V - i style
        Genre.HASIDIC to listOf(listOf(0, 3, 0, 6), listOf(0, 0, 3, 0), listOf(0, 6, 3, 0)),
    )

    /** Degree transition weights (from degree -> to degree weights, 7 degrees). */
    private val markov = arrayOf(
        floatArrayOf(0.5f, 1f, 0.6f, 2.5f, 2f, 2.5f, 0.4f),
        floatArrayOf(0.8f, 0.2f, 0.3f, 0.6f, 3f, 0.4f, 0.6f),
        floatArrayOf(0.5f, 0.4f, 0.2f, 1.5f, 0.5f, 2.5f, 0.2f),
        floatArrayOf(2f, 1f, 0.4f, 0.3f, 2.5f, 0.8f, 0.4f),
        floatArrayOf(3f, 0.4f, 0.5f, 1f, 0.3f, 2f, 0.3f),
        floatArrayOf(0.8f, 1.5f, 0.6f, 2.5f, 1.5f, 0.2f, 0.4f),
        floatArrayOf(2.5f, 0.3f, 0.8f, 0.4f, 0.6f, 0.8f, 0.1f),
    )

    private fun pickWeighted(r: Random, w: FloatArray): Int {
        var t = r.nextFloat() * w.sum()
        for (i in w.indices) { t -= w[i]; if (t <= 0f) return i }
        return w.size - 1
    }

    private fun progression(r: Random, g: Genre, m: Mood, scale: ScaleType, key: Int, section: String, len: Int): List<BarChord> {
        val tpl = templates[g]!!
        var degrees: MutableList<Int> = if (r.nextFloat() < 0.6f || g == Genre.MIZRAHI || g == Genre.ARABIC || g == Genre.HASIDIC) tpl[r.nextInt(tpl.size)].toMutableList()
        else {
            val start = if (section == "chorus") listOf(3, 5, 0)[r.nextInt(3)] else 0
            val d = mutableListOf(start)
            while (d.size < len) d += pickWeighted(r, markov[d.last()])
            d
        }
        // minor-mode templates written for major are shifted so the tonic is degree 0 of the minor scale
        if (section == "chorus" && r.nextFloat() < 0.5f && g != Genre.MIZRAHI && g != Genre.ARABIC && g != Genre.HASIDIC) degrees = (degrees.drop(2) + degrees.take(2)).toMutableList()
        if (section == "bridge") degrees = degrees.map { (it + 3) % 7 }.toMutableList()
        val sevenths = g == Genre.JAZZ || g == Genre.LOFI || m == Mood.ROMANTIC
        return degrees.take(len).map { deg ->
            val c = when {
                scale == ScaleType.HIJAZ || scale == ScaleType.MAQAM_HIJAZ || scale == ScaleType.SHTAYGER_AHAVA_RABBAH -> hijazChord(key, deg)
                else -> diatonicChord(key, scale, deg, sevenths)
            }
            // harmonic minor's v becomes V (dominant) for a stronger cadence, as composers do
            val q = if (scale == ScaleType.MINOR && deg == 4 && r.nextFloat() < 0.5f) (if (sevenths) ChordQuality.DOM7 else ChordQuality.MAJOR) else c.quality
            val add9 = m == Mood.ROMANTIC && q == ChordQuality.MAJOR && r.nextFloat() < 0.4f
            BarChord(c.root, (if (add9) ChordQuality.ADD9 else q).name)
        }
    }

    /** Chords that sit naturally in Hijaz (phrygian dominant): I, bII, iv, bvii, bVI. */
    private fun hijazChord(key: Int, deg: Int): Chord = when (deg) {
        0 -> Chord(key, ChordQuality.MAJOR)
        1 -> Chord((key + 1) % 12, ChordQuality.MAJOR)
        3 -> Chord((key + 5) % 12, ChordQuality.MINOR)
        5 -> Chord((key + 8) % 12, ChordQuality.MAJOR)
        6 -> Chord((key + 10) % 12, ChordQuality.MINOR)
        else -> Chord(key, ChordQuality.MAJOR)
    }

    fun chordOf(b: BarChord) = Chord(b.root, ChordQuality.valueOf(b.quality))

    /** Voicing of `c` in [lo, hi] closest to the previous voicing (smooth voice leading). */
    private fun voiceLead(c: Chord, prev: List<Int>?, lo: Int, hi: Int): List<Int> {
        val pcs = c.quality.intervals.map { (c.root + it) % 12 }
        val candidates = ArrayList<List<Int>>()
        for (bass in lo..hi) {
            if (bass % 12 !in pcs) continue
            val v = mutableListOf(bass)
            var cur = bass
            for (k in 1 until pcs.size) {
                val idx = pcs.indexOf(v.last() % 12)
                val nextPc = pcs[(idx + 1) % pcs.size]
                var n = cur + 1
                while (n % 12 != nextPc) n++
                v += n; cur = n
            }
            if (v.last() <= hi + 4) candidates += v
        }
        if (candidates.isEmpty()) return c.voicing(60)
        if (prev == null) return candidates.minBy { abs(it.average() - (lo + hi) / 2.0) }
        return candidates.minBy { cand -> cand.sumOf { n -> prev.minOf { abs(it - n) } } }
    }

    // ------------------------------------------------------------------ parts
    private fun chordsPart(r: Random, meta: ComposerMeta, sec: SectionPlan): List<Note> {
        val g = meta.settings.genre
        if (g == Genre.ARABIC) return maqamOstinato(r, meta, sec)
        if (g == Genre.HASIDIC) return oomPah(meta, sec)
        val out = ArrayList<Note>()
        var prev: List<Int>? = null
        val soft = sec.name == "intro" || sec.name == "outro" || meta.settings.mood == Mood.CALM
        sec.chords.forEachIndexed { i, bc ->
            val v = voiceLead(chordOf(bc), prev, 52, 67).also { prev = it }
            val b = i * BAR
            val vel = if (soft) 0.55f else 0.72f
            fun hit(at: Long, len: Long, vv: Float = vel) = v.forEach { out += Note(it, b + at, len, vv) }
            when {
                soft || g == Genre.CINEMATIC -> hit(0, BAR - 30)
                g == Genre.BALLAD -> { // flowing arpeggio of 8ths
                    val arp = v + listOf(v[1] + 12, v[0] + 12)
                    for (k in 0 until 8) out += Note(arp[listOf(0, 1, 2, 3, 4, 2, 3, 1)[k] % arp.size], b + k * PPQ / 2L, PPQ / 2L, if (k % 4 == 0) 0.7f else 0.55f)
                    out += Note(v[0] - 12, b, BAR - 20, 0.6f)
                }
                g == Genre.EDM || g == Genre.REGGAETON -> for (k in 0 until 4) hit(k * PPQ + PPQ / 2L, PPQ / 3L, if (k % 2 == 0) 0.75f else 0.65f)
                g == Genre.ROCK -> for (k in 0 until 8) hit(k * PPQ / 2L, PPQ / 2L - 40, if (k % 2 == 0) 0.8f else 0.6f)
                g == Genre.JAZZ -> { hit(0, PPQ * 3L / 4, 0.7f); hit(PPQ + PPQ / 2L, PPQ / 2L, 0.6f); if (r.nextBoolean()) hit(PPQ * 3L + PPQ / 2, PPQ / 2L, 0.55f) }
                g == Genre.LOFI -> { hit(0, PPQ * 3L / 2, 0.6f); hit(PPQ * 2L + PPQ / 2, PPQ * 3L / 2 - 40, 0.5f) }
                g == Genre.MIZRAHI -> { hit(0, PPQ / 2L, 0.75f); hit(PPQ * 3L / 2, PPQ / 2L, 0.6f); hit(PPQ * 2L, PPQ / 2L, 0.7f); hit(PPQ * 3L, PPQ / 2L, 0.6f) }
                g == Genre.HIPHOP -> { hit(0, BAR / 2, 0.65f); hit(BAR / 2 + PPQ / 2, BAR / 2 - PPQ / 2 - 30, 0.55f) }
                else -> { // pop: pulse on 1, 2&, 4
                    hit(0, PPQ * 3L / 2, 0.72f); hit(PPQ * 3L / 2, PPQ.toLong(), 0.6f); hit(PPQ * 3L, PPQ - 40L, 0.62f)
                }
            }
        }
        return out
    }

    /**
     * Arabic ensemble accompaniment (qanun/oud): no chord changes, a rhythmic figure on the tonic
     * with its octave and the maqam's dominant (5th, or 4th where the 5th is unstable), following the
     * iqa' — doum on the tonic, tek on the upper notes. The bar's "chord" root is used as the pivot.
     */
    private fun maqamOstinato(r: Random, meta: ComposerMeta, sec: SectionPlan): List<Note> {
        val sc = meta.scale; val key = meta.keyRoot
        val tonic = sc.degreeToPitch(key, 0, 48)
        // the maqam's own ghammaz (where its upper jins starts: G in Rast, F in Saba, G in Sikah)
        val gh = Maqamat.forScale(sc)?.let { Maqamat.ghammazDegree(it) } ?: if (sc == ScaleType.MAQAM_SABA || sc == ScaleType.MAQAM_SIKAH) 2 else 4
        val ghammaz = sc.degreeToPitch(key, gh, 48).let { if (it - tonic > 7) it - 12 else it }
        val out = ArrayList<Note>()
        val soft = sec.name == "intro" || sec.name == "outro" || meta.settings.mood == Mood.CALM
        val figure = listOf(0L to tonic, PPQ * 3L / 4 to tonic + 12, PPQ * 3L / 2 to ghammaz, PPQ * 2L to tonic,
            PPQ * 5L / 2 to ghammaz, PPQ * 3L to tonic + 12, PPQ * 7L / 2 to sc.degreeToPitch(key, 1, 60))
        for (bar in 0 until sec.bars) {
            val b = bar * BAR
            val pivot = sc.degreeToPitch(key, sc.degreeOf(key, chordOf(sec.chords[bar]).root + 48).coerceAtLeast(0), 48)
            if (soft) { out += Note(tonic, b, BAR - 40, 0.5f); out += Note(ghammaz, b, BAR - 40, 0.4f); continue }
            figure.forEachIndexed { i, (t, n) ->
                val note = if (i == 0) pivot else n
                out += Note(note, b + t, PPQ / 3L, if (i == 0 || i == 3) 0.78f else 0.6f + 0.08f * r.nextFloat())
            }
        }
        return out
    }

    /** Klezmer / Hasidic band accompaniment: bass on 1 and 3, chord on 2 and 4 (accordion or guitar). */
    private fun oomPah(meta: ComposerMeta, sec: SectionPlan): List<Note> {
        val out = ArrayList<Note>()
        var prev: List<Int>? = null
        val slow = meta.settings.mood == Mood.CALM || meta.settings.mood == Mood.SAD
        sec.chords.forEachIndexed { i, bc ->
            val v = voiceLead(chordOf(bc), prev, 55, 69).also { prev = it }
            val b = i * BAR
            if (slow) v.forEach { out += Note(it, b, BAR - 30, 0.55f) }
            else for (beat in listOf(1, 3)) v.forEach { out += Note(it, b + beat * PPQ, PPQ / 2L, if (beat == 1) 0.7f else 0.62f) }
        }
        return out
    }

    private fun padPart(meta: ComposerMeta, sec: SectionPlan): List<Note> {
        val out = ArrayList<Note>()
        var prev: List<Int>? = null
        sec.chords.forEachIndexed { i, bc ->
            val v = voiceLead(chordOf(bc), prev, 57, 74).also { prev = it }
            v.forEach { out += Note(it, i * BAR, BAR - 10, 0.5f) }
        }
        return out
    }

    private fun bassPart(r: Random, meta: ComposerMeta, sec: SectionPlan): List<Note> {
        val g = meta.settings.genre
        val out = ArrayList<Note>()
        val calm = sec.name == "intro" || sec.name == "outro" || meta.settings.mood == Mood.CALM
        sec.chords.forEachIndexed { i, bc ->
            val c = chordOf(bc)
            val root = 36 + Math.floorMod(c.root - 36, 12).let { if (it > 7) it - 12 else it }
            val fifth = root + 7
            val b = i * BAR
            val nextRoot = sec.chords.getOrNull(i + 1)?.let { 36 + Math.floorMod(it.root - 36, 12).let { x -> if (x > 7) x - 12 else x } } ?: root
            fun n(at: Long, p: Int, len: Long, v: Float = 0.8f) { out += Note(p, b + at, len, v) }
            when {
                g == Genre.ARABIC -> { // tonic on the doums, fifth/octave answers
                    val t = meta.scale.degreeToPitch(meta.keyRoot, 0, 36)
                    n(0, t, PPQ * 3L / 4, 0.85f); n(PPQ * 3L / 2, t, PPQ / 2L, 0.7f); n(PPQ * 2L, t, PPQ / 2L, 0.8f)
                    if (!calm) n(PPQ * 3L, meta.scale.degreeToPitch(meta.keyRoot, 4, 36), PPQ / 2L, 0.65f)
                }
                g == Genre.HASIDIC -> { n(0, root, PPQ - 60L, 0.85f); n(PPQ * 2L, if (r.nextFloat() < 0.6f) fifth - 12 else root, PPQ - 60L, 0.78f) }
                calm || g == Genre.CINEMATIC || g == Genre.BALLAD -> { n(0, root, BAR / 2 + PPQ, 0.75f); n(PPQ * 3L, if (r.nextBoolean()) fifth else root, PPQ - 30L, 0.6f) }
                g == Genre.JAZZ -> { // walking: root, chord tone, chord tone, chromatic approach
                    val tones = c.quality.intervals.map { root + it }
                    n(0, root, PPQ - 20L); n(PPQ.toLong(), tones[1 + r.nextInt(tones.size - 1)], PPQ - 20L, 0.7f)
                    n(PPQ * 2L, tones[r.nextInt(tones.size)], PPQ - 20L, 0.72f)
                    n(PPQ * 3L, nextRoot + if (r.nextBoolean()) 1 else -1, PPQ - 20L, 0.7f)
                }
                g == Genre.ROCK || g == Genre.POP -> for (k in 0 until 8) n(k * PPQ / 2L, if (k == 7 && r.nextFloat() < 0.4f) fifth else root, PPQ / 2L - 30, if (k % 2 == 0) 0.85f else 0.7f)
                g == Genre.EDM -> for (k in 0 until 4) n(k * PPQ + PPQ / 2L, root, PPQ / 2L - 20, 0.85f)
                g == Genre.HIPHOP || g == Genre.REGGAETON -> {
                    n(0, root, PPQ * 3L / 4, 0.9f); n(PPQ * 3L / 2, root, PPQ / 2L, 0.75f)
                    if (r.nextBoolean()) n(PPQ * 5L / 2, root + 12, PPQ / 4L, 0.7f)
                    n(PPQ * 3L, if (r.nextBoolean()) fifth else root, PPQ / 2L, 0.75f)
                }
                g == Genre.MIZRAHI -> { n(0, root, PPQ / 2L, 0.9f); n(PPQ / 2L, root, PPQ / 2L, 0.6f); n(PPQ * 2L, fifth - 12, PPQ / 2L, 0.8f); n(PPQ * 3L, root, PPQ / 2L, 0.7f) }
                g == Genre.LOFI -> { n(0, root, PPQ * 3L / 2, 0.75f); n(PPQ * 2L + PPQ / 2, fifth, PPQ / 2L, 0.6f); n(PPQ * 3L, root + 12, PPQ / 2L, 0.55f) }
                else -> n(0, root, BAR - 30)
            }
        }
        return out
    }

    fun drumPatternFor(g: Genre, m: Mood, key: Int): String = when (g) {
        Genre.POP -> if (m == Mood.CALM) "lofi" else "pop"
        Genre.ROCK -> "rock"
        Genre.HIPHOP -> if (key % 2 == 0) "hiphop" else "trap"
        Genre.EDM -> "house"
        Genre.LOFI -> "lofi"
        Genre.BALLAD -> "pop"
        Genre.MIZRAHI -> listOf("maqsum", "baladi", "saidi")[key % 3]
        Genre.ARABIC -> when (m) { Mood.HAPPY, Mood.EPIC -> if (key % 2 == 0) "maqsum" else "malfuf"; Mood.SAD, Mood.CALM -> "wahda"; else -> "baladi" }
        Genre.HASIDIC -> when (m) { Mood.SAD, Mood.CALM -> "khosidl"; Mood.ROMANTIC -> "hasidic_waltz".takeIf { studio.nigun.rhythm.RhythmLibrary.byId(it) != null } ?: "khosidl"; else -> if (key % 2 == 0) "freylekhs" else "bulgar" }
        Genre.JAZZ -> if (m == Mood.CALM) "bossa" else "jazz"
        Genre.REGGAETON -> "reggaeton"
        Genre.CINEMATIC -> "cinematic"
    }

    private fun drumPart(r: Random, meta: ComposerMeta, sec: SectionPlan): List<Note> {
        val g = meta.settings.genre
        val m = meta.settings.mood
        val out = ArrayList<Note>()
        val patId = drumPatternFor(g, m, meta.keyRoot)
        val libRhythm = if (g == Genre.ARABIC || g == Genre.HASIDIC || g == Genre.MIZRAHI) studio.nigun.rhythm.RhythmLibrary.byId(patId) else null
        val pattern = DrumKits.patterns.firstOrNull { it.id == patId }
        for (bar in 0 until sec.bars) {
            val b = bar * BAR
            when {
                patId == "jazz" -> { // swung ride, feathered kick, hat on 2 and 4
                    for (k in 0 until 4) {
                        out += Note(51, b + k * PPQ, 100, if (k % 2 == 0) 0.7f else 0.55f)
                        if (k % 2 == 1) { out += Note(51, b + k * PPQ + PPQ * 2L / 3, 80, 0.45f); out += Note(44, b + k * PPQ, 60, 0.6f) }
                    }
                    if (r.nextFloat() < 0.3f) out += Note(38, b + PPQ * 2L + PPQ * 2L / 3, 60, 0.3f)
                }
                patId == "cinematic" -> {
                    out += Note(36, b, 200, 0.9f); out += Note(41, b + PPQ * 2L, 200, 0.7f)
                    if (bar % 2 == 1) { out += Note(43, b + PPQ * 3L, 120, 0.6f); out += Note(45, b + PPQ * 3L + PPQ / 2, 120, 0.7f) }
                }
                libRhythm != null -> {
                    // the library rhythm tiles its own cycle (2/4 rhythms repeat twice per 4/4 bar)
                    val cyc = libRhythm.cycleTicks()
                    val sparse = sec.name == "intro" || sec.name == "outro"
                    var t = 0L
                    while (t < BAR) {
                        for (n in libRhythm.notes()) {
                            if (t + n.start >= BAR) continue
                            if (sparse && studio.nigun.rhythm.DrumRole.of(n.pitch) != studio.nigun.rhythm.DrumRole.LOW && n.velocity < 0.75f) continue
                            out += n.copy(start = b + t + n.start, velocity = (n.velocity * (0.92f + 0.08f * r.nextFloat())).coerceIn(0.1f, 1f))
                        }
                        t += cyc
                    }
                }
                pattern != null -> {
                    val notes = DrumKits.notesFor(pattern, BAR)
                    val sparse = sec.name == "intro" || sec.name == "outro" || m == Mood.CALM
                    for (n in notes) {
                        if (sparse && n.pitch !in setOf(36, 42, 84, 88, 70, 37)) continue
                        if (sec.name == "chorus" && n.pitch == 42 && r.nextFloat() < 0.15f) { out += n.copy(pitch = 46, start = n.start + b); continue }
                        out += n.copy(start = n.start + b, velocity = (n.velocity * (0.92f + 0.08f * r.nextFloat())).coerceIn(0.1f, 1f))
                    }
                }
            }
            // crash at section start, fill at section end
            if (bar == 0 && sec.name != "intro" && g != Genre.LOFI && g != Genre.MIZRAHI && g != Genre.ARABIC) out += Note(49, b, 200, 0.75f)
            if (bar == sec.bars - 1 && sec.bars >= 4 && sec.name != "outro") {
                val fillNotes = when (g) { Genre.MIZRAHI, Genre.ARABIC -> listOf(85, 86, 85, 87); Genre.HASIDIC -> listOf(38, 38, 38, 109); else -> listOf(50, 47, 45, 41) }
                val start = b + PPQ * 3L
                out.removeAll { it.start >= start && it.start < b + BAR && it.pitch !in setOf(36, 84) }
                for (k in 0 until 4) out += Note(fillNotes[k], start + k * PPQ / 4L, 80, 0.6f + 0.1f * k)
            }
        }
        return out
    }

    private fun melodyPart(r: Random, meta: ComposerMeta, sec: SectionPlan): List<Note> {
        val g = meta.settings.genre
        if (g == Genre.ARABIC) Maqamat.forScale(meta.scale)?.let { return maqamMelody(r, meta, sec, it) }
        val scale = meta.scale
        val key = meta.keyRoot
        if (sec.name == "intro") return emptyList()
        val chorus = sec.name == "chorus"
        val maqamStyle = g == Genre.ARABIC || g == Genre.MIZRAHI || g == Genre.HASIDIC
        // seyir: maqam melodies circle the tonic in the verse and climb toward the dominant and the upper
        // tonic in the chorus; Western melodies use a register per section
        val tonicPitch = scale.degreeToPitch(key, 0, 60).let { if (it > 66) it - 12 else it }
        val lo = if (maqamStyle) (if (chorus) tonicPitch + 3 else tonicPitch - 2) else if (chorus) 67 else 62
        val hi = if (maqamStyle) (if (chorus) tonicPitch + 14 else tonicPitch + 9) else if (chorus) 81 else 76
        // rhythmic motif for two bars: list of (start, length) in ticks
        val durations = when (g) {
            Genre.BALLAD, Genre.CINEMATIC -> listOf(PPQ * 2L, PPQ.toLong(), PPQ * 3L / 2, PPQ / 2L)
            Genre.HIPHOP, Genre.LOFI -> listOf(PPQ / 2L, PPQ / 4L, PPQ.toLong(), PPQ * 3L / 4)
            Genre.MIZRAHI -> listOf(PPQ / 4L, PPQ / 2L, PPQ / 4L, PPQ.toLong(), PPQ / 2L)
            Genre.ARABIC -> listOf(PPQ / 4L, PPQ / 2L, PPQ.toLong(), PPQ * 3L / 2, PPQ / 4L, PPQ / 2L)
            Genre.HASIDIC -> listOf(PPQ / 2L, PPQ / 4L, PPQ / 4L, PPQ.toLong(), PPQ / 2L)
            Genre.JAZZ -> listOf(PPQ / 2L, PPQ / 2L, PPQ.toLong(), PPQ * 3L / 2)
            else -> listOf(PPQ / 2L, PPQ.toLong(), PPQ / 2L, PPQ * 3L / 2, PPQ / 4L)
        }
        fun motif(): List<Pair<Long, Long>> {
            val m = ArrayList<Pair<Long, Long>>()
            var t = if (r.nextFloat() < 0.4f) PPQ / 2L else 0L
            val end = BAR * 2 - PPQ
            while (t < end) {
                val d = durations[r.nextInt(durations.size)].coerceAtMost(end - t)
                if (r.nextFloat() < (if (chorus) 0.12f else 0.22f)) { t += d; continue }  // rests make phrases breathe
                m += t to d
                t += d
            }
            return m
        }
        val a = motif()
        val b = motif()
        val form = listOf(a, a, b, a)   // phrase plan over 8 bars: A A' B A
        val out = ArrayList<Note>()
        var prev = scale.snap(key, (lo + hi) / 2)
        for (phrase in 0 until sec.bars / 2) {
            val rhythm = form[phrase % form.size]
            val variation = phrase == 1 || phrase == 3
            rhythm.forEachIndexed { idx, (st, len) ->
                val abs = phrase * BAR * 2 + st
                val barIdx = (abs / BAR).toInt().coerceAtMost(sec.chords.size - 1)
                val chord = chordOf(sec.chords[barIdx])
                val strong = st % PPQ == 0L
                val pcs = chord.quality.intervals.map { Math.floorMod(chord.root + it, 12) }
                val allTones = (lo..hi).filter { Math.floorMod(it, 12) in pcs }
                // chord tones in the ascending form: the descending degree only comes from a descending step
                val chordTones = allTones.filter { scale.contains(key, it) }.ifEmpty { allTones }.ifEmpty { (lo..hi).filter { scale.contains(key, it) } }
                var pitch = if (strong || idx == 0) {
                    chordTones.minBy { abs(it - prev) + if (variation && r.nextFloat() < 0.3f) r.nextInt(5) else 0 }
                } else {
                    val step = if (r.nextFloat() < 0.75f) (if (r.nextBoolean()) 1 else -1) else (if (r.nextBoolean()) 2 else -3)
                    // Rast / Nahawand: a descending line takes the descending form (B-flat; A-flat B-flat)
                    scale.step(key, prev, step, meta.settings.descent)
                }
                if (pitch < lo) pitch += 12
                if (pitch > hi) pitch -= 12
                // contour: rise through the phrase, resolve at its end
                val last = idx == rhythm.size - 1
                if (last) pitch = chordTones.minBy { abs(it - prev) }
                if (phrase == sec.bars / 2 - 1 && last) pitch = scale.snap(key, ((pitch - key) / 12) * 12 + key).let { if (it < lo) it + 12 else it }
                val vel = (if (strong) 0.82f else 0.68f) + r.nextFloat() * 0.08f
                out += Note(pitch.coerceIn(lo - 2, hi + 2), abs, (len * 0.92f).toLong().coerceAtLeast(60), vel)
                prev = pitch
            }
        }
        if (maqamStyle && out.isNotEmpty()) {
            // the section resolves on the tonic, and the line gets the ornaments of the style
            val last = out.last()
            out[out.size - 1] = last.copy(pitch = scale.snap(key, tonicPitch + if (last.pitch - tonicPitch > 9) 12 else 0))
            return ornament(r, out, meta, if (g == Genre.HASIDIC) 0.18f else 0.28f)
        }
        if (g.swing > 0f) return NoteOps.swing(out, PPQ / 2L, g.swing)
        return out
    }

    /**
     * A maqam melody that follows the sayr: each two-bar phrase heads for the next station of the path
     * (tonic, an emphasised degree of the lower jins, the ghammaz, the upper jins or the octave, and back
     * down), moving mostly by step; strong beats land on emphasised degrees, passing degrees only on weak
     * ones; a step up takes the ascending form and a step down the descending one (Rast's B half-flat up,
     * B-flat down), as the project's Descent choice allows. The verse often opens with one of the maqam's
     * characteristic phrases; the section closes on the tonic.
     */
    private fun maqamMelody(r: Random, meta: ComposerMeta, sec: SectionPlan, m: MaqamInfo): List<Note> {
        if (sec.name == "intro") return emptyList()
        val key = meta.keyRoot
        val chorus = sec.name == "chorus"
        val n = m.ascending.size
        val gh = Maqamat.ghammazDegree(m)
        val emph = Maqamat.emphasisDegrees(m).toSet()
        val passing = Maqamat.passingDegrees(m).toSet()
        val t0 = Maqamat.pitch(m, key, 0, 60)
        val base = (if (t0 > 66) t0 - 12 else t0) - Math.floorMod(key, 12)
        fun formDesc(down: Boolean) = when (meta.settings.descent) { Descent.ASCENDING -> false; Descent.DESCENDING -> true; Descent.AUTO -> down }
        fun pitchOf(d: Int, down: Boolean) = Maqamat.pitch(m, key, d, base, formDesc(down))
        fun isEmph(d: Int) = Math.floorMod(d, n) in emph
        fun isPassing(d: Int) = Math.floorMod(d, n) in passing
        val phrases = (sec.bars / 2).coerceAtLeast(1)
        val stations = Maqamat.sayrStations(m, phrases + 1, r).let { st ->
            // the chorus lives higher: around the ghammaz and the upper jins, back to the tonic at the end
            if (chorus) st.mapIndexed { i, d -> if (i in 1 until st.size - 1) maxOf(d, gh) + if (r.nextFloat() < 0.4f) 1 else 0 else d } else st
        }
        val durations = listOf(PPQ / 4L, PPQ / 2L, PPQ.toLong(), PPQ * 3L / 2, PPQ / 4L, PPQ / 2L)
        fun motif(): List<Pair<Long, Long>> {
            val out = ArrayList<Pair<Long, Long>>()
            var t = if (r.nextFloat() < 0.4f) PPQ / 2L else 0L
            val end = BAR * 2 - PPQ
            while (t < end) {
                val d = durations[r.nextInt(durations.size)].coerceAtMost(end - t)
                if (r.nextFloat() < (if (chorus) 0.12f else 0.2f)) { t += d; continue }
                out += t to d; t += d
            }
            return out
        }
        val a = motif(); val b = motif()
        val form = listOf(a, a, b, a)
        val out = ArrayList<Note>()
        var deg = stations.first()
        var prevPitch = pitchOf(deg, false)
        for (ph in 0 until phrases) {
            val target = stations.getOrElse(ph + 1) { 0 }
            val phStart = ph * BAR * 2
            // the verse opens with a characteristic phrase of the maqam
            if (ph == 0 && !chorus && m.phrases.isNotEmpty() && r.nextFloat() < 0.7f) {
                val cp = m.phrases[r.nextInt(m.phrases.size)]
                var t = 0L; var prevD = cp.degrees.first()
                for ((i, d) in cp.degrees.withIndex()) {
                    val len = (cp.beats.getOrElse(i) { 0.5f } * PPQ).toLong().coerceAtLeast(PPQ / 4L)
                    if (t + len > BAR * 2) break
                    val p = pitchOf(d, d < prevD)
                    out += Note(p, phStart + t, (len * 0.92f).toLong(), if (t % PPQ == 0L) 0.8f else 0.68f)
                    prevD = d; prevPitch = p; deg = d; t += len
                }
                continue
            }
            val rhythm = form[ph % form.size]
            rhythm.forEachIndexed { idx, (st, len) ->
                val left = rhythm.size - idx
                val strong = st % PPQ == 0L
                var next = when {
                    left == 1 -> target
                    deg == target -> deg + if (r.nextBoolean()) 1 else -1                       // turn around the station
                    abs(target - deg) >= left && r.nextFloat() < 0.5f -> deg + Integer.signum(target - deg) * 2
                    else -> deg + Integer.signum(target - deg)
                }
                // strong beats and long notes rest on emphasised degrees, never on passing ones
                if (left > 1 && (strong || len >= PPQ) && isPassing(next)) next += Integer.signum(target - next).let { if (it == 0) 1 else it }
                if (left > 1 && strong && !isEmph(next) && r.nextFloat() < 0.35f) {
                    val near = (next - 1..next + 1).firstOrNull { isEmph(it) && !isPassing(it) }
                    if (near != null) next = near
                }
                next = next.coerceIn(-3, n + if (chorus) 4 else 2)
                val p = pitchOf(next, next < deg)
                val vel = (if (strong) 0.82f else 0.68f) + r.nextFloat() * 0.08f
                out += Note(p, phStart + st, (len * 0.92f).toLong().coerceAtLeast(60), vel)
                deg = next; prevPitch = p
            }
        }
        if (out.isNotEmpty()) {
            val last = out.last()
            val tonicPitch = pitchOf(0, false).let { if (last.pitch - it > 9) it + 12 else it }
            out[out.size - 1] = last.copy(pitch = tonicPitch)
        }
        return ornament(r, out.sortedBy { it.start }, meta, 0.28f)
    }

    /**
     * Ornaments written as real notes (editable in the piano roll): a grace note from the scale
     * degree above before strong long notes, and a measured trill (sixteenths alternating with the
     * upper neighbour) on some long notes. Klezmer gets a krekhts-like lower grace instead.
     */
    fun ornament(r: Random, notes: List<Note>, meta: ComposerMeta, amount: Float): List<Note> {
        val sc = meta.scale; val key = meta.keyRoot
        val hasidic = meta.settings.genre == Genre.HASIDIC
        val out = ArrayList<Note>()
        for (n in notes) {
            val deg = sc.degreeOfAny(key, n.pitch)
            if (deg < 0 || n.length < PPQ / 2 || r.nextFloat() > amount) { out += n; continue }
            // neighbours in the form the note belongs to (a Rast B-flat trills with A below, C above)
            fun neighbour(step: Int) = sc.step(key, n.pitch, step, if (sc.degreeOf(key, n.pitch) < 0) Descent.DESCENDING else Descent.ASCENDING)
            if (n.length >= PPQ && r.nextFloat() < 0.4f && !hasidic) {
                val half = n.length / 2; val q = PPQ / 4L
                var t = 0L; var up = false
                while (t + q <= half) { out += Note(if (up) neighbour(1) else n.pitch, n.start + t, q - 10, n.velocity * 0.9f); up = !up; t += q }
                out += n.copy(start = n.start + t, length = n.length - t)
            } else {
                val g = PPQ / 8L
                val gracePitch = if (hasidic) neighbour(-1) else neighbour(1)
                if (n.start >= g) { out += Note(gracePitch, n.start - g, g, n.velocity * 0.75f); out += n }
                else { out += Note(gracePitch, n.start, g, n.velocity * 0.75f); out += n.copy(start = n.start + g, length = n.length - g) }
            }
        }
        return out.filter { it.start >= 0 }.sortedBy { it.start }
    }

    private fun presets(g: Genre, m: Mood, r: Random): Map<Role, String> {
        fun pick(vararg ids: String) = ids[r.nextInt(ids.size)]
        val chords = when (g) {
            Genre.POP -> pick("keys.tine", "piano.bright", "synth.keys")
            Genre.ROCK -> pick("gtr.crunch", "organ.rock")
            Genre.HIPHOP -> pick("keys.tine", "piano.upright")
            Genre.EDM -> pick("synth.stab", "synth.pluck")
            Genre.LOFI -> pick("piano.upright", "keys.tine", "keys.wurl")
            Genre.BALLAD -> pick("piano.grand", "piano.felt")
            Genre.MIZRAHI -> pick("world.qanun", "wind.accordion", "world.bouzouki")
            Genre.JAZZ -> pick("piano.grand", "organ.jazz", "keys.tine")
            Genre.REGGAETON -> pick("gtr.nylon", "synth.keys")
            Genre.CINEMATIC -> pick("str.ensemble", "str.tremolo")
            Genre.ARABIC -> pick("world.qanun", "world.oud", "qanun.bright", "santur.felt")
            Genre.HASIDIC -> pick("klezmer.accordion", "klezmer.guitar", "klezmer.cimbalom")
        }
        val bass = when (g) {
            Genre.POP -> pick("bass.finger", "bass.synth")
            Genre.ROCK -> "bass.pick"
            Genre.HIPHOP, Genre.REGGAETON -> "bass.808"
            Genre.EDM -> pick("bass.reese", "bass.synth")
            Genre.LOFI -> pick("bass.upright", "bass.finger")
            Genre.BALLAD -> pick("bass.finger", "bass.upright")
            Genre.MIZRAHI -> "bass.finger"
            Genre.JAZZ -> "bass.upright"
            Genre.CINEMATIC -> "str.cello"
            Genre.ARABIC -> pick("cello.arabic", "bass.upright")
            Genre.HASIDIC -> "klezmer.bass"
        }
        val drums = when (g) {
            Genre.HIPHOP -> "drums.808"; Genre.EDM -> "drums.909"; Genre.LOFI -> "drums.lofi"; Genre.MIZRAHI -> "drums.world"
            Genre.REGGAETON -> "drums.808"; Genre.POP -> "drums.tight"; Genre.ARABIC -> "drums.oriental"; Genre.HASIDIC -> "klezmer.drums"; else -> "drums.acoustic"
        }
        val melody = when (g) {
            Genre.POP -> pick("lead.square", "synth.pluck", "mallet.vibes", "lead.whistle")
            Genre.ROCK -> "gtr.lead"
            Genre.HIPHOP -> pick("mallet.vibes", "synth.pluck", "wind.flute")
            Genre.EDM -> pick("lead.saw", "lead.supersaw", "synth.pluck")
            Genre.LOFI -> pick("mallet.vibes", "wind.flute", "keys.glass")
            Genre.BALLAD -> pick("str.violin", "wind.flute", "piano.felt")
            Genre.MIZRAHI -> pick("wind.ney", "world.oud", "str.violin", "wind.clarinet")
            Genre.JAZZ -> pick("wind.sax", "wind.trumpet", "mallet.vibes")
            Genre.REGGAETON -> pick("synth.pluck", "lead.chip")
            Genre.CINEMATIC -> pick("wind.horns", "piano.dark", "choir.aah")
            Genre.ARABIC -> pick("wind.ney", "violin.arabic.tarab", "oud.taqsim", "violin.arabic")
            Genre.HASIDIC -> pick("klezmer.clarinet", "klezmer.violin", "klezmer.trumpet")
        }
        val pad = when (g) { Genre.CINEMATIC -> "choir.aah"; Genre.EDM -> "pad.shimmer"; else -> if (m == Mood.DARK) "pad.dark" else "str.slow" }
        return mapOf(Role.CHORDS to chords, Role.BASS to bass, Role.DRUMS to drums, Role.MELODY to melody, Role.PAD to pad)
    }
}
