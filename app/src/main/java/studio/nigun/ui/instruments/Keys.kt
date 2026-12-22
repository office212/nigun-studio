package studio.nigun.ui.instruments

import studio.nigun.ui.perform.drawQuarterMarks
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.roundToInt
import studio.nigun.R
import studio.nigun.audio.TrackParam
import studio.nigun.instruments.Kind
import studio.nigun.model.ScaleType
import studio.nigun.model.centsMark
import studio.nigun.model.diatonicChord
import studio.nigun.model.noteName
import studio.nigun.ui.theme.C

fun isBlack(n: Int) = Math.floorMod(n, 12) in intArrayOf(1, 3, 6, 8, 10)

/** Geometry of one keyboard: [whites] white keys from [lowWhite] filling [rect]. */
class KeyGeo(val rect: Rect, val lowWhite: Int, val whites: Int, val blackLen: Float = 0.62f, val blackW: Float = 0.6f) {
    val whiteNotes: IntArray = run {
        val out = IntArray(whites); var n = lowWhite; var i = 0
        while (i < whites) { if (!isBlack(n)) out[i++] = n; n++ }
        out
    }
    val ww get() = rect.width / whites
    fun whiteRect(i: Int) = Rect(rect.left + i * ww, rect.top, rect.left + (i + 1) * ww, rect.bottom)
    val blacks: List<Pair<Int, Rect>> get() = (0 until whites - 1).mapNotNull { i ->
        val b = whiteNotes[i] + 1
        if (!isBlack(b)) null else {
            val cx = rect.left + (i + 1) * ww
            b to Rect(cx - ww * blackW / 2, rect.top, cx + ww * blackW / 2, rect.top + rect.height * blackLen)
        }
    }
    /** note and depth (0 at the back of the key, 1 at the front edge) */
    fun keyAt(p: Offset): Pair<Int, Float>? {
        if (!rect.contains(p) && !(p.x >= rect.left && p.x <= rect.right && p.y >= rect.top && p.y <= rect.bottom)) return null
        blacks.firstOrNull { it.second.contains(p) }?.let { (n, r) -> return n to ((p.y - r.top) / r.height) }
        val i = ((p.x - rect.left) / ww).toInt().coerceIn(0, whites - 1)
        return whiteNotes[i] to ((p.y - rect.top) / rect.height)
    }
    fun centerOf(note: Int): Offset {
        blacks.firstOrNull { it.first == note }?.let { return it.second.center }
        val i = whiteNotes.indexOf(note)
        return whiteRect(i.coerceAtLeast(0)).let { Offset(it.center.x, it.top + it.height * 0.8f) }
    }
}

enum class KeyStyle { PIANO, EPIANO, HARPSICHORD, SYNTH, ORGAN, ACCORDION, FLAT }

/** Multi-touch on one or more keyboards; sliding plays a glissando (legato while Slide is on). */
class KeyTouch(val pc: Player) {
    var geos: List<KeyGeo> = emptyList()
    private val held = HashMap<Long, Int>()
    private fun find(p: Offset): Pair<Int, Float>? { for (g in geos) g.keyAt(p)?.let { return it }; return null }
    fun down(t: Tp) {
        val (n, d) = find(t.pos) ?: return
        pc.on(n, strikeVelocity(0.32f + 0.68f * d, t)); studio.nigun.audio.TouchLatency.noteSent(t.time); held[t.id] = n
    }
    fun move(t: Tp) {
        val old = held[t.id] ?: return
        val (n, d) = find(t.pos) ?: return
        if (n == old) return
        val v = strikeVelocity(0.32f + 0.68f * d, t)
        if (pc.slideOn) { pc.on(n, v, tap = false); pc.off(old) } else { pc.off(old); pc.on(n, v) }
        held[t.id] = n
    }
    fun up(t: Tp) { held.remove(t.id)?.let { pc.off(it) } }
}

fun Modifier.keyTouch(kt: KeyTouch) = this.multiTouch(kt, onDown = kt::down, onMove = { t, _ -> kt.move(t) }, onUp = kt::up)

