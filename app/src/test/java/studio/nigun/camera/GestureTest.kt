package studio.nigun.camera

import kotlin.math.abs
import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import studio.nigun.model.ScaleType

class GestureTest {
    private val line = 0.7f
    private val wx = 0.5f
    private val wy = 0.85f

    private class Rig(val engine: GestureEngine, val sink: RecordingSink, val keys: KeysInstrument, var t: Long = 0L, val rnd: Random = Random(11))

    private fun Rig.feed(indexY: Float, noise: Float = 0.002f) {
        engine.process(Synth.frame(t, Synth.hand(wx, wy, Synth.tableTips(wx, line, indexY, rnd, noise))))
        t += Synth.FRAME_NS
    }

    private fun calibratedRig(mode: KeysInstrument.Mode = KeysInstrument.Mode.TABLE): Rig {
        val sink = RecordingSink()
        val e = GestureEngine(sink)
        val k = KeysInstrument().also { it.mode = mode }
        e.setInstrument(k)
        val r = Rig(e, sink, k)
        r.feed(line)
        e.requestCalibration()
        repeat(55) { r.feed(line) }
        assertTrue("calibration should finish", k.isCalibrated)
        assertEquals(CalibState.DONE, k.calibState)
        return r
    }

    /** Lift the index finger half a hand above the table, then bring it down at [speed] hand sizes per second. */
    private fun Rig.press(speed: Float) {
        val hs = 0.1f
        val top = line - 0.5f * hs
        var y = line
        while (y > top) { y -= 0.05f * hs; feed(maxOf(y, top)) }      // lift at 1.5 hs/s
        repeat(6) { feed(top) }
        y = top
        val step = speed * hs * Synth.FRAME_NS / 1e9f
        while (y < line) { y = minOf(line, y + step); feed(y) }
        repeat(10) { feed(line) }
    }

    @Test fun tapProducesExactlyOneNoteOnWithVelocityRisingWithSpeed() {
        val vels = listOf(2f, 4f, 7f).map { speed ->
            val r = calibratedRig()
            r.sink.clear()
            r.press(speed)
            assertEquals("one note-on for a tap at $speed hs/s", 1, r.sink.ons.size)
            r.sink.ons[0].velocity
        }
        assertTrue("velocity should rise with speed: $vels", vels[0] < vels[1] && vels[1] < vels[2])
        vels.forEach { assertTrue(it in 0f..1f) }
    }

    @Test fun repeatedTapsEachPlayOnceAndReleaseOnLift() {
        val r = calibratedRig()
        r.sink.clear()
        repeat(3) { r.press(5f) }
        assertEquals(3, r.sink.ons.size)
        // each tap's note is released when the finger lifts for the next one
        assertEquals(2, r.sink.offs.size)
        assertTrue(r.sink.ons.all { it.note == r.sink.ons[0].note })
    }

    @Test fun jitterBelowThresholdPlaysNothing() {
        val r = calibratedRig()
        r.sink.clear()
        repeat(150) { r.feed(line, noise = 0.012f) }
        assertEquals(0, r.sink.ons.size)
    }

    @Test fun slowLoweringPlaysNothing() {
        val r = calibratedRig()
        r.sink.clear()
        r.press(0.6f)
        assertEquals(0, r.sink.ons.size)
    }

    @Test fun notesBeforeCalibrationAreNotPlayed() {
        val sink = RecordingSink()
        val e = GestureEngine(sink)
        val r = Rig(e, sink, KeysInstrument())
        r.press(6f)
        assertEquals(0, sink.ons.size)
    }

