package studio.nigun.ui.screens

import android.view.MotionEvent
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.unit.sp
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.roundToInt
import kotlin.math.roundToLong
import studio.nigun.StudioViewModel
import studio.nigun.audio.TrackParam
import studio.nigun.edit.NoteOps
import studio.nigun.model.AutoPoint
import studio.nigun.model.Descent
import studio.nigun.model.Note
import studio.nigun.model.PPQ
import studio.nigun.model.Project
import studio.nigun.model.ScaleType
import studio.nigun.model.tunedNoteName
import studio.nigun.ui.theme.C

/*
 * Drawing with the S Pen in the piano roll ("Draw" / "ציור" mode, round 6).
 *
 *  - In the note grid, a pen stroke is a melody: the line's height is sampled along time, each sample is snapped
 *    to the project's scale or maqam (its quarter-tone degrees included: the engine tunes the pitch class, so the
 *    E row of Rast plays E half-flat), and each run of one degree becomes a note. Rising lines use the maqam's
 *    ascending form and falling lines its descending form when the maqam has both (Bayati's descent, Rast's B♭).
 *    How long the pen stays on a degree along the time axis is the note's length; stopping the pen for a moment
 *    and moving on re-strikes the same degree. Pen pressure is the velocity.
 *  - In an automation lane (volume, pan, filter), a stroke writes a smoothed, simplified curve over the span it
 *    covers; the points outside the span stay.
 *  - A hovering pen shows the note under it (the row and its name, with the quarter-tone sign).
 *
 * Fingers keep working as before (two fingers scroll and zoom): only the pen draws, except on a phone that has
 * never reported a pen, where one finger draws too so the mode is usable there.
 *
 * The maths ([PenMelody], [PenAutomation]) is plain Kotlin and tested on its own (PenDrawTest); [PenDraw] turns
 * MotionEvents into samples and is tested with synthetic stylus events.
 */

/** One sample of a melody stroke: time in clip ticks, continuous pitch (row centres are whole numbers), pen pressure, event time. */
data class PenSample(val tick: Double, val pitch: Float, val pressure: Float, val tMs: Long)

object PenMelody {
    /** A pause of the pen this long (moving less than [DWELL_TICKS_PER_GRID] of a grid step) ends the note; moving on strikes again. */
    const val DWELL_MS = 160L
    const val DWELL_TICKS_PER_GRID = 0.125
    /** The pen must come this much (in rows) closer to another degree than to the current one before the note changes. */
    const val HYSTERESIS = 0.3f

