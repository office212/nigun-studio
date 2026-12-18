package studio.nigun.ui.instruments

import android.graphics.Paint
import android.graphics.Typeface
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * Physical materials, painted in code: woods, skins, metals, strings. Instruments keep their real
 * colours in both themes (a walnut organ is walnut by day and by night); only the chrome around
 * them follows the theme.
 */
object Mat {
    // woods (light, dark)
    val walnut = Color(0xFF6B4428) to Color(0xFF3B2314)
    val rosewood = Color(0xFF4A2A1C) to Color(0xFF26140C)
    val ebony = Color(0xFF2A2622) to Color(0xFF0F0D0C)
    val maple = Color(0xFFD9B27A) to Color(0xFFA77B45)
    val spruce = Color(0xFFE8CC93) to Color(0xFFC79E5E)
    val mahogany = Color(0xFF8A3E22) to Color(0xFF4E1D0D)
    val oudBowl = Color(0xFF9A5A2E) to Color(0xFF4A2612)
    val cedar = Color(0xFFB9824C) to Color(0xFF7A4B24)
    val lacquerBlack = Color(0xFF26262A) to Color(0xFF060607)
    val lacquerRed = Color(0xFFB0202A) to Color(0xFF4A070C)
    // skins
    val goatSkin = Color(0xFFF2E3C4) to Color(0xFFC9A877)
    val fishSkin = Color(0xFFF1E6CF) to Color(0xFFD3BC93)
    val coatedHead = Color(0xFFF7F4EC) to Color(0xFFD9D3C6)
    val darbukaHead = Color(0xFFEDE6D8) to Color(0xFFBFB39D)
    // metals
    val brassMetal = listOf(Color(0xFFFFE6A6), Color(0xFFD9A541), Color(0xFF8E6420), Color(0xFFE8C068), Color(0xFF7A5317))
    val bronzeMetal = listOf(Color(0xFFF7D79A), Color(0xFFC08A3E), Color(0xFF7A5020), Color(0xFFD6A659), Color(0xFF6A4216))
    val chromeMetal = listOf(Color(0xFFFFFFFF), Color(0xFFB9BEC6), Color(0xFF6B7078), Color(0xFFDDE1E6), Color(0xFF5A5E66))
    val silverMetal = listOf(Color(0xFFF4F6F8), Color(0xFFC6CBD2), Color(0xFF878D96), Color(0xFFE3E7EC), Color(0xFF7B818A))
    val ivory = Color(0xFFFFFCF2)
    val nylon = Color(0xFFF3EEDF)
    val steelString = Color(0xFFD9DCE0)
    val woundString = Color(0xFFC9A86A)
    val felt = Color(0xFF8E1B1F)
    val glow = Color(0xFFFFC85A)
}

fun shade(c: Color, k: Float): Color = if (k >= 0) lerp(c, Color.White, k) else lerp(c, Color.Black, -k)

/** Soft contact shadow under a round object. */
fun DrawScope.shadowCircle(c: Offset, r: Float, alpha: Float = 0.42f, offset: Offset = Offset(r * 0.05f, r * 0.09f)) {
    val cc = c + offset
    drawCircle(Brush.radialGradient(listOf(Color.Black.copy(alpha = alpha), Color.Black.copy(alpha = alpha * 0.5f), Color.Transparent),
        center = cc, radius = r * 1.14f), r * 1.14f, cc)
}

fun DrawScope.shadowRect(r: Rect, radius: Float, alpha: Float = 0.35f, spread: Float = 10f, dy: Float = 6f) {
    for (i in 4 downTo 1) {
        val g = spread * i / 4f
        drawRoundRect(Color.Black.copy(alpha = alpha / 6f), Offset(r.left - g, r.top - g + dy), Size(r.width + 2 * g, r.height + 2 * g), CornerRadius(radius + g))
    }
}