    @Test fun airModeIgnoresWholeHandMotionButPlaysAFingerBend() {
        val sink = RecordingSink()
        val e = GestureEngine(sink)
        val k = KeysInstrument().also { it.mode = KeysInstrument.Mode.AIR }
        e.setInstrument(k)
        var t = 0L
        fun feed(handY: Float, indexBend: Float) {
            val h = Synth.hand(0.5f, handY)
            // bend the index finger: move its tip down toward the knuckle by `indexBend` image heights
            h.xy[Lm.INDEX_TIP * 2 + 1] += indexBend
            e.process(Synth.frame(t, h)); t += Synth.FRAME_NS
        }
        feed(0.7f, 0f); e.requestCalibration()
        repeat(55) { feed(0.7f, 0f) }
        assertTrue(k.isCalibrated)
        sink.clear()
        // whole hand moves up and down quickly: nothing
        for (i in 0 until 40) feed(0.7f + 0.08f * kotlin.math.sin(i * 0.6f), 0f)
        assertEquals(0, sink.ons.size)
        // finger bends quickly by 0.05 (half a hand size): one note
        for (i in 1..4) feed(0.7f, 0.0125f * i)
        repeat(5) { feed(0.7f, 0.05f) }
        assertEquals(1, sink.ons.size)
        // straighten: released
        for (i in 3 downTo 0) feed(0.7f, 0.0125f * i)
        repeat(4) { feed(0.7f, 0f) }
        assertEquals(1, sink.offs.size)
    }

    @Test fun handLostReleasesHeldNotesAfterTimeoutOnly() {
        val r = calibratedRig()
        r.sink.clear()
        // press and keep the finger down
        val hs = 0.1f
        var y = line
        while (y > line - 0.5f * hs) { y -= 0.005f; r.feed(y) }
        repeat(5) { r.feed(y) }
        while (y < line) { y = minOf(line, y + 0.02f); r.feed(y) }
        repeat(3) { r.feed(line) }
        assertEquals(1, r.sink.ons.size)
        assertEquals(0, r.sink.offs.size)
        // 100 ms without a hand: still held
        repeat(3) { r.engine.process(Synth.frame(r.t)); r.t += Synth.FRAME_NS }
        assertEquals(0, r.sink.offs.size)
        assertFalse(r.engine.hands[0].lost)
        // past 150 ms: released and reported lost
        repeat(3) { r.engine.process(Synth.frame(r.t)); r.t += Synth.FRAME_NS }
        assertEquals(1, r.sink.offs.size)
        assertEquals(r.sink.ons[0].note, r.sink.offs[0].note)
        assertTrue(r.engine.hands[0].lost)
    }

    @Test fun watchdogReleasesWhenFramesStop() {
        val r = calibratedRig()
        r.sink.clear()
        r.press(5f)
        // finger stays down: note held, then frames stop entirely
        val lastFrame = r.t - Synth.FRAME_NS
        assertEquals(1, r.sink.ons.size)
        val ons = r.sink.ons.size
        // the earlier press already ended down on the table, so the note is still held
        assertEquals(0, r.sink.offs.size)
        assertEquals(null, r.engine.expire(lastFrame + 100_000_000L, 1f))
        val snap = r.engine.expire(lastFrame + 200_000_000L, 1f)
        assertTrue(snap != null && snap.hands.all { it.lost })
        assertEquals(ons, r.sink.offs.size)
    }

    @Test fun lowConfidenceHandsAreIgnored() {
        val sink = RecordingSink()
        val e = GestureEngine(sink).also { it.minConfidence = 0.6f }
        val snap = e.process(Synth.frame(0, Synth.hand(0.5f, 0.8f, score = 0.3f)))
        assertTrue(snap.hands.all { it.lost })
        val snap2 = e.process(Synth.frame(Synth.FRAME_NS, Synth.hand(0.5f, 0.8f, score = 0.9f)))
        assertEquals(1, snap2.hands.count { !it.lost })
    }

    @Test fun handsKeepTheirSlotsWhenTheyMove() {
        val e = GestureEngine(RecordingSink())
        var t = 0L
        e.process(Synth.frame(t, Synth.hand(0.25f, 0.8f), Synth.hand(0.75f, 0.8f)))
        val leftSlot = if (e.hands[0].x(0) < 0.5f) 0 else 1
        for (i in 1..10) {
            t += Synth.FRAME_NS
            // reported in swapped order, moving slightly
            e.process(Synth.frame(t, Synth.hand(0.75f - i * 0.005f, 0.8f), Synth.hand(0.25f + i * 0.005f, 0.8f)))
        }
        assertTrue(e.hands[leftSlot].x(0) < 0.5f)
    }

    // ------------------------------------------------------------------ guitar

    private fun strumRig(): Triple<GestureEngine, RecordingSink, GuitarInstrument> {
        val sink = RecordingSink()
        val e = GestureEngine(sink)
        val g = GuitarInstrument()
        e.setInstrument(g)
        e.key = MusicKey(0, ScaleType.MAJOR)
        return Triple(e, sink, g)
    }

