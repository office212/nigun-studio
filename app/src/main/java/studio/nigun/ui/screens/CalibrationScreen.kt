package studio.nigun.ui.screens

import android.Manifest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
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
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.locks.LockSupport
import kotlin.math.abs
import kotlinx.coroutines.delay
import studio.nigun.R
import studio.nigun.RecState
import studio.nigun.StudioViewModel
import studio.nigun.audio.NativeEngine
import studio.nigun.audio.TrackParam
import studio.nigun.model.TrackType
import studio.nigun.ui.components.*
import studio.nigun.ui.theme.C
import studio.nigun.ui.theme.NumberStyle

/** Pure statistics for the tap test (unit tested). Times in milliseconds on the same monotonic clock. */
internal object TapStats {
    /** Offset of each tap from the nearest click, keeping only plausible ones (-200..+500 ms). */
    fun offsets(clicks: List<Double>, taps: List<Double>): List<Double> = taps.mapNotNull { t ->
        val c = clicks.minByOrNull { abs(t - it - 150.0) } ?: return@mapNotNull null
        (t - c).takeIf { it in -200.0..500.0 }
    }
    fun median(v: List<Double>): Double = v.sorted().let { s -> if (s.isEmpty()) Double.NaN else if (s.size % 2 == 1) s[s.size / 2] else (s[s.size / 2 - 1] + s[s.size / 2]) / 2 }
    /** Half the interquartile range: how consistent the taps were. */
    fun spread(v: List<Double>): Double = v.sorted().let { s -> if (s.size < 4) Double.NaN else (s[(s.size * 3) / 4] - s[s.size / 4]) / 2 }
}

@Composable
fun CalibrationScreen(vm: StudioViewModel) {
    val info by vm.audio.info.collectAsState()
    LaunchedEffect(Unit) { while (true) { vm.audio.refreshInfo(); delay(1000) } }
    Column(Modifier.fillMaxSize()) {
        MxHeader(vm, stringResource(R.string.more_calibration))
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            var stored by remember { mutableIntStateOf(vm.prefs.roundTripFrames) }
            MxCard(stringResource(R.string.cal_current)) {
                val reported = (maxOf(0f, info.latencyMs) + maxOf(0f, info.inputLatencyMs))
                Row(Modifier.fillMaxWidth()) {
                    MxReadout(stringResource(R.string.cal_compensation),
                        if (stored > 0) String.format("%.1f ms", stored / 48f) else stringResource(R.string.cal_not_calibrated), Modifier.weight(1f),
                        color = if (stored > 0) C.sage else C.warn)
                    MxReadout(stringResource(R.string.cal_reported_rt), if (info.latencyMs >= 0) String.format("%.1f ms", reported) else "—", Modifier.weight(1f))
                }
                Row(Modifier.fillMaxWidth()) {
                    MxReadout(stringResource(R.string.st_out_latency), if (info.latencyMs >= 0) String.format("%.1f ms", info.latencyMs) else "—", Modifier.weight(1f))
                    MxReadout(stringResource(R.string.st_in_latency), if (info.inputLatencyMs >= 0) String.format("%.1f ms", info.inputLatencyMs) else "—", Modifier.weight(1f))
                }
                Text(stringResource(if (stored > 0) R.string.cal_used_measured else R.string.cal_used_reported,
                    String.format("%.1f", vm.audio.recordingCompensationFrames() / 48f)), color = C.text2, style = MaterialTheme.typography.bodySmall)
                if (stored > 0) StudioButton(Modifier.padding(top = 6.dp), glyph = Glyph.UNDO, label = stringResource(R.string.cal_reset)) {
                    vm.prefs.roundTripFrames = -1; stored = -1
                }
            }
            LoopbackCard(vm) { stored = it }
            TapCard(vm)
        }
    }
}

@Composable
private fun LoopbackCard(vm: StudioViewModel, onStored: (Int) -> Unit) {
    val ctx = LocalContext.current
    var running by remember { mutableStateOf(false) }
    var result by remember { mutableStateOf<Int?>(null) }   // frames, -2 failed
    var go by remember { mutableIntStateOf(0) }
    val mic = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        vm.prefs.micAsked = true
        if (ok) go++ else vm.toast(R.string.msg_mic_denied)
    }
    LaunchedEffect(go) {
        if (go == 0) return@LaunchedEffect
        running = true; result = null
        vm.stop()
        vm.audio.setInputEnabled(true)
        delay(400)                       // let the duplex stream settle
        NativeEngine.nativeStartCalibration()
        var r = -1
        var waited = 0
        while (r == -1 && waited < 15_000) { delay(100); waited += 100; r = NativeEngine.nativeCalibrationResult() }
        result = if (r >= 0) r else -2
        if (r >= 0) { vm.prefs.roundTripFrames = r; onStored(r) }
        running = false
        if (!vm.prefs.monitoring && vm.ui.value.rec == RecState.IDLE) vm.audio.setInputEnabled(false)
    }
    MxCard(stringResource(R.string.cal_loopback)) {
        Text(stringResource(R.string.cal_loopback_desc), color = C.text2, style = MaterialTheme.typography.bodyMedium)
        if (vm.audio.isBluetoothOutput()) Text(stringResource(R.string.cal_bt_note), color = C.warn, style = MaterialTheme.typography.bodySmall,
            modifier = Modifier.padding(top = 4.dp))
        Spacer(Modifier.height(8.dp))
        StudioButton(Modifier.fillMaxWidth().height(56.dp), glyph = Glyph.HEADPHONES,
            label = stringResource(if (running) R.string.cal_measuring else R.string.cal_start), active = !running, enabled = !running) {
            if (ctx.granted(Manifest.permission.RECORD_AUDIO)) go++ else mic.launch(Manifest.permission.RECORD_AUDIO)
        }
        result?.let { r ->
            if (r >= 0) {
                Text(String.format("%.1f ms", r / 48f), color = C.sage, style = NumberStyle.copy(fontSize = 34.sp), modifier = Modifier.padding(top = 8.dp))
                Text(stringResource(R.string.cal_loopback_ok, r), color = C.text2, style = MaterialTheme.typography.bodySmall)
            } else Text(stringResource(R.string.cal_loopback_failed), color = C.warn, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(top = 8.dp))
        }
    }
}