    /**
     * The notes a stroke draws. [samples] in drawing order; going back in time is ignored (a melody runs forward).
     * Notes start and end on [grid], never overlap, and lie inside [0, clipLength).
     */
    fun notes(
        samples: List<PenSample>, scale: ScaleType, keyRoot: Int, descent: Descent, grid: Long, clipLength: Long,
        stylus: Boolean = true,
    ): List<Note> {
        if (samples.isEmpty() || grid <= 0 || clipLength <= 0) return emptyList()
        // forward-only, inside the clip
        val fw = ArrayList<PenSample>()
        for (s in samples) {
            val t = s.tick.coerceIn(0.0, clipLength - 1.0)
            if (fw.isEmpty() || t > fw.last().tick) fw += s.copy(tick = t)
            else if (fw.size == 1 && t == fw.last().tick) fw[0] = s.copy(tick = t)   // a tap: keep the latest height
        }
        class Seg(val pitch: Int, val start: Double, var end: Double, val pressures: ArrayList<Float>, val restrike: Boolean)
        val segs = ArrayList<Seg>()
        var cur: Seg? = null
        // the maqam form follows the direction the line last travelled (sticky through flat stretches)
        var dir = Descent.AUTO
        var lastTurn = fw.first().pitch
        var anchorTick = fw.first().tick
        var anchorMs = fw.first().tMs
        var paused = false
        var prevMs = fw.first().tMs
        var prevTick = fw.first().tick
        for (s in fw) {
            if (descent == Descent.AUTO && scale.descIntervals != null) {
                if (s.pitch - lastTurn > 0.4f) { dir = Descent.ASCENDING; lastTurn = s.pitch }
                else if (lastTurn - s.pitch > 0.4f) { dir = Descent.DESCENDING; lastTurn = s.pitch }
                else if (dir == Descent.ASCENDING && s.pitch > lastTurn || dir == Descent.DESCENDING && s.pitch < lastTurn) lastTurn = s.pitch
            }
            val form = if (descent != Descent.AUTO) descent else dir
            val near = scale.snap(keyRoot, s.pitch.roundToInt().coerceIn(0, 127), form)
            // a pause: the pen stays (nearly) still in time for a moment, or reports nothing for that long; moving on
            // strikes again from the point where it paused
            var restrikeAt = -1.0
            if (s.tMs - prevMs >= DWELL_MS) { paused = true; anchorTick = prevTick }
            else if (s.tick - anchorTick < grid * DWELL_TICKS_PER_GRID && s.tMs - anchorMs >= DWELL_MS) paused = true
            if (s.tick - anchorTick >= grid * DWELL_TICKS_PER_GRID) {
                if (paused) { restrikeAt = anchorTick; paused = false }
                anchorTick = s.tick; anchorMs = s.tMs
            }
            prevMs = s.tMs; prevTick = s.tick
            val c = cur
            val keep = c != null && (near == c.pitch || abs(s.pitch - c.pitch) <= 0.5f + HYSTERESIS)
            when {
                c == null -> cur = Seg(near, s.tick, s.tick, arrayListOf(s.pressure), false).also { segs += it }
                restrikeAt >= 0 && restrikeAt > c.start -> {
                    c.end = restrikeAt
                    cur = Seg(if (keep) c.pitch else near, restrikeAt, s.tick, arrayListOf(s.pressure), true).also { segs += it }
                }
                keep -> { c.end = s.tick; c.pressures += s.pressure }
                else -> { c.end = s.tick; cur = Seg(near, s.tick, s.tick, arrayListOf(s.pressure), false).also { segs += it } }
            }
        }
        // glitches: a run shorter than half a grid step gives its time to the one before; then neighbours on the same
        // degree that no pause separated are one held note (a wobble across a row line)
        val merged = ArrayList<Seg>()
        for (sg in segs) {
            val prev = merged.lastOrNull()
            when {
                prev != null && sg.end - sg.start < grid / 2.0 && !sg.restrike -> prev.end = sg.end
                prev != null && prev.pitch == sg.pitch && !sg.restrike -> { prev.end = sg.end; prev.pressures += sg.pressures }
                else -> merged += sg
            }
        }
        val out = ArrayList<Note>()
        var lastEnd = 0L
        for (sg in merged) {
            var start = (sg.start / grid).roundToLong() * grid
            var end = (sg.end / grid).roundToLong() * grid
            if (out.isNotEmpty()) start = maxOf(start, lastEnd)
            if (end <= start) end = start + grid
            end = minOf(end, clipLength)
            if (start >= clipLength || end <= start) continue
            val p = sg.pressures.average().toFloat()
            out += Note(sg.pitch, start, end - start, if (stylus) NoteOps.pressureToVelocity(p) else 0.8f)
            lastEnd = end
        }
        return out
    }
}

object PenAutomation {
    /** Resampling step of the curve before simplification. */
    val STEP: Long = PPQ / 16L
    /** Points within this much (0..1 of the lane height) of a straight line are dropped. */
    const val TOLERANCE = 0.012f

    /**
     * A drawn curve: [samples] are (clip tick, 0..1 height) in drawing order. Returns song-time points for [param]
     * (offset by [clipStart]), smoothed with a 5-point moving average on a [STEP] grid and simplified, so a shaky
     * hand gives a clean ramp and a few points instead of hundreds.
     */
    fun curve(samples: List<Pair<Double, Float>>, param: TrackParam, clipStart: Long, clipLength: Long): List<AutoPoint> {
        if (samples.isEmpty()) return emptyList()
        // one value per tick (the latest drawn wins: drawing back over a spot corrects it)
        val byTick = sortedMapOf<Long, Float>()
        for ((t, v) in samples) byTick[t.roundToLong().coerceIn(0, clipLength)] = v.coerceIn(0f, 1f)
        val ticks = byTick.keys.toLongArray(); val vals = byTick.values.toFloatArray()
        if (ticks.size == 1) return listOf(AutoPoint(clipStart + ticks[0], laneValue(param, vals[0])))
        fun at(t: Long): Float {
            var i = ticks.binarySearch(t)
            if (i >= 0) return vals[i]
            i = -i - 1
            if (i <= 0) return vals[0]
            if (i >= ticks.size) return vals.last()
            val f = (t - ticks[i - 1]).toFloat() / (ticks[i] - ticks[i - 1])
            return vals[i - 1] + (vals[i] - vals[i - 1]) * f
        }
        val lo = ticks.first(); val hi = ticks.last()
        val grid = ArrayList<Long>()
        var t = lo
        while (t < hi) { grid += t; t += STEP }
        grid += hi
        val raw = FloatArray(grid.size) { at(grid[it]) }
        val sm = FloatArray(raw.size) { i ->
            val a = maxOf(0, i - 2); val b = minOf(raw.size - 1, i + 2)
            var s = 0f; for (k in a..b) s += raw[k]; s / (b - a + 1)
        }
        // keep the drawn end values exactly: a ramp drawn to the top ends at the top
        sm[0] = raw[0]; sm[sm.size - 1] = raw[raw.size - 1]
        val keep = BooleanArray(sm.size).also { it[0] = true; it[it.size - 1] = true }
        simplify(grid, sm, 0, sm.size - 1, keep)
        return grid.indices.filter { keep[it] }.map { AutoPoint(clipStart + grid[it], laneValue(param, sm[it])) }
    }

