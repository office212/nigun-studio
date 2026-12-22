package studio.nigun.ui.screens

import android.view.MotionEvent
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.pointerInteropFilter
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlinx.coroutines.launch
import androidx.compose.foundation.verticalScroll
import studio.nigun.R
import studio.nigun.Screen
import studio.nigun.StudioViewModel
import studio.nigun.audio.TrackParam
import studio.nigun.instruments.Kind
import studio.nigun.instruments.Presets
import studio.nigun.model.*
import studio.nigun.ui.components.*
import studio.nigun.ui.instruments.InstrumentStage
import studio.nigun.ui.instruments.LiveSink
import studio.nigun.ui.instruments.Player
import studio.nigun.ui.instruments.Stage
import studio.nigun.ui.theme.C

private enum class Mode { INSTRUMENT, CHORDS, THEREMIN, SAMPLER }

@Composable
fun PlayScreen(vm: StudioViewModel) = PlayScreenContent(vm)

/**
 * The Play screen: a track chooser, the instrument of the selected track drawn as itself (or its
 * pads and keys, remembered per instrument), ornaments for the other hand, and the chord strip,
 * theremin and sampler set-up. [instrumentOverride] and [sink] exist for tests and screenshots.
 */
@Composable
fun PlayScreenContent(vm: StudioViewModel, instrumentOverride: String? = null, sink: LiveSink? = null) {
    val project by vm.project.collectAsState()
    val ui by vm.ui.collectAsState()
    val p = project ?: return
    val track = p.track(ui.selectedTrackId)?.takeIf { it.type != TrackType.AUDIO } ?: p.tracks.firstOrNull { it.type != TrackType.AUDIO }
    LaunchedEffect(track?.id) { if (track != null && track.id != ui.selectedTrackId) vm.selectTrack(track.id) }
    val haptics = rememberHaptics()
    val pc = remember { Player(vm, sink ?: LiveSink(vm), haptics) }
    pc.project = p
    pc.track = track
    var mode by remember { mutableStateOf(Mode.INSTRUMENT) }
    val info by vm.audio.info.collectAsState()
    val id = instrumentOverride ?: track?.let { Stage.instrumentFor(it) } ?: "piano"
    var padsView by remember(id) { mutableStateOf(vm.prefs.instrumentView(id) == "pads") }
    val melodic = !Stage.isPercussion(id)
    // every instrument starts in its home octave and the octave buttons stay inside its real range
    LaunchedEffect(id) { pc.octave = studio.nigun.ui.instruments.InstrumentRanges.home(id) }
    val ctx = LocalContext.current
    // the Play screen's maqam sheet (any maqam, its tonic and tuning school, or back to a plain scale): one project scale for both screens
    var maqamSheet by remember { mutableStateOf(false) }
    if (maqamSheet) studio.nigun.ui.perform.ModulationSheet(vm, ui.hebrew) { maqamSheet = false }

    Column(Modifier.fillMaxSize()) {
        // track chooser
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 6.dp, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            p.tracks.filter { it.type != TrackType.AUDIO }.forEach { t ->
                val sel = t.id == track?.id
                Row(
                    Modifier.heightIn(min = 48.dp).clip(studio.nigun.ui.theme.Shapes.medium).then(if (sel) Modifier.background(C.surface3) else Modifier.panel(studio.nigun.ui.theme.Dim.rMedium))
                        .clickable { vm.audio.allNotesOff(); vm.selectTrack(t.id) }.padding(horizontal = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(Modifier.size(10.dp).clip(RoundedCornerShape(50)).background(C.trackColor(t.color)))
                    Spacer(Modifier.width(8.dp))
                    Text(t.name, color = if (sel) C.text else C.text2, style = MaterialTheme.typography.labelLarge, maxLines = 1)
                }
            }
        }
        if (track == null) { Text(stringResource(R.string.pick_track_to_play), Modifier.padding(16.dp), color = C.text2); return }
        // mode, view, octave and shortcuts in one scrolling row
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
            // first in the row, so it is on screen without scrolling: the maqam (or scale) now; a tap opens the maqam sheet
            StudioButton(Modifier.heightIn(min = 48.dp).testTag("scale"), label = scaleLabel(ctx, p), active = true, activeColor = C.brass,
                description = stringResource(R.string.mod_title) + ": " + scaleLabel(ctx, p)) { maqamSheet = true }
            StudioButton(label = Presets.byId(track.presetId)?.name(ui.hebrew) ?: track.name, active = mode == Mode.INSTRUMENT,
                description = stringResource(R.string.playing_on, Presets.byId(track.presetId)?.name(ui.hebrew) ?: track.name)) { vm.audio.allNotesOff(); mode = Mode.INSTRUMENT }
            if (mode == Mode.INSTRUMENT && Stage.hasInstrument(id)) {
                // the view choice, remembered per instrument
                fun choose(v: Boolean) { vm.audio.allNotesOff(); padsView = v; vm.prefs.setInstrumentView(id, if (v) "pads" else "instrument") }
                Row(Modifier.testTag("viewToggle"), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                    StudioButton(label = stringResource(R.string.play_view_instrument), active = !padsView, activeColor = C.sage) { choose(false) }
                    StudioButton(label = stringResource(R.string.play_view_pads), active = padsView, activeColor = C.sage) { choose(true) }
                }
            }
            if (melodic && mode != Mode.SAMPLER) {
                StudioButton(label = "−", description = stringResource(R.string.octave)) { vm.audio.allNotesOff(); pc.octave = (pc.octave - 1).coerceIn(studio.nigun.ui.instruments.InstrumentRanges.octaves(id)) }
                Text("C${pc.octave}", color = C.text, style = MaterialTheme.typography.labelLarge, modifier = Modifier.testTag("octave"))
                StudioButton(label = "+", description = stringResource(R.string.octave)) { vm.audio.allNotesOff(); pc.octave = (pc.octave + 1).coerceIn(studio.nigun.ui.instruments.InstrumentRanges.octaves(id)) }
            }
            StudioButton(label = stringResource(R.string.chords), active = mode == Mode.CHORDS) { vm.audio.allNotesOff(); mode = Mode.CHORDS }
            StudioButton(label = stringResource(R.string.theremin), active = mode == Mode.THEREMIN) { vm.audio.allNotesOff(); mode = Mode.THEREMIN }
            StudioButton(label = stringResource(R.string.sampler), active = mode == Mode.SAMPLER) { vm.audio.allNotesOff(); mode = Mode.SAMPLER }
            StudioButton(glyph = Glyph.CAMERA, label = stringResource(R.string.air)) { vm.navigate(Screen.AIR) }
            StudioButton(glyph = Glyph.KNOB, label = stringResource(R.string.sound)) { vm.navigate(Screen.SOUND) }
        }
        if (vm.audio.isBluetoothOutput()) Text(stringResource(R.string.bt_latency_warning, maxOf(120, info.latencyMs.toInt())), Modifier.padding(horizontal = 10.dp), color = C.warn, style = MaterialTheme.typography.bodySmall)
        Box(Modifier.weight(1f).fillMaxWidth().padding(6.dp)) {
            when (mode) {
                Mode.INSTRUMENT -> InstrumentStage(pc, id, padsView)
                Mode.CHORDS -> CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) { ChordStrip(vm, p, pc.octave, haptics) }
                Mode.THEREMIN -> CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) { Theremin(vm, p) }
                Mode.SAMPLER -> SamplerPanel(vm, p, track)
            }
        }
    }
    DisposableEffect(Unit) { onDispose { pc.releaseAll(); vm.audio.allNotesOff(); vm.liveBend(0f); vm.liveExpression(1f); vm.liveMod(0f); vm.liveTrill(0f); vm.liveVibrato(0f); vm.liveSlide(0f) } }
}

