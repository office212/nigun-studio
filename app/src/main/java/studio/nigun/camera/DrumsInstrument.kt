package studio.nigun.camera

/**
 * Pads drawn on the video. A hit is a fast downward motion of the index fingertip whose speed
 * peaks and then collapses (the stick "bounces") while the fingertip is inside a pad. The peak
 * speed sets the velocity.
 */
class DrumsInstrument : AirInstrument {
    companion object {
        /** Kick, snare, closed hat, open hat, crash, low tom (General MIDI). */
        val NOTES = intArrayOf(36, 38, 42, 46, 49, 45)
    }

    @Volatile var padCount = 4
        set(v) { field = v.coerceIn(4, 6) }
    /** Top edge of the pad area (normalised height); calibration moves it just below the resting hands. */
    @Volatile var regionTop = 0.5f
    var regionBottom = 0.96f

    /** Peak downward speed (hand sizes per second) needed for a hit, and the speed giving full velocity. */
    var minHit = 3f
    var maxHit = 14f
    /** A hit fires once the speed has fallen below this fraction of the peak. */
    var reversal = 0.35f
    var refractoryNanos = 90_000_000L
    var noteLengthMs = 150L

    override var calibState = CalibState.NONE; private set

    private val peak = FloatArray(2)
    private val lastHit = LongArray(2) { Long.MIN_VALUE / 2 }
    private val padFlash = LongArray(6) { Long.MIN_VALUE / 2 }
    @Volatile private var gen = 0

    /** Pad rectangles (x0, y0, x1, y1) in normalised coordinates. */
    fun pads(): List<FloatArray> {
        val n = padCount
        val rows = if (n > 4) 2 else 1
        val top = regionTop; val bottom = regionBottom
        val out = ArrayList<FloatArray>(n)
        val gap = 0.012f
        if (rows == 1) {
            for (i in 0 until n) out += floatArrayOf(i.toFloat() / n + gap, top, (i + 1f) / n - gap, bottom)
        } else {
            // Upper row: hats, crash (and tom); lower row: kick and snare, which get the larger pads.
            val upper = n - 2
            val mid = top + (bottom - top) * 0.45f
            out += floatArrayOf(0f + gap, mid + gap, 0.5f - gap, bottom)
            out += floatArrayOf(0.5f + gap, mid + gap, 1f - gap, bottom)
            for (i in 0 until upper) out += floatArrayOf(i.toFloat() / upper + gap, top, (i + 1f) / upper - gap, mid - gap)
        }
        return out
    }

    fun padAt(x: Float, y: Float): Int = pads().indexOfFirst { x >= it[0] && x < it[2] && y >= it[1] && y < it[3] }

    override fun calibrate(tNanos: Long, present: Array<TrackedHand?>, key: MusicKey) {
        val ys = present.filterNotNull().map { it.y(Lm.INDEX_TIP) }
        if (ys.isEmpty()) { calibState = CalibState.FAILED; return }
        regionTop = (ys.max() + 0.06f).coerceIn(0.15f, 0.7f)
        calibState = CalibState.DONE
    }

    override fun update(tNanos: Long, present: Array<TrackedHand?>, key: MusicKey, sink: NoteSink) {
        for (h in present) {
            if (h == null || h.frames < 2) continue
            val s = h.slot
            val speed = h.vy(Lm.INDEX_TIP) / h.size
            if (speed > 0f && speed > peak[s] * reversal) { peak[s] = maxOf(peak[s], speed); continue }
            // speed collapsed (or reversed) after a downward stroke
            val p = peak[s]
            peak[s] = 0f
            if (p < minHit || tNanos - lastHit[s] < refractoryNanos) continue
            val pad = padAt(h.x(Lm.INDEX_TIP), h.y(Lm.INDEX_TIP))
            if (pad < 0) continue
            lastHit[s] = tNanos
            padFlash[pad] = tNanos
            val note = NOTES[pad]
            sink.noteOn(note, speedToVelocity(p, minHit, maxHit, 0.2f))
            val g = gen
            sink.schedule(noteLengthMs) { if (g == gen) sink.noteOff(note) }
        }
    }

    override fun onHandLost(slot: Int, sink: NoteSink) { peak[slot] = 0f }

    override fun releaseAll(sink: NoteSink) {
        gen++
        peak.fill(0f)
        for (i in 0 until padCount) sink.noteOff(NOTES[i])
    }

    override fun overlay(tNanos: Long, key: MusicKey): AirOverlay = PadsOverlay(pads().mapIndexed { i, r ->
        val age = (tNanos - padFlash[i]) / 1e9f
        PadView(r[0], r[1], r[2], r[3], NOTES[i], i, clamp01(1f - age / 0.25f))
    })
}
