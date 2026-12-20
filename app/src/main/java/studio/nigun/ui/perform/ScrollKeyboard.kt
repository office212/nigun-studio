package studio.nigun.ui.perform

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.abs
import kotlin.math.floor
import studio.nigun.ui.instruments.KeyGeo
import studio.nigun.ui.instruments.KeyStyle
import studio.nigun.ui.instruments.Player
import studio.nigun.ui.instruments.Tp
import studio.nigun.ui.instruments.drawKeys
import studio.nigun.ui.instruments.isBlack
import studio.nigun.ui.instruments.multiTouch
import studio.nigun.ui.instruments.strikeVelocity
import studio.nigun.model.QuarterTones
import studio.nigun.ui.instruments.label
import studio.nigun.ui.theme.C

/** The 88 keys of a piano, A0 (21) .. C8 (108), as white-key indices. */
object Piano88 {
    const val LOW = 21
    const val HIGH = 108
    val whites: IntArray = (LOW..HIGH).filter { !isBlack(it) }.toIntArray()
    val whiteCount get() = whites.size
    /** index of the white key at or just below [note] */
    fun whiteIndex(note: Int): Int {
        var i = whites.indexOfFirst { it >= note }
        if (i < 0) return whites.size - 1
        if (whites[i] > note) i -= 1
        return i.coerceAtLeast(0)
    }
}

/**
 * Which part of the 88 keys a keyboard shows. [first] is a fractional white-key index (smooth
 * scrolling); [visible] is how many white keys fit (set from the width).
 */
class KeyWindow(firstNote: Int = 48) {
    var first by mutableFloatStateOf(Piano88.whiteIndex(firstNote).toFloat())
    var visible by mutableFloatStateOf(22f)
    /** Round 6: the keyboard follows the hand (an edge key played moves the window once the fingers lift). */
    var follow by mutableStateOf(true)
    /** Where a follow or an octave swipe is gliding the window to (the keyboard animates [first] there). */
    var target by mutableStateOf<Float?>(null)
        private set
    val maxFirst get() = (Piano88.whiteCount - visible).coerceAtLeast(0f)
    fun scrollBy(whites: Float) { target = null; first = (first + whites).coerceIn(0f, maxFirst) }
    fun octave(delta: Int) { target = null; first = (Math.round(first / 7f) * 7f + delta * 7f).coerceIn(0f, maxFirst) }
    val lowNote get() = Piano88.whites[floor(first).toInt().coerceIn(0, Piano88.whiteCount - 1)]
    val highNote get() = Piano88.whites[(floor(first + visible).toInt() - 1).coerceIn(0, Piano88.whiteCount - 1)]
    /** Shows [note] (if hidden), keeping it a little away from the edge. */
    fun reveal(note: Int) {
        val w = Piano88.whiteIndex(note).toFloat()
        if (w < first) first = (w - 1f).coerceIn(0f, maxFirst)
        else if (w > first + visible - 1) first = (w - visible + 2f).coerceIn(0f, maxFirst)
    }
    /**
     * A new number of visible keys (rotation, chord buttons shown or hidden, key size): the keys in the
     * middle stay where they were; whole keys when the count is whole.
     */
    fun resize(newVisible: Float) {
        if (abs(newVisible - visible) < 0.001f) return
        val centre = first + visible / 2f
        visible = newVisible
        val f = centre - newVisible / 2f
        first = (if (newVisible == floor(newVisible)) Math.round(f).toFloat() else f).coerceIn(0f, maxFirst)
    }
    /** Glides (animated by the keyboard) to white key [whiteIndex], whole keys only. */
    fun glideTo(whiteIndex: Float) {
        val t = Math.round(whiteIndex).toFloat().coerceIn(0f, maxFirst)
        if (abs(t - first) > 0.01f) target = t
    }
    /** The animation's step (or the end of it). */
    fun animateStep(v: Float, done: Boolean) { first = v.coerceIn(0f, maxFirst); if (done) target = null }

    /**
     * Follow the hand: [note] was just played. On the outermost white key at either edge (or the black key
     * next to it) the window moves a third of its width that way, so the note lands a third in from the
     * edge, with more room past it. Returns the new start (white index), or null when the note is well inside.
     */
    fun followTarget(note: Int): Float? {
        if (!follow) return null
        val w = Piano88.whiteIndex(note) + (if (isBlack(note)) 0.5f else 0f)
        val fromLeft = w - first
        val fromRight = first + visible - 1f - w
        val third = Math.round(visible / 3f).toFloat()
        return when {
            fromLeft < 1f && first > 0.01f -> (Piano88.whiteIndex(note) - third + 1f).coerceIn(0f, maxFirst)
            fromRight < 1f && first < maxFirst - 0.01f -> (Piano88.whiteIndex(note) - visible + third).coerceIn(0f, maxFirst)
            else -> null
        }
    }
}

