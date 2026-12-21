package studio.nigun.camera

import kotlin.math.floor

/**
 * Keyboard drawn along a calibrated line. Each fingertip is a finger on a key:
 * it sounds when it moves down through its rest position fast enough, and is released when
 * it lifts again.
 *
 * "Depth" is how far a fingertip is pressed, in hand sizes (wrist to middle knuckle), relative
 * to where that same finger rested during calibration (larger = further down):
 *  - [Mode.TABLE]: tip height below the baseline line drawn between the leftmost and rightmost
 *    fingertips. Fingers rest on the table at depth 0 and tap back down to it.
 *  - [Mode.AIR]: tip height relative to the finger's own knuckle, so moving the whole hand does
 *    not play; only bending a finger does.
 */
class KeysInstrument : AirInstrument {
    enum class Mode { TABLE, AIR }

    @Volatile var mode = Mode.TABLE
    @Volatile var octaves = 2
        set(v) { field = v.coerceIn(1, 3) }
    /** One key per scale degree of the project key, so every key is in the scale. */
    @Volatile var scaleAware = false

    /** Calibration hold time: this long with a hand in view and not moving much. */
    var calibNanos = 1_500_000_000L
    /** Calibration gives up after this long (finishing with what it has if it saw enough). */
    var calibTimeoutNanos = 8_000_000_000L
    /** Mean fingertip movement per frame (image heights) above which the hand counts as moving / restarts the hold. */
    var calibMovingStep = 0.012f
    var calibRestartStep = 0.045f
    /** Depth thresholds in hand sizes (see class doc). Press must be reached after the finger was above release. */
    var tablePress = -0.10f
    var tableRelease = -0.30f
    var airPress = 0.25f
    var airRelease = 0.12f
    /** Downward speed (hand sizes per second) below which a press is ignored, and where velocity reaches 1. */
    var minSpeed = 1.2f
    var maxSpeed = 8f
    /**
     * Latency compensation: a finger already moving down fast enough is played when its depth, extrapolated
     * [lookaheadMs] ahead at its current speed, reaches the press depth, instead of waiting for the frame in which
     * it gets there. The camera, the hand model and the smoothing filter all add delay behind the real finger;
     * this wins back up to one frame of it. 0 = off. Only an armed finger above the speed gate is predicted,
     * so resting jitter and slow lowering still play nothing (GestureTest, AirPipelineTest).
     */
    @Volatile var lookaheadMs = 0f
        set(v) { field = v.coerceIn(0f, 60f) }
    /** How long a key glows after it is hit (visual feedback of the hit, separate from "held"). */
    var flashNanos = 300_000_000L

    // Calibrated keyboard line (normalised image coordinates).
    var x0 = 0.1f; private set
    var y0 = 0.7f; private set
    var x1 = 0.9f; private set
    var y1 = 0.7f; private set
    private var calibrated = false
    override var calibState = CalibState.NONE; private set
    private var calibStart = 0L
    private var calibNow = 0L
    private var calibAsked = 0L
    private var calibHands = 0
    private var calibTips = 0
    private var calibMoving = false
    private var calibFail: CalibFail? = null
    private var calibEverSawHand = false
    private var usedDefault = false
    private val lastTips = Array(2) { FloatArray(10) }
    private val lastTipsValid = BooleanArray(2)

    // Per hand slot, per finger rest position captured at calibration: offset from the line in image
    // heights (table) and tip-to-knuckle height in hand sizes (air).
    private val restTable = Array(2) { FloatArray(5) }
    private val restAir = Array(2) { FloatArray(5) { -0.75f } }
    // Calibration accumulators.
    private var accFrames = 0
    private var accLx = 0f; private var accLy = 0f; private var accRx = 0f; private var accRy = 0f
    private val accTableY = Array(2) { FloatArray(5) }
    private val accTableX = Array(2) { FloatArray(5) }
    private val accAir = Array(2) { FloatArray(5) }
    private val accN = Array(2) { IntArray(5) }

    private class Finger {
        var armed = false
        var down = false
        var note = -1
        var prevDepth = Float.NaN
        var peak = 0f
    }
    private val fingers = Array(2) { Array(5) { Finger() } }
    private val held = HashMap<Int, Int>()   // note -> count of fingers holding it
    private val lastHit = HashMap<Int, Long>()   // note -> time of its last note-on
    private var nowNanos = 0L