/** Keys with real travel: a pressed key sinks (shorter front lip, shadow from its neighbours). */
/** [bigQuarterMarks]: the caller draws its own large quarter-tone marks (the Play screen), so the small cents labels are left out. */
fun DrawScope.drawKeys(g: KeyGeo, style: KeyStyle, pc: Player, labelSize: Float, bigQuarterMarks: Boolean = false) {
    val r = g.rect
    val ww = g.ww
    val (wTop, wBot) = when (style) {
        KeyStyle.HARPSICHORD -> Color(0xFF2A2420) to Color(0xFF100C0A)
        KeyStyle.FLAT -> C.keyWhite to shade(C.keyWhite, -0.06f)
        KeyStyle.ORGAN -> Color(0xFFFBF7EC) to Color(0xFFE9E1CF)
        else -> Mat.ivory to Color(0xFFE9E2D2)
    }
    val (bTop, bBot) = when (style) {
        KeyStyle.HARPSICHORD -> Color(0xFFF6F0E2) to Color(0xFFD8CFBC)
        KeyStyle.FLAT -> C.keyBlack to shade(C.keyBlack, 0.1f)
        else -> Color(0xFF3A3A3F) to Color(0xFF0A0A0B)
    }
    val tuning = pc.tuning()
    val marks = pc.scale != ScaleType.CHROMATIC
    drawRect(Color(0xFF0B0907), r.topLeft, r.size)
    for (i in 0 until g.whites) {
        val n = g.whiteNotes[i]
        val k = g.whiteRect(i)
        val down = pc.isSounding(n)
        val lip = if (style == KeyStyle.ORGAN || style == KeyStyle.FLAT) 0f else k.height * (if (down) 0.018f else 0.045f)
        val face = Rect(k.left + 1.2f, k.top, k.right - 1.2f, k.bottom - lip - 1f)
        val top = if (down) shade(wTop, -0.07f) else wTop
        val bot = if (down) shade(wBot, -0.1f) else wBot
        drawRoundRect(Brush.verticalGradient(listOf(top, bot), face.top, face.bottom), face.topLeft, face.size, CornerRadius(if (style == KeyStyle.ACCORDION) ww * 0.25f else 4f))
        if (lip > 0f) drawRoundRect(Brush.verticalGradient(listOf(shade(wBot, -0.2f), shade(wBot, -0.35f)), face.bottom, k.bottom), Offset(face.left, face.bottom), Size(face.width, lip), CornerRadius(3f))
        if (down) {
            drawRect(Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.28f), Color.Transparent), face.top, face.top + face.height * 0.2f), face.topLeft, Size(face.width, face.height * 0.2f))
            drawRoundRect(Mat.glow.copy(alpha = 0.55f), Offset(face.left + 3f, face.bottom - 6f), Size(face.width - 6f, 4f), CornerRadius(2f))
        }
        if (marks && pc.inScale(n)) {
            val c = tuning[Math.floorMod(n, 12)]
            val dot = Offset(k.center.x, face.bottom - min(ww * 0.42f, face.height * 0.1f))
            drawCircle(if (style == KeyStyle.HARPSICHORD) Color(0xFF9FD6B0) else C.sage.copy(alpha = 0.85f), min(ww * 0.09f, 6f), dot)
            if (c != 0f && !(bigQuarterMarks && studio.nigun.model.QuarterTones.isQuarter(c))) label(centsMark(c), k.center.x, dot.y - labelSize * 1.15f, labelSize * 0.95f, Color(0xFFB4501E), bold = true, maxWidth = ww - 4f)
        }
        if ((Math.floorMod(n - pc.root, 12) == 0 || Math.floorMod(n, 12) == 0) && !(bigQuarterMarks && studio.nigun.model.QuarterTones.isQuarter(tuning[Math.floorMod(n, 12)]))) {
            val ink = if (style == KeyStyle.HARPSICHORD) Color(0xFFE8E0CC) else Color(0xFF6B6154)
            label(pc.tunedName(n), k.center.x, face.bottom - min(ww * 0.42f, face.height * 0.1f) - labelSize * (if (marks && pc.inScale(n) && tuning[Math.floorMod(n, 12)] != 0f) 2.4f else 1.3f),
                labelSize, ink, maxWidth = ww - 4f)
        }
    }
    for ((n, b) in g.blacks) {
        val down = pc.isSounding(n)
        drawRoundRect(Color.Black.copy(alpha = 0.35f), b.topLeft + Offset(2f, 3f), b.size, CornerRadius(4f))
        val bevel = b.height * (if (down) 0.04f else 0.1f)
        val face = Rect(b.left + b.width * 0.08f, b.top, b.right - b.width * 0.08f, b.bottom - bevel)
        drawRoundRect(Brush.verticalGradient(listOf(shade(bBot, 0.12f), bBot), b.top, b.bottom), b.topLeft, b.size, CornerRadius(4f))
        drawRoundRect(Brush.verticalGradient(listOf(if (down) shade(bTop, -0.25f) else bTop, bBot), face.top, face.bottom), face.topLeft, face.size, CornerRadius(3f))
        drawLine(Color.White.copy(alpha = if (style == KeyStyle.HARPSICHORD) 0.0f else 0.16f), Offset(face.left + 2f, face.top + 2f), Offset(face.left + 2f, face.bottom - 2f), 1.5f)
        if (down) drawRoundRect(Mat.glow.copy(alpha = 0.6f), Offset(face.left + 2f, face.bottom - 5f), Size(face.width - 4f, 3f), CornerRadius(2f))
        if (marks && pc.inScale(n)) {
            val c = tuning[Math.floorMod(n, 12)]
            val dot = Offset(b.center.x, face.bottom - b.width * 0.35f)
            drawCircle(C.sage.copy(alpha = 0.95f), min(b.width * 0.12f, 5f), dot)
            if (c != 0f && !(bigQuarterMarks && studio.nigun.model.QuarterTones.isQuarter(c))) label(centsMark(c), b.center.x, dot.y - labelSize * 1.15f, labelSize * 0.9f, Color(0xFFFFB07A), bold = true, maxWidth = b.width - 2f)
        }
    }
    // shadow cast by the key slip / fallboard onto the keys
    drawRect(Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.45f), Color.Transparent), r.top, r.top + r.height * 0.06f), r.topLeft, Size(r.width, r.height * 0.06f))
}

// =============================================================================================
// Piano family (grand, electric piano, harpsichord, synth, voice): one keyboard in a case
// =============================================================================================

object PianoLayout {
    /** Keyboards for the stage: one long keyboard in landscape, two tiers in portrait. */
    fun geos(size: Size, octave: Int, caseFrac: Float = 0.035f, fallFrac: Float = 0.1f): List<KeyGeo> {
        val land = size.width > size.height * 1.15f
        val cheek = size.width * caseFrac
        val inner = Rect(cheek, size.height * fallFrac, size.width - cheek, size.height)
        return if (land) listOf(KeyGeo(inner, 12 * octave, 22))
        else {
            val gap = size.height * 0.03f
            val h = (inner.height - gap) / 2
            listOf(
                KeyGeo(Rect(inner.left, inner.top, inner.right, inner.top + h), 12 * (octave + 2), 10),
                KeyGeo(Rect(inner.left, inner.top + h + gap, inner.right, inner.bottom), 12 * (octave + 1), 10),
            )
        }
    }
}

