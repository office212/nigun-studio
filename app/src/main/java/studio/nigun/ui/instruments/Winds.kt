package studio.nigun.ui.instruments

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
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
import androidx.compose.ui.unit.sp
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.min
import studio.nigun.R
import studio.nigun.ui.theme.C

enum class WindStyle { NEY, KAWALA, MIZMAR, CLARINET, FLUTE, SAX, TRUMPET }

data class WindSpec(val id: String, val style: WindStyle, val holes: Int, val registerKey: Boolean, val octaveOffset: Int)

object Winds {
    fun of(id: String): WindSpec = when (id) {
        "ney" -> WindSpec(id, WindStyle.NEY, 6, true, 0)
        "kawala" -> WindSpec(id, WindStyle.KAWALA, 6, false, 0)
        "mizmar" -> WindSpec(id, WindStyle.MIZMAR, 7, false, 0)
        "clarinet" -> WindSpec(id, WindStyle.CLARINET, 6, true, -1)
        "flute" -> WindSpec(id, WindStyle.FLUTE, 6, true, 0)
        "sax" -> WindSpec(id, WindStyle.SAX, 6, true, -1)
        else -> WindSpec(id, WindStyle.TRUMPET, 3, false, -1)
    }

    /**
     * Fingering to scale degree. Holes, top (mouth) first: the pipe sounds from its first open hole,
     * so covering holes from the top downwards walks down the scale; all covered = the tonic.
     * Valves (trumpet): steps down the scale from the open note, in the order the real valves lower it.
     */
    fun degree(spec: WindSpec, covered: BooleanArray, register: Boolean, breath: Float): Int {
        if (spec.style == WindStyle.TRUMPET) {
            val (v1, v2, v3) = Triple(covered[0], covered[1], covered[2])
            val steps = when {
                !v1 && !v2 && !v3 -> 0
                !v1 && v2 && !v3 -> 1
                v1 && !v2 && !v3 -> 2
                v1 && v2 && !v3 -> 3
                !v1 && v2 && v3 -> 4
                v1 && !v2 && v3 -> 5
                v1 && v2 && v3 -> 6
                else -> 7          // third valve alone
            }
            val partial = if (breath > 0.55f) 7 else 0
            return 7 - steps + partial
        }
        val firstOpen = covered.indexOfFirst { !it }.let { if (it < 0) spec.holes else it }
        val base = spec.holes - firstOpen
        val over = register || (!spec.registerKey && breath > 0.86f)
        return base + if (over) 7 else 0
    }

    /** Hole (or valve) centres along the instrument, 0..1 of its length. */
    fun holeAlong(spec: WindSpec): List<Float> = when (spec.style) {
        WindStyle.TRUMPET -> listOf(0.42f, 0.53f, 0.64f)
        else -> List(spec.holes) { i -> 0.38f + 0.48f * i / (spec.holes - 1f) }
    }

    class Geo(val box: Size, spec: WindSpec) {
        val vertical = box.height > box.width * 1.15f
        val body: Rect = if (vertical) Rect(0f, 0f, box.width * 0.56f, box.height) else Rect(0f, 0f, box.width, box.height * 0.56f)
        val breath: Rect = if (vertical) Rect(box.width * 0.6f, box.height * 0.1f, box.width, box.height * 0.9f) else Rect(box.width * 0.12f, box.height * 0.6f, box.width * 0.88f, box.height)
        val register: Rect? = if (spec.registerKey) (if (vertical) Rect(box.width * 0.6f, 0f, box.width, box.height * 0.09f) else Rect(0f, box.height * 0.6f, box.width * 0.11f, box.height)) else null
        val L = if (vertical) body.height else body.width
        val W = if (vertical) body.width else body.height
        fun pt(along: Float, across: Float) = if (vertical) Offset(body.left + across, body.top + along) else Offset(body.left + along, body.top + across)
        fun along(p: Offset) = if (vertical) p.y - body.top else p.x - body.left
        val tubeW = min(W * 0.34f, L * 0.09f)
        val holes = Winds.holeAlong(spec).map { it * L }
        val holeR = min(tubeW * 0.36f, L / (spec.holes * 3.2f)).coerceAtLeast(10f)
        /** generous finger zone per hole: halfway to its neighbours, and the full width of the body area */
        fun holeAt(p: Offset): Int {
            if (!body.contains(p)) return -1
            val a = along(p)
            val i = holes.indices.minByOrNull { abs(holes[it] - a) } ?: return -1
            val half = if (holes.size > 1) (holes[1] - holes[0]) / 2 else L * 0.06f
            return if (abs(holes[i] - a) <= half) i else -1
        }
    }
}

