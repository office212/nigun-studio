package studio.nigun.ui.instruments

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.input.pointer.changedToDownIgnoreConsumed
import androidx.compose.ui.input.pointer.changedToUpIgnoreConsumed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import studio.nigun.StudioViewModel
import studio.nigun.audio.TrackParam
import studio.nigun.model.Project
import studio.nigun.model.ScaleType
import studio.nigun.model.Track
import studio.nigun.ui.components.Haptics

/**
 * Everything an instrument view sends to the engine goes through here. The default forwards to the
 * view model's live API; tests wrap it to see which notes a gesture produced while still sounding
 * through the real engine.
 */
open class LiveSink(val vm: StudioViewModel) {
    open fun noteOn(note: Int, velocity: Float) = vm.noteOn(note, velocity)
    open fun noteOff(note: Int) = vm.noteOff(note)
    open fun bend(semis: Float) = vm.liveBend(semis)
    open fun expression(v: Float) = vm.liveExpression(v)
    open fun mod(v: Float) = vm.liveMod(v)
    open fun sustain(on: Boolean) = vm.liveSustain(on)
    open fun trill(semis: Float) = vm.liveTrill(semis)
    open fun vibrato(depth: Float) = vm.liveVibrato(depth)
    open fun slide(seconds: Float) = vm.liveSlide(seconds)
    open fun allOff() = vm.audio.allNotesOff()
    open fun setParam(trackId: String, p: TrackParam, v: Float) = vm.setParam(trackId, p, v)
    open fun beginGesture() = vm.beginGesture()
    open fun endGesture() = vm.endGesture()
}

/**
 * One touch: position in the view, pressure (S Pen pressure when [stylus]), event time, and the
 * finger's contact size at touch-down normalised to this phone (0 light tap .. 1 firm, fast strike),
 * or -1 when unknown.
 */
class Tp(val id: Long, val pos: Offset, val pressure: Float, val stylus: Boolean, val time: Long, val contact: Float = -1f) {
    val x get() = pos.x
    val y get() = pos.y
}

/**
 * Raw multi-touch for instruments: every finger (and the S Pen) reports down / move / up
 * independently. The handlers are read through a holder so the gesture loop never restarts.
 */
fun Modifier.multiTouch(
    key: Any? = Unit,
    onDown: (Tp) -> Unit,
    onMove: (Tp, Offset) -> Unit = { _, _ -> },
    onUp: (Tp) -> Unit,
): Modifier = composed {
    // the gesture loop keeps running across recompositions (a held note must not be released
    // because the screen redrew); it always calls the latest handlers
    val down by rememberUpdatedState(onDown)
    val move by rememberUpdatedState(onMove)
    val up by rememberUpdatedState(onUp)
    pointerInput(key) {
        val active = HashMap<Long, Tp>()
        try {
            awaitPointerEventScope {
                while (true) {
                    val ev = awaitPointerEvent()
                    for (c in ev.changes) {
                        val isDown = c.changedToDownIgnoreConsumed()
                        val t = Tp(c.id.value, c.position, c.pressure.coerceIn(0f, 1f), c.type == PointerType.Stylus, c.uptimeMillis,
                            if (isDown) TouchSize.at(c.uptimeMillis) else -1f)
                        when {
                            c.changedToDownIgnoreConsumed() -> { active[t.id] = t; down(t) }
                            c.changedToUpIgnoreConsumed() -> { active.remove(t.id); up(t) }
                            c.pressed && c.positionChanged() -> { active[t.id] = t; move(t, c.previousPosition) }
                        }
                        c.consume()
                    }
                }
            }
        } finally {
            active.values.toList().forEach { up(it) }
            active.clear()
        }
    }
}

/**
 * Strike velocity. Fingers: how much finger lands on the glass at touch-down (a fast, firm strike
 * flattens the fingertip, a light one touches with its tip) together with where on the key or skin
 * you strike (the instrument's position curve). Android's touch "pressure" is not used for fingers
 * (most panels report a constant or noise). S Pen: the pen's pressure is the velocity.
 *
 * Round 5: the contact size leads (72 %) and the position adds (28 %), through the player's touch
 * curve ([TouchCurve], Settings). Simulated touches (median of light taps / firm strikes, random
 * place on the key): v0.1.16 gave 0.51 / 0.81, which the engine played 3-6 dB apart (a toy); now
 * 0.28 / 0.79 (normal curve), 17.0 dB apart on the grand piano (docs/SOUND_RANKING.md, section 4).
 */