    override val calibProgress: Float
        get() = when (calibState) {
            CalibState.RUNNING -> if (accFrames == 0) 0f else clamp01((calibNow - calibStart).toFloat() / calibNanos)
            CalibState.DONE -> 1f
            else -> 0f
        }

    val isCalibrated get() = calibrated

    override val needsCalibration: Boolean get() = !calibrated

    override val calibInfo: CalibInfo?
        get() = when (calibState) {
            CalibState.NONE -> null
            else -> CalibInfo(calibHands, calibTips, calibMoving, calibNow - calibAsked, calibTimeoutNanos,
                if (calibState == CalibState.FAILED) calibFail else null, usedDefault && calibState == CalibState.DONE)
        }

    override fun calibrate(tNanos: Long, present: Array<TrackedHand?>, key: MusicKey) {
        calibState = CalibState.RUNNING
        calibAsked = tNanos
        calibFail = null; calibEverSawHand = false; calibHands = 0; calibTips = 0; calibMoving = false
        lastTipsValid.fill(false)
        restartHold(tNanos)
    }

    private fun restartHold(t: Long) {
        calibStart = t; calibNow = t
        accFrames = 0; accLx = 0f; accLy = 0f; accRx = 0f; accRy = 0f
        for (s in 0..1) { accTableY[s].fill(0f); accTableX[s].fill(0f); accAir[s].fill(0f); accN[s].fill(0) }
    }

    /**
     * Skips calibration: a keyboard line across the middle of the picture with every finger at its default
     * rest, so the person can always reach the playing state (and recalibrate later).
     */
    override fun useDefault() {
        x0 = 0.08f; y0 = 0.62f; x1 = 0.92f; y1 = 0.62f
        for (s in 0..1) { restTable[s].fill(0f); restAir[s].fill(-0.75f) }
        for (s in 0..1) for (f in 0..4) fingers[s][f].apply { armed = false; down = true; prevDepth = Float.NaN; peak = 0f; note = -1 }
        held.clear()
        calibrated = true
        usedDefault = true
        calibState = CalibState.DONE
    }

    override fun update(tNanos: Long, present: Array<TrackedHand?>, key: MusicKey, sink: NoteSink) {
        nowNanos = tNanos
        lastPresent = present
        if (calibState == CalibState.RUNNING) { accumulate(tNanos, present); return }
        if (!calibrated) return
        for (h in present) {
            if (h == null || h.frames < 1) continue
            val fs = fingers[h.slot]
            for (f in 0..4) {
                if (mode == Mode.AIR && f == 0) continue   // the thumb does not bend like a finger
                val fg = fs[f]
                val depth = depth(h, f)
                val press = if (mode == Mode.TABLE) tablePress else airPress
                val release = if (mode == Mode.TABLE) tableRelease else airRelease
                val speed = if (fg.prevDepth.isNaN() || h.dtSec <= 0f) 0f else (depth - fg.prevDepth) / h.dtSec
                fg.prevDepth = depth
                fg.peak = if (speed > 0f) maxOf(fg.peak, speed) else 0f
                if (fg.down) {
                    if (depth < release) {
                        fg.down = false; fg.armed = true
                        if (fg.note >= 0) { off(fg.note, sink); fg.note = -1 }
                    }
                } else if (depth < release) {
                    fg.armed = true
                } else if (depth >= press || (fg.armed && lookaheadMs > 0f && speed >= minSpeed &&
                        depth + speed * lookaheadMs / 1000f >= press)) {
                    fg.down = true
                    val s = maxOf(fg.peak, speed)
                    if (fg.armed && s >= minSpeed) {
                        val n = noteAt(projectU(h.x(Lm.TIPS[f]), h.y(Lm.TIPS[f])), key)
                        if (n >= 0) {
                            on(n, speedToVelocity(s, minSpeed, maxSpeed), sink)
                            fg.note = n
                            lastHit[n] = tNanos
                        }
                    }
                    fg.armed = false
                    fg.peak = 0f
                }
            }
        }
    }

    private fun on(n: Int, v: Float, sink: NoteSink) {
        val c = held[n] ?: 0
        if (c > 0) sink.noteOff(n)   // re-strike
        held[n] = c + 1
        sink.noteOn(n, v)
    }
    private fun off(n: Int, sink: NoteSink) {
        val c = (held[n] ?: return) - 1
        if (c <= 0) { held.remove(n); sink.noteOff(n) } else held[n] = c
    }

