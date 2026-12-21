package studio.nigun.ui.screens

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.net.Uri
import android.os.SystemClock
import android.provider.Settings
import android.view.Surface
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.Camera
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import java.util.Locale
import studio.nigun.R
import studio.nigun.Screen
import studio.nigun.StudioViewModel
import studio.nigun.camera.*
import studio.nigun.model.NOTE_NAMES_SHARP
import studio.nigun.model.TrackType
import studio.nigun.model.noteName
import studio.nigun.ui.components.*
import studio.nigun.ui.scaleName
import studio.nigun.ui.theme.C
import studio.nigun.ui.theme.NumberStyle

private fun Context.findActivity(): Activity? {
    var c: Context? = this
    while (c is ContextWrapper) { if (c is Activity) return c; c = c.baseContext }
    return null
}

internal fun Context.hasCameraPermission() =
    ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED

internal fun Context.openAppSettings() {
    runCatching {
        startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", packageName, null))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }.onFailure { CameraDiag.error("settings", it.message) }
}

/** Camera permission state machine for a screen: asks once by itself, never loops, never leaves the person stuck. */
internal class CameraPermissionGate(
    val ui: PermUi,
    val ask: () -> Unit,
)

@Composable
internal fun rememberCameraPermission(vm: StudioViewModel): CameraPermissionGate {
    val ctx = LocalContext.current
    val camPrefs = remember { CameraPrefs(ctx) }
    var granted by remember { mutableStateOf(ctx.hasCameraPermission()) }
    var requesting by remember { mutableStateOf(false) }
    var requestedAt by remember { mutableLongStateOf(0L) }
    var answers by remember { mutableIntStateOf(0) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        val elapsed = SystemClock.elapsedRealtime() - requestedAt
        camPrefs.denials = PermissionLogic.afterResult(ok, camPrefs.denials)
        camPrefs.deniedInstantly = PermissionLogic.deniedInstantly(ok, elapsed)
        granted = ok || ctx.hasCameraPermission()
        requesting = false
        answers++
        CameraDiag.event("camera permission ${if (ok) "granted" else "denied"} after $elapsed ms")
    }
    // Coming back from the system settings (or a one-time grant that expired): check again.
    val owner = LocalLifecycleOwner.current
    DisposableEffect(owner) {
        val obs = LifecycleEventObserver { _, e ->
            if (e == Lifecycle.Event.ON_RESUME) {
                val g = ctx.hasCameraPermission()
                if (g && !granted) { camPrefs.denials = 0; camPrefs.deniedInstantly = false; requesting = false }
                granted = g
            }
        }
        owner.lifecycle.addObserver(obs)
        onDispose { owner.lifecycle.removeObserver(obs) }
    }
    val rationale = remember(answers, granted) {
        ctx.findActivity()?.let { ActivityCompat.shouldShowRequestPermissionRationale(it, Manifest.permission.CAMERA) } ?: false
    }
    val ui = PermissionLogic.decide(granted, vm.prefs.cameraAsked, requesting, rationale, camPrefs.denials, camPrefs.deniedInstantly)
    val ask: () -> Unit = {
        vm.prefs.cameraAsked = true
        requesting = true
        requestedAt = SystemClock.elapsedRealtime()
        runCatching { launcher.launch(Manifest.permission.CAMERA) }.onFailure {
            requesting = false
            CameraDiag.error("permission request", it.message)
        }
    }
    LaunchedEffect(ui) {
        CameraDiag.update { it.copy(permission = PermissionLogic.state(ui)) }
        if (ui == PermUi.AUTO_ASK) ask()
    }
    return CameraPermissionGate(ui, ask)
}

@Composable
fun AirScreen(vm: StudioViewModel) {
    val ctx = LocalContext.current
    val hasCamera = remember { ctx.packageManager.hasSystemFeature(PackageManager.FEATURE_CAMERA_ANY) }
    val gate = rememberCameraPermission(vm)
    when {
        !hasCamera -> NoCameraPanel(vm, stringResource(R.string.air_no_camera), null, null)
        gate.ui == PermUi.GRANTED -> AirStudio(vm)
        gate.ui == PermUi.WAITING || gate.ui == PermUi.AUTO_ASK ->
            NoCameraPanel(vm, stringResource(R.string.air_perm_waiting), stringResource(R.string.air_perm_ask_again), gate.ask)
        gate.ui == PermUi.ASK_BUTTON -> NoCameraPanel(vm, stringResource(R.string.air_perm_body), stringResource(R.string.air_perm_allow), gate.ask)
        else -> NoCameraPanel(vm, stringResource(R.string.air_perm_blocked), stringResource(R.string.air_perm_settings), { ctx.openAppSettings() },
            secondary = stringResource(R.string.air_perm_ask_again) to gate.ask)
    }
}

@Composable
private fun NoCameraPanel(vm: StudioViewModel, body: String, action: String?, onAction: (() -> Unit)?, secondary: Pair<String, () -> Unit>? = null) {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            GlyphIcon(Glyph.CAMERA, C.text2, size = 28.dp)
            Spacer(Modifier.width(12.dp))
            Text(stringResource(R.string.air_perm_title), color = C.text, style = MaterialTheme.typography.titleLarge)
        }
        Text(body, color = C.text2, style = MaterialTheme.typography.bodyLarge)
        if (action != null && onAction != null) StudioButton(Modifier.fillMaxWidth(), glyph = Glyph.CAMERA, label = action, active = true, onClick = onAction)
        secondary?.let { (label, f) -> StudioButton(Modifier.fillMaxWidth(), glyph = Glyph.CAMERA, label = label, onClick = f) }
        StudioButton(Modifier.fillMaxWidth(), glyph = Glyph.KEYS, label = stringResource(R.string.air_use_touch)) { vm.tab(Screen.PLAY) }
        StudioButton(Modifier.fillMaxWidth(), glyph = Glyph.INFO, label = stringResource(R.string.air_diag_open)) { vm.navigate(Screen.CAMERA_DIAG) }
        Text(stringResource(R.string.air_privacy), color = C.text3, style = MaterialTheme.typography.bodySmall)
    }
}

