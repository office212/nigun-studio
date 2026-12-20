package studio.nigun.ui.screens

import androidx.compose.ui.platform.testTag
import android.content.res.Configuration
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.drawText
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.abs
import kotlin.math.log10
import kotlin.math.pow
import studio.nigun.R
import studio.nigun.Screen
import studio.nigun.StudioViewModel
import studio.nigun.audio.MasterParam
import studio.nigun.audio.NativeEngine
import studio.nigun.audio.TrackParam
import studio.nigun.model.Project
import studio.nigun.model.Track
import studio.nigun.ui.components.*
import studio.nigun.ui.theme.C
import studio.nigun.ui.theme.NumberStyle

// =====================================================================================
// Shared pieces for the mixer, effects, export, settings, calibration and about screens.
// =====================================================================================

/** Screen title row with a back button (the screens below are reached from Mix or More). */
@Composable
internal fun MxHeader(vm: StudioViewModel, title: String, back: Boolean = true, trailing: @Composable RowScope.() -> Unit = {}) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        if (back) StudioButton(glyph = Glyph.BACK, description = stringResource(R.string.back)) { if (!vm.back()) vm.tab(Screen.MORE) }
        Text(title, Modifier.weight(1f).padding(horizontal = 10.dp), color = C.text, style = MaterialTheme.typography.titleLarge,
            maxLines = 2, overflow = TextOverflow.Ellipsis)
        trailing()
    }
}

/** Raised card with a title. */
@Composable
internal fun MxCard(title: String?, modifier: Modifier = Modifier, trailing: @Composable RowScope.() -> Unit = {}, content: @Composable ColumnScope.() -> Unit) {
    Column(modifier.fillMaxWidth().panel(14.dp).padding(horizontal = 14.dp, vertical = 10.dp)) {
        if (title != null) Row(Modifier.fillMaxWidth().heightIn(min = 40.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(title, Modifier.weight(1f), color = C.text, style = MaterialTheme.typography.titleMedium, maxLines = 2)
            trailing()
        }
        content()
    }
}

/** Compact on/off pill switch for card headers (48dp touch target). */
@Composable
internal fun MxSwitch(on: Boolean, description: String, onChange: (Boolean) -> Unit) {
    Box(
        Modifier.size(64.dp, 48.dp).clickable(role = Role.Switch) { onChange(!on) }.semantics { contentDescription = description },
        contentAlignment = Alignment.Center,
    ) {
        Box(Modifier.size(52.dp, 30.dp).clip(RoundedCornerShape(50)).background(if (on) C.brass else C.surface3),
            contentAlignment = if (on) Alignment.CenterEnd else Alignment.CenterStart) {
            Box(Modifier.padding(3.dp).size(24.dp).clip(RoundedCornerShape(50)).background(if (on) C.onBrass else C.text2))
        }
    }
}

/** Label / value pair with tabular numbers. */
@Composable
internal fun MxReadout(label: String, value: String, modifier: Modifier = Modifier, color: Color = C.text) {
    Column(modifier.padding(vertical = 2.dp)) {
        Text(label, color = C.text2, style = MaterialTheme.typography.labelSmall, maxLines = 2)
        Text(value, color = color, style = NumberStyle.copy(fontSize = 17.sp), maxLines = 1)
    }
}

internal fun fmtDb(db: Float, decimals: Int = 1): String = when {
    db <= -59.5f -> "−∞ dB"
    else -> (if (db > 0.05f) "+" else "") + String.format("%.${decimals}f dB", db)
}
internal fun fmtPct(v: Float) = String.format("%d%%", (v * 100).toInt())
internal fun fmtPan(v: Float): String = when {
    abs(v) < 0.02f -> "C"
    v < 0 -> String.format("L%d", (-v * 100).toInt())
    else -> String.format("R%d", (v * 100).toInt())
}
internal fun fmtHz(f: Float): String = if (f >= 1000f) String.format("%.1f kHz", f / 1000f) else String.format("%.0f Hz", f)
internal fun linToDb(v: Float): Float = if (v <= 1e-6f) -120f else 20f * log10(v)

/** Tempo-synced note values, in beats (quarter notes). */
internal val beatChoices = listOf(0.25f to "1/16", 1f / 3f to "1/8T", 0.5f to "1/8", 0.75f to "1/8.", 1f to "1/4", 1.5f to "1/4.", 2f to "1/2")

@Composable
internal fun BeatChoice(value: Float, onSelect: (Float) -> Unit) {
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        beatChoices.forEach { (b, label) ->
            StudioButton(label = label, active = abs(b - value) < 0.01f) { onSelect(b) }
        }
    }
}

