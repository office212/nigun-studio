package studio.nigun.ui.instruments

import android.graphics.Paint
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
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
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.sin
import studio.nigun.R
import studio.nigun.ui.theme.C

// =============================================================================================
// Drum kit
// =============================================================================================

enum class PieceKind { CRASH, RIDE, HIHAT, SNARE, TOM1, TOM2, FLOOR, KICK, HAT_PEDAL, KICK_PEDAL, POYK, POYK_CYMBAL }

/** One piece of the kit where it is drawn. Pedals are rectangles: r = half width, h = half height. */
data class Piece(val kind: PieceKind, val c: Offset, val r: Float, val h: Float = r) {
    val isPedal get() = kind == PieceKind.HAT_PEDAL || kind == PieceKind.KICK_PEDAL
    fun contains(p: Offset): Boolean = if (isPedal) abs(p.x - c.x) <= r && abs(p.y - c.y) <= h else hypot(p.x - c.x, p.y - c.y) <= r
}

object DrumKitLayout {
    /** Pieces in hit-test order (front-most first). */
    fun of(size: Size, wedding: Boolean): List<Piece> {
        val land = size.width > size.height * 1.15f
        val bw = 1f; val bh = if (land) 0.62f else 1.36f
        val s = min(size.width / bw, size.height / bh)
        // spread the kit over extra height (a tall phone) without enlarging the drums past the width
        val sy = min(size.height / bh, s * 1.3f)
        val sx = min(size.width / bw, s * 1.5f)
        val ox = (size.width - bw * sx) / 2; val oy = (size.height - bh * sy) / 2
        fun P(k: PieceKind, x: Float, y: Float, r: Float, h: Float = r) = Piece(k, Offset(ox + x * sx, oy + y * sy), r * s, h * s)
        val list = if (land) listOf(
            P(PieceKind.HAT_PEDAL, 0.095f, 0.565f, 0.075f, 0.045f),
            P(PieceKind.KICK_PEDAL, 0.49f, 0.57f, 0.06f, 0.045f),
            P(PieceKind.HIHAT, 0.095f, 0.40f, 0.092f),
            P(PieceKind.SNARE, 0.29f, 0.42f, 0.108f),
            P(PieceKind.FLOOR, 0.715f, 0.43f, 0.12f),
            P(PieceKind.CRASH, 0.15f, 0.155f, 0.128f),
            P(PieceKind.RIDE, 0.845f, 0.18f, 0.145f),
        ) + (if (wedding) listOf(
            P(PieceKind.POYK_CYMBAL, 0.355f, 0.12f, 0.075f),
            P(PieceKind.POYK, 0.555f, 0.18f, 0.122f),
        ) else listOf(
            P(PieceKind.TOM1, 0.385f, 0.17f, 0.085f),
            P(PieceKind.TOM2, 0.585f, 0.16f, 0.09f),
        )) + P(PieceKind.KICK, 0.49f, 0.395f, 0.125f)
        else listOf(
            P(PieceKind.HAT_PEDAL, 0.16f, 1.25f, 0.13f, 0.065f),
            P(PieceKind.KICK_PEDAL, 0.58f, 1.28f, 0.1f, 0.06f),
            P(PieceKind.HIHAT, 0.14f, 0.74f, 0.13f),
            P(PieceKind.SNARE, 0.41f, 0.81f, 0.15f),
            P(PieceKind.FLOOR, 0.81f, 0.82f, 0.16f),
            P(PieceKind.CRASH, 0.2f, 0.17f, 0.165f),
            P(PieceKind.RIDE, 0.81f, 0.17f, 0.175f),
        ) + (if (wedding) listOf(
            P(PieceKind.POYK_CYMBAL, 0.3f, 0.45f, 0.1f),
            P(PieceKind.POYK, 0.58f, 0.46f, 0.165f),
        ) else listOf(
            P(PieceKind.TOM1, 0.37f, 0.45f, 0.125f),
            P(PieceKind.TOM2, 0.65f, 0.44f, 0.13f),
        )) + P(PieceKind.KICK, 0.58f, 1.08f, 0.16f)
        return list
    }

    /** Note and 0..1 position factor for a strike at [p] on [piece]. */
    fun strike(piece: Piece, p: Offset, hatClosed: Boolean): Pair<Int, Float> {
        val d = if (piece.isPedal) 0f else (hypot(p.x - piece.c.x, p.y - piece.c.y) / piece.r).coerceIn(0f, 1f)
        return when (piece.kind) {
            PieceKind.CRASH -> 49 to (0.55f + 0.45f * d)
            PieceKind.RIDE -> if (d < 0.27f) 53 to 0.9f else 51 to (0.6f + 0.3f * d)
            PieceKind.HIHAT -> (if (hatClosed) 42 else 46) to (0.6f + 0.35f * d)
            PieceKind.SNARE -> if (d < 0.8f) 38 to (0.95f - 0.3f * d) else 37 to 0.8f
            PieceKind.TOM1 -> 50 to (0.95f - 0.3f * d)
            PieceKind.TOM2 -> 47 to (0.95f - 0.3f * d)
            PieceKind.FLOOR -> 43 to (0.95f - 0.3f * d)
            PieceKind.KICK, PieceKind.KICK_PEDAL -> 36 to 0.9f
            PieceKind.HAT_PEDAL -> 44 to 0.7f
            PieceKind.POYK -> 109 to (0.95f - 0.25f * d)
            PieceKind.POYK_CYMBAL -> 110 to (0.6f + 0.35f * d)
        }
    }
}

