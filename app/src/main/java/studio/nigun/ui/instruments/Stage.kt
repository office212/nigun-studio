package studio.nigun.ui.instruments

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
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.sin
import studio.nigun.R
import studio.nigun.audio.TrackParam
import studio.nigun.instruments.Family
import studio.nigun.instruments.InstrumentIds
import studio.nigun.instruments.Kind
import studio.nigun.instruments.Presets
import studio.nigun.model.Track
import studio.nigun.model.TrackType
import studio.nigun.ui.theme.C

object Stage {
    private val percussion = setOf(InstrumentIds.DRUMKIT, InstrumentIds.WEDDING_DRUMS, InstrumentIds.DARBUKA, InstrumentIds.RIQ, InstrumentIds.DAF,
        InstrumentIds.BENDIR, InstrumentIds.MAZHAR, InstrumentIds.SAGAT, InstrumentIds.TABL, InstrumentIds.PERCUSSION)

    /** The instrument a track is: its preset's identity, else derived from the engine kind. */
    fun instrumentFor(track: Track): String {
        Presets.byId(track.presetId)?.let { return it.instrumentId }
        val kind = track.param(TrackParam.KIND).toInt()
        return if (track.type == TrackType.DRUMS) InstrumentIds.DRUMKIT else InstrumentIds.forKind(kind, Family.SYNTH)
    }

    fun isPercussion(id: String) = id in percussion || id.startsWith("drumkit")
    /** Ids that have a drawn instrument (everything except the sampler, which is pads and keys only). */
    fun hasInstrument(id: String) = id != InstrumentIds.SAMPLER

    /** every id this stage draws, for tests and screenshots */
    val drawn = listOf("piano", "epiano", "harpsichord", "synth", "mallets", "organ.tonewheel", "organ.church", "accordion",
        "guitar", "bass", "bouzouki", "saz", "buzuq", "oud", "qanun", "santur", "harp", "violin", "violin.arabic", "cello", "rebab",
        "ney", "kawala", "mizmar", "clarinet", "flute", "sax", "trumpet",
        "drumkit", "drumkit.wedding", "darbuka", "riq", "daf", "bendir", "mazhar", "sagat", "tabl", "percussion")
}

/** The drawn instrument for [id]. */
@Composable
fun InstrumentView(pc: Player, id: String, modifier: Modifier = Modifier) {
    val presetId = pc.track?.presetId ?: ""
    when (id) {
        "piano", "voice" -> PianoView(pc, KeyStyle.PIANO, modifier)
        "epiano" -> PianoView(pc, KeyStyle.EPIANO, modifier)
        "harpsichord" -> PianoView(pc, KeyStyle.HARPSICHORD, modifier)
        "mallets" -> MalletsView(pc, metal = listOf("vibes", "bell", "steel", "glass", "musicbox").any { presetId.contains(it) }, modifier)
        "organ.tonewheel", "organ.combo" -> TonewheelOrganView(pc, modifier)
        "organ.church" -> ChurchOrganView(pc, modifier)
        "accordion" -> AccordionView(pc, modifier)
        "guitar", "bass", "bouzouki", "saz", "buzuq", "oud" -> NeckView(pc, Necks.of(id), modifier)
        "violin", "violin.arabic", "cello", "rebab" -> BowedView(pc, Necks.of(id), modifier)
        "qanun" -> StringBoardView(pc, BoardStyle.QANUN, modifier)
        "santur" -> StringBoardView(pc, BoardStyle.SANTUR, modifier)
        "harp" -> StringBoardView(pc, BoardStyle.HARP, modifier)
        "ney", "kawala", "mizmar", "clarinet", "flute", "sax", "trumpet" -> WindView(pc, Winds.of(id), modifier)
        "brass" -> WindView(pc, Winds.of("trumpet"), modifier)
        "drumkit" -> DrumKitView(pc, wedding = false, modifier)
        "drumkit.wedding" -> DrumKitView(pc, wedding = true, modifier)
        "darbuka" -> DarbukaView(pc, modifier)
        "riq", "daf", "bendir", "mazhar" -> FrameDrumView(pc, id, modifier)
        "sagat" -> SagatView(pc, modifier)
        "tabl" -> TablView(pc, modifier)
        "percussion" -> PercussionView(pc, modifier)
        else -> if (Stage.isPercussion(id)) DrumKitView(pc, false, modifier) else PianoView(pc, KeyStyle.SYNTH, modifier)
    }
}

