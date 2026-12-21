@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package studio.nigun.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.view.Surface
import androidx.camera.view.PreviewView
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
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
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.LocalLifecycleOwner
import java.util.Locale
import java.util.concurrent.Executors
import kotlinx.coroutines.flow.MutableStateFlow
import studio.nigun.R
import studio.nigun.Screen
import studio.nigun.StudioViewModel
import studio.nigun.camera.*
import studio.nigun.ui.components.*
import studio.nigun.ui.theme.C
import studio.nigun.ui.theme.NumberStyle

// ---------------------------------------------------------------------------------------------- shared

internal fun problemTitle(p: Problem): Int = when (p) {
    Problem.PERMISSION_DENIED -> R.string.diag_p_PERMISSION_DENIED_t
    Problem.PERMISSION_BLOCKED -> R.string.diag_p_PERMISSION_BLOCKED_t
    Problem.NO_CAMERA -> R.string.diag_p_NO_CAMERA_t
    Problem.PROVIDER_FAILED -> R.string.diag_p_PROVIDER_FAILED_t
    Problem.CAMERA_IN_USE -> R.string.diag_p_CAMERA_IN_USE_t
    Problem.CAMERA_DISABLED -> R.string.diag_p_CAMERA_DISABLED_t
    Problem.DO_NOT_DISTURB -> R.string.diag_p_DO_NOT_DISTURB_t
    Problem.BIND_FAILED -> R.string.diag_p_BIND_FAILED_t
    Problem.STARTING_SLOW -> R.string.diag_p_STARTING_SLOW_t
    Problem.NO_FRAMES -> R.string.diag_p_NO_FRAMES_t
    Problem.BLACK_FRAMES -> R.string.diag_p_BLACK_FRAMES_t
    Problem.MODEL_FAILED -> R.string.diag_p_MODEL_FAILED_t
    Problem.MODEL_SLOW -> R.string.diag_p_MODEL_SLOW_t
    Problem.NO_RESULTS -> R.string.diag_p_NO_RESULTS_t
    Problem.DETECT_ERRORS -> R.string.diag_p_DETECT_ERRORS_t
    Problem.MODEL_COMPRESSED -> R.string.diag_p_MODEL_COMPRESSED_t
    Problem.GPU_FALLBACK -> R.string.diag_p_GPU_FALLBACK_t
    Problem.LOW_FPS -> R.string.diag_p_LOW_FPS_t
    Problem.DARK -> R.string.diag_p_DARK_t
    Problem.NO_HAND -> R.string.diag_p_NO_HAND_t
}

internal fun problemBody(p: Problem): Int = when (p) {
    Problem.PERMISSION_DENIED -> R.string.diag_p_PERMISSION_DENIED_b
    Problem.PERMISSION_BLOCKED -> R.string.diag_p_PERMISSION_BLOCKED_b
    Problem.NO_CAMERA -> R.string.diag_p_NO_CAMERA_b
    Problem.PROVIDER_FAILED -> R.string.diag_p_PROVIDER_FAILED_b
    Problem.CAMERA_IN_USE -> R.string.diag_p_CAMERA_IN_USE_b
    Problem.CAMERA_DISABLED -> R.string.diag_p_CAMERA_DISABLED_b
    Problem.DO_NOT_DISTURB -> R.string.diag_p_DO_NOT_DISTURB_b
    Problem.BIND_FAILED -> R.string.diag_p_BIND_FAILED_b
    Problem.STARTING_SLOW -> R.string.diag_p_STARTING_SLOW_b
    Problem.NO_FRAMES -> R.string.diag_p_NO_FRAMES_b
    Problem.BLACK_FRAMES -> R.string.diag_p_BLACK_FRAMES_b
    Problem.MODEL_FAILED -> R.string.diag_p_MODEL_FAILED_b
    Problem.MODEL_SLOW -> R.string.diag_p_MODEL_SLOW_b
    Problem.NO_RESULTS -> R.string.diag_p_NO_RESULTS_b
    Problem.DETECT_ERRORS -> R.string.diag_p_DETECT_ERRORS_b
    Problem.MODEL_COMPRESSED -> R.string.diag_p_MODEL_COMPRESSED_b
    Problem.GPU_FALLBACK -> R.string.diag_p_GPU_FALLBACK_b
    Problem.LOW_FPS -> R.string.diag_p_LOW_FPS_b
    Problem.DARK -> R.string.diag_p_DARK_b
    Problem.NO_HAND -> R.string.diag_p_NO_HAND_b
}

