package studio.nigun.ui.screens

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.net.Uri
import android.provider.Settings
import android.view.Surface
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.Camera
import androidx.camera.lifecycle.ProcessCameraProvider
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

private fun Context.hasCameraPermission() =
    ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED

@Composable
fun AirScreen(vm: StudioViewModel) {
    val ctx = LocalContext.current
    val hasCamera = remember { ctx.packageManager.hasSystemFeature(PackageManager.FEATURE_CAMERA_ANY) }
    var granted by remember { mutableStateOf(ctx.hasCameraPermission()) }
    var answers by remember { mutableIntStateOf(0) }
    var requesting by remember { mutableStateOf(false) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok -> granted = ok; answers++; requesting = false }

    // Coming back from the system settings: pick up a permission granted there.
    val owner = LocalLifecycleOwner.current
    DisposableEffect(owner) {
        val obs = LifecycleEventObserver { _, e -> if (e == Lifecycle.Event.ON_RESUME) granted = ctx.hasCameraPermission() }
        owner.lifecycle.addObserver(obs)
        onDispose { owner.lifecycle.removeObserver(obs) }
    }
    // Ask by ourselves only once ever; after that only when the person presses the button.
    LaunchedEffect(Unit) {
        if (hasCamera && !granted && !vm.prefs.cameraAsked) {
            vm.prefs.cameraAsked = true
            requesting = true
            launcher.launch(Manifest.permission.CAMERA)
        }
    }

    when {
        !hasCamera -> NoCameraPanel(vm, stringResource(R.string.air_no_camera), null, null)
        !granted && requesting -> NoCameraPanel(vm, stringResource(R.string.air_perm_body), null, null)
        !granted -> {
            // re-evaluated after every answer
            val rationale = remember(answers, granted) {
                ctx.findActivity()?.let { ActivityCompat.shouldShowRequestPermissionRationale(it, Manifest.permission.CAMERA) } ?: false
            }
            val canAsk = rationale || !vm.prefs.cameraAsked
            NoCameraPanel(
                vm,
                stringResource(if (canAsk) R.string.air_perm_body else R.string.air_perm_blocked),
                if (canAsk) stringResource(R.string.air_perm_allow) else stringResource(R.string.air_perm_settings),
            ) {
                if (canAsk) { vm.prefs.cameraAsked = true; requesting = true; launcher.launch(Manifest.permission.CAMERA) }
                else ctx.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", ctx.packageName, null))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            }
        }
        else -> AirStudio(vm)
    }
}

@Composable
private fun NoCameraPanel(vm: StudioViewModel, body: String, action: String?, onAction: (() -> Unit)?) {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            GlyphIcon(Glyph.CAMERA, C.text2, size = 28.dp)
            Spacer(Modifier.width(12.dp))
            Text(stringResource(R.string.air_perm_title), color = C.text, style = MaterialTheme.typography.titleLarge)
        }
        Text(body, color = C.text2, style = MaterialTheme.typography.bodyLarge)
        if (action != null && onAction != null) StudioButton(Modifier.fillMaxWidth(), glyph = Glyph.CAMERA, label = action, onClick = onAction)
        StudioButton(Modifier.fillMaxWidth(), glyph = Glyph.KEYS, label = stringResource(R.string.air_use_touch), active = true) { vm.tab(Screen.PLAY) }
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
    LaunchedEffect(controller) { while (true) { kotlinx.coroutines.delay(100); controller.watchdog() } }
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
    var lenses by remember { mutableStateOf<List<LensOption>>(emptyList()) }
    var cameraError by remember { mutableStateOf(false) }
    val landscape = LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE

    val video: @Composable (Modifier) -> Unit = { m ->
        Column(m) {
            Box(Modifier.weight(1f).fillMaxWidth().background(Color.Black), contentAlignment = Alignment.Center) {
                CameraFeed(controller, cfg, landscape, onLenses = { lenses = it }, onError = { cameraError = it })
            }
            StatusRow(controller, cfg)
            Text(stringResource(R.string.air_privacy), Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 2.dp),
                color = C.text3, style = MaterialTheme.typography.labelSmall, maxLines = 2)
        }
    }
    if (landscape) {
        Row(Modifier.fillMaxSize()) {
            video(Modifier.weight(0.56f).fillMaxHeight())
            ControlPanel(vm, controller, cfg, lenses, cameraError, Modifier.weight(0.44f).fillMaxHeight())
        }
    } else {
        Column(Modifier.fillMaxSize()) {
            video(Modifier.weight(0.6f).fillMaxWidth())
            ControlPanel(vm, controller, cfg, lenses, cameraError, Modifier.weight(0.4f).fillMaxWidth())
        }
    }
}