/** How big the Play screen's piano keys are (More, "Keys"; kept across restarts). */
enum class KeySize {
    /** wide keys you can play: about 9.5-10.5 mm white keys on the S25 Ultra, two octaves or so in landscape */
    COMFORT,
    /** round 5's layout: at least three octaves in landscape (5.5-6.5 mm keys), 38 dp keys in portrait */
    THREE_OCTAVES;

    companion object {
        /** landscape: big keys at least this wide (dp); 52 dp = 9.3 mm on the S25 Ultra */
        const val COMFORT_LAND_DP = 52f
        /** portrait: big keys at least this wide (dp); 46 dp = 8.2 mm, one octave on a 350 dp keyboard */
        const val COMFORT_PORT_DP = 46f
        /** landscape three octaves: 21 white keys, or more of [LAND_KEY_DP] when there is room */
        const val LAND_MIN_WHITES = 21
        const val LAND_KEY_DP = 36f
        const val PORT_KEY_DP = 38f

        /** White keys the keyboard shows across [widthDp] (whole keys, except portrait "more keys"). */
        fun whites(size: KeySize, widthDp: Float, landscape: Boolean): Float = when {
            size == COMFORT && landscape -> floor(widthDp / COMFORT_LAND_DP).coerceIn(10f, 15f)
            size == COMFORT -> floor(widthDp / COMFORT_PORT_DP).coerceIn(5f, 9f)
            landscape -> maxOf(LAND_MIN_WHITES.toFloat(), floor(widthDp / LAND_KEY_DP))
            else -> (widthDp / PORT_KEY_DP).coerceIn(7f, 52f)
        }
    }
}

/**
 * Multi-touch keyboard over a scrollable window of the 88 keys. Slide across keys = glissando, or a
 * glide (portamento) when [Player.slideOn] (mono instruments: the new note is struck before the old one
 * lets go, so the engine glides there in the time the finger took); moving a held finger up/down adds
 * vibrato; S Pen pressure sets the velocity. Keys below [split] are tinted and labelled as the chord zone
 * when [split] is set.
 */
class ScrollKeyTouch(val pc: Player) {
    var geo: KeyGeo? = null
    var onSetSplit: ((Int) -> Unit)? = null
    /** the window, for following the hand (null: never moves by itself) */
    var window: KeyWindow? = null
    /** notes that may glide (the melody side of the split); chord-zone keys always strike */
    var glideOk: (Int) -> Boolean = { true }
    /** notes that move the window when played at its edge */
    var followOk: (Int) -> Boolean = { true }
    private val held = HashMap<Long, Int>()
    private val startY = HashMap<Long, Float>()
    private val lastStep = HashMap<Long, Long>()
    private var pendingFollow: Float? = null
    private fun find(p: Offset) = geo?.keyAt(p)
    fun down(t: Tp) {
        onSetSplit?.let { cb -> find(t.pos)?.let { cb(it.first) }; return }
        val (n, d) = find(t.pos) ?: return
        pc.on(n, strikeVelocity(0.32f + 0.68f * d, t)); studio.nigun.audio.TouchLatency.noteSent(t.time); held[t.id] = n; startY[t.id] = t.y
        lastStep[t.id] = t.time
        if (followOk(n)) window?.followTarget(n)?.let { pendingFollow = it }
    }
    fun move(t: Tp, keyHeight: Float) {
        val old = held[t.id] ?: return
        val dy = abs(t.y - (startY[t.id] ?: t.y))
        // wobble away from where the key was struck -> vibrato depth (up to half a semitone)
        if (keyHeight > 0f) pc.sink.vibrato(((dy / keyHeight) - 0.12f).coerceIn(0f, 0.5f))
        val (n, d) = find(t.pos) ?: return
        if (n == old) return
        val v = strikeVelocity(0.32f + 0.68f * d, t)
        if (pc.slideOn && glideOk(n) && glideOk(old)) {
            // legato: the glide takes about as long as the finger took to reach this key
            pc.sink.slide(glideSeconds(t.time - (lastStep[t.id] ?: t.time)))
            pc.on(n, v, tap = false); pc.off(old)
        } else { pc.off(old); pc.on(n, v) }
        lastStep[t.id] = t.time
        held[t.id] = n
    }
    fun up(t: Tp) {
        held.remove(t.id)?.let { pc.off(it) }
        startY.remove(t.id); lastStep.remove(t.id)
        if (held.isEmpty()) {
            pc.sink.vibrato(0f)
            // the window moves only when no finger is on the keys (a held key never slides away under it)
            pendingFollow?.let { window?.glideTo(it) }
            pendingFollow = null
        }
    }
    companion object {
        /** Glide time of one legato step: the time between key changes, within 30-150 ms. */
        fun glideSeconds(dtMs: Long): Float = (dtMs / 1000f).coerceIn(0.03f, 0.15f)
    }
}