/** A problem in plain words with its likely causes, the exact last error, and actions. */
@Composable
internal fun ProblemCard(p: Problem, modifier: Modifier = Modifier, actions: @Composable () -> Unit = {}) {
    val diag by CameraDiag.state.collectAsState()
    Column(modifier.panel(studio.nigun.ui.theme.Dim.rLarge).padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(12.dp).clip(RoundedCornerShape(50)).background(if (p.blocking) C.record else C.warn))
            Spacer(Modifier.width(8.dp))
            Text(stringResource(problemTitle(p)), Modifier.semantics { heading() }, color = C.text, style = MaterialTheme.typography.titleMedium)
        }
        Text(stringResource(problemBody(p)), color = C.text2, style = MaterialTheme.typography.bodyMedium)
        if (p.blocking) diag.lastError?.let {
            // exact exception text, always left-to-right
            Text(it, color = C.warn, style = MaterialTheme.typography.bodySmall.copy(textDirection = TextDirection.Ltr))
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) { actions() }
    }
}

// ---------------------------------------------------------------------------------------------- screen

/**
 * Camera diagnostics: runs its own camera and hand-model pipeline and shows, live and in plain language,
 * every stage from the permission to the hand-model answers, with the exact errors and a copyable report.
 */
@Composable
fun CameraDiagnosticsScreen(vm: StudioViewModel) {
    val ctx = LocalContext.current
    val hasCamera = remember { ctx.packageManager.hasSystemFeature(PackageManager.FEATURE_CAMERA_ANY) }
    val gate = rememberCameraPermission(vm)
    val landscape = LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE
    LaunchedEffect(Unit) { initDeviceInfo(ctx) }

    // Panes do not scroll themselves: the screen scrolls them (one column in portrait, two in landscape).
    val live: @Composable (Modifier) -> Unit = { m ->
        if (hasCamera && gate.ui == PermUi.GRANTED) DiagPipeline(vm, m)
        else Column(m.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            DiagHeader(vm)
            val p = if (gate.ui == PermUi.SETTINGS) Problem.PERMISSION_BLOCKED else if (hasCamera) Problem.PERMISSION_DENIED else Problem.NO_CAMERA
            ProblemCard(p, Modifier.fillMaxWidth()) {
                if (gate.ui == PermUi.SETTINGS) StudioButton(label = stringResource(R.string.diag_open_settings), glyph = Glyph.GEAR, active = true) { ctx.openAppSettings() }
                if (hasCamera) StudioButton(label = stringResource(R.string.air_perm_allow), glyph = Glyph.CAMERA, active = gate.ui != PermUi.SETTINGS) { gate.ask() }
            }
            ReportButtons()
        }
    }
    if (landscape) Row(Modifier.fillMaxSize()) {
        Column(Modifier.weight(0.5f).fillMaxHeight().verticalScroll(rememberScrollState())) { live(Modifier.fillMaxWidth()) }
        Column(Modifier.weight(0.5f).fillMaxHeight().verticalScroll(rememberScrollState()).padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)) { DiagDetails() }
    } else {
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
            live(Modifier.fillMaxWidth())
            Column(Modifier.padding(horizontal = 14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) { DiagDetails() }
            Spacer(Modifier.height(24.dp))
        }
    }
}

