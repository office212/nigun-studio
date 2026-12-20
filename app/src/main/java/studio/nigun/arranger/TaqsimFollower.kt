package studio.nigun.arranger

import studio.nigun.model.MaqamInfo

/**
 * Follows a free taqsim and tells the drone where to sit. The player's notes are weighed by how
 * long they are dwelt on (the time until the next note, at most [maxDwellMs]) over the last
 * [windowMs]; when more than [up] of that time lies in the upper region (the ghammaz and above,
 * within the octave) the drone moves to the ghammaz, below [down] it returns to the tonic
 * (hysteresis, so a passing note does not move it). A long note on the tonic (a qafla, the
 * cadence) brings it home at once. "Upper" is measured from the tonic the player actually plays
 * (the last tonic heard when the window holds none, the first otherwise), so the qarar below the
 * tonic counts as low.
 *
 * Pure: the caller feeds notes with their time and sends [Chord]s to the band (CMD_CHORD).
 */
class TaqsimFollower(
    info: MaqamInfo,
    /** the maqam's tonic as played (pitch class) */
    val root: Int,
    private val windowMs: Long = 6000,
    private val maxDwellMs: Long = 2500,
    private val up: Double = 0.6,
    private val down: Double = 0.35,
    private val qaflaMs: Long = 1200,
) {
    enum class Region { TONIC, GHAMMAZ }

    val ghammazSemi: Int = TakhtMaqam.ghammazSemi(info)
    var region: Region = Region.TONIC
        private set

    private data class Hit(val note: Int, val at: Long)
    private val hits = ArrayDeque<Hit>()

    /** The drone's chord now: the tonic, or the ghammaz, as a root-only chord. */
    fun chord(): Chord = Chord(Math.floorMod(root + if (region == Region.GHAMMAZ) ghammazSemi else 0, 12), ChordType.ROOT)

    /** the tonic as the player plays it (MIDI): the first tonic played, until then the tonic just under the first note */
    private var home: Int? = null

    /** the ghammaz and above, within the octave over the player's tonic (notes under the tonic are the lower region) */
    private fun upper(note: Int): Boolean {
        val h = home ?: return false
        return note - h >= ghammazSemi
    }

    /** A note began at [nowMs]; returns the new chord when the region changed, else null. */
    fun noteOn(note: Int, nowMs: Long): Chord? {
        // the note before it has ended its dwell: a long tonic is a cadence
        val prev = hits.lastOrNull()
        if (Math.floorMod(note - root, 12) == 0 && (home == null || hits.none { Math.floorMod(it.note - root, 12) == 0 })) home = note
        if (home == null) home = note - Math.floorMod(note - root, 12)
        hits.addLast(Hit(note, nowMs))
        while (hits.size > 2 && hits.first().at < nowMs - windowMs) hits.removeFirst()
        if (prev != null && region == Region.GHAMMAZ && Math.floorMod(prev.note - root, 12) == 0 && nowMs - prev.at >= qaflaMs) return set(Region.TONIC)
        return evaluate(nowMs)
    }

    /** Re-weigh at [nowMs] (also while a note is held: its dwell keeps growing). */
    fun evaluate(nowMs: Long): Chord? {
        var upperMs = 0.0; var total = 0.0
        val list = hits.toList()
        for ((i, h) in list.withIndex()) {
            val end = list.getOrNull(i + 1)?.at ?: nowMs
            val from = maxOf(h.at, nowMs - windowMs)
            val dwell = (minOf(end, h.at + maxDwellMs) - from).coerceAtLeast(0).toDouble()
            total += dwell
            if (upper(h.note)) upperMs += dwell
        }
        if (total <= 0.0) return null
        val share = upperMs / total
        return when {
            region == Region.TONIC && share > up -> set(Region.GHAMMAZ)
            region == Region.GHAMMAZ && share < down -> set(Region.TONIC)
            else -> null
        }
    }

    private fun set(r: Region): Chord { region = r; return chord() }

    /** Share of the recent dwell time in the upper region (for the screen and the tests). */
    fun upperShare(nowMs: Long): Double {
        var upperMs = 0.0; var total = 0.0
        val list = hits.toList()
        for ((i, h) in list.withIndex()) {
            val end = list.getOrNull(i + 1)?.at ?: nowMs
            val dwell = (minOf(end, h.at + maxDwellMs) - maxOf(h.at, nowMs - windowMs)).coerceAtLeast(0).toDouble()
            total += dwell; if (upper(h.note)) upperMs += dwell
        }
        return if (total > 0) upperMs / total else 0.0
    }
}
