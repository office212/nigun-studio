package studio.nigun.ui.screens

import android.view.MotionEvent
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.pointerInteropFilter
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import studio.nigun.R
import studio.nigun.StudioViewModel
import studio.nigun.audio.TrackParam
import studio.nigun.edit.NoteOps
import studio.nigun.model.*
import studio.nigun.ui.components.*
import studio.nigun.ui.rememberPlayhead
import studio.nigun.ui.theme.C

enum class RollTool { DRAW, SELECT, ERASE }
enum class Lane { VELOCITY, VOLUME, PAN, FILTER }

/** Notes beyond the loop period never play; editing there first unrolls the repetitions. */
fun unrollIfNeeded(c: Clip, tick: Long): Clip {
    if (tick < c.loopLength || c.loopLength >= c.length) return c
    val period = c.loopLength.coerceAtLeast(1)
    val notes = ArrayList<Note>()
    var rep = 0L
    while (rep * period < c.length) {
        c.notes.forEach { n -> if (rep * period + n.start < c.length) notes += n.copy(start = rep * period + n.start) }
        rep++
    }
    return c.copy(notes = notes, loopLength = c.length)
}

@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun PianoRoll(vm: StudioViewModel, track: Track, clip: Clip) {
    val project by vm.project.collectAsState()
    val p = project ?: return
    val ui by vm.ui.collectAsState()
    val density = LocalDensity.current
    val scope = rememberCoroutineScope()
    val keyW = with(density) { 46.dp.toPx() }
    val laneH = with(density) { 84.dp.toPx() }
    var rowH by remember { mutableFloatStateOf(with(density) { 22.dp.toPx() }) }
    var ppt by remember(clip.id) { mutableFloatStateOf(0f) }
    var scrollX by remember(clip.id) { mutableFloatStateOf(0f) }
    var topPitch by remember(clip.id) { mutableFloatStateOf(((clip.notes.maxOfOrNull { it.pitch } ?: 72) + 6).toFloat().coerceIn(40f, 127f)) }
    var tool by remember { mutableStateOf(RollTool.DRAW) }
    var scaleLock by remember { mutableStateOf(false) }
    var chordMode by remember { mutableIntStateOf(0) }
    var lane by remember { mutableStateOf(Lane.VELOCITY) }
    var selected by remember(clip.id) { mutableStateOf(setOf<Int>()) }   // indices into clip.notes
    var lastLen by remember { mutableLongStateOf(PPQ / 2L) }
    var fnMenu by remember { mutableStateOf(false) }
    var rubber by remember { mutableStateOf<Pair<Offset, Offset>?>(null) }
    var penHint by remember { mutableStateOf(false) }
    val pen = remember { PenDraw() }   // S Pen Draw mode (PenDraw.kt)
    val grid = ui.gridTicks
    val clipRef = rememberUpdatedState(clip)
    var canvasH by remember { mutableFloatStateOf(1f) }
    val edgePx = with(density) { 16.dp.toPx() }
    val minRow = with(density) { 10.dp.toPx() }
    val maxRow = with(density) { 48.dp.toPx() }
    val playhead by rememberPlayhead(vm)

    fun audition(pitches: List<Int>, vel: Float) {
        pitches.forEach { vm.noteOn(it, vel) }
        scope.launch { delay(220); pitches.forEach { vm.noteOff(it) } }
    }
    fun commit(c: Clip) { vm.updateClip(track.id, clip.id) { c } }

    Column(Modifier.fillMaxSize()) {
        // ---- tool bar
        Row(Modifier.fillMaxWidth().background(C.bg).horizontalScroll(rememberScrollState()).padding(6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            StudioButton(glyph = Glyph.PEN, active = tool == RollTool.DRAW, description = stringResource(R.string.tool_draw)) { tool = RollTool.DRAW }
            StudioButton(glyph = Glyph.SELECT, active = tool == RollTool.SELECT, description = stringResource(R.string.tool_select)) { tool = RollTool.SELECT }
            StudioButton(glyph = Glyph.ERASER, active = tool == RollTool.ERASE, description = stringResource(R.string.tool_erase)) { tool = RollTool.ERASE }
            StudioButton(glyph = Glyph.PEN, label = stringResource(R.string.pen_draw_mode), active = pen.enabled) { pen.enabled = !pen.enabled }
            GridPicker(vm, grid)
            StudioButton(label = stringResource(R.string.scale_lock), active = scaleLock) { scaleLock = !scaleLock }
            StudioButton(label = listOf(stringResource(R.string.chord_off), stringResource(R.string.chord_triad), stringResource(R.string.chord_seventh))[chordMode], active = chordMode > 0) { chordMode = (chordMode + 1) % 3 }
            Box {
                StudioButton(glyph = Glyph.DOTS, label = stringResource(R.string.functions)) { fnMenu = true }
                RollFunctions(fnMenu, { fnMenu = false }, vm, track, clip, selected, grid) { selected = it }
            }
            Segmented(listOf(Lane.VELOCITY to stringResource(R.string.velocity), Lane.VOLUME to stringResource(R.string.auto_volume),
                Lane.PAN to stringResource(R.string.auto_pan), Lane.FILTER to stringResource(R.string.auto_filter)), lane, Modifier.width(320.dp)) { lane = it }
            if (lane != Lane.VELOCITY) StudioButton(label = stringResource(R.string.clear_automation)) { vm.setAutomation(track.id, laneParam(lane), emptyList()) }
        }
        ContinuePhraseSheet(vm)
        if (pen.enabled) Text(stringResource(if (pen.stylusSeen) R.string.pen_draw_hint else R.string.pen_draw_hint_finger), Modifier.padding(horizontal = 10.dp), color = C.brass, style = MaterialTheme.typography.bodySmall)
        if (penHint) Text(stringResource(R.string.pen_hint), Modifier.padding(horizontal = 10.dp), color = C.text2, style = MaterialTheme.typography.bodySmall)

        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
            val drag = remember { object {
                var mode = 0 // 1 create/extend, 2 move, 3 resize, 4 erase, 5 rubber, 6 pan2, 7 velocity, 8 automation
                var downX = 0f; var downY = 0f; var downTick = 0L; var downPitch = 0
                var orig: List<Note> = emptyList(); var targets: Set<Int> = emptySet(); var moved = false
                var lastSpanX = 0f; var lastSpanY = 0f; var lastCx = 0f; var lastCy = 0f
                var autoPts = ArrayList<AutoPoint>(); var lastTap = 0L; var tapNote = -1
            } }
            Canvas(
                Modifier.fillMaxSize().clipToBounds().testTag("pr.canvas").onSizeChanged { canvasH = it.height.toFloat() }.pointerInteropFilter { ev ->
                    val c = clipRef.value
                    if (ppt == 0f) return@pointerInteropFilter false
                    if (pen.onEvent(ev, PenGeom(keyW, canvasH - laneH, laneH, scrollX, ppt, topPitch, rowH), vmPenTarget(vm, p, track.id, c.id, lane, grid))) return@pointerInteropFilter true
                    val gridTop = 0f
                    val gridBottom = canvasH - laneH
                    fun tickAt(x: Float) = (scrollX + (x - keyW) / ppt).toLong()
                    fun pitchAt(y: Float) = floor(topPitch - (y - gridTop) / rowH).toInt().coerceIn(0, 127)
                    fun noteAt(x: Float, y: Float): Int {
                        val t = tickAt(x); val pch = pitchAt(y)
                        return c.notes.indexOfLast { it.pitch == pch && t >= it.start && t < it.end }
                    }
                    val stylus = ev.getToolType(0) == MotionEvent.TOOL_TYPE_STYLUS || ev.getToolType(0) == MotionEvent.TOOL_TYPE_ERASER
                    // S Pen side button (reported as stylus primary or, on some One UI versions, secondary) erases
                    val penErase = ev.getToolType(0) == MotionEvent.TOOL_TYPE_ERASER ||
                        (stylus && (ev.buttonState and (MotionEvent.BUTTON_STYLUS_PRIMARY or MotionEvent.BUTTON_SECONDARY)) != 0)
                    when (ev.actionMasked) {
                        MotionEvent.ACTION_DOWN -> {
                            if (stylus) penHint = false
                            val x = ev.x; val y = ev.y
                            drag.downX = x; drag.downY = y; drag.moved = false; drag.orig = c.notes
                            if (x < keyW && y < gridBottom) { audition(listOf(pitchAt(y)), 0.8f); drag.mode = 0; return@pointerInteropFilter true }
                            if (y >= gridBottom) {
                                drag.mode = if (lane == Lane.VELOCITY) 7 else 8
                                vm.beginGesture(); drag.autoPts = ArrayList()
                                return@pointerInteropFilter true
                            }
                            val t = tickAt(x); val pch = pitchAt(y)
                            drag.downTick = t; drag.downPitch = pch
                            val hit = noteAt(x, y)
                            vm.beginGesture()
                            when {
                                penErase || tool == RollTool.ERASE -> { drag.mode = 4; if (hit >= 0) commit(c.copy(notes = c.notes.filterIndexed { i, _ -> i != hit })) }
                                hit >= 0 -> {
                                    val n = c.notes[hit]
                                    val endX = keyW + (n.end - scrollX) * ppt
                                    drag.targets = if (hit in selected) selected else setOf(hit)
                                    if (hit !in selected) selected = setOf(hit)
                                    drag.mode = if (abs(x - endX) < edgePx && tool == RollTool.DRAW) 3 else 2
                                    drag.tapNote = hit
                                    audition(listOf(n.pitch), n.velocity)
                                }
                                tool == RollTool.SELECT -> { drag.mode = 5; rubber = Offset(x, y) to Offset(x, y) }
                                else -> {
                                    // create: snap start, pitch to scale if locked, chord if enabled; pen pressure = velocity
                                    val cc = unrollIfNeeded(c, t)
                                    val start = (Math.floorDiv(t, grid) * grid).coerceIn(0, cc.length - 1)
                                    var root = if (scaleLock) p.scale.snap(p.keyRoot, pch) else pch
                                    val vel = if (stylus) NoteOps.pressureToVelocity(ev.pressure) else 0.8f
                                    val pitches = when (chordMode) {
                                        1 -> NoteOps.diatonicChordAt(p.scale.snap(p.keyRoot, root).also { root = it }, p.keyRoot, p.scale, false)
                                        2 -> NoteOps.diatonicChordAt(p.scale.snap(p.keyRoot, root).also { root = it }, p.keyRoot, p.scale, true)
                                        else -> listOf(root)
                                    }.filter { it in 0..127 }
                                    val len = min(lastLen, cc.length - start).coerceAtLeast(1)
                                    val added = pitches.map { Note(it, start, len, vel) }
                                    val notes = cc.notes + added
                                    commit(cc.copy(notes = notes))
                                    drag.orig = notes
                                    drag.targets = (notes.size - added.size until notes.size).toSet()
                                    selected = drag.targets
                                    drag.downTick = start
                                    drag.mode = 1
                                    audition(pitches, vel)
                                }
                            }
                            true
                        }
                        MotionEvent.ACTION_POINTER_DOWN -> {
                            if (ev.pointerCount == 2) {
                                if (drag.mode in 1..5 || drag.mode in 7..8) { commit(c.copy(notes = drag.orig)); }
                                drag.mode = 6
                                drag.lastSpanX = abs(ev.getX(0) - ev.getX(1)).coerceAtLeast(30f); drag.lastSpanY = abs(ev.getY(0) - ev.getY(1)).coerceAtLeast(30f)
                                drag.lastCx = (ev.getX(0) + ev.getX(1)) / 2; drag.lastCy = (ev.getY(0) + ev.getY(1)) / 2
                                rubber = null
                            }
                            true
                        }
                        MotionEvent.ACTION_MOVE -> {
                            val x = ev.x; val y = ev.y
                            if (abs(x - drag.downX) > 8 || abs(y - drag.downY) > 8) drag.moved = true
                            when (drag.mode) {
                                1 -> { // extend the new note(s)
                                    val end = max(drag.downTick + grid, Math.floorDiv(tickAt(x) + grid - 1, grid) * grid).coerceAtMost(c.length)
                                    val len = end - drag.downTick
                                    commit(c.copy(notes = drag.orig.mapIndexed { i, n -> if (i in drag.targets) n.copy(length = len) else n }))
                                    lastLen = len
                                }
                                2 -> if (drag.moved) {
                                    val dt = NoteOps.snap(tickAt(x) - drag.downTick, grid)
                                    var dp = pitchAt(y) - drag.downPitch
                                    val moved = drag.orig.mapIndexed { i, n ->
                                        if (i !in drag.targets) n else {
                                            var np = (n.pitch + dp).coerceIn(0, 127)
                                            if (scaleLock) np = p.scale.snap(p.keyRoot, np)
                                            n.copy(start = (n.start + dt).coerceIn(0, c.length - 1), pitch = np)
                                        }
                                    }
                                    val cc = if (moved.any { it.start >= c.loopLength }) unrollIfNeeded(c.copy(notes = drag.orig), c.length) else null
                                    commit(cc?.copy(notes = moved) ?: c.copy(notes = moved))
                                }
                                3 -> {
                                    val n0 = drag.orig[drag.tapNote]
                                    val newEnd = max(n0.start + grid / 2, NoteOps.snap(tickAt(x), grid))
                                    val d = newEnd - n0.end
                                    commit(c.copy(notes = drag.orig.mapIndexed { i, n -> if (i in drag.targets) n.copy(length = max(grid / 4, n.length + d)) else n }))
                                    lastLen = max(grid / 4, n0.length + d)
                                }
                                4 -> { val h = noteAt(x, y); if (h >= 0) commit(c.copy(notes = c.notes.filterIndexed { i, _ -> i != h })) }
                                5 -> rubber = rubber?.first?.let { it to Offset(x, y) }
                                6 -> if (ev.pointerCount >= 2) {
                                    val sx = abs(ev.getX(0) - ev.getX(1)).coerceAtLeast(30f); val sy = abs(ev.getY(0) - ev.getY(1)).coerceAtLeast(30f)
                                    val cx = (ev.getX(0) + ev.getX(1)) / 2; val cy = (ev.getY(0) + ev.getY(1)) / 2
                                    val anchor = scrollX + (cx - keyW) / ppt
                                    ppt = (ppt * sx / drag.lastSpanX).coerceIn(0.01f, 3f)
                                    scrollX = (anchor - (cx - keyW) / ppt - (cx - drag.lastCx) / ppt).coerceIn(0f, c.length.toFloat())
                                    val ap = topPitch - cy / rowH
                                    rowH = (rowH * sy / drag.lastSpanY).coerceIn(minRow, maxRow)
                                    topPitch = (ap + cy / rowH + (cy - drag.lastCy) / rowH).coerceIn(12f, 127f)
                                    drag.lastSpanX = sx; drag.lastSpanY = sy; drag.lastCx = cx; drag.lastCy = cy
                                }
                                7 -> { // velocity: set notes under the finger (or the selection)
                                    val t = tickAt(x)
                                    val v = (1f - (y - gridBottom) / laneH).coerceIn(0.05f, 1f).let { if (stylus) max(it, 0.05f) else it }
                                    val idx = c.notes.indices.filter { i -> val n = c.notes[i]; t >= n.start - grid / 4 && t <= n.start + grid / 4 }
                                    val target = if (idx.isNotEmpty()) idx.toSet() else emptySet()
                                    if (target.isNotEmpty()) commit(c.copy(notes = c.notes.mapIndexed { i, n -> if (i in target) n.copy(velocity = v) else n }))
                                }
                                8 -> { // automation drawn in song time over this clip
                                    val param = laneParam(lane)
                                    val norm = (1f - (y - gridBottom) / laneH).coerceIn(0f, 1f)
                                    val songTick = c.start + tickAt(x).coerceIn(0, c.length)
                                    drag.autoPts.add(AutoPoint(songTick, laneValue(param, norm)))
                                    val lo = drag.autoPts.minOf { it.tick }; val hi = drag.autoPts.maxOf { it.tick }
                                    val existing = track.automation.firstOrNull { it.param == param.name }?.points ?: emptyList()
                                    val thinned = drag.autoPts.sortedBy { it.tick }.fold(ArrayList<AutoPoint>()) { acc, pt -> if (acc.isEmpty() || pt.tick - acc.last().tick >= PPQ / 16) acc.add(pt); acc }
                                    vm.setAutomation(track.id, param, existing.filter { it.tick < lo || it.tick > hi } + thinned)
                                }
                            }
                            true
                        }
                        MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                            when (drag.mode) {
                                2 -> if (!drag.moved) {
                                    val now = System.currentTimeMillis()
                                    if (now - drag.lastTap < 350 && drag.tapNote >= 0 && drag.tapNote < c.notes.size) {   // double tap deletes
                                        commit(c.copy(notes = c.notes.filterIndexed { i, _ -> i != drag.tapNote })); selected = emptySet()
                                    }
                                    drag.lastTap = now
                                }
                                5 -> rubber?.let { (a, b) ->
                                    val t0 = tickAt(min(a.x, b.x)); val t1 = tickAt(max(a.x, b.x))
                                    val p0 = pitchAt(max(a.y, b.y)); val p1 = pitchAt(min(a.y, b.y))
                                    selected = c.notes.indices.filter { val n = c.notes[it]; n.end > t0 && n.start < t1 && n.pitch in p0..p1 }.toSet()
                                    rubber = null
                                }
                                else -> {}
                            }
                            if (drag.mode != 0) vm.endGesture()
                            drag.mode = 0
                            true
                        }
                        else -> true
                    }
                }
            ) {
                if (ppt == 0f) { ppt = ((size.width - keyW) / clip.length.coerceAtLeast(PPQ.toLong()).toFloat()).coerceIn(0.01f, 3f) }
                drawRoll(p, track, clip, selected, keyW, laneH, rowH, ppt, scrollX, topPitch, grid, lane, rubber, playhead)
                pen.draw(this, PenGeom(keyW, size.height - laneH, laneH, scrollX, ppt, topPitch, rowH), p.tuning())
            }
        }
    }
    LaunchedEffect(Unit) { penHint = true; delay(6000); penHint = false }
}