@Composable
fun DrumKitView(pc: Player, wedding: Boolean, modifier: Modifier = Modifier) {
    var box by remember { mutableStateOf(Size(1f, 1f)) }
    var hatClosed by remember { mutableStateOf(false) }
    val held = remember { HashMap<Long, Pair<Piece, Int>>() }
    val labels = mapOf(
        PieceKind.HAT_PEDAL to stringResource(R.string.play_hat_pedal),
        PieceKind.KICK_PEDAL to stringResource(R.string.play_kick),
    )
    FxDriver(pc.fx)
    val pieces = remember(box, wedding) { DrumKitLayout.of(box, wedding) }
    Canvas(
        modifier.fillMaxSize().testTag("stage.drumkit").onSizeChanged { box = Size(it.width.toFloat(), it.height.toFloat()) }.multiTouch(pieces, onDown = { t ->
            val piece = pieces.firstOrNull { it.contains(t.pos) } ?: return@multiTouch
            if (piece.kind == PieceKind.HAT_PEDAL) hatClosed = true
            val (note, pos) = DrumKitLayout.strike(piece, t.pos, hatClosed)
            pc.on(note, strikeVelocity(pos, t))
            held[t.id] = piece to note
            pc.fx.hit(piece.kind.ordinal, t.pos, strikeVelocity(pos, t), if (piece.kind in cymbals) 1100 else 600)
        }, onUp = { t ->
            val (piece, note) = held.remove(t.id) ?: return@multiTouch
            if (piece.kind == PieceKind.HAT_PEDAL && held.values.none { it.first.kind == PieceKind.HAT_PEDAL }) hatClosed = false
            pc.off(note)
        })
    ) {
        val fx = pc.fx; fx.now
        val kitShell = if (wedding) Mat.lacquerRed else Color(0xFF2B4A6B) to Color(0xFF0E1C2C)
        val hw = if (wedding) Mat.brassMetal else Mat.chromeMetal
        // rug
        val all = pieces.map { Rect(it.c, it.r) }
        val bounds = all.reduce { a, b -> Rect(min(a.left, b.left), min(a.top, b.top), maxOf(a.right, b.right), maxOf(a.bottom, b.bottom)) }
        val rug = bounds.inflate(min(size.width, size.height) * 0.025f)
        drawRoundRect(Brush.radialGradient(listOf(Color(0xFF6A2A23), Color(0xFF431812)), rug.center, rug.maxDimension * 0.7f), rug.topLeft, rug.size, CornerRadius(26f))
        drawRoundRect(Color(0xFFC9A26A).copy(alpha = 0.55f), rug.topLeft + Offset(10f, 10f), Size(rug.width - 20f, rug.height - 20f), CornerRadius(18f), style = Stroke(3f))
        drawRoundRect(Color(0xFFC9A26A).copy(alpha = 0.3f), rug.topLeft + Offset(18f, 18f), Size(rug.width - 36f, rug.height - 36f), CornerRadius(14f), style = Stroke(1.5f))
        // back to front: kick, toms/poyk, floor, snare, cymbals, hi-hat, pedals
        val order = listOf(PieceKind.KICK, PieceKind.POYK, PieceKind.TOM1, PieceKind.TOM2, PieceKind.FLOOR, PieceKind.SNARE,
            PieceKind.RIDE, PieceKind.CRASH, PieceKind.POYK_CYMBAL, PieceKind.HIHAT, PieceKind.KICK_PEDAL, PieceKind.HAT_PEDAL)
        for (k in order) {
            val p = pieces.firstOrNull { it.kind == k } ?: continue
            val ring = fx.latest(k.ordinal)?.let { 1f - fx.age(it) } ?: 0f
            when (k) {
                PieceKind.KICK -> {
                    shadowCircle(p.c, p.r, 0.5f)
                    drawCircle(metalSweep(p.c, listOf(kitShell.first, kitShell.second, shade(kitShell.first, 0.25f), kitShell.second, kitShell.first)), p.r, p.c)
                    metalRing(p.c, p.r, p.r * 0.07f, hw)
                    drawCircle(Brush.radialGradient(listOf(Color(0xFF2A2A2E), Color(0xFF111113)), p.c, p.r), p.r * 0.88f, p.c)
                    drawCircle(Color(0xFF050505), p.r * 0.2f, p.c + Offset(p.r * 0.38f, p.r * 0.36f))
                    drawCircle(hw[1], p.r * 0.2f, p.c + Offset(p.r * 0.38f, p.r * 0.36f), style = Stroke(2.5f))
                    for (i in 0 until 10) { val a = i * 2 * PI.toFloat() / 10; drawCircle(hw[1], p.r * 0.035f, polar(p.c, p.r * 0.95f, a)) }
                    if (ring > 0) drawCircle(Color.White.copy(alpha = 0.18f * ring), p.r * (1.0f - 0.08f * ring), p.c, style = Stroke(6f * ring))
                }
                PieceKind.HIHAT -> {
                    val gap = if (hatClosed) p.r * 0.02f else p.r * 0.09f
                    cymbal(p.c + Offset(gap, gap * 1.5f), p.r * 0.98f, Mat.bronzeMetal)
                    cymbal(p.c, p.r, Mat.bronzeMetal, ring * 0.6f, 0.3f)
                    drawCircle(Mat.chromeMetal[1], p.r * 0.09f, p.c); drawCircle(Mat.chromeMetal[0], p.r * 0.04f, p.c - Offset(p.r * 0.02f, p.r * 0.02f))
                    if (hatClosed) drawCircle(C.brass.copy(alpha = 0.0f), 0f, p.c)
                }
                PieceKind.CRASH, PieceKind.RIDE, PieceKind.POYK_CYMBAL -> {
                    val wob = if (ring > 0) sin(fx.now / 28f) * ring * p.r * 0.03f else 0f
                    cymbal(p.c + Offset(wob, 0f), p.r, if (k == PieceKind.RIDE) Mat.brassMetal else Mat.bronzeMetal, ring, if (k == PieceKind.RIDE) 0.27f else 0.22f)
                }
                PieceKind.KICK_PEDAL, PieceKind.HAT_PEDAL -> {
                    val down = (k == PieceKind.HAT_PEDAL && hatClosed) || held.values.any { it.first.kind == k }
                    val r = Rect(p.c.x - p.r, p.c.y - p.h, p.c.x + p.r, p.c.y + p.h)
                    shadowRect(r, 12f, 0.4f, 6f, if (down) 2f else 6f)
                    drawRoundRect(Brush.verticalGradient(if (down) listOf(Color(0xFF34373C), Color(0xFF1C1E21)) else listOf(Color(0xFF5B6068), Color(0xFF2A2D31)), r.top, r.bottom), r.topLeft, r.size, CornerRadius(12f))
                    for (i in 1..4) { val y = r.top + r.height * i / 5f; drawLine(Color.Black.copy(alpha = 0.35f), Offset(r.left + 10f, y), Offset(r.right - 10f, y), 2f) }
                    drawRoundRect(Color.White.copy(alpha = 0.18f), r.topLeft, r.size, CornerRadius(12f), style = Stroke(1.5f))
                    label(labels[k] ?: "", r.center.x, r.center.y, 12.sp.toPx(), Color(0xFFEDE8E0), bold = true, maxWidth = r.width - 12f, shadow = true)
                }
                PieceKind.POYK -> {
                    shell(p.c, p.r, Mat.lacquerRed, Mat.brassMetal, 12)
                    skin(p.c, p.r * 0.86f, Mat.goatSkin)
                    skinHit(fx, k.ordinal, p.c, p.r * 0.86f)
                }
                else -> {
                    val snare = k == PieceKind.SNARE
                    shell(p.c, p.r, if (snare) Mat.chromeMetal[1] to Mat.chromeMetal[2] else kitShell, hw, if (snare) 10 else 8)
                    skin(p.c, p.r * 0.86f, Mat.coatedHead)
                    if (snare) drawCircle(Color.Black.copy(alpha = 0.1f), p.r * 0.8f * 0.86f, p.c, style = Stroke(1.5f))
                    skinHit(fx, k.ordinal, p.c, p.r * 0.86f)
                }
            }
        }
    }
}