// =====================================================================================
// Live meters: one poll of nativeMeters per display frame, shared by every strip.
// =====================================================================================

@Stable
internal class LiveMeters {
    private val raw = FloatArray(NativeEngine.METER_SIZE)
    /** displayed peaks (linear) per slot L/R, then master L/R at index 128/129 */
    val level = FloatArray(NativeEngine.MAX_TRACKS * 2 + 2)
    val hold = FloatArray(level.size)
    private val holdAge = FloatArray(level.size)
    val clipped = BooleanArray(NativeEngine.MAX_TRACKS + 1)
    val gr = FloatArray(NativeEngine.MAX_TRACKS)
    /** Incremented every frame; read only inside draw blocks, so it redraws without recomposing. */
    var frame by mutableLongStateOf(0L)
    // master loudness readouts, refreshed ~8x per second so they stay legible
    var lufsM by mutableFloatStateOf(-120f)
    var lufsS by mutableFloatStateOf(-120f)
    var lufsI by mutableFloatStateOf(-120f)
    var truePeak by mutableFloatStateOf(-120f)
    var limiterGr by mutableFloatStateOf(0f)
    var grTick by mutableIntStateOf(0)
    private var slowAcc = 0f

    var wantSpectrum = false
    val spectrum = FloatArray(SPECTRUM_BINS) { -100f }
    private val specRaw = FloatArray(SPECTRUM_BINS)

    fun step(dt: Float, running: Boolean) {
        if (running) NativeEngine.nativeMeters(raw) else raw.fill(0f)
        val fall = 10f.pow(-dt * 1.2f)      // ~24 dB per second release
        val m = NativeEngine.MAX_TRACKS * NativeEngine.METER_STRIDE
        for (i in level.indices) {
            val v = if (i < NativeEngine.MAX_TRACKS * 2) raw[(i / 2) * NativeEngine.METER_STRIDE + (i % 2)] else raw[m + (i - NativeEngine.MAX_TRACKS * 2)]
            level[i] = maxOf(v, level[i] * fall)
            if (v >= hold[i]) { hold[i] = v; holdAge[i] = 0f } else {
                holdAge[i] += dt
                if (holdAge[i] > 1.5f) hold[i] = hold[i] * fall
            }
            if (v >= 1f) clipped[minOf(i / 2, NativeEngine.MAX_TRACKS)] = true
        }
        for (s in 0 until NativeEngine.MAX_TRACKS) gr[s] = raw[s * NativeEngine.METER_STRIDE + 2]
        if (running && wantSpectrum) {
            NativeEngine.nativeSpectrum(specRaw)
            val sfall = 60f * dt       // dB per second
            for (i in spectrum.indices) spectrum[i] = maxOf(specRaw[i], spectrum[i] - sfall)
        } else if (wantSpectrum) for (i in spectrum.indices) spectrum[i] = maxOf(-100f, spectrum[i] - 60f * dt)
        slowAcc += dt
        if (slowAcc > 0.12f) {
            slowAcc = 0f
            lufsM = raw[m + 2]; lufsS = raw[m + 3]; lufsI = raw[m + 4]; truePeak = raw[m + 5]; limiterGr = raw[m + 6]
            grTick++
        }
        frame++
    }

    companion object { const val SPECTRUM_BINS = 96; const val MASTER = NativeEngine.MAX_TRACKS }
}

@Composable
internal fun rememberLiveMeters(vm: StudioViewModel, spectrum: Boolean = false): LiveMeters {
    val m = remember { LiveMeters() }
    m.wantSpectrum = spectrum
    LaunchedEffect(m) {
        var last = 0L
        while (studio.nigun.ui.theme.LiveUi.enabled) {
            withFrameNanos { now ->
                val dt = if (last == 0L) 0.016f else ((now - last) / 1e9f).coerceIn(0f, 0.25f)
                last = now
                m.step(dt, vm.audio.isRunning)
            }
        }
    }
    return m
}