fun strikeVelocity(position: Float, t: Tp, curve: Int = TouchCurve.mode): Float {
    val pos = position.coerceIn(0f, 1f)
    val raw = if (t.stylus) t.pressure * (0.75f + 0.25f * pos)
    else if (t.contact >= 0f) 0.72f * t.contact.coerceIn(0f, 1f) + 0.28f * pos
    else pos
    return TouchCurve.velocity(raw, curve)
}

/** The player's touch curve: how firmly a strike must land for full velocity (Settings, "Touch"). */
object TouchCurve {
    const val SOFT = 0
    const val NORMAL = 1
    const val HARD = 2
    /** set from Prefs at start-up and by Settings */
    @Volatile var mode: Int = NORMAL
    /** exponent on the raw strike strength: soft = light touches already play out, hard = they stay quiet */
    fun gamma(curve: Int): Float = when (curve) { SOFT -> 0.9f; HARD -> 1.8f; else -> 1.3f }
    /** raw strike strength 0..1 -> note velocity; the lightest touch still sounds (0.08) */
    fun velocity(raw: Float, curve: Int = mode): Float =
        (0.08f + 0.92f * Math.pow(raw.coerceIn(0f, 1f).toDouble(), gamma(curve).toDouble()).toFloat()).coerceIn(0.08f, 1f)
}

/**
 * Normalises the finger contact size per phone: it learns the smallest and largest touch it has
 * seen (with slow forgetting), so 0 = this player's lightest tap and 1 = their hardest strike.
 */
object TouchSize {
    // the Activity records every finger that goes down (MainActivity.dispatchTouchEvent); the
    // instrument looks its size up by the event's time
    private val times = LongArray(8); private val sizes = FloatArray(8); private val nanos = LongArray(8); private var n = 0
    @Synchronized fun record(me: android.view.MotionEvent) {
        val a = me.actionMasked
        if (a != android.view.MotionEvent.ACTION_DOWN && a != android.view.MotionEvent.ACTION_POINTER_DOWN) return
        val finger = me.getToolType(me.actionIndex) == android.view.MotionEvent.TOOL_TYPE_FINGER
        val v = if (finger) normalise(me.getTouchMajor(me.actionIndex), me.getSize(me.actionIndex)) else -1f
        // the panel's own timestamp at nanosecond resolution (Android 14+), for the touch-to-engine measurement
        val ns = if (android.os.Build.VERSION.SDK_INT >= 34) me.eventTimeNanos else me.eventTime * 1_000_000L
        times[n % 8] = me.eventTime; sizes[n % 8] = v; nanos[n % 8] = ns; n++
    }
    /** normalised contact size of the finger that went down at [uptime], or -1 */
    @Synchronized fun at(uptime: Long): Float = newest(uptime)?.let { sizes[it] } ?: -1f
    /** the newest record of a touch-down at [uptime] (two fingers landing in the same millisecond: the later one) */
    private fun newest(uptime: Long): Int? {
        for (k in 1..minOf(n, 8)) { val i = (n - k) % 8; if (kotlin.math.abs(times[i] - uptime) <= 1) return i }
        return null
    }
    /** the touch-down at [uptime] in nanoseconds (uptime base), or -1 when the Activity did not see it */
    @Synchronized fun downNanos(uptime: Long): Long = newest(uptime)?.let { nanos[it] } ?: -1L
    private var lo = Float.NaN
    private var hi = Float.NaN
    @Synchronized fun normalise(touchMajor: Float, size: Float): Float {
        val x = if (touchMajor > 0f) touchMajor else size
        if (x <= 0f || x.isNaN()) return -1f
        if (lo.isNaN()) { lo = x * 0.8f; hi = x * 1.25f }
        lo = if (x < lo) x else lo + (x - lo) * 0.002f      // drift back slowly so one odd touch doesn't stick
        hi = if (x > hi) x else hi - (hi - x) * 0.002f
        val span = (hi - lo).coerceAtLeast(1e-3f)
        return ((x - lo) / span).coerceIn(0f, 1f)
    }
}

/** A short animated mark: a skin ripple, a vibrating string, a cymbal shimmer. */
class Hit(val key: Int, val pos: Offset, val strength: Float, val life: Long) { var t0 = -1L }