    private fun strumHand(tipY: Float) = Synth.hand(0.75f, tipY + 0.19f).also {
        it.xy[Lm.INDEX_TIP * 2] = 0.72f; it.xy[Lm.INDEX_TIP * 2 + 1] = tipY
    }

    @Test fun strumDirectionSetsStringOrderAndStagger() {
        val (e, sink, g) = strumRig()
        var t = 0L
        val chordHandY = g.chordTop + 0.02f   // top zone -> degree 0 (C major)
        // the chord hand's middle knuckle sits at chordHandY (wrist 0.1 below it)
        fun feed(tipY: Float) { e.process(Synth.frame(t, Synth.hand(0.25f, chordHandY + 0.1f), strumHand(tipY))); t += Synth.FRAME_NS }
        for (y in listOf(0.35f, 0.35f, 0.35f)) feed(y)
        assertEquals(0, sink.ons.size)
        // down stroke through the line at 0.55
        for (y in listOf(0.42f, 0.5f, 0.58f, 0.66f, 0.7f, 0.7f)) feed(y)
        val down = sink.ons
        assertTrue(down.size >= 4)
        assertEquals(0, g.degree)
        assertEquals("down strum plays low to high", down.map { it.note }.sorted(), down.map { it.note })
        assertEquals(down.indices.map { it * 12L }, down.map { it.delayMs })
        assertTrue(down.map { it.note }.all { Math.floorMod(it, 12) in setOf(0, 4, 7) })
        sink.clear()
        // up stroke
        for (y in listOf(0.62f, 0.54f, 0.46f, 0.4f, 0.4f)) feed(y)
        val up = sink.ons
        assertEquals("up strum plays high to low", up.map { it.note }.sortedDescending(), up.map { it.note })
        // the previous strum was released before the new one
        val firstOn = sink.events.indexOfFirst { it is RecordingSink.Ev.On }
        val offsBefore = sink.events.take(firstOn).filterIsInstance<RecordingSink.Ev.Off>().map { it.note }.toSet()
        assertEquals(down.map { it.note }.toSet(), offsBefore)
    }

    @Test fun fasterStrumIsLouder() {
        fun strumVelocity(step: Float): Float {
            val (e, sink, _) = strumRig()
            var t = 0L
            var y = 0.35f
            repeat(4) { e.process(Synth.frame(t, strumHand(y))); t += Synth.FRAME_NS }
            while (sink.ons.isEmpty() && y < 0.9f) { y += step; e.process(Synth.frame(t, strumHand(y))); t += Synth.FRAME_NS }
            return sink.ons.first().velocity
        }
        val slow = strumVelocity(0.01f); val fast = strumVelocity(0.05f)
        assertTrue("$slow < $fast", slow < fast)
    }

    @Test fun chordHandHeightPicksDiatonicChord() {
        val (e, _, g) = strumRig()
        var t = 0L
        val ys = (0..6).map { d -> g.chordTop + (d + 0.5f) / 7f * (g.chordBottom - g.chordTop) }
        ys.forEachIndexed { d, y ->
            repeat(3) { e.process(Synth.frame(t, Synth.hand(0.25f, y + 0.1f))); t += Synth.FRAME_NS }
            assertEquals(d, g.degree)
        }
        assertEquals("Dm", g.chordFor(1, e.key).name())
        assertEquals("Bdim", g.chordFor(6, e.key).name())
    }

    // ------------------------------------------------------------------ drums

    @Test fun drumHitInPadPlaysOnceWithSpeedVelocity() {
        fun hit(step: Float): List<RecordingSink.Ev.On> {
            val sink = RecordingSink()
            val e = GestureEngine(sink)
            val d = DrumsInstrument()
            e.setInstrument(d)
            var t = 0L
            fun feed(tipY: Float) { e.process(Synth.frame(t, Synth.hand(0.12f, tipY + 0.19f).also { it.xy[Lm.INDEX_TIP * 2] = 0.12f; it.xy[Lm.INDEX_TIP * 2 + 1] = tipY })); t += Synth.FRAME_NS }
            var y = 0.3f
            repeat(5) { feed(y) }
            while (y < 0.75f) { y += step; feed(y) }
            repeat(8) { feed(0.75f) }
            return sink.ons
        }
        val soft = hit(0.02f); val hard = hit(0.05f)
        assertEquals(1, soft.size); assertEquals(1, hard.size)
        assertEquals(36, soft[0].note)   // left pad of four = kick
        assertTrue(soft[0].velocity < hard[0].velocity)
    }

