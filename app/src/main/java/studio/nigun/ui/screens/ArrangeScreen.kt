package studio.nigun.ui.screens

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.roundToLong
import studio.nigun.R
import studio.nigun.Screen
import studio.nigun.StudioViewModel
import studio.nigun.audio.NativeEngine
import studio.nigun.audio.TrackParam
import studio.nigun.edit.NoteOps
import studio.nigun.instruments.Presets
import studio.nigun.model.*
import studio.nigun.ui.components.*
import studio.nigun.ui.rememberPlayhead
import studio.nigun.ui.theme.C

private enum class DragMode { NONE, PAN, MOVE, RESIZE_END, RESIZE_START, LOOP, SEEK }

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun ArrangeScreen(vm: StudioViewModel) {
    val project by vm.project.collectAsState()
    val ui by vm.ui.collectAsState()
    val p = project ?: return
    val density = LocalDensity.current
    val trackH = with(density) { 84.dp.toPx() }
    val rulerH = with(density) { 34.dp.toPx() }
    val edgePx = with(density) { 18.dp.toPx() }
    var pxPerTick by remember { mutableFloatStateOf(with(density) { 0.05.dp.toPx() }) }
    var scrollTick by remember { mutableFloatStateOf(0f) }
    var scrollY by remember { mutableFloatStateOf(0f) }
    var snapMode by remember { mutableIntStateOf(1) }   // 0 bar, 1 beat, 2 free
    var follow by remember { mutableStateOf(true) }
    var addMenu by remember { mutableStateOf(false) }
    var trackMenu by remember { mutableStateOf<String?>(null) }
    var renameTrack by remember { mutableStateOf<String?>(null) }
    var clipMenu by remember { mutableStateOf(false) }
    var chordSheet by remember { mutableStateOf(false) }
    var presetPicker by remember { mutableStateOf<Pair<Boolean, String?>?>(null) }  // (forNewTrack, trackId)
    var laneWidth by remember(p.id) { mutableFloatStateOf(1f) }
    var showAuto by remember { mutableStateOf(false) }
    var autoParam by remember { mutableStateOf(TrackParam.VOLUME_DB) }
    val playhead by rememberPlayhead(vm)
    val projRef = rememberUpdatedState(p)

    fun snap(t: Float): Long {
        val g = when (snapMode) { 0 -> p.barTicks; 1 -> p.beatTicks; else -> 1L }
        return NoteOps.snap(t.roundToLong(), g)
    }
    // follow the playhead while playing
    LaunchedEffect(playhead, follow) {
        if (follow && vm.playing) {
            val x = (playhead.toFloat() - scrollTick) * pxPerTick
            if (x > laneWidth * 0.85f || x < 0) scrollTick = max(0f, playhead.toFloat() - laneWidth * 0.1f / pxPerTick)
        }
    }

    Column(Modifier.fillMaxSize()) {
        // ---- toolbar
        Row(
            Modifier.fillMaxWidth().background(C.bg).horizontalScroll(rememberScrollState()).padding(horizontal = 6.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically,
        ) {
            Box {
                StudioButton(glyph = Glyph.PLUS, label = stringResource(R.string.add_track)) { addMenu = true }
                DropdownMenu(addMenu, { addMenu = false }, containerColor = C.surface2) {
                    DropdownMenuItem({ Text(stringResource(R.string.add_instrument)) }, { addMenu = false; presetPicker = true to null }, Modifier.heightIn(min = 48.dp))
                    DropdownMenuItem({ Text(stringResource(R.string.add_drums)) }, { addMenu = false; vm.addTrack(Presets.defaultDrums) }, Modifier.heightIn(min = 48.dp))
                    DropdownMenuItem({ Text(stringResource(R.string.add_audio)) }, { addMenu = false; vm.addAudioTrack() }, Modifier.heightIn(min = 48.dp))
                    DropdownMenuItem({ Text(stringResource(R.string.add_sampler)) }, { addMenu = false; vm.addTrack(Presets.byId("sampler.basic")!!) }, Modifier.heightIn(min = 48.dp))
                }
            }
            Segmented(listOf(0 to stringResource(R.string.snap_bar), 1 to stringResource(R.string.snap_beat), 2 to stringResource(R.string.snap_off)), snapMode, Modifier.width(210.dp)) { snapMode = it }
            StudioButton(glyph = Glyph.ZOOM_OUT, description = stringResource(R.string.zoom_out)) { pxPerTick = (pxPerTick / 1.4f).coerceAtLeast(0.002f) }
            StudioButton(glyph = Glyph.ZOOM_IN, description = stringResource(R.string.zoom_in)) { pxPerTick = (pxPerTick * 1.4f).coerceAtMost(2f) }
            StudioButton(label = stringResource(R.string.follow), active = follow) { follow = !follow }
            StudioButton(glyph = Glyph.SPARK, label = stringResource(R.string.compose)) { vm.navigate(Screen.COMPOSE) }
            RhythmBrowserButton(vm)
            StudioButton(Modifier.testTag("arr.chords"), label = stringResource(R.string.chords_title), active = chordSheet) { chordSheet = true }
            StudioButton(Modifier.testTag("arr.auto"), glyph = Glyph.KNOB, label = stringResource(R.string.automation), active = showAuto) { showAuto = !showAuto }
        }
        if (chordSheet) ChordTrackSheet(vm) { chordSheet = false }
        if (p.tracks.isEmpty()) {
            Box(Modifier.fillMaxWidth().padding(24.dp)) { Text(stringResource(R.string.empty_song_hint), color = C.text2) }
        }
        Row(Modifier.weight(1f).fillMaxWidth()) {
            // ---- track headers (scroll in sync with the lanes)
            Column(Modifier.width(166.dp).fillMaxHeight().clipToBounds().background(C.surface)) {
                Box(Modifier.height(34.dp).fillMaxWidth().background(C.bg), contentAlignment = Alignment.Center) {
                    Text(stringResource(R.string.double_tap_hint), color = C.text3, fontSize = 10.sp, maxLines = 2, modifier = Modifier.padding(4.dp))
                }
                Box(Modifier.fillMaxSize().clipToBounds()) {
                    Column(Modifier.offset { androidx.compose.ui.unit.IntOffset(0, -scrollY.toInt()) }) {
                        p.tracks.forEach { t ->
                            TrackHeader(vm, t, selected = t.id == ui.selectedTrackId, height = 84.dp,
                                onMenu = { trackMenu = t.id })
                            Box {
                                DropdownMenu(trackMenu == t.id, { trackMenu = null }, containerColor = C.surface2) {
                                    @Composable fun item(label: Int, action: () -> Unit) =
                                        DropdownMenuItem({ Text(stringResource(label)) }, { trackMenu = null; action() }, Modifier.heightIn(min = 48.dp))
                                    item(R.string.rename) { renameTrack = t.id }
                                    if (t.type != TrackType.AUDIO) item(R.string.change_sound) { presetPicker = false to t.id }
                                    if (t.type != TrackType.AUDIO) item(R.string.edit_sound) { vm.selectTrack(t.id); vm.navigate(Screen.SOUND) }
                                    item(R.string.track_fx) { vm.selectTrack(t.id); vm.navigate(Screen.FX) }
                                    item(R.string.color) { vm.setTrackColor(t.id, (t.color + 1) % TRACK_COLOR_COUNT) }
                                    item(R.string.move_up) { vm.moveTrack(t.id, -1) }
                                    item(R.string.move_down) { vm.moveTrack(t.id, 1) }
                                    item(R.string.duplicate) { vm.duplicateTrack(t.id) }
                                    item(R.string.delete) { vm.deleteTrack(t.id) }
                                }
                            }
                        }
                    }
                }
            }
            // ---- ruler + lanes. Time always runs left to right, also in Hebrew.
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                val drag = remember { object { var mode = DragMode.NONE; var trackId: String? = null; var clipId: String? = null; var startTick = 0L; var startLen = 0L; var downTick = 0f; var loopA = 0L; var offset = 0L; var startOffset = 0L } }
                Canvas(
                    Modifier.weight(1f).fillMaxHeight().clipToBounds()
                        .semantics { contentDescription = "timeline" }
                        .pointerInput(Unit) {
                            detectTapGestures(
                                onTap = { o ->
                                    val pr = projRef.value
                                    if (o.y < rulerH) { vm.seek(snap(scrollTick + o.x / pxPerTick)); return@detectTapGestures }
                                    val hit = hitClip(pr, o, scrollTick, scrollY, pxPerTick, rulerH, trackH)
                                    val ti = ((o.y - rulerH + scrollY) / trackH).toInt()
                                    if (hit != null) vm.selectClip(hit.first.id, hit.second.id)
                                    else { vm.selectClip(pr.tracks.getOrNull(ti)?.id, null) }
                                },
                                onDoubleTap = { o ->
                                    val pr = projRef.value
                                    if (o.y < rulerH) return@detectTapGestures
                                    val hit = hitClip(pr, o, scrollTick, scrollY, pxPerTick, rulerH, trackH)
                                    if (hit != null) { vm.selectClip(hit.first.id, hit.second.id); vm.tab(Screen.EDIT); return@detectTapGestures }
                                    val t = pr.tracks.getOrNull(((o.y - rulerH + scrollY) / trackH).toInt()) ?: return@detectTapGestures
                                    if (t.type == TrackType.AUDIO) return@detectTapGestures
                                    val start = NoteOps.snap((scrollTick + o.x / pxPerTick).toLong() - pr.barTicks / 2, pr.barTicks).coerceAtLeast(0)
                                    vm.addMidiClip(t.id, start, pr.barTicks)
                                },
                                onLongPress = { o ->
                                    val pr = projRef.value
                                    val hit = hitClip(pr, o, scrollTick, scrollY, pxPerTick, rulerH, trackH) ?: return@detectTapGestures
                                    vm.selectClip(hit.first.id, hit.second.id); clipMenu = true
                                },
                            )
                        }
                        .pointerInput(Unit) {
                            awaitEachGesture {
                                val down = awaitFirstDown(requireUnconsumed = false)
                                val pr = projRef.value
                                val o = down.position
                                val hit = hitClip(pr, o, scrollTick, scrollY, pxPerTick, rulerH, trackH)
                                drag.mode = DragMode.NONE
                                var moved = false
                                var lastSpan = -1f
                                while (true) {
                                    val ev = awaitPointerEvent(PointerEventPass.Main)
                                    val pressed = ev.changes.filter { it.pressed }
                                    if (pressed.isEmpty()) break
                                    if (pressed.size >= 2) {
                                        // pinch: horizontal zoom around the centre, two-finger pan
                                        val a = pressed[0].position; val b = pressed[1].position
                                        val span = abs(a.x - b.x).coerceAtLeast(20f)
                                        val cx = (a.x + b.x) / 2
                                        if (lastSpan > 0) {
                                            val anchor = scrollTick + cx / pxPerTick
                                            pxPerTick = (pxPerTick * span / lastSpan).coerceIn(0.002f, 2f)
                                            scrollTick = (anchor - cx / pxPerTick).coerceAtLeast(0f)
                                            val dy = (pressed[0].positionChange().y + pressed[1].positionChange().y) / 2
                                            scrollY = (scrollY - dy).coerceIn(0f, max(0f, pr.tracks.size * trackH - size.height + rulerH))
                                        }
                                        lastSpan = span
                                        if (drag.mode == DragMode.MOVE || drag.mode == DragMode.RESIZE_END || drag.mode == DragMode.RESIZE_START) vm.endGesture()
                                        drag.mode = DragMode.PAN
                                        ev.changes.forEach { it.consume() }
                                        continue
                                    }
                                    val ch = pressed[0]
                                    val total = ch.position - o
                                    if (!moved && total.getDistance() > viewConfiguration.touchSlop) {
                                        moved = true
                                        val prj = projRef.value
                                        drag.downTick = scrollTick + o.x / pxPerTick
                                        drag.mode = when {
                                            o.y < rulerH -> if (prj.loopEnabled || true) DragMode.LOOP else DragMode.SEEK
                                            hit != null -> {
                                                val (t, c) = hit
                                                val xEnd = (c.end - scrollTick) * pxPerTick
                                                val xStart = (c.start - scrollTick) * pxPerTick
                                                drag.trackId = t.id; drag.clipId = c.id; drag.startTick = c.start; drag.startLen = c.length; drag.startOffset = c.sampleOffset
                                                vm.beginGesture()
                                                when {
                                                    abs(o.x - xEnd) < edgePx -> DragMode.RESIZE_END
                                                    abs(o.x - xStart) < edgePx -> DragMode.RESIZE_START
                                                    else -> DragMode.MOVE
                                                }
                                            }
                                            else -> DragMode.PAN
                                        }
                                        drag.loopA = snap(drag.downTick)
                                    }
                                    if (moved) {
                                        val prj = projRef.value
                                        val tickNow = scrollTick + ch.position.x / pxPerTick
                                        val dTick = tickNow - drag.downTick
                                        when (drag.mode) {
                                            DragMode.PAN -> {
                                                val d = ch.positionChange()
                                                scrollTick = (scrollTick - d.x / pxPerTick).coerceAtLeast(0f)
                                                scrollY = (scrollY - d.y).coerceIn(0f, max(0f, prj.tracks.size * trackH - size.height + rulerH))
                                            }
                                            DragMode.MOVE -> {
                                                val newStart = snap(drag.startTick + dTick).coerceAtLeast(0)
                                                val ti = ((ch.position.y - rulerH + scrollY) / trackH).toInt().coerceIn(0, prj.tracks.size - 1)
                                                val target = prj.tracks[ti].id
                                                vm.moveClipToTrack(drag.trackId!!, target, drag.clipId!!, newStart)
                                                drag.trackId = prj.tracks.firstOrNull { t -> t.clips.any { it.id == drag.clipId } }?.id ?: drag.trackId
                                                if (projRef.value.tracks.any { t -> t.id == target && t.clips.any { it.id == drag.clipId } }) drag.trackId = target
                                            }
                                            DragMode.RESIZE_END -> {
                                                val min = prj.beatTicks / 4
                                                val newLen = max(min, snap(drag.startTick + drag.startLen + dTick) - drag.startTick)
                                                // extending a MIDI clip loops its content (loopLength stays)
                                                vm.updateClip(drag.trackId!!, drag.clipId!!) { c ->
                                                    if (c.kind == ClipKind.AUDIO) {
                                                        val spt = 48000.0 * 60.0 / (prj.tempo * PPQ)
                                                        val maxLen = prj.samples.firstOrNull { it.id == c.sampleId }?.let { ((it.frames - c.sampleOffset) / spt).toLong() } ?: newLen
                                                        c.copy(length = newLen.coerceAtMost(maxLen))
                                                    } else c.copy(length = newLen)
                                                }
                                            }
                                            DragMode.RESIZE_START -> {
                                                val endT = drag.startTick + drag.startLen
                                                val ns = snap(drag.startTick + dTick).coerceIn(0, endT - prj.beatTicks / 4)
                                                val delta = ns - drag.startTick
                                                vm.updateClip(drag.trackId!!, drag.clipId!!) { c ->
                                                    if (c.kind == ClipKind.AUDIO) {
                                                        val spt = 48000.0 * 60.0 / (prj.tempo * PPQ)
                                                        val off = (drag.startOffset + delta * spt).toLong()
                                                        if (off < 0) c else c.copy(start = ns, length = endT - ns, sampleOffset = off)
                                                    } else {
                                                        // trim the front: shift notes so they stay where they were in the song
                                                        val shift = ns - c.start
                                                        c.copy(start = ns, length = endT - ns,
                                                            notes = c.notes.map { it.copy(start = it.start - shift) }.filter { it.start >= 0 },
                                                            loopLength = if (c.loopLength == c.length) endT - ns else c.loopLength)
                                                    }
                                                }
                                            }
                                            DragMode.LOOP -> {
                                                val b = snap(tickNow)
                                                drag.offset = b
                                            }
                                            else -> {}
                                        }
                                        ch.consume()
                                    }
                                }
                                when (drag.mode) {
                                    DragMode.MOVE, DragMode.RESIZE_END, DragMode.RESIZE_START -> vm.endGesture()
                                    DragMode.LOOP -> { val a = minOf(drag.loopA, drag.offset); val b = maxOf(drag.loopA, drag.offset); if (b - a >= p.beatTicks) vm.setLoop(a, b) }
                                    else -> {}
                                }
                                drag.mode = DragMode.NONE
                            }
                        }
                ) {
                    if (laneWidth <= 1f && size.width > 1f) {
                        // first layout of this project: fit the whole song (at least 4 bars) to the screen
                        pxPerTick = (size.width / (maxOf(p.contentEnd(), p.barTicks * 4) * 1.05f)).coerceIn(0.002f, 2f)
                    }
                    laneWidth = size.width
                    drawTimeline(p, ui.selectedTrackId, ui.selectedClipId, scrollTick, scrollY, pxPerTick, rulerH, trackH, playhead.toFloat(),
                        if (drag.mode == DragMode.LOOP) minOf(drag.loopA, drag.offset) to maxOf(drag.loopA, drag.offset) else null)
                    // the automation of every track over its clips, while the lane editor is open
                    if (showAuto) p.tracks.forEachIndexed { i, t ->
                        val y = rulerH + i * trackH - scrollY
                        if (y + trackH >= rulerH && y <= size.height && t.automation.any { it.param == autoParam.name && it.points.isNotEmpty() })
                            drawAutomationCurve(t, autoParam, scrollTick, pxPerTick, y + 8f, trackH - 16f, strong = t.id == ui.selectedTrackId)
                    }
                }
            }
        }
        if (showAuto) (vm.selectedTrack ?: p.tracks.firstOrNull())?.let { at ->
            AutomationLanePanel(vm, p, at, autoParam, { autoParam = it }, scrollTick, pxPerTick, playhead.toFloat())
        }
        vm.selectedTrack?.let { st -> if (st.type == TrackType.AUDIO && vm.selectedClip == null)
            Row(Modifier.fillMaxWidth().background(C.surface).padding(6.dp)) { AudioTrackImport(vm, st) } }
        // ---- selected clip actions
        val sel = vm.selectedClip
        if (sel != null) {
            val tid = ui.selectedTrackId!!
            Row(Modifier.fillMaxWidth().background(C.surface).horizontalScroll(rememberScrollState()).padding(6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                StudioButton(glyph = Glyph.EDIT, label = stringResource(R.string.edit_clip)) { vm.tab(Screen.EDIT) }
                StudioButton(glyph = Glyph.SCISSORS, label = stringResource(R.string.split)) { vm.splitClip(tid, sel.id, playhead.toLong()) }
                StudioButton(glyph = Glyph.COPY, label = stringResource(R.string.duplicate)) { vm.duplicateClip(tid, sel.id) }
                StudioButton(glyph = Glyph.LOOP, label = stringResource(R.string.loop_clip)) { vm.setLoop(sel.start, sel.end) }
                StudioButton(glyph = Glyph.TRASH, label = stringResource(R.string.delete)) { vm.deleteClip(tid, sel.id) }
            }
        }
    }
    if (clipMenu) {
        val sel = vm.selectedClip
        val tid = ui.selectedTrackId
        if (sel == null || tid == null) clipMenu = false else AlertDialog(
            onDismissRequest = { clipMenu = false }, containerColor = C.surface2,
            title = { Text(sel.name.ifBlank { stringResource(if (sel.kind == ClipKind.AUDIO) R.string.audio_clip else R.string.new_clip) }, color = C.text) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    StudioButton(Modifier.fillMaxWidth(), glyph = Glyph.EDIT, label = stringResource(R.string.edit_clip)) { clipMenu = false; vm.tab(Screen.EDIT) }
                    StudioButton(Modifier.fillMaxWidth(), glyph = Glyph.SCISSORS, label = stringResource(R.string.split)) { clipMenu = false; vm.splitClip(tid, sel.id, playhead.toLong()) }
                    StudioButton(Modifier.fillMaxWidth(), glyph = Glyph.COPY, label = stringResource(R.string.duplicate)) { clipMenu = false; vm.duplicateClip(tid, sel.id) }
                    StudioButton(Modifier.fillMaxWidth(), glyph = Glyph.LOOP, label = stringResource(R.string.loop_clip)) { clipMenu = false; vm.setLoop(sel.start, sel.end) }
                    StudioButton(Modifier.fillMaxWidth(), glyph = Glyph.TRASH, label = stringResource(R.string.delete)) { clipMenu = false; vm.deleteClip(tid, sel.id) }
                }
            },
            confirmButton = { TextButton({ clipMenu = false }) { Text(stringResource(R.string.close), color = C.brass) } },
        )
    }
    renameTrack?.let { id -> p.track(id)?.let { t -> TextPrompt(stringResource(R.string.rename), t.name, { renameTrack = null }) { vm.renameTrack(id, it) } } }
    presetPicker?.let { (forNew, tid) ->
        PresetPickerDialog(vm, onDismiss = { presetPicker = null }) { preset ->
            presetPicker = null
            if (forNew) vm.addTrack(preset) else if (tid != null) vm.setPreset(tid, preset)
        }
    }
}

