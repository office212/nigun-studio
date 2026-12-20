package studio.nigun.ui.play

import androidx.compose.ui.geometry.Offset
import org.junit.Assert.assertTrue
import org.junit.Test
import studio.nigun.ui.instruments.TouchSize
import studio.nigun.ui.instruments.Tp
import studio.nigun.ui.instruments.strikeVelocity

/** Finger velocity comes from where the key is struck and how much finger lands, not from "pressure". */
class TouchVelocityTest {
    @Test fun biggerContactAndLowerOnTheKeyPlayLouder() {
        // a player's range of contact sizes (pixels of touch major)
        listOf(40f, 90f, 55f, 70f, 85f, 45f).forEach { TouchSize.normalise(it, 0f) }
        val light = TouchSize.normalise(42f, 0f)
        val firm = TouchSize.normalise(88f, 0f)
        assertTrue("normalised to the player's range: $light < $firm", light < 0.2f && firm > 0.8f)
        fun v(pos: Float, contact: Float, pressure: Float = 1f) = strikeVelocity(pos, Tp(1, Offset.Zero, pressure, false, 0, contact))
        assertTrue("firm strike louder", v(0.8f, firm) > v(0.8f, light) + 0.2f)
        assertTrue("lower on the key louder", v(0.9f, 0.5f) > v(0.4f, 0.5f))
        // the panel's pressure value does not change a finger's velocity
        assertTrue(kotlin.math.abs(v(0.7f, 0.5f, 0.1f) - v(0.7f, 0.5f, 1f)) < 1e-6f)
        // S Pen: pressure is the velocity
        val pen = { pr: Float -> strikeVelocity(0.7f, Tp(1, Offset.Zero, pr, true, 0)) }
        assertTrue(pen(0.9f) > pen(0.2f) + 0.4f)
    }
}
