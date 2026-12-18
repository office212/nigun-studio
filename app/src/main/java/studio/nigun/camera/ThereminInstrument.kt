package studio.nigun.camera

import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.roundToInt

/**
 * A continuous instrument. The pitch hand (the right-hand one in the picture, or the only hand)
 * sets pitch by height; volume comes from the distance between the two hands or, in
 * [VolumeSource.HAND_SIZE] mode, from how close the pitch hand is to the camera; how open the
 * pitch hand is sets the timbre (modulation). One note is held and bent continuously.
 */
class ThereminInstrument : AirInstrument {
    enum class VolumeSource { HANDS_DISTANCE, HAND_SIZE }

    @Volatile var rangeOctaves = 2
        set(v) { field = v.coerceIn(1, 3) }
    /** Snap pitch to the project scale (steps instead of a glide). */
    @Volatile var snap = false
    @Volatile var volumeSource = VolumeSource.HANDS_DISTANCE
    /** Pitch at the bottom of the pitch area (fractional MIDI note). Calibration moves it. */
    @Volatile var lowNote = 48f

    val top = 0.08f
    val bottom = 0.92f

    override var calibState = CalibState.NONE; private set

    private var held = -1
    private var pitchSlot = -1
    private var lastBend = Float.NaN
    private var lastExpr = Float.NaN
    private var lastMod = Float.NaN
    private var curPitch: Float? = null
    private var curY: Float? = null
    var expression = 1f; private set
    var mod = 0f; private set

    /** Fractional MIDI pitch for a normalised height [y] (top = high). */
    fun pitchAt(y: Float, key: MusicKey): Float {
        val n = 1f - clamp01((y - top) / (bottom - top))
        val p = lowNote + n * rangeOctaves * 12f
        return if (snap) key.scale.snap(key.root, p.roundToInt()).toFloat() else p
    }

    fun volumeFromDistance(d: Float) = clamp01((d - 0.12f) / 0.7f)
    fun volumeFromSize(size: Float) = clamp01((size - 0.06f) / 0.18f)
    /** Openness 1 (fist) .. 1.9 (open hand) to modulation -1..1. */
    fun modFromOpenness(o: Float) = clamp01((o - 1.0f) / 0.9f) * 2f - 1f

    override fun calibrate(tNanos: Long, present: Array<TrackedHand?>, key: MusicKey) {
        val h = pitchHand(present)
        if (h == null) { calibState = CalibState.FAILED; return }
        // the current height becomes the project root in octave 4
        val n = 1f - clamp01((h.y(Lm.MIDDLE_MCP) - top) / (bottom - top))
        lowNote = 60f + key.root - n * rangeOctaves * 12f
        calibState = CalibState.DONE
    }

    private fun pitchHand(present: Array<TrackedHand?>): TrackedHand? {
        val hs = present.filterNotNull()
        return hs.maxByOrNull { it.x(Lm.WRIST) }
    }

    override fun update(tNanos: Long, present: Array<TrackedHand?>, key: MusicKey, sink: NoteSink) {
        val hs = present.filterNotNull()
        val ph = pitchHand(present) ?: return
        val other = hs.firstOrNull { it !== ph }
        val y = ph.y(Lm.MIDDLE_MCP)
        val pitch = pitchAt(y, key)
        curPitch = pitch; curY = y
        val expr = if (volumeSource == VolumeSource.HANDS_DISTANCE && other != null)
            volumeFromDistance(hypot((ph.x(Lm.WRIST) - other.x(Lm.WRIST)) * ph.aspect, ph.y(Lm.WRIST) - other.y(Lm.WRIST)))
        else volumeFromSize(ph.size)
        val m = modFromOpenness(ph.openness())
        expression = expr; mod = m
        if (lastExpr.isNaN() || abs(expr - lastExpr) > 0.004f) { sink.expression(expr); lastExpr = expr }
        if (lastMod.isNaN() || abs(m - lastMod) > 0.01f) { sink.mod(m); lastMod = m }
        if (held < 0) {
            held = pitch.roundToInt()
            pitchSlot = ph.slot
            sink.bend(pitch - held); lastBend = pitch - held
            sink.noteOn(held, 0.85f)
            return
        }
        pitchSlot = ph.slot
        val b = pitch - held
        if (lastBend.isNaN() || abs(b - lastBend) > 0.005f) { sink.bend(b); lastBend = b }
    }

    private fun stop(sink: NoteSink) {
        if (held >= 0) sink.noteOff(held)
        held = -1; pitchSlot = -1
        sink.bend(0f); sink.expression(1f); sink.mod(0f)
        lastBend = Float.NaN; lastExpr = Float.NaN; lastMod = Float.NaN
        curPitch = null; curY = null
    }

    override fun onHandLost(slot: Int, sink: NoteSink) { if (slot == pitchSlot) stop(sink) }
    override fun releaseAll(sink: NoteSink) = stop(sink)

    override fun overlay(tNanos: Long, key: MusicKey): AirOverlay {
        val guides = ArrayList<Pair<Float, Int>>()
        val lo = kotlin.math.ceil(lowNote).toInt()
        val hi = (lowNote + rangeOctaves * 12).toInt()
        for (p in lo..hi) if (key.scale.contains(key.root, p)) {
            val n = (p - lowNote) / (rangeOctaves * 12f)
            guides += (bottom - n * (bottom - top)) to p
        }
        return ThereminOverlay(top, bottom, guides, curY, curPitch, expression, mod, key.root)
    }
}
