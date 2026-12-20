package studio.nigun.ui.perform

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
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
    val maxFirst get() = (Piano88.whiteCount - visible).coerceAtLeast(0f)
    fun scrollBy(whites: Float) { first = (first + whites).coerceIn(0f, maxFirst) }
    fun octave(delta: Int) { first = (Math.round(first / 7f) * 7f + delta * 7f).coerceIn(0f, maxFirst) }
    val lowNote get() = Piano88.whites[floor(first).toInt().coerceIn(0, Piano88.whiteCount - 1)]
    val highNote get() = Piano88.whites[(floor(first + visible).toInt() - 1).coerceIn(0, Piano88.whiteCount - 1)]
    /** Shows [note] (if hidden), keeping it a little away from the edge. */
    fun reveal(note: Int) {
        val w = Piano88.whiteIndex(note).toFloat()
        if (w < first) first = (w - 1f).coerceIn(0f, maxFirst)
        else if (w > first + visible - 1) first = (w - visible + 2f).coerceIn(0f, maxFirst)
    }
}

/**
 * Multi-touch keyboard over a scrollable window of the 88 keys. Slide across keys = glissando;
 * moving a held finger up/down adds vibrato; S Pen pressure sets the velocity. Keys below [split]
 * are tinted and labelled as the chord zone when [split] is set.
 */
class ScrollKeyTouch(val pc: Player) {
    var geo: KeyGeo? = null
    var onSetSplit: ((Int) -> Unit)? = null
    private val held = HashMap<Long, Int>()
    private val startY = HashMap<Long, Float>()
    private fun find(p: Offset) = geo?.keyAt(p)
    fun down(t: Tp) {
        onSetSplit?.let { cb -> find(t.pos)?.let { cb(it.first) }; return }
        val (n, d) = find(t.pos) ?: return
        pc.on(n, strikeVelocity(0.32f + 0.68f * d, t)); studio.nigun.audio.TouchLatency.noteSent(t.time); held[t.id] = n; startY[t.id] = t.y
    }
    fun move(t: Tp, keyHeight: Float) {
        val old = held[t.id] ?: return
        val dy = abs(t.y - (startY[t.id] ?: t.y))
        // wobble away from where the key was struck -> vibrato depth (up to half a semitone)
        if (keyHeight > 0f) pc.sink.vibrato(((dy / keyHeight) - 0.12f).coerceIn(0f, 0.5f))
        val (n, d) = find(t.pos) ?: return
        if (n == old) return
        val v = strikeVelocity(0.32f + 0.68f * d, t)
        if (pc.slideOn) { pc.on(n, v, tap = false); pc.off(old) } else { pc.off(old); pc.on(n, v) }
        held[t.id] = n
    }
    fun up(t: Tp) {
        held.remove(t.id)?.let { pc.off(it) }
        startY.remove(t.id)
        if (held.isEmpty()) pc.sink.vibrato(0f)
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
) {
    val kt = remember { ScrollKeyTouch(pc) }
    kt.onSetSplit = setSplit
    var size by remember { mutableStateOf(Size(1f, 1f)) }
    val density = androidx.compose.ui.platform.LocalDensity.current
    val target = with(density) { targetWhiteWidth.toPx() }
    LaunchedEffect(size.width, target) { if (size.width > 1f) window.visible = (size.width / target).coerceIn(7f, 52f) }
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
