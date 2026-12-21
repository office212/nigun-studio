package studio.nigun.ui.screens

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import studio.nigun.R
import studio.nigun.StudioViewModel
import studio.nigun.audio.TrackParam
import studio.nigun.edit.Automation
import studio.nigun.model.AutoPoint
import studio.nigun.model.Project
import studio.nigun.model.Track
import studio.nigun.ui.components.*
import studio.nigun.ui.theme.C

internal fun autoParamLabel(p: TrackParam): Int = when (p) {
    TrackParam.VOLUME_DB -> R.string.auto_volume
    TrackParam.PAN -> R.string.auto_pan
    TrackParam.SEND_A -> R.string.mx_send_reverb
    TrackParam.SEND_B -> R.string.mx_send_delay
    else -> R.string.auto_filter
}

/** The lane's curve inside [top, top + h], in song ticks mapped by [scrollTick] / [ppt]. */
internal fun DrawScope.drawAutomationCurve(t: Track, param: TrackParam, scrollTick: Float, ppt: Float, top: Float, h: Float, strong: Boolean) {
    val pts = t.automation.firstOrNull { it.param == param.name }?.points?.sortedBy { it.tick } ?: emptyList()
    val col = if (strong) C.copper else C.copper.copy(alpha = 0.75f)
    fun y(v: Float) = top + h - laneNorm(param, v) * h
    if (pts.isEmpty()) {
        val yy = y(t.param(param))
        drawLine(col.copy(alpha = 0.35f), Offset(0f, yy), Offset(size.width, yy), 2f)
        return
    }
    var prev = Offset(0f, y(pts.first().value))
    for (pt in pts) {
        val o = Offset((pt.tick - scrollTick) * ppt, y(pt.value))
        drawLine(col, prev, o, if (strong) 3f else 2f)
        if (strong && o.x in -8f..size.width + 8f) drawCircle(col, 5f, o)
        prev = o
    }
    drawLine(col, prev, Offset(size.width, prev.y), if (strong) 3f else 2f)
}

/**
 * The automation lane of the selected track under the arrange timeline, on the same time axis: pick what
 * to automate, draw with a finger (a stroke replaces its time range), tap to add a point, long-press a point
 * to remove it, clear the lane, or turn on "write" and move the mixer's knobs while the song plays.
 */
@Composable
fun AutomationLanePanel(vm: StudioViewModel, p: Project, track: Track, param: TrackParam, onParam: (TrackParam) -> Unit,
                        scrollTick: Float, pxPerTick: Float, playhead: Float) {
    val write by vm.autoWrite.collectAsState()
    val trackRef = rememberUpdatedState(track)
    val view = rememberUpdatedState(scrollTick to pxPerTick)
    Row(Modifier.fillMaxWidth().height(132.dp).background(C.surface)) {
        Column(Modifier.width(166.dp).fillMaxHeight().padding(4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            var open by remember { mutableStateOf(false) }
            Box {
                StudioButton(Modifier.fillMaxWidth().testTag("auto.param"), label = stringResource(autoParamLabel(param)), glyph = Glyph.CHEVRON_DOWN) { open = true }
                DropdownMenu(open, { open = false }, containerColor = C.surface2) {
                    Automation.PARAMS.forEach { ap ->
                        DropdownMenuItem({ Text(stringResource(autoParamLabel(ap))) }, { onParam(ap); open = false }, Modifier.heightIn(min = 48.dp).testTag("auto.param.${ap.name}"))
                    }
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                StudioButton(Modifier.weight(1f).testTag("auto.write"), label = stringResource(R.string.auto_write), active = write, activeColor = C.record,
                    description = stringResource(R.string.auto_write_desc)) { vm.setAutoWrite(!write) }
                StudioButton(Modifier.testTag("auto.clear"), glyph = Glyph.TRASH, description = stringResource(R.string.clear_automation)) { vm.setAutomation(track.id, param, emptyList()) }
            }
            Text(track.name, color = C.text2, style = MaterialTheme.typography.labelSmall, maxLines = 1)
        }
        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
            Canvas(
                Modifier.weight(1f).fillMaxHeight().clipToBounds().testTag("auto.lane")
                    .semantics { contentDescription = "automation lane" }
                    .pointerInput(param) {
                        detectTapGestures(
                            onTap = { o ->
                                val (st, ppt) = view.value
                                val tick = (st + o.x / ppt).toLong().coerceAtLeast(0)
                                val norm = (1f - o.y / size.height).coerceIn(0f, 1f)
                                val t = trackRef.value
                                val lane = t.automation.firstOrNull { it.param == param.name }?.points ?: emptyList()
                                vm.setAutomation(t.id, param, (lane.filter { it.tick != tick } + AutoPoint(tick, laneValue(param, norm))).sortedBy { it.tick })
                            },
                            onLongPress = { o ->
                                val (st, ppt) = view.value
                                val tick = (st + o.x / ppt).toLong()
                                val t = trackRef.value
                                val lane = t.automation.firstOrNull { it.param == param.name }?.points ?: emptyList()
                                vm.setAutomation(t.id, param, Automation.removeNear(lane, tick, (28.dp.toPx() / ppt).toLong()))
                            },
                        )
                    }
                    .pointerInput(param) {
                        var original: List<AutoPoint> = emptyList()
                        val stroke = ArrayList<AutoPoint>()
                        fun add(o: Offset) {
                            val (st, ppt) = view.value
                            stroke += AutoPoint((st + o.x / ppt).toLong().coerceAtLeast(0), laneValue(param, (1f - o.y / size.height).coerceIn(0f, 1f)))
                            vm.setAutomation(trackRef.value.id, param, Automation.stroke(original, stroke))
                        }
                        detectDragGestures(
                            onDragStart = { o ->
                                original = trackRef.value.automation.firstOrNull { it.param == param.name }?.points ?: emptyList()
                                stroke.clear(); vm.beginGesture(); add(o)
                            },
                            onDragEnd = { vm.endGesture() }, onDragCancel = { vm.endGesture() },
                        ) { ch, _ -> ch.consume(); add(ch.position) }
                    }
            ) {
                drawRect(C.well, Offset.Zero, size)
                // bars
                var bar = (scrollTick / p.barTicks).toLong()
                while ((bar * p.barTicks - scrollTick) * pxPerTick <= size.width) {
                    val x = (bar * p.barTicks - scrollTick) * pxPerTick
                    drawLine(C.grid, Offset(x, 0f), Offset(x, size.height), 1f)
                    bar++
                }
                // 0 dB / centre line for orientation
                val ref = when (param) { TrackParam.VOLUME_DB -> 0f; TrackParam.PAN -> 0f; else -> Float.NaN }
                if (!ref.isNaN()) { val y = size.height - laneNorm(param, ref) * size.height; drawLine(C.gridStrong, Offset(0f, y), Offset(size.width, y), 1f) }
                drawAutomationCurve(track, param, scrollTick, pxPerTick, 0f, size.height, strong = true)
                val px = (playhead - scrollTick) * pxPerTick
                if (px in 0f..size.width) drawRect(if (write) C.record else C.text, Offset(px - 1f, 0f), Size(2f, size.height))
            }
        }
    }
}