private val cymbals = setOf(PieceKind.CRASH, PieceKind.RIDE, PieceKind.HIHAT, PieceKind.POYK_CYMBAL)

/** Drum shell seen from above: lacquer edge, hoop and tension lugs. */
private fun DrawScope.shell(c: Offset, r: Float, lacquer: Pair<Color, Color>, hw: List<Color>, lugs: Int) {
    shadowCircle(c, r, 0.45f)
    drawCircle(metalSweep(c, listOf(lacquer.first, lacquer.second, shade(lacquer.first, 0.3f), lacquer.second, lacquer.first)), r, c)
    for (i in 0 until lugs) {
        val a = i * 2 * PI.toFloat() / lugs + 0.2f
        val pt = polar(c, r * 0.95f, a)
        drawCircle(hw[2], r * 0.055f, pt); drawCircle(hw[0], r * 0.03f, pt - Offset(1f, 1f))
    }
    metalRing(c, r * 0.9f, r * 0.06f, hw)
}

// =============================================================================================
// Darbuka (goblet drum, from above)
// =============================================================================================

object DarbukaLayout {
    fun center(size: Size): Pair<Offset, Float> {
        val land = size.width > size.height * 1.15f
        return if (land) Offset(size.width * 0.42f, size.height / 2) to min(size.width * 0.4f, size.height * 0.47f)
        else Offset(size.width / 2, size.height * 0.44f) to min(size.width * 0.47f, size.height * 0.4f)
    }
    const val DOUM = 0.5f; const val SLAP = 0.74f; const val SKIN = 0.86f

    fun strike(c: Offset, R: Float, p: Offset): Pair<Int, Float>? {
        val d = hypot(p.x - c.x, p.y - c.y) / R
        return when {
            d > 1.06f -> null
            d < DOUM -> 84 to (1f - 0.35f * d / DOUM)
            d < SLAP -> 87 to 0.85f
            p.x >= c.x -> 85 to (0.6f + 0.4f * ((d - SLAP) / (1f - SLAP)).coerceIn(0f, 1f))
            else -> 86 to (0.5f + 0.35f * ((d - SLAP) / (1f - SLAP)).coerceIn(0f, 1f))
        }
    }
}

@Composable
fun DarbukaView(pc: Player, modifier: Modifier = Modifier) {
    var box by remember { mutableStateOf(Size(1f, 1f)) }
    val held = remember { HashMap<Long, Int>() }
    val lDoum = stringResource(R.string.play_doum); val lTek = stringResource(R.string.play_tek)
    val lKa = stringResource(R.string.play_ka); val lSlap = stringResource(R.string.play_slap)
    FxDriver(pc.fx)
    val sz = box
    val land = sz.width > sz.height * 1.15f
    Box(modifier.fillMaxSize()) {
        Canvas(Modifier.fillMaxSize().testTag("stage.darbuka").onSizeChanged { box = Size(it.width.toFloat(), it.height.toFloat()) }.multiTouch(box, onDown = { t ->
            val (c, R) = DarbukaLayout.center(sz)
            val (note, pos) = DarbukaLayout.strike(c, R, t.pos) ?: return@multiTouch
            val v = strikeVelocity(pos, t)
            pc.on(note, v); held[t.id] = note
            pc.fx.hit(1, t.pos, v)
        }, onUp = { t -> held.remove(t.id)?.let { pc.off(it) } })) {
            val (c, R) = DarbukaLayout.center(size)
            val fx = pc.fx; fx.now
            // body flare visible below the head (3/4 hint)
            shadowCircle(c, R * 1.02f, 0.5f, Offset(R * 0.06f, R * 0.14f))
            val bodyM = listOf(Color(0xFFF3F4F6), Color(0xFFB0B5BC), Color(0xFF5E636B), Color(0xFFD9DDE2), Color(0xFF4E525A))
            drawCircle(metalSweep(c, bodyM), R, c)
            // engraved band: eight-point stars and a running line (original pattern)
            drawCircle(Color.Black.copy(alpha = 0.35f), R * 0.965f, c, style = Stroke(1.2f))
            drawCircle(Color.Black.copy(alpha = 0.35f), R * 0.885f, c, style = Stroke(1.2f))
            val n = 16
            for (i in 0 until n) {
                val a = i * 2 * PI.toFloat() / n
                star8(polar(c, R * 0.925f, a), R * 0.03f, Color(0xFF3A3E45).copy(alpha = 0.7f), 1.1f)
                val a2 = a + PI.toFloat() / n
                drawCircle(Color(0xFF3A3E45).copy(alpha = 0.55f), R * 0.008f, polar(c, R * 0.925f, a2))
            }
            skin(c, R * DarbukaLayout.SKIN, Mat.darbukaHead)
            // playing guides, faint like worn spots
            drawCircle(Color(0xFF8C7A5C).copy(alpha = 0.25f), R * DarbukaLayout.DOUM, c, style = Stroke(1.5f, pathEffect = androidx.compose.ui.graphics.PathEffect.dashPathEffect(floatArrayOf(10f, 10f))))
            drawCircle(Color(0xFF8C7A5C).copy(alpha = 0.22f), R * DarbukaLayout.SLAP, c, style = Stroke(1.5f, pathEffect = androidx.compose.ui.graphics.PathEffect.dashPathEffect(floatArrayOf(6f, 12f))))
            drawLine(Color(0xFF8C7A5C).copy(alpha = 0.2f), c + Offset(0f, -R * 0.86f), c + Offset(0f, -R * DarbukaLayout.SLAP), 1.5f)
            drawLine(Color(0xFF8C7A5C).copy(alpha = 0.2f), c + Offset(0f, R * 0.86f), c + Offset(0f, R * DarbukaLayout.SLAP), 1.5f)
            drawCircle(Brush.radialGradient(listOf(Color(0x22000000), Color.Transparent), c, R * 0.4f), R * 0.4f, c)
            val ink = Color(0xFF5A4A33)
            label(lDoum, c.x, c.y, 18.sp.toPx(), ink, bold = true, maxWidth = R * 0.8f)
            label(lSlap, c.x, c.y - R * 0.62f, 13.sp.toPx(), ink.copy(alpha = 0.8f), maxWidth = R * 0.5f)
            label(lTek, c.x + R * 0.8f, c.y, 14.sp.toPx(), ink, bold = true, maxWidth = R * 0.2f)
            label(lKa, c.x - R * 0.8f, c.y, 14.sp.toPx(), ink, bold = true, maxWidth = R * 0.2f)
            skinHit(fx, 1, c, R * DarbukaLayout.SKIN)
        }
        RepeatPad(
            stringResource(R.string.play_roll),
            if (land) Modifier.align(Alignment.CenterEnd).padding(12.dp).width(112.dp).height(112.dp)
            else Modifier.align(Alignment.BottomCenter).padding(10.dp).fillMaxWidth(0.6f).height(64.dp),
            intervalMs = 62L,
        ) { i -> val note = if (i % 2 == 0) 85 else 86; pc.on(note, if (i % 2 == 0) 0.62f else 0.5f, tap = false); pc.off(note) }
    }
}