@Composable
private fun DiagHeader(vm: StudioViewModel) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
        StudioButton(Modifier.graphicsLayer { if (rtl) scaleX = -1f }, glyph = Glyph.BACK, description = stringResource(R.string.back)) {
            if (!vm.back()) vm.tab(Screen.PLAY)
        }
        Spacer(Modifier.width(10.dp))
        Text(stringResource(R.string.diag_title), Modifier.weight(1f).semantics { heading() }, color = C.text, style = MaterialTheme.typography.titleLarge)
    }
    Text(stringResource(R.string.diag_intro), color = C.text2, style = MaterialTheme.typography.bodyMedium)
}

/** The live part: own camera + hand model, preview with the detected points, status and actions. */
@Composable
private fun DiagPipeline(vm: StudioViewModel, modifier: Modifier) {
    val ctx = LocalContext.current
    val owner = LocalLifecycleOwner.current
    val view = LocalView.current
    val points = remember { MutableStateFlow<List<FloatArray>>(emptyList()) }
    var front by remember { mutableStateOf(AirSettings.config.value.front) }
    val tracker = remember {
        HandTracker(ctx.applicationContext) { frame, _, _ -> points.value = frame.hands.map { it.xy } }
    }
    val executor = remember { Executors.newSingleThreadExecutor { Thread(it, "nigun-diag-analysis") } }
    val binder = remember {
        CameraBinder(ctx, owner, executor, tracker.analyzer, frameCount = { tracker.framesIn.get() }, onNewBinding = { tracker.newBinding() })
    }
    DisposableEffect(Unit) {
        tracker.start(minConfidence = AirSettings.config.value.confidence)
        binder.start()
        onDispose { binder.release(); tracker.close(); executor.shutdown() }
    }
    LaunchedEffect(Unit) {
        val a = RateMeter(); val b = RateMeter()
        while (true) { kotlinx.coroutines.delay(300); tracker.publish(a, b) }
    }
    val previewView = remember {
        PreviewView(ctx).apply {
            scaleType = PreviewView.ScaleType.FIT_CENTER
            implementationMode = PreviewView.ImplementationMode.COMPATIBLE
        }
    }
    val status by binder.status.collectAsState()
    val cfg = AirSettings.config.collectAsState().value
    val lens = remember(status.lenses, front) { CameraBinder.pick(status.lenses, front, cfg.backLensId) }
    val landscape = LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE
    LaunchedEffect(lens, landscape) {
        val l = lens ?: return@LaunchedEffect
        tracker.mirror = l.front
        tracker.realtimeClock = l.realtimeClock
        binder.bind(l, view.display?.rotation ?: Surface.ROTATION_0, cfg.fps60 && l.supports60, previewView.surfaceProvider)
    }
    val diag by CameraDiag.state.collectAsState()
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) { while (true) { kotlinx.coroutines.delay(500); now = System.currentTimeMillis() } }
    val problems = remember(diag, now) { DiagRules.problems(diag, now) }
    val hands by points.collectAsState()
    val camPrefs = remember { CameraPrefs(ctx) }
    var gpu by remember { mutableStateOf(camPrefs.useGpu) }

    Column(modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        DiagHeader(vm)
        // live picture with the hand points: shows at a glance whether frames arrive and hands are found
        Box(Modifier.fillMaxWidth().heightIn(max = 260.dp).clip(studio.nigun.ui.theme.Shapes.medium).background(Color.Black), contentAlignment = Alignment.Center) {
            val aspect = if (landscape) 4f / 3f else 3f / 4f
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                Box(Modifier.aspectRatio(aspect, matchHeightConstraintsFirst = true)) {
                    AndroidView({ previewView }, Modifier.fillMaxSize())
                    val dot = C.brass
                    Canvas(Modifier.fillMaxSize()) {
                        for (xy in hands) for (i in 0 until Lm.COUNT) drawCircle(dot, 5f, Offset(xy[i * 2] * size.width, xy[i * 2 + 1] * size.height))
                    }
                }
            }
            Text(String.format(Locale.US, "%.0f fps · %.0f fps", diag.inFps, diag.resultFps), Modifier.align(Alignment.TopStart).padding(6.dp)
                .clip(RoundedCornerShape(6.dp)).background(Color(0xAA000000)).padding(horizontal = 6.dp, vertical = 2.dp),
                color = Color(0xFFF3EDE2), style = NumberStyle.copy(fontSize = 12.sp))
        }
        // verdict
        if (problems.none { it.blocking }) {
            Column(Modifier.fillMaxWidth().panel(studio.nigun.ui.theme.Dim.rLarge).padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                val streaming = diag.results > 0
                Text(stringResource(if (streaming) R.string.diag_ok else R.string.diag_checking), color = if (streaming) C.sage else C.text2,
                    style = MaterialTheme.typography.titleMedium)
                if (streaming) Text(stringResource(if (diag.hands > 0) R.string.diag_ok_hand else R.string.diag_ok_show_hand), color = C.text2,
                    style = MaterialTheme.typography.bodyMedium)
            }
        }
        for (p in problems.take(3)) ProblemCard(p, Modifier.fillMaxWidth())
        // actions
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            StudioButton(label = stringResource(R.string.air_cam_retry), glyph = Glyph.LOOP) { binder.retry() }
            StudioButton(label = stringResource(R.string.air_cam_safer), glyph = Glyph.CAMERA) { binder.safer() }
            if (status.lenses.any { it.front } && status.lenses.any { !it.front })
                StudioButton(label = stringResource(R.string.diag_switch_camera), glyph = Glyph.CAMERA) { front = !front }
            StudioButton(label = stringResource(R.string.diag_restart_model), glyph = Glyph.HAND) { tracker.setGpu(gpu) }
        }
        ToggleRow(stringResource(R.string.air_gpu), gpu, sub = stringResource(R.string.air_gpu_sub)) { v -> gpu = v; tracker.setGpu(v) }
        ReportButtons()
    }
}

