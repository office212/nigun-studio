package studio.nigun.ui.perform

import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.abs
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import studio.nigun.arranger.ArrangerApi
import studio.nigun.arranger.ArrangerControllerImpl
import studio.nigun.audio.NativeEngine
import studio.nigun.model.ScaleType
import studio.nigun.ui.StudioHarness

/**
 * Round 6 acceptance, "a melody played without any setup; the accompanist detects maqam and tempo":
 * the whole app (PerformController's keyboard API, the same calls the Play screen's keyboards make ->
 * Accompanist -> Listener; the band in the engine, audio rendered by the host build). The player is
 * scripted (notes at their times, beat one accented, a few ms of human timing jitter), the screen's
 * frame loop is simulated (a tick every 16.7 ms), audio is rendered in 5 ms blocks.
 *
 * Five cases, all from a fresh project (C major, piano, no band): Bayati on D at 96 with E half-flat
 * from the quarter-tone button; Hijaz on D at 120 on an oud; a major Hasidic tune at 140; Rast on C at
 * 100 from the 24-tone keyboard; a free taqsim in Saba on D. Each: the maqam / tonic exact, the tempo
 * within 3 %, the band (Start on the card) starting on the player's bar line (error < 40 ms); the
 * taqsim: the drone on the detected tonic and the qanun answering 300-700 ms after each phrase, never
 * while the player plays. Demos: docs/audio/r6/listener-starts-band.mp3, taqsim-with-companion.mp3.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ListenerPlayTest {
    private lateinit var h: StudioHarness
    private val perform get() = h.vm.perform
    private val ls get() = perform.listen
    private val arr get() = h.vm.arranger as ArrangerControllerImpl

    @Before fun setUp() {
        h = StudioHarness()
        studio.nigun.ui.theme.LiveUi.enabled = false
        ls.enabled = true; ls.auto = false; ls.answers = true
        ls.runner = { it() }
    }

    @After fun cleanUp() {
        if (::h.isInitialized) {
            perform.endTaqsim()
            ls.auto = false
            NativeEngine.nativeArrCommand(ArrangerApi.CMD_STOP, 0, 0)
            NativeEngine.nativeArrCommand(ArrangerApi.CMD_TUNE_CLEAR, 0, 0)
            NativeEngine.nativeLive(NativeEngine.LIVE_ALL_OFF, 0, 0, 0f)
            h.render(0.1)
            h.vm.audio.stop()
        }
        studio.nigun.ui.theme.LiveUi.enabled = true
    }

    private fun state(): IntArray = IntArray(16).also { NativeEngine.nativeArrState(it) }

    /** the scripted player and the screen's frame loop on one simulated clock */
    private inner class Sim(val record: Boolean = false) {
        var now = 0.0
        private var nextFrame = 0.0
        val L = ArrayList<Float>(); val R = ArrayList<Float>()
        var bandStartAt = -1.0
        val beatTimes = ArrayList<Pair<Double, Int>>()   // band beat changes: time, beat in bar
        private var lastBeatKey = -1
        /** player note-on/off times (ms) and the companion slot's level per 5 ms block */
        val playerOn = ArrayList<Pair<Double, Double>>()   // on, off
        val companion = ArrayList<Pair<Double, Float>>()
        val meters = FloatArray(64 * 3 + 7)
        private var rng = java.util.Random(7)
        init { perform.clock = { now.toLong() } }

        fun advance(ms: Double) {
            val end = now + ms
            while (now + 5.0 <= end + 1e-6) {
                val blockStart = now
                val (l, r) = h.render(0.005, 240)
                if (record) { l.forEach { L += it }; r.forEach { R += it } }
                now += 5.0
                NativeEngine.nativeMeters(meters)
                companion += now to maxOf(meters[Accompanist.COMPANION_SLOT * 3], meters[Accompanist.COMPANION_SLOT * 3 + 1])
                val st = state()
                if (st[ArrangerApi.ST_RUNNING] == 1) {
                    if (bandStartAt < 0) bandStartAt = blockStart
                    val key = st[ArrangerApi.ST_BAR] * 16 + st[ArrangerApi.ST_BEAT]
                    if (key != lastBeatKey) { lastBeatKey = key; beatTimes += blockStart to st[ArrangerApi.ST_BEAT] }
                }
                if (now >= nextFrame) { perform.listenTick(); h.idle(); nextFrame += 1000.0 / 60 }
            }
        }
        fun jitter() = (rng.nextGaussian() * 6).coerceIn(-12.0, 12.0)
        fun down(n: Int, v: Float, melody: Boolean = false) { if (melody) perform.melodyKeyDown(n, v) else perform.keyDown(n, v); playerOn += now to -1.0 }
        fun up(n: Int, melody: Boolean = false) { if (melody) perform.melodyKeyUp(n) else perform.keyUp(n); playerOn[playerOn.size - 1] = playerOn.last().first to now }
    }

    private class N(val note: Int, val beats: Double, val vel: Float = 0.6f)
    private val REST = -1

    /**
     * Plays [bars] (each note on its exact beat plus jitter) at [bpm] from [sim.now]; returns the player's
     * bar lines (ms). [q] maps a note to the 24-tone keyboard (a quarter-tone step) when set.
     */
    private fun Sim.play(bpm: Double, notes: List<N>, q: Boolean = false, firstBarAt: Double = now, onBar: () -> Unit = {}): List<Double> {
        val beat = 60000.0 / bpm
        var pos = 0.0
        val bars = ArrayList<Double>()
        for (n in notes) {
            if (pos % 4.0 < 1e-6) { bars += firstBarAt + pos * beat; onBar() }
            val at = firstBarAt + pos * beat + (if (n.note == REST) 0.0 else jitter())
            if (at > now) advance(at - now)
            if (n.note != REST) {
                val key = if (q) perform.quarterStepNote(n.note) else n.note
                down(key, n.vel, melody = q)
                advance(n.beats * beat * 0.85)
                up(key, melody = q)
            }
            pos += n.beats
        }
        val end = firstBarAt + pos * beat
        if (end > now) advance(end - now)
        return bars
    }

    /** beat one accented, the rest at [v] */
    private fun bar(vararg nb: Pair<Int, Double>, v: Float = 0.6f): List<N> {
        var pos = 0.0
        return nb.map { (n, b) -> N(n, b, if (pos % 1.0 < 1e-6 && pos.toInt() % 4 == 0) 0.88f else if (pos % 1.0 < 1e-6) v + 0.06f else v).also { pos += b } }
    }

    data class Case(val name: String, val expectScale: ScaleType, val expectRoot: Int, val bpm: Double, val heard: String, val confidence: Float,
                    val detectedBpm: Float, val style: String?, val startErrMs: Double, val beatErrMs: Double, val bandBeatDriftMs: Double, val note: String = "")
    private val cases = ArrayList<Case>()

    /** Plays the melody (repeated) until the card offers a band, presses its Start, and measures the start against the player's bar lines. */
    private fun bandCase(name: String, expect: ScaleType, root: Int, bpm: Double, melody: List<N>, q: Boolean = false, setup: () -> Unit = {}, sim: Sim = Sim(), accept: Boolean = true): Case {
        setup()
        sim.advance(370.0)
        val origin = sim.now
        val beat = 60000.0 / bpm
        val barMs = 4 * beat
        val bars = ArrayList<Double>()
        var rounds = 0
        var suggestedAt = -1.0
        var accepted = false
        // keep playing the tune (as a player would) until the band has played two bars with it
        while (rounds < 6) {
            val start = origin + bars.size * barMs
            val beatsLen = melody.sumOf { it.beats }
            // the bars this round, and the card checked at every bar line
            if (beatsLen % 4.0 != 0.0) error("whole bars please")
            val b = sim.play(bpm, melody, q, firstBarAt = start) {
                // the player sees the card and taps Start (at a bar line, a beat's thought later it is still the same tap)
                if (ls.suggestion != null && suggestedAt < 0) suggestedAt = sim.now
                if (ls.suggestion != null && accept && !accepted) { ls.accept(); accepted = true }
            }
            bars += b
            rounds++
            if (sim.bandStartAt > 0 && sim.now - sim.bandStartAt > 2 * barMs) break
        }
        val k = ls.listener.key
        val pulse = ls.listener.pulse
        val stl = ls.lastStart
        val startErr = if (sim.bandStartAt > 0) sim.bandStartAt - bars.minBy { abs(it - sim.bandStartAt) } else Double.NaN
        // every band beat against the player's beat grid (bar lines + k beats)
        val grid = bars.flatMap { b -> (0 until 4).map { b + it * beat } }
        val drift = sim.beatTimes.take(12).map { (t, _) -> grid.minOf { abs(it - t) } }
        val beatErr = if (sim.bandStartAt > 0) grid.minOf { abs(it - sim.bandStartAt) } else Double.NaN
        val c = Case(name, expect, root, bpm, k?.let { "${it.scale} on ${studio.nigun.model.NOTE_NAMES_SHARP[it.root]}" } ?: "-", k?.confidence ?: 0f,
            pulse?.bpm ?: 0f, stl?.styleId, startErr, beatErr, drift.maxOrNull() ?: Double.NaN,
            "card after %.1f s (%d bars); predicted bar line %+.1f ms off the player's; estimate %.1f ms; prepare %.1f ms, start %.2f ms (JVM); retune waits %d; modulations %s; tempo changes %s".format(
                (suggestedAt - origin) / 1000, ((suggestedAt - origin) / barMs).toInt(), stl?.let { st -> st.targetMs - bars.minBy { abs(it - st.targetMs) } } ?: Double.NaN,
                ls.listener.lastComputeMs, stl?.prepareMs ?: 0.0, stl?.workMs ?: 0.0, stl?.retuneDelayedBars ?: 0, ls.modulations, ls.tempoChanges))
        cases += c
        println("  $c")
        return c
    }

    private fun check(c: Case, bandScaleOk: (ScaleType) -> Boolean = { it == c.expectScale }) {
        val k = ls.listener.key
        assertNotNull("${c.name}: a maqam was heard", k)
        assertTrue("${c.name}: heard ${k!!.scale} (expected ${c.expectScale})", bandScaleOk(k.scale))
        assertEquals("${c.name}: tonic", c.expectRoot, k.root)
        assertEquals("${c.name}: tempo within 3 %", c.bpm, c.detectedBpm.toDouble(), c.bpm * 0.03)
        assertTrue("${c.name}: the band started", ls.lastStart != null)
        assertTrue("${c.name}: on the player's bar line (${c.startErrMs} ms)", abs(c.startErrMs) < 40)
        assertTrue("${c.name}: the band's beats stay on the player's (${c.bandBeatDriftMs} ms)", c.bandBeatDriftMs < 40)
        assertEquals("${c.name}: the project follows the key", c.expectRoot, h.project.keyRoot)
    }

    // ------------------------------------------------------------------ the melodies
    private val D = 62
    private fun bayati(): List<N> = bar(62 to 1.0, 64 to 0.5, 65 to 0.5, 67 to 1.0, 65 to 0.5, 64 to 0.5) + bar(62 to 2.0, REST to 1.0, 57 to 1.0) +
        bar(62 to 1.0, 65 to 1.0, 64 to 0.5, 65 to 0.5, 67 to 1.0) + bar(69 to 2.0, 67 to 1.0, 65 to 1.0) +
        bar(64 to 1.0, 65 to 0.5, 67 to 0.5, 65 to 1.0, 64 to 1.0) + bar(62 to 3.0, REST to 1.0) +
        bar(69 to 1.0, 70 to 0.5, 69 to 0.5, 67 to 1.0, 65 to 1.0) + bar(64 to 1.0, 65 to 0.5, 64 to 0.5, 62 to 2.0)
    private fun hijaz(): List<N> = bar(62 to 1.0, 63 to 0.5, 66 to 0.5, 67 to 1.0, 69 to 1.0) + bar(70 to 0.5, 69 to 0.5, 67 to 0.5, 66 to 0.5, 67 to 2.0) +
        bar(69 to 1.0, 70 to 0.5, 72 to 0.5, 70 to 1.0, 69 to 1.0) + bar(67 to 0.5, 66 to 0.5, 63 to 0.5, 66 to 0.5, 62 to 2.0) +
        bar(62 to 0.5, 63 to 0.5, 66 to 0.5, 67 to 0.5, 69 to 1.0, 67 to 1.0) + bar(66 to 0.5, 63 to 0.5, 62 to 1.0, REST to 2.0)  +
        bar(69 to 1.0, 67 to 0.5, 66 to 0.5, 63 to 1.0, 66 to 1.0) + bar(62 to 3.0, REST to 1.0)
    private fun hasidicMajor(): List<N> = bar(65 to 0.5, 69 to 0.5, 72 to 0.5, 69 to 0.5, 70 to 0.5, 69 to 0.5, 67 to 0.5, 65 to 0.5) + bar(67 to 1.0, 70 to 1.0, 69 to 2.0) +
        bar(72 to 0.5, 74 to 0.5, 72 to 0.5, 70 to 0.5, 69 to 0.5, 67 to 0.5, 65 to 0.5, 64 to 0.5) + bar(65 to 1.0, 67 to 1.0, 65 to 2.0) +
        bar(69 to 0.5, 70 to 0.5, 72 to 1.0, 72 to 0.5, 74 to 0.5, 72 to 1.0) + bar(70 to 0.5, 69 to 0.5, 67 to 0.5, 69 to 0.5, 70 to 2.0) +
        bar(69 to 0.5, 67 to 0.5, 65 to 0.5, 67 to 0.5, 69 to 1.0, 64 to 1.0) + bar(65 to 3.0, REST to 1.0)
    /** Rast on C on the 24-tone keyboard: quarter-tone steps (note x 2, +1 for the quarter above) */
    private fun rast(): List<N> {
        val C = 120; val Dq = 124; val E = 127; val F = 130; val G = 134; val A = 138; val B = 141; val Bb = 140; val C5 = 144
        return bar(C to 1.0, Dq to 0.5, E to 0.5, F to 1.0, G to 1.0) + bar(A to 0.5, G to 0.5, F to 0.5, E to 0.5, Dq to 2.0) +
            bar(E to 1.0, F to 0.5, G to 0.5, A to 1.0, B to 0.5, C5 to 0.5) + bar(C5 to 1.0, Bb to 0.5, A to 0.5, G to 2.0) +
            bar(G to 1.0, A to 0.5, G to 0.5, F to 1.0, E to 1.0) + bar(Dq to 1.0, E to 0.5, Dq to 0.5, C to 2.0) +
            bar(G to 0.5, F to 0.5, E to 0.5, F to 0.5, G to 1.0, E to 1.0) + bar(C to 3.0, REST to 1.0)
    }

    @Test fun bayatiOnD96FromTheQuarterToneButton() {
        val c = bandCase("Bayati on D, 96 BPM (E half-flat from the button)", ScaleType.MAQAM_BAYATI, 2, 96.0, bayati(), setup = { perform.setQuarterTone(4, -1) })
        check(c)
        assertEquals("the takht", true, arr.style?.id?.startsWith("takht.classic"))
        assertTrue("Bayati's E half-flat in the project", h.project.tuning()[4] < -40f)
    }

    @Test fun hijazOnD120OnAnOud() {
        val c = bandCase("Hijaz on D, 120 BPM (oud)", ScaleType.MAQAM_HIJAZ, 2, 120.0, hijaz(), setup = { perform.setMelodyPreset("world.oud") })
        check(c)
    }

    @Test fun majorHasidicTune140() {
        val c = bandCase("Major Hasidic tune in F, 140 BPM (piano)", ScaleType.MAJOR, 5, 140.0, hasidicMajor())
        check(c)
        assertEquals("hasidic.wedding", arr.style?.id)
        assertNotNull("the listener chooses the chords", arr.ui.value.chord)
    }

    @Test fun rastOnC100OnThe24ToneKeyboard() {
        val c = bandCase("Rast on C, 100 BPM (24-tone keyboard)", ScaleType.MAQAM_RAST, 0, 100.0, rast(), q = true)
        check(c)
    }

    /** a scripted free taqsim: notes with their lengths in ms (REST = silence) */
    private fun Sim.taqsim(vararg nm: Pair<Int, Int>, vel: Float = 0.65f) {
        for ((n, ms) in nm) {
            if (n == REST) { advance(ms.toDouble()); continue }
            down(n, vel)
            advance(ms * 0.9)
            up(n)
            advance(ms * 0.1)
        }
    }

    private fun sabaPhrases(sim: Sim) {
        val E = 64; val F = 65; val Gb = 66; val A = 69; val Bb = 70; val C = 72
        sim.taqsim(D to 900, E to 350, F to 600, Gb to 1300, F to 400, E to 300, D to 1500, REST to 1300)
        sim.taqsim(F to 500, Gb to 420, A to 700, Bb to 350, A to 300, Gb to 1100, F to 380, E to 300, D to 1800, REST to 1400)
        sim.taqsim(D to 450, E to 380, F to 430, Gb to 950, F to 320, E to 1400, REST to 1500)
        sim.taqsim(A to 700, Bb to 300, C to 500, Bb to 350, A to 900, Gb to 600, F to 300, E to 400, D to 2000, REST to 1600)
    }

    @Test fun sabaTaqsimInFreeTime() {
        perform.setQuarterTone(4, -1)
        val sim = Sim()
        sim.advance(300.0)
        sabaPhrases(sim)
        val k = ls.listener.key
        println("  Saba taqsim: heard ${k?.scale} on ${k?.root} (confidence %.2f), pulse %s, free %s; card %s".format(k?.confidence ?: 0f,
            ls.listener.pulse?.let { "%.1f BPM conf %.2f".format(it.bpm, it.confidence) }, ls.heardFree, ls.suggestion))
        assertEquals(ScaleType.MAQAM_SABA, k?.scale)
        assertEquals(2, k?.root)
        assertEquals("a taqsim is offered (free time)", Accompanist.Kind.TAQSIM, ls.suggestion?.kind)
        ls.accept()
        sim.advance(50.0)
        assertTrue("the free taqsim runs", perform.taqsim != null)
        assertEquals("taqsim.saba", arr.style?.id)
        assertEquals(3, state()[ArrangerApi.ST_RUNNING])
        assertEquals("the drone on the detected tonic D", 2, state()[ArrangerApi.ST_CHORD] and 15)
        ls.answerLog.clear(); sim.playerOn.clear()
        sabaPhrases(sim)
        checkAnswers(sim, "Saba")
    }

    private fun checkAnswers(sim: Sim, name: String) {
        val log = ls.answerLog
        println("  $name answers: " + log.joinToString { "%s +%d ms (%.1f s, %s%s)".format(it.kind, it.startMs - it.phraseEndMs, (it.endMs - it.startMs) / 1000.0, it.notes.joinToString(" ") { n -> studio.nigun.model.noteName(n) }, if (it.cut) ", cut" else "") })
        assertTrue("$name: every phrase answered (${log.size})", log.size >= 3)
        for (a in log) assertTrue("$name: the answer starts 300-700 ms after the phrase (${a.startMs - a.phraseEndMs})", a.startMs - a.phraseEndMs in 300..700)
        // the qanun never starts while the player holds a note, and fades out the moment they play (the engine's
        // fader smoothing, a 21 ms time constant): its level 30 ms and 100 ms into every player note
        val peak = sim.companion.maxOf { it.second }
        var worst = 0f; var worst30 = 0f
        for ((on, off) in sim.playerOn) {
            val end = if (off > 0) off else on + 300
            sim.companion.filter { it.first >= on + 100 && it.first <= end }.maxOfOrNull { it.second }?.let { worst = maxOf(worst, it) }
            sim.companion.filter { it.first >= on + 30 && it.first <= end }.maxOfOrNull { it.second }?.let { worst30 = maxOf(worst30, it) }
            for (a in log) assertTrue("$name: no answer starts while the player plays", a.startMs !in on.toLong()..(if (off > 0) off.toLong() else on.toLong()))
        }
        println("  $name: qanun peak %.3f; its highest level 30 ms into any player note %.1f dB under its peak, 100 ms in %.1f dB".format(peak,
            20 * kotlin.math.log10(maxOf(worst30, 1e-6f) / peak), 20 * kotlin.math.log10(maxOf(worst, 1e-6f) / peak)))
        assertTrue("$name: the qanun sounded", peak > 1e-3)
        assertTrue("$name: silent (-40 dB) while the player plays", worst < peak * 0.01f)
    }

    @Test fun answerStopsTheMomentThePlayerPlaysAgain() {
        // a taqsim from the scene (Listen off): the answers still come, and a note in the middle of one cuts it
        ls.enabled = false
        perform.applyScene(Scenes.builtIn.first { it.id == "scene.taqsim_oud" })
        h.idle()
        val sim = Sim()
        sim.advance(300.0)
        sim.taqsim(62 to 600, 64 to 400, 65 to 500, 67 to 1200, 65 to 400, 64 to 300, 62 to 900, REST to 700)
        assertEquals("answering", 1, ls.answerLog.size)
        val a = ls.answerLog.first()
        sim.taqsim(69 to 800)
        assertTrue("cut by the player's note", a.cut)
        val after = sim.companion.filter { it.first > sim.playerOn.last().first + 100 && it.first < sim.playerOn.last().first + 700 }.maxOf { it.second }
        val peak = sim.companion.maxOf { it.second }
        println("  answer cut %d ms after it started; the qanun %.1f dB under its peak from 100 ms after the player's note".format(a.endMs - a.startMs, 20 * kotlin.math.log10(maxOf(after, 1e-6f) / peak)))
        assertTrue(after < peak * 0.01f)
    }

    // ------------------------------------------------------------------ the demos
    private fun write(sim: Sim, name: String) {
        val dir = File("../docs/audio/r6").apply { mkdirs() }
        val wav = File(h.app.cacheDir, "$name.wav")
        val n = sim.L.size
        val bb = ByteBuffer.allocate(44 + n * 4).order(ByteOrder.LITTLE_ENDIAN)
        bb.put("RIFF".toByteArray()).putInt(36 + n * 4).put("WAVE".toByteArray()).put("fmt ".toByteArray()).putInt(16)
            .putShort(1).putShort(2).putInt(48000).putInt(48000 * 4).putShort(4).putShort(16).put("data".toByteArray()).putInt(n * 4)
        for (i in 0 until n) { bb.putShort((sim.L[i].coerceIn(-1f, 1f) * 32767).toInt().toShort()); bb.putShort((sim.R[i].coerceIn(-1f, 1f) * 32767).toInt().toShort()) }
        wav.writeBytes(bb.array())
        val mp3 = File(dir, "$name.mp3")
        val ok = runCatching { ProcessBuilder("ffmpeg", "-v", "error", "-y", "-i", wav.path, "-c:a", "libmp3lame", "-b:a", "160k", "-map_metadata", "-1", mp3.path)
            .redirectErrorStream(true).start().waitFor() }.getOrDefault(-1)
        println("  $name: %.1f s -> %s".format(n / 48000.0, if (ok == 0) mp3.path else "ffmpeg failed"))
    }

    @Test fun demoListenerStartsTheBand() {
        // Bayati on D at 96 on the Arabic violin, "Start by itself" on: the takht comes in on a bar line, follows, ends with the player
        ls.auto = true
        perform.setMelodyPreset("violin.arabic.tarab")
        perform.setQuarterTone(4, -1)
        val sim = Sim(record = true)
        sim.advance(400.0)
        val beat = 60000.0 / 96
        var at = sim.now
        repeat(4) { sim.play(96.0, bayati(), firstBarAt = at); at += 8 * 4 * beat }
        sim.advance(7 * 4 * beat)
        val stl = ls.lastStart
        println("  demo: band ${stl?.styleId} started at %.2f s (%s on %d, %d BPM); %d modulations; running now %d".format(
            ((stl?.atMs ?: 0L) - 400) / 1000.0, stl?.scale, stl?.root, stl?.bpm, ls.modulations.size, state()[ArrangerApi.ST_RUNNING]))
        assertNotNull(stl)
        assertEquals("the band ended with the player (stopped on the tonic)", 0, state()[ArrangerApi.ST_RUNNING])
        write(sim, "listener-starts-band")
    }

    @Test fun demoTaqsimWithCompanion() {
        // a taqsim in Bayati on D on the oud, nothing set up, "Start by itself" on: the listener hears free time,
        // starts the drone, and the qanun answers each phrase
        ls.auto = true
        perform.setMelodyPreset("world.oud")
        perform.setQuarterTone(4, -1)
        val sim = Sim(record = true)
        sim.advance(300.0)
        val E = 64; val F = 65; val G = 67; val A = 69; val Bb = 70; val C = 72; val Dh = 74
        sim.taqsim(D to 1100, E to 380, F to 520, G to 900, F to 360, E to 300, D to 1600, REST to 1200)
        sim.taqsim(57 to 500, D to 400, E to 380, F to 700, E to 330, D to 1500, REST to 1300)
        sim.taqsim(F to 450, G to 420, A to 1100, Bb to 340, A to 380, G to 700, F to 340, E to 1300, REST to 1400)
        assertTrue("the taqsim started by itself", perform.taqsim != null)
        sim.taqsim(G to 500, A to 450, Bb to 400, C to 900, Dh to 1500, C to 350, Bb to 330, A to 1200, REST to 1500)
        sim.taqsim(A to 450, G to 380, F to 380, G to 900, F to 330, E to 330, D to 2200, REST to 1500)
        sim.taqsim(E to 380, F to 400, G to 380, A to 380, G to 330, F to 330, E to 600, D to 2400, REST to 3000)
        println("  demo taqsim: drone %s; answers %d".format(state()[ArrangerApi.ST_CHORD] and 15, ls.answerLog.size))
        checkAnswers(sim, "Bayati demo")
        write(sim, "taqsim-with-companion")
    }
}