/** "Rast · C" style label for the project's scale or maqam. */
fun scaleLabel(ctx: android.content.Context, p: Project): String {
    val s = p.scale
    val res = ctx.resources.getIdentifier("scale_${s.name}", "string", ctx.packageName)
    val name = if (res != 0) ctx.getString(res) else s.name.substringAfter("MAQAM_").substringAfter("SHTAYGER_").lowercase().split('_').joinToString(" ") { it.replaceFirstChar(Char::uppercase) }
    return studio.nigun.ui.theme.Names.withArabic(name, studio.nigun.model.Maqamat.forScale(s)?.nameAr) + " · ${NOTE_NAMES_SHARP[Math.floorMod(p.keyRoot, 12)]}"
}

/** One button per diatonic chord; hold to sound it, optional strum and seventh/sus/add9 colours. */
@Composable
private fun ChordStrip(vm: StudioViewModel, p: Project, octave: Int, haptics: Haptics) {
    var colour by remember { mutableIntStateOf(0) }  // 0 triad, 1 seventh, 2 sus4, 3 add9
    var strum by remember { mutableStateOf(true) }
    val scope = rememberCoroutineScope()
    val roman = listOf("I", "II", "III", "IV", "V", "VI", "VII")
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Segmented(listOf(0 to stringResource(R.string.snd_triad), 1 to "7", 2 to "sus4", 3 to "add9"), colour, Modifier.width(260.dp)) { colour = it }
            StudioButton(label = stringResource(R.string.snd_strum), active = strum) { strum = !strum }
        }
        Spacer(Modifier.height(8.dp))
        FlowRowCompat(7, minCell = 110.dp) { i ->
            val base = diatonicChord(p.keyRoot, p.scale, i, colour == 1)
            val chord = when (colour) {
                2 -> Chord(base.root, ChordQuality.SUS4)
                3 -> if (base.quality == ChordQuality.MAJOR) Chord(base.root, ChordQuality.ADD9) else base
                else -> base
            }
            val notes = chord.voicing(12 * (octave + 1) + 6)
            val bass = 12 * octave + chord.root
            HoldPad("${roman[i]}\n${chord.name()}", Modifier.fillMaxWidth().height(110.dp).padding(4.dp),
                onDown = {
                    haptics.tap(0.8f)
                    vm.noteOn(bass, 0.7f)
                    if (strum) scope.launch { notes.forEachIndexed { k, n -> kotlinx.coroutines.delay(if (k == 0) 0 else 18); vm.noteOn(n, 0.78f) } }
                    else notes.forEach { vm.noteOn(it, 0.78f) }
                },
                onUp = { (notes + bass).forEach { vm.noteOff(it) } })
        }
    }
}


