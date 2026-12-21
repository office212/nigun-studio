package studio.nigun.ui.screens

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.ln
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt
import studio.nigun.R
import studio.nigun.StudioViewModel
import studio.nigun.audio.TrackParam
import studio.nigun.model.Track
import studio.nigun.ui.components.*
import studio.nigun.ui.theme.C
import studio.nigun.ui.theme.NumberStyle

/**
 * The engine's 4-band EQ response, computed with exactly the formulas of the C++ Biquad
 * (setShelf / setPeak / magnitudeDb in engine/Common.h, RBJ cookbook at 48 kHz). The engine only
 * recomputes its coefficients while a track's effect chain is running, so drawing from these
 * formulas keeps the curve live while dragging with the transport stopped.
 */
internal object EqCurve {
    private const val SR = 48000.0
    class Bq(val b0: Double, val b1: Double, val b2: Double, val a1: Double, val a2: Double)

    fun peak(f: Double, gainDb: Double, q: Double): Bq {
        val a = 10.0.pow(gainDb / 40.0)
        val w = 2 * PI * f.coerceIn(10.0, 0.45 * SR) / SR
        val alpha = sin(w) / (2 * q)
        val c = cos(w)
        val a0 = 1 + alpha / a
        return Bq((1 + alpha * a) / a0, (-2 * c) / a0, (1 - alpha * a) / a0, (-2 * c) / a0, (1 - alpha / a) / a0)
    }

    fun shelf(f: Double, gainDb: Double, high: Boolean): Bq {
        val a = 10.0.pow(gainDb / 40.0)
        val w = 2 * PI * f.coerceIn(10.0, 0.45 * SR) / SR
        val c = cos(w); val s = sin(w)
        val alpha = s / 2 * sqrt((a + 1 / a) * (1 / 1.0 - 1) + 2)
        val sa = 2 * sqrt(a) * alpha
        return if (!high) {
            val a0 = (a + 1) + (a - 1) * c + sa
            Bq(a * ((a + 1) - (a - 1) * c + sa) / a0, 2 * a * ((a - 1) - (a + 1) * c) / a0, a * ((a + 1) - (a - 1) * c - sa) / a0,
                -2 * ((a - 1) + (a + 1) * c) / a0, ((a + 1) + (a - 1) * c - sa) / a0)
        } else {
            val a0 = (a + 1) - (a - 1) * c + sa
            Bq(a * ((a + 1) + (a - 1) * c + sa) / a0, -2 * a * ((a - 1) + (a + 1) * c) / a0, a * ((a + 1) + (a - 1) * c - sa) / a0,
                2 * ((a - 1) - (a + 1) * c) / a0, ((a + 1) - (a - 1) * c - sa) / a0)
        }
    }

    fun magnitudeDb(b: Bq, f: Double): Double {
        val w = 2 * PI * f / SR
        val cr = cos(w); val ci = -sin(w); val c2r = cos(2 * w); val c2i = -sin(2 * w)
        val nr = b.b0 + b.b1 * cr + b.b2 * c2r; val ni = b.b1 * ci + b.b2 * c2i
        val dr = 1 + b.a1 * cr + b.a2 * c2r; val di = b.a1 * ci + b.a2 * c2i
        return 10 * log10(max(nr * nr + ni * ni, 1e-20) / max(dr * dr + di * di, 1e-20))
    }

    /** Bands in the engine's order: low shelf, mid 1, mid 2, high shelf. */
    fun bands(lf: Float, lg: Float, m1f: Float, m1g: Float, m1q: Float, m2f: Float, m2g: Float, m2q: Float, hf: Float, hg: Float) = listOf(
        shelf(lf.toDouble(), lg.toDouble(), false), peak(m1f.toDouble(), m1g.toDouble(), m1q.toDouble()),
        peak(m2f.toDouble(), m2g.toDouble(), m2q.toDouble()), shelf(hf.toDouble(), hg.toDouble(), true),
    )

    fun responseDb(bands: List<Bq>, f: Double): Double = bands.sumOf { magnitudeDb(it, f) }

