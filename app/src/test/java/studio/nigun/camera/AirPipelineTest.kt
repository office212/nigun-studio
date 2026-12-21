package studio.nigun.camera

import java.io.File
import java.util.Locale
import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import studio.nigun.model.Project
import studio.nigun.model.ScaleType

/**
 * The air piano end to end without a camera: recorded landmark sequences (LandmarkLog text, the same format the
 * Air screen's "record hand motion" saves) go through the gesture engine, and the notes, their timing against the
 * moment the finger really reached the key, and their velocities are checked.
 *
 * The fixture in src/test/resources/air/three_taps.lm is synthetic (made by [threeTaps], with landmark noise like
 * MediaPipe's on a still hand). A recording from the phone drops into the same folder and replays the same way.
 */
class AirPipelineTest {
    private val line = 0.7f
    private val hs = 0.1f

    /** What was played, with the frame time of each event. */
    private class TimedSink : NoteSink {
        var now = 0L
        val ons = ArrayList<Triple<Long, Int, Float>>()
        val offs = ArrayList<Pair<Long, Int>>()
        override fun noteOn(note: Int, velocity: Float) { ons += Triple(now, note, velocity) }
        override fun noteOff(note: Int) { offs += now to note }
        override fun bend(semis: Float) {}
        override fun expression(v: Float) {}
        override fun mod(v: Float) {}
        override fun schedule(delayMs: Long, action: () -> Unit) = action()
    }

    /** Frames of a calibration hold, then three index-finger taps at 3, 5 and 8 hand sizes per second, each over another key. */
    private fun threeTaps(seed: Int = 7): Pair<List<HandFrame>, List<Long>> {
        val rnd = Random(seed)
        val frames = ArrayList<HandFrame>()
        val contacts = ArrayList<Long>()
        var t = 1_000_000_000L
        var wx = 0.5f
        fun feed(indexY: Float, noise: Float = 0.002f) {
            frames += HandFrame(t, listOf(Synth.hand(wx, 0.85f, Synth.tableTips(wx, line, indexY, rnd, noise))), 1f)
            t += Synth.FRAME_NS
        }
        repeat(56) { feed(line) }   // calibration hold (the test asks for calibration on the first frame)
        for ((i, speed) in listOf(3f, 5f, 8f).withIndex()) {
            // slide the hand to the next key while resting, lift the index, strike
            val target = listOf(0.35f, 0.5f, 0.65f)[i]
            while (kotlin.math.abs(wx - target) > 0.001f) { wx += (target - wx).coerceIn(-0.01f, 0.01f); feed(line) }
            val top = line - 0.5f * hs
            var y = line
            while (y > top) { y -= 0.05f * hs; feed(maxOf(y, top)) }
            repeat(6) { feed(top) }
            y = top
            val step = speed * hs * Synth.FRAME_NS / 1e9f
            var hit = false
            while (y < line) {
                y = minOf(line, y + step)
                // the true moment the fingertip reaches the press depth (tablePress = -0.10 hand sizes), interpolated in the frame
                if (!hit && y >= line - 0.10f * hs) {
                    hit = true
                    val over = (y - (line - 0.10f * hs)) / step
                    contacts += t - (over * Synth.FRAME_NS).toLong()
                }
                feed(y)
            }
            repeat(12) { feed(line) }
        }
        return frames to contacts
    }

    private class Result(val ons: List<Triple<Long, Int, Float>>, val offs: Int, val delaysMs: List<Double>)

    private fun replay(frames: List<HandFrame>, contacts: List<Long>, lookaheadMs: Float, scaleKeys: Boolean = false, key: MusicKey = MusicKey()): Result {
        val sink = TimedSink()
        val e = GestureEngine(sink).apply { minConfidence = 0f; this.key = key; setSmoothing(4.0 - 3.5 * 0.4, 8.0) }   // the app's default smoothing
        val k = KeysInstrument().also { it.lookaheadMs = lookaheadMs; it.scaleAware = scaleKeys }
        e.setInstrument(k)
        frames.forEachIndexed { i, f ->
            sink.now = f.tNanos
            if (i == 1) e.requestCalibration()
            e.process(f)
        }
        assertTrue("calibrated from the recording", k.isCalibrated)
        val delays = sink.ons.mapIndexed { i, on -> (on.first - contacts[i]) / 1e6 }
        return Result(sink.ons, sink.offs.size, delays)
    }

    @Test fun fixtureFileReplaysToThreeNotesOnThreeKeysWithRisingVelocity() {
        val text = javaClass.classLoader!!.getResource("air/three_taps.lm")!!.readText()
        val frames = LandmarkLog.parse(text)
        val contacts = Regex("contact_ns=(\\d+)").findAll(text).map { it.groupValues[1].toLong() }.toList()
        assertEquals(3, contacts.size)
        val r = replay(frames, contacts, lookaheadMs = 0f)
        assertEquals("one note per tap", 3, r.ons.size)
        val notes = r.ons.map { it.second }
        assertEquals("three different keys, left to right", notes.sorted(), notes)
        assertEquals(3, notes.toSet().size)
        val vel = r.ons.map { it.third }
        assertTrue("faster tap, louder: $vel", vel[0] < vel[1] && vel[1] < vel[2])
        // without compensation the note comes after the real contact: filter lag plus up to one frame
        r.delaysMs.forEach { assertTrue("onset ${it} ms after contact", it in 0.0..80.0) }
    }