/** Hold to repeat (drum roll, jingle shake). Real button, 48dp+ by construction of its callers. */
@Composable
fun RepeatPad(label: String, modifier: Modifier, intervalMs: Long, onTick: (Int) -> Unit) {
    var down by remember { mutableStateOf(false) }
    LaunchedEffect(down) {
        var i = 0
        while (down) { onTick(i++); kotlinx.coroutines.delay(intervalMs) }
    }
    Box(modifier.chromeButton(down).testTag("repeat.$label").multiTouch(Unit, onDown = { down = true }, onUp = { down = false }), contentAlignment = Alignment.Center) {
        androidx.compose.material3.Text(label, color = if (down) C.onBrass else C.text, style = androidx.compose.material3.MaterialTheme.typography.titleSmall, maxLines = 1)
    }
}

// =============================================================================================
// Frame drums: riq, daf, bendir, mazhar
// =============================================================================================

enum class Jingles { NONE, ZILS, RINGS, BIG_ZILS }

data class FrameSpec(
    val doum: Int, val tak: Int, val jingle: Int?, val jingles: Jingles,
    val frame: Pair<Color, Color>, val skinTone: Pair<Color, Color>, val translucent: Boolean,
    val snares: Boolean = false, val inlay: Boolean = false, val skinFrac: Float = 0.84f, val sizeFrac: Float = 1f,
)

object FrameDrums {
    val riq = FrameSpec(96, 97, 88, Jingles.ZILS, Mat.walnut, Mat.fishSkin, true, inlay = true, skinFrac = 0.8f, sizeFrac = 0.86f)
    val daf = FrameSpec(98, 99, 100, Jingles.RINGS, Mat.cedar, Mat.goatSkin, false, skinFrac = 0.9f)
    val bendir = FrameSpec(101, 102, null, Jingles.NONE, Mat.maple, Mat.goatSkin, false, snares = true, skinFrac = 0.9f, sizeFrac = 0.95f)
    val mazhar = FrameSpec(103, 104, 104, Jingles.BIG_ZILS, Mat.mahogany, Mat.goatSkin, false, skinFrac = 0.78f)
    /** katem: a deep frame drum without jingles or snares (preset perc.katem, drawn on the bendir's stage) */
    val katem = FrameSpec(114, 115, null, Jingles.NONE, Mat.walnut, Mat.goatSkin, false, skinFrac = 0.92f)

    fun of(id: String) = when (id) {
        "riq" -> riq; "daf" -> daf; "bendir" -> bendir; else -> mazhar
    }

    fun center(size: Size, spec: FrameSpec): Pair<Offset, Float> {
        val land = size.width > size.height * 1.15f
        val r = (if (land) min(size.width * 0.4f, size.height * 0.47f) else min(size.width * 0.47f, size.height * 0.4f)) * spec.sizeFrac
        return (if (land) Offset(size.width * 0.42f, size.height / 2) else Offset(size.width / 2, size.height * 0.44f)) to r
    }

    /** centre = doum, inner edge = tak, the frame with its jingles = jingle (tak on a plain frame). */
    fun strike(spec: FrameSpec, c: Offset, R: Float, p: Offset): Pair<Int, Float>? {
        val d = hypot(p.x - c.x, p.y - c.y) / R
        return when {
            d > 1.05f -> null
            d < spec.skinFrac * 0.58f -> spec.doum to (1f - 0.3f * d / (spec.skinFrac * 0.58f))
            d < spec.skinFrac -> spec.tak to (0.6f + 0.4f * ((d - spec.skinFrac * 0.58f) / (spec.skinFrac * 0.42f)).coerceIn(0f, 1f))
            else -> (spec.jingle ?: spec.tak) to 0.75f
        }
    }
}