    fun forTrack(t: Track) = bands(
        t.param(TrackParam.EQ_LOW_F), t.param(TrackParam.EQ_LOW_G), t.param(TrackParam.EQ_MID1_F), t.param(TrackParam.EQ_MID1_G),
        t.param(TrackParam.EQ_MID1_Q), t.param(TrackParam.EQ_MID2_F), t.param(TrackParam.EQ_MID2_G), t.param(TrackParam.EQ_MID2_Q),
        t.param(TrackParam.EQ_HIGH_F), t.param(TrackParam.EQ_HIGH_G),
    )
}

/**
 * Band colours: the buttons take the theme's accent (readable on ivory and graphite); the curve's
 * handles sit in the dark display well in both themes, so they keep the dark-theme hues there.
 */
private class EqBand(val f: TrackParam, val g: TrackParam, val q: TrackParam?, val label: Int, val well: Color, private val tone: () -> Color) { val color: Color get() = tone() }
private val eqBands = listOf(
    EqBand(TrackParam.EQ_LOW_F, TrackParam.EQ_LOW_G, null, R.string.fx_eq_low, Color(studio.nigun.ui.theme.Palette.DARK.copper)) { C.copper },
    EqBand(TrackParam.EQ_MID1_F, TrackParam.EQ_MID1_G, TrackParam.EQ_MID1_Q, R.string.fx_eq_mid1, Color(studio.nigun.ui.theme.Palette.DARK.warn)) { C.warn },
    EqBand(TrackParam.EQ_MID2_F, TrackParam.EQ_MID2_G, TrackParam.EQ_MID2_Q, R.string.fx_eq_mid2, Color(studio.nigun.ui.theme.Palette.DARK.sage)) { C.sage },
    EqBand(TrackParam.EQ_HIGH_F, TrackParam.EQ_HIGH_G, null, R.string.fx_eq_high, Color(studio.nigun.ui.theme.Palette.DARK.track[3])) { C.trackColor(3) },
)