@Composable
fun ScrollKeyboard(
    pc: Player,
    window: KeyWindow,
    modifier: Modifier = Modifier,
    split: Int? = null,
    targetWhiteWidth: Dp = 36.dp,
    style: KeyStyle = KeyStyle.PIANO,
    setSplit: ((Int) -> Unit)? = null,
    zoneLabel: String = "",
    tag: String = "perform.keys",
    /** white keys to show; null = as many as [targetWhiteWidth] allows */
    whites: Float? = null,
    /** the keyboard moves with the hand (an edge key played) */
    follow: Boolean = false,
) {
    val kt = remember { ScrollKeyTouch(pc) }
    kt.onSetSplit = setSplit
    kt.window = if (follow) window else null
    kt.glideOk = { n -> split == null || n >= split }
    kt.followOk = { n -> split == null || n >= split }
    // a follow or an octave swipe: glide the window there (about 160 ms)
    val tgt = window.target
    LaunchedEffect(tgt) {
        if (tgt != null) androidx.compose.animation.core.animate(window.first, tgt, animationSpec = androidx.compose.animation.core.tween(160)) { v, _ -> window.animateStep(v, false) }
        if (tgt != null) window.animateStep(tgt, true)
    }
    var size by remember { mutableStateOf(Size(1f, 1f)) }
    val density = androidx.compose.ui.platform.LocalDensity.current
    val target = with(density) { targetWhiteWidth.toPx() }
    LaunchedEffect(size.width, target, whites) { if (size.width > 1f) window.resize(whites ?: (size.width / target).coerceIn(7f, 52f)) }
    fun geoFor(sz: Size): KeyGeo {
        val vis = window.visible
        val ww = sz.width / vis
        val i0 = floor(window.first).toInt().coerceIn(0, Piano88.whiteCount - 1)
        val frac = window.first - i0
        val count = (vis.toInt() + 2).coerceAtMost(Piano88.whiteCount - i0)
        return KeyGeo(Rect(-frac * ww, 0f, -frac * ww + count * ww, sz.height), Piano88.whites[i0], count)
    }
    kt.geo = geoFor(size)
    val hebrew = pc.vm.ui.value.hebrew
    val tuning = pc.tuning()
    val marked = QuarterMarks.of(tuning, Piano88.LOW, Piano88.HIGH, hebrew)
    val qtDesc = androidx.compose.ui.res.stringResource(studio.nigun.R.string.qt_row)
    Canvas(
        modifier.fillMaxSize().testTag(tag)
            .semantics { if (marked.isNotEmpty()) stateDescription = qtDesc + ": " + QuarterMarks.pitchClassNames(tuning, hebrew).joinToString(", ") }
            .onSizeChanged { size = Size(it.width.toFloat(), it.height.toFloat()) }
            .multiTouch(kt, onDown = kt::down, onMove = { t, _ -> kt.move(t, size.height) }, onUp = kt::up)
    ) {
        pc.sounding.size
        val g = geoFor(size)
        drawKeys(g, style, pc, 11.sp.toPx(), bigQuarterMarks = true)
        drawQuarterMarks(g, tuning, hebrew)
        if (split != null) {
            // tint the chord zone and draw the split line
            val ww = g.ww
            val splitWhite = g.whiteNotes.indexOfFirst { it >= split }
            val x = if (splitWhite < 0) size.width else g.rect.left + splitWhite * ww
            if (x > 0f) {
                drawRect(C.sage.copy(alpha = 0.16f), Offset.Zero, Size(x.coerceAtMost(size.width), size.height))
                drawLine(C.sage, Offset(x, 0f), Offset(x, size.height), 4f)
            }
        }
    }
}