/** Stereo peak meter for a slot (or LiveMeters.MASTER) with hold line and clip lamp. */
@Composable
internal fun LiveMeter(meters: LiveMeters, slot: Int, modifier: Modifier = Modifier) {
    Canvas(modifier.width(16.dp).clickable { meters.clipped[slot] = false }) {
        meters.frame   // redraw every frame
        fun h(v: Float): Float = ((linToDb(v) + 60f) / 66f).coerceIn(0f, 1f)
        val lamp = 6f
        val top = lamp + 3f
        val height = size.height - top
        val bw = size.width / 2f - 1f
        drawRect(if (meters.clipped[slot]) C.record else C.surface3, Offset.Zero, Size(size.width, lamp))
        for (ch in 0..1) {
            val i = slot * 2 + ch
            val x = ch * (bw + 2f)
            drawRect(C.wellColor, Offset(x, top), Size(bw, height))
            val lv = h(meters.level[i]) * height
            val yellow = h(0.5f) * height; val red = h(0.89f) * height
            drawRect(C.sage, Offset(x, top + height - minOf(lv, yellow)), Size(bw, minOf(lv, yellow)))
            if (lv > yellow) drawRect(C.warn, Offset(x, top + height - minOf(lv, red)), Size(bw, minOf(lv, red) - yellow))
            if (lv > red) drawRect(C.record, Offset(x, top + height - lv), Size(bw, lv - red))
            val hy = top + height - h(meters.hold[i]) * height
            if (meters.hold[i] > 1e-4f) drawLine(C.text, Offset(x, hy), Offset(x + bw, hy), 2f)
        }
    }
}

// =====================================================================================
// Mixer
// =====================================================================================

private data class MasterPreset(val label: Int, val values: Map<MasterParam, Float>)

/** Mastering presets: real values for the master EQ, glue compressor, saturation, width and limiter. */
private val masterPresets = listOf(
    MasterPreset(R.string.mx_preset_clean, mapOf(
        MasterParam.MST_EQ_LOW_G to 0f, MasterParam.MST_EQ_HIGH_G to 0f, MasterParam.MST_COMP_THRESH to -12f, MasterParam.MST_COMP_RATIO to 1.5f,
        MasterParam.MST_SAT_DRIVE to 0f, MasterParam.MST_WIDTH to 1f, MasterParam.LIMITER_CEILING to -1f, MasterParam.LIMITER_GAIN to 0f)),
    MasterPreset(R.string.mx_preset_gentle, mapOf(
        MasterParam.MST_EQ_LOW_G to 1f, MasterParam.MST_EQ_HIGH_G to 1f, MasterParam.MST_COMP_THRESH to -16f, MasterParam.MST_COMP_RATIO to 1.8f,
        MasterParam.MST_SAT_DRIVE to 0.1f, MasterParam.MST_WIDTH to 1.05f, MasterParam.LIMITER_CEILING to -1f, MasterParam.LIMITER_GAIN to 2f)),
    MasterPreset(R.string.mx_preset_warm, mapOf(
        MasterParam.MST_EQ_LOW_G to 2.5f, MasterParam.MST_EQ_HIGH_G to -1.5f, MasterParam.MST_COMP_THRESH to -18f, MasterParam.MST_COMP_RATIO to 2.2f,
        MasterParam.MST_SAT_DRIVE to 0.35f, MasterParam.MST_WIDTH to 1f, MasterParam.LIMITER_CEILING to -1f, MasterParam.LIMITER_GAIN to 3f)),
    MasterPreset(R.string.mx_preset_loud, mapOf(
        MasterParam.MST_EQ_LOW_G to 1.5f, MasterParam.MST_EQ_HIGH_G to 2f, MasterParam.MST_COMP_THRESH to -20f, MasterParam.MST_COMP_RATIO to 3f,
        MasterParam.MST_SAT_DRIVE to 0.25f, MasterParam.MST_WIDTH to 1.1f, MasterParam.LIMITER_CEILING to -1f, MasterParam.LIMITER_GAIN to 6f)),
    MasterPreset(R.string.mx_preset_wide, mapOf(
        MasterParam.MST_EQ_LOW_G to 0.5f, MasterParam.MST_EQ_HIGH_G to 2f, MasterParam.MST_COMP_THRESH to -14f, MasterParam.MST_COMP_RATIO to 1.6f,
        MasterParam.MST_SAT_DRIVE to 0.1f, MasterParam.MST_WIDTH to 1.35f, MasterParam.LIMITER_CEILING to -1f, MasterParam.LIMITER_GAIN to 2f)),
)