/** Wood with grain running along x (or y when [vertical]); deterministic per [seed]. */
fun DrawScope.wood(r: Rect, tone: Pair<Color, Color>, seed: Int = 1, vertical: Boolean = false, radius: Float = 0f, grain: Float = 1f) {
    val (lite, dark) = tone
    val brush = if (vertical) Brush.horizontalGradient(listOf(dark, lite, shade(lite, -0.08f), dark), r.left, r.right)
    else Brush.verticalGradient(listOf(lite, shade(lite, -0.1f), dark), r.top, r.bottom)
    drawRoundRect(brush, r.topLeft, r.size, CornerRadius(radius))
    if (grain <= 0f) return
    val len = if (vertical) r.height else r.width
    val across = if (vertical) r.width else r.height
    val lines = (across / 5f).toInt().coerceIn(4, 60)
    var s = seed * 7919 + 13
    fun rnd(): Float { s = (s * 1103515245 + 12345) and 0x7fffffff; return (s % 10000) / 10000f }
    clipRoundRect(r, radius) {
        for (i in 0 until lines) {
            val base = (i + rnd() * 0.8f) / lines * across
            val amp = (1.5f + rnd() * 4f)
            val freq = (1.2f + rnd() * 2.5f) * 2 * PI.toFloat() / len
            val ph = rnd() * 6.28f
            val p = Path()
            var first = true
            var t = 0f
            while (t <= len) {
                val o = base + amp * sin(t * freq + ph) + amp * 0.4f * sin(t * freq * 3.1f + ph * 2)
                val pt = if (vertical) Offset(r.left + o, r.top + t) else Offset(r.left + t, r.top + o)
                if (first) { p.moveTo(pt.x, pt.y); first = false } else p.lineTo(pt.x, pt.y)
                t += len / 40f
            }
            drawPath(p, dark.copy(alpha = (0.10f + rnd() * 0.14f) * grain), style = Stroke(0.8f + rnd() * 1.6f))
        }
    }
}

inline fun DrawScope.clipRoundRect(r: Rect, radius: Float, block: DrawScope.() -> Unit) {
    val p = Path().apply { addRoundRect(androidx.compose.ui.geometry.RoundRect(r, CornerRadius(radius))) }
    drawContext.canvas.save()
    drawContext.canvas.clipPath(p)
    block()
    drawContext.canvas.restore()
}

inline fun DrawScope.clipCircle(c: Offset, r: Float, block: DrawScope.() -> Unit) {
    val p = Path().apply { addOval(Rect(c, r)) }
    drawContext.canvas.save()
    drawContext.canvas.clipPath(p)
    block()
    drawContext.canvas.restore()
}

/** Turned metal: a sweep of highlights like a lathe-polished surface. */
fun metalSweep(c: Offset, m: List<Color>) = Brush.sweepGradient(listOf(m[0], m[1], m[2], m[3], m[0], m[1], m[4], m[3], m[0]), c)

/** A metal ring (hoop, rim) of outer radius [r] and [width]. */
fun DrawScope.metalRing(c: Offset, r: Float, width: Float, m: List<Color> = Mat.chromeMetal) {
    drawCircle(metalSweep(c, m), r - width / 2, c, style = Stroke(width))
    drawCircle(Color.White.copy(alpha = 0.35f), r - 0.5f, c, style = Stroke(1f))
    drawCircle(Color.Black.copy(alpha = 0.35f), r - width + 0.5f, c, style = Stroke(1f))
}