// ---------------------------------------------------------------------------------------------- studio

@Composable
private fun AirStudio(vm: StudioViewModel) {
    val ctx = LocalContext.current
    val controller = remember { AirController(vm, ctx.applicationContext) }
    DisposableEffect(controller) {
        controller.start()
        onDispose { controller.close() }
    }
    // Frames stop when the app pauses or the camera stalls: release held notes rather than leave them hanging.
    // The same loop copies the pipeline counters to the diagnostics a few times a second.
    LaunchedEffect(controller) {
        var i = 0
        while (true) {
            kotlinx.coroutines.delay(100)
            controller.watchdog()
            if (++i % 3 == 0) controller.publishDiagnostics()
        }
    }
    val owner = LocalLifecycleOwner.current
    DisposableEffect(owner, controller) {
        val obs = LifecycleEventObserver { _, e -> if (e == Lifecycle.Event.ON_PAUSE) controller.engine.releaseAll() }
        owner.lifecycle.addObserver(obs)
        onDispose { owner.lifecycle.removeObserver(obs) }
    }
    val cfg by AirSettings.config.collectAsState()
    LaunchedEffect(cfg) { controller.apply(cfg) }
    val project by vm.project.collectAsState()
    LaunchedEffect(project?.keyRoot, project?.scale) {
        project?.let { controller.engine.key = MusicKey(it.keyRoot, it.scale) }
    }
    val tuningKey = project?.tuning()?.toList()
    LaunchedEffect(tuningKey) { controller.tuning.value = tuningKey?.toFloatArray() }
    val binder = remember(controller) {
        CameraBinder(ctx, owner, controller.analysisExecutor, controller.tracker.analyzer,
            frameCount = { controller.tracker.framesIn.get() }, onNewBinding = { controller.tracker.newBinding() })
    }
    DisposableEffect(binder) {
        binder.start()
        onDispose { binder.release() }
    }
    val status by binder.status.collectAsState()
    val landscape = LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE

    val video: @Composable (Modifier) -> Unit = { m ->
        Column(m) {
            Box(Modifier.weight(1f).fillMaxWidth().background(Color.Black), contentAlignment = Alignment.Center) {
                CameraFeed(controller, binder, cfg, landscape)
                CameraStatusOverlay(vm, controller, binder, status, Modifier.fillMaxSize())
            }
            StatusRow(controller, cfg)
            ReadinessStrip(controller, cfg)
            Text(stringResource(R.string.air_privacy), Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 2.dp),
                color = C.text3, style = MaterialTheme.typography.labelSmall, maxLines = 2)
        }
    }
    if (landscape) {
        Row(Modifier.fillMaxSize()) {
            video(Modifier.weight(0.56f).fillMaxHeight())
            ControlPanel(vm, controller, cfg, status.lenses, Modifier.weight(0.44f).fillMaxHeight())
        }
    } else {
        Column(Modifier.fillMaxSize()) {
            video(Modifier.weight(0.6f).fillMaxWidth())
            ControlPanel(vm, controller, cfg, status.lenses, Modifier.weight(0.4f).fillMaxWidth())
        }
    }
}

/** Binds the chosen lens through [CameraBinder] and draws the tracking overlay on top of the picture. */
@Composable
private fun CameraFeed(controller: AirController, binder: CameraBinder, cfg: AirConfig, landscape: Boolean) {
    val ctx = LocalContext.current
    val view = LocalView.current
    val previewView = remember {
        PreviewView(ctx).apply {
            scaleType = PreviewView.ScaleType.FIT_CENTER
            implementationMode = PreviewView.ImplementationMode.COMPATIBLE
        }
    }
    val status by binder.status.collectAsState()
    val lens = remember(status.lenses, cfg.front, cfg.backLensId) { CameraBinder.pick(status.lenses, cfg.front, cfg.backLensId) }
    LaunchedEffect(lens, cfg.fps60, landscape) {
        val l = lens ?: return@LaunchedEffect
        controller.tracker.mirror = l.front
        controller.tracker.realtimeClock = l.realtimeClock
        controller.cameraChanged()
        binder.bind(l, view.display?.rotation ?: Surface.ROTATION_0, cfg.fps60 && l.supports60, previewView.surfaceProvider)
    }
    LaunchedEffect(status.camera, cfg.lock) { status.camera?.let { runCatching { CameraRig.setLocked(it, cfg.lock) } } }

    val snap by controller.snapshot.collectAsState()
    val aspect = snap?.aspect ?: if (landscape) 4f / 3f else 3f / 4f
    val tuning = controller.tuning.collectAsState().value
    val hebrew = LocalConfiguration.current.locales[0].language.let { it == "iw" || it == "he" }
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        Box(Modifier.aspectRatio(aspect, matchHeightConstraintsFirst = true)) {
            AndroidView({ previewView }, Modifier.fillMaxSize())
            Overlay(snap, Modifier.fillMaxSize()) { n -> airKeyName(n, tuning, hebrew) }
        }
    }
}

/**
 * What the camera pipeline is doing, on top of the picture: a short line while starting, a full explanation
 * with actions when something fails, the calibration guide while calibrating. Never a silent black box.
 */