private fun Color.toArgbInt(): Int = android.graphics.Color.argb((alpha * 255).toInt(), (red * 255).toInt(), (green * 255).toInt(), (blue * 255).toInt())

private fun hitClip(p: Project, o: Offset, scrollTick: Float, scrollY: Float, ppt: Float, rulerH: Float, trackH: Float): Pair<Track, Clip>? {
    if (o.y < rulerH) return null
    val ti = ((o.y - rulerH + scrollY) / trackH).toInt()
    val t = p.tracks.getOrNull(ti) ?: return null
    val tick = scrollTick + o.x / ppt
    val slack = 12f / ppt
    return t.clips.lastOrNull { tick >= it.start - slack && tick <= it.end + slack }?.let { t to it }
}

private val peakCache = HashMap<String, FloatArray>()

private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawTimeline(
    p: Project, selTrack: String?, selClip: String?, scrollTick: Float, scrollY: Float, ppt: Float, rulerH: Float, trackH: Float,
    playhead: Float, loopPreview: Pair<Long, Long>?,
) {
    val w = size.width
    val firstTick = scrollTick
    val lastTick = scrollTick + w / ppt
    // lanes background and grid
    drawRect(C.bg, Offset(0f, rulerH), Size(w, size.height - rulerH))
    p.tracks.forEachIndexed { i, t ->
        val y = rulerH + i * trackH - scrollY
        if (y > size.height || y + trackH < rulerH) return@forEachIndexed
        drawRect(if (t.id == selTrack) C.surface2 else if (i % 2 == 0) C.surface else C.bg, Offset(0f, y), Size(w, trackH))
        drawLine(C.grid, Offset(0f, y + trackH), Offset(w, y + trackH), 1f)
    }
    val beatPx = p.beatTicks * ppt
    val showBeats = beatPx > 14f
    var bar = (firstTick / p.barTicks).toLong()
    while (bar * p.barTicks <= lastTick) {
        val x = (bar * p.barTicks - scrollTick) * ppt
        drawLine(C.gridStrong, Offset(x, rulerH), Offset(x, size.height), 1.5f)
        if (showBeats) for (b in 1 until p.timeSigNum) {
            val bx = x + b * beatPx
            drawLine(C.grid, Offset(bx, rulerH), Offset(bx, size.height), 1f)
        }
        bar++
    }
    // clips
    val paint = android.graphics.Paint().apply { isAntiAlias = true; textSize = 11.sp.toPx(); color = android.graphics.Color.rgb(14, 15, 17); isFakeBoldText = true }
    p.tracks.forEachIndexed { i, t ->
        val y = rulerH + i * trackH - scrollY
        if (y > size.height || y + trackH < rulerH) return@forEachIndexed
        val col = C.trackColor(t.color)
        for (c in t.clips) {
            if (c.end < firstTick || c.start > lastTick) continue
            val x0 = (c.start - scrollTick) * ppt
            val x1 = (c.end - scrollTick) * ppt
            val top = y + 4f; val h = trackH - 8f
            val sel = c.id == selClip
            drawRoundRect(col.copy(alpha = 0.28f), Offset(x0, top), Size(x1 - x0, h), CornerRadius(8f))
            drawRoundRect(col, Offset(x0, top), Size(x1 - x0, 18.dp.toPx().coerceAtMost(h)), CornerRadius(8f))
            drawRoundRect(if (sel) C.text else col.copy(alpha = 0.8f), Offset(x0, top), Size(x1 - x0, h), CornerRadius(8f), style = Stroke(if (sel) 3f else 1.2f))
            drawContext.canvas.nativeCanvas.apply {
                save(); clipRect(x0, top, x1, top + h)
                drawText(c.name.ifBlank { t.name }, x0 + 8f, top + 13.sp.toPx(), paint)
                restore()
            }
            val bodyTop = top + 20.dp.toPx(); val bodyH = h - 22.dp.toPx()
            if (c.kind == ClipKind.MIDI && c.notes.isNotEmpty() && bodyH > 4) {
                val lo = c.notes.minOf { it.pitch }; val hi = c.notes.maxOf { it.pitch }
                val range = (hi - lo + 1).coerceAtLeast(12)
                val period = c.loopLength.coerceAtLeast(1)
                var rep = 0L
                while (rep * period < c.length) {
                    for (n in c.notes) {
                        val s = c.start + rep * period + n.start
                        if (rep * period + n.start >= c.length) continue
                        val nx0 = (s - scrollTick) * ppt
                        val nx1 = (minOf(s + n.length, c.end) - scrollTick) * ppt
                        if (nx1 < 0 || nx0 > w) continue
                        val ny = bodyTop + bodyH - (n.pitch - lo + 1).toFloat() / range * bodyH
                        drawRect(col, Offset(nx0, ny), Size(max(2f, nx1 - nx0 - 1f), max(2f, bodyH / range)))
                    }
                    if (rep > 0) { val lx = (c.start + rep * period - scrollTick) * ppt; drawLine(col.copy(alpha = 0.5f), Offset(lx, bodyTop), Offset(lx, bodyTop + bodyH), 1f) }
                    rep++
                }
            } else if (c.kind == ClipKind.AUDIO && bodyH > 4) {
                val spt = 48000.0 * 60.0 / (p.tempo * PPQ)
                val frames = (c.length * spt).toLong()
                val buckets = ((x1 - x0) / 3f).toInt().coerceIn(8, 2000)
                val key = "${c.sampleId}:${c.sampleOffset}:$frames:$buckets"
                val peaks = peakCache.getOrPut(key) {
                    runCatching { NativeEngine.nativePeaks(c.sampleId, c.sampleOffset, c.sampleOffset + frames, buckets) }.getOrDefault(FloatArray(0))
                }
                if (peaks.size == buckets * 2) {
                    val mid = bodyTop + bodyH / 2
                    val g = Math.pow(10.0, c.gainDb / 20.0).toFloat()
                    for (k in 0 until buckets) {
                        val x = x0 + (x1 - x0) * k / buckets
                        if (x < -4 || x > w + 4) continue
                        drawLine(col, Offset(x, mid - (peaks[2 * k + 1] * g).coerceIn(0f, 1f) * bodyH / 2), Offset(x, mid - (peaks[2 * k] * g).coerceIn(-1f, 0f) * bodyH / 2), 2f)
                    }
                }
                if (c.fadeIn > 0) drawLine(C.text, Offset(x0, bodyTop + bodyH), Offset(x0 + c.fadeIn * ppt, bodyTop), 1.5f)
                if (c.fadeOut > 0) drawLine(C.text, Offset(x1 - c.fadeOut * ppt, bodyTop), Offset(x1, bodyTop + bodyH), 1.5f)
            }
            // resize grips
            drawRoundRect(C.text.copy(alpha = 0.6f), Offset(x1 - 7f, top + h / 2 - 12f), Size(3f, 24f), CornerRadius(2f))
        }
    }
    // ruler
    drawRect(C.surface, Offset(0f, 0f), Size(w, rulerH))
    val loop = loopPreview ?: if (p.loopEnabled) p.loopStart to p.loopEnd else null
    if (loop != null) {
        val lx0 = (loop.first - scrollTick) * ppt; val lx1 = (loop.second - scrollTick) * ppt
        drawRect((if (p.loopEnabled || loopPreview != null) C.brass else C.outline).copy(alpha = 0.35f), Offset(lx0, 0f), Size(lx1 - lx0, rulerH))
        drawRect(C.brass.copy(alpha = 0.06f), Offset(lx0, rulerH), Size(lx1 - lx0, size.height - rulerH))
    }
    val rp = android.graphics.Paint().apply { isAntiAlias = true; textSize = 12.sp.toPx(); color = android.graphics.Color.rgb(179, 173, 163) }
    bar = (firstTick / p.barTicks).toLong()
    val barPx = p.barTicks * ppt
    val labelEvery = when { barPx > 60 -> 1; barPx > 30 -> 2; barPx > 12 -> 4; else -> 8 }
    while (bar * p.barTicks <= lastTick) {
        val x = (bar * p.barTicks - scrollTick) * ppt
        drawLine(C.outline, Offset(x, rulerH * 0.55f), Offset(x, rulerH), 1.5f)
        if (bar % labelEvery == 0L) drawContext.canvas.nativeCanvas.drawText("${bar + 1}", x + 4f, rulerH * 0.62f, rp)
        bar++
    }
    // the chord track: each chord's name where the band took it
    if (p.chordTrack.marks.isNotEmpty()) {
        val cp = android.graphics.Paint().apply { isAntiAlias = true; textSize = 11.sp.toPx(); color = C.brass.toArgbInt(); isFakeBoldText = true }
        var lastX = -1e9f
        for (m in p.chordTrack.marks) {
            if (m.tick < firstTick - p.barTicks || m.tick > lastTick) continue
            val x = (m.tick - scrollTick) * ppt
            if (x - lastX < 22f) continue
            drawLine(C.brass, Offset(x, rulerH * 0.7f), Offset(x, rulerH), 1.5f)
            drawContext.canvas.nativeCanvas.drawText(chordMarkName(m, p.keyRoot, p.scale), x + 3f, rulerH - 3f, cp)
            lastX = x
        }
    }
    // playhead
    val px = (playhead - scrollTick) * ppt
    if (px in 0f..w) {
        drawLine(C.brass, Offset(px, 0f), Offset(px, size.height), 2.5f)
        val path = androidx.compose.ui.graphics.Path().apply { moveTo(px - 8f, 0f); lineTo(px + 8f, 0f); lineTo(px, 12f); close() }
        drawPath(path, C.brass)
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun TrackHeader(vm: StudioViewModel, t: Track, selected: Boolean, height: androidx.compose.ui.unit.Dp, onMenu: () -> Unit) {
    val col = C.trackColor(t.color)
    Row(
        Modifier.height(height).fillMaxWidth().background(if (selected) C.surface3 else C.surface)
            .combinedClickable(onClick = { vm.selectTrack(t.id) }, onLongClick = onMenu),
    ) {
        Box(Modifier.width(5.dp).fillMaxHeight().background(col))
        Column(Modifier.weight(1f).padding(start = 6.dp, end = 2.dp, top = 3.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(t.name, color = C.text, style = MaterialTheme.typography.labelMedium, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                Box(Modifier.size(30.dp).clip(RoundedCornerShape(6.dp)).clickable(onClick = onMenu), contentAlignment = Alignment.Center) {
                    GlyphIcon(Glyph.DOTS, C.text2, size = 18.dp)
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                MiniToggle("M", t.param(TrackParam.MUTE) > 0.5f, C.warn, stringResource(R.string.mute)) { vm.toggleParam(t.id, TrackParam.MUTE) }
                MiniToggle("S", t.param(TrackParam.SOLO) > 0.5f, C.sage, stringResource(R.string.solo)) { vm.toggleParam(t.id, TrackParam.SOLO) }
                MiniToggle("R", t.armed, C.record, stringResource(R.string.arm)) { vm.toggleArm(t.id) }
            }
        }
    }
}

@Composable
fun MiniToggle(label: String, on: Boolean, color: Color, description: String, onClick: () -> Unit) {
    Box(
        Modifier.size(48.dp, 48.dp).clip(RoundedCornerShape(8.dp)).background(if (on) color else C.surface3)
            .clickable(onClick = onClick).semantics { contentDescription = description },
        contentAlignment = Alignment.Center,
    ) { Text(label, color = if (on) C.bg else C.text2, style = MaterialTheme.typography.labelLarge) }
}