/** A drum head seen from above: light from the upper left, a soft centre sheen, worn playing spot. */
fun DrawScope.skin(c: Offset, r: Float, tone: Pair<Color, Color>, translucent: Boolean = false) {
    val (lite, dark) = tone
    drawCircle(Brush.radialGradient(listOf(shade(lite, 0.15f), lite, shade(lite, -0.05f), dark), center = c + Offset(-r * 0.25f, -r * 0.3f), radius = r * 1.5f), r, c)
    if (translucent) drawCircle(Brush.radialGradient(listOf(Color.Transparent, dark.copy(alpha = 0.25f)), center = c, radius = r), r, c)
    // a fine fibre texture
    var s = (r * 13).toInt() + 7
    fun rnd(): Float { s = (s * 1103515245 + 12345) and 0x7fffffff; return (s % 10000) / 10000f }
    for (i in 0 until 26) {
        val a = rnd() * 2 * PI.toFloat(); val d = rnd() * r * 0.85f; val l = r * (0.05f + rnd() * 0.12f)
        val p = c + Offset(cos(a) * d, sin(a) * d)
        drawLine(dark.copy(alpha = 0.09f), p, p + Offset(cos(a + 1.3f) * l, sin(a + 1.3f) * l), 1f)
    }
    drawCircle(Color.Black.copy(alpha = 0.18f), r, c, style = Stroke(r * 0.05f))
}

/** Expanding ripple and a brief depression where a skin was struck. */
fun DrawScope.skinHit(fx: Fx, key: Int, center: Offset, r: Float) {
    fx.hits.filter { it.key == key }.forEach { h ->
        val a = fx.age(h)
        val k = 1f - a
        drawCircle(Brush.radialGradient(listOf(Color.Black.copy(alpha = 0.28f * k * h.strength), Color.Transparent), center = h.pos, radius = r * 0.3f), r * 0.3f, h.pos)
        val rr = r * (0.08f + 0.9f * a)
        clipCircle(center, r) {
            drawCircle(Color.White.copy(alpha = 0.45f * k * k * h.strength), rr, h.pos, style = Stroke(2.5f + 3f * k))
            drawCircle(Color.Black.copy(alpha = 0.12f * k * h.strength), rr * 0.8f, h.pos, style = Stroke(2f))
        }
    }
}

/** Cymbal from above: lathe grooves, bell, and a shimmer when it rings. */
fun DrawScope.cymbal(c: Offset, r: Float, m: List<Color> = Mat.bronzeMetal, ring: Float = 0f, bellFrac: Float = 0.26f) {
    shadowCircle(c, r, 0.35f)
    drawCircle(metalSweep(c, m), r, c)
    var k = r
    var i = 0
    while (k > r * bellFrac) {
        drawCircle((if (i % 2 == 0) Color.Black else Color.White).copy(alpha = 0.06f), k, c, style = Stroke(1f))
        k -= r / 34f; i++
    }
    drawCircle(Brush.radialGradient(listOf(m[0], m[1], m[2]), center = c - Offset(r * 0.05f, r * 0.08f), radius = r * bellFrac), r * bellFrac, c)
    drawCircle(Color.Black.copy(alpha = 0.3f), r * bellFrac, c, style = Stroke(1.2f))
    drawCircle(Mat.chromeMetal[2], r * 0.05f, c)
    drawCircle(Mat.chromeMetal[0], r * 0.025f, c)
    if (ring > 0f) drawCircle(Brush.radialGradient(listOf(Mat.glow.copy(alpha = 0.45f * ring), Color.Transparent), center = c, radius = r * 1.15f), r * 1.15f, c)
    drawCircle(Color.Black.copy(alpha = 0.35f), r, c, style = Stroke(1.5f))
}