/** The fast view: pads with the instrument's own sounds, or scale pads over a keyboard. */
@Composable
fun PadsAndKeys(pc: Player, id: String, modifier: Modifier = Modifier) {
    val t = pc.track
    when {
        Stage.isPercussion(id) -> PercussionPadsView(pc, id, modifier)
        t != null && t.param(TrackParam.KIND).toInt() == Kind.SAMPLER && t.param(TrackParam.K5) > 0.5f ->
            PadGrid(pc, "pads.slices", (0 until 16).map { (36 + it) to "${it + 1}" }, modifier)
        else -> ScaleKeysView(pc, modifier)
    }
}

/**
 * The instrument area: the drawn instrument or the pads and keys (choice saved per instrument),
 * with the ornament column beside melodic instruments. Instruments are always drawn left-to-right,
 * like the real thing, even when the interface is in Hebrew.
 */
@Composable
fun InstrumentStage(pc: Player, id: String, padsView: Boolean, modifier: Modifier = Modifier) {
    val melodic = !Stage.isPercussion(id)
    BoxWithConstraints(modifier.fillMaxSize()) {
        val landscape = maxWidth > maxHeight * 1.15f
        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
            Row(Modifier.fillMaxSize()) {
                if (melodic) OrnamentColumn(pc, Modifier.width(if (landscape) 76.dp else 64.dp).fillMaxHeight())
                Box(Modifier.weight(1f).fillMaxHeight().padding(start = if (melodic) 6.dp else 0.dp)) {
                    if (padsView || !Stage.hasInstrument(id)) PadsAndKeys(pc, id) else InstrumentView(pc, id)
                }
            }
        }
    }
}

// =============================================================================================
// Ornaments: trill, vibrato, slide, sustain — for the other hand
// =============================================================================================

@Composable
fun OrnamentColumn(pc: Player, modifier: Modifier = Modifier) {
    val trill = stringResource(R.string.play_trill); val vib = stringResource(R.string.play_vibrato)
    val slide = stringResource(R.string.play_slide); val sus = stringResource(R.string.sustain)
    var trillDown by remember { mutableStateOf(false) }
    var vibDown by remember { mutableStateOf(false) }
    DisposableEffect(Unit) { onDispose { pc.trillHeld = false; pc.sink.trill(0f); pc.sink.vibrato(0f) } }
    Column(modifier.testTag("ornaments"), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        OrnamentButton(trill, trillDown, Modifier.weight(1f).fillMaxWidth(), glyph = OrnGlyph.TRILL,
            sub = if (trillDown) fmtInterval(pc.trillNow) else fmtInterval(pc.trillInterval(pc.lastNote)),
            onDown = { trillDown = true; pc.trillHeld = true; pc.trillNow = pc.trillInterval(pc.lastNote); pc.sink.trill(pc.trillNow) },
            onUp = { trillDown = false; pc.trillHeld = false; pc.sink.trill(0f) })
        OrnamentButton(vib, vibDown, Modifier.weight(1f).fillMaxWidth(), glyph = OrnGlyph.VIBRATO,
            onDown = { t -> vibDown = true; pc.sink.vibrato(if (t.stylus) 0.2f + 0.3f * t.pressure else 0.35f) },
            onMove = { t, h -> pc.sink.vibrato((0.25f + 0.25f * (1f - (t.y / h).coerceIn(0f, 1f))).coerceIn(0.25f, 0.5f)) },
            onUp = { vibDown = false; pc.sink.vibrato(0f) })
        OrnamentButton(slide, pc.slideOn, Modifier.weight(1f).fillMaxWidth(), glyph = OrnGlyph.SLIDE, toggle = true,
            onDown = {}, onUp = { pc.slideOn = !pc.slideOn; pc.sink.slide(if (pc.slideOn) 0.12f else 0f) })
        OrnamentButton(sus, pc.sustainOn, Modifier.weight(1f).fillMaxWidth(), glyph = OrnGlyph.SUSTAIN, toggle = true,
            onDown = {}, onUp = { pc.sustainOn = !pc.sustainOn; pc.sink.sustain(pc.sustainOn) })
    }
}