@Composable
fun WindView(pc: Player, spec: WindSpec, modifier: Modifier = Modifier) {
    var box by remember { mutableStateOf(Size(1f, 1f)) }
    val covered = remember(spec.id) { mutableStateListOf(*Array(spec.holes) { false }) }
    val fingerHole = remember(spec.id) { HashMap<Long, Int>() }
    var register by remember(spec.id) { mutableStateOf(false) }
    val registerIds = remember(spec.id) { HashSet<Long>() }
    var breath by remember(spec.id) { mutableFloatStateOf(0f) }
    val breathId = remember { longArrayOf(-1L) }
    var sounding by remember(spec.id) { mutableIntStateOf(-1) }
    val lBreath = stringResource(R.string.play_breath); val lReg = stringResource(R.string.play_register)
    val geo = Winds.Geo(box, spec)

    fun target(): Int {
        val d = Winds.degree(spec, covered.toBooleanArray(), register, breath)
        return pc.scale.degreeToPitch(pc.root, d, 12 * (pc.octave + spec.octaveOffset))
    }
    fun refresh() {
        if (breathId[0] < 0) return
        val n = target()
        if (n != sounding) {
            val old = sounding
            pc.on(n, (0.4f + 0.6f * breath).coerceIn(0.3f, 1f), tap = false)
            if (old >= 0) pc.off(old)
            sounding = n
        }
    }
    fun setBreath(t: Tp) {
        val r = geo.breath
        val pos = if (geo.vertical) 1f - (t.y - r.top) / r.height else 1f - (t.y - r.top) / r.height
        breath = if (t.stylus) t.pressure.coerceIn(0f, 1f) else pos.coerceIn(0f, 1f)
        pc.sink.expression(0.25f + 0.85f * breath)
    }

    Canvas(modifier.fillMaxSize().testTag("stage.${spec.id}").onSizeChanged { box = Size(it.width.toFloat(), it.height.toFloat()) }
        .multiTouch(box to spec.id, onDown = { t ->
            when {
                geo.register?.contains(t.pos) == true -> { registerIds += t.id; register = true; refresh() }
                geo.breath.contains(t.pos) && breathId[0] < 0 -> {
                    breathId[0] = t.id; setBreath(t)
                    val n = target(); pc.on(n, (0.4f + 0.6f * breath).coerceIn(0.3f, 1f)); sounding = n
                }
                else -> {
                    val h = geo.holeAt(t.pos)
                    if (h >= 0) { fingerHole[t.id] = h; covered[h] = true; pc.haptics?.tap(0.2f); refresh() }
                }
            }
        }, onMove = { t, _ ->
            if (t.id == breathId[0]) { setBreath(t); refresh(); return@multiTouch }
            val old = fingerHole[t.id] ?: return@multiTouch
            val h = geo.holeAt(t.pos)
            if (h != old) {
                // a finger sliding off a hole uncovers it (a half-hole slide on real flutes)
                if (fingerHole.count { it.value == old } == 1) covered[old] = false
                if (h >= 0) { fingerHole[t.id] = h; covered[h] = true } else fingerHole.remove(t.id)
                refresh()
            }
        }, onUp = { t ->
            if (registerIds.remove(t.id)) { register = registerIds.isNotEmpty(); refresh(); return@multiTouch }
            if (t.id == breathId[0]) {
                breathId[0] = -1; breath = 0f
                if (sounding >= 0) pc.off(sounding); sounding = -1
                pc.sink.expression(1f)
                return@multiTouch
            }
            fingerHole.remove(t.id)?.let { h -> if (fingerHole.values.none { it == h }) covered[h] = false; refresh() }
        })
    ) {
        val g = Winds.Geo(size, spec)
        drawWind(g, spec, covered)
        // the note that the fingering gives, shown large (with its maqam accidental)
        val d = Winds.degree(spec, covered.toBooleanArray(), register, breath)
        val n = pc.scale.degreeToPitch(pc.root, d, 12 * (pc.octave + spec.octaveOffset))
        val np = if (g.vertical) Offset(g.breath.center.x, g.breath.top - 0f).let { Offset(it.x, size.height * 0.045f + (if (g.register != null) g.register.bottom else 0f)) } else Offset(size.width * 0.06f, size.height * 0.08f)
        label(pc.tunedName(n), if (g.vertical) np.x else size.width - size.width * 0.08f, np.y + 18f, 22.sp.toPx(), if (sounding >= 0) C.brass else C.text2, bold = true)
        // breath pad
        val br = g.breath
        drawRoundRect(C.well, br.topLeft, br.size, CornerRadius(22f))
        val fill = br.height * breath
        if (breath > 0f) drawRoundRect(Brush.verticalGradient(listOf(C.brass.copy(alpha = 0.9f), C.brass.copy(alpha = 0.25f)), br.bottom - fill, br.bottom), Offset(br.left, br.bottom - fill), Size(br.width, fill), CornerRadius(22f))
        for (k in 1..4) { val y = br.top + br.height * k / 5f; drawLine(C.lcdText2.copy(alpha = 0.18f), Offset(br.left + 16f, y), Offset(br.right - 16f, y), 1f) }
        if (!spec.registerKey && spec.style != WindStyle.TRUMPET) drawLine(C.copper.copy(alpha = 0.6f), Offset(br.left + 10f, br.top + br.height * 0.14f), Offset(br.right - 10f, br.top + br.height * 0.14f), 2f)
        if (spec.style == WindStyle.TRUMPET) drawLine(C.copper.copy(alpha = 0.6f), Offset(br.left + 10f, br.top + br.height * 0.45f), Offset(br.right - 10f, br.top + br.height * 0.45f), 2f)
        label(lBreath, br.center.x, br.center.y, 16.sp.toPx(), C.lcdText2, bold = true, maxWidth = br.width - 20f)
        g.register?.let { r ->
            drawRoundRect(if (register) C.brass else C.surface3, r.topLeft + Offset(4f, 4f), Size(r.width - 8f, r.height - 8f), CornerRadius(16f))
            label(lReg, r.center.x, r.center.y, 13.sp.toPx(), if (register) C.onBrass else C.text, bold = true, maxWidth = r.width - 16f)
        }
    }
}