@Composable
fun FrameDrumView(pc: Player, id: String, modifier: Modifier = Modifier) {
    val spec = if (pc.track?.presetId == "perc.katem") FrameDrums.katem else FrameDrums.of(id)
    var box by remember { mutableStateOf(Size(1f, 1f)) }
    val held = remember { HashMap<Long, Int>() }
    val lastShake = remember { longArrayOf(0L) }
    val lDoum = stringResource(R.string.play_doum); val lTak = stringResource(R.string.play_tak)
    FxDriver(pc.fx)
    val sz = box
    val land = sz.width > sz.height * 1.15f
    Box(modifier.fillMaxSize()) {
        Canvas(Modifier.fillMaxSize().testTag("stage.$id").onSizeChanged { box = Size(it.width.toFloat(), it.height.toFloat()) }.multiTouch(box to id, onDown = { t ->
            val (c, R) = FrameDrums.center(sz, spec)
            val (note, pos) = FrameDrums.strike(spec, c, R, t.pos) ?: return@multiTouch
            val v = strikeVelocity(pos, t)
            pc.on(note, v); held[t.id] = note
            pc.fx.hit(if (note == spec.jingle) 2 else 1, t.pos, v, if (note == spec.jingle) 900 else 650)
        }, onMove = { t, prev ->
            // shaking: a fast swipe on the frame rattles the jingles
            val j = spec.jingle ?: return@multiTouch
            val (c, R) = FrameDrums.center(sz, spec)
            if (hypot(t.x - c.x, t.y - c.y) < R * spec.skinFrac) return@multiTouch
            val speed = hypot(t.x - prev.x, t.y - prev.y)
            if (speed > 14f && t.time - lastShake[0] > 55) {
                lastShake[0] = t.time
                pc.on(j, (0.35f + speed / 80f).coerceIn(0.35f, 1f), tap = false); pc.off(j)
                pc.fx.hit(2, t.pos, 0.8f, 700)
            }
        }, onUp = { t -> held.remove(t.id)?.let { pc.off(it) } })) {
            val (c, R) = FrameDrums.center(size, spec)
            val fx = pc.fx; fx.now
            val shake = fx.latest(2)?.let { 1f - fx.age(it) } ?: 0f
            shadowCircle(c, R, 0.5f)
            // frame: wood ring with lathe sweep
            drawCircle(metalSweep(c, listOf(spec.frame.first, spec.frame.second, shade(spec.frame.first, 0.2f), spec.frame.second, spec.frame.first)), R, c)
            drawCircle(Color.Black.copy(alpha = 0.3f), R, c, style = Stroke(2f))
            val inner = R * spec.skinFrac
            if (spec.inlay) {
                // mother-of-pearl diamonds between the jingle slots
                for (i in 0 until 20) {
                    val a = (i + 0.5f) * 2 * PI.toFloat() / 20
                    val pt = polar(c, (R + inner) / 2, a)
                    val s = (R - inner) * 0.18f
                    val path = Path().apply { moveTo(pt.x, pt.y - s); lineTo(pt.x + s * 0.6f, pt.y); lineTo(pt.x, pt.y + s); lineTo(pt.x - s * 0.6f, pt.y); close() }
                    drawPath(path, pearl(pt, s))
                }
            }
            when (spec.jingles) {
                Jingles.ZILS, Jingles.BIG_ZILS -> {
                    val slots = if (spec.jingles == Jingles.ZILS) 5 else 6
                    val zr = (R - inner) * (if (spec.jingles == Jingles.ZILS) 0.34f else 0.42f)
                    for (i in 0 until slots) {
                        val a = i * 2 * PI.toFloat() / slots - PI.toFloat() / 2
                        val mid = polar(c, (R + inner) / 2, a)
                        val tang = Offset(-sin(a), cos(a))
                        // slot cut into the frame
                        val half = zr * 2.6f
                        drawLine(Color(0xFF140C07), mid - tang * half, mid + tang * half, zr * 2.1f)
                        for (k in listOf(-1f, 1f)) {
                            val jig = if (shake > 0) sin(fx.now / 18f + i + k) * shake * zr * 0.35f else 0f
                            val zc = mid + tang * (k * zr * 1.15f + jig)
                            drawCircle(metalSweep(zc, Mat.brassMetal), zr, zc)
                            drawCircle(Color.Black.copy(alpha = 0.3f), zr, zc, style = Stroke(1f))
                            drawCircle(Mat.brassMetal[0], zr * 0.28f, zc)
                        }
                        drawLine(Mat.chromeMetal[2], mid - tang * half, mid + tang * half, 1.5f)
                    }
                }
                Jingles.RINGS -> {
                    // chain rings hanging inside the frame
                    val n = 44
                    for (i in 0 until n) {
                        val a = i * 2 * PI.toFloat() / n
                        val jig = if (shake > 0) sin(fx.now / 20f + i * 1.7f) * shake * 3f else 0f
                        val pt = polar(c, inner * 0.965f + jig, a)
                        drawCircle(Mat.chromeMetal[2], inner * 0.035f, pt, style = Stroke(2.4f))
                        drawCircle(Mat.chromeMetal[0].copy(alpha = 0.7f), inner * 0.035f, pt - Offset(0.6f, 0.6f), style = Stroke(1f))
                    }
                }
                Jingles.NONE -> {}
            }
            skin(c, inner * (if (spec.jingles == Jingles.RINGS) 0.93f else 1f), spec.skinTone, spec.translucent)
            if (spec.snares) for (k in listOf(-0.12f, 0.05f, 0.2f)) {
                val y = c.y + inner * k
                val dx = kotlin.math.sqrt((inner * inner - (y - c.y) * (y - c.y)).coerceAtLeast(0f)) * 0.98f
                drawLine(Color(0xFF7A5C3A).copy(alpha = 0.35f), Offset(c.x - dx, y), Offset(c.x + dx, y), 2f)
            }
            if (spec.translucent) {
                // the frame's inner wall seen through a fish-skin head
                drawCircle(Color(0xFF3A2416).copy(alpha = 0.12f), inner * 0.97f, c, style = Stroke(inner * 0.05f))
            }
            val ink = Color(0xFF5A4A33)
            drawCircle(ink.copy(alpha = 0.18f), inner * 0.58f, c, style = Stroke(1.5f, pathEffect = androidx.compose.ui.graphics.PathEffect.dashPathEffect(floatArrayOf(10f, 10f))))
            label(lDoum, c.x, c.y, 18.sp.toPx(), ink, bold = true, maxWidth = inner)
            label(lTak, c.x + inner * 0.79f, c.y, 13.sp.toPx(), ink, bold = true, maxWidth = inner * 0.36f)
            skinHit(fx, 1, c, inner)
        }
        spec.jingle?.let { j ->
            RepeatPad(
                stringResource(R.string.play_shake),
                if (land) Modifier.align(Alignment.CenterEnd).padding(12.dp).width(112.dp).height(112.dp)
                else Modifier.align(Alignment.BottomCenter).padding(10.dp).fillMaxWidth(0.6f).height(64.dp),
                intervalMs = 80L,
            ) { i -> pc.on(j, if (i % 2 == 0) 0.7f else 0.5f, tap = false); pc.off(j); pc.fx.hit(2, Offset.Zero, 0.8f, 500) }
        }
    }
}

// =============================================================================================
// Sagat (finger cymbals), two pairs
// =============================================================================================

object SagatLayout {
    /** (centre, radius, note) for each of the four cymbals: left pair, right pair; upper = open, lower = closed. */
    fun of(size: Size): List<Triple<Offset, Float, Int>> {
        val land = size.width > size.height * 1.15f
        val r = if (land) min(size.width * 0.13f, size.height * 0.21f) else min(size.width * 0.2f, size.height * 0.14f)
        val xs = if (land) listOf(size.width * 0.3f, size.width * 0.62f) else listOf(size.width * 0.28f, size.width * 0.72f)
        val ys = listOf(size.height * 0.3f, size.height * 0.68f)
        return xs.flatMap { x -> listOf(Triple(Offset(x, ys[0]), r, 105), Triple(Offset(x, ys[1]), r, 106)) }
    }
}