@Composable
private fun CameraStatusOverlay(vm: StudioViewModel, controller: AirController, binder: CameraBinder, status: CamStatus, modifier: Modifier) {
    val diag by CameraDiag.state.collectAsState()
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) { while (true) { kotlinx.coroutines.delay(500); now = System.currentTimeMillis() } }
    val problems = remember(diag, now) { DiagRules.problems(diag, now) }
    val blocking = problems.firstOrNull { it.blocking }
    val snap by controller.snapshot.collectAsState()
    Box(modifier.padding(10.dp)) {
        when {
            blocking != null -> ProblemCard(blocking, Modifier.align(Alignment.BottomCenter).fillMaxWidth()) {
                StudioButton(label = stringResource(R.string.air_cam_retry), glyph = Glyph.LOOP) { binder.retry() }
                StudioButton(label = stringResource(R.string.air_cam_safer), glyph = Glyph.CAMERA) { binder.safer() }
                StudioButton(label = stringResource(R.string.air_diag_open), glyph = Glyph.INFO, active = true) { vm.navigate(Screen.CAMERA_DIAG) }
            }
            status.phase == CamPhase.STARTING || status.phase == CamPhase.BINDING ->
                StatusPill(stringResource(R.string.air_cam_starting), Modifier.align(Alignment.TopCenter))
            status.phase == CamPhase.OPENING ->
                StatusPill(if (status.step > 0) stringResource(R.string.air_cam_opening, status.step + 1) else stringResource(R.string.air_cam_waiting_frames),
                    Modifier.align(Alignment.TopCenter))
            diag.model == ModelState.LOADING -> StatusPill(stringResource(R.string.air_delegate_loading), Modifier.align(Alignment.TopCenter))
            problems.isNotEmpty() && problems.first() in setOf(Problem.NO_HAND, Problem.DARK, Problem.LOW_FPS) ->
                StatusPill(stringResource(problemTitle(problems.first())), Modifier.align(Alignment.TopCenter), onClick = { vm.navigate(Screen.CAMERA_DIAG) })
        }
        if (blocking == null && status.config?.withPreview == false)
            StatusPill(stringResource(R.string.air_cam_no_preview), Modifier.align(Alignment.Center))
        val s = snap
        if (blocking == null && s != null && s.calib == CalibState.RUNNING) CalibrationGuide(s, Modifier.align(Alignment.Center))
    }
}

@Composable
private fun StatusPill(text: String, modifier: Modifier = Modifier, onClick: (() -> Unit)? = null) {
    Text(text, modifier
        .clip(RoundedCornerShape(50))
        .background(Color(0xCC101214))
        .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
        .heightIn(min = 36.dp)
        .padding(horizontal = 14.dp, vertical = 8.dp),
        color = Color(0xFFF3EDE2), style = MaterialTheme.typography.labelLarge, maxLines = 3)
}

/** Progress ring with what calibration sees right now and what it waits for. */
@Composable
private fun CalibrationGuide(s: AirSnapshot, modifier: Modifier) {
    val info = s.calibInfo
    val ring = C.brass
    Column(modifier.clip(studio.nigun.ui.theme.Shapes.large).background(Color(0xCC101214)).padding(14.dp).widthIn(max = 320.dp),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Box(Modifier.size(72.dp), contentAlignment = Alignment.Center) {
            Canvas(Modifier.fillMaxSize()) {
                val st = Stroke(7.dp.toPx(), cap = StrokeCap.Round)
                val inset = 4.dp.toPx()
                drawArc(Color(0x44FFFFFF), 0f, 360f, false, Offset(inset, inset), Size(size.width - 2 * inset, size.height - 2 * inset), style = st)
                drawArc(ring, -90f, 360f * s.calibProgress, false, Offset(inset, inset), Size(size.width - 2 * inset, size.height - 2 * inset), style = st)
            }
            Text("${Math.round(s.calibProgress * 100)}%", color = Color(0xFFF3EDE2), style = NumberStyle.copy(fontSize = 15.sp))
        }
        val light = Color(0xFFF3EDE2)
        if (info != null) {
            Text(stringResource(R.string.air_calib_sees, info.hands, info.tips), color = light, style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center)
            Text(stringResource(when {
                info.hands == 0 -> R.string.air_calib_show_hand
                info.moving -> R.string.air_calib_moving
                else -> R.string.air_calib_running
            }), color = Color(0xFFE9C07A), style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center)
            val left = ((info.timeoutNanos - info.elapsedNanos) / 1_000_000_000L).toInt().coerceAtLeast(0)
            Text(stringResource(R.string.air_calib_timeout, left), color = Color(0xFFBDB6AA), style = MaterialTheme.typography.labelSmall)
        } else Text(stringResource(R.string.air_calib_running), color = light, style = MaterialTheme.typography.bodyMedium)
    }
}

// ---------------------------------------------------------------------------------------------- overlay

private val handColors get() = listOf(C.brass, C.sage)

@Composable
internal fun Overlay(snap: AirSnapshot?, modifier: Modifier, keyName: (Int) -> String = { noteName(it) }) {
    val tm = rememberTextMeasurer()
    val padNames = listOf(
        stringResource(R.string.air_pad_kick), stringResource(R.string.air_pad_snare), stringResource(R.string.air_pad_hat),
        stringResource(R.string.air_pad_open_hat), stringResource(R.string.air_pad_crash), stringResource(R.string.air_pad_tom),
    )
    Canvas(modifier) {
        val s = snap ?: return@Canvas
        when (val o = s.overlay) {
            is KeysOverlay -> drawKeys(o, tm, keyName)
            is PadsOverlay -> drawPads(o, tm, padNames)
            is GuitarOverlay -> drawGuitar(o, tm)
            is ThereminOverlay -> drawTheremin(o, tm)
            null -> {}
        }
        for (h in s.hands) if (!h.lost) drawHand(h, handColors[h.slot % 2])
    }
}

private fun DrawScope.drawHand(h: HandView, color: Color) {
    val w = size.width; val ht = size.height
    val b = Lm.BONES
    var i = 0
    while (i < b.size) {
        val a = b[i]; val c = b[i + 1]
        drawLine(color.copy(alpha = 0.85f), Offset(h.xy[a * 2] * w, h.xy[a * 2 + 1] * ht), Offset(h.xy[c * 2] * w, h.xy[c * 2 + 1] * ht), 4f, StrokeCap.Round)
        i += 2
    }
    for (t in Lm.TIPS) drawCircle(color, 9f, Offset(h.xy[t * 2] * w, h.xy[t * 2 + 1] * ht))
    drawCircle(color, 7f, Offset(h.xy[0] * w, h.xy[1] * ht))
}

/** Labels sit on a dark scrim over the camera picture, so they use fixed light colours in both themes. */
private val OverlayText = Color(0xFFF3EDE2)
private val OverlayText2 = Color(0xFFBDB6AA)

