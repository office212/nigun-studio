package studio.nigun.edit

import kotlin.math.roundToLong
import kotlin.random.Random
import studio.nigun.model.Chord
import studio.nigun.model.ChordQuality
import studio.nigun.model.Note
import studio.nigun.model.PPQ
import studio.nigun.model.ScaleType

/** Pure note-editing functions used by the piano roll and step sequencer. */
object NoteOps {
    val GRID_CHOICES = listOf(PPQ * 4L, PPQ * 2L, PPQ.toLong(), PPQ / 2L, PPQ / 4L, PPQ / 8L, PPQ / 3L, PPQ / 6L)

    fun snap(tick: Long, grid: Long): Long = if (grid <= 1) tick else (tick.toDouble() / grid).roundToLong() * grid

    /** Moves note starts toward the grid. strength 1 = hard quantise. Lengths are quantised too if asked. */
    fun quantize(notes: List<Note>, grid: Long, strength: Float = 1f, lengths: Boolean = false): List<Note> = notes.map { n ->
        val target = snap(n.start, grid)
        val start = (n.start + (target - n.start) * strength).roundToLong().coerceAtLeast(0)
        val len = if (lengths) maxOf(grid, snap(n.length, grid)) else n.length
        n.copy(start = start, length = len)
    }

    /** Delays every second `grid` subdivision by amount (0..1 of half a grid step). */
    fun swing(notes: List<Note>, grid: Long, amount: Float): List<Note> = notes.map { n ->
        val idx = Math.floorDiv(snap(n.start, grid), grid)
        if (idx % 2L == 1L && kotlin.math.abs(n.start - snap(n.start, grid)) < grid / 4) {
            n.copy(start = snap(n.start, grid) + (grid * 0.5f * amount).roundToLong())
        } else n
    }

    /** Random timing (± ticks) and velocity (± fraction) variation. Deterministic for a seed. */
    fun humanize(notes: List<Note>, timing: Long, velocity: Float, seed: Long): List<Note> {
        val r = Random(seed)
        return notes.map { n ->
            val dt = if (timing > 0) r.nextLong(-timing, timing + 1) else 0L
            val dv = if (velocity > 0) (r.nextFloat() * 2 - 1) * velocity else 0f
            n.copy(start = (n.start + dt).coerceAtLeast(0), velocity = (n.velocity + dv).coerceIn(0.05f, 1f))
        }
    }

    fun toScale(notes: List<Note>, root: Int, scale: ScaleType) = notes.map { it.copy(pitch = scale.snap(root, it.pitch)) }

    fun transpose(notes: List<Note>, semis: Int) = notes.map { it.copy(pitch = (it.pitch + semis).coerceIn(0, 127)) }

    fun scaleVelocity(notes: List<Note>, factor: Float) = notes.map { it.copy(velocity = (it.velocity * factor).coerceIn(0.05f, 1f)) }

    fun legato(notes: List<Note>): List<Note> {
        val sorted = notes.sortedBy { it.start }
        return sorted.map { n ->
            val next = sorted.firstOrNull { it.start > n.start }
            if (next != null) n.copy(length = next.start - n.start) else n
        }
    }

    /** Notes of a chord built on `root` (MIDI pitch), placed at start with length. */
    fun chordNotes(rootPitch: Int, quality: ChordQuality, start: Long, length: Long, velocity: Float): List<Note> =
        quality.intervals.map { Note(rootPitch + it, start, length, velocity) }

    /** Chord whose root is the scale degree under `pitch` (diatonic triad when the pitch is in the scale). */
    fun diatonicChordAt(pitch: Int, root: Int, scale: ScaleType, seventh: Boolean): List<Int> {
        val deg = scale.degreeOf(root, pitch)
        if (deg < 0 || scale.intervals.size != 7) return ChordQuality.MAJOR.intervals.map { pitch + it }
        val base = pitch - scale.degreeToPitch(root, deg, 0)
        val count = if (seventh) 4 else 3
        return (0 until count).map { k -> scale.degreeToPitch(root, deg + 2 * k, base) }
    }

    enum class ArpMode { UP, DOWN, UP_DOWN, RANDOM, CHORD_REPEAT }

    /**
     * Arpeggiates every group of simultaneous notes (a chord) into a sequence of `rate`-tick notes
     * over the chord's length.
     */
    fun arpeggiate(notes: List<Note>, rate: Long, mode: ArpMode, octaves: Int = 1, gate: Float = 0.8f, seed: Long = 1): List<Note> {
        val r = Random(seed)
        val groups = notes.groupBy { it.start }
        val out = ArrayList<Note>()
        for ((start, chord) in groups.toSortedMap()) {
            val len = chord.maxOf { it.length }
            val base = chord.map { it.pitch }.sorted()
            val pitches = (0 until octaves.coerceAtLeast(1)).flatMap { o -> base.map { it + 12 * o } }
            val seq = when (mode) {
                ArpMode.UP -> pitches
                ArpMode.DOWN -> pitches.reversed()
                ArpMode.UP_DOWN -> pitches + pitches.reversed().drop(1).dropLast(1)
                ArpMode.RANDOM -> pitches
                ArpMode.CHORD_REPEAT -> emptyList()
            }
            val vel = chord.maxOf { it.velocity }
            var t = 0L
            var i = 0
            while (t < len) {
                if (mode == ArpMode.CHORD_REPEAT) {
                    base.forEach { p -> out += Note(p, start + t, (rate * gate).roundToLong().coerceAtLeast(1), vel * if (i % 2 == 0) 1f else 0.8f) }
                } else {
                    val p = if (mode == ArpMode.RANDOM) pitches[r.nextInt(pitches.size)] else seq[i % seq.size]
                    out += Note(p, start + t, (rate * gate).roundToLong().coerceAtLeast(1), vel * if (i % 4 == 0) 1f else 0.85f)
                }
                t += rate; i++
            }
        }
        return out
    }

    /** Pen pressure (0..1) to a musical velocity curve. */
    fun pressureToVelocity(pressure: Float): Float = (0.15f + 0.85f * Math.pow(pressure.coerceIn(0f, 1f).toDouble(), 0.7).toFloat()).coerceIn(0.05f, 1f)

    fun chordName(c: Chord) = c.name()
}
