package studio.nigun.ui.pen

import android.view.InputDevice
import android.view.MotionEvent
import android.view.View
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import com.github.takahirom.roborazzi.RoborazziOptions
import com.github.takahirom.roborazzi.RoborazziTaskType
import com.github.takahirom.roborazzi.captureRoboImage
import java.io.File
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import studio.nigun.audio.TrackParam
import studio.nigun.model.PPQ
import studio.nigun.model.ScaleType
import studio.nigun.model.TrackType
import studio.nigun.ui.StudioHarness
import studio.nigun.ui.screens.PianoRoll
import studio.nigun.ui.screens.laneNorm
import studio.nigun.ui.theme.C
import studio.nigun.ui.theme.LiveUi
import studio.nigun.ui.theme.NigunTheme

/**
 * The piano roll's Draw mode through the real screen: synthetic S Pen MotionEvents (tool type stylus, with
 * pressure) are dispatched to the window, go through Compose's pointer input to the roll, and the project
 * changes: a melody in Rast lands in the clip, a volume curve in the track's automation. Screenshots of the stroke,
 * the notes, the hover marker and the curve go to docs/screenshots/pen/.
 */
@RunWith(RobolectricTestRunner::class) @GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w891dp-h412dp-land-xxhdpi")
class PenDrawUiTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()
    private lateinit var h: StudioHarness
    private val out = File("../docs/screenshots/pen").apply { mkdirs() }

    @After fun restore() { LiveUi.enabled = true }

    private fun shot(name: String) = rule.onRoot().captureRoboImage(File(out, "$name.png").path, roborazziOptions = RoborazziOptions(taskType = RoborazziTaskType.Record))

    private lateinit var trackId: String
    private lateinit var clipId: String

    private fun open() {
        LiveUi.enabled = false
        h = StudioHarness()
        h.vm.setKey(0, ScaleType.MAQAM_RAST); h.idle()
        val track = h.project.tracks.first { it.type == TrackType.INSTRUMENT }
        trackId = track.id
        clipId = h.vm.addMidiClip(track.id, 0, PPQ * 8L); h.idle()
        rule.setContent {
            NigunTheme(true) {
                val p = h.vm.project.collectAsState().value!!
                val t = p.track(trackId)!!
                Box(Modifier.fillMaxSize().background(C.bg)) { PianoRoll(h.vm, t, t.clips.first { it.id == clipId }) }
            }
        }
        rule.waitForIdle()
        rule.onNodeWithText(h.app.getString(studio.nigun.R.string.pen_draw_mode)).performClick()
        rule.waitForIdle()
        // the roll sets its zoom in its first draw; Robolectric draws only when asked, so draw once as the screen would
        root.draw(android.graphics.Canvas(android.graphics.Bitmap.createBitmap(root.width, root.height, android.graphics.Bitmap.Config.ARGB_8888)))
        rule.waitForIdle()
    }

    private val d get() = h.app.resources.displayMetrics.density
    private val root: View get() = (rule.activity.findViewById<android.view.ViewGroup>(android.R.id.content)).getChildAt(0)
    // where the roll's canvas is: below the mode's hint line, down to the bottom of the window
    private var top = -1f
    private fun canvasTop(): Float {
        if (top >= 0f) return top
        val hint = rule.onAllNodesWithText(h.app.getString(studio.nigun.R.string.pen_draw_hint_finger)).fetchSemanticsNodes() +
            rule.onAllNodesWithText(h.app.getString(studio.nigun.R.string.pen_draw_hint)).fetchSemanticsNodes() +
            rule.onAllNodesWithText(h.app.getString(studio.nigun.R.string.pen_hint)).fetchSemanticsNodes()
        return hint.maxOf { it.boundsInWindow.bottom }.also { top = it }
    }
    private val keyW get() = 46 * d
    private val laneH get() = 84 * d
    private val rowH get() = 22 * d
    private val topPitch = 78f   // empty clip: 72 + 6
    private fun ppt() = (root.width - keyW) / (PPQ * 8f)
    private fun x(beat: Double) = keyW + (beat * PPQ).toFloat() * ppt()
    private fun y(pitch: Float) = canvasTop() + (topPitch - pitch - 0.5f) * rowH

    private var t = android.os.SystemClock.uptimeMillis()
    private var down = 0L
    private fun send(action: Int, x: Float, y: Float, pressure: Float = 0.8f, tool: Int = MotionEvent.TOOL_TYPE_STYLUS) {
        if (action == MotionEvent.ACTION_DOWN) down = t
        val loc = IntArray(2).also { root.getLocationInWindow(it) }
        val props = arrayOf(MotionEvent.PointerProperties().apply { id = 0; toolType = tool })
        val coords = arrayOf(MotionEvent.PointerCoords().apply { this.x = x - loc[0]; this.y = y - loc[1]; this.pressure = pressure; size = 0.05f })
        val ev = MotionEvent.obtain(down, t, action, 1, props, coords, 0, 0, 1f, 1f, 0, 0, InputDevice.SOURCE_STYLUS, 0)
        val handled = if (action == MotionEvent.ACTION_HOVER_MOVE) root.dispatchGenericMotionEvent(ev) else root.dispatchTouchEvent(ev)
        if (action != MotionEvent.ACTION_MOVE) println("event $action at ${x.toInt()},${y.toInt()} handled=$handled root=${root.javaClass.simpleName} ${root.width}x${root.height}")
        ev.recycle()
        t += 8
    }

    /** Down, moves along (beat, pitch, pressure) points every 8 ms, optionally up. */
    private fun stroke(pts: List<Triple<Double, Float, Float>>, lift: Boolean = true, yOf: (Float) -> Float = { y(it) }) {
        send(MotionEvent.ACTION_DOWN, x(pts[0].first), yOf(pts[0].second), pts[0].third)
        for (i in 0 until pts.size - 1) {
            val (b0, p0, r0) = pts[i]; val (b1, p1, r1) = pts[i + 1]
            for (k in 1..20) { val f = k / 20f; send(MotionEvent.ACTION_MOVE, x(b0 + (b1 - b0) * f), yOf(p0 + (p1 - p0) * f), r0 + (r1 - r0) * f) }
        }
        if (lift) send(MotionEvent.ACTION_UP, x(pts.last().first), yOf(pts.last().second), pts.last().third)
        rule.waitForIdle()
    }

    private fun clip() = h.project.track(trackId)!!.clips.first { it.id == clipId }

    @Test fun penMelodyInRastLandsInTheClip() {
        open()
        // a phrase in Rast on C: up A B½♭ C D E½♭, a breath on E½♭, down to D and C with a lighter pen
        val phrase = listOf(
            Triple(0.0, 69f, 0.5f), Triple(0.9, 69f, 0.55f), Triple(1.0, 71f, 0.6f), Triple(1.9, 71f, 0.65f), Triple(2.0, 72f, 0.7f),
            Triple(2.9, 72f, 0.8f), Triple(3.0, 74f, 0.85f), Triple(3.4, 74f, 0.9f), Triple(3.5, 76f, 0.95f), Triple(4.9, 76f, 0.95f),
            Triple(5.0, 74f, 0.5f), Triple(5.9, 74f, 0.45f), Triple(6.0, 72f, 0.35f), Triple(7.4, 72f, 0.3f),
        )
        // while the pen is down its note sounds and the live meters keep animating: freeze the frame clock for this picture
        rule.mainClock.autoAdvance = false
        stroke(phrase, lift = false)
        rule.mainClock.advanceTimeByFrame()
        shot("pen-stroke-en")
        send(MotionEvent.ACTION_UP, x(7.4), y(72f), 0.3f)
        rule.mainClock.autoAdvance = true
        rule.waitForIdle()
        val notes = clip().notes.sortedBy { it.start }
        println("drawn: " + notes.joinToString { "${it.pitch}@${it.start / (PPQ / 4)}x${it.length / (PPQ / 4)} v${"%.2f".format(it.velocity)}" })
        assertEquals(listOf(69, 71, 72, 74, 76, 74, 72), notes.map { it.pitch })
        notes.forEach { assertTrue("${it.pitch} in Rast", ScaleType.MAQAM_RAST.contains(0, it.pitch)) }
        assertTrue("E plays a quarter tone low: ${h.project.tuning()[4]}", h.project.tuning()[4] in -60f..-35f)
        assertTrue("B plays a quarter tone low: ${h.project.tuning()[11]}", h.project.tuning()[11] in -60f..-35f)
        // the pen got lighter on the way down: so did the notes
        assertTrue(notes.first { it.pitch == 76 }.velocity > notes.last().velocity + 0.2f)
        shot("pen-notes-en")
        // hovering shows the degree under the pen
        send(MotionEvent.ACTION_HOVER_MOVE, x(6.5), y(71f)); send(MotionEvent.ACTION_HOVER_MOVE, x(6.6), y(71f)); rule.waitForIdle()
        shot("pen-hover-en")
    }

    @Test fun penCurveInTheVolumeLane() {
        open()
        rule.onNodeWithText(h.app.getString(studio.nigun.R.string.auto_volume)).performScrollTo().performClick(); rule.waitForIdle()
        val bottom = root.height.toFloat()
        val laneY = { n: Float -> bottom - laneH * n }
        // a swell over four beats and back down, drawn with a slightly shaky pen
        val pts = (0..32).map { i -> val b = i * 8.0 / 32; Triple(b, (0.25f + 0.6f * kotlin.math.sin(Math.PI * b / 8).toFloat() + if (i % 2 == 0) 0.02f else -0.02f), 0.7f) }
        stroke(pts, yOf = laneY)
        val lane = h.project.track(trackId)!!.automation.first { it.param == TrackParam.VOLUME_DB.name }
        println("volume curve: ${lane.points.size} points")
        assertTrue("a few smooth points, not ${lane.points.size}", lane.points.size in 3..30)
        val peak = lane.points.maxBy { it.value }
        assertTrue("the swell peaks in the middle", peak.tick in (3L * PPQ)..(5L * PPQ))
        assertEquals(0.85f, laneNorm(TrackParam.VOLUME_DB, peak.value), 0.06f)
        shot("pen-volume-curve-en")
    }
}
