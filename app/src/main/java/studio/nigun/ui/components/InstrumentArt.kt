package studio.nigun.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import studio.nigun.instruments.InstrumentIds

/**
 * Small original illustrations of instruments for the home gallery and pickers, drawn in code on
 * a 100x100 grid with simple materials (wood, skin, metal, ivory). No images, no logos.
 */
object Materials {
    val woodLight = Color(0xFFC8925A); val woodMid = Color(0xFF9A6234); val woodDark = Color(0xFF5E3518)
    val skin = Color(0xFFEBDDC2); val skinShade = Color(0xFFCDB894)
    val brassMetal = Color(0xFFD9B060); val brassShade = Color(0xFF9C7A2E)
    val steel = Color(0xFFC9CDD2); val steelShade = Color(0xFF7D838B)
    val ivory = Color(0xFFF6F1E6); val ebony = Color(0xFF1B1A19)
    val reed = Color(0xFFD8C28A); val reedShade = Color(0xFFA88F55)
    val lacquer = Color(0xFF7A1E1E)
}

@Composable
fun InstrumentArt(id: String, modifier: Modifier) {
    Canvas(modifier) { drawInstrument(id) }
}

fun DrawScope.drawInstrument(id: String) {
    val u = size.minDimension / 100f
    val ox = (size.width - 100f * u) / 2f
    val oy = (size.height - 100f * u) / 2f
    fun o(x: Float, y: Float) = Offset(ox + x * u, oy + y * u)
    fun s(w: Float, h: Float) = Size(w * u, h * u)
    fun path(block: Path.() -> Unit) = Path().apply(block)
    fun Path.m(x: Float, y: Float) = moveTo(ox + x * u, oy + y * u)
    fun Path.l(x: Float, y: Float) = lineTo(ox + x * u, oy + y * u)
    fun Path.q(cx: Float, cy: Float, x: Float, y: Float) = quadraticTo(ox + cx * u, oy + cy * u, ox + x * u, oy + y * u)
    fun Path.c(x1: Float, y1: Float, x2: Float, y2: Float, x: Float, y: Float) = cubicTo(ox + x1 * u, oy + y1 * u, ox + x2 * u, oy + y2 * u, ox + x * u, oy + y * u)
    val shadow = Color(0x33000000)
    when {
        id == InstrumentIds.PIANO || id == InstrumentIds.EPIANO || id == InstrumentIds.HARPSICHORD || id == InstrumentIds.SYNTH -> {
            val body = if (id == InstrumentIds.EPIANO) Materials.lacquer else if (id == InstrumentIds.SYNTH) Color(0xFF2A2D33) else Materials.ebony
            drawRoundRect(shadow, o(8f, 34f), s(86f, 40f), CornerRadius(6 * u))
            drawRoundRect(Brush.verticalGradient(listOf(body.copy(alpha = 0.9f), body), o(0f, 28f).y, o(0f, 70f).y), o(6f, 28f), s(88f, 42f), CornerRadius(5 * u))
            for (k in 0 until 10) drawRoundRect(Materials.ivory, o(10f + k * 8f, 44f), s(7.2f, 22f), CornerRadius(1.2f * u))
            for (k in listOf(0, 1, 3, 4, 5, 7, 8)) drawRoundRect(Materials.ebony, o(15f + k * 8f, 44f), s(4.6f, 13f), CornerRadius(1f * u))
            if (id == InstrumentIds.SYNTH) for (k in 0 until 6) drawCircle(Materials.brassMetal, 2.4f * u, o(16f + k * 12f, 36f))
        }
        id.startsWith("organ") -> {
            drawRoundRect(shadow, o(8f, 22f), s(86f, 66f), CornerRadius(6 * u))
            drawRoundRect(Brush.verticalGradient(listOf(Materials.woodMid, Materials.woodDark), o(0f, 18f).y, o(0f, 84f).y), o(6f, 18f), s(88f, 66f), CornerRadius(5 * u))
            // drawbars
            val bar = listOf(Color(0xFF6B3A1E), Color(0xFF6B3A1E), Materials.ivory, Materials.ivory, Materials.ebony, Materials.ivory, Materials.ebony, Materials.ebony, Materials.ivory)
            val ext = listOf(18f, 10f, 22f, 16f, 6f, 12f, 4f, 2f, 8f)
            for (k in 0 until 9) {
                drawRoundRect(Materials.steelShade, o(14f + k * 8f, 24f), s(3f, 26f))
                drawRoundRect(bar[k], o(12f + k * 8f, 24f + ext[k]), s(7f, 6f), CornerRadius(1.5f * u))
            }
            for (row in 0..1) for (k in 0 until 10) drawRoundRect(Materials.ivory, o(10f + k * 8f, 56f + row * 14f), s(7.2f, 11f), CornerRadius(1f * u))
            if (id == InstrumentIds.ORGAN_CHURCH) for (k in 0 until 7) {
                val h = 30f + (k % 4) * 6f
                drawRoundRect(Materials.steel, o(14f + k * 11f, 18f - h * 0.4f), s(6f, h * 0.4f + 6f), CornerRadius(2f * u))
            }
        }
        id == InstrumentIds.ACCORDION -> {
            drawRoundRect(Materials.lacquer, o(8f, 22f), s(22f, 60f), CornerRadius(4 * u))
            drawRoundRect(Materials.lacquer, o(70f, 22f), s(22f, 60f), CornerRadius(4 * u))
            for (k in 0 until 9) drawRect(if (k % 2 == 0) Color(0xFF2B2B2E) else Color(0xFFE3DED2), o(30f + k * 4.4f, 24f), s(4.4f, 56f))
            for (k in 0 until 7) drawRoundRect(Materials.ivory, o(11f, 26f + k * 7.6f), s(16f, 6f), CornerRadius(1f * u))
            for (r in 0 until 4) for (k in 0 until 6) drawCircle(Materials.ivory, 2.2f * u, o(76f + (r % 2) * 9f, 30f + k * 9f + r * 1f))
        }
        id == InstrumentIds.OUD || id == InstrumentIds.BUZUQ || id == InstrumentIds.SAZ || id == InstrumentIds.BOUZOUKI -> {
            val longNeck = id != InstrumentIds.OUD
            val cx = if (longNeck) 30f else 38f; val cy = if (longNeck) 66f else 60f; val r = if (longNeck) 22f else 30f
            rotate(-32f, o(50f, 50f)) {
                drawRoundRect(Materials.woodDark, o(cx + r * 0.6f, cy - 4f), s(if (longNeck) 62f else 40f, 8f), CornerRadius(2f * u))
                if (longNeck) for (k in 0 until 12) drawLine(Materials.brassShade, o(cx + r + 4f + k * 4.6f, cy - 4f), o(cx + r + 4f + k * 4.6f, cy + 4f), 0.8f * u)
                drawRoundRect(Materials.woodDark, o(cx + r * 0.6f + (if (longNeck) 60f else 38f), cy - 5f), s(10f, 10f), CornerRadius(2f * u))
            }
            drawOval(shadow, o(cx - r + 3f, cy - r * 0.92f + 4f), s(2 * r, 2 * r * 0.92f))
            drawOval(Brush.radialGradient(listOf(Materials.woodLight, Materials.woodMid, Materials.woodDark), o(cx - 6f, cy - 8f), r * 1.4f * u),
                o(cx - r, cy - r * 0.92f), s(2 * r, 2 * r * 0.92f))
            for (k in 0 until 7) drawArc(Materials.woodDark.copy(alpha = 0.35f), 200f + k * 10f, 6f, false, o(cx - r, cy - r * 0.92f), s(2 * r, 2 * r * 0.92f), style = Stroke(r * 0.9f * u))
            drawCircle(Materials.woodDark, r * 0.22f * u, o(cx + r * 0.15f, cy - r * 0.25f))
            if (!longNeck) { drawCircle(Materials.woodDark, r * 0.12f * u, o(cx - r * 0.3f, cy + r * 0.15f)); drawCircle(Materials.woodDark, r * 0.12f * u, o(cx + r * 0.45f, cy + r * 0.2f)) }
            rotate(-32f, o(50f, 50f)) { for (k in 0 until 3) drawLine(Materials.ivory.copy(alpha = 0.8f), o(cx - r * 0.6f, cy - 2f + k * 2f), o(cx + r + (if (longNeck) 66f else 44f), cy - 2f + k * 2f), 0.5f * u) }
        }
        id == InstrumentIds.QANUN || id == InstrumentIds.SANTUR || id == InstrumentIds.HARP -> {
            val p = path { m(10f, 24f); l(92f, 24f); l(92f, 80f); l(34f, 80f); close() }
            drawPath(path { m(13f, 28f); l(95f, 28f); l(95f, 84f); l(37f, 84f); close() }, shadow)
            drawPath(p, Brush.linearGradient(listOf(Materials.woodLight, Materials.woodMid), o(10f, 24f), o(92f, 80f)))
            drawCircle(Materials.woodDark, 6f * u, o(64f, 52f))
            for (k in 0 until 16) { val y = 28f + k * 3.3f; val x0 = 14f + (k * 3.3f) * 0.43f; drawLine(Materials.steel, o(x0, y), o(90f, y), 0.6f * u) }
            if (id == InstrumentIds.QANUN) for (k in 0 until 16) drawRect(Materials.brassMetal, o(80f, 27.4f + k * 3.3f), s(3f, 1.2f))
            if (id == InstrumentIds.SANTUR) { drawLine(Materials.woodDark, o(42f, 22f), o(70f, 92f), 2.4f * u, StrokeCap.Round); drawCircle(Materials.woodDark, 3f * u, o(42f, 22f)) }
        }
        id == InstrumentIds.VIOLIN || id == InstrumentIds.ARABIC_VIOLIN || id == InstrumentIds.CELLO || id == InstrumentIds.REBAB -> {
            rotate(-30f, o(50f, 50f)) {
                if (id == InstrumentIds.REBAB) {
                    drawRoundRect(Materials.woodDark, o(48f, 8f), s(4f, 70f)); drawCircle(Materials.skin, 14f * u, o(50f, 72f)); drawCircle(Materials.woodMid, 14f * u, o(50f, 72f), style = Stroke(3f * u))
                } else {
                    val body = path { m(50f, 34f); c(36f, 34f, 34f, 46f, 40f, 52f); c(32f, 58f, 32f, 78f, 50f, 80f); c(68f, 78f, 68f, 58f, 60f, 52f); c(66f, 46f, 64f, 34f, 50f, 34f); close() }
                    drawPath(body, Brush.radialGradient(listOf(Color(0xFFD9822B), Color(0xFF8E3E12), Color(0xFF4F1F08)), o(46f, 52f), 30f * u))
                    drawRoundRect(Materials.ebony, o(48f, 10f), s(4f, 46f), CornerRadius(1f * u))
                    drawCircle(Materials.woodDark, 3f * u, o(50f, 10f))
                    drawLine(Materials.ebony, o(44f, 62f), o(56f, 62f), 1f * u)
                }
            }
            drawLine(Materials.woodDark, o(10f, 30f), o(90f, 62f), 1.4f * u, StrokeCap.Round)
            drawLine(Materials.ivory, o(10f, 31.5f), o(90f, 63.5f), 0.6f * u)
        }
        id == InstrumentIds.NEY || id == InstrumentIds.KAWALA || id == InstrumentIds.FLUTE || id == InstrumentIds.MIZMAR || id == InstrumentIds.CLARINET -> {
            rotate(-35f, o(50f, 50f)) {
                val mat = if (id == InstrumentIds.CLARINET) Materials.ebony else if (id == InstrumentIds.FLUTE) Materials.steel else Materials.reed
                val shade = if (id == InstrumentIds.CLARINET) Color(0xFF3A3836) else if (id == InstrumentIds.FLUTE) Materials.steelShade else Materials.reedShade
                drawRoundRect(Brush.verticalGradient(listOf(mat, shade), o(0f, 45f).y, o(0f, 55f).y), o(6f, 45f), s(88f, 9f), CornerRadius(4f * u))
                if (id == InstrumentIds.NEY || id == InstrumentIds.KAWALA) for (k in 0 until 5) drawLine(shade, o(14f + k * 18f, 45f), o(14f + k * 18f, 54f), 1.2f * u)
                for (k in 0 until 7) drawCircle(Color(0xFF2B1E12), 1.6f * u, o(38f + k * 7.5f, 49.5f))
                if (id == InstrumentIds.MIZMAR) drawPath(path { m(84f, 44f); l(97f, 38f); l(97f, 61f); l(84f, 55f); close() }, Materials.woodMid)
                if (id == InstrumentIds.CLARINET) { drawPath(path { m(86f, 44f); l(97f, 40f); l(97f, 59f); l(86f, 55f); close() }, Materials.ebony); for (k in 0 until 6) drawCircle(Materials.steel, 1.4f * u, o(40f + k * 8f, 45f)) }
            }
        }
        id == InstrumentIds.TRUMPET || id == InstrumentIds.BRASS || id == InstrumentIds.SAX -> {
            drawLine(Materials.brassShade, o(14f, 52f), o(70f, 52f), 4f * u)
            drawPath(path { m(70f, 52f); l(92f, 36f); l(92f, 68f); close() }, Brush.linearGradient(listOf(Materials.brassMetal, Materials.brassShade), o(70f, 40f), o(92f, 68f)))
            drawRoundRect(Materials.brassMetal, o(26f, 40f), s(34f, 22f), CornerRadius(8f * u), style = Stroke(3f * u))
            for (k in 0 until 3) drawRoundRect(Materials.steel, o(34f + k * 8f, 30f), s(4f, 12f), CornerRadius(1f * u))
            drawCircle(Materials.steelShade, 3f * u, o(12f, 52f))
        }
        id == InstrumentIds.GUITAR || id == InstrumentIds.BASS -> {
            rotate(-35f, o(50f, 50f)) {
                drawRoundRect(Materials.woodDark, o(50f, 46f), s(44f, 7f), CornerRadius(1f * u))
                for (k in 0 until 8) drawLine(Materials.steel, o(55f + k * 5f, 46f), o(55f + k * 5f, 53f), 0.6f * u)
                val body = path { m(14f, 36f); c(26f, 28f, 36f, 38f, 40f, 40f); c(46f, 34f, 58f, 34f, 58f, 49.5f); c(58f, 65f, 46f, 65f, 40f, 59f); c(36f, 61f, 26f, 71f, 14f, 63f); c(4f, 56f, 4f, 43f, 14f, 36f); close() }
                drawPath(body, Brush.radialGradient(listOf(Materials.woodLight, Materials.woodMid), o(26f, 46f), 34f * u))
                drawCircle(Materials.woodDark, 6f * u, o(38f, 49.5f))
                for (k in 0 until (if (id == InstrumentIds.BASS) 4 else 6)) drawLine(Materials.ivory, o(16f, 47.5f + k * 0.8f), o(94f, 47.5f + k * 0.8f), 0.35f * u)
            }
        }
        id == InstrumentIds.DARBUKA || id == InstrumentIds.TABL -> {
            drawOval(shadow, o(26f, 84f), s(50f, 8f))
            val body = path { m(24f, 22f); c(24f, 44f, 42f, 48f, 42f, 60f); l(36f, 86f); l(64f, 86f); l(58f, 60f); c(58f, 48f, 76f, 44f, 76f, 22f); close() }
            drawPath(body, Brush.linearGradient(listOf(Materials.brassMetal, Materials.brassShade, Materials.brassMetal), o(24f, 40f), o(76f, 40f)))
            for (k in 0 until 4) drawLine(Materials.brassShade, o(30f + k * 3f, 30f + k * 4f), o(70f - k * 3f, 30f + k * 4f), 0.8f * u)
            drawOval(Materials.skin, o(22f, 14f), s(56f, 16f))
            drawOval(Materials.skinShade, o(38f, 19f), s(24f, 6f))
            drawOval(Materials.brassShade, o(22f, 14f), s(56f, 16f), style = Stroke(1.6f * u))
        }
        id == InstrumentIds.RIQ || id == InstrumentIds.DAF || id == InstrumentIds.BENDIR || id == InstrumentIds.MAZHAR -> {
            drawCircle(shadow, 40f * u, o(52f, 53f))
            drawCircle(Materials.woodMid, 40f * u, o(50f, 50f))
            drawCircle(Materials.skin, 34f * u, o(50f, 50f))
            drawCircle(Materials.skinShade, 12f * u, o(50f, 50f))
            if (id != InstrumentIds.BENDIR) for (k in 0 until 10) {
                val a = k * Math.PI * 2 / 10
                drawCircle(Materials.brassMetal, 3.6f * u, o(50f + 37f * Math.cos(a).toFloat(), 50f + 37f * Math.sin(a).toFloat()))
            } else drawLine(Materials.steelShade, o(24f, 40f), o(76f, 60f), 0.8f * u)
        }
        id == InstrumentIds.SAGAT -> {
            for ((x, y) in listOf(36f to 40f, 64f to 60f)) {
                drawCircle(Brush.radialGradient(listOf(Materials.brassMetal, Materials.brassShade), o(x - 4f, y - 4f), 20f * u), 18f * u, o(x, y))
                drawCircle(Materials.brassShade, 5f * u, o(x, y))
            }
        }
        id.startsWith(InstrumentIds.DRUMKIT) || id == InstrumentIds.PERCUSSION -> {
            drawOval(shadow, o(20f, 82f), s(64f, 10f))
            drawCircle(Brush.radialGradient(listOf(Materials.lacquer, Color(0xFF3E0C0C)), o(50f, 60f), 24f * u), 22f * u, o(50f, 62f))
            drawCircle(Materials.skin, 15f * u, o(50f, 62f))
            drawOval(Materials.skin, o(10f, 46f), s(26f, 10f)); drawRect(Materials.steel, o(10f, 51f), s(26f, 8f))
            drawOval(Materials.skin, o(66f, 44f), s(24f, 10f)); drawRect(Materials.lacquer, o(66f, 49f), s(24f, 12f))
            drawOval(Brush.radialGradient(listOf(Materials.brassMetal, Materials.brassShade), o(22f, 22f), 16f * u), o(6f, 20f), s(32f, 8f))
            drawOval(Brush.radialGradient(listOf(Materials.brassMetal, Materials.brassShade), o(80f, 20f), 16f * u), o(64f, 16f), s(32f, 8f))
            drawLine(Materials.steelShade, o(22f, 28f), o(22f, 46f), 1f * u); drawLine(Materials.steelShade, o(80f, 24f), o(80f, 44f), 1f * u)
        }
        id == InstrumentIds.MALLETS -> {
            for (k in 0 until 8) drawRoundRect(Brush.verticalGradient(listOf(Materials.woodLight, Materials.woodMid)), o(10f + k * 10.5f, 30f + k * 2f), s(9f, 44f - k * 3f), CornerRadius(2f * u))
            drawLine(Materials.woodDark, o(30f, 16f), o(56f, 40f), 1.6f * u); drawCircle(Materials.lacquer, 4f * u, o(56f, 40f))
        }
        id == InstrumentIds.VOICE -> {
            drawRoundRect(Brush.verticalGradient(listOf(Materials.steel, Materials.steelShade)), o(38f, 14f), s(24f, 40f), CornerRadius(12f * u))
            for (k in 0 until 5) drawLine(Materials.steelShade, o(40f, 22f + k * 6f), o(60f, 22f + k * 6f), 0.8f * u)
            drawArc(Materials.steelShade, 0f, 180f, false, o(30f, 30f), s(40f, 34f), style = Stroke(2.4f * u))
            drawLine(Materials.steelShade, o(50f, 64f), o(50f, 84f), 2.4f * u); drawLine(Materials.steelShade, o(38f, 84f), o(62f, 84f), 2.4f * u)
        }
        else -> { // sampler / unknown: pad grid
            for (r in 0 until 3) for (k in 0 until 3) drawRoundRect(if ((r + k) % 2 == 0) Materials.brassMetal else Materials.steel, o(18f + k * 22f, 18f + r * 22f), s(19f, 19f), CornerRadius(3f * u))
        }
    }
}