private fun DrawScope.label(tm: TextMeasurer, text: String, x: Float, y: Float, color: Color = OverlayText, size: Int = 13, center: Boolean = true) {
    val r = tm.measure(text, TextStyle(color = color, fontSize = size.sp))
    val tl = if (center) Offset(x - r.size.width / 2f, y - r.size.height / 2f) else Offset(x, y - r.size.height / 2f)
    drawRoundRect(Color(0x99000000), tl - Offset(4f, 2f), Size(r.size.width + 8f, r.size.height + 4f), CornerRadius(6f))
    drawText(r, topLeft = tl)
}

private fun DrawScope.drawKeys(o: KeysOverlay, tm: TextMeasurer, keyName: (Int) -> String) {
    if (!o.calibrated) return
    val w = size.width; val h = size.height
    val p0 = Offset(o.x0 * w, o.y0 * h); val p1 = Offset(o.x1 * w, o.y1 * h)
    val d = p1 - p0
    val len = d.getDistance().coerceAtLeast(1f)
    // "up" normal of the keyboard line, toward smaller y
    var n = Offset(d.y / len, -d.x / len)
    if (n.y > 0) n = -n
    val whiteH = h * 0.085f
    val blackH = whiteH * 0.62f
    fun quad(u0: Float, u1: Float, depth: Float): Path = Path().apply {
        val a = p0 + d * u0; val b = p0 + d * u1
        moveTo(a.x, a.y); lineTo(b.x, b.y); lineTo(b.x + n.x * depth, b.y + n.y * depth); lineTo(a.x + n.x * depth, a.y + n.y * depth); close()
    }
    for (k in o.keys) if (!k.black) {
        drawPath(quad(k.u0, k.u1, whiteH), if (k.on) C.brass.copy(alpha = 0.75f) else Color(0x55F3EDE2))
        drawPath(quad(k.u0, k.u1, whiteH), Color(0x99101214), style = Stroke(2f))
    }
    for (k in o.keys) if (k.black) {
        // black keys are hit by position along the line; they are drawn shorter only to read as a piano
        drawPath(quad(k.u0, k.u1, blackH), if (k.on) C.brass else Color(0xDD101214))
    }
    drawLine(C.copper, p0, p1, 4f, StrokeCap.Round)
    // the hit flash: a glow rising from the struck key that fades over 0.3 s
    for (k in o.keys) {
        val f = o.flashes[k.note] ?: continue
        drawPath(quad(k.u0, k.u1, whiteH * (1f + 0.8f * f)), C.brass.copy(alpha = 0.55f * f))
    }
    // names (with the quarter-tone sign the project tuning gives that key: E½♭ in Rast) when they fit
    val keyPx = len / o.keys.count { !it.black }.coerceAtLeast(1)
    if (keyPx > 26f) for (k in o.keys) if (!k.black || o.keys.none { it.black }) {
        val m = p0 + d * ((k.u0 + k.u1) / 2) + n * (whiteH * 0.35f)
        label(tm, keyName(k.note), m.x, m.y, if (k.on) Color.White else OverlayText2, size = if (keyPx > 46f) 12 else 10)
    }
    // fingers the instrument counts as down: a ring; a filled dot when the finger holds a note
    for (fd in o.down) {
        val c = Offset(fd.x * w, fd.y * h)
        if (fd.note >= 0) drawCircle(C.brass, 15f, c) else drawCircle(OverlayText, 15f, c, style = Stroke(3f))
    }
}

/** Key name for the air keyboard with the project's quarter tones: "E4½♭" / "מי½♭". */
internal fun airKeyName(note: Int, tuning: FloatArray?, hebrew: Boolean): String =
    studio.nigun.model.QuarterTones.noteLabel(note, tuning?.getOrNull(Math.floorMod(note, 12)) ?: 0f, hebrew)

private fun DrawScope.drawPads(o: PadsOverlay, tm: TextMeasurer, names: List<String>) {
    val w = size.width; val h = size.height
    for (p in o.pads) {
        val tl = Offset(p.x0 * w, p.y0 * h); val sz = Size((p.x1 - p.x0) * w, (p.y1 - p.y0) * h)
        drawRoundRect(C.brass.copy(alpha = 0.12f + 0.55f * p.flash), tl, sz, CornerRadius(18f))
        drawRoundRect(if (p.flash > 0f) C.brass else OverlayText.copy(alpha = 0.6f), tl, sz, CornerRadius(18f), style = Stroke(3f))
        label(tm, names.getOrElse(p.kind) { "" }, tl.x + sz.width / 2, tl.y + 22f)
    }
}

private fun DrawScope.drawGuitar(o: GuitarOverlay, tm: TextMeasurer) {
    val w = size.width; val h = size.height
    val dash = PathEffect.dashPathEffect(floatArrayOf(14f, 10f))
    drawLine(OverlayText.copy(alpha = 0.4f), Offset(w / 2, 0f), Offset(w / 2, h), 2f, pathEffect = dash)
    val cx0 = if (o.chordSideLeft) 0f else w / 2
    val zone = (o.chordBottom - o.chordTop) * h / 7f
    for (i in 0..6) {
        val y = o.chordTop * h + i * zone
        val on = i == o.current
        drawRoundRect(if (on) C.sage.copy(alpha = 0.45f) else Color(0x33000000), Offset(cx0 + 12f, y + 3f), Size(w / 2 - 24f, zone - 6f), CornerRadius(10f))
        label(tm, o.chordNames[i], cx0 + w / 4, y + zone / 2, if (on) OverlayText else OverlayText2, if (on) 16 else 13)
    }
    val sx0 = if (o.chordSideLeft) w / 2 else 0f
    val y = o.strumY * h
    drawLine(C.copper.copy(alpha = 0.5f + 0.5f * o.flash), Offset(sx0 + 10f, y), Offset(sx0 + w / 2 - 10f, y), 5f + 6f * o.flash, StrokeCap.Round)
    o.lastDown?.let { label(tm, if (it) "↓" else "↑", sx0 + w / 4, y - 30f, C.copper, 18) }
}

