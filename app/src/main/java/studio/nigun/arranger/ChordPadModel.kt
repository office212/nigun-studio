package studio.nigun.arranger

import studio.nigun.model.ChordQuality
import studio.nigun.model.MaqamInfo
import studio.nigun.model.Maqamat
import studio.nigun.model.ScaleFamily
import studio.nigun.model.ScaleType
import studio.nigun.model.centsMark
import studio.nigun.model.diatonicChord

/**
 * What the chord buttons offer (ui/perform/ChordPadImpl draws them). Pure logic, tested on its own.
 *
 * Western: the scale's own chords first (I ii iii IV V vi vii° in major), then the other majors and
 * minors (nearest first: secondary dominants, borrowed chords), sevenths, diminished.
 * Maqam: not western chords: the tonic, the ghammaz, the centres the maqam rests on, then the usual
 * modulations (one tap: the band moves there on its next bar line).
 */
object ChordPadModel {
    enum class Kind { DEGREE, MAJOR, MINOR, SEVENTH, DIMINISHED, TONIC, GHAMMAZ, CENTRE, MODULATION, RETURN }

    /**
     * One button. [chord] is what the band takes (null for a modulation: [modulateTo] is the maqam id).
     * [label] is the big text (chord or note name, Latin letters), [sub] the small line (degree numeral, or
     * the role in the maqam, in the app's language). [id] is stable per button (test tag "pad.<id>").
     */
    data class PadButton(
        val id: String,
        val chord: Chord?,
        val label: String,
        val sub: String,
        val kind: Kind,
        val modulateTo: String? = null,
    )

    // ------------------------------------------------------------------ names
    private val SHARPS = arrayOf("C", "C#", "D", "D#", "E", "F", "F#", "G", "G#", "A", "A#", "B")
    private val FLATS = arrayOf("C", "Db", "D", "Eb", "E", "F", "Gb", "G", "Ab", "A", "Bb", "B")

    /** true when the key is written with sharps (G D A E B F# major and their relative minors) */
    fun sharpKey(root: Int, scale: ScaleType): Boolean {
        val minorish = scale.intervals.contains(3) && !scale.intervals.contains(4)
        val major = Math.floorMod(if (minorish) root + 3 else root, 12)
        return major in setOf(7, 2, 9, 4, 11, 6)
    }

    /** a pitch class spelled for the key (F# in D major, Bb in F major) */
    fun noteName(pc: Int, sharps: Boolean): String = (if (sharps) SHARPS else FLATS)[Math.floorMod(pc, 12)]

    fun chordName(c: Chord, sharps: Boolean): String = chordName(c) { noteName(it, sharps) }
    fun chordName(c: Chord, spell: (Int) -> String): String {
        val n = spell(c.root) + c.type.symbol
        return if (c.bass != c.root) n + "/" + spell(c.bass) else n
    }

    private val LETTERS = "CDEFGAB"
    private val NATURAL = intArrayOf(0, 2, 4, 5, 7, 9, 11)

    /**
     * Spells pitch classes for a key: the notes of a seven-note scale with one letter each (D freygish =
     * D Eb F# G A Bb C), anything else as the key's signature leans (sharps in G D A E B F#, flats otherwise).
     */
    fun speller(root: Int, scale: ScaleType): (Int) -> String {
        val sharps = sharpKey(root, scale)
        val map = HashMap<Int, String>()
        if (scale.intervals.size == 7) {
            val rootName = noteName(root, sharps)
            val l0 = LETTERS.indexOf(rootName[0])
            for ((i, iv) in scale.intervals.withIndex()) {
                val pc = Math.floorMod(root + iv, 12)
                val li = (l0 + i) % 7
                var d = Math.floorMod(pc - NATURAL[li], 12); if (d > 6) d -= 12
                val acc = when (d) { 0 -> ""; 1 -> "#"; -1 -> "b"; else -> null } ?: continue
                map[pc] = LETTERS[li] + acc
            }
        }
        return { pc -> map[Math.floorMod(pc, 12)] ?: noteName(pc, sharps) }
    }

    private val ROMAN = arrayOf("I", "II", "III", "IV", "V", "VI", "VII")

    /** degree numeral of a chord on scale degree [degree] (0-based): upper case major, lower case minor, ° diminished, + augmented */
    fun numeral(degree: Int, type: ChordType, flat: Boolean = false): String {
        val r = ROMAN[degree % 7]
        val base = when (type) {
            ChordType.MIN, ChordType.MIN7, ChordType.MIN6, ChordType.MIN9, ChordType.MIN_MAJ7 -> r.lowercase()
            ChordType.DIM, ChordType.DIM7, ChordType.M7B5 -> r.lowercase()
            else -> r
        }
        val suffix = when (type) { ChordType.DIM, ChordType.DIM7 -> "°"; ChordType.M7B5 -> "ø"; ChordType.AUG -> "+"; ChordType.DOM7, ChordType.MAJ7, ChordType.MIN7 -> "7"; else -> "" }
        return (if (flat) "♭" else "") + base + suffix
    }