/**
 * The keys a quarter tone away from equal temperament (the maqam's neutral degrees, or what the quarter-tone
 * buttons set), with the mark the keyboard shows on them before they are pressed: "½♭" and the note's name.
 */
object QuarterMarks {
    fun isQuarter(cents: Float) = QuarterTones.isQuarter(cents)
    /** (note, label) for the quarter-tone keys from [from] to [to]: "E5½♭" / "מי½♭". */
    fun of(tuning: FloatArray, from: Int, to: Int, hebrew: Boolean): List<Pair<Int, String>> =
        (from..to).filter { isQuarter(tuning[Math.floorMod(it, 12)]) }.map { it to QuarterTones.noteLabel(it, tuning[Math.floorMod(it, 12)], hebrew) }
    /** The quarter-tone pitch classes by name ("E½♭", "B½♭"), for the screen reader. */
    fun pitchClassNames(tuning: FloatArray, hebrew: Boolean): List<String> =
        (0 until 12).filter { isQuarter(tuning[it]) }.map { QuarterTones.name(it, tuning[it], hebrew) }
}

/** Large quarter-tone marks: the key tinted, a copper badge with the half-flat / half-sharp sign over the note's name. */
fun androidx.compose.ui.graphics.drawscope.DrawScope.drawQuarterMarks(g: KeyGeo, tuning: FloatArray, hebrew: Boolean) {
    val badge = Color(0xFFB4501E)
    fun mark(r: Rect, n: Int, black: Boolean) {
        val c = tuning[Math.floorMod(n, 12)]
        if (!QuarterMarks.isQuarter(c)) return
        val st = QuarterTones.stateOf(c)
        val w = r.width - (if (black) 4f else 6f)
        val big = (if (black) 13.sp else 17.sp).toPx().coerceAtMost(w * 0.62f)
        val small = (if (black) 9.sp else 11.sp).toPx().coerceAtMost(w * 0.42f)
        val h = big * 1.25f + small * 1.35f
        val top = if (black) r.bottom - h - r.height * 0.1f else r.bottom - h - r.height * 0.16f
        if (!black) drawRect(badge.copy(alpha = 0.13f), Offset(r.left + 1.5f, r.top + r.height * 0.62f), Size(r.width - 3f, r.height * 0.38f))
        drawRoundRect(badge, Offset(r.left + (r.width - w) / 2, top), Size(w, h), CornerRadius(6f))
        label(QuarterTones.mark(st), r.center.x, top + big * 0.62f, big, Color.White, bold = true, maxWidth = w - 2f)
        val name = QuarterTones.noteLabel(n, c, hebrew).removeSuffix(QuarterTones.mark(st))
        label(name, r.center.x, top + big * 1.25f + small * 0.6f, small, Color(0xFFFFE6D2), bold = true, maxWidth = w - 2f)
    }
    for (i in 0 until g.whites) mark(g.whiteRect(i), g.whiteNotes[i], false)
    for ((n, b) in g.blacks) mark(b, n, true)
}

/**
 * The whole 88-key range in miniature: the lit window is what the keyboard shows. Drag or tap to
 * move it; the split point is a green tick.
 */
@Composable
fun KeyMiniMap(window: KeyWindow, pc: Player, modifier: Modifier = Modifier, split: Int? = null, description: String) {
    var w by remember { mutableFloatStateOf(1f) }
    Canvas(
        modifier.fillMaxWidth().height(28.dp).testTag("perform.minimap")
            .onSizeChanged { w = it.width.toFloat() }
            .semantics {
                contentDescription = description
                stateDescription = "${studio.nigun.model.noteName(window.lowNote)}–${studio.nigun.model.noteName(window.highNote)}"
                progressBarRangeInfo = ProgressBarRangeInfo(if (window.maxFirst > 0f) window.first / window.maxFirst else 0f, 0f..1f)
                setProgress { t -> window.first = (t.coerceIn(0f, 1f) * window.maxFirst); true }
            }
            .pointerInput(Unit) {
                detectTapGestures { p -> window.first = (p.x / w * Piano88.whiteCount - window.visible / 2f).coerceIn(0f, window.maxFirst) }
            }
            .pointerInput(Unit) {
                detectDragGestures { ch, d -> ch.consume(); window.scrollBy(d.x / w * Piano88.whiteCount) }
            }
    ) {
        val n = Piano88.whiteCount
        val ww = size.width / n
        drawRoundRect(Color(0xFF15130F), Offset.Zero, size, CornerRadius(6f))
        for (i in 0 until n) {
            val note = Piano88.whites[i]
            val lit = pc.isSounding(note) || pc.isSounding(note + 1)
            drawRect(if (lit) C.brass else Color(0xFFE9E2D2), Offset(i * ww + 0.5f, 3f), Size(ww - 1f, size.height - 6f))
        }
        for (i in 0 until n - 1) {
            val b = Piano88.whites[i] + 1
            if (isBlack(b)) drawRect(if (pc.isSounding(b)) C.brass else Color(0xFF26221D), Offset((i + 1) * ww - ww * 0.3f, 3f), Size(ww * 0.6f, (size.height - 6f) * 0.6f))
        }
        // C marks
        for (i in 0 until n) if (Piano88.whites[i] % 12 == 0) drawLine(Color(0xFF8A7F70), Offset(i * ww, size.height - 3f), Offset(i * ww, size.height), 2f)
        split?.let { s ->
            val x = Piano88.whiteIndex(s) * ww
            drawLine(C.sage, Offset(x, 0f), Offset(x, size.height), 3f)
        }
        drawRoundRect(C.brass, Offset(window.first * ww, 1f), Size(window.visible * ww, size.height - 2f), CornerRadius(5f), style = Stroke(3f))
    }
}