private fun DrawScope.drawWind(g: Winds.Geo, spec: WindSpec, covered: List<Boolean>) {
    val c = g.W / 2
    val tw = g.tubeW
    fun tube(a0: Float, a1: Float, w0: Float, w1: Float, colors: List<Color>) {
        val p = Path()
        val q = listOf(g.pt(a0, c - w0 / 2), g.pt(a1, c - w1 / 2), g.pt(a1, c + w1 / 2), g.pt(a0, c + w0 / 2))
        p.moveTo(q[0].x, q[0].y); q.drop(1).forEach { p.lineTo(it.x, it.y) }; p.close()
        val brush = if (g.vertical) Brush.horizontalGradient(colors, g.pt(0f, c - tw).x, g.pt(0f, c + tw).x) else Brush.verticalGradient(colors, g.pt(0f, c - tw).y, g.pt(0f, c + tw).y)
        drawPath(p, brush)
    }
    val shadowOff = Offset(6f, 10f)
    val bodyRect = if (g.vertical) Rect(g.pt(0f, c - tw / 2), g.pt(g.L, c + tw / 2)) else Rect(g.pt(0f, c - tw / 2), g.pt(g.L, c + tw / 2))
    drawRoundRect(Color.Black.copy(alpha = 0.3f), bodyRect.topLeft + shadowOff, bodyRect.size, CornerRadius(tw / 2))
    when (spec.style) {
        WindStyle.NEY -> {
            // cane with nodes, a horn mouthpiece (bashpare)
            tube(g.L * 0.02f, g.L, tw, tw, listOf(Color(0xFF8A6A3A), Color(0xFFE6CB8A), Color(0xFFF3E1A8), Color(0xFFB8955A), Color(0xFF7A5A2A)))
            for (k in 1..8) { val a = g.L * (0.02f + 0.98f * k / 9f); drawLine(Color(0xFF6A4A1A), g.pt(a, c - tw / 2), g.pt(a, c + tw / 2), 3f) }
            tube(0f, g.L * 0.05f, tw * 1.05f, tw * 1.05f, listOf(Color(0xFF2A2A2A), Color(0xFF8A8A8A), Color(0xFF1A1A1A)))
        }
        WindStyle.KAWALA -> {
            tube(0f, g.L, tw * 0.9f, tw, listOf(Color(0xFF6A4A22), Color(0xFFC9A060), Color(0xFFE2C080), Color(0xFF8A6430)))
            for (k in listOf(0.18f, 0.94f)) { val a = g.L * k; drawLine(Color(0xFFB8322A), g.pt(a, c - tw / 2), g.pt(a, c + tw / 2), 6f) }
        }
        WindStyle.MIZMAR -> {
            // conical wood with a wide flared bell and a brass staple and reed
            tube(g.L * 0.06f, g.L * 0.86f, tw * 0.7f, tw * 1.1f, listOf(Color(0xFF3A1C0C), Color(0xFF9A5A2A), Color(0xFFC07A40), Color(0xFF5A2A10)))
            tube(g.L * 0.86f, g.L, tw * 1.1f, tw * 2.6f, listOf(Color(0xFF3A1C0C), Color(0xFF9A5A2A), Color(0xFFC07A40), Color(0xFF5A2A10)))
            tube(0f, g.L * 0.06f, tw * 0.3f, tw * 0.5f, Mat.brassMetal.take(4))
        }
        WindStyle.CLARINET -> {
            tube(g.L * 0.08f, g.L * 0.9f, tw, tw, listOf(Color(0xFF050505), Color(0xFF2E2E30), Color(0xFF151516)))
            tube(g.L * 0.9f, g.L, tw, tw * 1.9f, listOf(Color(0xFF050505), Color(0xFF2E2E30), Color(0xFF151516)))
            tube(0f, g.L * 0.08f, tw * 0.6f, tw, listOf(Color(0xFF111111), Color(0xFF444444), Color(0xFF111111)))
            for (k in listOf(0.08f, 0.3f, 0.62f, 0.9f)) { val a = g.L * k; drawLine(Color(0xFFD9DDE2), g.pt(a, c - tw / 2), g.pt(a, c + tw / 2), 4f) }
        }
        WindStyle.FLUTE -> {
            tube(0f, g.L, tw * 0.85f, tw * 0.85f, Mat.silverMetal)
            val emb = Rect(g.pt(g.L * 0.1f, c), tw * 0.22f)
            drawOval(Color(0xFF2A2A2A), emb.topLeft, emb.size)
        }
        WindStyle.SAX -> {
            tube(g.L * 0.05f, g.L * 0.78f, tw * 0.7f, tw * 1.4f, Mat.brassMetal.take(4))
            tube(g.L * 0.78f, g.L, tw * 1.4f, tw * 2.8f, Mat.brassMetal.take(4))
            tube(0f, g.L * 0.05f, tw * 0.45f, tw * 0.6f, listOf(Color(0xFF111111), Color(0xFF555555), Color(0xFF111111)))
        }
        WindStyle.TRUMPET -> {
            // leadpipe, valve block and the bell
            tube(0f, g.L * 0.08f, tw * 0.35f, tw * 0.45f, Mat.silverMetal)
            tube(g.L * 0.08f, g.L * 0.75f, tw * 0.45f, tw * 0.5f, Mat.brassMetal.take(4))
            tube(g.L * 0.75f, g.L, tw * 0.5f, tw * 3f, Mat.brassMetal.take(4))
            val slide = Rect(g.pt(g.L * 0.3f, c + tw * 0.4f), g.pt(g.L * 0.75f, c + tw * 1.1f))
            drawRoundRect(Brush.linearGradient(Mat.brassMetal.take(3)), Rect(min(slide.left, slide.right), min(slide.top, slide.bottom), maxOf(slide.left, slide.right), maxOf(slide.top, slide.bottom)).topLeft,
                Rect(min(slide.left, slide.right), min(slide.top, slide.bottom), maxOf(slide.left, slide.right), maxOf(slide.top, slide.bottom)).size, CornerRadius(tw * 0.3f), style = Stroke(tw * 0.18f))
        }
    }
    // holes / keys / valves
    g.holes.forEachIndexed { i, a ->
        val p = g.pt(a, c)
        val on = covered.getOrElse(i) { false }
        when (spec.style) {
            WindStyle.TRUMPET -> {
                val r = g.holeR * 1.25f
                drawRoundRect(Brush.linearGradient(Mat.brassMetal.take(3), p - Offset(r, r * 2.2f), p + Offset(r, r * 2.2f)), p - Offset(r * 0.75f, r * 1.9f), Size(r * 1.5f, r * 3.8f), CornerRadius(r * 0.4f))
                val cap = p + Offset(0f, if (on) 0f else -4f)
                drawCircle(Color.Black.copy(alpha = 0.35f), r, p + Offset(3f, 5f))
                drawCircle(pearl(cap, r), r, cap)
                drawCircle(Mat.brassMetal[2], r, cap, style = Stroke(4f))
                if (on) drawCircle(Mat.glow.copy(alpha = 0.6f), r, cap, style = Stroke(4f))
            }
            WindStyle.CLARINET, WindStyle.FLUTE, WindStyle.SAX -> {
                // keys with pearl touches
                val r = g.holeR
                drawCircle(Color.Black.copy(alpha = 0.35f), r * 1.15f, p + Offset(2f, 4f))
                drawCircle(Brush.radialGradient(Mat.silverMetal.take(3), p - Offset(r * 0.3f, r * 0.3f), r * 1.4f), r * 1.15f, p)
                drawCircle(pearl(p, r * 0.7f), r * 0.7f, p)
                if (on) drawCircle(Mat.glow.copy(alpha = 0.7f), r * 1.15f, p, style = Stroke(4f))
            }
            else -> {
                val r = g.holeR * 0.62f
                drawCircle(Color(0xFF1A0E04), r, p)
                drawCircle(Color.White.copy(alpha = 0.25f), r, p, style = Stroke(1.5f))
                if (on) {
                    // a fingertip covering the hole
                    drawCircle(Color.Black.copy(alpha = 0.3f), g.holeR * 1.05f, p + Offset(3f, 4f))
                    drawCircle(Brush.radialGradient(listOf(Color(0xFFF2C9A8), Color(0xFFD9A07A)), p - Offset(4f, 4f), g.holeR * 1.2f), g.holeR, p)
                    drawCircle(Mat.glow.copy(alpha = 0.6f), g.holeR, p, style = Stroke(3f))
                }
            }
        }
    }
    @Suppress("UNUSED_VARIABLE") val unused = hypot(0f, 0f)
}
