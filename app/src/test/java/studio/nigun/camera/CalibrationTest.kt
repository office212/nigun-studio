package studio.nigun.camera

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CalibrationTest {
    private val line = 0.7f
    private val wx = 0.5f
    private val wy = 0.85f

    private class Rig(val e: GestureEngine, val sink: RecordingSink, val k: KeysInstrument, var t: Long = 0L)

    private fun rig(): Rig {
        val sink = RecordingSink()
        val e = GestureEngine(sink)
        val k = KeysInstrument()
        e.setInstrument(k)
        return Rig(e, sink, k)
    }

    private fun Rig.hand(dx: Float = 0f) = Synth.hand(wx + dx, wy, Synth.tableTips(wx + dx, line))
    private fun Rig.feed(vararg hands: HandObs): AirSnapshot = e.process(HandFrame(t, hands.toList(), 1f)).also { t += Synth.FRAME_NS }

    @Test fun beforeCalibrationKeysAreNotReadyAndOtherInstrumentsAre() {
        val r = rig()
        assertFalse(r.feed(r.hand()).ready)
        r.e.setInstrument(DrumsInstrument())
        assertTrue(r.feed(r.hand()).ready)
        r.e.setInstrument(ThereminInstrument())
        assertTrue(r.feed(r.hand()).ready)
        r.e.setInstrument(GuitarInstrument())
        assertTrue(r.feed(r.hand()).ready)
    }

    @Test fun progressRisesWithAHandAndReportsWhatItSees() {
        val r = rig()
        r.feed()
        r.e.requestCalibration()
        var s = r.feed()                        // no hand yet: waiting, not progressing
        assertEquals(CalibState.RUNNING, s.calib)
        assertEquals(0f, s.calibProgress, 0f)
        assertEquals(0, s.calibInfo!!.hands)
        repeat(20) { s = r.feed(r.hand()) }     // hand appears: the hold starts now
        assertEquals(1, s.calibInfo!!.hands)
        assertEquals(5, s.calibInfo!!.tips)
        assertFalse(s.calibInfo!!.moving)
        assertTrue(s.calibProgress in 0.3f..0.6f)
        repeat(30) { s = r.feed(r.hand()) }
        assertEquals(CalibState.DONE, s.calib)
        assertTrue(s.ready)
        assertFalse(s.calibInfo!!.usedDefault)
    }

    @Test fun aHandThatAppearsLateStillCalibrates() {
        val r = rig()
        r.e.requestCalibration()
        repeat(150) { r.feed() }                // 5 s with no hand: still waiting, not failed
        assertEquals(CalibState.RUNNING, r.k.calibState)
        repeat(50) { r.feed(r.hand()) }
        assertEquals(CalibState.DONE, r.k.calibState)
    }

    @Test fun timesOutWithAClearReasonWhenNoHandIsSeen() {
        val r = rig()
        r.e.requestCalibration()
        var s = r.feed()
        repeat(260) { s = r.feed() }            // 8.7 s
        assertEquals(CalibState.FAILED, s.calib)
        assertEquals(CalibFail.NO_HAND, s.calibInfo!!.fail)
        assertFalse(s.ready)
    }

    @Test fun handsThatNeverStopMovingFailWithKeptMoving() {
        val r = rig()
        r.e.requestCalibration()
        var s = r.feed()
        var i = 0
        repeat(270) { s = r.feed(r.hand(if (i++ % 2 == 0) -0.15f else 0.15f)) }   // big jumps every frame
        assertEquals(CalibState.FAILED, s.calib)
        assertEquals(CalibFail.KEPT_MOVING, s.calibInfo!!.fail)
    }

    @Test fun skipGivesAPlayableDefaultKeyboard() {
        val r = rig()
        r.feed(r.hand())
        val s = r.e.useDefaultLayout(1f)
        assertEquals(CalibState.DONE, s.calib)
        assertTrue(s.ready)
        assertTrue(s.calibInfo!!.usedDefault)
        val o = s.overlay as KeysOverlay
        assertTrue(o.calibrated)
        assertEquals(o.y0, o.y1, 0f)
        // a tap on the default line plays: index finger lifted above the line, then struck down through it
        val ly = o.y0
        fun at(indexY: Float) = Synth.hand(wx, ly + 0.15f, Synth.tableTips(wx, ly, indexY))
        repeat(5) { r.feed(at(ly)) }
        var y = ly
        while (y > ly - 0.05f) { y -= 0.005f; r.feed(at(y)) }
        repeat(5) { r.feed(at(ly - 0.05f)) }
        y = ly - 0.05f
        while (y < ly) { y = minOf(ly, y + 0.02f); r.feed(at(y)) }
        repeat(5) { r.feed(at(ly)) }
        assertEquals(1, r.sink.ons.size)
        // and calibrating again afterwards still works
        r.e.requestCalibration()
        repeat(60) { r.feed(at(ly)) }
        assertEquals(CalibState.DONE, r.k.calibState)
        assertNotNull(r.k.calibInfo)
        assertFalse(r.k.calibInfo!!.usedDefault)
    }
}