@Composable
private fun ReportButtons() {
    val ctx = LocalContext.current
    var copied by remember { mutableStateOf(false) }
    val shareTitle = stringResource(R.string.diag_share_title)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        StudioButton(label = stringResource(if (copied) R.string.diag_copied else R.string.diag_copy), glyph = if (copied) Glyph.CHECK else Glyph.COPY, active = true) {
            val text = DiagReport.format(CameraDiag.state.value, System.currentTimeMillis())
            val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
            runCatching { cm?.setPrimaryClip(ClipData.newPlainText(shareTitle, text)) }.onSuccess { copied = true }
                .onFailure { CameraDiag.error("clipboard", it.message) }
        }
        StudioButton(label = stringResource(R.string.diag_share), glyph = Glyph.SHARE) {
            val text = DiagReport.format(CameraDiag.state.value, System.currentTimeMillis())
            val send = Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_SUBJECT, shareTitle)
                putExtra(Intent.EXTRA_TEXT, text)
            }
            runCatching { ctx.startActivity(Intent.createChooser(send, shareTitle).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
                .onFailure { CameraDiag.error("share", it.message) }
        }
    }
    Text(stringResource(R.string.diag_report_note), color = C.text3, style = MaterialTheme.typography.bodySmall)
}

/** Every number, in sections. */
@Composable
private fun DiagDetails() {
    val d by CameraDiag.state.collectAsState()
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) { while (true) { kotlinx.coroutines.delay(500); now = System.currentTimeMillis() } }
    val unknown = stringResource(R.string.diag_unknown)
    val none = stringResource(R.string.diag_none)
    val never = stringResource(R.string.diag_never)
    @Composable fun ago(t: Long) = if (t <= 0) never else stringResource(R.string.diag_seconds_ago, ((now - t) / 1000).toInt().coerceAtLeast(0))
    fun f1(v: Float) = String.format(Locale.US, "%.1f", v)

    Section(stringResource(R.string.diag_sec_permission)) {
        KV(stringResource(R.string.diag_perm_camera), stringResource(when (d.permission) {
            PermState.GRANTED -> R.string.diag_perm_granted
            PermState.NOT_ASKED -> R.string.diag_perm_not_asked
            PermState.ASKING -> R.string.diag_perm_asking
            PermState.DENIED_CAN_ASK -> R.string.diag_perm_denied
            PermState.DENIED_BLOCKED -> R.string.diag_perm_blocked
            PermState.UNKNOWN -> R.string.diag_perm_unknown
        }), bad = d.permission != PermState.GRANTED)
    }
    Section(stringResource(R.string.diag_sec_camera)) {
        val facing = stringResource(if (d.lensFront == true) R.string.diag_front else R.string.diag_back)
        KV(stringResource(R.string.diag_opened), d.lensId?.let { stringResource(R.string.diag_lens_value, facing, it, f1(d.lensFocalMm)) } ?: none)
        KV(stringResource(R.string.diag_config), d.config ?: none, ltr = true)
        KV(stringResource(R.string.diag_preview_size), d.previewSize ?: unknown, ltr = true)
        KV(stringResource(R.string.diag_analysis_size), d.analysisSize ?: unknown, ltr = true)
        KV(stringResource(R.string.diag_cam_state), (d.cameraState ?: unknown) + (d.cameraError?.let { " · $it" } ?: ""), ltr = true, bad = d.cameraError != null)
        d.providerError?.let { KV("CameraProvider", it, ltr = true, bad = true) }
    }
    Section(stringResource(R.string.diag_sec_attempts)) {
        if (d.attempts.isEmpty()) Text(none, color = C.text2, style = MaterialTheme.typography.bodyMedium)
        for (a in d.attempts) {
            val outcome = stringResource(when (a.outcome) {
                "STREAMING" -> R.string.diag_attempt_streaming
                "BOUND" -> R.string.diag_attempt_bound
                "FAILED" -> R.string.diag_attempt_failed
                else -> R.string.diag_attempt_trying
            })
            Column(Modifier.fillMaxWidth().padding(vertical = 2.dp)) {
                Text("${a.n}. $outcome", color = if (a.outcome == "FAILED") C.warn else if (a.outcome == "STREAMING") C.sage else C.text,
                    style = MaterialTheme.typography.bodyMedium)
                Text(a.config + (a.detail?.let { "\n$it" } ?: ""), color = C.text2,
                    style = MaterialTheme.typography.bodySmall.copy(textDirection = TextDirection.Ltr))
            }
        }
        if (d.bindExhausted) Text(stringResource(R.string.diag_all_failed), color = C.warn, style = MaterialTheme.typography.bodyMedium)
    }
    Section(stringResource(R.string.diag_sec_model)) {
        KV(stringResource(R.string.diag_model_state), stringResource(when (d.model) {
            ModelState.NOT_STARTED -> R.string.diag_model_not_started
            ModelState.LOADING -> R.string.diag_model_loading
            ModelState.READY -> R.string.diag_model_ready
            ModelState.FAILED -> R.string.diag_model_failed
        }) + (d.modelError?.let { " · $it" } ?: ""), bad = d.model == ModelState.FAILED)
        val mb = if (d.modelBytes >= 0) String.format(Locale.US, "%.1f", d.modelBytes / 1_048_576f) else null
        KV(stringResource(R.string.diag_model_file), when {
            mb == null -> unknown
            d.modelStored == false -> stringResource(R.string.diag_model_compressed, mb)
            else -> stringResource(R.string.diag_model_stored, mb)
        })
        KV(stringResource(R.string.diag_runs_on), (d.delegate?.name ?: unknown) + (d.delegateNote?.let { " · $it" } ?: ""), ltr = true)
        KV(stringResource(R.string.diag_load_time), if (d.modelInitMs >= 0) stringResource(R.string.air_ms, d.modelInitMs.toString()) else unknown)
    }
    Section(stringResource(R.string.diag_sec_frames)) {
        KV(stringResource(R.string.diag_cam_fps), stringResource(R.string.air_fps_value, f1(d.inFps)), bad = d.framesIn == 0L)
        KV(stringResource(R.string.diag_res_fps), stringResource(R.string.air_fps_value, f1(d.resultFps)), bad = d.framesSent > 0 && d.results == 0L)
        KV(stringResource(R.string.diag_frame_size), d.frameSize?.let { stringResource(R.string.diag_frame_size_value, it, d.rotation) } ?: none)
        KV(stringResource(R.string.diag_counts), "${d.framesIn} / ${d.framesSent} / ${d.results}", ltr = true)
        KV(stringResource(R.string.diag_dropped), d.droppedNoModel.toString())
        KV(stringResource(R.string.diag_failed_frames), (d.convertErrors + d.detectErrors).toString(), bad = d.convertErrors + d.detectErrors > 0)
        KV(stringResource(R.string.diag_brightness), if (d.luma >= 0) stringResource(R.string.diag_brightness_value, d.luma.toInt()) else unknown,
            bad = d.luma in 0f..DiagRules.BLACK_LUMA)
        KV(stringResource(R.string.diag_hands), if (d.hands > 0) stringResource(R.string.diag_hands_value, d.hands, Math.round(d.bestScore * 100)) else none)
    }
    Section(stringResource(R.string.diag_sec_error)) {
        if (d.lastError == null) Text(stringResource(R.string.diag_no_error), color = C.text2, style = MaterialTheme.typography.bodyMedium)
        else {
            Text(d.lastError!!, color = C.warn, style = MaterialTheme.typography.bodyMedium.copy(textDirection = TextDirection.Ltr))
            Text(ago(d.lastErrorAtMs), color = C.text3, style = MaterialTheme.typography.bodySmall)
        }
    }
    Section(stringResource(R.string.diag_sec_device)) {
        KV(stringResource(R.string.diag_device), d.device.ifEmpty { unknown }, ltr = true)
        KV(stringResource(R.string.diag_android), d.android.ifEmpty { unknown }, ltr = true)
        KV(stringResource(R.string.diag_app), d.app.ifEmpty { unknown }, ltr = true)
    }
    Section(stringResource(R.string.diag_sec_lenses)) {
        if (d.lenses.isEmpty()) Text(none, color = C.text2, style = MaterialTheme.typography.bodyMedium)
        for (l in d.lenses) {
            val facing = stringResource(if (l.front) R.string.diag_front else R.string.diag_back)
            Text(stringResource(R.string.diag_lens_value, facing, l.id, f1(l.focalMm)), color = C.text, style = MaterialTheme.typography.bodyMedium)
            Text("${l.hardwareLevel} · fps ${l.fpsRanges}" + (if (l.supports60) " · 60fps ok" else ""), color = C.text2,
                style = MaterialTheme.typography.bodySmall.copy(textDirection = TextDirection.Ltr))
        }
    }
    Section(stringResource(R.string.diag_sec_events)) {
        if (d.events.isEmpty()) Text(none, color = C.text2, style = MaterialTheme.typography.bodyMedium)
        for (e in d.events.takeLast(20).asReversed()) {
            Text("-${((now - e.atMs) / 1000).coerceAtLeast(0)}s  ${e.text}", color = C.text2,
                style = MaterialTheme.typography.bodySmall.copy(textDirection = TextDirection.Ltr))
        }
    }
}

@Composable
private fun Section(title: String, content: @Composable ColumnScope.() -> Unit) {
    SectionTitle(title, Modifier.semantics { heading() })
    Column(Modifier.fillMaxWidth().panel().padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp), content = content)
}

/** Label and value; long values wrap under the label instead of being cut. */
@Composable
private fun KV(label: String, value: String, ltr: Boolean = false, bad: Boolean = false) {
    Row(Modifier.fillMaxWidth().heightIn(min = 28.dp).semantics(mergeDescendants = true) { contentDescription = "$label: $value" },
        verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(label, Modifier.weight(0.45f), color = C.text2, style = MaterialTheme.typography.bodyMedium)
        Text(value, Modifier.weight(0.55f), color = if (bad) C.warn else C.text,
            style = MaterialTheme.typography.bodyMedium.copy(textDirection = if (ltr) TextDirection.Ltr else TextDirection.Content))
    }
}