@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun HoldPad(label: String, modifier: Modifier, onDown: () -> Unit, onUp: () -> Unit) {
    var down by remember { mutableStateOf(false) }
    Box(
        modifier.clip(studio.nigun.ui.theme.Shapes.large).background(if (down) C.brass else C.surface2).pointerInteropFilter { ev ->
            when (ev.actionMasked) {
                MotionEvent.ACTION_DOWN -> { down = true; onDown() }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> { if (down) onUp(); down = false }
            }
            true
        },
        contentAlignment = Alignment.Center,
    ) { Text(label, color = if (down) C.onBrass else C.text, style = MaterialTheme.typography.titleMedium, textAlign = androidx.compose.ui.text.style.TextAlign.Center) }
}

/** Theremin pad: x = pitch (continuous, optional scale snap), y = volume; second finger = vibrato depth. */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
private fun Theremin(vm: StudioViewModel, p: Project) {
    var size by remember { mutableStateOf(androidx.compose.ui.unit.IntSize(1, 1)) }
    var snap by remember { mutableStateOf(false) }
    var pos by remember { mutableStateOf<Offset?>(null) }
    var pitchNow by remember { mutableFloatStateOf(0f) }
    val base = 48
    val range = 24f
    Column(Modifier.fillMaxSize()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            StudioButton(label = stringResource(R.string.quantize_pitch), active = snap) { snap = !snap }
            Text("  " + stringResource(R.string.theremin_hint), color = C.text2, style = MaterialTheme.typography.bodySmall)
        }
        Canvas(
            Modifier.fillMaxSize().onSizeChanged { size = it }.pointerInteropFilter { ev ->
                fun update(x: Float, y: Float) {
                    var pitch = base + range * (x / size.width).coerceIn(0f, 1f)
                    if (snap) pitch = p.scale.snap(p.keyRoot, Math.round(pitch)).toFloat()
                    pitchNow = pitch
                    vm.liveBend(pitch - base)
                    vm.liveExpression((1f - y / size.height).coerceIn(0f, 1f))
                    pos = Offset(x, y)
                }
                when (ev.actionMasked) {
                    MotionEvent.ACTION_DOWN -> { update(ev.x, ev.y); vm.noteOn(base, 0.9f) }
                    MotionEvent.ACTION_MOVE -> { update(ev.getX(0), ev.getY(0)); if (ev.pointerCount > 1) vm.liveMod(((ev.getY(1) / size.height) - 0.5f).coerceIn(-1f, 1f)) }
                    MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> { vm.noteOff(base); pos = null; vm.liveMod(0f) }
                }
                true
            }
        ) {
            drawRoundRect(C.well, Offset.Zero, this.size, CornerRadius(16f))
            val paint = android.graphics.Paint().apply { textSize = 11.sp.toPx(); isAntiAlias = true; color = android.graphics.Color.rgb(142, 136, 128) }
            for (k in 0..range.toInt()) {
                val n = base + k
                val x = k / range * this.size.width
                val inScale = p.scale.contains(p.keyRoot, n)
                drawLine(if (inScale) C.gridStrong else C.grid, Offset(x, 0f), Offset(x, this.size.height), if (Math.floorMod(n - p.keyRoot, 12) == 0) 3f else 1f)
                if (Math.floorMod(n - p.keyRoot, 12) == 0) drawContext.canvas.nativeCanvas.drawText(noteName(n), x + 4f, 18f, paint)
            }
            pos?.let {
                drawCircle(C.brass.copy(alpha = 0.25f), 60f, it); drawCircle(C.brass, 18f, it)
                drawContext.canvas.nativeCanvas.drawText(noteName(Math.round(pitchNow)), it.x + 24f, it.y - 24f, paint.apply { textSize = 16.sp.toPx(); color = android.graphics.Color.rgb(232, 163, 61) })
            }
        }
    }
}