    @Test fun drumJitterPlaysNothing() {
        val sink = RecordingSink()
        val e = GestureEngine(sink)
        e.setInstrument(DrumsInstrument())
        val rnd = Random(3)
        for (i in 0 until 120) e.process(Synth.frame(i * Synth.FRAME_NS, Synth.hand(0.4f + (rnd.nextFloat() - 0.5f) * 0.01f, 0.8f + (rnd.nextFloat() - 0.5f) * 0.01f)))
        assertEquals(0, sink.ons.size)
    }

    // ------------------------------------------------------------------ theremin

    @Test fun thereminMapping() {
        val th = ThereminInstrument().also { it.lowNote = 48f; it.rangeOctaves = 2 }
        val key = MusicKey(0, ScaleType.MAJOR)
        assertEquals(72f, th.pitchAt(th.top, key), 1e-4f)
        assertEquals(48f, th.pitchAt(th.bottom, key), 1e-4f)
        assertEquals(60f, th.pitchAt((th.top + th.bottom) / 2, key), 1e-4f)
        th.snap = true
        for (i in 0..40) {
            val p = th.pitchAt(th.top + i / 40f * (th.bottom - th.top), key).toInt()
            assertTrue("$p in C major", ScaleType.MAJOR.contains(0, p))
        }
        assertTrue(th.volumeFromDistance(0.2f) < th.volumeFromDistance(0.6f))
        assertEquals(0f, th.volumeFromDistance(0f), 0f)
        assertEquals(1f, th.volumeFromDistance(2f), 0f)
        assertTrue(th.volumeFromSize(0.08f) < th.volumeFromSize(0.2f))
        assertEquals(-1f, th.modFromOpenness(0.9f), 1e-6f)
        assertEquals(1f, th.modFromOpenness(2.2f), 1e-6f)
    }

    @Test fun thereminHoldsOneNoteAndBendsWithHeight() {
        val sink = RecordingSink()
        val e = GestureEngine(sink)
        val th = ThereminInstrument().also { it.lowNote = 48f; it.volumeSource = ThereminInstrument.VolumeSource.HAND_SIZE }
        e.setInstrument(th)
        var t = 0L
        var y = 0.8f
        while (y > 0.3f) { e.process(Synth.frame(t, Synth.hand(0.6f, y + 0.1f))); t += Synth.FRAME_NS; y -= 0.01f }
        assertEquals(1, sink.ons.size)
        val bends = sink.events.filterIsInstance<RecordingSink.Ev.Bend>().map { it.semis }
        assertTrue("pitch rises as the hand rises", bends.last() > bends.first() + 8f)
        // open hand -> positive modulation, a fist -> negative
        val mods = sink.events.filterIsInstance<RecordingSink.Ev.Mod>()
        assertTrue(mods.last().v > 0.5f)
        repeat(5) { e.process(Synth.frame(t, Synth.hand(0.6f, 0.4f, open = false))); t += Synth.FRAME_NS }
        assertTrue(sink.events.filterIsInstance<RecordingSink.Ev.Mod>().last().v < -0.5f)
        // two hands: distance controls expression
        val th2 = ThereminInstrument()
        val s2 = RecordingSink(); val e2 = GestureEngine(s2); e2.setInstrument(th2)
        e2.process(Synth.frame(0, Synth.hand(0.4f, 0.6f), Synth.hand(0.6f, 0.6f)))
        val near = th2.expression
        e2.process(Synth.frame(Synth.FRAME_NS, Synth.hand(0.1f, 0.6f), Synth.hand(0.9f, 0.6f)))
        assertTrue(th2.expression > near)
        // losing the pitch hand releases the note and resets the controllers
        sink.clear()
        repeat(6) { e.process(Synth.frame(t)); t += Synth.FRAME_NS }
        assertEquals(1, sink.offs.size)
        assertTrue(sink.events.any { it is RecordingSink.Ev.Bend && abs(it.semis) < 1e-6f })
        assertTrue(sink.events.any { it is RecordingSink.Ev.Expr && it.v == 1f })
    }
}
