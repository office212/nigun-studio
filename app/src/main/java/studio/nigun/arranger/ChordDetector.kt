package studio.nigun.arranger

/**
 * Reads the left hand as a chord, the way arranger keyboards do. Pure functions (no Android, no engine).
 */
object ChordDetector {
    private val BLACK = booleanArrayOf(false, true, false, true, false, false, true, false, true, false, true, false)
    fun isBlack(note: Int) = BLACK[Math.floorMod(note, 12)]
    private val SEVENTHS = setOf(ChordType.DOM7, ChordType.MAJ7, ChordType.MIN7, ChordType.MIN_MAJ7, ChordType.DOM9, ChordType.MIN9)

    /** Preference among equally good readings: simple chords first. */
    private fun complexity(t: ChordType): Int = when (t) {
        ChordType.MAJ, ChordType.MIN -> 0
        ChordType.DOM7, ChordType.MAJ7, ChordType.MIN7 -> 1
        ChordType.SUS4, ChordType.DIM, ChordType.AUG, ChordType.MAJ6, ChordType.MIN6, ChordType.DIM7, ChordType.M7B5, ChordType.ADD9 -> 2
        ChordType.SUS2 -> 3
        ChordType.MIN_MAJ7, ChordType.DOM7SUS4, ChordType.DOM9, ChordType.MIN9 -> 3
        ChordType.POWER, ChordType.ROOT -> 4
    }

    fun detect(mode: ChordMode, notes: Collection<Int>, bassInversion: Boolean = false): Chord? = when (mode) {
        ChordMode.FINGERED -> fingered(notes, bassInversion)
        ChordMode.SINGLE_FINGER -> singleFinger(notes)
        ChordMode.OFF -> null
    }

    /**
     * Fingered chords: every [ChordType] in any inversion. The lowest key decides between equally good
     * readings (C E G A = C6, A C E G = Am7). A bass key that is not a chord tone makes a slash chord
     * (D + C E G... is read as Cadd9; Bb + C E G = C/Bb is C7 heard from Bb). With [bassInversion] an inverted
     * chord also keeps its lowest key as the bass (C/E), otherwise the band plays the root.
     * Two keys: a fifth or fourth is a power chord, thirds are major/minor triads (root by the interval),
     * a minor seventh is a 7th chord; anything else plays the lowest key's root.
     */
    fun fingered(notes: Collection<Int>, bassInversion: Boolean = false): Chord? {
        if (notes.isEmpty()) return null
        val low = notes.min()
        val bass = Math.floorMod(low, 12)
        val pcs = notes.map { Math.floorMod(it, 12) }.toSet()
        if (pcs.size == 1) return Chord(bass, ChordType.ROOT)
        if (pcs.size == 2) {
            val other = (pcs - bass).first()
            val iv = Math.floorMod(other - bass, 12)
            return when (iv) {
                7 -> Chord(bass, ChordType.POWER)
                5 -> Chord(other, ChordType.POWER)
                4 -> Chord(bass, ChordType.MAJ)
                8 -> Chord(other, ChordType.MAJ)
                3 -> Chord(bass, ChordType.MIN)
                9 -> Chord(other, ChordType.MIN)
                10 -> Chord(bass, ChordType.DOM7)
                11 -> Chord(bass, ChordType.MAJ7)
                else -> Chord(bass, ChordType.ROOT)
            }.let { if (bassInversion && it.root != bass) it.copy(bass = bass) else it }
        }
        var best: Chord? = null
        var bestScore = Int.MIN_VALUE
        for (root in 0 until 12) for (t in ChordType.entries) {
            if (t == ChordType.ROOT || t == ChordType.POWER) continue
            val tpl = t.intervals.map { (root + it) % 12 }.toSet()
            val hit = pcs.count { it in tpl }
            val extra = pcs.size - hit
            val fifth = (root + 7) % 12
            val missing = tpl.count { it !in pcs }
            // a seventh chord may leave out its fifth (C E Bb = C7); other chords need all their notes
            val missFifthOnly = missing == 1 && fifth in tpl && fifth !in pcs && t in SEVENTHS
            var score = 10 * hit - 12 * extra - (if (missFifthOnly) 2 else 4 * missing) - complexity(t)
            if (root !in pcs) score -= 8
            if (root != bass) score -= 3
            if (score > bestScore) { bestScore = score; best = Chord(root, t) }
        }
        val c = best ?: return Chord(bass, ChordType.ROOT)
        val tones = c.type.intervals.map { (c.root + it) % 12 }
        // a bass key outside the triad/seventh (not a chord tone, or the 9th of an add9: F/G) is a slash bass
        val tension = Math.floorMod(bass - c.root, 12) == 2
        return if (bass != c.root && (bassInversion || bass !in tones || tension)) c.copy(bass = bass) else c
    }

    /**
     * Single finger (arranger convention): the highest key is the root of a major chord; with a white key
     * below it a 7th, with a black key below it minor, with both a minor 7th.
     */
    fun singleFinger(notes: Collection<Int>): Chord? {
        if (notes.isEmpty()) return null
        val top = notes.max()
        val below = notes.filter { it < top }
        val white = below.any { !isBlack(it) }
        val black = below.any { isBlack(it) }
        val type = when {
            white && black -> ChordType.MIN7
            black -> ChordType.MIN
            white -> ChordType.DOM7
            else -> ChordType.MAJ
        }
        return Chord(Math.floorMod(top, 12), type)
    }

    /** Engine form (ArrangerApi.CMD_CHORD). */
    fun pack(c: Chord): Int = c.root or (c.type.ordinal shl 4) or (c.bass shl 12)
    fun unpack(v: Int): Chord? = if (v < 0) null else
        Chord(v and 15, ChordType.entries.getOrElse((v shr 4) and 255) { ChordType.MAJ }, (v shr 12) and 15)
}
