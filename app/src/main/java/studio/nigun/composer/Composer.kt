package studio.nigun.composer

import kotlin.math.abs
import kotlin.random.Random
import kotlinx.serialization.Serializable
import studio.nigun.edit.NoteOps
import studio.nigun.instruments.DrumKits
import studio.nigun.model.Chord
import studio.nigun.model.ChordQuality
import studio.nigun.model.Note
import studio.nigun.model.PPQ
import studio.nigun.model.ScaleType
import studio.nigun.model.diatonicChord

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
    MIZRAHI(100, 0f), JAZZ(132, 0.33f), REGGAETON(95, 0f), CINEMATIC(84, 0f)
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
    /** -1 = choose a key */
    val keyRoot: Int = -1,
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
        genre == Genre.MIZRAHI -> if (mood == Mood.HAPPY || mood == Mood.ROMANTIC) ScaleType.HIJAZ else ScaleType.HARMONIC_MINOR
        mood == Mood.DARK -> if (genre == Genre.CINEMATIC) ScaleType.HARMONIC_MINOR else ScaleType.PHRYGIAN
        mood == Mood.SAD || mood == Mood.EPIC -> ScaleType.MINOR
        mood == Mood.CALM && (genre == Genre.LOFI || genre == Genre.JAZZ) -> ScaleType.DORIAN
        else -> ScaleType.MAJOR
    }

    fun compose(s: ComposeSettings, seed: Long = Random.nextLong()): Composition {
        val r = Random(seed)
        val scale = scaleFor(s.genre, s.mood)
        val key = if (s.keyRoot in 0..11) s.keyRoot else listOf(0, 2, 4, 5, 7, 9, 10, 3).let { it[r.nextInt(it.size)] }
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
        var degrees: MutableList<Int> = if (r.nextFloat() < 0.6f || g == Genre.MIZRAHI) tpl[r.nextInt(tpl.size)].toMutableList()
        else {
            val start = if (section == "chorus") listOf(3, 5, 0)[r.nextInt(3)] else 0
            val d = mutableListOf(start)
            while (d.size < len) d += pickWeighted(r, markov[d.last()])
            d
        }
        // minor-mode templates written for major are shifted so the tonic is degree 0 of the minor scale
        if (section == "chorus" && r.nextFloat() < 0.5f && g != Genre.MIZRAHI) degrees = (degrees.drop(2) + degrees.take(2)).toMutableList()
        if (section == "bridge") degrees = degrees.map { (it + 3) % 7 }.toMutableList()
        val sevenths = g == Genre.JAZZ || g == Genre.LOFI || m == Mood.ROMANTIC
        return degrees.take(len).map { deg ->
            val c = when {
                scale == ScaleType.HIJAZ -> hijazChord(key, deg)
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
        Genre.JAZZ -> if (m == Mood.CALM) "bossa" else "jazz"
        Genre.REGGAETON -> "reggaeton"
        Genre.CINEMATIC -> "cinematic"
    }

    private fun drumPart(r: Random, meta: ComposerMeta, sec: SectionPlan): List<Note> {
        val g = meta.settings.genre
        val m = meta.settings.mood
        val out = ArrayList<Note>()
        val patId = drumPatternFor(g, m, meta.keyRoot)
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
            if (bar == 0 && sec.name != "intro" && g != Genre.LOFI && g != Genre.MIZRAHI) out += Note(49, b, 200, 0.75f)
            if (bar == sec.bars - 1 && sec.bars >= 4 && sec.name != "outro") {
                val fillNotes = if (g == Genre.MIZRAHI) listOf(85, 85, 86, 84) else listOf(50, 47, 45, 41)
                val start = b + PPQ * 3L
                out.removeAll { it.start >= start && it.start < b + BAR && it.pitch !in setOf(36, 84) }
                for (k in 0 until 4) out += Note(fillNotes[k], start + k * PPQ / 4L, 80, 0.6f + 0.1f * k)
            }
        }
        return out
    }

    private fun melodyPart(r: Random, meta: ComposerMeta, sec: SectionPlan): List<Note> {
        val g = meta.settings.genre
        val scale = meta.scale
        val key = meta.keyRoot
        if (sec.name == "intro") return emptyList()
        val chorus = sec.name == "chorus"
        val lo = if (chorus) 67 else 62
        val hi = if (chorus) 81 else 76
        // rhythmic motif for two bars: list of (start, length) in ticks
        val durations = when (g) {
            Genre.BALLAD, Genre.CINEMATIC -> listOf(PPQ * 2L, PPQ.toLong(), PPQ * 3L / 2, PPQ / 2L)
            Genre.HIPHOP, Genre.LOFI -> listOf(PPQ / 2L, PPQ / 4L, PPQ.toLong(), PPQ * 3L / 4)
            Genre.MIZRAHI -> listOf(PPQ / 4L, PPQ / 2L, PPQ / 4L, PPQ.toLong(), PPQ / 2L)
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
                val chordTones = allTones.filter { scale.contains(key, it) }.ifEmpty { allTones }.ifEmpty { (lo..hi).filter { scale.contains(key, it) } }
                var pitch = if (strong || idx == 0) {
                    chordTones.minBy { abs(it - prev) + if (variation && r.nextFloat() < 0.3f) r.nextInt(5) else 0 }
                } else {
                    val step = if (r.nextFloat() < 0.75f) (if (r.nextBoolean()) 1 else -1) else (if (r.nextBoolean()) 2 else -3)
                    val deg = scale.degreeOf(key, scale.snap(key, prev)).coerceAtLeast(0)
                    val octave = scale.snap(key, prev) - scale.degreeToPitch(key, deg, 0)
                    scale.degreeToPitch(key, deg + step, octave)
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
        if (g.swing > 0f) return NoteOps.swing(out, PPQ / 2L, g.swing)
        return out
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
        }
        val drums = when (g) {
            Genre.HIPHOP -> "drums.808"; Genre.EDM -> "drums.909"; Genre.LOFI -> "drums.lofi"; Genre.MIZRAHI -> "drums.world"
            Genre.REGGAETON -> "drums.808"; Genre.POP -> "drums.tight"; else -> "drums.acoustic"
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
        }
        val pad = when (g) { Genre.CINEMATIC -> "choir.aah"; Genre.EDM -> "pad.shimmer"; else -> if (m == Mood.DARK) "pad.dark" else "str.slow" }
        return mapOf(Role.CHORDS to chords, Role.BASS to bass, Role.DRUMS to drums, Role.MELODY to melody, Role.PAD to pad)
    }
}