/** Sampler set-up: record or import, trim, root note, keys/pads mode, slices. Playing happens on Keys and Pads. */
@Composable
private fun SamplerPanel(vm: StudioViewModel, p: Project, track: Track) {
    val recording by vm.samplerRecording.collectAsState()
    val micGate = rememberMicGate(vm)
    if (track.param(TrackParam.KIND).toInt() != Kind.SAMPLER) {
        Column(Modifier.fillMaxSize().padding(12.dp)) {
            Text(stringResource(R.string.sampler_needs_track), color = C.text2)
            Spacer(Modifier.height(8.dp))
            StudioButton(glyph = Glyph.PLUS, label = stringResource(R.string.add_sampler_track)) { vm.addTrack(Presets.byId("sampler.basic")!!) }
        }
        return
    }
    var peaks by remember(track.samplerSampleId) { mutableStateOf(FloatArray(0)) }
    LaunchedEffect(track.samplerSampleId) { if (track.samplerSampleId >= 0) { vm.audio.flush(); peaks = studio.nigun.audio.NativeEngine.nativePeaks(track.samplerSampleId, 0, -1, 400) } }
    val trackRef = rememberUpdatedState(track)
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            if (!recording) StudioButton(glyph = Glyph.MIC, label = stringResource(R.string.record_sample)) { micGate { vm.startSamplerRecording() } }
            else StudioButton(glyph = Glyph.STOP, label = stringResource(R.string.recording_ellipsis), active = true, activeColor = C.record) { vm.stopSamplerRecording(track.id) }
            SampleImportButton(vm, track)
        }
        if (track.samplerSampleId < 0 || peaks.isEmpty()) { Text(stringResource(R.string.no_sample), Modifier.padding(8.dp), color = C.text2); return@Column }
        Spacer(Modifier.height(8.dp))
        Canvas(Modifier.fillMaxWidth().height(150.dp).androidx_dragSlices(vm, trackRef)) {
            val w = this.size.width; val h = this.size.height; val mid = h / 2
            drawRect(C.well, Offset.Zero, this.size)
            val n = peaks.size / 2
            val s0 = track.param(TrackParam.K1) * w; val s1 = track.param(TrackParam.K2) * w
            for (k in 0 until n) {
                val x = w * k / n
                drawLine(if (x in s0..s1) C.trackColor(track.color) else C.text3, Offset(x, mid - peaks[2 * k + 1] * mid), Offset(x, mid - peaks[2 * k] * mid), 2f)
            }
            if (track.param(TrackParam.K5) > 0.5f) track.slices.forEachIndexed { i, s ->
                drawLine(C.brass, Offset(s * w, 0f), Offset(s * w, h), 2f)
                drawContext.canvas.nativeCanvas.drawText("${i + 1}", s * w + 4f, 16f, android.graphics.Paint().apply { textSize = 12.sp.toPx(); color = android.graphics.Color.rgb(232, 163, 61) })
            } else { drawRect(C.brass, Offset(s0 - 3f, 0f), Size(6f, h)); drawRect(C.brass, Offset(s1 - 3f, 0f), Size(6f, h)) }
        }
        Segmented(listOf(false to stringResource(R.string.mode_keys), true to stringResource(R.string.mode_pads)), track.param(TrackParam.K5) > 0.5f) {
            vm.setParam(track.id, TrackParam.K5, if (it) 1f else 0f)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.horizontalScroll(rememberScrollState()).padding(vertical = 6.dp)) {
            StudioButton(label = stringResource(R.string.auto_slice)) { vm.autoSlice(track.id, 16) }
            StudioButton(label = stringResource(R.string.equal_slices, 8)) { vm.setSlices(track.id, List(8) { it / 8f }) }
            StudioButton(label = stringResource(R.string.equal_slices, 16)) { vm.setSlices(track.id, List(16) { it / 16f }) }
            StudioButton(label = stringResource(R.string.loop_sample), active = track.param(TrackParam.K4) > 0.5f) { vm.toggleParam(track.id, TrackParam.K4) }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Knob(stringResource(R.string.root_note), track.param(TrackParam.K3), 0f, 1f, 0.5f, format = { noteName(24 + Math.round(it * 72)) },
                onStart = vm::beginGesture, onEnd = vm::endGesture) { vm.setParam(track.id, TrackParam.K3, Math.round(it * 72) / 72f) }
            Knob(stringResource(R.string.trim_start), track.param(TrackParam.K1), 0f, 1f, 0f, format = { String.format("%.0f%%", it * 100) },
                onStart = vm::beginGesture, onEnd = vm::endGesture) { vm.setParam(track.id, TrackParam.K1, it) }
            Knob(stringResource(R.string.trim_end), track.param(TrackParam.K2), 0f, 1f, 1f, format = { String.format("%.0f%%", it * 100) },
                onStart = vm::beginGesture, onEnd = vm::endGesture) { vm.setParam(track.id, TrackParam.K2, it) }
        }
    }
}