    @Test fun recordingRoundTripsThroughTheTextFormat() {
        val (frames, _) = threeTaps()
        val back = LandmarkLog.parse(LandmarkLog.write(frames))
        assertEquals(frames.size, back.size)
        for (i in frames.indices) {
            assertEquals(frames[i].tNanos, back[i].tNanos)
            assertEquals(frames[i].hands.size, back[i].hands.size)
            for (j in frames[i].xy().indices) assertEquals(frames[i].xy()[j], back[i].xy()[j], 1e-4f)
        }
        // a frame with no hand survives too
        val empty = LandmarkLog.parse(LandmarkLog.write(listOf(HandFrame(5L, emptyList(), 0.75f))))
        assertEquals(0, empty[0].hands.size); assertEquals(0.75f, empty[0].aspect, 0f)
    }

    private fun HandFrame.xy() = hands.firstOrNull()?.xy ?: FloatArray(0)

    @Test fun latencyCompensationPlaysEarlierAndStillOnlyOncePerTap() {
        val (frames, contacts) = threeTaps()
        val rows = listOf(0f, 10f, 20f, 33f).map { la -> la to replay(frames, contacts, la) }
        val report = StringBuilder("lookahead_ms\tnotes\tmean_onset_after_contact_ms\tper_tap_ms\n")
        for ((la, r) in rows) {
            assertEquals("lookahead $la: one note per tap", 3, r.ons.size)
            assertEquals("lookahead $la: same keys", rows[0].second.ons.map { it.second }, r.ons.map { it.second })
            report.append(String.format(Locale.US, "%.0f\t%d\t%.1f\t%s\n", la, r.ons.size, r.delaysMs.average(), r.delaysMs.joinToString(",") { String.format(Locale.US, "%.1f", it) }))
        }
        val base = rows[0].second.delaysMs.average()
        val comp = rows.first { it.first == 20f }.second.delaysMs.average()
        assertTrue("20 ms lookahead wins time back: $base -> $comp", comp < base - 8.0)
        // never absurdly early: at most the lookahead plus a frame before the true contact
        rows.forEach { (la, r) -> r.delaysMs.forEach { assertTrue("lookahead $la: $it ms", it > -(la + 34.0)) } }
        File("build/reports/air").mkdirs()
        File("build/reports/air/latency_compensation.tsv").writeText(report.toString())
        println(report)
    }

    @Test fun compensationDoesNotTriggerOnJitterOrSlowLowering() {
        val rnd = Random(3)
        for (la in listOf(20f, 40f)) {
            val frames = ArrayList<HandFrame>(); var t = 0L
            fun feed(y: Float, noise: Float) { frames += HandFrame(t, listOf(Synth.hand(0.5f, 0.85f, Synth.tableTips(0.5f, line, y, rnd, noise))), 1f); t += Synth.FRAME_NS }
            repeat(56) { feed(line, 0.002f) }
            repeat(150) { feed(line, 0.012f) }                       // a shaky resting hand
            var y = line - 0.5f * hs                                   // a slow lowering (0.6 hand sizes per second)
            repeat(10) { feed(y, 0.002f) }
            while (y < line) { y = minOf(line, y + 0.6f * hs / 30f); feed(y, 0.002f) }
            val r = replay(frames, List(10) { 0L }, la)
            assertEquals("lookahead $la: nothing plays", 0, r.ons.size)
        }
    }

    @Test fun scaleKeysInRastPlayTheQuarterToneDegreesThroughTheProjectTuning() {
        val (frames, contacts) = threeTaps()
        val r = replay(frames, contacts, 20f, scaleKeys = true, key = MusicKey(0, ScaleType.MAQAM_RAST))
        val p = Project(id = "t", name = "t", scale = ScaleType.MAQAM_RAST)
        val tuning = p.tuning()
        // every key is a degree of Rast on C
        r.ons.forEach { assertTrue("${it.second} in Rast", ScaleType.MAQAM_RAST.contains(0, it.second)) }
        // the keyboard has E and B on it, and the engine plays them a quarter tone low (the project tuning)
        val k = KeysInstrument().apply { scaleAware = true }
        val notes = k.layout(MusicKey(0, ScaleType.MAQAM_RAST)).map { it.note }
        assertTrue(64 in notes && 71 in notes)
        assertTrue("E half-flat: ${tuning[4]}", tuning[4] in -60f..-35f)
        assertTrue("B half-flat: ${tuning[11]}", tuning[11] in -60f..-35f)
        assertEquals("E4½♭", studio.nigun.ui.screens.airKeyName(64, tuning, false))
    }

    @Test fun overlayShowsDownFingersAndAFadingHitFlash() {
        val (frames, contacts) = threeTaps()
        val sink = TimedSink()
        val e = GestureEngine(sink).apply { minConfidence = 0f }
        val k = KeysInstrument()
        e.setInstrument(k)
        var sawPlaying = false; var sawFlash = false; var sawFade = false
        frames.forEachIndexed { i, f ->
            sink.now = f.tNanos
            if (i == 1) e.requestCalibration()
            val s = e.process(f)
            val o = s.overlay as KeysOverlay
            if (o.down.any { it.finger == 1 && it.note >= 0 }) sawPlaying = true
            o.flashes.values.forEach { v -> if (v > 0.9f) sawFlash = true; if (v in 0.05f..0.5f) sawFade = true }
        }
        assertTrue("the striking index finger shows as down with its note", sawPlaying)
        assertTrue("the hit flashes", sawFlash)
        assertTrue("and fades", sawFade)
        assertEquals(3, sink.ons.size)
        assertTrue(contacts.size == 3)
    }

    /** Writes the fixture when it is missing (delete it to regenerate); the test above replays the committed file. */
    @Test fun writeFixtureWhenMissing() {
        if (File("src/test/resources/air/three_taps.lm").exists()) return
        val (frames, contacts) = threeTaps()
        val text = LandmarkLog.write(frames).replaceFirst("\n", "\n" + contacts.joinToString("") { "# contact_ns=$it\n" })
        File("src/test/resources/air/three_taps.lm").writeText(text)
    }
}