private fun Track.anyFx(): Boolean = listOf(TrackParam.EQ_ON, TrackParam.COMP_ON, TrackParam.DIST_ON, TrackParam.SAT_ON, TrackParam.FLT_ON,
    TrackParam.CHO_ON, TrackParam.DLY_ON, TrackParam.REV_ON).any { param(it) > 0.5f }

@Composable
fun MixScreen(vm: StudioViewModel) {
    val project by vm.project.collectAsState()
    val p = project ?: return
    val landscape = LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE
    val meters = rememberLiveMeters(vm, spectrum = true)

    if (landscape) {
        Row(Modifier.fillMaxSize().padding(6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            BoxWithConstraints(Modifier.weight(1f).fillMaxHeight()) {
                val h = maxHeight
                Row(Modifier.fillMaxHeight().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    p.tracks.forEach { t -> ChannelStrip(vm, t, meters, wide = true, height = h) }
                    MasterStrip(vm, p, meters, wide = true, height = h)
                }
            }
            Column(Modifier.width(340.dp).fillMaxHeight().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                MasterPanel(vm, p, meters)
            }
        }
    } else {
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                p.tracks.forEach { t -> ChannelStrip(vm, t, meters, wide = false, height = 560.dp) }
                MasterStrip(vm, p, meters, wide = false, height = 560.dp)
            }
            if (p.tracks.isEmpty()) Text(stringResource(R.string.mx_no_tracks), color = C.text2, style = MaterialTheme.typography.bodyMedium)
            MasterPanel(vm, p, meters)
        }
    }
}