    private fun typeOf(q: ChordQuality): ChordType = when (q) {
        ChordQuality.MAJOR -> ChordType.MAJ; ChordQuality.MINOR -> ChordType.MIN; ChordQuality.DIM -> ChordType.DIM
        ChordQuality.AUG -> ChordType.AUG; ChordQuality.SUS2 -> ChordType.SUS2; ChordQuality.SUS4 -> ChordType.SUS4
        ChordQuality.MAJ7 -> ChordType.MAJ7; ChordQuality.MIN7 -> ChordType.MIN7; ChordQuality.DOM7 -> ChordType.DOM7
        ChordQuality.MIN7B5 -> ChordType.M7B5; ChordQuality.ADD9 -> ChordType.ADD9; ChordQuality.MIN9 -> ChordType.MIN9
    }

    /** The seven-note scale the pad builds its chords from (pentatonic, blues and chromatic use major or natural minor). */
    fun heptatonic(scale: ScaleType): ScaleType = when {
        scale.intervals.size == 7 -> scale
        scale.intervals.contains(3) && !scale.intervals.contains(4) -> ScaleType.MINOR
        else -> ScaleType.MAJOR
    }

    /** numeral of any chord relative to the key (for the off-scale chords: II, ♭VII, iv ...) */
    fun relativeNumeral(root: Int, c: Chord): String {
        val iv = Math.floorMod(c.root - root, 12)
        // semitone -> (degree, flat?) as usually written: bII II bIII III IV #IV/bV V bVI VI bVII VII
        val (deg, flat) = when (iv) { 0 -> 0 to false; 1 -> 1 to true; 2 -> 1 to false; 3 -> 2 to true; 4 -> 2 to false; 5 -> 3 to false
            6 -> 4 to true; 7 -> 4 to false; 8 -> 5 to true; 9 -> 5 to false; 10 -> 6 to true; else -> 6 to false }
        return numeral(deg, c.type, flat)
    }

    // ------------------------------------------------------------------ western
    /** The western pad for [root] / [scale]: diatonic degrees, then majors, minors, sevenths, diminished (no repeats). */
    fun western(root: Int, scale: ScaleType): List<PadButton> {
        val sc = heptatonic(scale)
        val spell = speller(root, sc)
        val out = ArrayList<PadButton>()
        val seen = HashSet<Int>()
        fun add(c: Chord, sub: String, kind: Kind) {
            val packed = ChordDetector.pack(c)
            if (!seen.add(packed)) return
            val name = chordName(c, spell)
            out += PadButton(name, c, name, sub, kind)
        }
        val diatonic = (0 until 7).map { d -> val ch = diatonicChord(root, sc, d); d to Chord(ch.root, typeOf(ch.quality)) }
        for ((d, c) in diatonic) add(c, numeral(d, c.type), Kind.DEGREE)
        // the other majors: secondary dominants first (V/V, V/vi, V/ii), then the borrowed ones (bVII, bIII, bVI, IV, V), the rest
        for (iv in intArrayOf(2, 4, 9, 10, 3, 8, 5, 7, 0, 11, 1, 6)) { val c = Chord(Math.floorMod(root + iv, 12), ChordType.MAJ); add(c, relativeNumeral(root, c), Kind.MAJOR) }
        // the other minors: iv, i, v, then the rest by distance
        for (iv in intArrayOf(5, 0, 7, 2, 4, 9, 11, 10, 3, 8, 1, 6)) { val c = Chord(Math.floorMod(root + iv, 12), ChordType.MIN); add(c, relativeNumeral(root, c), Kind.MINOR) }
        // sevenths: the dominant 7 of the key and the secondary dominants, the scale's own sevenths (maj7, m7), I7 (to IV)
        for (iv in intArrayOf(7, 2, 4, 9, 0, 11, 5, 10)) { val c = Chord(Math.floorMod(root + iv, 12), ChordType.DOM7); add(c, relativeNumeral(root, c), Kind.SEVENTH) }
        for (d in 0 until 7) {
            val ch = diatonicChord(root, sc, d, seventh = true)
            val c = Chord(ch.root, typeOf(ch.quality))
            if (c.type == ChordType.MAJ7 || c.type == ChordType.MIN7) add(c, numeral(d, c.type), Kind.SEVENTH)
        }
        // diminished: vii° (leading tone), the half-diminished ii of minor, the passing dim7s (#i°7, #iv°7, vii°7)
        val lead = Math.floorMod(root + 11, 12)
        add(Chord(lead, ChordType.DIM), relativeNumeral(root, Chord(lead, ChordType.DIM)), Kind.DIMINISHED)
        add(Chord(lead, ChordType.DIM7), relativeNumeral(root, Chord(lead, ChordType.DIM7)), Kind.DIMINISHED)
        add(Chord(Math.floorMod(root + 2, 12), ChordType.M7B5), relativeNumeral(root, Chord(Math.floorMod(root + 2, 12), ChordType.M7B5)), Kind.DIMINISHED)
        for (iv in intArrayOf(1, 6, 8)) { val c = Chord(Math.floorMod(root + iv, 12), ChordType.DIM7); add(c, relativeNumeral(root, c), Kind.DIMINISHED) }
        return out
    }