@Composable
private fun TapCard(vm: StudioViewModel) {
    val project by vm.project.collectAsState()
    val p = project
    // a click source: an audible drum track (rim), otherwise an audible instrument (high note)
    val audible = p?.tracks?.filter { it.param(TrackParam.MUTE) < 0.5f && it.type != TrackType.AUDIO } ?: emptyList()
    val source = audible.firstOrNull { it.type == TrackType.DRUMS }?.let { it.slot to 37 } ?: audible.firstOrNull()?.let { it.slot to 84 }
    val clicks = remember { CopyOnWriteArrayList<Double>() }
    val taps = remember { mutableStateListOf<Double>() }
    var running by remember { mutableStateOf(false) }
    var thread by remember { mutableStateOf<Thread?>(null) }
    val total = 16
    val interval = 600L
    DisposableEffect(Unit) { onDispose { thread?.interrupt() } }

    fun start() {
        val (slot, note) = source ?: return
        vm.stop()
        clicks.clear(); taps.clear(); running = true
        thread?.interrupt()
        thread = Thread({
            // scheduled on its own thread with park-until-deadline: no UI-frame jitter in the click times
            val t0 = System.nanoTime() + 800_000_000L
            try {
                for (k in 0 until total + 4) {
                    val at = t0 + k * interval * 1_000_000L
                    while (true) { val w = at - System.nanoTime(); if (w <= 0) break; LockSupport.parkNanos(w); if (Thread.interrupted()) throw InterruptedException() }
                    NativeEngine.nativeLive(NativeEngine.LIVE_NOTE_ON, slot, note, 0.9f)
                    clicks += System.nanoTime() / 1e6
                    LockSupport.parkNanos(60_000_000L)
                    NativeEngine.nativeLive(NativeEngine.LIVE_NOTE_OFF, slot, note, 0f)
                }
                LockSupport.parkNanos(interval * 1_000_000L)
            } catch (_: InterruptedException) {}
        }, "nigun-tap-clicks").apply { priority = Thread.MAX_PRIORITY; start() }
    }
    LaunchedEffect(running) {
        while (running) {
            delay(100)
            if (taps.size >= total || thread?.isAlive == false) running = false
        }
        thread?.interrupt()
    }

    MxCard(stringResource(R.string.cal_tap)) {
        Text(stringResource(R.string.cal_tap_desc, total), color = C.text2, style = MaterialTheme.typography.bodyMedium)
        if (source == null) {
            Text(stringResource(R.string.cal_tap_no_track), color = C.warn, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 6.dp))
            return@MxCard
        }
        Spacer(Modifier.height(8.dp))
        if (!running) StudioButton(Modifier.fillMaxWidth(), glyph = Glyph.METRONOME, label = stringResource(R.string.cal_tap_start), active = true) { start() }
        val tapLabel = stringResource(R.string.cal_tap_here)
        Box(
            Modifier.fillMaxWidth().height(160.dp).padding(top = 8.dp).clip(studio.nigun.ui.theme.Shapes.large)
                .background(if (running) C.surface3 else C.surface)
                .semantics { contentDescription = tapLabel; role = Role.Button }
                .pointerInput(running) {
                    if (!running) return@pointerInput
                    awaitEachGesture {
                        val d = awaitFirstDown()
                        taps += d.uptimeMillis.toDouble()   // MotionEvent time: the same monotonic clock as System.nanoTime
                        d.consume()
                    }
                },
            contentAlignment = Alignment.Center,
        ) {
            Text(if (running) "$tapLabel · ${taps.size}/$total" else tapLabel, color = if (running) C.brass else C.text2,
                style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
        }
        if (!running && taps.isNotEmpty()) {
            val off = TapStats.offsets(clicks.toList(), taps.toList())
            if (off.size >= 8) {
                val med = TapStats.median(off)
                Text(String.format("%.0f ms", med), color = C.brass, style = NumberStyle.copy(fontSize = 34.sp), modifier = Modifier.padding(top = 8.dp))
                Text(stringResource(R.string.cal_tap_result, off.size, String.format("%.0f", TapStats.spread(off))), color = C.text2,
                    style = MaterialTheme.typography.bodySmall)
            } else Text(stringResource(R.string.cal_tap_too_few), color = C.warn, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(top = 8.dp))
        }
    }
}