/** Binds CameraX to the screen's lifecycle and draws the tracking overlay on top of the picture. */
@Composable
private fun CameraFeed(controller: AirController, cfg: AirConfig, landscape: Boolean, onLenses: (List<LensOption>) -> Unit, onError: (Boolean) -> Unit) {
    val ctx = LocalContext.current
    val owner = LocalLifecycleOwner.current
    val view = LocalView.current
    val previewView = remember {
        PreviewView(ctx).apply {
            scaleType = PreviewView.ScaleType.FIT_CENTER
            implementationMode = PreviewView.ImplementationMode.COMPATIBLE
        }
    }
    var provider by remember { mutableStateOf<ProcessCameraProvider?>(null) }
    var lensList by remember { mutableStateOf<List<LensOption>>(emptyList()) }
    DisposableEffect(Unit) {
        val f = ProcessCameraProvider.getInstance(ctx)
        f.addListener({
            runCatching { f.get() }.onSuccess { p ->
                provider = p
                lensList = CameraRig.lenses(p)
                onLenses(lensList)
            }.onFailure { onError(true) }
        }, ContextCompat.getMainExecutor(ctx))
        onDispose { }
    }
    val lens = remember(lensList, cfg.front, cfg.backLensId) {
        if (cfg.front) lensList.firstOrNull { it.front } ?: lensList.firstOrNull()
        else lensList.firstOrNull { !it.front && it.id == cfg.backLensId } ?: lensList.firstOrNull { !it.front } ?: lensList.firstOrNull()
    }
    var camera by remember { mutableStateOf<Camera?>(null) }
    val fps = if (cfg.fps60) lens?.fps60 else null
    DisposableEffect(provider, lens, fps, landscape) {
        val p = provider
        if (p == null || lens == null) return@DisposableEffect onDispose { }
        val rotation = view.display?.rotation ?: Surface.ROTATION_0
        val preview = CameraRig.preview(rotation, fps)
        val analysis = CameraRig.analysis(rotation, fps)
        controller.tracker.mirror = lens.front
        controller.tracker.realtimeClock = lens.realtimeClock
        controller.cameraChanged()
        preview.setSurfaceProvider(previewView.surfaceProvider)
        analysis.setAnalyzer(controller.analysisExecutor, controller.tracker.analyzer)
        camera = runCatching {
            p.unbindAll()
            p.bindToLifecycle(owner, CameraRig.selector(lens.id), preview, analysis)
        }.getOrNull()
        onError(camera == null)
        onDispose {
            analysis.clearAnalyzer()
            runCatching { p.unbind(preview, analysis) }
            camera = null
            controller.cameraChanged()
        }
    }
    LaunchedEffect(camera, cfg.lock) { camera?.let { runCatching { CameraRig.setLocked(it, cfg.lock) } } }

    val snap by controller.snapshot.collectAsState()
    val aspect = snap?.aspect ?: if (landscape) 4f / 3f else 3f / 4f
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        Box(Modifier.aspectRatio(aspect, matchHeightConstraintsFirst = true)) {
            AndroidView({ previewView }, Modifier.fillMaxSize())
            Overlay(snap, Modifier.fillMaxSize())
        }
    }
}

// ---------------------------------------------------------------------------------------------- overlay

private val handColors get() = listOf(C.brass, C.sage)