@Composable
fun PianoView(pc: Player, style: KeyStyle, modifier: Modifier = Modifier) {
    var box by remember { mutableStateOf(Size(1f, 1f)) }
    val kt = remember { KeyTouch(pc) }
    kt.geos = PianoLayout.geos(box, pc.octave)
    Canvas(modifier.fillMaxSize().testTag("stage.keys").onSizeChanged { box = Size(it.width.toFloat(), it.height.toFloat()) }.keyTouch(kt)) {
        pc.sounding.size
        val cheek = size.width * 0.035f
        val (caseT, caseB) = when (style) {
            KeyStyle.EPIANO -> Color(0xFF3B3C40) to Color(0xFF17181A)
            KeyStyle.HARPSICHORD -> Mat.walnut
            KeyStyle.SYNTH -> Color(0xFF8C9098) to Color(0xFF4B4F56)
            else -> Mat.lacquerBlack
        }
        // case: cheek blocks and fallboard
        val fall = Rect(0f, 0f, size.width, size.height * 0.1f)
        if (style == KeyStyle.HARPSICHORD) wood(fall, Mat.walnut, 3) else
            drawRect(Brush.verticalGradient(listOf(shade(caseT, 0.12f), caseT, caseB)), fall.topLeft, fall.size)
        drawLine(Color.White.copy(alpha = 0.22f), Offset(0f, 1f), Offset(size.width, 1f), 2f)
        when (style) {
            KeyStyle.PIANO -> drawRect(Mat.felt, Offset(cheek, fall.bottom - 6f), Size(size.width - 2 * cheek, 6f))
            KeyStyle.EPIANO -> drawRect(Brush.horizontalGradient(Mat.chromeMetal), Offset(0f, fall.bottom - 7f), Size(size.width, 4f))
            KeyStyle.HARPSICHORD -> drawRect(Color(0xFFC9A04A), Offset(cheek, fall.bottom - 8f), Size(size.width - 2 * cheek, 3f))
            KeyStyle.SYNTH -> {
                // level LEDs that follow what is sounding (feedback, not a control)
                val n = 24
                for (i in 0 until n) {
                    val on = pc.sounding.size > i * 6 / n
                    drawCircle(if (on) Color(0xFFFF8A3D) else Color(0xFF3A2A20), 3.5f, Offset(size.width * 0.3f + i * 12f, fall.center.y))
                }
            }
            else -> drawRect(Mat.felt, Offset(cheek, fall.bottom - 6f), Size(size.width - 2 * cheek, 6f))
        }
        for (x in listOf(0f, size.width - cheek)) {
            val cr = Rect(x, 0f, x + cheek, size.height)
            if (style == KeyStyle.HARPSICHORD) wood(cr, Mat.walnut, 5, vertical = true)
            else drawRect(Brush.horizontalGradient(listOf(caseB, shade(caseT, 0.15f), caseB), cr.left, cr.right), cr.topLeft, cr.size)
        }
        val geos = PianoLayout.geos(size, pc.octave)
        geos.forEachIndexed { i, g ->
            if (i > 0) drawRect(Brush.verticalGradient(listOf(caseT, caseB)), Offset(g.rect.left, geos[i - 1].rect.bottom), Size(g.rect.width, g.rect.top - geos[i - 1].rect.bottom))
            // the same large ½♭ / ½♯ marks as the Play screen's keyboard, as soon as a maqam (or a quarter-tone button) retunes a key
            drawKeys(g, style, pc, 11.sp.toPx(), bigQuarterMarks = true)
            drawQuarterMarks(g, pc.tuning(), pc.vm.ui.value.hebrew)
        }
    }
}

// =============================================================================================
// Pads & keys (the fast view for melodic instruments): scale pads over a plain keyboard
// =============================================================================================

@Composable
fun ScaleKeysView(pc: Player, modifier: Modifier = Modifier) {
    var box by remember { mutableStateOf(Size(1f, 1f)) }
    val kt = remember { KeyTouch(pc) }
    val held = remember { mutableStateMapOf<Long, Int>() }
    fun padNotes(): List<Int> = pc.scaleNotes(12 * (pc.octave + 1), 12 * (pc.octave + 3)).let { if (it.size > 16) it.take(16) else it }
    val land = box.width > box.height * 1.15f
    val padH = box.height * (if (land) 0.42f else 0.38f)
    kt.geos = listOf(KeyGeo(Rect(0f, padH + 8f, box.width, box.height), 12 * (pc.octave + 1), if (land) 15 else 10))
    Canvas(modifier.fillMaxSize().testTag("pads.melodic").onSizeChanged { box = Size(it.width.toFloat(), it.height.toFloat()) }.multiTouch(kt, onDown = { t ->
        if (t.y < padH) {
            val notes = padNotes(); val rows = if (notes.size > 8) 2 else 1; val cols = (notes.size + rows - 1) / rows
            val i = ((padH - t.y) / (padH / rows)).toInt().coerceIn(0, rows - 1) * cols + (t.x / (box.width / cols)).toInt().coerceIn(0, cols - 1)
            if (i < notes.size) { pc.on(notes[i], strikeVelocity(0.4f + 0.6f * ((t.y % (padH / rows)) / (padH / rows)), t)); held[t.id] = notes[i] }
        } else kt.down(t)
    }, onMove = { t, _ -> kt.move(t) }, onUp = { t -> held.remove(t.id)?.let { pc.off(it) } ?: kt.up(t) })) {
        pc.sounding.size
        val notes = padNotes(); val rows = if (notes.size > 8) 2 else 1; val cols = (notes.size + rows - 1) / rows
        val cw = size.width / cols; val ch = padH / rows
        val col = C.trackColor(pc.track?.color ?: 0)
        notes.forEachIndexed { i, n ->
            val row = i / cols; val x = (i % cols) * cw; val y = padH - (row + 1) * ch
            val on = pc.isSounding(n)
            val r = Rect(x + 3f, y + 3f, x + cw - 3f, y + ch - 3f)
            val rootPad = Math.floorMod(n - pc.root, 12) == 0
            drawRoundRect(Brush.verticalGradient(if (on) listOf(col, shade(col, -0.2f)) else listOf(Color(C.colors.panelTop), Color(C.colors.panelBottom)), r.top, r.bottom), r.topLeft, r.size, CornerRadius(12f))
            drawRoundRect(if (rootPad) C.brass else C.rim, r.topLeft, r.size, CornerRadius(12f), style = Stroke(if (rootPad) 2.5f else 1.5f))
            label(pc.tunedName(n), r.center.x, r.center.y, 14.sp.toPx(), if (on) C.onTrack else C.text, bold = rootPad, maxWidth = r.width - 6f)
        }
        drawKeys(kt.geos[0], KeyStyle.FLAT, pc, 11.sp.toPx(), bigQuarterMarks = true)
        drawQuarterMarks(kt.geos[0], pc.tuning(), pc.vm.ui.value.hebrew)
    }
}

// =============================================================================================
// Mallets: marimba (rosewood) or vibraphone (aluminium) bars over resonators
// =============================================================================================