private fun DrawScope.drawTheremin(o: ThereminOverlay, tm: TextMeasurer) {
    val w = size.width; val h = size.height
    for ((y, p) in o.guides) {
        val root = Math.floorMod(p - o.root, 12) == 0
        drawLine(OverlayText.copy(alpha = if (root) 0.35f else 0.14f), Offset(w * 0.5f, y * h), Offset(w, y * h), if (root) 2.5f else 1.5f)
        if (root) label(tm, noteName(p), w - 34f, y * h, OverlayText2, 11)
    }
    val py = o.pitchY; val p = o.pitch
    if (py != null && p != null) {
        drawLine(C.brass, Offset(w * 0.5f, py * h), Offset(w, py * h), 4f, StrokeCap.Round)
        label(tm, noteName(Math.round(p)), w * 0.56f, py * h - 22f, C.brass, 15, center = false)
    }
    // volume and tone bars along the bottom
    val bw = w * 0.4f; val y0 = h - 22f
    drawRoundRect(Color(0x88000000), Offset(12f, y0), Size(bw, 10f), CornerRadius(5f))
    drawRoundRect(C.sage, Offset(12f, y0), Size(bw * o.expression, 10f), CornerRadius(5f))
    drawRoundRect(Color(0x88000000), Offset(w - 12f - bw, y0), Size(bw, 10f), CornerRadius(5f))
    drawRoundRect(C.copper, Offset(w - 12f - bw, y0), Size(bw * (o.mod + 1f) / 2f, 10f), CornerRadius(5f))
}

// ---------------------------------------------------------------------------------------------- status

@Composable
private fun StatusRow(controller: AirController, cfg: AirConfig) {
    val snap by controller.snapshot.collectAsState()
    Column(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            for (slot in 0..1) {
                val h = snap?.hands?.getOrNull(slot)
                val lost = h == null || h.lost
                val text = stringResource(R.string.air_hand_n, slot + 1) + " · " +
                    if (lost) stringResource(R.string.air_hand_lost) else stringResource(R.string.air_hand_tracking, Math.round((h?.score ?: 0f) * 100))
                Row(Modifier.weight(1f).clip(RoundedCornerShape(50)).background(C.surface3).padding(horizontal = 10.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(10.dp).clip(RoundedCornerShape(50)).background(if (lost) C.record else handColors[slot]))
                    Spacer(Modifier.width(6.dp))
                    Text(text, color = if (lost) C.text2 else C.text, style = MaterialTheme.typography.labelMedium, maxLines = 2)
                }
            }
        }
        // Calibrate, and for keys before calibration "skip": playing is always reachable.
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            val calibrated = snap?.calib == CalibState.DONE
            val needsKeys = cfg.kind == AirKind.KEYS && snap?.ready != true
            StudioButton(Modifier.weight(1f), glyph = Glyph.HAND, label = stringResource(if (calibrated) R.string.air_recalibrate else R.string.air_calibrate),
                active = needsKeys && snap?.calib != CalibState.RUNNING) {
                controller.calibrate()
            }
            if (needsKeys) StudioButton(Modifier.weight(1f), glyph = Glyph.KEYS, label = stringResource(R.string.air_skip_calib)) { controller.useDefaultLayout() }
        }
    }
}

/**
 * Readiness at a glance: permission, camera, light (brightness and contrast), hand (with the detector's
 * confidence), speed (fps and detection ms), keyboard placed; and for the keys, which fingers are down.
 */
@Composable
private fun ReadinessStrip(controller: AirController, cfg: AirConfig) {
    val diag by CameraDiag.state.collectAsState()
    val lat by controller.latency.collectAsState()
    val snap by controller.snapshot.collectAsState()
    // the age checks inside need a clock; the diagnostics are republished a few times a second anyway
    val now = remember(diag, lat, snap) { CameraDiag.clock() }
    val items = AirReadiness.compute(diag, lat, snap, cfg.kind == AirKind.KEYS, now)
    val tuning = controller.tuning.collectAsState().value
    ReadinessView(items, if (cfg.kind == AirKind.KEYS) snap?.overlay as? KeysOverlay else null, tuning)
}

/** The readiness chips and, for the keys, the fingers that are down (stateless, so it can be shown from recorded data). */
@Composable
internal fun ReadinessView(items: List<ReadyItem>, keys: KeysOverlay?, tuning: FloatArray?) {
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 8.dp, vertical = 2.dp)
        .semantics(mergeDescendants = true) {}, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        for (it in items) ReadyChip(it)
    }
    val o = keys
    if (o != null && o.calibrated) {
        val fingerNames = listOf(R.string.air_f_thumb, R.string.air_f_index, R.string.air_f_middle, R.string.air_f_ring, R.string.air_f_pinky).map { stringResource(it) }
        val hebrew = LocalConfiguration.current.locales[0].language.let { it == "iw" || it == "he" }
        val playing = o.down.filter { it.note >= 0 }
        val handFmt = listOf(stringResource(R.string.air_hand_n, 1), stringResource(R.string.air_hand_n, 2))
        // the fingers holding a note by name; the others that are down (resting on the table) as a count
        val resting = o.down.size - playing.size
        val restText = if (resting > 0) stringResource(R.string.air_fingers_resting, resting) else ""
        val text = if (o.down.isEmpty()) stringResource(R.string.air_fingers_none)
        else if (playing.isEmpty()) stringResource(R.string.air_fingers_down, restText)
        else stringResource(R.string.air_fingers_down, playing.joinToString(", ") { fd ->
            handFmt[fd.slot % 2] + " " + fingerNames[fd.finger] + " (" + airKeyName(fd.note, tuning, hebrew) + ")"
        } + if (resting > 0) " · $restText" else "")
        Text(text, Modifier.fillMaxWidth().padding(horizontal = 12.dp), color = if (playing.isNotEmpty()) C.brass else C.text2,
            style = MaterialTheme.typography.labelSmall, maxLines = 2)
    }
}