/** Drag the nearest slice marker (pad mode) or trim handle (keys mode). */
private fun Modifier.androidx_dragSlices(vm: StudioViewModel, trackRef: State<Track>): Modifier = this.then(
    Modifier.pointerInteropFilterCompat(vm, trackRef)
)

@OptIn(ExperimentalComposeUiApi::class)
private fun Modifier.pointerInteropFilterCompat(vm: StudioViewModel, trackRef: State<Track>): Modifier {
    var which = -1
    var w = 1f
    return this.onSizeChanged { w = it.width.toFloat() }.pointerInteropFilter { ev ->
        val t = trackRef.value
        val f = (ev.x / w).coerceIn(0f, 1f)
        val pads = t.param(TrackParam.K5) > 0.5f
        when (ev.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                which = if (pads) t.slices.indices.minByOrNull { abs(t.slices[it] - f) } ?: -1
                else if (abs(t.param(TrackParam.K1) - f) < abs(t.param(TrackParam.K2) - f)) 100 else 101
                vm.beginGesture()
            }
            MotionEvent.ACTION_MOVE -> when {
                which == 100 -> vm.setParam(t.id, TrackParam.K1, min(f, t.param(TrackParam.K2) - 0.01f))
                which == 101 -> vm.setParam(t.id, TrackParam.K2, max(f, t.param(TrackParam.K1) + 0.01f))
                which >= 0 && which < t.slices.size -> vm.setSlices(t.id, t.slices.mapIndexed { i, s -> if (i == which) (if (i == 0) 0f else f) else s })
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> { vm.endGesture(); which = -1 }
        }
        true
    }
}

/** Import button placeholder replaced once the audio importer is available (see SampleImport.kt). */
@Composable
fun SampleImportButton(vm: StudioViewModel, track: Track) { SampleImport(vm, track) }