@Composable
fun MalletsView(pc: Player, metal: Boolean, modifier: Modifier = Modifier) {
    var box by remember { mutableStateOf(Size(1f, 1f)) }
    val kt = remember { KeyTouch(pc) }
    val land = box.width > box.height * 1.15f
    // three octaves of bars in landscape (a real xylophone/vibraphone has 3-4)
    val whites = if (land) 22 else 11
    val geo = KeyGeo(Rect(0f, 0f, box.width, box.height), 12 * (pc.octave + 1), whites, blackLen = 0.44f, blackW = 0.8f)
    kt.geos = listOf(geo)
    Canvas(modifier.fillMaxSize().testTag("stage.mallets").onSizeChanged { box = Size(it.width.toFloat(), it.height.toFloat()) }.keyTouch(kt)) {
        pc.sounding.size
        val g = KeyGeo(Rect(0f, 0f, size.width, size.height), 12 * (pc.octave + 1), whites, blackLen = 0.44f, blackW = 0.8f)
        // frame rails
        drawRect(Color(0xFF231A12), Offset.Zero, size)
        for (y in listOf(size.height * 0.2f, size.height * 0.62f, size.height * 0.94f)) drawRect(Brush.verticalGradient(Mat.walnut.toList(), y - 6f, y + 6f), Offset(0f, y - 6f), Size(size.width, 12f))
        val tone = if (metal) Mat.silverMetal else listOf(Color(0xFFB4683A), Color(0xFF8A4A26), Color(0xFF5A2A12), Color(0xFFA25A30), Color(0xFF4A220E))
        fun bar(r: Rect, n: Int) {
            val down = pc.isSounding(n)
            // resonator tube below
            drawRoundRect(Brush.horizontalGradient(Mat.brassMetal, r.left + r.width * 0.25f, r.right - r.width * 0.25f), Offset(r.left + r.width * 0.25f, r.center.y), Size(r.width * 0.5f, r.height * 0.55f), CornerRadius(r.width * 0.25f))
            drawRoundRect(Color.Black.copy(alpha = 0.4f), r.topLeft + Offset(3f, 5f), r.size, CornerRadius(8f))
            drawRoundRect(Brush.verticalGradient(listOf(tone[0], tone[1], tone[2]), r.top, r.bottom), r.topLeft, r.size, CornerRadius(8f))
            if (!metal) for (k in 0 until 5) drawLine(tone[4].copy(alpha = 0.3f), Offset(r.left + r.width * (0.2f + k * 0.15f), r.top + 4f), Offset(r.left + r.width * (0.25f + k * 0.14f), r.bottom - 4f), 1.2f)
            drawLine(Color.White.copy(alpha = 0.35f), Offset(r.left + 4f, r.top + 3f), Offset(r.right - 4f, r.top + 3f), 2f)
            // cord holes
            for (yy in listOf(r.top + r.height * 0.12f, r.bottom - r.height * 0.12f)) drawCircle(Color(0xFF1A120C), 3.5f, Offset(r.center.x, yy))
            if (down) drawRoundRect(Mat.glow.copy(alpha = 0.45f), r.topLeft, r.size, CornerRadius(8f), style = Stroke(4f))
            if (Math.floorMod(n, 12) == 0 || Math.floorMod(n - pc.root, 12) == 0) label(pc.tunedName(n), r.center.x, r.center.y, 11.sp.toPx(), Color.White.copy(alpha = 0.85f), maxWidth = r.width - 4f, shadow = true)
            else if (pc.scale != ScaleType.CHROMATIC && pc.inScale(n)) drawCircle(C.sage, 4f, Offset(r.center.x, r.center.y))
        }
        for (i in 0 until g.whites) {
            val k = g.whiteRect(i)
            val shrink = k.height * 0.12f * i / g.whites
            bar(Rect(k.left + k.width * 0.07f, k.top + k.height * 0.47f + shrink * 0.5f, k.right - k.width * 0.07f, k.bottom - 4f - shrink * 0.5f), g.whiteNotes[i])
        }
        for ((n, b) in g.blacks) {
            val shrink = b.height * 0.12f * (b.center.x / size.width)
            bar(Rect(b.left, b.top + 6f + shrink * 0.5f, b.right, b.bottom - shrink * 0.5f), n)
        }
    }
}

// =============================================================================================
// Tonewheel organ: nine drawbars (real footages and colours), switches, two manuals
// =============================================================================================

data class DrawbarSpec(val feet: String, val color: Color)

object Organ {
    val bars = listOf(
        DrawbarSpec("16'", Color(0xFF6B3A1E)), DrawbarSpec("5⅓'", Color(0xFF6B3A1E)),
        DrawbarSpec("8'", Color(0xFFF3EEE3)), DrawbarSpec("4'", Color(0xFFF3EEE3)), DrawbarSpec("2⅔'", Color(0xFF151515)),
        DrawbarSpec("2'", Color(0xFFF3EEE3)), DrawbarSpec("1⅗'", Color(0xFF151515)), DrawbarSpec("1⅓'", Color(0xFF151515)),
        DrawbarSpec("1'", Color(0xFFF3EEE3)),
    )
    val drawbarParams = (1..9).map { TrackParam.valueOf("K$it") }
    fun optional(name: String): TrackParam? = TrackParam.entries.firstOrNull { it.name == name }

    fun manuals(size: Size, octave: Int, top: Float): List<KeyGeo> {
        val land = size.width > size.height * 1.15f
        val cheek = size.width * 0.03f
        val gap = size.height * 0.025f
        val h = (size.height - top - gap) / 2
        // three octaves per manual in landscape (the reported "organ with few notes")
        val whites = if (land) 22 else 12
        return listOf(
            KeyGeo(Rect(cheek, top, size.width - cheek, top + h), 12 * (octave + 1), whites, blackLen = 0.6f),
            KeyGeo(Rect(cheek, top + h + gap, size.width - cheek, size.height), 12 * octave, whites, blackLen = 0.6f),
        )
    }
}