/** "+1½" style interval readout: quarter tones shown as halves of a semitone. */
fun fmtInterval(semis: Float): String {
    val q = Math.round(semis * 2)
    val whole = q / 2
    return "+" + (if (whole > 0 || q % 2 == 0) "$whole" else "") + (if (q % 2 != 0) "½" else "")
}

enum class OrnGlyph { TRILL, VIBRATO, SLIDE, SUSTAIN }

@Composable
fun OrnamentButton(
    label: String, on: Boolean, modifier: Modifier, glyph: OrnGlyph, toggle: Boolean = false, sub: String? = null,
    onDown: (Tp) -> Unit, onMove: (Tp, Float) -> Unit = { _, _ -> }, onUp: () -> Unit,
) {
    var h by remember { mutableFloatStateOf(1f) }
    Box(
        modifier.defaultMinSize(56.dp, 52.dp).testTag("orn.$glyph")
            .semantics { role = if (toggle) Role.Switch else Role.Button; contentDescription = label; stateDescription = if (on) "on" else "off" }
            .drawBehind {
                h = size.height
                val r = CornerRadius(14.dp.toPx())
                if (!on) shadowRect(androidx.compose.ui.geometry.Rect(Offset.Zero, size), 14.dp.toPx(), if (C.isDark) 0.4f else 0.12f, 3f, 3f)
                drawRoundRect(if (on) Brush.verticalGradient(listOf(C.brass, shade(C.brass, -0.18f))) else C.panel, Offset.Zero, size, r)
                drawRoundRect(C.rim, Offset.Zero, size, r, style = Stroke(1.5f))
                // the glyph in the space above the label (and the second line, when there is one), never over them
                val textH = (if (sub != null) 36.dp else 22.dp).toPx()
                val free = (size.height - textH).coerceAtLeast(size.height * 0.3f)
                ornGlyph(glyph, Offset(size.width / 2, free * 0.55f), minOf(size.minDimension * 0.22f, free * 0.36f), if (on) C.onBrass else C.text)
            }
            .multiTouch(Unit, onDown = onDown, onMove = { t, _ -> onMove(t, h) }, onUp = { onUp() }),
        contentAlignment = Alignment.BottomCenter,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(bottom = 6.dp, start = 2.dp, end = 2.dp)) {
            Text(label, color = if (on) C.onBrass else C.text, style = MaterialTheme.typography.labelMedium, maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center)
            if (sub != null) Text(sub, color = if (on) C.onBrass else C.text2, style = MaterialTheme.typography.labelSmall, maxLines = 1)
        }
    }
}

