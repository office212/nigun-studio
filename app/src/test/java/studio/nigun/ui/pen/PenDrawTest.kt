package studio.nigun.ui.pen

import android.view.MotionEvent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import studio.nigun.audio.TrackParam
import studio.nigun.edit.NoteOps
import studio.nigun.model.AutoPoint
import studio.nigun.model.Descent
import studio.nigun.model.Note
import studio.nigun.model.PPQ
import studio.nigun.model.Project
import studio.nigun.model.ScaleType
import studio.nigun.ui.screens.PenAutomation
import studio.nigun.ui.screens.PenDraw
import studio.nigun.ui.screens.PenGeom
import studio.nigun.ui.screens.PenMelody
import studio.nigun.ui.screens.PenSample
import studio.nigun.ui.screens.PenTarget
import studio.nigun.ui.screens.laneNorm

/**
 * S Pen drawing in the piano roll: a drawn contour becomes notes in the project's maqam (quarter-tone degrees
 * included, the ascending or descending form by the line's direction), pressure becomes velocity, a pause
 * re-strikes; in an automation lane a shaky stroke becomes a few smooth points. The last tests drive [PenDraw]
 * with synthetic stylus MotionEvents, as the S Pen delivers them.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class PenDrawTest {
    private val grid = PPQ / 4L
    private val clipLen = PPQ * 16L
    private val rast = ScaleType.MAQAM_RAST

    /** A stroke through (beat, pitch) way points, sampled every [stepTicks] ticks at 120 Hz, with pen [pressure]. */
    private fun stroke(vararg pts: Pair<Double, Float>, pressure: Float = 0.6f, stepTicks: Double = PPQ / 24.0): List<PenSample> {
        val out = ArrayList<PenSample>()
        var ms = 0L
        for (i in 0 until pts.size - 1) {
            val (b0, p0) = pts[i]; val (b1, p1) = pts[i + 1]
            val t0 = b0 * PPQ; val t1 = b1 * PPQ
            var t = t0
            while (t < t1) { out += PenSample(t, p0 + (p1 - p0) * ((t - t0) / (t1 - t0)).toFloat(), pressure, ms); t += stepTicks; ms += 8 }
        }
        val (bl, pl) = pts.last(); out += PenSample(bl * PPQ, pl, pressure, ms)
        return out
    }
    /** Steps: each pitch held flat for one beat (the pen jumps between rows). */
    private fun steps(vararg pitches: Float, pressure: Float = 0.6f): List<PenSample> {
        val out = ArrayList<PenSample>(); var ms = 0L
        pitches.forEachIndexed { i, p -> var t = i * PPQ.toDouble(); while (t < (i + 1) * PPQ) { out += PenSample(t, p, pressure, ms); t += PPQ / 24.0; ms += 8 } }
        return out
    }
    private fun notes(s: List<PenSample>, scale: ScaleType = rast, descent: Descent = Descent.AUTO) = PenMelody.notes(s, scale, 0, descent, grid, clipLen)

    @Test fun flatLineOnTheERowOfRastIsOneHalfFlatE() {
        val n = notes(stroke(0.0 to 64f, 4.0 to 64f))
        assertEquals(1, n.size)
        assertEquals(64, n[0].pitch); assertEquals(0L, n[0].start); assertEquals(4L * PPQ, n[0].length)
        // the note is the E key; the project plays it a quarter tone low (Rast's E half-flat)
        val tuning = Project(id = "t", name = "t", scale = rast).tuning()
        assertTrue("E is ${tuning[4]} c", tuning[4] in -60f..-35f)
    }

    @Test fun staircaseBetweenRowsSnapsToTheMaqamDegrees() {
        // C, D, a line between E♭ and E (63.6), F: Rast has no E♭, so the E half-flat is chosen
        val n = notes(steps(60f, 62.2f, 63.6f, 65.1f))
        assertEquals(listOf(60, 62, 64, 65), n.map { it.pitch })
        assertEquals(listOf(0L, PPQ.toLong(), 2L * PPQ, 3L * PPQ), n.map { it.start })
        n.forEach { assertEquals(PPQ.toLong(), it.length) }
        // a line on C♯ (not in Rast) goes to the nearest degree (ties downward)
        assertEquals(listOf(60), notes(steps(61f)).map { it.pitch })
        // in C major the same staircase gives E♭ -> E too, but a chromatic scale keeps E♭
        assertEquals(listOf(60, 62, 64, 65), notes(steps(60f, 62.2f, 63.6f, 65.1f), ScaleType.MAJOR).map { it.pitch })
        assertEquals(listOf(60, 62, 63, 65), notes(steps(60f, 62.2f, 63.4f, 65.1f), ScaleType.CHROMATIC).map { it.pitch })
    }

    @Test fun risingLineUsesTheAscendingFormAndFallingLineTheDescendingForm() {
        // Rast on C goes up with B half-flat (71) and comes down with B flat (70)
        assertEquals(listOf(67, 69, 71, 72), notes(steps(67f, 69f, 71f, 72f)).map { it.pitch })
        assertEquals(listOf(72, 70, 69, 67), notes(steps(72f, 71f, 69f, 67f)).map { it.pitch })
        // the project's descent choice wins over the direction
        assertEquals(listOf(72, 71, 69, 67), notes(steps(72f, 71f, 69f, 67f), descent = Descent.ASCENDING).map { it.pitch })
    }

    @Test fun pressureIsVelocity() {
        val soft = notes(stroke(0.0 to 67f, 1.0 to 67f, pressure = 0.15f)).single().velocity
        val hard = notes(stroke(0.0 to 67f, 1.0 to 67f, pressure = 0.95f)).single().velocity
        assertEquals(NoteOps.pressureToVelocity(0.15f), soft, 0.01f)
        assertEquals(NoteOps.pressureToVelocity(0.95f), hard, 0.01f)
        assertTrue(soft < 0.4f && hard > 0.9f)
        // a finger (no pressure) draws at a fixed 0.8
        assertEquals(0.8f, PenMelody.notes(stroke(0.0 to 67f, 1.0 to 67f, pressure = 0.2f), rast, 0, Descent.AUTO, grid, clipLen, stylus = false).single().velocity, 0f)
    }

    @Test fun aPauseRestrikesTheSameDegreeAndWobblesDoNot() {
        val a = stroke(0.0 to 67f, 1.0 to 67f)
        val pauseMs = a.last().tMs + 400   // the pen rests for 0.4 s at beat 1
        val b = stroke(1.0 to 67f, 2.0 to 67f).map { it.copy(tMs = it.tMs + pauseMs) }
        val n = notes(a + b)
        assertEquals(listOf(67, 67), n.map { it.pitch })
        assertEquals(listOf(0L, PPQ.toLong()), n.map { it.start })
        // a wobble across the E/F row line (64 +0.55/-0.45, the hysteresis holds it) stays one note
        val wobble = (0 until 96).map { i -> PenSample(i * PPQ / 24.0, 64f + if (i % 6 < 3) -0.45f else 0.55f, 0.6f, i * 8L) }
        assertEquals(1, notes(wobble).size)
        // a quick flick through a degree (shorter than half a grid step) is not a note
        val flick = stroke(0.0 to 67f, 1.0 to 67f, 1.05 to 69f, 1.1 to 67f, 2.0 to 67f)
        assertEquals(listOf(67), notes(flick).map { it.pitch })
    }

    @Test fun goingBackInTimeIsIgnoredAndNotesStayInTheClip() {
        val back = stroke(0.0 to 60f, 2.0 to 60f) + stroke(2.0 to 64f, 1.0 to 64f).map { it.copy(tMs = it.tMs + 1000) }
        assertEquals(listOf(60), notes(back).map { it.pitch })
        val long = PenMelody.notes(stroke(14.0 to 60f, 20.0 to 60f), rast, 0, Descent.AUTO, grid, clipLen)
        assertEquals(clipLen, long.last().start + long.last().length)
        assertTrue(PenMelody.notes(emptyList(), rast, 0, Descent.AUTO, grid, clipLen).isEmpty())
    }

    // ------------------------------------------------------------------ automation

    @Test fun shakyRampBecomesAFewSmoothPointsWithExactEnds() {
        val rnd = java.util.Random(5)
        // a ramp over two beats from 20 % to 90 % of the lane, drawn with a shaky hand (+-3 %)
        val samples = (0..240).map { i -> val t = i * 2.0 * PPQ / 240; t to (0.2f + 0.7f * i / 240f + (rnd.nextFloat() - 0.5f) * 0.06f).let { if (i == 0) 0.2f else if (i == 240) 0.9f else it } }
        val pts = PenAutomation.curve(samples, TrackParam.VOLUME_DB, clipStart = 8L * PPQ, clipLength = clipLen)
        assertTrue("few points: ${pts.size}", pts.size in 2..24)
        assertEquals(8L * PPQ, pts.first().tick); assertEquals(10L * PPQ, pts.last().tick)
        assertEquals(0.2f, laneNorm(TrackParam.VOLUME_DB, pts.first().value), 0.001f)
        assertEquals(0.9f, laneNorm(TrackParam.VOLUME_DB, pts.last().value), 0.001f)
        // smoothed: never off the true ramp by more than the shake
        for (p in pts) {
            val ideal = 0.2f + 0.7f * ((p.tick - 8L * PPQ).toFloat() / (2f * PPQ))
            assertEquals(ideal, laneNorm(TrackParam.VOLUME_DB, p.value), 0.035f)
        }
        // and it rises
        val norms = pts.map { laneNorm(TrackParam.VOLUME_DB, it.value) }
        assertTrue(norms.zipWithNext().count { (a, b) -> b < a - 0.01f } == 0)
    }

    @Test fun aStepAndAPanCurveKeepTheirShape() {
        // pan: left half a beat, then right: the jump survives the smoothing
        val s = (0..96).map { i -> i * PPQ / 96.0 to if (i < 48) 0.1f else 0.9f }
        val pts = PenAutomation.curve(s, TrackParam.PAN, 0, clipLen)
        val first = pts.first().value; val last = pts.last().value
        assertTrue("left then right: $first -> $last", first < -0.7f && last > 0.7f)
    }

    // ------------------------------------------------------------------ MotionEvents

    private class Rec(override val project: Project, override val laneParam: TrackParam? = null) : PenTarget {
        override val clipStart = 0L
        override val clipLength = PPQ * 16L
        override val grid = PPQ / 4L
        val added = ArrayList<Note>(); var auto: Pair<TrackParam, List<AutoPoint>>? = null
        val heard = ArrayList<Int>(); var begins = 0; var ends = 0
        override fun begin() { begins++ }
        override fun end() { ends++ }
        override fun addNotes(notes: List<Note>) { added += notes }
        override fun writeAutomation(param: TrackParam, points: List<AutoPoint>) { auto = param to points }
        override fun noteOn(pitch: Int, velocity: Float) { heard += pitch }
        override fun noteOff(pitch: Int) {}
    }

    // keys 46 px wide, the grid's bottom at y=600, 84 px lane; 0.1 px per tick (one beat = 96 px), C6 (84) at the top row, 20 px rows
    private val g = PenGeom(46f, 600f, 84f, 0f, 0.1f, 85f, 20f)
    private fun xOf(beat: Double) = g.xOf(beat * PPQ)
    private fun yOf(pitch: Float) = (g.topPitch - pitch - 0.5f) * g.rowH

    private fun ev(action: Int, x: Float, y: Float, t: Long, tool: Int = MotionEvent.TOOL_TYPE_STYLUS, pressure: Float = 0.7f, buttons: Int = 0, pointers: Int = 1): MotionEvent {
        val props = Array(pointers) { i -> MotionEvent.PointerProperties().apply { id = i; toolType = tool } }
        val coords = Array(pointers) { i -> MotionEvent.PointerCoords().apply { this.x = x + i * 200; this.y = y; this.pressure = pressure; size = 0.1f } }
        return MotionEvent.obtain(0, t, action, pointers, props, coords, 0, buttons, 1f, 1f, 0, 0, android.view.InputDevice.SOURCE_STYLUS, 0)
    }

    /** A pen stroke through (beat, pitch) points: down, moves every 8 ms, up. */
    private fun penStroke(pd: PenDraw, target: PenTarget, pts: List<Pair<Double, Float>>, tool: Int = MotionEvent.TOOL_TYPE_STYLUS, pressure: Float = 0.7f): Boolean {
        var t = 0L
        val first = pd.onEvent(ev(MotionEvent.ACTION_DOWN, xOf(pts[0].first), yOf(pts[0].second), t, tool, pressure), g, target)
        for (i in 0 until pts.size - 1) {
            val (b0, p0) = pts[i]; val (b1, p1) = pts[i + 1]
            for (k in 1..24) { t += 8; val f = k / 24f; pd.onEvent(ev(MotionEvent.ACTION_MOVE, xOf(b0 + (b1 - b0) * f), yOf(p0 + (p1 - p0) * f), t, tool, pressure), g, target) }
        }
        t += 8
        pd.onEvent(ev(MotionEvent.ACTION_UP, xOf(pts.last().first), yOf(pts.last().second), t, tool, pressure), g, target)
        return first
    }

    @Test fun stylusStrokeOnTheGridAddsMaqamNotesAndIsHeardWhileDrawing() {
        val pd = PenDraw().apply { enabled = true }
        val r = Rec(Project(id = "t", name = "t", scale = rast))
        // a line up through C, D, E (half-flat), F, one beat each, held flat on each row
        val pts = listOf(0.0 to 60f, 0.95 to 60f, 1.0 to 62f, 1.95 to 62f, 2.0 to 64f, 2.95 to 64f, 3.0 to 65f, 4.0 to 65f)
        assertTrue(penStroke(pd, r, pts, pressure = 0.9f))
        assertEquals(listOf(60, 62, 64, 65), r.added.map { it.pitch })
        assertEquals(listOf(0L, 1L, 2L, 3L).map { it * PPQ }, r.added.map { it.start })
        r.added.forEach { assertEquals(NoteOps.pressureToVelocity(0.9f), it.velocity, 0.01f) }
        assertEquals("each degree heard once as the pen reached it", listOf(60, 62, 64, 65), r.heard)
        assertEquals(1, r.begins); assertEquals(1, r.ends)   // one undo step
        assertTrue(pd.stylusSeen)
    }

    @Test fun fingersSideButtonAndEraserAreLeftToTheRoll() {
        val pd = PenDraw().apply { enabled = true }
        val r = Rec(Project(id = "t", name = "t", scale = rast))
        // before any pen: one finger draws (phones without a pen can use the mode)
        assertTrue(penStroke(pd, r, listOf(0.0 to 67f, 1.0 to 67f), tool = MotionEvent.TOOL_TYPE_FINGER))
        assertEquals(1, r.added.size)
        assertEquals(0.8f, r.added[0].velocity, 0f)
        // once a pen has been seen, fingers go back to the roll (select, move, scroll, zoom)
        pd.onEvent(ev(MotionEvent.ACTION_HOVER_MOVE, xOf(0.5), yOf(60f), 0), g, r)
        r.added.clear()
        assertFalse(penStroke(pd, r, listOf(0.0 to 67f, 1.0 to 67f), tool = MotionEvent.TOOL_TYPE_FINGER))
        assertTrue(r.added.isEmpty())
        // the S Pen side button (erase in the roll) and the eraser end are not drawing
        assertFalse(pd.onEvent(ev(MotionEvent.ACTION_DOWN, xOf(1.0), yOf(60f), 0, buttons = MotionEvent.BUTTON_STYLUS_PRIMARY), g, r))
        assertFalse(pd.onEvent(ev(MotionEvent.ACTION_DOWN, xOf(1.0), yOf(60f), 0, tool = MotionEvent.TOOL_TYPE_ERASER), g, r))
        // mode off: nothing is taken
        pd.enabled = false
        assertFalse(penStroke(pd, r, listOf(0.0 to 67f, 1.0 to 67f)))
        assertTrue(r.added.isEmpty())
    }

    @Test fun aSecondFingerTurnsTheStrokeIntoAScroll() {
        val pd = PenDraw().apply { enabled = true }
        val r = Rec(Project(id = "t", name = "t", scale = rast))
        assertTrue(pd.onEvent(ev(MotionEvent.ACTION_DOWN, xOf(0.0), yOf(60f), 0, MotionEvent.TOOL_TYPE_FINGER), g, r))
        assertTrue(pd.onEvent(ev(MotionEvent.ACTION_MOVE, xOf(0.5), yOf(60f), 8, MotionEvent.TOOL_TYPE_FINGER), g, r))
        val two = ev(MotionEvent.ACTION_POINTER_DOWN or (1 shl MotionEvent.ACTION_POINTER_INDEX_SHIFT), xOf(0.5), yOf(60f), 16, MotionEvent.TOOL_TYPE_FINGER, pointers = 2)
        assertFalse("the roll gets the second finger", pd.onEvent(two, g, r))
        assertFalse(pd.onEvent(ev(MotionEvent.ACTION_MOVE, xOf(0.7), yOf(60f), 24, MotionEvent.TOOL_TYPE_FINGER, pointers = 2), g, r))
        assertFalse(pd.onEvent(ev(MotionEvent.ACTION_UP, xOf(0.7), yOf(60f), 32, MotionEvent.TOOL_TYPE_FINGER), g, r))
        assertTrue("nothing drawn", r.added.isEmpty())
        assertEquals(r.begins, r.ends)
    }

    @Test fun strokeInTheVolumeLaneWritesASmoothCurve() {
        val pd = PenDraw().apply { enabled = true }
        val r = Rec(Project(id = "t", name = "t", scale = rast), TrackParam.VOLUME_DB)
        var t = 0L
        val laneY = { n: Float -> g.gridBottom + g.laneH * (1f - n) }
        assertTrue(pd.onEvent(ev(MotionEvent.ACTION_DOWN, xOf(0.0), laneY(0.1f), t), g, r))
        for (k in 1..96) { t += 8; pd.onEvent(ev(MotionEvent.ACTION_MOVE, xOf(k * 4.0 / 96), laneY(0.1f + 0.8f * k / 96 + if (k % 2 == 0) 0.02f else -0.02f), t), g, r) }
        pd.onEvent(ev(MotionEvent.ACTION_UP, xOf(4.0), laneY(0.9f), t + 8), g, r)
        val (param, pts) = r.auto!!
        assertEquals(TrackParam.VOLUME_DB, param)
        assertTrue("a few points, not ${pts.size}", pts.size in 2..20)
        assertEquals(0L, pts.first().tick); assertEquals(4L * PPQ, pts.last().tick)
        assertEquals(0.1f, laneNorm(param, pts.first().value), 0.02f)
        assertEquals(0.9f, laneNorm(param, pts.last().value), 0.02f)
        assertTrue(r.added.isEmpty())
        // the velocity lane is not automation: the roll's own velocity editing handles it
        val v = Rec(Project(id = "t", name = "t", scale = rast), null)
        assertFalse(pd.onEvent(ev(MotionEvent.ACTION_DOWN, xOf(0.0), laneY(0.5f), 0), g, v))
    }

    @Test fun hoverShowsTheDegreeUnderThePen() {
        val pd = PenDraw().apply { enabled = true }
        val r = Rec(Project(id = "t", name = "t", scale = rast))
        assertTrue(pd.onEvent(ev(MotionEvent.ACTION_HOVER_MOVE, xOf(1.0), yOf(63.6f), 0), g, r))
        assertEquals("E♭ row in Rast: the E half-flat degree", 64, pd.hoverPitch)
        pd.onEvent(ev(MotionEvent.ACTION_HOVER_EXIT, xOf(1.0), yOf(63f), 8), g, r)
        assertNull(pd.hoverPitch)
        pd.enabled = false
        pd.onEvent(ev(MotionEvent.ACTION_HOVER_MOVE, xOf(1.0), yOf(63f), 16), g, r)
        assertNull(pd.hoverPitch)
        assertNotNull(r)
    }
}