@Composable
private fun ReadyChip(it: ReadyItem) {
    fun f0(v: Float) = String.format(Locale.US, "%.0f", v)
    val text = when (it.check) {
        ReadyCheck.PERMISSION -> stringResource(if (it.level == ReadyLevel.BAD) R.string.air_ready_perm_no else R.string.air_ready_perm)
        ReadyCheck.CAMERA -> stringResource(when (it.level) { ReadyLevel.OK -> R.string.air_ready_cam_ok; ReadyLevel.BAD -> R.string.air_ready_cam_bad; else -> R.string.air_ready_cam_wait })
        ReadyCheck.LIGHT -> if (it.lighting == null || it.lighting == Lighting.UNKNOWN) stringResource(R.string.air_ready_light_wait)
            else stringResource(R.string.air_ready_light, stringResource(when (it.lighting) {
                Lighting.GOOD -> R.string.air_light_good; Lighting.DIM -> R.string.air_light_dim; Lighting.DARK -> R.string.air_light_dark
                Lighting.BLACK -> R.string.air_light_black; Lighting.BRIGHT -> R.string.air_light_bright; else -> R.string.air_light_flat
            }), f0(it.a), f0(it.b))
        ReadyCheck.HAND -> when (it.level) {
            ReadyLevel.OK -> stringResource(R.string.air_ready_hand_yes, it.b.toInt(), Math.round(it.a * 100))
            ReadyLevel.WAIT -> stringResource(R.string.air_ready_hand_wait)
            else -> stringResource(R.string.air_ready_hand_no)
        }
        ReadyCheck.SPEED -> if (it.level == ReadyLevel.WAIT) stringResource(R.string.air_ready_speed_wait) else stringResource(R.string.air_ready_speed, f0(it.a), f0(it.b))
        ReadyCheck.KEYBOARD -> stringResource(when (it.level) { ReadyLevel.OK -> R.string.air_ready_kb_ok; ReadyLevel.WARN -> R.string.air_ready_kb_default; ReadyLevel.WAIT -> R.string.air_ready_kb_wait; else -> R.string.air_ready_kb_no })
    }
    val col = when (it.level) { ReadyLevel.OK -> C.sage; ReadyLevel.WARN -> C.warn; ReadyLevel.BAD -> C.record; ReadyLevel.WAIT -> C.text3 }
    Row(Modifier.clip(RoundedCornerShape(50)).background(C.surface3).padding(horizontal = 9.dp, vertical = 5.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(8.dp).clip(RoundedCornerShape(50)).background(col))
        Spacer(Modifier.width(5.dp))
        Text(text, color = C.text, style = MaterialTheme.typography.labelSmall, maxLines = 1)
    }
}

// ---------------------------------------------------------------------------------------------- controls

