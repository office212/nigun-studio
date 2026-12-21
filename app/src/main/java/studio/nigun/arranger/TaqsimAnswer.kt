package studio.nigun.arranger

/**
 * Round 6: the second player in the room. When a phrase of a free taqsim ends (the player let go and
 * rests), a qanun (an oud when the player plays the qanun) answers with a short phrase made from the
 * player's own: an echo of its last notes, the same notes turned around their upper neighbours, or a
 * qafla that walks down the maqam to the tonic, ending on the player's last note or on the tonic, the
 * long last note as the qanun's tremolo. Only notes of the maqam (the player's own and scale steps from
 * the project's mask), in the qanun's middle register. Pure: times are ms from the answer's start.
 */
object TaqsimAnswer {
    data class Note(val atMs: Long, val note: Int, val durMs: Long, val vel: Float)
    enum class Kind { ECHO, TURN, QAFLA }

    /** register the answer sits in */
    const val LO = 57
    const val HI = 84

    /**
     * The answer to [phrase] (the player's notes in order, MIDI, with their velocities): [root] is the
     * maqam's tonic (pitch class), [mask] its scale (bit i = root + i), [n] the answer's number (the kinds take turns).
     */
    fun answer(phrase: List<Pair<Int, Float>>, root: Int, mask: Int, n: Int): Pair<Kind, List<Note>> {
        if (phrase.isEmpty()) return Kind.ECHO to emptyList()
        val vel = (phrase.map { it.second }.average().toFloat() * 0.8f).coerceIn(0.35f, 0.8f)
        val notes = phrase.map { it.first }
        val last = notes.last()
        val endsOnTonic = Math.floorMod(last - root, 12) == 0
        val kinds = if (endsOnTonic) listOf(Kind.ECHO, Kind.TURN) else listOf(Kind.ECHO, Kind.TURN, Kind.QAFLA)
        val kind = kinds[Math.floorMod(n, kinds.size)]
        fun inScale(m: Int) = (mask shr Math.floorMod(m - root, 12)) and 1 == 1
        fun up(m: Int): Int { var x = m + 1; while (!inScale(x) && x < m + 4) x++; return x }
        fun down(m: Int): Int { var x = m - 1; while (!inScale(x) && x > m - 4) x--; return x }
        // the last notes, repeated notes merged
        val tail = notes.fold(ArrayList<Int>()) { acc, m -> if (acc.lastOrNull() != m) acc += m; acc }.takeLast(4)
        val line = ArrayList<Pair<Int, Long>>()   // note, duration
        when (kind) {
            Kind.ECHO -> tail.forEachIndexed { i, m -> line += m to (if (i == tail.size - 1) 0L else 200L + 25L * i) }
            Kind.TURN -> tail.takeLast(3).let { tt -> tt.forEachIndexed { i, m ->
                line += up(m) to 90L
                line += m to (if (i == tt.size - 1) 0L else 230L)
            } }
            Kind.QAFLA -> {
                // from the phrase's high point down the maqam to the tonic under the last note
                val top = tail.max()
                var tonic = last - Math.floorMod(last - root, 12)
                if (last - tonic > 7) tonic += 12
                if (tonic > top) tonic -= 12
                var m = top
                line += m to 190L
                var guard = 0
                while (m > tonic && guard++ < 10) { m = down(m); line += m to if (m <= tonic) 0L else 190L }
            }
        }
        // the register: the line moved by octaves to sit in the qanun's middle
        val mid = (line.minOf { it.first } + line.maxOf { it.first }) / 2
        var shift = 0
        while (mid + shift < LO + 6) shift += 12
        while (mid + shift > HI - 6) shift -= 12
        val out = ArrayList<Note>()
        var t = 0L
        line.forEachIndexed { i, (m, d) ->
            val note = m + shift
            if (d > 0) { out += Note(t, note, (d * 0.92).toLong(), vel * if (i == 0) 1.05f else 1f); t += d }
            else {
                // the last note: the qanun's tremolo (the same string picked fast), softening
                repeat(6) { k -> out += Note(t, note, 70L, vel * (1f - 0.08f * k)) ; t += 80L }
                out += Note(t, note, 600L, vel * 0.5f)
                t += 600L
            }
        }
        return kind to out
    }
}