@Composable
fun SagatView(pc: Player, modifier: Modifier = Modifier) {
    var box by remember { mutableStateOf(Size(1f, 1f)) }
    val held = remember { HashMap<Long, Int>() }
    val lOpen = stringResource(R.string.play_open); val lClosed = stringResource(R.string.play_closed)
    FxDriver(pc.fx)
    val cyms = SagatLayout.of(box)
    Canvas(modifier.fillMaxSize().testTag("stage.sagat").onSizeChanged { box = Size(it.width.toFloat(), it.height.toFloat()) }.multiTouch(cyms, onDown = { t ->
        val i = cyms.indexOfFirst { (c, r, _) -> hypot(t.x - c.x, t.y - c.y) <= r * 1.15f }
        if (i < 0) return@multiTouch
        val (c, r, note) = cyms[i]
        val v = strikeVelocity(0.6f + 0.4f * (hypot(t.x - c.x, t.y - c.y) / r).coerceIn(0f, 1f), t)
        pc.on(note, v); held[t.id] = note
        pc.fx.hit(10 + i, t.pos, v, if (note == 105) 1200 else 300)
    }, onUp = { t -> held.remove(t.id)?.let { pc.off(it) } })) {
        val fx = pc.fx; fx.now
        cyms.forEachIndexed { i, (c, r, note) ->
            val ring = fx.latest(10 + i)?.let { 1f - fx.age(it) } ?: 0f
            val wob = if (ring > 0 && note == 105) sin(fx.now / 22f) * ring * r * 0.04f else 0f
            // the second cymbal of the pair peeks out behind (open) or is pressed against it (closed)
            val behind = if (note == 105) Offset(r * 0.42f, -r * 0.2f) else Offset(r * 0.12f, r * 0.08f)
            cymbal(c + behind, r * 0.96f, Mat.brassMetal, 0f, 0.3f)
            cymbal(c + Offset(wob, 0f), r, Mat.brassMetal, ring, 0.3f)
            // elastic finger strap through the centre
            drawRoundRect(Color(0xFF7A1E22), c - Offset(r * 0.38f, r * 0.07f), Size(r * 0.76f, r * 0.14f), CornerRadius(r * 0.07f))
            drawRoundRect(Color.White.copy(alpha = 0.18f), c - Offset(r * 0.38f, r * 0.07f), Size(r * 0.76f, r * 0.05f), CornerRadius(r * 0.03f))
            label(if (note == 105) lOpen else lClosed, c.x, c.y + r * 1.32f, 14.sp.toPx(), C.text, bold = true, maxWidth = r * 2f)
        }
    }
}

// =============================================================================================
// Tabl baladi: two heads, heavy beater (doum) and thin stick (tak)
// =============================================================================================

object TablLayout {
    /** left head (doum) and right head (tak) as ellipses: centre, rx, ry */
    fun heads(size: Size): Pair<Rect, Rect> {
        val w = size.width; val h = size.height
        val land = w > h * 1.15f
        val bodyW = if (land) w * 0.56f else w * 0.56f
        val ry = min(h * (if (land) 0.36f else 0.22f), bodyW * 0.45f)
        val rx = ry * 0.42f
        val cy = h * (if (land) 0.5f else 0.42f)
        val cx = w / 2
        return Rect(Offset(cx - bodyW / 2, cy), Size(0f, 0f)).let {
            Rect(cx - bodyW / 2 - rx, cy - ry, cx - bodyW / 2 + rx, cy + ry) to Rect(cx + bodyW / 2 - rx, cy - ry, cx + bodyW / 2 + rx, cy + ry)
        }
    }
    fun inEllipse(r: Rect, p: Offset): Float {
        val dx = (p.x - r.center.x) / (r.width / 2); val dy = (p.y - r.center.y) / (r.height / 2)
        return kotlin.math.sqrt(dx * dx + dy * dy)
    }
}

@Composable
fun TablView(pc: Player, modifier: Modifier = Modifier) {
    var box by remember { mutableStateOf(Size(1f, 1f)) }
    val held = remember { HashMap<Long, Int>() }
    val lDoum = stringResource(R.string.play_doum); val lTak = stringResource(R.string.play_tak)
    FxDriver(pc.fx)
    val (lh, rh) = TablLayout.heads(box)
    Canvas(modifier.fillMaxSize().testTag("stage.tabl").onSizeChanged { box = Size(it.width.toFloat(), it.height.toFloat()) }.multiTouch(lh to rh, onDown = { t ->
        // generous zones: each head plus the half of the shell next to it
        val dl = TablLayout.inEllipse(lh, t.pos); val dr = TablLayout.inEllipse(rh, t.pos)
        val note = when {
            dl <= 1.15f -> 112
            dr <= 1.15f -> 113
            abs(t.y - lh.center.y) < lh.height / 2 && t.x > lh.center.x && t.x < rh.center.x -> if (t.x < (lh.center.x + rh.center.x) / 2) 112 else 113
            else -> return@multiTouch
        }
        val d = if (note == 112) dl else dr
        val v = strikeVelocity(1f - 0.3f * d.coerceIn(0f, 1f), t)
        pc.on(note, v); held[t.id] = note
        pc.fx.hit(note, t.pos, v)
    }, onUp = { t -> held.remove(t.id)?.let { pc.off(it) } })) {
        val fx = pc.fx; fx.now
        val body = Rect(lh.center.x, lh.top, rh.center.x, lh.bottom)
        shadowRect(body.inflate(8f), 24f, 0.5f, 14f, 18f)
        // shell: wood staves under rope tension
        drawRect(Brush.verticalGradient(listOf(Mat.mahogany.second, Mat.mahogany.first, shade(Mat.mahogany.first, 0.25f), Mat.mahogany.first, Mat.mahogany.second), body.top, body.bottom), body.topLeft, body.size)
        val ropes = 9
        for (i in 0..ropes) {
            val x0 = body.left + body.width * i / ropes
            val x1 = body.left + body.width * (i + 0.5f) / ropes
            drawLine(Color(0xFFE6D3A3), Offset(x0, body.top + 4f), Offset(x1, body.bottom - 4f), 3f)
            drawLine(Color(0xFFE6D3A3), Offset(x1, body.bottom - 4f), Offset(x0 + body.width / ropes, body.top + 4f), 3f)
        }
        for ((r, k, name) in listOf(Triple(lh, 112, lDoum), Triple(rh, 113, lTak))) {
            drawOval(Brush.horizontalGradient(listOf(Color(0xFF3A2416), Mat.mahogany.first, Color(0xFF3A2416)), r.left - 8f, r.right + 8f), r.topLeft - Offset(8f, 8f), Size(r.width + 16f, r.height + 16f))
            drawOval(Brush.radialGradient(listOf(shade(Mat.goatSkin.first, 0.1f), Mat.goatSkin.first, Mat.goatSkin.second), r.center - Offset(r.width * 0.15f, r.height * 0.2f), r.height * 0.8f), r.topLeft, r.size)
            drawOval(Color.Black.copy(alpha = 0.2f), r.topLeft, r.size, style = Stroke(3f))
            fx.hits.filter { it.key == k }.forEach { h -> val a = fx.age(h); drawOval(Color.White.copy(alpha = 0.5f * (1 - a)), r.topLeft + Offset(r.width * a * 0.3f, r.height * a * 0.3f), Size(r.width * (1 - 0.6f * a), r.height * (1 - 0.6f * a)), style = Stroke(3f)) }
            label(name, r.center.x, r.bottom + 22.sp.toPx(), 15.sp.toPx(), C.text, bold = true, maxWidth = r.width * 3f)
        }
        // the two sticks resting where they strike
        drawLine(Color(0xFF6B4428), lh.center + Offset(lh.width * 0.25f, lh.height * 0.75f), lh.center - Offset(lh.width * 0.2f, -lh.height * 0.05f), 14f, androidx.compose.ui.graphics.StrokeCap.Round)
        drawCircle(Color(0xFF3A2416), 18f, lh.center - Offset(lh.width * 0.2f, -lh.height * 0.05f))
        drawLine(Color(0xFFC9A26A), rh.center + Offset(-rh.width * 0.2f, rh.height * 0.8f), rh.center + Offset(rh.width * 0.1f, 0f), 4f, androidx.compose.ui.graphics.StrokeCap.Round)
    }
}