@Composable
private fun ControlPanel(vm: StudioViewModel, controller: AirController, cfg: AirConfig, lenses: List<LensOption>, modifier: Modifier) {
    val project by vm.project.collectAsState()
    val ui by vm.ui.collectAsState()
    val snap by controller.snapshot.collectAsState()
    val p = project ?: return
    val track = p.track(ui.selectedTrackId) ?: p.tracks.firstOrNull { it.armed }
    val keyName = NOTE_NAMES_SHARP[p.keyRoot] + " " + scaleName(p.scale)
    fun set(f: (AirConfig) -> AirConfig) = AirSettings.update(f)

    Column(modifier.verticalScroll(rememberScrollState()).padding(horizontal = 14.dp, vertical = 8.dp)) {
        Segmented(listOf(
            AirKind.KEYS to stringResource(R.string.air_inst_keys), AirKind.DRUMS to stringResource(R.string.air_inst_drums),
            AirKind.GUITAR to stringResource(R.string.air_inst_guitar), AirKind.THEREMIN to stringResource(R.string.air_inst_theremin),
        ), cfg.kind, Modifier.fillMaxWidth()) { k -> set { it.copy(kind = k) } }
        Spacer(Modifier.height(8.dp))
        Text(if (track != null) stringResource(R.string.air_track, track.name) else stringResource(R.string.air_no_track),
            color = if (track != null) C.text else C.warn, style = MaterialTheme.typography.bodyMedium)
        controller.tracker.error.collectAsState().value?.let {
            Text(stringResource(R.string.air_model_error, it), color = C.warn, style = MaterialTheme.typography.bodySmall)
        }

        val how = when (cfg.kind) {
            AirKind.KEYS -> R.string.air_how_keys
            AirKind.DRUMS -> R.string.air_how_drums
            AirKind.GUITAR -> R.string.air_how_guitar
            AirKind.THEREMIN -> R.string.air_how_theremin
        }
        Text(stringResource(how), Modifier.padding(top = 6.dp), color = C.text2, style = MaterialTheme.typography.bodySmall)
        val info = snap?.calibInfo
        val calibText = when (snap?.calib) {
            CalibState.RUNNING -> stringResource(R.string.air_calib_running)
            CalibState.FAILED -> stringResource(when (info?.fail) {
                CalibFail.KEPT_MOVING -> R.string.air_calib_fail_moving
                CalibFail.NO_HAND -> R.string.air_calib_fail_nohand
                null -> R.string.air_calib_failed
            })
            CalibState.DONE -> if (info?.usedDefault == true) stringResource(R.string.air_calib_default) else stringResource(R.string.air_calib_done)
            else -> when (cfg.kind) {
                AirKind.KEYS -> stringResource(R.string.air_calib_needed) + " " +
                    stringResource(if (cfg.keysAir) R.string.air_calib_keys_air else R.string.air_calib_keys_table)
                AirKind.DRUMS -> stringResource(R.string.air_calib_drums)
                AirKind.GUITAR -> stringResource(R.string.air_calib_guitar)
                AirKind.THEREMIN -> stringResource(R.string.air_calib_theremin)
            }
        }
        Text(calibText, Modifier.padding(top = 4.dp), color = if (snap?.calib == CalibState.FAILED) C.warn else C.brass,
            style = MaterialTheme.typography.bodySmall)

        when (cfg.kind) {
            AirKind.KEYS -> {
                SectionTitle(stringResource(R.string.air_mode))
                Segmented(listOf(false to stringResource(R.string.air_mode_table), true to stringResource(R.string.air_mode_air)), cfg.keysAir,
                    Modifier.fillMaxWidth()) { a -> set { it.copy(keysAir = a) }; controller.engine.releaseAll() }
                SectionTitle(stringResource(R.string.air_octaves))
                Segmented(listOf(1 to "1", 2 to "2", 3 to "3"), cfg.octaves, Modifier.fillMaxWidth()) { o -> set { it.copy(octaves = o) } }
                ToggleRow(stringResource(R.string.air_scale_keys), cfg.scaleKeys, sub = stringResource(R.string.air_scale_keys_sub, keyName)) { v -> set { it.copy(scaleKeys = v) } }
                val offText = stringResource(R.string.air_predict_off)
                val msFmt = stringResource(R.string.air_ms, "%s")
                ValueSlider(stringResource(R.string.air_predict), cfg.predictMs, 0f, 40f,
                    format = { if (it < 1f) offText else msFmt.replace("%s", String.format(Locale.US, "%.0f", it)) }) { v ->
                    set { it.copy(predictMs = Math.round(v / 5f) * 5f) }
                }
                Text(stringResource(R.string.air_predict_sub), color = C.text3, style = MaterialTheme.typography.bodySmall)
            }
            AirKind.DRUMS -> {
                SectionTitle(stringResource(R.string.air_pads))
                Segmented(listOf(4 to "4", 5 to "5", 6 to "6"), cfg.pads, Modifier.fillMaxWidth()) { n -> set { it.copy(pads = n) } }
                if (track?.type != TrackType.DRUMS) {
                    Text(stringResource(R.string.air_drum_hint), Modifier.padding(top = 8.dp), color = C.warn, style = MaterialTheme.typography.bodySmall)
                    p.tracks.firstOrNull { it.type == TrackType.DRUMS }?.let { d ->
                        StudioButton(Modifier.fillMaxWidth().padding(top = 6.dp), glyph = Glyph.DRUMS, label = stringResource(R.string.air_select_drums, d.name)) {
                            controller.engine.releaseAll(); vm.selectTrack(d.id)
                        }
                    }
                }
            }
            AirKind.GUITAR -> {
                SectionTitle(stringResource(R.string.air_chord_side))
                Segmented(listOf(true to stringResource(R.string.air_left), false to stringResource(R.string.air_right)), cfg.chordLeft,
                    Modifier.fillMaxWidth()) { l -> controller.engine.releaseAll(); set { it.copy(chordLeft = l) } }
                ToggleRow(stringResource(R.string.air_sevenths), cfg.sevenths) { v -> set { it.copy(sevenths = v) } }
            }
            AirKind.THEREMIN -> {
                SectionTitle(stringResource(R.string.air_range))
                Segmented(listOf(1 to "1", 2 to "2", 3 to "3"), cfg.range, Modifier.fillMaxWidth()) { r -> set { it.copy(range = r) } }
                ToggleRow(stringResource(R.string.air_snap), cfg.snap, sub = stringResource(R.string.air_snap_sub, keyName)) { v -> set { it.copy(snap = v) } }
                SectionTitle(stringResource(R.string.air_volume))
                Segmented(listOf(true to stringResource(R.string.air_vol_distance), false to stringResource(R.string.air_vol_size)), cfg.volDistance,
                    Modifier.fillMaxWidth()) { v -> set { it.copy(volDistance = v) } }
            }
        }

        // camera
        SectionTitle(stringResource(R.string.air_camera))
        Segmented(listOf(true to stringResource(R.string.air_front), false to stringResource(R.string.air_back)), cfg.front, Modifier.fillMaxWidth()) { f ->
            set { it.copy(front = f) }
        }
        val backs = lenses.filter { !it.front }.sortedBy { it.focalMm }
        if (!cfg.front && backs.size > 1) {
            SectionTitle(stringResource(R.string.air_lens))
            val current = backs.firstOrNull { it.id == cfg.backLensId } ?: lenses.firstOrNull { !it.front }
            Segmented(backs.map { it.id to stringResource(R.string.air_lens_mm, String.format(Locale.US, "%.1f", it.focalMm)) }, current?.id ?: "",
                Modifier.fillMaxWidth()) { id -> set { it.copy(backLensId = id) } }
        }
        ToggleRow(stringResource(R.string.air_lock), cfg.lock, sub = stringResource(R.string.air_lock_sub)) { v -> set { it.copy(lock = v) } }
        val activeLens = if (cfg.front) lenses.firstOrNull { it.front } else (backs.firstOrNull { it.id == cfg.backLensId } ?: lenses.firstOrNull { !it.front })
        if (activeLens?.supports60 == true) {
            ToggleRow(stringResource(R.string.air_hfr), cfg.fps60, sub = stringResource(R.string.air_hfr_sub)) { v -> set { it.copy(fps60 = v) } }
        }
        val prefsCtx = LocalContext.current
        val camPrefs = remember { CameraPrefs(prefsCtx) }
        var gpu by remember { mutableStateOf(camPrefs.useGpu) }
        ToggleRow(stringResource(R.string.air_gpu), gpu, sub = stringResource(R.string.air_gpu_sub)) { v -> gpu = v; controller.tracker.setGpu(v) }
        if (camPrefs.gpuCrashed && !gpu) Text(stringResource(R.string.air_gpu_crashed), color = C.warn, style = MaterialTheme.typography.bodySmall)
        ValueSlider(stringResource(R.string.air_smoothing), cfg.smoothing, 0f, 1f, format = { "${Math.round(it * 100)}%" }) { v -> set { it.copy(smoothing = v) } }
        ValueSlider(stringResource(R.string.air_confidence), cfg.confidence, 0.3f, 0.9f, format = { "${Math.round(it * 100)}%" }) { v -> set { it.copy(confidence = v) } }

        LatencyPanel(vm, controller, if (cfg.kind == AirKind.KEYS) cfg.predictMs else 0f)
        StudioButton(Modifier.fillMaxWidth().padding(top = 10.dp), glyph = Glyph.INFO, label = stringResource(R.string.air_diag_open)) { vm.navigate(Screen.CAMERA_DIAG) }
        MotionRecorder(controller)

        Text(stringResource(R.string.air_record_hint), Modifier.padding(top = 10.dp), color = C.text2, style = MaterialTheme.typography.bodySmall)
        Spacer(Modifier.height(16.dp))
    }
}

