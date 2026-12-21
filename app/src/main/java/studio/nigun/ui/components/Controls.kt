package studio.nigun.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import studio.nigun.ui.theme.C
import studio.nigun.ui.theme.NumberStyle

/** Panel surface with soft top light and a hairline highlight. */
fun Modifier.panel(radius: Dp = studio.nigun.ui.theme.Dim.rMedium, pressed: Boolean = false) = this
    .clip(RoundedCornerShape(radius))
    .background(if (pressed) C.panelPressed else C.panel)
    .border(1.dp, Brush.verticalGradient(listOf(C.rim, C.rimLow)), RoundedCornerShape(radius))

/** Square or wide button, 48dp minimum, with an optional glyph and label. */
@Composable
fun StudioButton(
    modifier: Modifier = Modifier,
    glyph: Glyph? = null,
    label: String? = null,
    active: Boolean = false,
    activeColor: Color = C.brass,
    enabled: Boolean = true,
    description: String? = label,
    /** Mirror the glyph in right-to-left layouts (direction arrows). */
    mirrorInRtl: Boolean = false,
    onClick: () -> Unit,
) {
    val rtl = androidx.compose.ui.platform.LocalLayoutDirection.current == androidx.compose.ui.unit.LayoutDirection.Rtl
    val src = remember { MutableInteractionSource() }
    val pressed by src.collectIsPressedAsState()
    val fg = when { !enabled -> C.text3; active -> if (activeColor == C.brass) C.onBrass else C.bg; else -> C.text }
    Row(
        modifier
            .defaultMinSize(48.dp, 48.dp)
            .clip(studio.nigun.ui.theme.Shapes.medium)
            .then(if (active) Modifier.background(Brush.verticalGradient(listOf(activeColor, activeColor.copy(alpha = 0.85f)))) else Modifier.panel(studio.nigun.ui.theme.Dim.rMedium, pressed))
            .clickable(src, null, enabled = enabled, role = Role.Button, onClick = onClick)
            .semantics { if (description != null) contentDescription = description; if (active) stateDescription = "on" }
            .padding(horizontal = if (label != null) 12.dp else 0.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        if (glyph != null) GlyphIcon(glyph, fg, Modifier.then(if (mirrorInRtl && rtl) Modifier.graphicsLayer(scaleX = -1f) else Modifier), size = 22.dp)
        if (glyph != null && label != null) Spacer(Modifier.width(8.dp))
        if (label != null) FitText(label, color = fg, style = MaterialTheme.typography.labelLarge)
    }
}

/** Segmented single choice. */
@Composable
fun <T> Segmented(options: List<Pair<T, String>>, selected: T, modifier: Modifier = Modifier, onSelect: (T) -> Unit) {
    val dark = C.colors.dark
    val trough = if (dark) Modifier.background(C.well) else Modifier.background(C.surface3).border(1.dp, C.outline.copy(alpha = 0.5f), studio.nigun.ui.theme.Shapes.medium)
    Row(modifier.clip(studio.nigun.ui.theme.Shapes.medium).then(trough).padding(3.dp), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
        options.forEach { (v, label) ->
            val on = v == selected
            Box(
                Modifier.weight(1f).heightIn(min = 44.dp).clip(studio.nigun.ui.theme.Shapes.small)
                    .background(if (on) (if (dark) C.surface3 else C.surface) else Color.Transparent)
                    .clickable(role = Role.RadioButton) { onSelect(v) }
                    .semantics { stateDescription = if (on) "selected" else "" }
                    .padding(horizontal = 6.dp),
                contentAlignment = Alignment.Center,
            ) { Text(label, color = if (on) C.brass else C.text2, style = MaterialTheme.typography.labelMedium, maxLines = 2, textAlign = TextAlign.Center) }
        }
    }
}

/**
 * Rotary knob: drag up/down (fine with long travel), double-tap resets. Shows its value.
 * `format` renders the value for the label and for TalkBack.
 */
@Composable
fun Knob(
    label: String, value: Float, min: Float, max: Float, default: Float,
    modifier: Modifier = Modifier, size: Dp = 56.dp, log: Boolean = false, color: Color = C.brass,
    format: (Float) -> String = { String.format("%.2f", it) },
    onStart: () -> Unit = {}, onEnd: () -> Unit = {}, onChange: (Float) -> Unit,
) {
    fun toNorm(v: Float): Float = if (log && min > 0f) (Math.log((v / min).toDouble()) / Math.log((max / min).toDouble())).toFloat() else (v - min) / (max - min)
    fun fromNorm(n: Float): Float = if (log && min > 0f) (min * Math.pow((max / min).toDouble(), n.toDouble())).toFloat() else min + n * (max - min)
    val cur by rememberUpdatedState(value)
    Column(modifier.width(size + 20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Canvas(
            Modifier.size(size)
                .semantics {
                    contentDescription = label
                    stateDescription = format(value)
                    progressBarRangeInfo = ProgressBarRangeInfo(toNorm(value).coerceIn(0f, 1f), 0f..1f)
                    setProgress { t -> onChange(fromNorm(t.coerceIn(0f, 1f))); true }
                }
                .pointerInput(min, max, log) {
                    detectTapGestures(onDoubleTap = { onStart(); onChange(default); onEnd() })
                }
                .pointerInput(min, max, log) {
                    var n = 0f
                    detectDragGestures(
                        onDragStart = { n = toNorm(cur).coerceIn(0f, 1f); onStart() },
                        onDragEnd = onEnd, onDragCancel = onEnd,
                    ) { ch, d ->
                        ch.consume()
                        n = (n + (-d.y + d.x * 0.3f) / (size.toPx() * 3.2f)).coerceIn(0f, 1f)
                        onChange(fromNorm(n))
                    }
                }
        ) {
            val r = this.size.minDimension / 2f
            val c = Offset(this.size.width / 2, this.size.height / 2)
            val start = 135f
            val sweep = 270f
            val n = toNorm(value).coerceIn(0f, 1f)
            drawArc(C.surface3, start, sweep, false, Offset(c.x - r + 4, c.y - r + 4), Size(2 * r - 8, 2 * r - 8), style = Stroke(5f, cap = StrokeCap.Round))
            drawArc(color, start, sweep * n, false, Offset(c.x - r + 4, c.y - r + 4), Size(2 * r - 8, 2 * r - 8), style = Stroke(5f, cap = StrokeCap.Round))
            drawCircle(Brush.verticalGradient(listOf(C.knobTop, C.knobBottom), c.y - r, c.y + r), r * 0.68f, c)
            drawCircle(C.rim, r * 0.68f, c, style = Stroke(1.2f))
            val a = (start + sweep * n) * PI / 180.0
            drawLine(C.text, Offset(c.x + (r * 0.2f * cos(a)).toFloat(), c.y + (r * 0.2f * sin(a)).toFloat()),
                Offset(c.x + (r * 0.58f * cos(a)).toFloat(), c.y + (r * 0.58f * sin(a)).toFloat()), 4f, StrokeCap.Round)
        }
        Text(format(value), style = NumberStyle.copy(fontSize = 12.sp), color = C.text, maxLines = 1)
        Text(label, style = MaterialTheme.typography.labelSmall, color = C.text2, maxLines = 2, textAlign = TextAlign.Center, overflow = TextOverflow.Ellipsis)
    }
}

/** Vertical fader in dB with a 0 dB detent feel. */
@Composable
fun Fader(
    valueDb: Float, modifier: Modifier = Modifier, minDb: Float = -60f, maxDb: Float = 6f, description: String = "Volume",
    onStart: () -> Unit = {}, onEnd: () -> Unit = {}, onChange: (Float) -> Unit,
) {
    // perceptual mapping: more travel near 0 dB
    fun toPos(db: Float): Float = Math.pow(((db - minDb) / (maxDb - minDb)).coerceIn(0f, 1f).toDouble(), 2.0).toFloat()
    fun fromPos(p: Float): Float = minDb + Math.sqrt(p.coerceIn(0f, 1f).toDouble()).toFloat() * (maxDb - minDb)
    val cur by rememberUpdatedState(valueDb)
    Canvas(
        modifier.widthIn(min = 48.dp)
            .semantics {
                contentDescription = description
                stateDescription = String.format("%.1f dB", valueDb)
                progressBarRangeInfo = ProgressBarRangeInfo(toPos(valueDb), 0f..1f)
                setProgress { t -> onChange(fromPos(t)); true }
            }
            .pointerInput(Unit) { detectTapGestures(onDoubleTap = { onStart(); onChange(0f); onEnd() }) }
            .pointerInput(Unit) {
                var p = 0f
                detectDragGestures(onDragStart = { p = toPos(cur); onStart() }, onDragEnd = onEnd, onDragCancel = onEnd) { ch, d ->
                    ch.consume()
                    p = (p - d.y / (size.height * 0.9f)).coerceIn(0f, 1f)
                    var db = fromPos(p)
                    if (kotlin.math.abs(db) < 0.4f) db = 0f
                    onChange(db)
                }
            }
    ) {
        val w = size.width
        val track = 6f
        val top = 14f; val bot = size.height - 14f
        drawRoundRect(C.well, Offset(w / 2 - track / 2, top), Size(track, bot - top), androidx.compose.ui.geometry.CornerRadius(3f))
        // scale marks
        for (db in listOf(6f, 0f, -6f, -12f, -24f, -40f)) {
            val y = bot - toPos(db) * (bot - top)
            drawLine(if (db == 0f) C.text2 else C.outline, Offset(w / 2 + 9f, y), Offset(w / 2 + (if (db == 0f) 20f else 15f), y), 2f)
        }
        val y = bot - toPos(valueDb) * (bot - top)
        drawRoundRect(Brush.verticalGradient(listOf(C.knobTop, C.knobBottom), y - 14f, y + 14f),
            Offset(w / 2 - 18f, y - 14f), Size(36f, 28f), androidx.compose.ui.geometry.CornerRadius(5f))
        drawLine(C.brass, Offset(w / 2 - 14f, y), Offset(w / 2 + 14f, y), 3f)
    }
}

/** Peak meter with green / yellow / red zones and a hold line. `peak` is linear. */
@Composable
fun Meter(peakL: Float, peakR: Float, modifier: Modifier = Modifier) {
    Canvas(modifier.width(14.dp)) {
        fun h(v: Float): Float {
            val db = if (v <= 1e-5f) -60f else 20f * kotlin.math.log10(v)
            return ((db + 60f) / 66f).coerceIn(0f, 1f)
        }
        val bw = size.width / 2f - 1f
        listOf(peakL, peakR).forEachIndexed { i, v ->
            val x = i * (bw + 2f)
            drawRect(C.well, Offset(x, 0f), Size(bw, size.height))
            val level = h(v) * size.height
            val yellow = h(0.5f) * size.height; val red = h(0.89f) * size.height
            drawRect(C.sage, Offset(x, size.height - minOf(level, yellow)), Size(bw, minOf(level, yellow)))
            if (level > yellow) drawRect(C.warn, Offset(x, size.height - minOf(level, red)), Size(bw, minOf(level, red) - yellow))
            if (level > red) drawRect(C.record, Offset(x, size.height - level), Size(bw, level - red))
        }
    }
}

@Composable
fun SectionTitle(text: String, modifier: Modifier = Modifier) {
    Text(text.uppercase(), modifier.padding(top = 14.dp, bottom = 6.dp), color = C.text2, style = MaterialTheme.typography.labelMedium, letterSpacing = 1.2.sp)
}

/** Labelled horizontal slider with value readout, 48dp tall. */
@Composable
fun ValueSlider(
    label: String, value: Float, min: Float, max: Float, modifier: Modifier = Modifier,
    format: (Float) -> String = { String.format("%.2f", it) }, onStart: () -> Unit = {}, onEnd: () -> Unit = {}, onChange: (Float) -> Unit,
) {
    val cur by rememberUpdatedState(value)
    Row(modifier.heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.width(110.dp), color = C.text2, style = MaterialTheme.typography.bodySmall, maxLines = 2)
        Canvas(
            Modifier.weight(1f).height(44.dp)
                .semantics {
                    contentDescription = label; stateDescription = format(value)
                    progressBarRangeInfo = ProgressBarRangeInfo((value - min) / (max - min), 0f..1f)
                    setProgress { t -> onChange(min + t * (max - min)); true }
                }
                .pointerInput(min, max) {
                    detectTapGestures { o -> onStart(); onChange(min + (o.x / size.width).coerceIn(0f, 1f) * (max - min)); onEnd() }
                }
                .pointerInput(min, max) {
                    detectDragGestures(onDragStart = { onStart() }, onDragEnd = onEnd, onDragCancel = onEnd) { ch, _ ->
                        ch.consume(); onChange(min + (ch.position.x / size.width).coerceIn(0f, 1f) * (max - min))
                    }
                }
        ) {
            val n = ((cur - min) / (max - min)).coerceIn(0f, 1f)
            val y = size.height / 2
            drawLine(C.surface3, Offset(0f, y), Offset(size.width, y), 6f, StrokeCap.Round)
            drawLine(C.brass, Offset(0f, y), Offset(size.width * n, y), 6f, StrokeCap.Round)
            drawCircle(C.text, 11f, Offset(size.width * n, y))
        }
        Text(format(value), Modifier.width(64.dp), style = NumberStyle.copy(fontSize = 13.sp), color = C.text, textAlign = TextAlign.End, maxLines = 1)
    }
}

@Composable
fun Pill(text: String, color: Color = C.text2, modifier: Modifier = Modifier) {
    Text(text, modifier.clip(RoundedCornerShape(50)).background(C.surface3).padding(horizontal = 10.dp, vertical = 4.dp),
        color = color, style = MaterialTheme.typography.labelSmall, maxLines = 1)
}

@Composable
fun ToggleRow(label: String, checked: Boolean, modifier: Modifier = Modifier, sub: String? = null, onChange: (Boolean) -> Unit) {
    Row(
        modifier.fillMaxWidth().heightIn(min = 52.dp).clickable(role = Role.Switch) { onChange(!checked) }
            .semantics { stateDescription = if (checked) "on" else "off" }.padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(label, color = C.text, style = MaterialTheme.typography.bodyLarge)
            if (sub != null) Text(sub, color = C.text2, style = MaterialTheme.typography.bodySmall)
        }
        Box(Modifier.size(52.dp, 30.dp).clip(RoundedCornerShape(50)).background(if (checked) C.brass else C.surface3), contentAlignment = if (checked) Alignment.CenterEnd else Alignment.CenterStart) {
            Box(Modifier.padding(3.dp).size(24.dp).clip(RoundedCornerShape(50)).background(if (checked) C.onBrass else C.text2))
        }
    }
}


/**
 * One line of text that shrinks (down to [minScale] of its size) rather than being cut off when the
 * space it gets is too narrow, e.g. a long Hebrew or English label on a button in a tight row.
 */
@Composable
fun FitText(text: String, modifier: Modifier = Modifier, color: Color = Color.Unspecified,
            style: androidx.compose.ui.text.TextStyle = MaterialTheme.typography.labelLarge, minScale: Float = 0.7f,
            textAlign: androidx.compose.ui.text.style.TextAlign? = null) {
    var scale by remember(text) { mutableFloatStateOf(1f) }
    var ready by remember(text) { mutableStateOf(false) }
    Text(text, modifier.drawWithContent { if (ready) drawContent() }, color = color, maxLines = 1, softWrap = false,
        overflow = TextOverflow.Ellipsis, textAlign = textAlign, style = style.copy(fontSize = style.fontSize * scale),
        onTextLayout = { r ->
            val over = r.didOverflowWidth || r.multiParagraph.maxIntrinsicWidth > r.size.width + 0.5f
            if (over && scale > minScale) scale = maxOf(minScale, scale * 0.93f) else ready = true
        })
}
