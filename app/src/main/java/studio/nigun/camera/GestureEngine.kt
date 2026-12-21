package studio.nigun.camera

import studio.nigun.model.ScaleType

/** Where gestures send sound. On the device this is the selected track's live input. */
interface NoteSink {
    fun noteOn(note: Int, velocity: Float)
    fun noteOff(note: Int)
    /** Pitch bend in semitones relative to the held note. */
    fun bend(semis: Float)
    /** 0..1 */
    fun expression(v: Float)
    /** -1..1 */
    fun mod(v: Float)
    /** Runs [action] after [delayMs] (used to stagger strummed strings). */
    fun schedule(delayMs: Long, action: () -> Unit)
}

/** Project key the instruments follow. */
data class MusicKey(val root: Int = 0, val scale: ScaleType = ScaleType.MAJOR)

enum class CalibState { NONE, RUNNING, DONE, FAILED }

/** Why a calibration gave up. */
enum class CalibFail { NO_HAND, KEPT_MOVING }

/**
 * Live calibration feedback: what the instrument sees right now, so the screen can say
 * "I see 1 hand, 5 fingertips: hold still" instead of a bare spinner.
 */
data class CalibInfo(
    val hands: Int,
    /** Fingertips inside the picture. */
    val tips: Int,
    val moving: Boolean,
    /** Time since calibration was asked for, and when it gives up. */
    val elapsedNanos: Long,
    val timeoutNanos: Long,
    val fail: CalibFail? = null,
    /** The keyboard is the default one across the middle, not a calibrated one. */
    val usedDefault: Boolean = false,
)

/** One gesture instrument. All calls happen on the tracking thread, under the engine's lock. */
interface AirInstrument {
    /** Called once per frame. [present] holds the hands seen in this frame (null = not seen now). */
    fun update(tNanos: Long, present: Array<TrackedHand?>, key: MusicKey, sink: NoteSink)
    /** A hand has been missing for longer than the timeout: release whatever it holds. */
    fun onHandLost(slot: Int, sink: NoteSink)
    fun releaseAll(sink: NoteSink)
    /** Starts calibration from the current hands. */
    fun calibrate(tNanos: Long, present: Array<TrackedHand?>, key: MusicKey)
    val calibState: CalibState
    /** 0..1 while calibration runs. */
    val calibProgress: Float get() = if (calibState == CalibState.DONE) 1f else 0f
    /** Live calibration feedback, null for instruments without it. */
    val calibInfo: CalibInfo? get() = null
    /** True when nothing plays before calibration (keys); the others work from their defaults. */
    val needsCalibration: Boolean get() = false
    /** Skips calibration: a default layout that always works, so playing is always reachable. */
    fun useDefault() {}
    fun overlay(tNanos: Long, key: MusicKey): AirOverlay
}

/** Immutable drawing data for the camera overlay. Coordinates are normalised image coordinates. */
sealed interface AirOverlay

data class KeySeg(val u0: Float, val u1: Float, val note: Int, val black: Boolean, val on: Boolean)
/**
 * A finger the keys instrument counts as down (pressed through its rest), with the note it struck, or -1 when it
 * is down without playing (resting on the table after calibration, or pressed too slowly). [x], [y]: its tip.
 */
data class FingerDown(val slot: Int, val finger: Int, val note: Int, val x: Float, val y: Float)

data class KeysOverlay(
    val calibrated: Boolean, val x0: Float, val y0: Float, val x1: Float, val y1: Float,
    val keys: List<KeySeg>, val air: Boolean,
    /** Fingers down right now (diagnostics: which fingers the instrument thinks are pressed). */
    val down: List<FingerDown> = emptyList(),
    /** Notes struck in the last moment, 1 just hit fading to 0 (the hit flash, separate from "held"). */
    val flashes: Map<Int, Float> = emptyMap(),
) : AirOverlay

data class PadView(val x0: Float, val y0: Float, val x1: Float, val y1: Float, val note: Int, val kind: Int, val flash: Float)
data class PadsOverlay(val pads: List<PadView>) : AirOverlay