/** One drawbar you pull down (more) or push up (less), with the real 0..8 detents. */
@Composable
fun Drawbar(pc: Player, index: Int, modifier: Modifier = Modifier) {
    val spec = Organ.bars[index]
    val param = Organ.drawbarParams[index]
    val v = pc.param(param)
    var h by remember { mutableFloatStateOf(1f) }
    val start = remember { floatArrayOf(0f, 0f) }
    val desc = stringResource(R.string.play_drawbar, spec.feet)
    Canvas(
        modifier.testTag("drawbar.$index").onSizeChanged { h = it.height.toFloat() }
            .semantics {
                contentDescription = desc
                stateDescription = (v * 8).roundToInt().toString()
                progressBarRangeInfo = ProgressBarRangeInfo(v, 0f..1f, 8)
                setProgress { t -> pc.setParam(param, (t * 8).roundToInt() / 8f); true }
            }
            .multiTouch(param, onDown = { t -> start[0] = t.y; start[1] = pc.param(param); pc.sink.beginGesture() }, onMove = { t, _ ->
                val travel = h * 0.72f
                val nv = ((start[1] + (t.y - start[0]) / travel).coerceIn(0f, 1f) * 8).roundToInt() / 8f
                if (nv != pc.param(param)) { pc.setParam(param, nv); pc.haptics?.tap(0.25f) }
            }, onUp = { pc.sink.endGesture() })
    ) {
        val w = size.width
        val travel = size.height * 0.72f
        val slotTop = size.height * 0.16f
        label(spec.feet, w / 2, size.height * 0.07f, 12.sp.toPx(), Color(0xFFEDE3CF), bold = true, maxWidth = w - 2f)
        // slot in the panel
        drawRoundRect(Color(0xFF0C0A08), Offset(w * 0.18f, slotTop - 4f), Size(w * 0.64f, 10f), CornerRadius(4f))
        val ext = travel * v
        val rodW = w * 0.46f
        val rx = (w - rodW) / 2
        // rod with engraved numbers 1..8
        drawRect(Brush.horizontalGradient(listOf(Color(0xFF9EA2A8), Color(0xFFF2F3F5), Color(0xFF8A8E95)), rx, rx + rodW), Offset(rx, slotTop), Size(rodW, ext))
        val step = travel / 8f
        for (k in 1..8) {
            val y = slotTop + k * step - step * 0.5f
            if (y > slotTop + ext) break
            label("$k", w / 2, y, (step * 0.55f).coerceAtMost(12.sp.toPx()), Color(0xFF2A2A2A), maxWidth = rodW)
            drawLine(Color.Black.copy(alpha = 0.2f), Offset(rx, slotTop + k * step), Offset(rx + rodW, slotTop + k * step), 1f)
        }
        // handle
        val hy = slotTop + ext
        val hr = Rect(w * 0.12f, hy, w * 0.88f, hy + size.height * 0.11f)
        drawRoundRect(Color.Black.copy(alpha = 0.45f), hr.topLeft + Offset(2f, 4f), hr.size, CornerRadius(hr.width * 0.3f))
        drawRoundRect(Brush.verticalGradient(listOf(shade(spec.color, 0.25f), spec.color, shade(spec.color, -0.3f)), hr.top, hr.bottom), hr.topLeft, hr.size, CornerRadius(hr.width * 0.3f))
        drawLine(Color.White.copy(alpha = 0.35f), Offset(hr.left + 6f, hr.top + 3f), Offset(hr.right - 6f, hr.top + 3f), 2f)
    }
}

/** A rocker tab switch that sets one engine parameter between two values. */
@Composable
fun RockerTab(label: String, on: Boolean, modifier: Modifier = Modifier, onToggle: () -> Unit) {
    Box(
        modifier.defaultMinSize(56.dp, 48.dp).testTag("tab.$label")
            .semantics { role = Role.Switch; contentDescription = label; stateDescription = if (on) "on" else "off" }
            .multiTouch(on, onDown = {}, onUp = { onToggle() })
            .drawBehind {
                val r = CornerRadius(8.dp.toPx())
                drawRoundRect(Color(0xFF0E0C0A), Offset.Zero, size, r)
                val face = if (on) Rect(3f, size.height * 0.18f, size.width - 3f, size.height - 3f) else Rect(3f, 3f, size.width - 3f, size.height * 0.82f)
                drawRoundRect(Brush.verticalGradient(if (on) listOf(Color(0xFFE8DCC4), Color(0xFFFFF8EA)) else listOf(Color(0xFFFFF8EA), Color(0xFFD9CCB0)), face.top, face.bottom), face.topLeft, face.size, r)
                if (on) drawCircle(Color(0xFFFF7A2E), 4.dp.toPx(), Offset(size.width - 10.dp.toPx(), 9.dp.toPx()))
            },
        contentAlignment = Alignment.Center,
    ) { Text(label, color = Color(0xFF2A2218), style = MaterialTheme.typography.labelMedium, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(horizontal = 6.dp)) }
}