@Composable
private fun ChannelStrip(vm: StudioViewModel, t: Track, meters: LiveMeters, wide: Boolean, height: Dp) {
    val color = C.trackColor(t.color)
    val muted = t.param(TrackParam.MUTE) > 0.5f
    val solo = t.param(TrackParam.SOLO) > 0.5f
    val compOn = t.param(TrackParam.COMP_ON) > 0.5f
    val automated = t.automation.filter { it.points.isNotEmpty() }.map { it.param }
    val knob = if (wide) 34.dp else 40.dp
    val knobs: @Composable () -> Unit = {
        Knob(stringResource(R.string.mx_send_reverb), t.param(TrackParam.SEND_A), 0f, 1f, 0f, size = knob, color = C.sage, format = ::fmtPct,
            onStart = vm::beginGesture, onEnd = vm::endGesture) { vm.setParam(t.id, TrackParam.SEND_A, it) }
        Knob(stringResource(R.string.mx_send_delay), t.param(TrackParam.SEND_B), 0f, 1f, 0f, size = knob, color = C.copper, format = ::fmtPct,
            onStart = vm::beginGesture, onEnd = vm::endGesture) { vm.setParam(t.id, TrackParam.SEND_B, it) }
        Knob(stringResource(R.string.mx_pan), t.param(TrackParam.PAN), -1f, 1f, 0f,
            size = knob, format = ::fmtPan, onStart = vm::beginGesture, onEnd = vm::endGesture) { vm.setParam(t.id, TrackParam.PAN, it) }
    }
    val fxButton: @Composable () -> Unit = {
        StudioButton(Modifier.fillMaxWidth(), glyph = Glyph.FX, label = null,
            active = t.anyFx(), description = stringResource(R.string.track_fx) + " · " + t.name) {
            vm.selectClip(t.id, null); vm.selectTrack(t.id); vm.navigate(Screen.FX)
        }
    }
    val grText: @Composable () -> Unit = {
        Box(Modifier.height(18.dp), contentAlignment = Alignment.Center) {
            if (compOn) {
                meters.grTick
                Text("GR " + String.format("%.1f", -abs(meters.gr[t.slot])), color = C.warn, style = NumberStyle.copy(fontSize = 11.sp), maxLines = 1)
            }
        }
    }
    val faderBlock: @Composable (Dp) -> Unit = { fh ->
        Row(Modifier.height(fh), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
            LiveMeter(meters, t.slot, Modifier.fillMaxHeight().padding(vertical = 8.dp))
            Fader(t.param(TrackParam.VOLUME_DB), Modifier.width(52.dp).fillMaxHeight(), description = stringResource(R.string.mx_volume) + " · " + t.name,
                onStart = vm::beginGesture, onEnd = vm::endGesture) { vm.setParam(t.id, TrackParam.VOLUME_DB, it) }
        }
        Text(fmtDb(t.param(TrackParam.VOLUME_DB)), color = C.text, style = NumberStyle.copy(fontSize = 12.sp), maxLines = 1)
    }
    val msRow: @Composable () -> Unit = {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            StudioButton(Modifier.weight(1f), label = stringResource(R.string.mute_short), active = muted, activeColor = C.copper,
                description = stringResource(R.string.mute) + " · " + t.name) { vm.toggleParam(t.id, TrackParam.MUTE) }
            StudioButton(Modifier.weight(1f), label = stringResource(R.string.solo_short), active = solo, activeColor = C.warn,
                description = stringResource(R.string.solo) + " · " + t.name) { vm.toggleParam(t.id, TrackParam.SOLO) }
        }
    }
    val name: @Composable () -> Unit = {
        Box(Modifier.fillMaxWidth().height(4.dp).clip(RoundedCornerShape(2.dp)).background(color))
        FitText(t.name, Modifier.fillMaxWidth().padding(top = 4.dp).clickable { vm.selectTrack(t.id) }, color = C.text,
            style = MaterialTheme.typography.labelLarge, textAlign = TextAlign.Center)
        // automation overrides the fader / pan knob during playback: say so instead of leaving the user puzzled
        val autoParams = automated.filter { a -> studio.nigun.edit.Automation.PARAMS.any { it.name == a } }
        if (autoParams.isNotEmpty()) Pill(stringResource(R.string.mx_automated), C.warn, Modifier.padding(top = 2.dp))
    }

    if (wide) {
        Column(Modifier.width(150.dp).height(height).panel(12.dp).padding(6.dp).verticalScroll(rememberScrollState()),
            horizontalAlignment = Alignment.CenterHorizontally) {
            name()
            val fh = (height - 22.dp - 48.dp - 18.dp - 36.dp).coerceIn(150.dp, 420.dp)
            Row(Modifier.fillMaxWidth().padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                Column(Modifier.width(62.dp), horizontalAlignment = Alignment.CenterHorizontally) { fxButton(); knobs(); grText() }
                Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) { faderBlock(fh) }
            }
            msRow()
        }
    } else {
        Column(Modifier.width(96.dp).panel(12.dp).padding(6.dp), horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(2.dp)) {
            name(); fxButton(); knobs(); grText(); faderBlock(240.dp); msRow()
        }
    }
}