data class GuitarOverlay(
    val chordSideLeft: Boolean, val strumY: Float, val chordNames: List<String>, val current: Int,
    val chordTop: Float, val chordBottom: Float, val lastDown: Boolean?, val flash: Float,
) : AirOverlay

data class ThereminOverlay(
    val top: Float, val bottom: Float, val guides: List<Pair<Float, Int>>, val pitchY: Float?, val pitch: Float?,
    val expression: Float, val mod: Float, val root: Int,
) : AirOverlay

/** Per-hand state for the status panel and the skeleton drawing. */
class HandView(val slot: Int, val xy: FloatArray, val score: Float, val lost: Boolean)

/** Everything the UI needs from one processed frame. */
class AirSnapshot(
    val hands: List<HandView>,
    val overlay: AirOverlay?,
    val calib: CalibState,
    val calibProgress: Float,
    val aspect: Float,
    val calibInfo: CalibInfo? = null,
    /** False until the instrument can play (keys before calibration or "use default"). */
    val ready: Boolean = true,
)

/**
 * Turns camera frames into notes: confidence gate, slot assignment, 1€ smoothing, hand-loss
 * detection, then the active instrument. Thread-safe: frames arrive on the tracking thread,
 * settings and commands on the UI thread.
 */
class GestureEngine(private val sink: NoteSink) {
    /** Hands below this detector score are ignored. */
    @Volatile var minConfidence = 0.6f
    /** A hand unseen for longer than this is "lost" and releases its notes. */
    @Volatile var lostTimeoutNanos = 150_000_000L
    @Volatile var key = MusicKey()

    val hands = Array(2) { TrackedHand(it) }
    private val filters = Array(2) { Array(Lm.COUNT * 2) { OneEuroFilter(1.5, 8.0, 1.0) } }
    private var calibrationRequested = false
    private val present = arrayOfNulls<TrackedHand>(2)
    private var lastT = 0L

    var instrument: AirInstrument = KeysInstrument()
        private set

    /** 1€ parameters: minCutoff (Hz) and beta. */
    @Synchronized fun setSmoothing(minCutoff: Double, beta: Double) {
        filters.forEach { s -> s.forEach { it.minCutoff = minCutoff; it.beta = beta } }
    }

    @Synchronized fun setInstrument(i: AirInstrument) {
        if (i === instrument) return
        instrument.releaseAll(sink)
        instrument = i
    }

    @Synchronized fun requestCalibration() { calibrationRequested = true }

    /** Skips calibration with the instrument's default layout; returns the updated snapshot. */
    @Synchronized fun useDefaultLayout(aspect: Float): AirSnapshot {
        calibrationRequested = false
        instrument.releaseAll(sink)
        instrument.useDefault()
        return snapshot(lastT, aspect)
    }

    /** Current state without a new frame (after a setting changed while no frames arrive). */
    @Synchronized fun snapshotNow(aspect: Float): AirSnapshot = snapshot(lastT, aspect)

    @Synchronized fun releaseAll() = instrument.releaseAll(sink)

    /** Forgets both hands (they are re-acquired on the next frames) and releases all notes. */
    @Synchronized fun resetTracking() {
        instrument.releaseAll(sink)
        hands.forEach { it.active = false; it.lost = true; it.frames = 0 }
    }

    @Synchronized fun process(frame: HandFrame): AirSnapshot {
        val t = frame.tNanos
        lastT = t
        present.fill(null)
        val cands = frame.hands.filter { it.score >= minConfidence }.sortedByDescending { it.score }.take(2)
        assign(cands, frame.aspect).forEachIndexed { ci, slot ->
            if (slot >= 0) { update(hands[slot], cands[ci], t, frame.aspect); present[slot] = hands[slot] }
        }
        expireHands(t)
        if (calibrationRequested) { calibrationRequested = false; instrument.calibrate(t, present, key) }
        instrument.update(t, present, key, sink)
        return snapshot(t, frame.aspect)
    }