@Composable
fun TonewheelOrganView(pc: Player, modifier: Modifier = Modifier) {
    var box by remember { mutableStateOf(Size(1f, 1f)) }
    val kt = remember { KeyTouch(pc) }
    val land = box.width > box.height * 1.15f
    val panelFrac = if (land) 0.42f else 0.36f
    val perc = stringResource(R.string.play_percussion); val click = stringResource(R.string.play_key_click)
    val vib = stringResource(R.string.play_vibrato); val rot = stringResource(R.string.play_rotary); val fast = stringResource(R.string.play_fast)
    val rotOn = Organ.optional("ROT_ON"); val rotFast = Organ.optional("ROT_FAST")
    Column(modifier.fillMaxSize().onSizeChanged { box = Size(it.width.toFloat(), it.height.toFloat()) }) {
        // drawbar panel
        Row(
            Modifier.fillMaxWidth().fillMaxHeight(panelFrac).drawBehind {
                wood(Rect(Offset.Zero, size), Mat.walnut, 7, grain = 0.8f)
                drawRect(Brush.verticalGradient(listOf(Color(0xFF2A2018), Color(0xFF14100C))), Offset(size.width * 0.02f, 4f), Size(size.width * 0.96f, size.height - 8f))
            }.padding(horizontal = 10.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(Modifier.weight(if (land) 0.62f else 0.7f).fillMaxHeight()) {
                for (i in 0 until 9) Drawbar(pc, i, Modifier.weight(1f).fillMaxHeight())
            }
            val tabList = buildList<@Composable (Modifier) -> Unit> {
                add { m -> RockerTab(perc, pc.param(TrackParam.OSC2_LEVEL) > 0.01f, m) { pc.setParam(TrackParam.OSC2_LEVEL, if (pc.param(TrackParam.OSC2_LEVEL) > 0.01f) 0f else 0.6f) } }
                add { m -> RockerTab(click, pc.param(TrackParam.NOISE_LEVEL) > 0.01f, m) { pc.setParam(TrackParam.NOISE_LEVEL, if (pc.param(TrackParam.NOISE_LEVEL) > 0.01f) 0f else 0.35f) } }
                add { m -> RockerTab(vib, pc.param(TrackParam.LFO_PITCH) > 0.5f, m) { pc.setParam(TrackParam.LFO_PITCH, if (pc.param(TrackParam.LFO_PITCH) > 0.5f) 0f else 7f) } }
                if (rotOn != null) add { m -> RockerTab(rot, pc.param(rotOn) > 0.5f, m) { pc.setParam(rotOn, if (pc.param(rotOn) > 0.5f) 0f else 1f) } }
                if (rotOn != null && rotFast != null) add { m -> RockerTab(fast, pc.param(rotFast) > 0.5f, m) { pc.setParam(rotFast, if (pc.param(rotFast) > 0.5f) 0f else 1f) } }
            }
            Spacer(Modifier.width(8.dp))
            // landscape: switches in rows of three, so labels keep their full width
            if (land) Column(Modifier.weight(0.38f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                tabList.chunked(3).forEach { row -> Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) { row.forEach { it(Modifier.weight(1f)) }; repeat(3 - row.size) { Spacer(Modifier.weight(1f)) } } }
            } else Column(Modifier.weight(0.3f).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterVertically)) { tabList.forEach { it(Modifier.fillMaxWidth()) } }
        }
        var kb by remember { mutableStateOf(Size(1f, 1f)) }
        kt.geos = Organ.manuals(kb, pc.octave, 0f)
        Canvas(Modifier.fillMaxWidth().weight(1f).testTag("stage.organ").onSizeChanged { kb = Size(it.width.toFloat(), it.height.toFloat()) }.keyTouch(kt)) {
            pc.sounding.size
            val cheek = size.width * 0.03f
            drawRect(Brush.verticalGradient(Mat.walnut.toList()), Offset.Zero, size)
            for (x in listOf(0f, size.width - cheek)) wood(Rect(x, 0f, x + cheek, size.height), Mat.walnut, 11, vertical = true)
            Organ.manuals(size, pc.octave, 0f).forEach { drawKeys(it, KeyStyle.ORGAN, pc, 10.sp.toPx()) }
        }
    }
}

// =============================================================================================
// Church organ: drawknob stops, pipe facade that lights with the notes, two manuals and pedals
// =============================================================================================

object Church {
    val stops = listOf("Bourdon 16'", "Quint 5⅓'", "Principal 8'", "Octave 4'", "Nazard 2⅔'", "Doublet 2'", "Tierce 1⅗'", "Larigot 1⅓'", "Sifflet 1'")
    const val STOP_ON = 0.75f
}

@Composable
fun Drawknob(name: String, on: Boolean, modifier: Modifier = Modifier, onToggle: () -> Unit) {
    Box(
        modifier.defaultMinSize(56.dp, 56.dp).testTag("stop.$name")
            .semantics { role = Role.Switch; contentDescription = name; stateDescription = if (on) "on" else "off" }
            .multiTouch(on, onDown = {}, onUp = { onToggle() })
            .drawBehind {
                val c = center; val r = min(size.width, size.height) * 0.44f
                // shaft visible when the stop is drawn out
                if (on) drawCircle(Brush.radialGradient(listOf(Color.Black.copy(alpha = 0.55f), Color.Transparent), c + Offset(6f, 9f), r * 1.25f), r * 1.25f, c + Offset(6f, 9f))
                drawCircle(Brush.radialGradient(listOf(Color(0xFF5A3A22), Color(0xFF26140A)), c, r * 1.08f), r * 1.08f, c)
                val face = if (on) r else r * 0.9f
                drawCircle(Brush.radialGradient(listOf(Color(0xFFFFFFFA), Color(0xFFF1E9D6), Color(0xFFD2C4A4)), c - Offset(face * 0.3f, face * 0.35f), face * 1.5f), face, c)
                drawCircle(Color(0xFF8E1B1F).copy(alpha = if (on) 0.9f else 0.35f), face * 0.92f, c, style = Stroke(2.5f))
            },
        contentAlignment = Alignment.Center,
    ) {
        Text(name.replace(" ", "\n"), color = Color(0xFF2A1A10), style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp, lineHeight = 11.sp),
            textAlign = TextAlign.Center, maxLines = 2)
    }
}