    /** Ramer-Douglas-Peucker on (tick, value) with the tick axis scaled so one beat counts like the full height. */
    private fun simplify(x: List<Long>, y: FloatArray, a: Int, b: Int, keep: BooleanArray) {
        if (b <= a + 1) return
        val x0 = x[a].toDouble() / PPQ; val x1 = x[b].toDouble() / PPQ
        var worst = -1; var dist = 0.0
        for (i in a + 1 until b) {
            val xi = x[i].toDouble() / PPQ
            val f = if (x1 == x0) 0.0 else (xi - x0) / (x1 - x0)
            val d = abs(y[i] - (y[a] + (y[b] - y[a]) * f))
            if (d > dist) { dist = d; worst = i }
        }
        if (worst >= 0 && dist > TOLERANCE) {
            keep[worst] = true
            simplify(x, y, a, worst, keep); simplify(x, y, worst, b, keep)
        }
    }
}

/** Where the roll is scrolled and zoomed, for turning screen positions into ticks and rows. */
data class PenGeom(
    val keyW: Float, val gridBottom: Float, val laneH: Float,
    val scrollX: Float, val ppt: Float, val topPitch: Float, val rowH: Float,
) {
    fun tickAt(x: Float): Double = scrollX + (x - keyW) / ppt.toDouble()
    /** Continuous pitch: the centre of a row is its whole MIDI number (floor(topPitch - y/rowH) is the row). */
    fun pitchAt(y: Float): Float = topPitch - y / rowH - 0.5f
    fun xOf(tick: Double): Float = keyW + ((tick - scrollX) * ppt).toFloat()
    fun yOf(pitch: Int): Float = (topPitch - pitch - 1) * rowH
    /** 0..1 height in the automation lane. */
    fun laneNormAt(y: Float): Float = (1f - (y - gridBottom) / laneH).coerceIn(0f, 1f)
}

/** What a pen stroke changes; on the phone this is the ViewModel ([vmPenTarget]), in tests a recorder. */
interface PenTarget {
    val project: Project
    val clipStart: Long
    val clipLength: Long
    val grid: Long
    /** The automation lane shown under the grid, or null when it shows velocity. */
    val laneParam: TrackParam?
    fun begin()
    fun end()
    fun addNotes(notes: List<Note>)
    /** Replaces the lane's points inside the drawn span by [points], keeping the rest. */
    fun writeAutomation(param: TrackParam, points: List<AutoPoint>)
    fun noteOn(pitch: Int, velocity: Float)
    fun noteOff(pitch: Int)
}

fun vmPenTarget(vm: StudioViewModel, p: Project, trackId: String, clipId: String, lane: Lane, grid: Long): PenTarget {
    val track = p.track(trackId)
    val clip = track?.clips?.firstOrNull { it.id == clipId }
    return object : PenTarget {
        override val project = p
        override val clipStart = clip?.start ?: 0L
        override val clipLength = clip?.length ?: 0L
        override val grid = grid
        override val laneParam = if (lane == Lane.VELOCITY) null else laneParam(lane)
        override fun begin() = vm.beginGesture()
        override fun end() = vm.endGesture()
        override fun addNotes(notes: List<Note>) = vm.updateClip(trackId, clipId) { c ->
            val last = notes.maxOfOrNull { it.start } ?: 0L
            val cc = unrollIfNeeded(c, last)
            cc.copy(notes = cc.notes + notes)
        }
        override fun writeAutomation(param: TrackParam, points: List<AutoPoint>) {
            if (points.isEmpty()) return
            val lo = points.minOf { it.tick }; val hi = points.maxOf { it.tick }
            val existing = vm.project.value?.track(trackId)?.automation?.firstOrNull { it.param == param.name }?.points ?: emptyList()
            vm.setAutomation(trackId, param, existing.filter { it.tick < lo || it.tick > hi } + points)
        }
        override fun noteOn(pitch: Int, velocity: Float) = vm.noteOn(pitch, velocity)
        override fun noteOff(pitch: Int) = vm.noteOff(pitch)
    }
}