/** Effects run on the frame clock only while something is animating, so idle screens cost nothing. */
class Fx {
    val hits = mutableStateListOf<Hit>()
    var now by mutableLongStateOf(0L)
    fun hit(key: Int, pos: Offset = Offset.Zero, strength: Float = 1f, life: Long = 650, replace: Boolean = false) {
        if (replace) hits.removeAll { it.key == key }
        if (hits.size > 24) hits.removeAt(0)
        hits += Hit(key, pos, strength, life)
    }
    /** 0..1 progress of a hit, or null when it has not started yet. */
    fun age(h: Hit): Float = if (h.t0 < 0) 0f else ((now - h.t0).toFloat() / h.life).coerceIn(0f, 1f)
    fun latest(key: Int): Hit? = hits.lastOrNull { it.key == key }
}

@Composable
fun FxDriver(fx: Fx) {
    val running = fx.hits.isNotEmpty()
    LaunchedEffect(running) {
        while (fx.hits.isNotEmpty()) {
            withFrameMillis { t ->
                fx.now = t
                fx.hits.forEach { if (it.t0 < 0) it.t0 = t }
                fx.hits.removeAll { t - it.t0 > it.life }
            }
        }
    }
}

/**
 * Live state shared by the instrument views: the project (scale, tuning), the track, which notes
 * sound, the last note (for the trill), octave, and the effects clock.
 */
class Player(val vm: StudioViewModel, val sink: LiveSink, val haptics: Haptics?) {
    var project: Project by mutableStateOf(vm.project.value!!)
    var track: Track? by mutableStateOf(null)
    var octave by mutableIntStateOf(4)
    /** note -> how many touches hold it */
    val sounding = mutableStateMapOf<Int, Int>()
    var lastNote by mutableIntStateOf(60)
    var trillHeld = false
    var trillNow by mutableStateOf(0f)
    var sustainOn by mutableStateOf(false)
    var slideOn by mutableStateOf(false)
    val fx = Fx()

    fun on(note: Int, velocity: Float, tap: Boolean = true) {
        val v = velocity.coerceIn(0.05f, 1f)
        sink.noteOn(note, v)
        sounding[note] = (sounding[note] ?: 0) + 1
        lastNote = note
        if (trillHeld) { trillNow = trillInterval(note); sink.trill(trillNow) }
        if (tap) haptics?.tap(v)
    }

    fun off(note: Int) {
        sink.noteOff(note)
        val c = (sounding[note] ?: 0) - 1
        if (c <= 0) sounding.remove(note) else sounding[note] = c
    }

    fun isSounding(note: Int) = (sounding[note] ?: 0) > 0

    fun releaseAll() {
        sounding.keys.toList().forEach { sink.noteOff(it) }
        sounding.clear()
    }

    val scale: ScaleType get() = project.scale
    val root: Int get() = project.keyRoot
    fun tuning(): FloatArray = project.tuning()
    /** Pitch in (fractional) semitones that the engine plays for MIDI note [n] under the project tuning. */
    fun tuned(n: Int): Float = n + tuning()[Math.floorMod(n, 12)] / 100f
    fun inScale(n: Int) = scale == ScaleType.CHROMATIC || scale.contains(root, n)
    fun tunedName(n: Int) = studio.nigun.model.tunedNoteName(n, tuning())

    /** Interval from [n] to the next note of the scale or maqam, in tuned semitones (Rast E½♭ -> F = 1.5). */
    fun trillInterval(n: Int): Float {
        val next = if (scale == ScaleType.CHROMATIC) n + 1 else (n + 1..n + 12).first { scale.contains(root, it) }
        return tuned(next) - tuned(n)
    }

    /**
     * For fretless instruments: the MIDI note whose tuned pitch is nearest to [pitch] and the bend
     * that reaches [pitch] exactly from it (the engine tunes notes per pitch class).
     */
    fun nearestTuned(pitch: Float): Pair<Int, Float> {
        val base = Math.round(pitch)
        var best = base; var bestD = Float.MAX_VALUE
        for (n in base - 1..base + 1) { val d = kotlin.math.abs(tuned(n) - pitch); if (d < bestD) { bestD = d; best = n } }
        return best to (pitch - tuned(best))
    }

    /** Scale degree pitches (MIDI notes) from [from] to [to] inclusive. */
    fun scaleNotes(from: Int, to: Int): List<Int> = (from..to).filter { inScale(it) }

    fun param(p: TrackParam): Float = track?.param(p) ?: p.def
    fun setParam(p: TrackParam, v: Float) { track?.let { sink.setParam(it.id, p, p.clamp(v)) } }
}