@Composable
private fun Overlay(snap: AirSnapshot?, modifier: Modifier) {
    val tm = rememberTextMeasurer()
    val padNames = listOf(
        stringResource(R.string.air_pad_kick), stringResource(R.string.air_pad_snare), stringResource(R.string.air_pad_hat),
        stringResource(R.string.air_pad_open_hat), stringResource(R.string.air_pad_crash), stringResource(R.string.air_pad_tom),
    )
    Canvas(modifier) {
        val s = snap ?: return@Canvas
        when (val o = s.overlay) {
            is KeysOverlay -> drawKeys(o)
            is PadsOverlay -> drawPads(o, tm, padNames)
            is GuitarOverlay -> drawGuitar(o, tm)
            is ThereminOverlay -> drawTheremin(o, tm)
            null -> {}
        }
        for (h in s.hands) if (!h.lost) drawHand(h, handColors[h.slot % 2])
        if (s.calib == CalibState.RUNNING) {
            val w = size.width * 0.6f
            drawRoundRect(Color(0xAA000000), Offset((size.width - w) / 2, size.height * 0.08f), Size(w, 14f), CornerRadius(7f))
            drawRoundRect(C.brass, Offset((size.width - w) / 2, size.height * 0.08f), Size(w * s.calibProgress, 14f), CornerRadius(7f))
        }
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

private fun DrawScope.label(tm: TextMeasurer, text: String, x: Float, y: Float, color: Color = C.text, size: Int = 13, center: Boolean = true) {
    val r = tm.measure(text, TextStyle(color = color, fontSize = size.sp))
    val tl = if (center) Offset(x - r.size.width / 2f, y - r.size.height / 2f) else Offset(x, y - r.size.height / 2f)
    drawRoundRect(Color(0x99000000), tl - Offset(4f, 2f), Size(r.size.width + 8f, r.size.height + 4f), CornerRadius(6f))
    drawText(r, topLeft = tl)
}

private fun DrawScope.drawKeys(o: KeysOverlay) {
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
}

private fun DrawScope.drawPads(o: PadsOverlay, tm: TextMeasurer, names: List<String>) {
    val w = size.width; val h = size.height
    for (p in o.pads) {
        val tl = Offset(p.x0 * w, p.y0 * h); val sz = Size((p.x1 - p.x0) * w, (p.y1 - p.y0) * h)
        drawRoundRect(C.brass.copy(alpha = 0.12f + 0.55f * p.flash), tl, sz, CornerRadius(18f))
        drawRoundRect(if (p.flash > 0f) C.brass else C.text.copy(alpha = 0.6f), tl, sz, CornerRadius(18f), style = Stroke(3f))
        label(tm, names.getOrElse(p.kind) { "" }, tl.x + sz.width / 2, tl.y + 22f)
    }
}

private fun DrawScope.drawGuitar(o: GuitarOverlay, tm: TextMeasurer) {
    val w = size.width; val h = size.height
    val dash = PathEffect.dashPathEffect(floatArrayOf(14f, 10f))
    drawLine(C.text.copy(alpha = 0.4f), Offset(w / 2, 0f), Offset(w / 2, h), 2f, pathEffect = dash)
    val cx0 = if (o.chordSideLeft) 0f else w / 2
    val zone = (o.chordBottom - o.chordTop) * h / 7f
    for (i in 0..6) {
        val y = o.chordTop * h + i * zone
        val on = i == o.current
        drawRoundRect(if (on) C.sage.copy(alpha = 0.45f) else Color(0x33000000), Offset(cx0 + 12f, y + 3f), Size(w / 2 - 24f, zone - 6f), CornerRadius(10f))
        label(tm, o.chordNames[i], cx0 + w / 4, y + zone / 2, if (on) C.text else C.text2, if (on) 16 else 13)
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
        drawLine(C.text.copy(alpha = if (root) 0.35f else 0.14f), Offset(w * 0.5f, y * h), Offset(w, y * h), if (root) 2.5f else 1.5f)
        if (root) label(tm, noteName(p), w - 34f, y * h, C.text2, 11)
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
    Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        for (slot in 0..1) {
            val h = snap?.hands?.getOrNull(slot)
            val lost = h == null || h.lost
            val text = stringResource(R.string.air_hand_n, slot + 1) + " · " +
                if (lost) stringResource(R.string.air_hand_lost) else stringResource(R.string.air_hand_tracking, Math.round((h?.score ?: 0f) * 100))
            Row(Modifier.weight(1f).clip(RoundedCornerShape(50)).background(C.surface3).padding(horizontal = 10.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(10.dp).clip(RoundedCornerShape(50)).background(if (lost) C.record else handColors[slot]))
                Spacer(Modifier.width(6.dp))
                Text(text, color = if (lost) C.text2 else C.text, style = MaterialTheme.typography.labelMedium, maxLines = 1)
            }
        }
        val calibrated = snap?.calib == CalibState.DONE
        StudioButton(glyph = Glyph.HAND, label = stringResource(if (calibrated) R.string.air_recalibrate else R.string.air_calibrate),
            active = cfg.kind == AirKind.KEYS && snap?.calib != CalibState.DONE && snap?.calib != CalibState.RUNNING) {
            controller.engine.requestCalibration()
        }
    }
}

// ---------------------------------------------------------------------------------------------- controls

@Composable
private fun ControlPanel(vm: StudioViewModel, controller: AirController, cfg: AirConfig, lenses: List<LensOption>, cameraError: Boolean, modifier: Modifier) {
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
        if (cameraError) Text(stringResource(R.string.air_no_camera), color = C.warn, style = MaterialTheme.typography.bodySmall)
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
        val calibText = when (snap?.calib) {
            CalibState.RUNNING -> stringResource(R.string.air_calib_running)
            CalibState.FAILED -> stringResource(R.string.air_calib_failed)
            CalibState.DONE -> stringResource(R.string.air_calib_done)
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
        if (activeLens?.fps60 != null) {
            ToggleRow(stringResource(R.string.air_hfr), cfg.fps60, sub = stringResource(R.string.air_hfr_sub)) { v -> set { it.copy(fps60 = v) } }
        }
        ValueSlider(stringResource(R.string.air_smoothing), cfg.smoothing, 0f, 1f, format = { "${Math.round(it * 100)}%" }) { v -> set { it.copy(smoothing = v) } }
        ValueSlider(stringResource(R.string.air_confidence), cfg.confidence, 0.3f, 0.9f, format = { "${Math.round(it * 100)}%" }) { v -> set { it.copy(confidence = v) } }

        LatencyPanel(vm, controller)

        Text(stringResource(R.string.air_record_hint), Modifier.padding(top = 10.dp), color = C.text2, style = MaterialTheme.typography.bodySmall)
        Spacer(Modifier.height(16.dp))
    }
}

@Composable
private fun LatencyPanel(vm: StudioViewModel, controller: AirController) {
    val lat by controller.latency.collectAsState()
    val accel by controller.tracker.accel.collectAsState()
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
            HandTracker.Accel.GPU -> stringResource(R.string.air_delegate_gpu)
            HandTracker.Accel.CPU -> stringResource(R.string.air_delegate_cpu)
            null -> stringResource(R.string.air_delegate_loading)
        })
        row(stringResource(R.string.air_fps), if (lat.frames > 1) stringResource(R.string.air_fps_value, String.format(Locale.US, "%.0f", lat.fps)) else "–")
        row(stringResource(R.string.air_cam_to_app), if (clockOk && lat.captureToAppMs >= 0f) stringResource(R.string.air_ms, ms(lat.captureToAppMs)) else stringResource(R.string.air_not_measured))
        row(stringResource(R.string.air_detect), if (lat.frames > 0) stringResource(R.string.air_ms, ms(lat.detectMs)) else "–")
        row(stringResource(R.string.air_gesture), if (lat.frames > 0) stringResource(R.string.air_ms, String.format(Locale.US, "%.2f", lat.gestureMs)) else "–")
        row(stringResource(R.string.air_audio_out), if (info.latencyMs >= 0f) stringResource(R.string.air_ms, ms(info.latencyMs)) else stringResource(R.string.air_not_measured))
        row(stringResource(R.string.air_total), if (lat.frames > 0) stringResource(R.string.air_ms, ms(lat.totalMs(info.latencyMs))) else "–", strong = true)
        if (!clockOk) Text(stringResource(R.string.air_clock_unknown), color = C.warn, style = MaterialTheme.typography.bodySmall)
        if (bt) Text(stringResource(R.string.air_bt_warning), color = C.warn, style = MaterialTheme.typography.bodySmall)
        Text(stringResource(R.string.air_latency_note), color = C.text3, style = MaterialTheme.typography.bodySmall)
    }
}
