package studio.nigun.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** Original line icons drawn on a 24-unit grid. No third-party icon set. */
enum class Glyph { PLAY, STOP, RECORD, LOOP, METRONOME, UNDO, REDO, PLUS, SONG, EDIT, KEYS, MIXER, MORE, MIC, CLOSE, BACK, CHECK,
    DRUMS, WAVE, PEN, ERASER, SELECT, MAGNET, ZOOM_IN, ZOOM_OUT, SPARK, TRASH, COPY, SCISSORS, SHARE, FOLDER, CAMERA, GEAR, HAND,
    CHEVRON_DOWN, CHEVRON_UP, DOTS, HEADPHONES, KNOB, FX, INFO, DICE, SUN, MOON, HOME }

@Composable
fun GlyphIcon(g: Glyph, tint: Color, modifier: Modifier = Modifier, size: Dp = 24.dp) {
    Canvas(modifier.size(size)) { drawGlyph(g, tint) }
}

fun DrawScope.drawGlyph(g: Glyph, c: Color) {
    val u = size.minDimension / 24f
    val st = Stroke(width = 1.9f * u, cap = StrokeCap.Round, join = StrokeJoin.Round)
    fun p(vararg pts: Float, close: Boolean = false): Path = Path().apply {
        moveTo(pts[0] * u, pts[1] * u)
        var i = 2
        while (i < pts.size) { lineTo(pts[i] * u, pts[i + 1] * u); i += 2 }
        if (close) close()
    }
    fun line(x1: Float, y1: Float, x2: Float, y2: Float) = drawLine(c, Offset(x1 * u, y1 * u), Offset(x2 * u, y2 * u), st.width, StrokeCap.Round)
    fun circle(x: Float, y: Float, r: Float, fill: Boolean = false) =
        if (fill) drawCircle(c, r * u, Offset(x * u, y * u)) else drawCircle(c, r * u, Offset(x * u, y * u), style = st)
    when (g) {
        Glyph.PLAY -> drawPath(p(7f, 4.5f, 19.5f, 12f, 7f, 19.5f, close = true), c)
        Glyph.STOP -> drawRoundRect(c, Offset(6f * u, 6f * u), Size(12f * u, 12f * u), CornerRadius(2f * u))
        Glyph.RECORD -> circle(12f, 12f, 6.5f, fill = true)
        Glyph.LOOP -> {
            drawPath(Path().apply { moveTo(5f * u, 13f * u); lineTo(5f * u, 10f * u); quadraticTo(5f * u, 7f * u, 8f * u, 7f * u); lineTo(18f * u, 7f * u) }, c, style = st)
            drawPath(p(15.5f, 4.5f, 18f, 7f, 15.5f, 9.5f), c, style = st)
            drawPath(Path().apply { moveTo(19f * u, 11f * u); lineTo(19f * u, 14f * u); quadraticTo(19f * u, 17f * u, 16f * u, 17f * u); lineTo(6f * u, 17f * u) }, c, style = st)
            drawPath(p(8.5f, 14.5f, 6f, 17f, 8.5f, 19.5f), c, style = st)
        }
        Glyph.METRONOME -> { drawPath(p(9f, 4f, 15f, 4f, 18.5f, 20f, 5.5f, 20f, close = true), c, style = st); line(12f, 16f, 16.5f, 7.5f); line(7f, 15f, 17f, 15f) }
        Glyph.UNDO -> { drawPath(Path().apply { moveTo(9f * u, 9f * u); lineTo(15f * u, 9f * u); quadraticTo(20f * u, 9f * u, 20f * u, 14f * u); quadraticTo(20f * u, 19f * u, 15f * u, 19f * u); lineTo(10f * u, 19f * u) }, c, style = st); drawPath(p(12f, 5.5f, 8.5f, 9f, 12f, 12.5f), c, style = st) }
        Glyph.REDO -> { drawPath(Path().apply { moveTo(15f * u, 9f * u); lineTo(9f * u, 9f * u); quadraticTo(4f * u, 9f * u, 4f * u, 14f * u); quadraticTo(4f * u, 19f * u, 9f * u, 19f * u); lineTo(14f * u, 19f * u) }, c, style = st); drawPath(p(12f, 5.5f, 15.5f, 9f, 12f, 12.5f), c, style = st) }
        Glyph.PLUS -> { line(12f, 5f, 12f, 19f); line(5f, 12f, 19f, 12f) }
        Glyph.SONG -> { for (k in 0..2) drawRoundRect(c, Offset((4f + k * 2f) * u, (5f + k * 5.5f) * u), Size((10f - k * 1f) * u, 3.4f * u), CornerRadius(1f * u)) }
        Glyph.EDIT -> { for (k in 0..3) drawRoundRect(c, Offset((4f + k * 4f) * u, (17f - k * 3.5f) * u), Size(5f * u, 2.6f * u), CornerRadius(0.8f * u)); line(4f, 21f, 20f, 21f) }
        Glyph.KEYS -> { drawRoundRect(c, Offset(3.5f * u, 5f * u), Size(17f * u, 14f * u), CornerRadius(2f * u), style = st); for (x in listOf(8.5f, 12f, 15.5f)) line(x, 12f, x, 18.5f); for (x in listOf(7.2f, 10.8f, 14.4f, 17f)) drawRect(c, Offset((x - 1f) * u, 5f * u), Size(2f * u, 7f * u)) }
        Glyph.MIXER -> { for ((i, x) in listOf(6f, 12f, 18f).withIndex()) { line(x, 4f, x, 20f); drawRoundRect(c, Offset((x - 2.5f) * u, (listOf(13f, 7f, 11f)[i]) * u), Size(5f * u, 3.5f * u), CornerRadius(1f * u)) } }
        Glyph.MORE, Glyph.DOTS -> { circle(6f, 12f, 1.8f, true); circle(12f, 12f, 1.8f, true); circle(18f, 12f, 1.8f, true) }
        Glyph.MIC -> { drawRoundRect(c, Offset(9f * u, 3.5f * u), Size(6f * u, 11f * u), CornerRadius(3f * u), style = st); drawPath(Path().apply { moveTo(5.5f * u, 11f * u); quadraticTo(5.5f * u, 18f * u, 12f * u, 18f * u); quadraticTo(18.5f * u, 18f * u, 18.5f * u, 11f * u) }, c, style = st); line(12f, 18f, 12f, 21f) }
        Glyph.CLOSE -> { line(6f, 6f, 18f, 18f); line(18f, 6f, 6f, 18f) }
        Glyph.BACK -> { line(19f, 12f, 5f, 12f); drawPath(p(11f, 6f, 5f, 12f, 11f, 18f), c, style = st) }
        Glyph.CHECK -> drawPath(p(5f, 12.5f, 10f, 17.5f, 19f, 7f), c, style = st)
        Glyph.DRUMS -> { drawOval(c, Offset(4f * u, 8f * u), Size(16f * u, 6f * u), style = st); line(4f, 11f, 4f, 17f); line(20f, 11f, 20f, 17f); drawPath(Path().apply { moveTo(4f * u, 17f * u); quadraticTo(12f * u, 21f * u, 20f * u, 17f * u) }, c, style = st); line(8f, 3f, 11f, 9f); line(17f, 3f, 14f, 9f) }
        Glyph.WAVE -> drawPath(p(3f, 12f, 5f, 12f, 6.5f, 7f, 8.5f, 17f, 10.5f, 4f, 12.5f, 20f, 14.5f, 8f, 16.5f, 15f, 18.5f, 10f, 20f, 12f, 21f, 12f), c, style = st)
        Glyph.PEN -> { drawPath(p(15f, 4.5f, 19.5f, 9f, 9f, 19.5f, 4f, 20f, 4.5f, 15f, close = true), c, style = st); line(13f, 6.5f, 17.5f, 11f) }
        Glyph.ERASER -> { drawPath(p(9f, 19f, 4f, 14f, 13f, 5f, 20f, 12f, 13f, 19f, close = true), c, style = st); line(8.5f, 9.5f, 15.5f, 16.5f); line(9f, 19f, 20f, 19f) }
        Glyph.SELECT -> { drawPath(p(6f, 4f, 18f, 13f, 12.5f, 14f, 15.5f, 20f, 13f, 21f, 10f, 15f, 6f, 18.5f, close = true), c, style = st) }
        Glyph.MAGNET -> { drawPath(Path().apply { moveTo(6f * u, 4f * u); lineTo(6f * u, 12f * u); quadraticTo(6f * u, 19f * u, 12f * u, 19f * u); quadraticTo(18f * u, 19f * u, 18f * u, 12f * u); lineTo(18f * u, 4f * u) }, c, style = st); line(4.5f, 8f, 8f, 8f); line(16f, 8f, 19.5f, 8f) }
        Glyph.ZOOM_IN, Glyph.ZOOM_OUT -> { circle(10.5f, 10.5f, 6f); line(15f, 15f, 20f, 20f); line(7.5f, 10.5f, 13.5f, 10.5f); if (g == Glyph.ZOOM_IN) line(10.5f, 7.5f, 10.5f, 13.5f) }
        Glyph.SPARK -> { drawPath(p(12f, 3f, 14f, 10f, 21f, 12f, 14f, 14f, 12f, 21f, 10f, 14f, 3f, 12f, 10f, 10f, close = true), c) }
        Glyph.TRASH -> { line(4f, 7f, 20f, 7f); drawPath(p(6.5f, 7f, 7.5f, 20f, 16.5f, 20f, 17.5f, 7f), c, style = st); line(10f, 4f, 14f, 4f); line(10f, 11f, 10f, 16.5f); line(14f, 11f, 14f, 16.5f) }
        Glyph.COPY -> { drawRoundRect(c, Offset(8f * u, 8f * u), Size(12f * u, 12f * u), CornerRadius(2f * u), style = st); drawPath(p(16f, 5f, 16f, 4f, 4f, 4f, 4f, 16f, 5f, 16f), c, style = st) }
        Glyph.SCISSORS -> { circle(7f, 17f, 3f); circle(17f, 17f, 3f); line(9f, 15f, 18f, 4f); line(15f, 15f, 6f, 4f) }
        Glyph.SHARE -> { circle(6f, 12f, 2.5f); circle(18f, 6f, 2.5f); circle(18f, 18f, 2.5f); line(8.2f, 10.8f, 15.8f, 7.2f); line(8.2f, 13.2f, 15.8f, 16.8f) }
        Glyph.FOLDER -> drawPath(p(3.5f, 6f, 9.5f, 6f, 11.5f, 8f, 20.5f, 8f, 20.5f, 19f, 3.5f, 19f, close = true), c, style = st)
        Glyph.CAMERA -> { drawRoundRect(c, Offset(3f * u, 7f * u), Size(18f * u, 13f * u), CornerRadius(2.5f * u), style = st); circle(12f, 13.5f, 3.6f); drawPath(p(8.5f, 7f, 10f, 4.5f, 14f, 4.5f, 15.5f, 7f), c, style = st) }
        Glyph.GEAR -> { circle(12f, 12f, 3.2f); for (k in 0 until 8) { val a = k * Math.PI / 4; line((12 + 6 * Math.cos(a)).toFloat(), (12 + 6 * Math.sin(a)).toFloat(), (12 + 8.5 * Math.cos(a)).toFloat(), (12 + 8.5 * Math.sin(a)).toFloat()) }; circle(12f, 12f, 6f) }
        Glyph.HAND -> { for ((i, x) in listOf(7f, 10.3f, 13.6f, 16.9f).withIndex()) line(x, 13f, x, listOf(6.5f, 4f, 4.5f, 7f)[i]); drawPath(Path().apply { moveTo(7f * u, 13f * u); quadraticTo(7f * u, 20.5f * u, 12.5f * u, 20.5f * u); quadraticTo(17f * u, 20.5f * u, 17f * u, 15f * u); lineTo(17f * u, 11f * u) }, c, style = st); line(7f, 14f, 4.5f, 11.5f) }
        Glyph.CHEVRON_DOWN -> drawPath(p(6f, 9f, 12f, 15f, 18f, 9f), c, style = st)
        Glyph.CHEVRON_UP -> drawPath(p(6f, 15f, 12f, 9f, 18f, 15f), c, style = st)
        Glyph.HEADPHONES -> { drawPath(Path().apply { moveTo(4.5f * u, 15f * u); lineTo(4.5f * u, 12f * u); quadraticTo(4.5f * u, 4.5f * u, 12f * u, 4.5f * u); quadraticTo(19.5f * u, 4.5f * u, 19.5f * u, 12f * u); lineTo(19.5f * u, 15f * u) }, c, style = st); drawRoundRect(c, Offset(3.5f * u, 13f * u), Size(4.5f * u, 7f * u), CornerRadius(1.5f * u)); drawRoundRect(c, Offset(16f * u, 13f * u), Size(4.5f * u, 7f * u), CornerRadius(1.5f * u)) }
        Glyph.KNOB -> { circle(12f, 12f, 7.5f); line(12f, 12f, 7.5f, 7.5f) }
        Glyph.FX -> { drawPath(p(5f, 19f, 7.5f, 7f, 12f, 7f), c, style = st); line(5.5f, 12f, 10f, 12f); line(13f, 11f, 19f, 19f); line(19f, 11f, 13f, 19f) }
        Glyph.INFO -> { circle(12f, 12f, 8.5f); line(12f, 11f, 12f, 16.5f); circle(12f, 7.8f, 1.1f, true) }
        Glyph.SUN -> { circle(12f, 12f, 4.2f); for (k in 0 until 8) { val a = k * Math.PI / 4; line((12 + 7 * Math.cos(a)).toFloat(), (12 + 7 * Math.sin(a)).toFloat(), (12 + 9.5 * Math.cos(a)).toFloat(), (12 + 9.5 * Math.sin(a)).toFloat()) } }
        Glyph.MOON -> drawPath(Path().apply { moveTo(15f * u, 4f * u); quadraticTo(6f * u, 6f * u, 6.5f * u, 13f * u); quadraticTo(8f * u, 20.5f * u, 16f * u, 19.5f * u); quadraticTo(19f * u, 19f * u, 20f * u, 16.5f * u); quadraticTo(12f * u, 17f * u, 11f * u, 10.5f * u); quadraticTo(11f * u, 6f * u, 15f * u, 4f * u) }, c, style = st)
        Glyph.HOME -> { drawPath(p(4f, 11.5f, 12f, 4.5f, 20f, 11.5f), c, style = st); drawPath(p(6.5f, 10f, 6.5f, 19.5f, 17.5f, 19.5f, 17.5f, 10f), c, style = st); drawRoundRect(c, Offset(10.3f * u, 13.5f * u), Size(3.4f * u, 6f * u), CornerRadius(1f * u)) }
        Glyph.DICE -> { drawRoundRect(c, Offset(4f * u, 4f * u), Size(16f * u, 16f * u), CornerRadius(3f * u), style = st); circle(8.5f, 8.5f, 1.4f, true); circle(15.5f, 15.5f, 1.4f, true); circle(12f, 12f, 1.4f, true); circle(15.5f, 8.5f, 1.4f, true); circle(8.5f, 15.5f, 1.4f, true) }
    }
}