/** A string between two points, wound strings drawn with a coil texture, vibrating when [amp] > 0. */
fun DrawScope.string(a: Offset, b: Offset, width: Float, color: Color, wound: Boolean = false, amp: Float = 0f, phase: Float = 0f) {
    val dx = b.x - a.x; val dy = b.y - a.y
    val len = kotlin.math.sqrt(dx * dx + dy * dy).coerceAtLeast(1f)
    val nx = -dy / len; val ny = dx / len
    if (amp > 0.05f) {
        // standing wave: draw the envelope as a blurred band plus the instantaneous shape
        val p = Path()
        val steps = 48
        for (i in 0..steps) {
            val t = i / steps.toFloat()
            val disp = amp * sin(PI.toFloat() * t) * sin(phase)
            val x = a.x + dx * t + nx * disp; val y = a.y + dy * t + ny * disp
            if (i == 0) p.moveTo(x, y) else p.lineTo(x, y)
        }
        val mid = Offset(a.x + dx / 2, a.y + dy / 2)
        drawLine(color.copy(alpha = 0.18f), mid + Offset(nx * amp, ny * amp) * 0.0f, mid, width)
        drawPath(p, color.copy(alpha = 0.35f), style = Stroke(width + amp * 1.2f, cap = StrokeCap.Round))
        drawPath(p, color, style = Stroke(width, cap = StrokeCap.Round))
        return
    }
    drawLine(Color.Black.copy(alpha = 0.35f), a + Offset(1.2f, 2f), b + Offset(1.2f, 2f), width)
    drawLine(color, a, b, width)
    drawLine(Color.White.copy(alpha = 0.45f), a - Offset(nx, ny) * (width * 0.25f), b - Offset(nx, ny) * (width * 0.25f), (width * 0.3f).coerceAtLeast(0.6f))
    if (wound && width > 2.2f) {
        val step = width * 0.9f
        var t = 0f
        while (t < len) {
            val p = Offset(a.x + dx * t / len, a.y + dy * t / len)
            drawLine(Color.Black.copy(alpha = 0.22f), p - Offset(nx, ny) * (width / 2), p + Offset(nx, ny) * (width / 2) + Offset(dx, dy) * (step * 0.5f / len), 0.8f)
            t += step
        }
    }
}

private val textPaint = Paint().apply { isAntiAlias = true; isSubpixelText = true }

/**
 * Text drawn inside a canvas (labels on the instruments). Shrinks to [maxWidth] so it never
 * spills out of the zone it names.
 */
fun DrawScope.label(
    s: String, x: Float, y: Float, sizePx: Float, color: Color,
    align: Paint.Align = Paint.Align.CENTER, bold: Boolean = false, maxWidth: Float = Float.MAX_VALUE, shadow: Boolean = false,
) {
    if (s.isEmpty()) return
    textPaint.textAlign = align
    textPaint.typeface = if (bold) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
    textPaint.textSize = sizePx
    val w = textPaint.measureText(s)
    if (w > maxWidth && maxWidth > 0f) textPaint.textSize = (sizePx * maxWidth / w).coerceAtLeast(sizePx * 0.55f)
    val base = y + textPaint.textSize * 0.35f
    if (shadow) {
        textPaint.color = Color.Black.copy(alpha = 0.55f).toArgb()
        drawContext.canvas.nativeCanvas.drawText(s, x + 1f, base + 1.5f, textPaint)
    }
    textPaint.color = color.toArgb()
    drawContext.canvas.nativeCanvas.drawText(s, x, base, textPaint)
}

/** A small inlaid ornament (eight-pointed star), common on Middle Eastern instruments; original geometry. */
fun DrawScope.star8(c: Offset, r: Float, color: Color, stroke: Float = 1.2f) {
    val p = Path()
    for (i in 0 until 16) {
        val a = i * PI.toFloat() / 8f - PI.toFloat() / 2
        val rr = if (i % 2 == 0) r else r * 0.62f
        val pt = c + Offset(cos(a) * rr, sin(a) * rr)
        if (i == 0) p.moveTo(pt.x, pt.y) else p.lineTo(pt.x, pt.y)
    }
    p.close()
    drawPath(p, color, style = Stroke(stroke))
}

/** Mother-of-pearl inlay shimmer. */
fun pearl(c: Offset, r: Float) = Brush.radialGradient(listOf(Color(0xFFFFFFFF), Color(0xFFE6EEF2), Color(0xFFD7E3E0), Color(0xFFF2E6EC)), center = c - Offset(r * 0.3f, r * 0.3f), radius = r * 1.6f)

fun polar(c: Offset, r: Float, angle: Float) = c + Offset(cos(angle) * r, sin(angle) * r)