// =============================================================================================
// Hand percussion table (world kit): congas, bongos, cajon, tabla, udu, frame drum, tambourine
// =============================================================================================

data class HandDrum(val en: Int, val center: Int, val edge: Int, val tone: Pair<Color, Color>, val skinTone: Pair<Color, Color>, val box: Boolean = false)

object PercussionLayout {
    val drums = listOf(
        HandDrum(R.string.play_conga_low, 64, 64, Mat.walnut, Mat.goatSkin),
        HandDrum(R.string.play_conga_high, 63, 63, Mat.walnut, Mat.goatSkin),
        HandDrum(R.string.play_bongo, 60, 61, Mat.maple, Mat.goatSkin),
        HandDrum(R.string.play_cajon, 93, 94, Mat.spruce, Mat.spruce, box = true),
        HandDrum(R.string.play_tabla, 92, 91, Color(0xFF3B3F45) to Color(0xFF15171A), Color(0xFFE9DDC2) to Color(0xFFBFA77E)),
        HandDrum(R.string.play_udu, 95, 95, Color(0xFFA0522D) to Color(0xFF5C2A12), Color(0xFF8A4424) to Color(0xFF4A1C0A)),
        HandDrum(R.string.play_frame, 89, 90, Mat.cedar, Mat.goatSkin),
        HandDrum(R.string.play_tambourine, 54, 54, Mat.maple, Mat.coatedHead),
    )
    fun cells(size: Size): List<Pair<Offset, Float>> {
        val land = size.width > size.height * 1.15f
        val cols = if (land) 4 else 2; val rows = drums.size / cols
        val cw = size.width / cols; val ch = size.height / rows
        val r = min(cw, ch) * 0.42f
        return drums.indices.map { i -> Offset(cw * (i % cols + 0.5f), ch * (i / cols + 0.47f)) to r }
    }
}

@Composable
fun PercussionView(pc: Player, modifier: Modifier = Modifier) {
    var box by remember { mutableStateOf(Size(1f, 1f)) }
    val held = remember { HashMap<Long, Int>() }
    val names = PercussionLayout.drums.map { stringResource(it.en) }
    FxDriver(pc.fx)
    val cells = PercussionLayout.cells(box)
    Canvas(modifier.fillMaxSize().testTag("stage.percussion").onSizeChanged { box = Size(it.width.toFloat(), it.height.toFloat()) }.multiTouch(cells, onDown = { t ->
        val i = cells.indexOfFirst { (c, r) -> hypot(t.x - c.x, t.y - c.y) <= r * 1.05f }
        if (i < 0) return@multiTouch
        val (c, r) = cells[i]; val d = PercussionLayout.drums[i]
        val dd = hypot(t.x - c.x, t.y - c.y) / r
        val note = if (dd < 0.6f) d.center else d.edge
        val v = strikeVelocity(0.95f - 0.25f * dd, t)
        pc.on(note, v); held[t.id] = note
        pc.fx.hit(20 + i, t.pos, v)
    }, onUp = { t -> held.remove(t.id)?.let { pc.off(it) } })) {
        val fx = pc.fx; fx.now
        cells.forEachIndexed { i, (c, r) ->
            val d = PercussionLayout.drums[i]
            if (d.box) {
                val rect = Rect(c, r * 0.92f)
                shadowRect(rect, 10f, 0.45f, 8f, 8f)
                wood(rect, d.tone, seed = i + 3, radius = 10f)
                drawRoundRect(Color(0xFF2A1A0E), rect.center - Offset(r * 0.18f, -r * 0.2f), Size(r * 0.36f, r * 0.36f), CornerRadius(r * 0.18f))
                drawRoundRect(Color.Black.copy(alpha = 0.35f), rect.topLeft, rect.size, CornerRadius(10f), style = Stroke(2f))
                fx.hits.filter { it.key == 20 + i }.forEach { h -> val a = fx.age(h); drawRoundRect(Color.White.copy(alpha = 0.35f * (1 - a)), rect.topLeft, rect.size, CornerRadius(10f), style = Stroke(6f * (1 - a))) }
            } else if (i == 5) {
                // udu: a clay pot with a side hole
                shadowCircle(c, r, 0.45f)
                drawCircle(Brush.radialGradient(listOf(shade(d.tone.first, 0.2f), d.tone.first, d.tone.second), c - Offset(r * 0.3f, r * 0.35f), r * 1.4f), r, c)
                drawCircle(Color(0xFF1E0A03), r * 0.26f, c)
                drawCircle(Color(0xFFD2875A).copy(alpha = 0.5f), r * 0.26f, c, style = Stroke(3f))
                drawCircle(Color(0xFF1E0A03), r * 0.13f, c + Offset(r * 0.55f, r * 0.35f))
                fx.hits.filter { it.key == 20 + i }.forEach { h -> val a = fx.age(h); drawCircle(Color.White.copy(alpha = 0.3f * (1 - a)), r * (0.3f + 0.7f * a), c, style = Stroke(4f)) }
            } else {
                shadowCircle(c, r, 0.45f)
                drawCircle(metalSweep(c, listOf(d.tone.first, d.tone.second, shade(d.tone.first, 0.25f), d.tone.second, d.tone.first)), r, c)
                if (i == 7) for (k in 0 until 8) { val pt = polar(c, r * 0.93f, k * PI.toFloat() / 4); drawCircle(metalSweep(pt, Mat.chromeMetal), r * 0.09f, pt) }
                else metalRing(c, r * 0.95f, r * 0.05f, Mat.chromeMetal)
                skin(c, r * 0.84f, d.skinTone)
                if (i == 4) drawCircle(Color(0xFF1A1A1A), r * 0.3f, c)   // tabla syahi
                skinHit(fx, 20 + i, c, r * 0.84f)
            }
            label(names[i], c.x, c.y + r * 1.12f, 13.sp.toPx(), C.text, bold = true, maxWidth = r * 2.2f)
        }
    }
}