    /**
     * Chords likely to come next after [current] (functional harmony): V -> I (and vi, the deceptive
     * cadence), ii -> V, IV -> V / I, vi -> ii / IV, I -> IV / V / vi, iii -> vi, vii° -> I, a secondary
     * dominant -> its target. Only a light hint: ids of buttons in [pad].
     */
    fun suggestions(current: Chord?, root: Int, scale: ScaleType, pad: List<PadButton>): Set<String> {
        val sc = heptatonic(scale)
        val diatonic = (0 until 7).map { d -> diatonicChord(root, sc, d).root }
        fun degreeIds(vararg ds: Int): List<String> = ds.toList().mapNotNull { d: Int -> pad.firstOrNull { it.kind == Kind.DEGREE && it.chord?.root == diatonic[d] }?.id }
        if (current == null) return degreeIds(0, 3, 4).toSet()
        val deg = diatonic.indexOf(current.root)
        val inScale = pad.any { it.kind == Kind.DEGREE && it.chord?.let { c -> c.root == current.root } == true }
        val ids = if (inScale && deg >= 0) when (deg) {
            0 -> degreeIds(3, 4, 5)
            1 -> degreeIds(4, 6)
            2 -> degreeIds(5, 3)
            3 -> degreeIds(4, 0, 1)
            4 -> degreeIds(0, 5)
            5 -> degreeIds(1, 3)
            else -> degreeIds(0, 2)
        } else emptyList()
        // a dominant (7 or a major off the scale) leads a fifth down
        val target = Math.floorMod(current.root + 5, 12)
        val resolve = if (current.type == ChordType.DOM7 || (current.type == ChordType.MAJ && !inScale))
            pad.firstOrNull { it.kind == Kind.DEGREE && it.chord?.root == target }?.id else null
        // a diminished chord leads a semitone up
        val up = if (current.type == ChordType.DIM || current.type == ChordType.DIM7)
            pad.firstOrNull { it.kind == Kind.DEGREE && it.chord?.root == Math.floorMod(current.root + 1, 12) }?.id else null
        return (ids + listOfNotNull(resolve, up)).filter { id -> pad.none { it.id == id && it.chord == current } }.toSet()
    }

    // ------------------------------------------------------------------ maqam
    /**
     * Arabic names of the notes of the main octave (pitch class + whether it is a half-flat), as the
     * maqam books name them (MaqamWorld's note names; Rast = C, Dukah = D, Sikah = E half-flat ...).
     * Only the common ones; others get no name.
     */
    private val ARABIC = mapOf(
        (0 to false) to ("Rast" to "ראסט"), (2 to false) to ("Dukah" to "דוקה"), (4 to true) to ("Sikah" to "סיכא"),
        (3 to false) to ("Kurd" to "כורד"), (4 to false) to ("Busalik" to "בוסליכ"), (5 to false) to ("Jaharkah" to "ג'הארכה"),
        (6 to false) to ("Hijaz" to "חיג'אז"), (7 to false) to ("Nawa" to "נווא"), (8 to false) to ("Hisar" to "חסאר"),
        (9 to false) to ("Husayni" to "חוסייני"), (11 to true) to ("Awj" to "אוג'"), (10 to false) to ("Ajam" to "עג'ם"),
    )

    /** Note name with its quarter-tone mark ("E¼♭" for E half-flat) as the project tunes it. */
    fun tunedName(pc: Int, tuning: FloatArray?, sharps: Boolean = false): String {
        val c = tuning?.getOrNull(Math.floorMod(pc, 12)) ?: 0f
        return noteName(pc, sharps) + centsMark(c)
    }

    fun arabicName(pc: Int, tuning: FloatArray?, hebrew: Boolean): String? {
        val half = (tuning?.getOrNull(Math.floorMod(pc, 12)) ?: 0f) <= -25f
        val n = ARABIC[Math.floorMod(pc, 12) to half] ?: return null
        return if (hebrew) n.second else n.first
    }