@Composable
private fun MasterStrip(vm: StudioViewModel, p: Project, meters: LiveMeters, wide: Boolean, height: Dp) {
    val vol = p.master(MasterParam.MASTER_VOLUME_DB)
    Column(
        // Always a bounded height: in portrait this strip sits inside a vertically scrolling page, and
        // an unbounded verticalScroll inside it crashed the Mix screen on phones held upright.
        Modifier.width(if (wide) 110.dp else 104.dp).height(height)
            .clip(RoundedCornerShape(12.dp)).background(Brush.verticalGradient(listOf(C.brass.copy(alpha = 0.16f), C.surface)))
            .border(1.dp, C.brass.copy(alpha = 0.35f), RoundedCornerShape(12.dp))
            .padding(6.dp).verticalScroll(rememberScrollState()),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Box(Modifier.fillMaxWidth().height(4.dp).clip(RoundedCornerShape(2.dp)).background(C.brass))
        Text(stringResource(R.string.mx_master), color = C.brass, style = MaterialTheme.typography.labelLarge, maxLines = 1)
        meters.grTick
        MxReadout(stringResource(R.string.mx_true_peak_short), if (meters.truePeak < -100f) "—" else String.format("%.1f", meters.truePeak),
            color = if (meters.truePeak > -1f) C.record else C.text)
        MxReadout(stringResource(R.string.mx_lufs_s_short), if (meters.lufsS < -69f) "—" else String.format("%.1f", meters.lufsS))
        val fh = if (wide) (height - 190.dp).coerceIn(140.dp, 420.dp) else 300.dp
        Row(Modifier.height(fh), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
            LiveMeter(meters, LiveMeters.MASTER, Modifier.fillMaxHeight().padding(vertical = 8.dp))
            Fader(vol, Modifier.width(52.dp).fillMaxHeight(), description = stringResource(R.string.mx_master_volume),
                onStart = vm::beginGesture, onEnd = vm::endGesture) { vm.setMaster(MasterParam.MASTER_VOLUME_DB, it) }
        }
        Text(fmtDb(vol), color = C.text, style = NumberStyle.copy(fontSize = 12.sp), maxLines = 1)
    }
}

