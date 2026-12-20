package studio.nigun.ui.screens

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import kotlin.math.abs
import studio.nigun.R
import studio.nigun.StudioViewModel
import studio.nigun.audio.NativeEngine
import studio.nigun.model.*
import studio.nigun.ui.components.*
import studio.nigun.ui.theme.C

/**
 * Audio clip: waveform of the take with draggable trim handles (start/end) and fade handles, zoom
 * (buttons) and a finger pan of the view away from the handles, a double tap to split there, nudge by the
 * grid or by 10 ms, gain, normalise, noise reduction, pitch correction into the maqam (natural / tight /
 * hard, vibrato kept or not) and harmony voices on new tracks. Everything goes through the undo stack.
 */
@Composable
fun AudioClipEditor(vm: StudioViewModel, track: Track, clip: Clip) {
    val project by vm.project.collectAsState()
    val busy by vm.busy.collectAsState()
    val p = project ?: return
    val ref = p.samples.firstOrNull { it.id == clip.sampleId } ?: return
    val spt = 48000.0 * 60.0 / (p.tempo * PPQ)
    val total = ref.frames
    val clipRef = rememberUpdatedState(clip)
    var denoise by remember { mutableFloatStateOf(0.6f) }
    var pitch by remember { mutableFloatStateOf(0.9f) }
    var vibrato by remember { mutableFloatStateOf(0.3f) }
    var style by remember { mutableStateOf(studio.nigun.edit.VocalTools.Style.TIGHT) }
    val report by vm.vocalReport.collectAsState()
    val ui by vm.ui.collectAsState()
    // the view: 1x shows the whole take; zoomed in, it follows a centre the finger pans
    var zoom by remember(clip.sampleId) { mutableFloatStateOf(1f) }
    var center by remember(clip.sampleId) { mutableFloatStateOf(total / 2f) }
    val viewLen = (total / zoom).coerceAtLeast(480f)
    val viewStart = (center - viewLen / 2).coerceIn(0f, (total - viewLen).coerceAtLeast(0f))
    val view = rememberUpdatedState(viewStart to viewLen)
    var peaks by remember(clip.sampleId) { mutableStateOf(FloatArray(0)) }
    LaunchedEffect(clip.sampleId, viewStart.toLong() / 480, viewLen.toLong()) {
        vm.audio.flush(); peaks = NativeEngine.nativePeaks(clip.sampleId, viewStart.toLong(), (viewStart + viewLen).toLong(), 600)
    }
    fun frameToX(f: Float, w: Float) = (f - viewStart) / viewLen * w
    val tickPerFrame = 1.0 / spt

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(10.dp)) {
        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
            Canvas(
                Modifier.fillMaxWidth().height(180.dp).testTag("ac.wave").pointerInput(clip.id) {
                    // double tap: split the clip there
                    detectTapGestures(onDoubleTap = { o ->
                        val (vs, vl) = view.value
                        val c = clipRef.value
                        val f = vs + o.x / size.width * vl
                        vm.splitClip(track.id, c.id, c.start + ((f - c.sampleOffset) * tickPerFrame).toLong())
                    })
                }.pointerInput(clip.id) {
                    var handle = -1
                    var panFrom = 0f
                    detectDragGestures(
                        onDragStart = { o ->
                            val c = clipRef.value
                            val (vs, vl) = view.value
                            fun x(f: Double) = ((f - vs) / vl * size.width).toFloat()
                            val xs = x(c.sampleOffset.toDouble())
                            val xe = x(c.sampleOffset + c.length * spt)
                            val fi = xs + (c.fadeIn * spt / vl * size.width).toFloat()
                            val fo = xe - (c.fadeOut * spt / vl * size.width).toFloat()
                            val top = o.y < size.height * 0.3f
                            val near = listOf(xs, xe, fi, fo).withIndex().filter { (i, _) -> if (top) i >= 2 else i < 2 }.minByOrNull { abs(it.value - o.x) }
                            // away from every handle the finger pans the view (when zoomed in)
                            handle = if (near != null && abs(near.value - o.x) < 48.dp.toPx()) near.index else 9
                            panFrom = center
                            if (handle != 9) vm.beginGesture()
                        },
                        onDragEnd = { if (handle != 9) vm.endGesture() }, onDragCancel = { if (handle != 9) vm.endGesture() },
                    ) { ch, drag ->
                        ch.consume()
                        val (vs, vl) = view.value
                        if (handle == 9) { center = (center - drag.x / size.width * vl).coerceIn(0f, total.toFloat()); return@detectDragGestures }
                        val f = vs + (ch.position.x / size.width).coerceIn(0f, 1f) * vl
                        vm.updateClip(track.id, clip.id) { c ->
                            val endFrame = c.sampleOffset + c.length * spt
                            when (handle) {
                                0 -> { // trim start: keep the end where it is in the song
                                    val nOff = f.toLong().coerceIn(0, endFrame.toLong() - 4800)
                                    val dTicks = ((nOff - c.sampleOffset) / spt).toLong()
                                    c.copy(sampleOffset = nOff, start = (c.start + dTicks).coerceAtLeast(0), length = c.length - dTicks)
                                }
                                1 -> c.copy(length = ((f.coerceAtLeast(c.sampleOffset + 4800f) - c.sampleOffset) / spt).toLong())
                                2 -> c.copy(fadeIn = ((f - c.sampleOffset) / spt).toLong().coerceIn(0, c.length / 2))
                                3 -> c.copy(fadeOut = ((endFrame - f) / spt).toLong().coerceIn(0, c.length / 2))
                                else -> c
                            }
                        }
                    }
                }
            ) {
                val w = size.width; val h = size.height; val mid = h / 2
                drawRect(C.well, Offset.Zero, size)
                val n = peaks.size / 2
                val g = Math.pow(10.0, clip.gainDb / 20.0).toFloat()
                for (k in 0 until n) {
                    val x = w * k / n
                    drawLine(C.text3, Offset(x, mid - (peaks[2 * k + 1] * g).coerceIn(0f, 1f) * mid), Offset(x, mid - (peaks[2 * k] * g).coerceIn(-1f, 0f) * mid), 2f)
                }
                val xs = frameToX(clip.sampleOffset.toFloat(), w)
                val xe = frameToX((clip.sampleOffset + clip.length * spt).toFloat(), w)
                drawRect(C.trackColor(track.color).copy(alpha = 0.18f), Offset(xs, 0f), Size(xe - xs, h))
                for (k in 0 until n) {
                    val x = w * k / n
                    if (x < xs || x > xe) continue
                    drawLine(C.trackColor(track.color), Offset(x, mid - (peaks[2 * k + 1] * g).coerceIn(0f, 1f) * mid), Offset(x, mid - (peaks[2 * k] * g).coerceIn(-1f, 0f) * mid), 2f)
                }
                val fi = xs + (clip.fadeIn * spt).toFloat() / viewLen * w
                val fo = xe - (clip.fadeOut * spt).toFloat() / viewLen * w
                drawLine(C.text, Offset(xs, h), Offset(fi, 0f), 2f); drawLine(C.text, Offset(fo, 0f), Offset(xe, h), 2f)
                drawCircle(C.brass, 12f, Offset(fi, 12f)); drawCircle(C.brass, 12f, Offset(fo, 12f))
                drawRect(C.brass, Offset(xs - 3f, 0f), Size(6f, h)); drawRect(C.brass, Offset(xe - 3f, 0f), Size(6f, h))
            }
        }
        Text(String.format("%.2f s · %s", p.ticksToSeconds(clip.length), ref.name), color = C.text2, style = MaterialTheme.typography.bodySmall)
        Text(stringResource(R.string.ac_wave_hint), color = C.text3, style = MaterialTheme.typography.bodySmall)
        // view and placement: zoom, nudge by the grid or by 10 ms (undoable like every edit)
        Row(Modifier.horizontalScroll(rememberScrollState()).padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            StudioButton(Modifier.testTag("ac.zoomOut"), glyph = Glyph.ZOOM_OUT, description = stringResource(R.string.zoom_out)) { zoom = (zoom / 2f).coerceAtLeast(1f) }
            StudioButton(Modifier.testTag("ac.zoomIn"), glyph = Glyph.ZOOM_IN, description = stringResource(R.string.zoom_in)) {
                if (zoom == 1f) center = (clip.sampleOffset + clip.length * spt / 2).toFloat()
                zoom = (zoom * 2f).coerceAtMost(256f)
            }
            StudioButton(Modifier.testTag("ac.fit"), label = stringResource(R.string.ac_fit)) {
                val len = (clip.length * spt).toFloat()
                zoom = (total / (len * 1.15f)).coerceIn(1f, 256f); center = clip.sampleOffset + len / 2
            }
            val ms10 = (0.01 * p.tempo / 60.0 * PPQ).toLong().coerceAtLeast(1)
            StudioButton(Modifier.testTag("ac.nudgeGridL"), label = "◀ " + stringResource(R.string.ac_grid)) { vm.nudgeClip(track.id, clip.id, -ui.gridTicks) }
            StudioButton(Modifier.testTag("ac.nudgeGridR"), label = stringResource(R.string.ac_grid) + " ▶") { vm.nudgeClip(track.id, clip.id, ui.gridTicks) }
            StudioButton(Modifier.testTag("ac.nudgeL"), label = "−10 ms") { vm.nudgeClip(track.id, clip.id, -ms10) }
            StudioButton(Modifier.testTag("ac.nudgeR"), label = "+10 ms") { vm.nudgeClip(track.id, clip.id, ms10) }
        }
        SectionTitle(stringResource(R.string.gain))
        ValueSlider(stringResource(R.string.gain), clip.gainDb, -24f, 24f, format = { String.format("%+.1f dB", it) }, onStart = vm::beginGesture, onEnd = vm::endGesture) { v ->
            vm.updateClip(track.id, clip.id) { it.copy(gainDb = v) }
        }
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            StudioButton(label = stringResource(R.string.normalize)) { vm.normalizeClip(track.id, clip.id) }
            StudioButton(label = stringResource(R.string.fade_in) + " 0") { vm.updateClip(track.id, clip.id) { it.copy(fadeIn = 0) } }
            StudioButton(label = stringResource(R.string.fade_out) + " 0") { vm.updateClip(track.id, clip.id) { it.copy(fadeOut = 0) } }
        }
        SectionTitle(stringResource(R.string.denoise))
        ValueSlider(stringResource(R.string.strength), denoise, 0.1f, 1f, format = { String.format("%.0f%%", it * 100) }) { denoise = it }
        StudioButton(label = stringResource(R.string.denoise), enabled = !busy) { vm.processAudioClip(track.id, clip.id, 0, denoise) }
        SectionTitle(stringResource(R.string.pitch_correct) + " · " + studio.nigun.model.NOTE_NAMES_SHARP[p.keyRoot] + " " + studio.nigun.ui.scaleName(p.scale))
        Text(stringResource(if (p.scale.isMaqam) R.string.pc_desc_maqam else R.string.pc_desc_scale), color = C.text2, style = MaterialTheme.typography.bodySmall)
        Segmented(studio.nigun.edit.VocalTools.Style.entries.map { it to stringResource(pcStyleLabel(it)) }, style, Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
            style = it; vibrato = it.vibrato
        }
        ValueSlider(stringResource(R.string.strength), pitch, 0.1f, 1f, format = { String.format("%.0f%%", it * 100) }) { pitch = it }
        ValueSlider(stringResource(R.string.pc_vibrato), vibrato, 0f, 1f, format = { String.format("%.0f%%", it * 100) }) { vibrato = it }
        StudioButton(Modifier.testTag("ac.correct"), label = stringResource(R.string.pitch_correct), enabled = !busy) {
            vm.correctVocal(track.id, clip.id, pitch, style.speedMs, vibrato)
        }
        report?.let { r ->
            Text(stringResource(R.string.pc_report, r.notes, r.errorBeforeCents, r.errorAfterCents), color = C.text2, style = MaterialTheme.typography.bodySmall)
        }
        SectionTitle(stringResource(R.string.harmony))
        Text(stringResource(if (p.scale.isMaqam) R.string.harm_desc_maqam else R.string.harm_desc_scale), color = C.text2, style = MaterialTheme.typography.bodySmall)
        Row(Modifier.horizontalScroll(rememberScrollState()).padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            studio.nigun.edit.VocalTools.harmoniesFor(p).forEach { h ->
                StudioButton(Modifier.testTag("ac.harmony.${h.name}"), glyph = Glyph.PLUS, label = stringResource(studio.nigun.harmonyLabel(h)), enabled = !busy) {
                    vm.addHarmony(track.id, clip.id, h)
                }
            }
        }
        if (clip.originalSampleId >= 0) {
            Spacer(Modifier.height(8.dp))
            StudioButton(label = stringResource(R.string.revert)) { vm.revertAudioClip(track.id, clip.id) }
        }
        if (busy) Row { CircularProgressIndicator(color = C.brass); Text("  " + stringResource(R.string.processing), color = C.text2) }
    }
}

internal fun pcStyleLabel(s: studio.nigun.edit.VocalTools.Style): Int = when (s) {
    studio.nigun.edit.VocalTools.Style.NATURAL -> R.string.pc_natural
    studio.nigun.edit.VocalTools.Style.TIGHT -> R.string.pc_tight
    studio.nigun.edit.VocalTools.Style.HARD -> R.string.pc_hard
}
