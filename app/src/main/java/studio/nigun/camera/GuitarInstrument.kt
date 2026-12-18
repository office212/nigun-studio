package studio.nigun.camera

import studio.nigun.model.Chord
import studio.nigun.model.diatonicChord

/**
 * One hand picks a chord by its height (the seven diatonic chords of the project key, I at the
 * top); the other hand strums by moving its index fingertip through the strum line. Down strokes
 * play low to high, up strokes high to low; strings are staggered by [staggerMs]. A new strum
 * releases the previous one.
 */
class GuitarInstrument : AirInstrument {
    /** True: the chord hand is on the left of the picture (the strumming hand on the right). */
    @Volatile var chordSideLeft = true
    @Volatile var sevenths = false
    /** Strum line height (normalised); calibration moves it to the strumming fingertip. */
    @Volatile var strumY = 0.55f
    var chordTop = 0.12f
    var chordBottom = 0.88f
    /** Half height of the dead band around the strum line (normalised). */
    var band = 0.02f
    var staggerMs = 12L
    /** Strum speed (hand sizes per second) for the softest and the loudest strum. */
    var minSpeed = 0.5f
    var maxSpeed = 10f

    override var calibState = CalibState.NONE; private set

    var degree = 0; private set
    /** -1 above the line, 1 below, 0 unknown. */
    private var side = 0
    private var strumSlot = -1
    private var speedPeak = 0f
    private var held: List<Int> = emptyList()
    @Volatile private var gen = 0
    private var lastStrumT = Long.MIN_VALUE / 2
    var lastDown: Boolean? = null; private set

    fun chordFor(degree: Int, key: MusicKey): Chord = diatonicChord(key.root, key.scale, degree, sevenths)

    /** Notes of a strummed chord, low to high: a bass root, then a close voicing above it. */
    fun voicing(c: Chord): List<Int> {
        val bass = 40 + Math.floorMod(c.root - 40, 12)
        val mid = c.voicing(57)
        val top = c.voicing(66).take(2)
        return (listOf(bass) + mid + top).distinct().sorted().take(6)
    }

    private fun isChordSide(x: Float) = if (chordSideLeft) x < 0.5f else x >= 0.5f

    override fun calibrate(tNanos: Long, present: Array<TrackedHand?>, key: MusicKey) {
        val strum = present.filterNotNull().firstOrNull { !isChordSide(it.x(Lm.WRIST)) }
        if (strum == null) { calibState = CalibState.FAILED; return }
        strumY = strum.y(Lm.INDEX_TIP).coerceIn(0.2f, 0.85f)
        side = 0
        calibState = CalibState.DONE
    }

    override fun update(tNanos: Long, present: Array<TrackedHand?>, key: MusicKey, sink: NoteSink) {
        var strum: TrackedHand? = null
        for (h in present) {
            if (h == null) continue
            if (isChordSide(h.x(Lm.WRIST))) {
                val y = h.y(Lm.MIDDLE_MCP)
                degree = (((y - chordTop) / (chordBottom - chordTop)) * 7f).toInt().coerceIn(0, 6)
            } else strum = h
        }
        val h = strum ?: return
        if (h.slot != strumSlot) { strumSlot = h.slot; side = 0; speedPeak = 0f }
        val y = h.y(Lm.INDEX_TIP)
        val speed = kotlin.math.abs(h.vy(Lm.INDEX_TIP)) / h.size
        speedPeak = maxOf(speedPeak * 0.6f, speed)
        val newSide = when { y < strumY - band -> -1; y > strumY + band -> 1; else -> side }
        if (side != 0 && newSide != side) {
            val down = newSide == 1
            strum(down, speedToVelocity(maxOf(speed, speedPeak), minSpeed, maxSpeed, 0.25f), key, sink)
            lastStrumT = tNanos
            speedPeak = 0f
        }
        side = newSide
    }

    private fun strum(down: Boolean, velocity: Float, key: MusicKey, sink: NoteSink) {
        release(sink)
        val notes = voicing(chordFor(degree, key))
        val order = if (down) notes else notes.reversed()
        held = notes
        lastDown = down
        val g = gen
        order.forEachIndexed { i, n ->
            // later strings are slightly softer, like a pick losing energy across the strings
            val v = (velocity * (1f - 0.04f * i)).coerceIn(0.05f, 1f)
            if (i == 0) sink.noteOn(n, v) else sink.schedule(i * staggerMs) { if (g == gen) sink.noteOn(n, v) }
        }
    }

    private fun release(sink: NoteSink) {
        gen++
        held.forEach { sink.noteOff(it) }
        held = emptyList()
    }

    override fun onHandLost(slot: Int, sink: NoteSink) {
        if (slot == strumSlot) { side = 0; strumSlot = -1; release(sink) }
    }

    override fun releaseAll(sink: NoteSink) { side = 0; strumSlot = -1; release(sink) }

    override fun overlay(tNanos: Long, key: MusicKey): AirOverlay = GuitarOverlay(
        chordSideLeft, strumY, (0..6).map { chordFor(it, key).name() }, degree, chordTop, chordBottom, lastDown,
        clamp01(1f - (tNanos - lastStrumT) / 2.5e8f),
    )
}