@Composable
private fun MasterPanel(vm: StudioViewModel, p: Project, meters: LiveMeters) {
    // ---- loudness
    MxCard(stringResource(R.string.mx_loudness)) {
        meters.grTick
        fun lufs(v: Float) = if (v < -69f) "—" else String.format("%.1f LUFS", v)
        Row(Modifier.fillMaxWidth()) {
            MxReadout(stringResource(R.string.mx_lufs_m), lufs(meters.lufsM), Modifier.weight(1f))
            MxReadout(stringResource(R.string.mx_lufs_s), lufs(meters.lufsS), Modifier.weight(1f))
        }
        Row(Modifier.fillMaxWidth()) {
            MxReadout(stringResource(R.string.mx_lufs_i), lufs(meters.lufsI), Modifier.weight(1f))
            MxReadout(stringResource(R.string.mx_true_peak), if (meters.truePeak < -100f) "—" else String.format("%.1f dBTP", meters.truePeak),
                Modifier.weight(1f), color = if (meters.truePeak > -1f) C.record else C.text)
        }
        Text(stringResource(R.string.mx_loudness_note), color = C.text2, style = MaterialTheme.typography.bodySmall)
    }
    // ---- spectrum
    MxCard(stringResource(R.string.mx_spectrum)) {
        SpectrumView(meters, Modifier.fillMaxWidth().height(150.dp))
    }
    // ---- one-tap mastering to a loudness target (the character is the chain below)
    MxCard(stringResource(R.string.mst_title)) {
        val busyMaster by vm.mastering.collectAsState()
        val res by vm.masterResult.collectAsState()
        Text(stringResource(R.string.mst_desc), color = C.text2, style = MaterialTheme.typography.bodySmall)
        val targets = listOf(-16f, -14f, -11f, -9f)
        val cur = targets.minBy { abs(it - p.master(MasterParam.MST_TARGET_LUFS)) }
        Text(stringResource(R.string.mst_target), color = C.text2, style = MaterialTheme.typography.labelMedium, modifier = Modifier.padding(top = 6.dp))
        Segmented(targets.map { it to String.format("%.0f", it).replace("-", "−") }, cur, Modifier.fillMaxWidth().padding(vertical = 4.dp).testTag("mx.target")) {
            vm.setMaster(MasterParam.MST_TARGET_LUFS, it)
        }
        Text(stringResource(R.string.mst_target_hint), color = C.text3, style = MaterialTheme.typography.bodySmall)
        Row(Modifier.fillMaxWidth().padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            StudioButton(Modifier.heightIn(min = 52.dp).testTag("mx.master"), glyph = Glyph.SPARK, label = stringResource(R.string.mst_button),
                active = true, enabled = !busyMaster && p.tracks.isNotEmpty()) { vm.masterToTarget() }
            if (busyMaster) Text(stringResource(R.string.mst_working), color = C.text2, style = MaterialTheme.typography.bodySmall)
        }
        res?.let { r ->
            Text(stringResource(R.string.mst_result, r.lufs, r.truePeakDb, r.driveDb, r.target), Modifier.padding(top = 4.dp).testTag("mx.masterResult"),
                color = if (abs(r.lufs - r.target) <= 0.5f) C.sage else C.warn, style = MaterialTheme.typography.bodySmall)
        }
        res?.takeIf { it.gluePushes > 0 }?.let { r -> Text(stringResource(R.string.mst_pushed, r.gluePushes * 6), color = C.text2, style = MaterialTheme.typography.bodySmall) }
    }
    // ---- automation write: knob moves while the song plays become the tracks' lanes
    MxCard(stringResource(R.string.automation), trailing = {
        val write by vm.autoWrite.collectAsState()
        MxSwitch(write, stringResource(R.string.auto_write)) { vm.setAutoWrite(it) }
    }) {
        Text(stringResource(R.string.auto_write_desc), color = C.text2, style = MaterialTheme.typography.bodySmall)
    }
    // ---- mastering
    val mOn = p.master(MasterParam.MASTERING_ON) > 0.5f
    MxCard(stringResource(R.string.mx_mastering), trailing = {
        MxSwitch(mOn, stringResource(R.string.mx_mastering)) { vm.setMaster(MasterParam.MASTERING_ON, if (it) 1f else 0f) }
    }) {
        Text(stringResource(R.string.mx_mastering_desc), color = C.text2, style = MaterialTheme.typography.bodySmall)
        Spacer(Modifier.height(6.dp))
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            masterPresets.forEach { mp ->
                val active = mOn && mp.values.all { (k, v) -> abs(p.master(k) - v) < 0.01f }
                StudioButton(label = stringResource(mp.label), active = active) {
                    vm.edit { pr ->
                        var x = pr.withMaster(MasterParam.MASTERING_ON, 1f).withMaster(MasterParam.LIMITER_ON, 1f)
                        mp.values.forEach { (k, v) -> x = x.withMaster(k, v) }
                        x
                    }
                }
            }
        }
        Spacer(Modifier.height(6.dp))
        KnobGrid {
            MKnob(vm, p, MasterParam.MST_EQ_LOW_G, R.string.mx_low, enabled = mOn) { fmtDb(it) }
            MKnob(vm, p, MasterParam.MST_EQ_HIGH_G, R.string.mx_high, enabled = mOn) { fmtDb(it) }
            MKnob(vm, p, MasterParam.MST_COMP_THRESH, R.string.fx_threshold, enabled = mOn) { fmtDb(it) }
            MKnob(vm, p, MasterParam.MST_COMP_RATIO, R.string.fx_ratio, enabled = mOn) { String.format("%.1f:1", it) }
            MKnob(vm, p, MasterParam.MST_SAT_DRIVE, R.string.mx_warmth, enabled = mOn) { fmtPct(it) }
            MKnob(vm, p, MasterParam.MST_WIDTH, R.string.mx_width, enabled = mOn) { fmtPct(it) }
        }
    }
    // ---- limiter
    val lOn = p.master(MasterParam.LIMITER_ON) > 0.5f
    MxCard(stringResource(R.string.mx_limiter), trailing = {
        MxSwitch(lOn, stringResource(R.string.mx_limiter)) { vm.setMaster(MasterParam.LIMITER_ON, if (it) 1f else 0f) }
    }) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            MKnob(vm, p, MasterParam.LIMITER_CEILING, R.string.mx_ceiling, enabled = lOn) { String.format("%.1f dB", it) }
            MKnob(vm, p, MasterParam.LIMITER_GAIN, R.string.mx_drive, enabled = lOn) { fmtDb(it) }
            meters.grTick
            MxReadout(stringResource(R.string.mx_gain_reduction), if (lOn) String.format("%.1f dB", -abs(meters.limiterGr)) else "—",
                Modifier.padding(start = 10.dp), color = if (abs(meters.limiterGr) > 3f) C.warn else C.text)
        }
    }
    // ---- buses
    MxCard(stringResource(R.string.mx_bus_a)) {
        // the space: measured rooms (convolution), a plate, or the original reverb
        val space = studio.nigun.audio.ReverbSpace.of(p.master(MasterParam.BUS_A_TYPE))
        Text(stringResource(R.string.sp_space), color = C.text2, style = MaterialTheme.typography.labelMedium)
        Row(Modifier.horizontalScroll(rememberScrollState()).padding(vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            studio.nigun.audio.ReverbSpace.entries.forEach { sp ->
                StudioButton(Modifier.heightIn(min = 44.dp).testTag("mx.space.${sp.name}"), label = stringResource(sp.labelRes), active = sp == space) {
                    vm.setMaster(MasterParam.BUS_A_TYPE, sp.id.toFloat())
                }
            }
        }
        Text(stringResource(space.descRes), color = C.text2, style = MaterialTheme.typography.bodySmall)
        Row {
            MKnob(vm, p, MasterParam.BUS_A_SIZE, R.string.fx_size) { fmtPct(it) }
            MKnob(vm, p, MasterParam.BUS_A_DAMP, R.string.fx_damp) { fmtPct(it) }
            MKnob(vm, p, MasterParam.BUS_A_PREDELAY, R.string.sp_predelay) { String.format("%.0f ms", it) }
            MKnob(vm, p, MasterParam.BUS_A_WIDTH, R.string.sp_width) { fmtPct(it) }
        }
    }
    MxCard(stringResource(R.string.mx_bus_b)) {
        BeatChoice(p.master(MasterParam.BUS_B_BEATS)) { vm.setMaster(MasterParam.BUS_B_BEATS, it) }
        Row { MKnob(vm, p, MasterParam.BUS_B_FEEDBACK, R.string.fx_feedback) { fmtPct(it) } }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun KnobGrid(content: @Composable () -> Unit) {
    FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) { content() }
}

@Composable
private fun MKnob(vm: StudioViewModel, p: Project, param: MasterParam, label: Int, enabled: Boolean = true, format: (Float) -> String) {
    Knob(stringResource(label), p.master(param), param.min, param.max, param.def, size = 48.dp, color = if (enabled) C.brass else C.text3,
        format = format, onStart = vm::beginGesture, onEnd = vm::endGesture) { vm.setMaster(param, it) }
}

/** Live log-frequency spectrum of the master output (after the limiter), 20 Hz to 20 kHz. */
@Composable
internal fun SpectrumView(meters: LiveMeters, modifier: Modifier = Modifier) {
    val label = stringResource(R.string.mx_spectrum)
    val tm = androidx.compose.ui.text.rememberTextMeasurer()
    val labelStyle = NumberStyle.copy(fontSize = 11.sp, color = C.text2)
    Canvas(modifier.clip(RoundedCornerShape(8.dp)).background(C.wellColor).semantics { contentDescription = label }) {
        meters.frame
        val w = size.width; val h = size.height
        fun x(f: Float): Float = w * (log10(f / 20f) / 3f).coerceIn(0f, 1f)   // frequency axes read left to right in both languages
        fun y(db: Float): Float = h * (1f - ((db + 90f) / 90f).coerceIn(0f, 1f))
        for ((f, t) in listOf(100f to "100", 1000f to "1k", 10000f to "10k")) {
            drawLine(C.gridStrong, Offset(x(f), 0f), Offset(x(f), h), 1.5f)
            val r = tm.measure(t, labelStyle)
            drawText(r, topLeft = Offset(x(f) + 4f, 4f))
        }
        for (db in listOf(-20f, -40f, -60f)) drawLine(C.grid, Offset(0f, y(db)), Offset(w, y(db)), 1f)
        val n = meters.spectrum.size
        val path = Path()
        for (i in 0 until n) {
            val f = 20f * 1000f.pow((i + 0.5f) / n)
            val px = x(f); val py = y(meters.spectrum[i])
            if (i == 0) { path.moveTo(px, h); path.lineTo(px, py) } else path.lineTo(px, py)
        }
        path.lineTo(x(20f * 1000f.pow((n - 0.5f) / n)), h); path.close()
        drawPath(path, Brush.verticalGradient(listOf(C.brass.copy(alpha = 0.55f), C.copper.copy(alpha = 0.12f))))
        drawPath(path, C.brass, style = Stroke(2f))
    }
}