    private fun jinsName(id: String, hebrew: Boolean): String {
        val j = Maqamat.jinsById(id)
        val base = id.removePrefix("upper_")
        return j?.let { if (hebrew) it.nameHe else it.nameEn } ?: (Maqamat.jinsById(base)?.let { if (hebrew) it.nameHe else it.nameEn } ?: base.replaceFirstChar { it.uppercase() })
    }

    /** Words the maqam pad needs, in the app's language. */
    data class Words(val tonic: String, val ghammaz: String, val jins: String, val centre: String, val back: String)
    val WORDS_EN = Words("Tonic", "Ghammaz", "Jins", "Centre", "Back to")
    val WORDS_HE = Words("טוניקה", "ע'מאז", "ג'נס", "מרכז", "חזרה ל")

    /**
     * The maqam pad for [m] on [root] (the project's key): tonic, ghammaz, the other degrees the maqam
     * rests on (emphasis), then its usual modulations ([modulations], most common first, from
     * PerformController.modulationSuggestions) and the return home ([homeId]).
     * The band's chord for a centre is ROOT on that note (the band's drone and bass move there; maqam
     * bands snap their lines into the maqam), as PerformController.maqamTonic does for the tonic.
     */
    fun maqam(m: MaqamInfo, root: Int, tuning: FloatArray?, hebrew: Boolean, modulations: List<MaqamInfo>, homeId: String? = null): List<PadButton> {
        val w = if (hebrew) WORDS_HE else WORDS_EN
        val out = ArrayList<PadButton>()
        fun noteLabel(pc: Int): String = tunedName(pc, tuning)
        fun ar(pc: Int) = arabicName(pc, tuning, hebrew)?.let { " · $it" } ?: ""
        val tonic = Math.floorMod(root, 12)
        out += PadButton("maqam.tonic", Chord(tonic, ChordType.ROOT), noteLabel(tonic), w.tonic + ar(tonic) + " · " + w.jins + " " + jinsName(m.lowerJins, hebrew), Kind.TONIC)
        val gi = TakhtMaqam.ghammaz(m)
        val gpc = Math.floorMod(root + m.ascending[gi].semi, 12)
        out += PadButton("maqam.ghammaz", Chord(gpc, ChordType.ROOT), noteLabel(gpc), w.ghammaz + ar(gpc) + " · " + w.jins + " " + jinsName(m.upperJins, hebrew), Kind.GHAMMAZ)
        for (i in TakhtMaqam.anchors(m)) {
            if (i == 0 || i == gi) continue
            val pc = Math.floorMod(root + m.ascending[i].semi, 12)
            out += PadButton("maqam.centre.$i", Chord(pc, ChordType.ROOT), noteLabel(pc), w.centre + ar(pc), Kind.CENTRE)
        }
        // the octave's neighbour below the tonic (the leading degree the qafla often touches) is a usual move too
        val below = m.ascending.last().semi
        val bpc = Math.floorMod(root + below, 12)
        if (out.none { it.chord?.root == bpc }) out += PadButton("maqam.centre.7", Chord(bpc, ChordType.ROOT), noteLabel(bpc), w.centre + ar(bpc), Kind.CENTRE)
        for (t in modulations) {
            val name = if (hebrew) t.nameHe else t.nameEn
            if (t.id == homeId) out += PadButton("mod.${t.id}", null, (if (hebrew) "↪ " else "↩ ") + name, w.back + name, Kind.RETURN, t.id)
            else out += PadButton("mod.${t.id}", null, (if (hebrew) "← " else "→ ") + name, t.nameAr, Kind.MODULATION, t.id)
        }
        return out
    }

    /** The maqam pad's hint: from the tonic the ghammaz; from the ghammaz home; from a centre the tonic. */
    fun maqamSuggestions(current: Chord?, pad: List<PadButton>): Set<String> {
        val tonic = pad.firstOrNull { it.kind == Kind.TONIC } ?: return emptySet()
        val gh = pad.firstOrNull { it.kind == Kind.GHAMMAZ }
        return when {
            current == null -> setOf(tonic.id)
            current.root == tonic.chord?.root -> setOfNotNull(gh?.id, pad.firstOrNull { it.kind == Kind.CENTRE }?.id)
            current.root == gh?.chord?.root -> setOf(tonic.id)
            else -> setOfNotNull(tonic.id, gh?.id)
        }
    }

    /** Is [scale] a maqam (its pad shows maqam degrees, not chords, when the band does not follow chords)? */
    fun isMaqamScale(scale: ScaleType?): Boolean = scale?.family == ScaleFamily.MAQAM
}