/**
 * The strip along the top of the keyboard (round 6): the octaves by name, over their C keys. Drag it and the
 * keys follow the finger (they settle on whole keys); a quick swipe moves exactly one octave (swipe left =
 * higher, like turning a page). Touches here never play a note.
 */
@Composable
fun KeyRail(window: KeyWindow, modifier: Modifier = Modifier, hebrew: Boolean = false, description: String = "") {
    var w by remember { mutableFloatStateOf(1f) }
    Canvas(
        modifier.fillMaxWidth().testTag("perform.rail")
            .onSizeChanged { w = it.width.toFloat() }
            .semantics {
                contentDescription = description
                stateDescription = "${studio.nigun.model.noteName(window.lowNote)}–${studio.nigun.model.noteName(window.highNote)}"
            }
            .pointerInput(window) {
                awaitEachGesture {
                    val down = awaitFirstDown()
                    val t0 = down.uptimeMillis
                    val start = window.first
                    var x = down.position.x
                    var total = 0f
                    var last = down
                    while (true) {
                        val ev = awaitPointerEvent()
                        val c = ev.changes.firstOrNull { it.id == down.id } ?: break
                        last = c
                        if (!c.pressed) break
                        val dx = c.position.x - x
                        x = c.position.x
                        total += dx
                        c.consume()
                        window.scrollBy(-dx / (w / window.visible))
                    }
                    val ww = w / window.visible
                    val dt = last.uptimeMillis - t0
                    if (dt in 1..280 && abs(total) > ww * 0.6f) {
                        // a swipe: one octave, from where the gesture started
                        window.first = start
                        window.glideTo(start + (if (total < 0) 7f else -7f))
                    } else window.glideTo(window.first)
                }
            }
    ) {
        drawRoundRect(Color(0xFF1B1813), Offset.Zero, size, CornerRadius(6f))
        val ww = size.width / window.visible
        val i0 = floor(window.first).toInt().coerceIn(0, Piano88.whiteCount - 1)
        val frac = window.first - i0
        val ts = (size.height * 0.52f).coerceAtMost(13.sp.toPx())
        for (k in 0..(window.visible.toInt() + 1)) {
            val i = i0 + k
            if (i >= Piano88.whiteCount) break
            val note = Piano88.whites[i]
            val x = (k - frac) * ww
            if (note % 12 == 0) {
                drawLine(C.brass, Offset(x, size.height * 0.2f), Offset(x, size.height), 2f)
                val name = (if (hebrew) QuarterTones.NAMES_HE[0] else "C") + (note / 12 - 1)
                label(name, x + ww / 2f, size.height / 2f, ts, C.brass, bold = true, maxWidth = ww * 1.8f)
            } else {
                drawLine(Color(0xFF4A4339), Offset(x, size.height * 0.62f), Offset(x, size.height), 1f)
            }
        }
        // grip marks: this strip moves the keyboard
        val gy = size.height / 2f
        for (gx in listOf(size.width * 0.5f - 10f, size.width * 0.5f, size.width * 0.5f + 10f))
            drawCircle(Color(0xFF6A6050), 2.2f, Offset(gx, gy + size.height * 0.28f))
    }
}