@Composable
fun ChurchOrganView(pc: Player, modifier: Modifier = Modifier) {
    val kt = remember { KeyTouch(pc) }
    var kb by remember { mutableStateOf(Size(1f, 1f)) }
    val trem = stringResource(R.string.play_tremulant)
    val land = kb.width > kb.height * 1.7f
    val knobs: @Composable (List<Int>, Modifier) -> Unit = { idx, m ->
        idx.forEach { i ->
            val p = Organ.drawbarParams[i]
            Drawknob(Church.stops[i], pc.param(p) > 0.05f, m) { pc.setParam(p, if (pc.param(p) > 0.05f) 0f else Church.STOP_ON) }
        }
    }
    val tremKnob: @Composable (Modifier) -> Unit = { m -> Drawknob(trem, pc.param(TrackParam.LFO_PITCH) > 0.5f, m) { pc.setParam(TrackParam.LFO_PITCH, if (pc.param(TrackParam.LFO_PITCH) > 0.5f) 0f else 9f) } }
    val jamb = Modifier.drawBehind { wood(Rect(Offset.Zero, size), Mat.walnut, 17, vertical = true, grain = 0.7f) }
    Column(modifier.fillMaxSize()) {
        if (!land) Column(jamb.fillMaxWidth().padding(4.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) { knobs(listOf(0, 1, 2, 3, 4), Modifier.weight(1f).aspectRatio(1.15f)) }
            Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) { knobs(listOf(5, 6, 7, 8), Modifier.weight(1f).aspectRatio(1.15f)); tremKnob(Modifier.weight(1f).aspectRatio(1.15f)) }
        }
        Row(Modifier.weight(1f)) {
            if (land) Column(jamb.width(76.dp).fillMaxHeight().padding(3.dp), verticalArrangement = Arrangement.SpaceEvenly) { knobs(listOf(0, 1, 2, 3, 4), Modifier.fillMaxWidth().weight(1f)) }
            kt.geos = churchKeys(kb, pc.octave)
            Canvas(Modifier.weight(1f).fillMaxHeight().testTag("stage.organ.church").onSizeChanged { kb = Size(it.width.toFloat(), it.height.toFloat()) }.keyTouch(kt)) {
                pc.sounding.size
                drawRect(Brush.verticalGradient(Mat.walnut.toList()), Offset.Zero, size)
                // pipe facade: one pipe per pitch class, lit while that note sounds
                val pipesH = size.height * 0.2f
                drawRect(Brush.verticalGradient(listOf(Color(0xFF1C130C), Color(0xFF2C1E12)), 0f, pipesH), Offset.Zero, Size(size.width, pipesH))
                val np = 25
                val pw = size.width / np
                for (i in 0 until np) {
                    val d = abs(i - np / 2)
                    val ph = pipesH * (0.95f - d * 0.05f)
                    val x = i * pw + pw * 0.15f
                    val lit = pc.sounding.keys.any { Math.floorMod(it, 12) == i % 12 }
                    val top = pipesH - ph
                    drawRect(Brush.horizontalGradient(if (lit) listOf(Color(0xFFB98A3A), Color(0xFFFFE7A8), Color(0xFFA77A2A)) else Mat.silverMetal.take(3), x, x + pw * 0.7f), Offset(x, top), Size(pw * 0.7f, ph))
                    // mouth
                    drawRect(Color(0xFF1A1A1A), Offset(x + pw * 0.15f, pipesH - ph * 0.22f), Size(pw * 0.4f, ph * 0.05f))
                }
                churchKeys(size, pc.octave).forEachIndexed { i, g ->
                    if (i < 2) drawKeys(g, KeyStyle.ORGAN, pc, 10.sp.toPx())
                    else drawPedals(g, pc)
                }
            }
            if (land) Column(jamb.width(76.dp).fillMaxHeight().padding(3.dp), verticalArrangement = Arrangement.SpaceEvenly) {
                knobs(listOf(5, 6, 7, 8), Modifier.fillMaxWidth().weight(1f)); tremKnob(Modifier.fillMaxWidth().weight(1f))
            }
        }
        Text(stringResource(R.string.play_church_note), color = C.text2, style = MaterialTheme.typography.bodySmall, maxLines = 2,
            overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp))
    }
}

fun churchKeys(size: Size, octave: Int): List<KeyGeo> {
    val land = size.width > size.height * 1.15f
    val top = size.height * 0.22f
    val pedalH = size.height * 0.2f
    val gap = size.height * 0.02f
    val h = (size.height - top - pedalH - 2 * gap) / 2
    val whites = if (land) 15 else 10
    return listOf(
        KeyGeo(Rect(0f, top, size.width, top + h), 12 * (octave + 1), whites, blackLen = 0.6f),
        KeyGeo(Rect(0f, top + h + gap, size.width, top + 2 * h + gap), 12 * octave, whites, blackLen = 0.6f),
        KeyGeo(Rect(size.width * 0.04f, size.height - pedalH, size.width * 0.96f, size.height), 12 * (octave - 1), if (land) 10 else 7, blackLen = 0.5f, blackW = 0.45f),
    )
}

private fun DrawScope.drawPedals(g: KeyGeo, pc: Player) {
    for (i in 0 until g.whites) {
        val k = g.whiteRect(i); val n = g.whiteNotes[i]
        val down = pc.isSounding(n)
        val r = Rect(k.left + k.width * 0.18f, k.top + (if (down) 4f else 0f), k.right - k.width * 0.18f, k.bottom)
        wood(r, Mat.maple, i + 31, vertical = true, radius = 4f, grain = 0.6f)
        if (down) drawRoundRect(Mat.glow.copy(alpha = 0.5f), r.topLeft, r.size, CornerRadius(4f), style = Stroke(3f))
        if (Math.floorMod(n, 12) == 0) label(noteName(n), r.center.x, r.bottom - 14f, 10.sp.toPx(), Color(0xFF3A2614), maxWidth = r.width)
    }
    for ((n, b) in g.blacks) {
        val down = pc.isSounding(n)
        val r = Rect(b.left, b.top + (if (down) 3f else 0f), b.right, b.bottom)
        drawRoundRect(Color.Black.copy(alpha = 0.4f), r.topLeft + Offset(2f, 3f), r.size, CornerRadius(4f))
        wood(r, Mat.ebony, n, vertical = true, radius = 4f, grain = 0.4f)
        if (down) drawRoundRect(Mat.glow.copy(alpha = 0.6f), r.topLeft, r.size, CornerRadius(4f), style = Stroke(3f))
    }
}

// =============================================================================================
// Accordion: treble keys, bellows you drag (speed = expression), Stradella-style bass buttons
// =============================================================================================

object AccordionLayout {
    fun keys(size: Size, octave: Int): KeyGeo {
        val land = size.width > size.height * 1.15f
        return KeyGeo(Rect(0f, 0f, size.width, size.height), 12 * (octave + 1), if (land) 15 else 10, blackLen = 0.6f)
    }
}