    /** Depth of finger [f] of hand [h], in hand sizes, relative to its calibrated rest. */
    fun depth(h: TrackedHand, f: Int): Float {
        val tip = Lm.TIPS[f]
        val hs = h.size
        return if (mode == Mode.TABLE) (h.y(tip) - lineY(h.x(tip)) - restTable[h.slot][f]) / hs
        else (h.y(tip) - h.y(Lm.KNUCKLES[f])) / hs - restAir[h.slot][f]
    }

    private fun lineY(x: Float): Float {
        val dx = x1 - x0
        return if (dx == 0f) y0 else y0 + (x - x0) / dx * (y1 - y0)
    }

    /** Position along the keyboard line, 0 at the left end and 1 at the right end. */
    fun projectU(x: Float, y: Float): Float {
        val dx = x1 - x0; val dy = y1 - y0
        val l2 = dx * dx + dy * dy
        return if (l2 <= 0f) 0f else ((x - x0) * dx + (y - y0) * dy) / l2
    }

    private fun accumulate(t: Long, present: Array<TrackedHand?>) {
        calibNow = t
        // What the camera sees now, and whether the hands are still enough.
        var hands = 0; var tips = 0; var move = 0f; var moveN = 0
        for (h in present) {
            if (h == null) continue
            hands++
            val last = lastTips[h.slot]
            for (f in 0..4) {
                val x = h.x(Lm.TIPS[f]); val y = h.y(Lm.TIPS[f])
                if (x in 0f..1f && y in 0f..1f) tips++
                if (lastTipsValid[h.slot]) { move += kotlin.math.hypot(x - last[f * 2], y - last[f * 2 + 1]); moveN++ }
                last[f * 2] = x; last[f * 2 + 1] = y
            }
            lastTipsValid[h.slot] = true
        }
        for (h in 0..1) if (present[h] == null) lastTipsValid[h] = false
        val step = if (moveN > 0) move / moveN else 0f
        calibHands = hands; calibTips = tips; calibMoving = step > calibMovingStep
        if (hands > 0) calibEverSawHand = true
        val timedOut = t - calibAsked >= calibTimeoutNanos
        if (!timedOut) {
            // The hold starts when a hand shows up, and starts over if the hands move a lot.
            if (hands == 0 && accFrames == 0) { calibStart = t; return }
            if (step > calibRestartStep) { restartHold(t); return }
        }
        var minX = Float.MAX_VALUE; var minY = 0f; var maxX = -Float.MAX_VALUE; var maxY = 0f
        var any = false
        for (h in present) {
            if (h == null) continue
            any = true
            for (f in 0..4) {
                val tip = Lm.TIPS[f]
                val x = h.x(tip); val y = h.y(tip)
                if (x < minX) { minX = x; minY = y }
                if (x > maxX) { maxX = x; maxY = y }
                accTableX[h.slot][f] += x; accTableY[h.slot][f] += y
                accAir[h.slot][f] += (y - h.y(Lm.KNUCKLES[f])) / h.size
                accN[h.slot][f]++
            }
        }
        if (any) { accFrames++; accLx += minX; accLy += minY; accRx += maxX; accRy += maxY }
        if (t - calibStart < calibNanos && !timedOut) return
        if (accFrames < 3) {
            if (!timedOut) return
            calibFail = if (calibEverSawHand) CalibFail.KEPT_MOVING else CalibFail.NO_HAND
            calibState = CalibState.FAILED
            return
        }
        var lx = accLx / accFrames; var ly = accLy / accFrames; var rx = accRx / accFrames; var ry = accRy / accFrames
        // A narrow keyboard is unplayable: widen to at least 60% of the frame, keeping the slope.
        val minSpan = 0.6f
        if (rx - lx < minSpan) {
            val cx = (lx + rx) / 2; val cy = (ly + ry) / 2
            val slope = if (rx - lx > 0.05f) (ry - ly) / (rx - lx) else 0f
            lx = cx - minSpan / 2; rx = cx + minSpan / 2
            val shift = when { lx < 0.02f -> 0.02f - lx; rx > 0.98f -> 0.98f - rx; else -> 0f }
            lx += shift; rx += shift
            ly = cy + (lx - cx) * slope; ry = cy + (rx - cx) * slope
        }
        x0 = lx; y0 = ly; x1 = rx; y1 = ry
        for (s in 0..1) for (f in 0..4) {
            val n = accN[s][f]
            if (n == 0) { restTable[s][f] = 0f; restAir[s][f] = -0.75f; continue }
            // rest offset from the line in image heights (fingertips form an arc, not a straight line)
            restTable[s][f] = (accTableY[s][f] / n - lineY(accTableX[s][f] / n)).coerceIn(-0.08f, 0.08f)
            restAir[s][f] = accAir[s][f] / n
        }
        for (s in 0..1) for (f in 0..4) fingers[s][f].apply { armed = false; down = true; prevDepth = Float.NaN; peak = 0f }
        calibrated = true
        usedDefault = false
        calibState = CalibState.DONE
    }