@Composable
fun FxScreen(vm: StudioViewModel) {
    val project by vm.project.collectAsState()
    val ui by vm.ui.collectAsState()
    val p = project ?: return
    val t = p.track(ui.selectedTrackId) ?: p.tracks.firstOrNull()
    val meters = rememberLiveMeters(vm)

    Column(Modifier.fillMaxSize()) {
        MxHeader(vm, stringResource(R.string.track_fx) + (t?.let { " · " + it.name } ?: ""))
        if (p.tracks.size > 1) Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            p.tracks.forEach { tr -> StudioButton(label = tr.name, active = tr.id == t?.id, activeColor = C.trackColor(tr.color)) { vm.selectTrack(tr.id) } }
        }
        if (t == null) {
            Text(stringResource(R.string.mx_no_tracks), Modifier.padding(16.dp), color = C.text2)
            return@Column
        }
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(stringResource(R.string.fx_chain_order), color = C.text2, style = MaterialTheme.typography.bodySmall)
            EqCard(vm, t)
            FxCard(vm, t, R.string.fx_comp, TrackParam.COMP_ON) {
                FKnob(vm, t, TrackParam.COMP_THRESH, R.string.fx_threshold) { fmtDb(it) }
                FKnob(vm, t, TrackParam.COMP_RATIO, R.string.fx_ratio) { String.format("%.1f:1", it) }
                FKnob(vm, t, TrackParam.COMP_ATTACK, R.string.fx_attack, log = true) { String.format("%.1f ms", it) }
                FKnob(vm, t, TrackParam.COMP_RELEASE, R.string.fx_release, log = true) { String.format("%.0f ms", it) }
                FKnob(vm, t, TrackParam.COMP_MAKEUP, R.string.fx_makeup) { fmtDb(it) }
                GrBar(meters, t)
            }
            FxCard(vm, t, R.string.fx_dist, TrackParam.DIST_ON) {
                FKnob(vm, t, TrackParam.DIST_DRIVE, R.string.mx_drive) { fmtPct(it) }
                FKnob(vm, t, TrackParam.DIST_TONE, R.string.fx_tone) { fmtPct(it) }
                FKnob(vm, t, TrackParam.DIST_MIX, R.string.fx_mix) { fmtPct(it) }
            }
            FxCard(vm, t, R.string.fx_sat, TrackParam.SAT_ON) {
                FKnob(vm, t, TrackParam.SAT_DRIVE, R.string.mx_drive) { fmtPct(it) }
                FKnob(vm, t, TrackParam.SAT_MIX, R.string.fx_mix) { fmtPct(it) }
            }
            FxCard(vm, t, R.string.fx_filter, TrackParam.FLT_ON, extra = {
                Segmented(listOf(0 to stringResource(R.string.fx_lowpass), 1 to stringResource(R.string.fx_highpass), 2 to stringResource(R.string.fx_bandpass)),
                    t.param(TrackParam.FLT_FX_TYPE).toInt(), Modifier.fillMaxWidth()) { vm.setParam(t.id, TrackParam.FLT_FX_TYPE, it.toFloat()) }
            }) {
                FKnob(vm, t, TrackParam.FLT_FX_CUTOFF, R.string.fx_cutoff, log = true) { fmtHz(it) }
                FKnob(vm, t, TrackParam.FLT_FX_RESO, R.string.fx_resonance) { fmtPct(it) }
            }
            FxCard(vm, t, R.string.fx_chorus, TrackParam.CHO_ON) {
                FKnob(vm, t, TrackParam.CHO_RATE, R.string.fx_rate, log = true) { String.format("%.2f Hz", it) }
                FKnob(vm, t, TrackParam.CHO_DEPTH, R.string.fx_depth) { fmtPct(it) }
                FKnob(vm, t, TrackParam.CHO_MIX, R.string.fx_mix) { fmtPct(it) }
            }
            FxCard(vm, t, R.string.fx_delay, TrackParam.DLY_ON, extra = {
                BeatChoice(t.param(TrackParam.DLY_BEATS)) { vm.setParam(t.id, TrackParam.DLY_BEATS, it) }
                ToggleRow(stringResource(R.string.fx_pingpong), t.param(TrackParam.DLY_PINGPONG) > 0.5f) { vm.toggleParam(t.id, TrackParam.DLY_PINGPONG) }
            }) {
                FKnob(vm, t, TrackParam.DLY_FEEDBACK, R.string.fx_feedback) { fmtPct(it) }
                FKnob(vm, t, TrackParam.DLY_MIX, R.string.fx_mix) { fmtPct(it) }
            }
            FxCard(vm, t, R.string.fx_reverb, TrackParam.REV_ON) {
                FKnob(vm, t, TrackParam.REV_SIZE, R.string.fx_size) { fmtPct(it) }
                FKnob(vm, t, TrackParam.REV_DAMP, R.string.fx_damp) { fmtPct(it) }
                FKnob(vm, t, TrackParam.REV_MIX, R.string.fx_mix) { fmtPct(it) }
            }
            MxCard(stringResource(R.string.fx_sends)) {
                KnobGrid {
                    FKnob(vm, t, TrackParam.SEND_A, R.string.mx_send_reverb) { fmtPct(it) }
                    FKnob(vm, t, TrackParam.SEND_B, R.string.mx_send_delay) { fmtPct(it) }
                }
            }
            AutomationCard(vm, t)
        }
    }
}

@Composable
private fun FxCard(vm: StudioViewModel, t: Track, title: Int, onParam: TrackParam, extra: @Composable ColumnScope.() -> Unit = {},
                   knobs: @Composable () -> Unit) {
    val on = t.param(onParam) > 0.5f
    MxCard(stringResource(title), trailing = {
        Text(stringResource(if (on) R.string.on else R.string.off), color = if (on) C.brass else C.text2, style = MaterialTheme.typography.labelMedium)
        MxSwitch(on, stringResource(title)) { vm.toggleParam(t.id, onParam) }
    }) {
        extra()
        KnobGrid(knobs)
    }
}

@Composable
private fun FKnob(vm: StudioViewModel, t: Track, param: TrackParam, label: Int, log: Boolean = false, format: (Float) -> String) {
    Knob(stringResource(label), t.param(param), param.min, param.max, param.def, size = 50.dp, log = log, format = format,
        onStart = vm::beginGesture, onEnd = vm::endGesture) { vm.setParam(t.id, param, it) }
}