@Composable
fun AccordionView(pc: Player, modifier: Modifier = Modifier) {
    val kt = remember { KeyTouch(pc) }
    var kb by remember { mutableStateOf(Size(1f, 1f)) }
    var open by remember { mutableFloatStateOf(0.5f) }
    var squeezing by remember { mutableStateOf(false) }
    val last = remember { floatArrayOf(0f, 0f, 0f) }   // x, time, smoothed speed
    val analog = pc.param(TrackParam.KIND).toInt() == Kind.ANALOG
    val regs = listOf(
        stringResource(R.string.play_reg_clarinet) to floatArrayOf(0f, 0f, 0f),
        stringResource(R.string.play_reg_bandoneon) to floatArrayOf(0.6f, -12f, 0f),
        stringResource(R.string.play_reg_musette) to floatArrayOf(0.7f, 0f, 12f),
        stringResource(R.string.play_reg_master) to floatArrayOf(0.6f, 12f, 6f),
    )
    Column(modifier.fillMaxSize()) {
        if (analog) Row(Modifier.fillMaxWidth().padding(bottom = 4.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            val cur = regs.indexOfFirst { (_, v) -> abs(pc.param(TrackParam.OSC2_LEVEL) - v[0]) < 0.05f && (v[0] == 0f || (abs(pc.param(TrackParam.OSC2_SEMI) - v[1]) < 0.5f && abs(pc.param(TrackParam.OSC2_DETUNE) - v[2]) < 1f)) }
            regs.forEachIndexed { i, (name, v) ->
                RockerTab(name, cur == i, Modifier.weight(1f)) {
                    pc.sink.beginGesture()
                    pc.setParam(TrackParam.OSC2_LEVEL, v[0]); if (v[0] > 0f) { pc.setParam(TrackParam.OSC2_SEMI, v[1]); pc.setParam(TrackParam.OSC2_DETUNE, v[2]) }
                    pc.sink.endGesture()
                }
            }
        }
        kt.geos = listOf(AccordionLayout.keys(kb, pc.octave))
        Canvas(Modifier.fillMaxWidth().weight(0.46f).testTag("stage.accordion").onSizeChanged { kb = Size(it.width.toFloat(), it.height.toFloat()) }.keyTouch(kt)) {
            pc.sounding.size
            drawKeys(AccordionLayout.keys(size, pc.octave), KeyStyle.ACCORDION, pc, 10.sp.toPx())
        }
        // bellows
        Canvas(
            Modifier.fillMaxWidth().weight(0.2f).padding(vertical = 4.dp).testTag("bellows")
                .semantics { contentDescription = "bellows" }
                .multiTouch(Unit, onDown = { t -> squeezing = true; last[0] = t.x; last[1] = t.time.toFloat(); last[2] = 0f }, onMove = { t, _ ->
                    val dt = (t.time - last[1]).coerceAtLeast(1f)
                    val speed = abs(t.x - last[0]) / dt
                    last[2] = last[2] * 0.6f + speed * 0.4f
                    open = (open + (t.x - last[0]) / 900f).coerceIn(0f, 1f)
                    last[0] = t.x; last[1] = t.time.toFloat()
                    pc.sink.expression((0.25f + last[2] * 0.55f).coerceIn(0.2f, 1.25f))
                }, onUp = { squeezing = false; pc.sink.expression(1f) })
        ) {
            val folds = 14
            val pleat = size.width / folds
            val depth = size.height * (0.12f + 0.25f * open)
            for (i in 0 until folds) {
                val x = i * pleat
                val p = Path().apply {
                    moveTo(x, 0f); lineTo(x + pleat / 2, depth * 0.3f); lineTo(x + pleat, 0f)
                    lineTo(x + pleat, size.height); lineTo(x + pleat / 2, size.height - depth * 0.3f); lineTo(x, size.height); close()
                }
                drawPath(p, Brush.horizontalGradient(listOf(Color(0xFF7A0F18), Color(0xFFC92A36), Color(0xFF5A0A10)), x, x + pleat))
                drawLine(Color(0xFFE9D9B0), Offset(x, 0f), Offset(x, size.height), 2f)
                for (y in listOf(0f, size.height)) drawRect(Mat.chromeMetal[1], Offset(x - 3f, y - 3f + (if (y > 0) -6f else 0f)), Size(6f, 9f))
            }
            if (squeezing) drawRect(Mat.glow.copy(alpha = 0.18f), Offset.Zero, size)
            label(if (squeezing) "◂ ▸" else "◂  ▸", size.width / 2, size.height / 2, 16.sp.toPx(), Color(0xFFF3E7C9), bold = true, shadow = true)
        }
        // bass buttons: one column per degree, bass note below, chord above
        val roman = listOf("I", "II", "III", "IV", "V", "VI", "VII")
        val sc = if (pc.scale.intervals.size == 7) pc.scale else ScaleType.MAJOR
        Row(Modifier.fillMaxWidth().weight(0.34f).drawBehind { wood(Rect(Offset.Zero, size), Mat.lacquerBlack, 41, grain = 0.3f, radius = 10f) }.padding(4.dp),
            horizontalArrangement = Arrangement.spacedBy(2.dp)) {
            for (d in 0 until 7) {
                val root = sc.degreeToPitch(pc.root, d, 12 * (pc.octave - 1))
                val chord = diatonicChord(pc.root, sc, d)
                val notes = chord.voicing(12 * pc.octave + 4)
                Column(Modifier.weight(1f).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    BassButton(chord.name(), Modifier.weight(1f).fillMaxWidth(), dimple = false, onDown = { notes.forEach { pc.on(it, 0.7f, tap = false) }; pc.haptics?.tap(0.6f) }, onUp = { notes.forEach { pc.off(it) } })
                    BassButton(roman[d], Modifier.weight(1f).fillMaxWidth(), dimple = d == 0, onDown = { pc.on(root, 0.8f) }, onUp = { pc.off(root) })
                }
            }
        }
    }
}

@Composable
fun BassButton(label: String, modifier: Modifier, dimple: Boolean, onDown: () -> Unit, onUp: () -> Unit) {
    var down by remember { mutableStateOf(false) }
    Box(modifier.defaultMinSize(44.dp, 48.dp).testTag("bass.$label").multiTouch(Unit, onDown = { down = true; onDown() }, onUp = { if (down) onUp(); down = false })
        .drawBehind {
            val r = min(size.width, size.height) * 0.42f
            val c = center + Offset(0f, if (down) 2f else 0f)
            drawCircle(Color.Black.copy(alpha = 0.5f), r, center + Offset(2f, 4f))
            drawCircle(Brush.radialGradient(listOf(Color(0xFFFFFDF6), Color(0xFFE6DCC6), Color(0xFFB8AB90)), c - Offset(r * 0.3f, r * 0.3f), r * 1.5f), r, c)
            drawCircle(Brush.radialGradient(listOf(Color(0x22000000), Color.Transparent), c, r * 0.7f), r * 0.7f, c)
            if (dimple) drawCircle(Color(0xFF8A7A5A), r * 0.12f, c + Offset(0f, r * 0.55f))
            if (down) drawCircle(Mat.glow.copy(alpha = 0.55f), r, c, style = Stroke(3f))
        }, contentAlignment = Alignment.Center) {
        Text(label, color = Color(0xFF2A2218), style = MaterialTheme.typography.labelMedium, maxLines = 1)
    }
}

@Suppress("unused") private fun hyp(a: Offset) = hypot(a.x, a.y)