/**
 * The Draw mode's state and event handling. [onEvent] is called first for every touch of the roll; it returns true
 * when the pen draws (the roll's own handling is skipped) and false otherwise (fingers, eraser, side button).
 */
class PenDraw {
    var enabled by mutableStateOf(false)
    /** A pen has touched or hovered this roll: from then on fingers never draw. */
    var stylusSeen by mutableStateOf(false)
    /** Bumped on every change, so the canvas redraws while drawing. */
    var version by mutableIntStateOf(0)
        private set
    /** Note under a hovering pen (null when not hovering). */
    var hoverPitch: Int? = null; private set
    var hoverTick: Double = 0.0; private set

    private enum class Kind { NONE, MELODY, AUTOMATION, PASS }
    private var kind = Kind.NONE
    private var stylusStroke = true
    private val samples = ArrayList<PenSample>()
    private val autoSamples = ArrayList<Pair<Double, Float>>()
    /** Screen path of the stroke, for drawing it. */
    val path = ArrayList<Offset>()
    /** The notes the stroke so far would make (drawn as outlines while drawing). */
    var preview: List<Note> = emptyList(); private set
    private var sounding = -1

    private fun isPen(ev: MotionEvent) = ev.getToolType(0) == MotionEvent.TOOL_TYPE_STYLUS
    private fun sideButton(ev: MotionEvent) = (ev.buttonState and (MotionEvent.BUTTON_STYLUS_PRIMARY or MotionEvent.BUTTON_SECONDARY)) != 0