fun laneParam(l: Lane) = when (l) { Lane.VOLUME -> TrackParam.VOLUME_DB; Lane.PAN -> TrackParam.PAN; else -> TrackParam.FLT_FX_CUTOFF }
fun laneValue(p: TrackParam, n: Float): Float = when (p) {
    TrackParam.VOLUME_DB -> -40f + 46f * n
    TrackParam.FLT_FX_CUTOFF -> (40.0 * Math.pow(18000.0 / 40.0, n.toDouble())).toFloat()
    else -> p.min + (p.max - p.min) * n
}
fun laneNorm(p: TrackParam, v: Float): Float = when (p) {
    TrackParam.VOLUME_DB -> ((v + 40f) / 46f).coerceIn(0f, 1f)
    TrackParam.FLT_FX_CUTOFF -> (Math.log(v / 40.0) / Math.log(18000.0 / 40.0)).toFloat().coerceIn(0f, 1f)
    else -> (v - p.min) / (p.max - p.min)
}

private fun DrawScope.drawRoll(
    p: Project, t: Track, c: Clip, selected: Set<Int>, keyW: Float, laneH: Float, rowH: Float, ppt: Float, scrollX: Float, topPitch: Float,
    grid: Long, lane: Lane, rubber: Pair<Offset, Offset>?, songPlayhead: Double,
) {
    val gridBottom = size.height - laneH
    val col = C.trackColor(t.color)
    val tuning = p.tuning()
    drawRect(C.bg, Offset.Zero, size)
    // rows
    var pitch = floor(topPitch).toInt()
    var y = (topPitch - floor(topPitch) - 1f) * rowH
    while (y < gridBottom && pitch >= 0) {
        val black = Math.floorMod(pitch, 12) in intArrayOf(1, 3, 6, 8, 10)
        val inScale = p.scale.contains(p.keyRoot, pitch)
        drawRect(if (black) C.surface else if (inScale) C.surface2 else C.surface, Offset(keyW, y), Size(size.width - keyW, rowH))
        if (inScale && p.scale != ScaleType.CHROMATIC) drawRect(C.brass.copy(alpha = 0.04f), Offset(keyW, y), Size(size.width - keyW, rowH))
        drawLine(C.grid, Offset(keyW, y + rowH), Offset(size.width, y + rowH), 1f)
        // keyboard
        drawRect(if (black) C.keyBlack else C.keyWhite, Offset(0f, y), Size(keyW - 2f, rowH - 1f))
        val cents = tuning[Math.floorMod(pitch, 12)]
        if (Math.floorMod(pitch, 12) == 0 || (cents != 0f && inScale)) drawContext.canvas.nativeCanvas.drawText(tunedNoteName(pitch, tuning), 4f, y + rowH - 5f,
            android.graphics.Paint().apply { textSize = 10.sp.toPx(); color = if (black) android.graphics.Color.rgb(232, 163, 61) else android.graphics.Color.rgb(30, 30, 30); isAntiAlias = true })
        // quarter-tone rows: a brass edge so maqam degrees off the equal-tempered grid stand out
        if (cents != 0f && inScale) drawRect(C.brass, Offset(keyW, y), Size(3f, rowH))
        pitch--; y += rowH
    }
    // vertical grid
    val endX = keyW + (c.length - scrollX) * ppt
    var g = (scrollX / grid).toLong() * grid
    while (g <= c.length) {
        val x = keyW + (g - scrollX) * ppt
        if (x > size.width) break
        val strong = g % p.barTicks == 0L
        val beat = g % p.beatTicks == 0L
        if (x >= keyW && (grid * ppt > 6 || beat)) drawLine(if (strong) C.gridStrong else if (beat) C.grid else C.grid.copy(alpha = 0.5f), Offset(x, 0f), Offset(x, gridBottom), if (strong) 2f else 1f)
        g += grid
    }
    if (endX < size.width) drawRect(C.shadow, Offset(endX, 0f), Size(size.width - endX, gridBottom))
    // loop period marker
    if (c.loopLength < c.length) {
        val lx = keyW + (c.loopLength - scrollX) * ppt
        drawLine(C.brass, Offset(lx, 0f), Offset(lx, gridBottom), 2f)
    }
    // notes (ghost repetitions dimmed)
    val period = c.loopLength.coerceAtLeast(1)
    var rep = 0L
    while (rep * period < c.length) {
        c.notes.forEachIndexed { i, n ->
            val s = rep * period + n.start
            if (s >= c.length) return@forEachIndexed
            val x0 = keyW + (s - scrollX) * ppt
            val x1 = keyW + (min(s + n.length, c.length) - scrollX) * ppt
            val ny = (topPitch - n.pitch - 1) * rowH
            if (x1 < keyW || x0 > size.width || ny > gridBottom || ny + rowH < 0) return@forEachIndexed
            val ghost = rep > 0
            val fill = if (i in selected && !ghost) C.text else col.copy(alpha = if (ghost) 0.35f else 0.4f + 0.6f * n.velocity)
            drawRoundRect(fill, Offset(max(x0, keyW), ny + 1f), Size(max(3f, x1 - max(x0, keyW) - 1f), rowH - 2f), CornerRadius(4f))
            if (!ghost) drawRoundRect(C.bg.copy(alpha = 0.5f), Offset(x1 - 6f, ny + 4f), Size(3f, rowH - 8f), CornerRadius(1f))
        }
        rep++
    }
    // playhead (position inside this clip)
    val local = songPlayhead - c.start
    if (local >= 0 && local < c.length) {
        val px = keyW + (local.toFloat() - scrollX) * ppt
        drawLine(C.brass, Offset(px, 0f), Offset(px, size.height), 2f)
    }
    rubber?.let { (a, b) -> drawRect(C.brass.copy(alpha = 0.15f), Offset(min(a.x, b.x), min(a.y, b.y)), Size(abs(a.x - b.x), abs(a.y - b.y))); drawRect(C.brass, Offset(min(a.x, b.x), min(a.y, b.y)), Size(abs(a.x - b.x), abs(a.y - b.y)), style = Stroke(2f)) }
    // bottom lane
    drawRect(C.surface, Offset(0f, gridBottom), Size(size.width, laneH))
    drawLine(C.outline, Offset(0f, gridBottom), Offset(size.width, gridBottom), 2f)
    drawContext.canvas.nativeCanvas.drawText(lane.name.lowercase(), 4f, gridBottom + 14.sp.toPx(),
        android.graphics.Paint().apply { textSize = 10.sp.toPx(); color = android.graphics.Color.rgb(179, 173, 163); isAntiAlias = true })
    if (lane == Lane.VELOCITY) {
        c.notes.forEachIndexed { i, n ->
            val x = keyW + (n.start - scrollX) * ppt
            if (x < keyW - 2 || x > size.width) return@forEachIndexed
            val h = n.velocity * (laneH - 8f)
            drawLine(if (i in selected) C.text else col, Offset(x + 2f, size.height - 2f), Offset(x + 2f, size.height - 2f - h), 5f)
            drawCircle(if (i in selected) C.text else col, 5f, Offset(x + 2f, size.height - 2f - h))
        }
    } else {
        val param = laneParam(lane)
        val pts = t.automation.firstOrNull { it.param == param.name }?.points?.sortedBy { it.tick } ?: emptyList()
        val baseY = gridBottom + laneH - laneNorm(param, t.param(param)) * laneH
        if (pts.isEmpty()) drawLine(C.copper.copy(alpha = 0.5f), Offset(keyW, baseY), Offset(size.width, baseY), 2f)
        var prev: Offset? = null
        for (pt in pts) {
            val x = keyW + (pt.tick - c.start - scrollX) * ppt
            val yy = gridBottom + laneH - laneNorm(param, pt.value) * laneH
            val o = Offset(x, yy)
            prev?.let { drawLine(C.copper, it, o, 3f) }
            drawCircle(C.copper, 4f, o)
            prev = o
        }
    }
}