private fun DrawScope.ornGlyph(g: OrnGlyph, c: Offset, r: Float, col: Color) {
    val w = 2.2f * density
    when (g) {
        OrnGlyph.TRILL -> {
            // two alternating notes
            drawCircle(col, r * 0.32f, c + Offset(-r * 0.55f, r * 0.25f))
            drawCircle(col, r * 0.32f, c + Offset(r * 0.55f, -r * 0.25f))
            drawLine(col, c + Offset(-r * 0.25f, r * 0.25f), c + Offset(-r * 0.25f, -r * 0.9f), w)
            drawLine(col, c + Offset(r * 0.85f, -r * 0.25f), c + Offset(r * 0.85f, -r * 1.1f), w)
        }
        OrnGlyph.VIBRATO -> {
            val p = Path()
            for (i in 0..40) { val t = i / 40f; val x = c.x - r + 2 * r * t; val y = c.y + sin(t * 4 * PI).toFloat() * r * 0.35f; if (i == 0) p.moveTo(x, y) else p.lineTo(x, y) }
            drawPath(p, col, style = Stroke(w, cap = StrokeCap.Round))
        }
        OrnGlyph.SLIDE -> {
            val p = Path().apply { moveTo(c.x - r, c.y + r * 0.5f); cubicTo(c.x - r * 0.2f, c.y + r * 0.5f, c.x + r * 0.2f, c.y - r * 0.5f, c.x + r, c.y - r * 0.5f) }
            drawPath(p, col, style = Stroke(w, cap = StrokeCap.Round))
            drawCircle(col, r * 0.2f, Offset(c.x - r, c.y + r * 0.5f)); drawCircle(col, r * 0.2f, Offset(c.x + r, c.y - r * 0.5f))
        }
        OrnGlyph.SUSTAIN -> {
            drawRoundRect(col, c - Offset(r * 0.9f, r * 0.2f), Size(r * 1.8f, r * 0.5f), CornerRadius(r * 0.2f))
            drawLine(col, c + Offset(-r * 0.6f, -r * 0.2f), c + Offset(-r * 0.6f, -r * 0.8f), w)
        }
    }
}

/** Generic pad grid (sampler slices and similar). */
@Composable
fun PadGrid(pc: Player, tag: String, pads: List<Pair<Int, String>>, modifier: Modifier = Modifier) {
    var box by remember { mutableStateOf(Size(1f, 1f)) }
    val held = remember { mutableStateMapOf<Long, Int>() }
    val color = C.trackColor(pc.track?.color ?: 0)
    Canvas(modifier.fillMaxSize().testTag(tag).then(Modifier.onSizeChangedCompat { box = it }).multiTouch(box, onDown = { t ->
        val (cols, rows) = PercussionPads.grid(pads.size, box)
        val cw = box.width / cols; val ch = box.height / rows
        val i = (t.y / ch).toInt().coerceIn(0, rows - 1) * cols + (t.x / cw).toInt().coerceIn(0, cols - 1)
        if (i >= pads.size) return@multiTouch
        pc.on(pads[i].first, strikeVelocity(0.35f + 0.65f * ((t.y % ch) / ch), t)); held[t.id] = i
    }, onUp = { t -> held.remove(t.id)?.let { pc.off(pads[it].first) } })) {
        val (cols, rows) = PercussionPads.grid(pads.size, size)
        val cw = size.width / cols; val ch = size.height / rows
        pads.forEachIndexed { i, (_, name) ->
            val x = (i % cols) * cw; val y = (i / cols) * ch
            val on = i in held.values
            val r = androidx.compose.ui.geometry.Rect(x + 5f, y + 5f, x + cw - 5f, y + ch - 5f)
            drawRoundRect(Brush.verticalGradient(if (on) listOf(color, shade(color, -0.25f)) else listOf(Color(C.colors.panelTop), Color(C.colors.panelBottom)), r.top, r.bottom), r.topLeft, r.size, CornerRadius(16f))
            drawRoundRect(color.copy(alpha = 0.7f), r.topLeft, Size(r.width, 6f), CornerRadius(3f))
            drawRoundRect(C.rim, r.topLeft, r.size, CornerRadius(16f), style = Stroke(1.5f))
            label(name, r.center.x, r.center.y, 15f * density, if (on) C.onTrack else C.text, bold = true, maxWidth = r.width - 16f)
        }
    }
}

fun Modifier.onSizeChangedCompat(f: (Size) -> Unit) = this.onSizeChanged { f(Size(it.width.toFloat(), it.height.toFloat())) }