/** Live compressor gain reduction for the track, from the engine's meters. */
@Composable
private fun GrBar(meters: LiveMeters, t: Track) {
    val on = t.param(TrackParam.COMP_ON) > 0.5f
    val label = stringResource(R.string.mx_gain_reduction)
    Column(Modifier.width(120.dp).padding(top = 6.dp)) {
        Text(label, color = C.text2, style = MaterialTheme.typography.labelSmall)
        Canvas(Modifier.fillMaxWidth().height(14.dp).clip(RoundedCornerShape(4.dp)).background(C.wellColor).semantics { contentDescription = label }) {
            meters.frame
            val gr = if (on) abs(meters.gr[t.slot]) else 0f
            val w = size.width * (gr / 20f).coerceIn(0f, 1f)
            drawRect(C.warn, topLeft = Offset(0f, 0f), size = androidx.compose.ui.geometry.Size(w, size.height))
        }
        meters.grTick
        Text(if (on) String.format("%.1f dB", -abs(meters.gr[t.slot])) else "—", color = C.text, style = NumberStyle.copy(fontSize = 13.sp))
    }
}

@Composable
private fun EqCard(vm: StudioViewModel, t: Track) {
    val on = t.param(TrackParam.EQ_ON) > 0.5f
    var sel by remember { mutableIntStateOf(1) }
    MxCard(stringResource(R.string.fx_eq), trailing = {
        Text(stringResource(if (on) R.string.on else R.string.off), color = if (on) C.brass else C.text2, style = MaterialTheme.typography.labelMedium)
        MxSwitch(on, stringResource(R.string.fx_eq)) { vm.toggleParam(t.id, TrackParam.EQ_ON) }
    }) {
        EqGraph(vm, t, on, sel) { sel = it }
        Text(stringResource(R.string.fx_eq_hint), color = C.text2, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(vertical = 4.dp))
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            eqBands.forEachIndexed { i, b -> StudioButton(label = stringResource(b.label), active = sel == i, activeColor = b.color) { sel = i } }
        }
        val b = eqBands[sel]
        KnobGrid {
            FKnob(vm, t, b.f, R.string.fx_freq, log = true) { fmtHz(it) }
            FKnob(vm, t, b.g, R.string.gain) { fmtDb(it) }
            if (b.q != null) FKnob(vm, t, b.q, R.string.fx_q, log = true) { String.format("%.2f", it) }
        }
    }
}