@Composable
fun GridPicker(vm: StudioViewModel, grid: Long) {
    var open by remember { mutableStateOf(false) }
    val labels = mapOf(PPQ * 4L to "1/1", PPQ * 2L to "1/2", PPQ.toLong() to "1/4", PPQ / 2L to "1/8", PPQ / 4L to "1/16", PPQ / 8L to "1/32", PPQ / 3L to "1/8T", PPQ / 6L to "1/16T")
    Box {
        StudioButton(label = stringResource(R.string.grid) + " " + (labels[grid] ?: "")) { open = true }
        DropdownMenu(open, { open = false }, containerColor = C.surface2) {
            NoteOps.GRID_CHOICES.forEach { g -> DropdownMenuItem({ Text(labels[g] ?: "$g") }, { vm.setGrid(g); open = false }, Modifier.heightIn(min = 48.dp)) }
        }
    }
}

@Composable
private fun RollFunctions(open: Boolean, onDismiss: () -> Unit, vm: StudioViewModel, track: Track, clip: Clip, selected: Set<Int>, grid: Long, onSelect: (Set<Int>) -> Unit) {
    val project by vm.project.collectAsState()
    val p = project ?: return
    fun apply(f: (List<Note>) -> List<Note>) {
        val idx = if (selected.isEmpty()) clip.notes.indices.toSet() else selected
        val target = clip.notes.filterIndexed { i, _ -> i in idx }
        val rest = clip.notes.filterIndexed { i, _ -> i !in idx }
        vm.setClipNotes(track.id, clip.id, rest + f(target).map { it.copy(start = it.start.coerceIn(0, clip.length - 1)) })
        onSelect(emptySet())
        onDismiss()
    }
    DropdownMenu(open, onDismiss, containerColor = C.surface2) {
        @Composable fun item(label: String, action: () -> Unit) = DropdownMenuItem({ Text(label) }, action, Modifier.heightIn(min = 48.dp))
        item(stringResource(R.string.quantize)) { apply { NoteOps.quantize(it, grid) } }
        item(stringResource(R.string.quantize) + " 50%") { apply { NoteOps.quantize(it, grid, 0.5f) } }
        item(stringResource(R.string.swing) + " 50%") { apply { NoteOps.swing(it, grid, 0.5f) } }
        item(stringResource(R.string.humanize)) { apply { NoteOps.humanize(it, PPQ / 48L, 0.12f, System.nanoTime()) } }
        item(stringResource(R.string.to_scale)) { apply { NoteOps.toScale(it, p.keyRoot, p.scale) } }
        item(stringResource(R.string.transpose_up)) { apply { NoteOps.transpose(it, 12) } }
        item(stringResource(R.string.transpose_down)) { apply { NoteOps.transpose(it, -12) } }
        item(stringResource(R.string.legato)) { apply { NoteOps.legato(it) } }
        listOf(NoteOps.ArpMode.UP to R.string.arp_up, NoteOps.ArpMode.DOWN to R.string.arp_down, NoteOps.ArpMode.UP_DOWN to R.string.arp_updown,
            NoteOps.ArpMode.RANDOM to R.string.arp_random, NoteOps.ArpMode.CHORD_REPEAT to R.string.arp_repeat).forEach { (m, l) ->
            item(stringResource(R.string.arpeggio) + " · " + stringResource(l)) { apply { NoteOps.arpeggiate(it, grid, m, 1) } }
        }
        item(stringResource(R.string.cont_menu)) { ContinuePhrase.open(track.id, clip.id, selected); onDismiss() }   // round 6: ContinuePhrase.kt
        item(stringResource(R.string.select_all)) { onSelect(clip.notes.indices.toSet()); onDismiss() }
        item(stringResource(R.string.delete_selected)) { vm.setClipNotes(track.id, clip.id, clip.notes.filterIndexed { i, _ -> i !in selected }); onSelect(emptySet()); onDismiss() }
    }
}