    fun onEvent(ev: MotionEvent, g: PenGeom, target: PenTarget): Boolean {
        val pen = isPen(ev)
        if (pen || ev.getToolType(0) == MotionEvent.TOOL_TYPE_ERASER) stylusSeen = true
        when (ev.actionMasked) {
            MotionEvent.ACTION_HOVER_ENTER, MotionEvent.ACTION_HOVER_MOVE -> {
                if (!enabled || !pen || ev.x < g.keyW || ev.y >= g.gridBottom) { clearHover(); return false }
                val p = target.project
                hoverPitch = p.scale.snap(p.keyRoot, g.pitchAt(ev.y).roundToInt().coerceIn(0, 127), p.descent)
                hoverTick = g.tickAt(ev.x)
                version++
                return true
            }
            MotionEvent.ACTION_HOVER_EXIT -> { clearHover(); return false }
        }
        if (kind == Kind.PASS) {
            if (ev.actionMasked == MotionEvent.ACTION_UP || ev.actionMasked == MotionEvent.ACTION_CANCEL) kind = Kind.NONE
            return false
        }
        when (ev.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                clearHover()
                val draws = enabled && !sideButton(ev) && ev.getToolType(0) != MotionEvent.TOOL_TYPE_ERASER && (pen || !stylusSeen)
                if (!draws || ev.x < g.keyW) { kind = Kind.NONE; return false }
                stylusStroke = pen
                samples.clear(); autoSamples.clear(); path.clear(); preview = emptyList()
                if (ev.y < g.gridBottom) {
                    kind = Kind.MELODY
                } else {
                    if (target.laneParam == null) { kind = Kind.NONE; return false }   // velocity lane: the roll's own handling
                    kind = Kind.AUTOMATION
                }
                target.begin()
                addSamples(ev, g, target)
                return true
            }
            MotionEvent.ACTION_POINTER_DOWN -> {
                if (kind == Kind.NONE) return false
                // a second finger: this is a scroll or zoom, not a drawing; drop the stroke and let the roll handle it
                stopSound(target)
                target.end()
                kind = Kind.PASS
                samples.clear(); autoSamples.clear(); path.clear(); preview = emptyList(); version++
                return false
            }
            MotionEvent.ACTION_MOVE -> {
                if (kind == Kind.NONE) return false
                addSamples(ev, g, target)
                return true
            }
            MotionEvent.ACTION_UP -> {
                if (kind == Kind.NONE) return false
                addSamples(ev, g, target)
                stopSound(target)
                when (kind) {
                    Kind.MELODY -> { val n = melody(target); if (n.isNotEmpty()) target.addNotes(n) }
                    Kind.AUTOMATION -> target.laneParam?.let { prm ->
                        target.writeAutomation(prm, PenAutomation.curve(autoSamples, prm, target.clipStart, target.clipLength))
                    }
                    else -> {}
                }
                target.end()
                kind = Kind.NONE
                samples.clear(); autoSamples.clear(); path.clear(); preview = emptyList(); version++
                return true
            }
            MotionEvent.ACTION_CANCEL -> {
                if (kind == Kind.NONE) return false
                stopSound(target); target.end()
                kind = Kind.NONE
                samples.clear(); autoSamples.clear(); path.clear(); preview = emptyList(); version++
                return true
            }
        }
        return kind != Kind.NONE
    }

    private fun clearHover() { if (hoverPitch != null) { hoverPitch = null; version++ } }

    private fun melody(t: PenTarget): List<Note> =
        PenMelody.notes(samples, t.project.scale, t.project.keyRoot, t.project.descent, t.grid, t.clipLength, stylusStroke)

    private fun addSamples(ev: MotionEvent, g: PenGeom, t: PenTarget) {
        fun add(x: Float, y: Float, pr: Float, time: Long) {
            path += Offset(x, y)
            if (kind == Kind.MELODY) samples += PenSample(g.tickAt(x), g.pitchAt(y), pr, time)
            else autoSamples += g.tickAt(x) to g.laneNormAt(y)
        }
        // the pen reports at up to 240 Hz; the batched points between frames keep fast strokes exact
        for (h in 0 until ev.historySize) add(ev.getHistoricalX(h), ev.getHistoricalY(h), ev.getHistoricalPressure(h), ev.getHistoricalEventTime(h))
        add(ev.x, ev.y, ev.pressure, ev.eventTime)
        if (kind == Kind.MELODY) {
            preview = melody(t)
            // hear the degree under the pen as it changes, like running a finger along the keys
            val now = preview.lastOrNull()?.pitch ?: -1
            if (now != sounding) {
                if (sounding >= 0) t.noteOff(sounding)
                if (now >= 0) t.noteOn(now, preview.last().velocity)
                sounding = now
            }
        }
        version++
    }

    private fun stopSound(t: PenTarget) { if (sounding >= 0) { t.noteOff(sounding); sounding = -1 } }

    /** Draws the stroke, its notes and the hover marker over the roll. */
    fun draw(scope: DrawScope, g: PenGeom, tuning: FloatArray?) = with(scope) {
        @Suppress("UNUSED_VARIABLE") val v = version   // read so the canvas observes changes
        if (!enabled) return@with
        for (n in preview) {
            val x0 = g.xOf(n.start.toDouble()); val x1 = g.xOf((n.start + n.length).toDouble())
            val y = g.yOf(n.pitch)
            drawRoundRect(C.brass.copy(alpha = 0.25f + 0.5f * n.velocity), Offset(x0, y + 1f), Size(maxOf(3f, x1 - x0 - 1f), g.rowH - 2f), CornerRadius(4f))
            drawRoundRect(C.brass, Offset(x0, y + 1f), Size(maxOf(3f, x1 - x0 - 1f), g.rowH - 2f), CornerRadius(4f), style = Stroke(2f))
        }
        if (path.size > 1) {
            val pth = Path().apply { moveTo(path[0].x, path[0].y); for (i in 1 until path.size) lineTo(path[i].x, path[i].y) }
            drawPath(pth, C.copper, style = Stroke(3f, cap = StrokeCap.Round))
        }
        hoverPitch?.let { hp ->
            val y = g.yOf(hp)
            drawRect(C.brass.copy(alpha = 0.18f), Offset(g.keyW, y), Size(size.width - g.keyW, g.rowH))
            val x = g.xOf(floor(hoverTick))
            drawLine(C.brass, Offset(x, y), Offset(x, y + g.rowH), 3f)
            drawContext.canvas.nativeCanvas.drawText(tunedNoteName(hp, tuning), x + 8f, y - 4f,
                android.graphics.Paint().apply { textSize = 13.sp.toPx(); color = android.graphics.Color.rgb(232, 163, 61); isAntiAlias = true; isFakeBoldText = true })
        }
    }
}