@Composable
private fun EqGraph(vm: StudioViewModel, t: Track, on: Boolean, selected: Int, onSelect: (Int) -> Unit) {
    val cur by rememberUpdatedState(t)
    val tm = rememberTextMeasurer()
    val labelStyle = NumberStyle.copy(fontSize = 11.sp, color = C.text2)
    val desc = stringResource(R.string.fx_eq_graph)
    val minF = 20f; val maxF = 20000f; val range = 18f
    Canvas(
        Modifier.fillMaxWidth().height(210.dp).clip(studio.nigun.ui.theme.Shapes.medium).background(C.wellColor)
            .semantics { contentDescription = desc }
            .pointerInput(Unit) {
                fun xOf(f: Float) = size.width * (log10(f / minF) / log10(maxF / minF))
                fun fOf(x: Float) = minF * (maxF / minF).pow((x / size.width).coerceIn(0f, 1f))
                fun yOf(g: Float) = size.height * (0.5f - g / (2 * range) * 0.9f)
                fun gOf(y: Float) = ((0.5f - y / size.height) * 2 * range / 0.9f)
                awaitEachGesture {
                    val down = awaitFirstDown()
                    val tr = cur
                    val pos = eqBands.map { Offset(xOf(tr.param(it.f)), yOf(tr.param(it.g))) }
                    val near = pos.indices.minByOrNull { hypot(pos[it].x - down.position.x, pos[it].y - down.position.y) } ?: return@awaitEachGesture
                    if (hypot(pos[near].x - down.position.x, pos[near].y - down.position.y) > 56.dp.toPx()) return@awaitEachGesture
                    onSelect(near)
                    down.consume()
                    val band = eqBands[near]
                    val grab = pos[near] - down.position
                    vm.beginGesture()
                    var pinch = -1f
                    try {
                        while (true) {
                            val ev = awaitPointerEvent()
                            val pressed = ev.changes.filter { it.pressed }
                            if (pressed.isEmpty()) break
                            if (pressed.size >= 2) {
                                val d = (pressed[0].position - pressed[1].position).getDistance()
                                if (pinch > 0f && band.q != null) {
                                    // fingers apart = wider bell = lower Q
                                    val q = (cur.param(band.q) * (pinch / d)).coerceIn(band.q.min, band.q.max)
                                    vm.setParam(cur.id, band.q, q)
                                }
                                pinch = d
                            } else {
                                pinch = -1f
                                val at = pressed[0].position + grab
                                val f = fOf(at.x).coerceIn(band.f.min, band.f.max)
                                val g = gOf(at.y).coerceIn(band.g.min, band.g.max)
                                vm.edit { p -> p.updateTrack(cur.id) { it.withParam(band.f, f).withParam(band.g, if (abs(g) < 0.3f) 0f else g) } }
                            }
                            ev.changes.forEach { it.consume() }
                        }
                    } finally { vm.endGesture() }
                }
            }
    ) {
        val w = size.width; val h = size.height
        fun xOf(f: Float) = w * (log10(f / minF) / log10(maxF / minF))
        fun yOf(g: Float) = h * (0.5f - g / (2 * range) * 0.9f)
        for ((f, l) in listOf(50f to "50", 100f to "100", 500f to "500", 1000f to "1k", 5000f to "5k", 10000f to "10k")) {
            drawLine(C.grid, Offset(xOf(f), 0f), Offset(xOf(f), h), 1f)
            drawText(tm.measure(l, labelStyle), topLeft = Offset(xOf(f) + 3f, h - 18.sp.toPx()))
        }
        for (g in listOf(-12f, -6f, 0f, 6f, 12f)) {
            drawLine(if (g == 0f) C.gridStrong else C.grid, Offset(0f, yOf(g)), Offset(w, yOf(g)), if (g == 0f) 1.5f else 1f)
            if (g != 0f) drawText(tm.measure(String.format("%+.0f", g), labelStyle), topLeft = Offset(4f, yOf(g) - 14.sp.toPx()))
        }
        val bands = EqCurve.forTrack(t)
        val path = Path()
        val n = 180
        for (i in 0..n) {
            val f = minF * (maxF / minF).pow(i / n.toFloat())
            val y = yOf(EqCurve.responseDb(bands, f.toDouble()).toFloat().coerceIn(-range * 1.1f, range * 1.1f))
            val x = w * i / n
            if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        val curve = if (on) C.brass else C.text3
        drawPath(path, curve, style = Stroke(if (on) 3f else 2f))
        eqBands.forEachIndexed { i, b ->
            val c = Offset(xOf(t.param(b.f)), yOf(t.param(b.g)))
            drawCircle(if (on) b.well else b.well.copy(alpha = 0.45f), if (i == selected) 13f else 10f, c)
            drawCircle(C.wellColor, if (i == selected) 5f else 4f, c)
            if (i == selected) drawCircle(C.text, 18f, c, style = Stroke(2f))
        }
    }
}

@Composable
private fun AutomationCard(vm: StudioViewModel, t: Track) {
    MxCard(stringResource(R.string.automation)) {
        Text(stringResource(R.string.fx_automation_desc), color = C.text2, style = MaterialTheme.typography.bodySmall)
        studio.nigun.edit.Automation.PARAMS.map { it to autoParamLabel(it) }
            .forEach { (param, label) ->
                val lane = t.automation.firstOrNull { it.param == param.name }
                val n = lane?.points?.size ?: 0
                Row(Modifier.fillMaxWidth().heightIn(min = 52.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(stringResource(label), color = C.text, style = MaterialTheme.typography.bodyLarge)
                        Text(if (n == 0) stringResource(R.string.fx_no_automation) else stringResource(R.string.fx_points, n),
                            color = C.text2, style = MaterialTheme.typography.bodySmall)
                    }
                    if (n > 0) StudioButton(glyph = Glyph.TRASH, label = stringResource(R.string.clear_automation)) { vm.setAutomation(t.id, param, emptyList()) }
                }
            }
        if (t.automation.any { it.param == TrackParam.FLT_FX_CUTOFF.name && it.points.isNotEmpty() } && t.param(TrackParam.FLT_ON) < 0.5f)
            Text(stringResource(R.string.fx_filter_auto_off), color = C.warn, style = MaterialTheme.typography.bodySmall)
    }
}