    /** Note under keyboard position [u] (0..1), or -1 outside the keyboard. */
    fun noteAt(u: Float, key: MusicKey): Int {
        if (u < 0f || u >= 1f) return -1
        val segs = layout(key)
        for (s in segs) if (u >= s.u0 && u < s.u1) return s.note
        return -1
    }

    private var cacheKey: Any? = null
    private var cache: List<KeySeg> = emptyList()

    /** Key segments along the line. Chromatic: piano layout, black keys sit on the white-key boundaries. */
    fun layout(key: MusicKey): List<KeySeg> {
        val k = Triple(octaves, scaleAware, key)
        if (k == cacheKey) return cache
        val out = ArrayList<KeySeg>()
        if (scaleAware) {
            val n = key.scale.intervals.size * octaves + 1
            val base = if (octaves == 1) 60 else 48
            for (i in 0 until n) out += KeySeg(i.toFloat() / n, (i + 1f) / n, key.scale.degreeToPitch(key.root, i, base), false, false)
        } else {
            val whites = 7 * octaves + 1
            val base = if (octaves == 1) 60 else 48
            val whiteSemis = intArrayOf(0, 2, 4, 5, 7, 9, 11)
            val blackAfter = booleanArrayOf(true, true, false, true, true, true, false)   // C# D# - F# G# A# -
            val bw = 0.3f   // half width of a black key, in white-key widths
            for (i in 0 until whites) {
                val note = base + 12 * (i / 7) + whiteSemis[i % 7]
                val leftBlack = i > 0 && blackAfter[(i - 1) % 7]
                val rightBlack = i < whites - 1 && blackAfter[i % 7]
                val a = i + if (leftBlack) bw else 0f
                val b = i + 1 - if (rightBlack) bw else 0f
                out += KeySeg(a / whites, b / whites, note, false, false)
                if (rightBlack) out += KeySeg((i + 1 - bw) / whites, (i + 1 + bw) / whites, note + 1, true, false)
            }
        }
        out.sortBy { it.u0 }
        cacheKey = k; cache = out
        return out
    }

    override fun onHandLost(slot: Int, sink: NoteSink) {
        for (fg in fingers[slot]) {
            if (fg.note >= 0) off(fg.note, sink)
            fg.note = -1; fg.down = false; fg.armed = false; fg.prevDepth = Float.NaN; fg.peak = 0f
        }
    }

    override fun releaseAll(sink: NoteSink) { onHandLost(0, sink); onHandLost(1, sink) }

    /** Fingers that are down right now and the note each holds (-1 = down outside the keyboard or not struck). */
    fun downFingers(present: Array<TrackedHand?>): List<FingerDown> {
        val out = ArrayList<FingerDown>()
        for (h in present) {
            if (h == null) continue
            for (f in 0..4) {
                val fg = fingers[h.slot][f]
                if (fg.down) out += FingerDown(h.slot, f, fg.note, h.x(Lm.TIPS[f]), h.y(Lm.TIPS[f]))
            }
        }
        return out
    }

    private var lastPresent: Array<TrackedHand?> = arrayOfNulls(2)

    override fun overlay(tNanos: Long, key: MusicKey): AirOverlay {
        val on = held.keys
        val t = maxOf(tNanos, nowNanos)
        val flashes = HashMap<Int, Float>()
        for ((n, at) in lastHit) {
            val age = t - at
            if (age in 0 until flashNanos) flashes[n] = 1f - age.toFloat() / flashNanos
        }
        val down = if (calibrated) downFingers(lastPresent) else emptyList()
        return KeysOverlay(calibrated, x0, y0, x1, y1, layout(key).map { if (it.note in on) it.copy(on = true) else it }, mode == Mode.AIR,
            down = down, flashes = flashes)
    }
}