@Composable
private fun LatencyPanel(vm: StudioViewModel, controller: AirController, predictMs: Float) {
    val lat by controller.latency.collectAsState()
    val accel by controller.tracker.accel.collectAsState()
    val gpuAsked by CameraDiag.state.collectAsState().let { st -> derivedStateOf { st.value.gpuRequested } }
    val clockOk by controller.tracker.clockUsable.collectAsState()
    val info by vm.audio.info.collectAsState()
    val bt = remember(info.outputName) { vm.audio.isBluetoothOutput() }
    fun ms(v: Float) = String.format(Locale.US, "%.1f", v)

    SectionTitle(stringResource(R.string.air_latency))
    Column(Modifier.fillMaxWidth().panel().padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        @Composable fun row(label: String, value: String, strong: Boolean = false) {
            Row(Modifier.fillMaxWidth().semantics(mergeDescendants = true) { contentDescription = "$label $value" }, verticalAlignment = Alignment.CenterVertically) {
                Text(label, Modifier.weight(1f), color = if (strong) C.text else C.text2, style = MaterialTheme.typography.bodyMedium)
                Text(value, color = if (strong) C.brass else C.text, style = NumberStyle.copy(fontSize = if (strong) 17.sp else 14.sp))
            }
        }
        row(stringResource(R.string.air_delegate), when (accel) {
            Accel.GPU -> stringResource(R.string.air_delegate_gpu)
            Accel.CPU -> stringResource(if (gpuAsked) R.string.air_delegate_cpu_fallback else R.string.air_delegate_cpu_plain)
            null -> stringResource(R.string.air_delegate_loading)
        })
        row(stringResource(R.string.air_fps), if (lat.frames > 1) stringResource(R.string.air_fps_value, String.format(Locale.US, "%.0f", lat.fps)) else "–")
        row(stringResource(R.string.air_cam_to_app), if (clockOk && lat.captureToAppMs >= 0f) stringResource(R.string.air_ms, ms(lat.captureToAppMs)) else stringResource(R.string.air_not_measured))
        row(stringResource(R.string.air_detect), if (lat.frames > 0) stringResource(R.string.air_ms, ms(lat.detectMs)) else "–")
        row(stringResource(R.string.air_gesture), if (lat.frames > 0) stringResource(R.string.air_ms, String.format(Locale.US, "%.2f", lat.gestureMs)) else "–")
        row(stringResource(R.string.air_audio_out), if (info.latencyMs >= 0f) stringResource(R.string.air_ms, ms(info.latencyMs)) else stringResource(R.string.air_not_measured))
        if (predictMs >= 1f) {
            row(stringResource(R.string.air_total_raw), if (lat.frames > 0) stringResource(R.string.air_ms, ms(lat.totalMs(info.latencyMs))) else "–")
            row(stringResource(R.string.air_predict), "−" + stringResource(R.string.air_ms, String.format(Locale.US, "%.0f", predictMs)))
            row(stringResource(R.string.air_total), if (lat.frames > 0) stringResource(R.string.air_ms, ms(maxOf(0f, lat.totalMs(info.latencyMs) - predictMs))) else "–", strong = true)
        } else row(stringResource(R.string.air_total), if (lat.frames > 0) stringResource(R.string.air_ms, ms(lat.totalMs(info.latencyMs))) else "–", strong = true)
        if (!clockOk) Text(stringResource(R.string.air_clock_unknown), color = C.warn, style = MaterialTheme.typography.bodySmall)
        if (bt) Text(stringResource(R.string.air_bt_warning), color = C.warn, style = MaterialTheme.typography.bodySmall)
        Text(stringResource(R.string.air_latency_note), color = C.text3, style = MaterialTheme.typography.bodySmall)
    }
}

/**
 * Records ten seconds of what the hand model sees (landmarks only, no picture) and shares it as a text file, so a
 * real session can be replayed in the tests (LandmarkLog) and a tracking problem can be reproduced exactly.
 */
@Composable
private fun MotionRecorder(controller: AirController) {
    val ctx = LocalContext.current
    val recorded by controller.recorded.collectAsState()
    val left by controller.recordingLeft.collectAsState()
    var frames by remember { mutableIntStateOf(0) }
    LaunchedEffect(left) { while (left > 0 && controller.recorder.recording) { frames = controller.recorder.size(); kotlinx.coroutines.delay(250) } }
    SectionTitle(stringResource(R.string.air_motion_title))
    Text(stringResource(R.string.air_motion_sub), color = C.text3, style = MaterialTheme.typography.bodySmall)
    Row(Modifier.fillMaxWidth().padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        val busy = left > 0 && recorded == null
        StudioButton(Modifier.weight(1f), glyph = Glyph.RECORD, active = busy,
            label = if (busy) stringResource(R.string.air_motion_recording, frames) else stringResource(R.string.air_motion_record)) {
            if (!busy) controller.startRecording(10) else controller.recorder.stop()
        }
        recorded?.let { text ->
            StudioButton(Modifier.weight(1f), glyph = Glyph.SHARE, label = stringResource(R.string.air_motion_share, text.lines().count { l -> l.isNotBlank() && !l.startsWith("#") })) {
                runCatching {
                    val dir = java.io.File(ctx.cacheDir, "exports").apply { mkdirs() }
                    val f = java.io.File(dir, "air-landmarks-${System.currentTimeMillis() / 1000}.txt").apply { writeText(text) }
                    val uri = androidx.core.content.FileProvider.getUriForFile(ctx, ctx.packageName + ".files", f)
                    val send = Intent(Intent.ACTION_SEND).apply {
                        type = "text/plain"; putExtra(Intent.EXTRA_STREAM, uri); addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    }
                    ctx.startActivity(Intent.createChooser(send, null))
                }
            }
        }
    }
}