    private fun expireHands(t: Long): Boolean {
        var changed = false
        for (h in hands) {
            if (present[h.slot] == null && h.active && t - h.lastSeenNanos > lostTimeoutNanos) {
                h.active = false; h.lost = true; h.frames = 0
                instrument.onHandLost(h.slot, sink)
                changed = true
            }
        }
        return changed
    }

    /**
     * Watchdog for when frames stop arriving (camera paused or stalled): hands unseen for longer than
     * the timeout at time [tNanos] (same clock as the frames) are released. Returns a new snapshot if
     * anything changed.
     */
    @Synchronized fun expire(tNanos: Long, aspect: Float): AirSnapshot? {
        present.fill(null)
        return if (expireHands(tNanos)) snapshot(tNanos, aspect) else null
    }

    private fun snapshot(t: Long, aspect: Float) = AirSnapshot(
        hands = hands.map { HandView(it.slot, it.xy.copyOf(), it.score, it.lost) },
        overlay = instrument.overlay(t, key),
        calib = instrument.calibState,
        calibProgress = instrument.calibProgress,
        aspect = aspect,
        calibInfo = instrument.calibInfo,
        ready = !instrument.needsCalibration || instrument.calibState == CalibState.DONE,
    )

    /** Slot for each candidate: keeps hands in the slot whose last wrist position is nearest. */
    private fun assign(c: List<HandObs>, aspect: Float): IntArray {
        val out = IntArray(c.size) { -1 }
        if (c.isEmpty()) return out
        fun d(o: HandObs, h: TrackedHand): Float {
            val dx = (o.xy[0] - h.x(0)) * aspect; val dy = o.xy[1] - h.y(0)
            return dx * dx + dy * dy
        }
        val active = hands.filter { it.active }
        when {
            c.size == 2 && active.size == 2 -> {
                val straight = d(c[0], hands[0]) + d(c[1], hands[1])
                val crossed = d(c[0], hands[1]) + d(c[1], hands[0])
                if (straight <= crossed) { out[0] = 0; out[1] = 1 } else { out[0] = 1; out[1] = 0 }
            }
            c.size == 1 && active.size == 2 -> out[0] = if (d(c[0], hands[0]) <= d(c[0], hands[1])) 0 else 1
            active.size == 1 -> {
                val a = active[0].slot
                val nearest = c.indices.minBy { d(c[it], active[0]) }
                out[nearest] = a
                c.indices.filter { it != nearest }.forEach { out[it] = 1 - a }
            }
            else -> c.indices.forEach { out[it] = it }
        }
        return out
    }

    private fun update(h: TrackedHand, o: HandObs, t: Long, aspect: Float) {
        val fresh = !h.active
        if (fresh) {
            filters[h.slot].forEach { it.reset() }
            h.frames = 0
        }
        System.arraycopy(h.xy, 0, h.prev, 0, h.xy.size)
        val f = filters[h.slot]
        for (i in 0 until Lm.COUNT * 2) h.xy[i] = f[i].filter(o.xy[i].toDouble(), t).toFloat()
        h.dtSec = if (fresh) 0f else ((t - h.lastSeenNanos) / 1e9).toFloat()
        h.aspect = aspect
        h.score = o.score
        h.lastSeenNanos = t
        h.active = true
        h.lost = false
        h.frames++
        h.size = if (fresh) h.rawSize() else h.size * 0.85f + h.rawSize() * 0.15f
    }
}

internal fun clamp01(v: Float) = v.coerceIn(0f, 1f)

/** Maps a speed to a velocity: [floor] at or below [minSpeed], rising linearly to 1 at [maxSpeed]. */
internal fun speedToVelocity(speed: Float, minSpeed: Float, maxSpeed: Float, floor: Float = 0.15f): Float =
    floor + (1f - floor) * clamp01((speed - minSpeed) / (maxSpeed - minSpeed))