// =============================================================================================
// Percussion pads (the fast view) with the instrument's own sounds
// =============================================================================================

data class PadSound(val note: Int, val label: Int)

object PercussionPads {
    fun of(id: String): List<PadSound> = when (id) {
        "darbuka" -> listOf(PadSound(84, R.string.play_doum), PadSound(85, R.string.play_tek), PadSound(86, R.string.play_ka),
            PadSound(87, R.string.play_slap), PadSound(108, R.string.play_pop), PadSound(107, R.string.play_roll))
        "riq" -> listOf(PadSound(96, R.string.play_doum), PadSound(97, R.string.play_tak), PadSound(88, R.string.play_jingle),
            PadSound(116, R.string.play_tik), PadSound(117, R.string.play_shake))
        "daf" -> listOf(PadSound(98, R.string.play_doum), PadSound(99, R.string.play_tak), PadSound(100, R.string.play_jingle))
        "bendir" -> listOf(PadSound(101, R.string.play_doum), PadSound(102, R.string.play_tak))
        "mazhar" -> listOf(PadSound(103, R.string.play_doum), PadSound(104, R.string.play_jingle))
        "sagat" -> listOf(PadSound(105, R.string.play_open), PadSound(106, R.string.play_closed))
        "tabl" -> listOf(PadSound(112, R.string.play_doum), PadSound(113, R.string.play_tak), PadSound(111, R.string.play_doholla))
        "drumkit.wedding" -> listOf(PadSound(36, R.string.play_kick), PadSound(38, R.string.play_snare), PadSound(37, R.string.play_rim),
            PadSound(39, R.string.play_clap), PadSound(42, R.string.play_hat_closed), PadSound(46, R.string.play_hat_open),
            PadSound(109, R.string.play_poyk), PadSound(110, R.string.play_poyk_cymbal), PadSound(43, R.string.play_floor_tom),
            PadSound(49, R.string.play_crash), PadSound(51, R.string.play_ride), PadSound(54, R.string.play_tambourine),
            PadSound(84, R.string.play_darbuka_doum), PadSound(85, R.string.play_darbuka_tek), PadSound(88, R.string.play_riq), PadSound(56, R.string.play_cowbell))
        "percussion" -> PercussionLayout.drums.flatMap { listOf(PadSound(it.center, it.en)) } +
            listOf(PadSound(84, R.string.play_darbuka_doum), PadSound(85, R.string.play_darbuka_tek), PadSound(88, R.string.play_riq),
                PadSound(70, R.string.play_shaker), PadSound(94, R.string.play_cajon_slap), PadSound(90, R.string.play_frame_high),
                PadSound(91, R.string.play_tabla_na), PadSound(56, R.string.play_cowbell))
        else -> listOf(PadSound(36, R.string.play_kick), PadSound(38, R.string.play_snare), PadSound(37, R.string.play_rim),
            PadSound(39, R.string.play_clap), PadSound(42, R.string.play_hat_closed), PadSound(46, R.string.play_hat_open),
            PadSound(44, R.string.play_hat_pedal), PadSound(50, R.string.play_tom_high), PadSound(47, R.string.play_tom_mid),
            PadSound(43, R.string.play_floor_tom), PadSound(49, R.string.play_crash), PadSound(51, R.string.play_ride),
            PadSound(53, R.string.play_bell), PadSound(54, R.string.play_tambourine), PadSound(56, R.string.play_cowbell), PadSound(70, R.string.play_shaker))
    }

    fun grid(n: Int, size: Size): Pair<Int, Int> {
        val land = size.width > size.height * 1.15f
        val cols = when {
            n <= 2 -> 2
            n <= 3 -> 3
            n <= 6 -> if (land) 3 else 2
            else -> 4
        }
        return cols to (n + cols - 1) / cols
    }
}

@Composable
fun PercussionPadsView(pc: Player, id: String, modifier: Modifier = Modifier) {
    val pads = PercussionPads.of(id)
    val names = pads.map { stringResource(it.label) }
    PadGrid(pc, "pads.$id", pads.mapIndexed { i, p -> p.note to names[i] }, modifier)
}

/** Chrome-styled press surface for hold buttons. */
fun Modifier.chromeButton(down: Boolean): Modifier = this
    .then(Modifier.defaultMinSize(48.dp, 48.dp))
    .then(androidx.compose.ui.Modifier.drawBehindButton(down))

private fun Modifier.drawBehindButton(down: Boolean): Modifier = this.then(
    Modifier.drawBehindCompat { size ->
        val r = CornerRadius(14.dp.toPx())
        if (!down) shadowRect(Rect(Offset.Zero, size), 14.dp.toPx(), if (C.isDark) 0.45f else 0.15f, 4f, 3f)
        drawRoundRect(if (down) Brush.verticalGradient(listOf(C.brass, shade(C.brass, -0.15f))) else C.panel, Offset.Zero, size, r)
        drawRoundRect(C.rim, Offset.Zero, size, r, style = Stroke(1.5f))
    }
)

fun Modifier.drawBehindCompat(block: DrawScope.(Size) -> Unit): Modifier = this.drawBehind { block(size) }

@Suppress("unused") private fun angle(c: Offset, p: Offset) = atan2(p.y - c.y, p.x - c.x)
@Suppress("unused") private val keepCos = cos(0f)
@Suppress("unused") private val keepPaint = Paint.Align.LEFT
