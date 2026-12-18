package studio.nigun.ui.screens

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectDragGestures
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
 * Audio clip: waveform of the whole take with draggable trim handles (start/end) and fade
 * handles, gain, normalise, noise reduction and gentle pitch correction (both reversible).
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
    var pitch by remember { mutableFloatStateOf(0.6f) }
    var peaks by remember(clip.sampleId) { mutableStateOf(FloatArray(0)) }
    LaunchedEffect(clip.sampleId) { vm.audio.flush(); peaks = NativeEngine.nativePeaks(clip.sampleId, 0, total, 600) }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(10.dp)) {
        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
            Canvas(
                Modifier.fillMaxWidth().height(180.dp).pointerInput(clip.id) {
                    var handle = -1
                    detectDragGestures(
                        onDragStart = { o ->
                            val c = clipRef.value
                            val xs = c.sampleOffset.toFloat() / total * size.width
                            val xe = (c.sampleOffset + c.length * spt).toFloat() / total * size.width
                            val fi = xs + (c.fadeIn * spt).toFloat() / total * size.width
                            val fo = xe - (c.fadeOut * spt).toFloat() / total * size.width
                            val top = o.y < size.height * 0.3f
                            handle = listOf(xs, xe, fi, fo).withIndex().filter { (i, _) -> if (top) i >= 2 else i < 2 }.minByOrNull { abs(it.value - o.x) }?.index ?: -1
                            vm.beginGesture()
                        },
                        onDragEnd = { vm.endGesture() }, onDragCancel = { vm.endGesture() },
                    ) { ch, _ ->
                        ch.consume()
                        val f = (ch.position.x / size.width).coerceIn(0f, 1f) * total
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
                val xs = clip.sampleOffset.toFloat() / total * w
                val xe = ((clip.sampleOffset + clip.length * spt) / total * w).toFloat()
                drawRect(C.trackColor(track.color).copy(alpha = 0.18f), Offset(xs, 0f), Size(xe - xs, h))
                for (k in 0 until n) {
                    val x = w * k / n
                    if (x < xs || x > xe) continue
                    drawLine(C.trackColor(track.color), Offset(x, mid - (peaks[2 * k + 1] * g).coerceIn(0f, 1f) * mid), Offset(x, mid - (peaks[2 * k] * g).coerceIn(-1f, 0f) * mid), 2f)
                }
                val fi = xs + (clip.fadeIn * spt).toFloat() / total * w
                val fo = xe - (clip.fadeOut * spt).toFloat() / total * w
                drawLine(C.text, Offset(xs, h), Offset(fi, 0f), 2f); drawLine(C.text, Offset(fo, 0f), Offset(xe, h), 2f)
                drawCircle(C.brass, 12f, Offset(fi, 12f)); drawCircle(C.brass, 12f, Offset(fo, 12f))
                drawRect(C.brass, Offset(xs - 3f, 0f), Size(6f, h)); drawRect(C.brass, Offset(xe - 3f, 0f), Size(6f, h))
            }
        }
        Text(String.format("%.2f s · %s", p.ticksToSeconds(clip.length), ref.name), color = C.text2, style = MaterialTheme.typography.bodySmall)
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
        ValueSlider(stringResource(R.string.strength), pitch, 0.1f, 1f, format = { String.format("%.0f%%", it * 100) }) { pitch = it }
        StudioButton(label = stringResource(R.string.pitch_correct), enabled = !busy) { vm.processAudioClip(track.id, clip.id, 1, pitch) }
        if (clip.originalSampleId >= 0) {
            Spacer(Modifier.height(8.dp))
            StudioButton(label = stringResource(R.string.revert)) { vm.revertAudioClip(track.id, clip.id) }
        }
        if (busy) Row { CircularProgressIndicator(color = C.brass); Text("  " + stringResource(R.string.processing), color = C.text2) }
    }
}
