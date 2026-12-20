package studio.nigun.ui.perform

import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.log2
import kotlin.math.pow
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import studio.nigun.arranger.ArrangerApi
import studio.nigun.arranger.ArrangerControllerImpl
import studio.nigun.arranger.Chord
import studio.nigun.arranger.ChordType
import studio.nigun.audio.NativeEngine
import studio.nigun.audio.TrackParam
import studio.nigun.model.ScaleType
import studio.nigun.model.scaleMask
import studio.nigun.ui.StudioHarness
import studio.nigun.ui.StudioHarness.Companion.rms
import studio.nigun.ui.StudioHarness.Companion.tone

/**
 * Round 6, "a band that breathes" and "maqamat in the hands", through the whole app (Play screen
 * controller -> engine -> instruments -> hall), the player scripted as key presses at their times:
 *
 * - [bridgeNotesInTheNewTuning]: a modulation Hijaz -> Bayati on D while the muwashshah plays; the band
 *   muted but the qanun; the bridge's E half-flat measured in the audio after the bar line, the pivot
 *   before it; the audio never silent through the transition;
 * - [demos]: docs/audio/r6/hasidic-wedding.mp3, dabke.mp3, takht.mp3: each a scripted melody that
 *   starts quiet, gains energy (the band lifts by itself), ends phrases (the band answers), runs, and
 *   ends with the style's own ending; the takht also modulates and comes home. The band's state per
 *   bar (energy, variation, answers, transition) is printed.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class BandBreathesDemoTest {
    @After fun cleanUp() {
        if (::h.isInitialized) {
            NativeEngine.nativeArrCommand(ArrangerApi.CMD_STOP, 0, 0)
            NativeEngine.nativeArrCommand(ArrangerApi.CMD_TUNE_CLEAR, 0, 0)
            NativeEngine.nativeLive(NativeEngine.LIVE_ALL_OFF, 0, 0, 0f)
            muteBand(false)
            h.render(0.1)
            h.vm.audio.stop()
        }
        studio.nigun.ui.theme.LiveUi.enabled = true
    }
    private lateinit var h: StudioHarness
    private val perform get() = h.vm.perform
    private val arr get() = h.vm.arranger as ArrangerControllerImpl

    @Before fun setUp() {
        h = StudioHarness()
        studio.nigun.ui.theme.LiveUi.enabled = false
    }

    private fun state(): IntArray = IntArray(16).also { NativeEngine.nativeArrState(it) }
    private fun muteBand(on: Boolean, except: Int = -1) {
        for (i in 0 until ArrangerApi.MAX_PARTS) NativeEngine.nativeSetTrackParam(ArrangerApi.FIRST_SLOT + i, TrackParam.MUTE.id, if (on && i != except) 1f else 0f)
    }
    private fun pitch(x: FloatArray, expect: Double): Double = (-160..160).map { expect * 2.0.pow(it / 2400.0) }.maxBy { f -> tone(x, f) + 0.5 * tone(x, 2 * f) }
    private fun cents(hz: Double, ref: Double) = 1200 * log2(hz / ref)

    @Test fun bridgeNotesInTheNewTuning() {
        perform.applyScene(Scenes.builtIn.first { it.id == "scene.muwashshah" })
        h.idle(); h.render(1.0)
        assertEquals(ScaleType.MAQAM_HIJAZ, h.project.scale)
        val qanun = arr.style!!.parts.indexOfFirst { it.listen == studio.nigun.arranger.Listen.FOLLOW }
        assertTrue("the takht has a listening qanun", qanun >= 0)
        // to the start of a bar, then modulate: the bridge has the whole bar before the landing
        val bar0 = state()[ArrangerApi.ST_BAR]
        while (state()[ArrangerApi.ST_BAR] == bar0) h.render(0.01)
        muteBand(true, except = qanun)
        assertTrue(perform.modulate("bayati"))
        val plan = arr.lastBridge!!
        println("  bridge Hijaz -> Bayati on D: pivot pc ${plan.pivot}; " + plan.notes.joinToString { "${if (it.bass) "bass " else ""}${it.pc}@${it.off16}/${it.len16}" })
        val out = ArrayList<Float>()
        val barStart = state()[ArrangerApi.ST_BAR]
        var landed = -1
        var transitionFrames = 0
        while (out.size < 48000 * 6) {
            val (l, _) = h.render(0.01)
            l.forEach { out += it }
            val st = state()
            if (st[ArrangerApi.ST_TRANSITION] == 1) transitionFrames += l.size
            if (landed < 0 && st[ArrangerApi.ST_BAR] != barStart) landed = out.size - l.size
            if (landed >= 0 && out.size > landed + 48000 * 3) break
        }
        assertTrue("landed", landed > 0)
        arr.refreshState(); h.idle()
        assertEquals(ScaleType.MAQAM_BAYATI, h.project.scale)
        val x = out.toFloatArray()
        val tempo = 104.0
        val e16 = (60.0 / tempo / 4 * 48000).toInt()
        // the notes after the bar line: D (0), E half-flat (2), F (4), E half-flat (6), D held (8): 16ths from the landing
        fun window(off16: Int) = x.copyOfRange(landed + off16 * e16 + 2400, landed + (off16 + 2) * e16 - 600)
        // the references: Bayati's own tuning in the project now (E half-flat, F as the school tunes it)
        val tun = h.project.tuning()
        println("  Bayati on D in the project: E %+.1f c, F %+.1f c".format(tun[4], tun[5]))
        val eRef = 659.2551 * 2.0.pow(tun[4] / 1200.0)
        val fRef = 698.4565 * 2.0.pow(tun[5] / 1200.0)
        assertTrue("E is a half-flat in Bayati", tun[4] < -40f)
        val e1 = pitch(window(2), eRef); val e2 = pitch(window(6), eRef)
        val f = pitch(window(4), fRef)
        val d0 = pitch(x.copyOfRange(landed - 4 * e16 + 2400, landed - 600), 587.3295)
        println("  pivot D before the bar line: %+.1f c; after it, from Bayati's tuning: E half-flat %+.1f c / %+.1f c, F %+.1f c".format(
            cents(d0, 587.3295), cents(e1, eRef), cents(e2, eRef), cents(f, fRef)))
        assertEquals("pivot D in tune", 0.0, cents(d0, 587.3295), 6.0)
        assertEquals("E half-flat of Bayati (1)", 0.0, cents(e1, eRef), 6.0)
        assertEquals("E half-flat of Bayati (2)", 0.0, cents(e2, eRef), 6.0)
        assertEquals("F of Bayati", 0.0, cents(f, fRef), 6.0)
        val ms = transitionFrames / 48.0
        val pre = -plan.melody.minOf { it.off16 } / 4.0; val post = plan.melody.maxOf { it.off16 + it.len16 } / 4.0
        println("  transition: the band's transition state %.0f ms from the press (%.2f bars at %.0f BPM); the bridge itself %.1f beats before the bar line + %.1f after (%.0f ms)".format(
            ms, ms / 1000 / (4 * 60.0 / tempo), tempo, pre, post, (pre + post) * 60000 / tempo))
        // the qanun alone (everything else muted) is never silent from the first bridge note to the held tonic
        val from = landed - 8 * e16 + 1200; val to = landed + 10 * e16
        val windows = (from until to step 960).map { rms(x, it, it + 960) }
        println("  qanun alone through the bridge: min 20 ms rms %.4f".format(windows.min()))
        assertTrue("the bridge is continuous", windows.all { it > 2e-4 })
        muteBand(false)
    }

    // ------------------------------------------------------------------ the demos

    /** A scripted player: notes as (scale degree or REST, beats, velocity); degrees in the project's maqam/scale now. */
    private class Seg(val deg: Int, val beats: Double, val vel: Float)
    private val REST = Int.MIN_VALUE

    private inner class Session(val name: String, val tempo: Double) {
        val L = ArrayList<Float>(); val R = ArrayList<Float>()
        var t = 0.0   // seconds rendered
        val bars = ArrayList<String>()
        var lastBar = -1
        val beatS get() = 60.0 / tempo
        fun renderTo(sec: Double) {
            while (t + 0.01 <= sec + 1e-9) {
                val (l, r) = h.render(0.01)
                l.forEach { L += it }; r.forEach { R += it }
                t += 0.01
                val st = state()
                if (st[ArrangerApi.ST_RUNNING] == 1 && st[ArrangerApi.ST_BAR] != lastBar) {
                    lastBar = st[ArrangerApi.ST_BAR]
                    bars += String.format("%6.1f s bar %3d  energy %.2f  variation %s  lift %+d  answers %2d%s%s", t, lastBar, st[ArrangerApi.ST_ENERGY] / 1000.0,
                        "ABCD"[st[ArrangerApi.ST_VARIATION].coerceIn(0, 3)], st[ArrangerApi.ST_LIFT] - 4, st[ArrangerApi.ST_ANSWERS],
                        if (st[ArrangerApi.ST_TRANSITION] == 1) "  TRANSITION" else "", if (st[ArrangerApi.ST_RUN] == 1) "  run" else "")
                }
            }
        }
        /** degree [deg] of the project's scale now (mask bits from the tonic), the tonic near middle D */
        fun note(deg: Int): Int {
            val p = h.project
            val mask = p.scaleMask()
            val iv = (0 until 12).filter { (mask shr it) and 1 == 1 }
            val o = Math.floorDiv(deg, iv.size); val d = Math.floorMod(deg, iv.size)
            val tonic = 60 + p.keyRoot - (if (p.keyRoot > 6) 12 else 0)
            return tonic + 12 * o + iv[d]
        }
        fun play(segs: List<Seg>) {
            for (s in segs) {
                val len = s.beats * beatS
                if (s.deg == REST) { renderTo(t + len); continue }
                val n = note(s.deg)
                perform.keyDown(n, s.vel)
                renderTo(t + len * 0.9)
                perform.keyUp(n)
                renderTo(t + len * 0.1)
            }
        }
        fun write(): File {
            val dir = File("../docs/audio/r6").apply { mkdirs() }
            val wav = File(h.app.cacheDir, "$name.wav")
            val n = L.size
            val bb = ByteBuffer.allocate(44 + n * 4).order(ByteOrder.LITTLE_ENDIAN)
            bb.put("RIFF".toByteArray()).putInt(36 + n * 4).put("WAVE".toByteArray()).put("fmt ".toByteArray()).putInt(16)
                .putShort(1).putShort(2).putInt(48000).putInt(48000 * 4).putShort(4).putShort(16).put("data".toByteArray()).putInt(n * 4)
            for (i in 0 until n) {
                bb.putShort((L[i].coerceIn(-1f, 1f) * 32767).toInt().toShort()); bb.putShort((R[i].coerceIn(-1f, 1f) * 32767).toInt().toShort())
            }
            wav.writeBytes(bb.array())
            val mp3 = File(dir, "$name.mp3")
            val ok = runCatching { ProcessBuilder("ffmpeg", "-v", "error", "-y", "-i", wav.path, "-c:a", "libmp3lame", "-b:a", "160k", "-map_metadata", "-1", mp3.path)
                .redirectErrorStream(true).start().waitFor() }.getOrDefault(-1)
            println("  $name: %.1f s -> %s".format(n / 48000.0, if (ok == 0) mp3.path else "ffmpeg failed"))
            return mp3
        }
        fun report() { println("  ---- $name"); bars.forEach { println("  $it") } }
    }

    private fun phrase(vel: Float, vararg dl: Pair<Int, Double>) = dl.map { (d, b) -> Seg(d, b, vel) }
    private fun eighths(vel: Float, vararg d: Int) = d.map { Seg(it, 0.5, vel) }
    private fun sixteenths(vel: Float, vararg d: Int) = d.map { Seg(it, 0.25, vel) }
    private fun rest(b: Double) = listOf(Seg(REST, b, 0f))

    private fun endAndTail(s: Session, finalDeg: Int, vel: Float) {
        perform.stop(ending = true)
        val n = s.note(finalDeg)
        perform.keyDown(n, vel)
        var guard = 0
        while (state()[ArrangerApi.ST_RUNNING] != 0 && guard++ < 2000) s.renderTo(s.t + 0.01)
        perform.keyUp(n)
        s.renderTo(s.t + 2.5)
    }

    private fun checks(s: Session, minAnswers: Int) {
        s.report()
        val st = state()
        val energies = s.bars.map { it.substringAfter("energy ").substringBefore(" ").toDouble() }
        val lifts = s.bars.map { it.substringAfter("lift ").substringBefore(" ").toInt() }
        println("  ${s.name}: energy %.2f..%.2f, lift %d..%d, answers %d".format(energies.min(), energies.max(), lifts.min(), lifts.max(), st[ArrangerApi.ST_ANSWERS]))
        assertTrue("${s.name}: the band calmed with the quiet player", energies.min() < 0.42)
        assertTrue("${s.name}: and rose with the energetic one", energies.max() > 0.7)
        assertTrue("${s.name}: stepped up by itself", lifts.max() >= 1)
        assertTrue("${s.name}: answered phrases (${st[ArrangerApi.ST_ANSWERS]})", st[ArrangerApi.ST_ANSWERS] >= minAnswers)
        val x = s.L.toFloatArray()
        assertTrue("${s.name}: ends in silence", rms(x, x.size - 24000, x.size) < 0.005)
    }

    @Test fun demos() {
        // ---------------- Hasidic wedding: Ahava Rabbah on D, 144
        run {
            perform.applyScene(Scenes.builtIn.first { it.id == "scene.hasidic" })
            h.idle()
            h.vm.arranger.padChord(Chord(2, ChordType.MAJ)); h.idle()
            val s = Session("hasidic-wedding", 144.0)
            s.renderTo(2 * 4 * s.beatS)
            val calm = 0.38f
            repeat(2) {
                s.play(phrase(calm, 4 to 2.0, 3 to 1.0, 2 to 1.0, 3 to 2.0) + rest(2.0))
                s.play(phrase(calm, 4 to 1.0, 5 to 1.0, 4 to 1.0, 3 to 1.0, 2 to 2.0) + rest(2.0))
                h.vm.arranger.padChord(Chord(7, ChordType.MIN)); h.idle()
                s.play(phrase(calm, 3 to 2.0, 2 to 1.0, 1 to 1.0, 0 to 3.0) + rest(1.0))
                h.vm.arranger.padChord(Chord(2, ChordType.MAJ)); h.idle()
                s.play(phrase(calm, 0 to 1.0, 1 to 1.0, 2 to 2.0, 0 to 2.0) + rest(2.0))
            }
            // energy: a freylekhs in eighths
            for (v in listOf(0.78f, 0.86f)) repeat(2) {
                s.play(eighths(v, 4, 5, 4, 3, 2, 3, 4, 2, 0, 1, 2, 3, 4, 3, 2, 1))
                h.vm.arranger.padChord(Chord(7, ChordType.MIN)); h.idle()
                s.play(eighths(v, 3, 4, 5, 4, 3, 2, 3, 1, 2, 1, 0, 1, 2, 3, 2, 1))
                h.vm.arranger.padChord(Chord(2, ChordType.MAJ)); h.idle()
                s.play(eighths(v, 0, 2, 4, 7, 6, 5, 4, 3) + phrase(v, 2 to 1.0, 0 to 1.0) + rest(2.0))
            }
            // the run (the band leaves room), then a last phrase and the ending
            s.play(sixteenths(0.95f, 0, 1, 2, 3, 4, 5, 6, 7, 6, 5, 4, 3, 2, 1, 0, 1, 2, 3, 4, 5, 6, 7, 8, 9, 8, 7, 6, 5, 4, 3, 2, 1))
            s.play(eighths(0.9f, 4, 5, 4, 3, 2, 3, 4, 2) + phrase(0.9f, 0 to 2.0) + rest(2.0))
            s.play(eighths(0.88f, 4, 5, 4, 3, 2, 1, 2, 3) + phrase(0.88f, 1 to 1.0, 0 to 1.0) + rest(2.0))
            endAndTail(s, 0, 0.9f)
            s.write()
            checks(s, 3)
        }
        NativeEngine.nativeArrCommand(ArrangerApi.CMD_STOP, 0, 0); h.render(0.3)

        // ---------------- Dabke: Bayati on D, 124 (E half-flat in the melody)
        run {
            perform.applyScene(Scenes.builtIn.first { it.id == "scene.dabke" })
            h.idle()
            val s = Session("dabke", 124.0)
            s.renderTo(2 * 4 * s.beatS)
            val calm = 0.36f
            repeat(2) {
                s.play(phrase(calm, 4 to 2.0, 3 to 1.0, 2 to 1.0, 1 to 2.0) + rest(2.0))
                s.play(phrase(calm, 1 to 1.0, 2 to 1.0, 1 to 1.0, 0 to 3.0) + rest(2.0))
            }
            for (v in listOf(0.8f, 0.9f)) repeat(2) {
                s.play(eighths(v, 0, 1, 2, 3, 4, 4, 3, 2, 3, 2, 1, 2, 1, 0, 1, 0))
                s.play(eighths(v, 4, 5, 4, 3, 4, 3, 2, 1) + phrase(v, 2 to 1.0, 1 to 1.0) + rest(2.0))
            }
            s.play(sixteenths(0.95f, 0, 1, 2, 3, 4, 3, 2, 1, 0, 1, 2, 3, 4, 5, 6, 7, 6, 5, 4, 3, 2, 1, 2, 3, 4, 3, 2, 1, 0, 1, 2, 1))
            s.play(eighths(0.9f, 4, 3, 2, 1, 2, 1, 0, 1) + phrase(0.9f, 0 to 2.0) + rest(2.0))
            endAndTail(s, 0, 0.9f)
            s.write()
            checks(s, 3)
        }
        NativeEngine.nativeArrCommand(ArrangerApi.CMD_STOP, 0, 0); h.render(0.3)

        // ---------------- Takht: Bayati on D, 96; a modulation and the way home; the qafla
        run {
            perform.applyScene(Scenes.builtIn.first { it.id == "scene.takht" })
            h.idle()
            val s = Session("takht", 96.0)
            s.renderTo(2 * 4 * s.beatS)
            val calm = 0.4f
            // long notes: the oud turns around them, the qanun follows, the strings answer the phrase ends
            s.play(phrase(calm, 4 to 2.0, 3 to 1.0, 2 to 1.0, 1 to 2.0) + rest(2.0))
            s.play(phrase(calm, 1 to 1.0, 2 to 1.0, 3 to 1.0, 2 to 1.0, 1 to 2.0) + rest(2.0))
            s.play(phrase(calm, 2 to 1.0, 1 to 1.0, 0 to 4.0) + rest(2.0))
            for (v in listOf(0.78f, 0.88f)) {
                s.play(eighths(v, 0, 1, 2, 3, 4, 3, 2, 1, 2, 3, 4, 5, 4, 3, 2, 1))
                s.play(eighths(v, 4, 5, 6, 5, 4, 3, 2, 1) + phrase(v, 1 to 1.0, 0 to 1.0) + rest(2.0))
            }
            // the modulation: the sheet's first suggestion from Bayati
            val sug = perform.modulationSuggestions().filter { it.id != "bayati" }
            println("  from Bayati the sheet offers: ${sug.map { it.id }}")
            val to = listOf("saba", "hijaz", "rast", "nahawand").firstNotNullOfOrNull { id -> sug.firstOrNull { it.id == id } } ?: sug.first()
            println("  takht modulates Bayati -> ${to.id}")
            assertTrue(perform.modulate(to.id))
            println("  bridge: pivot ${arr.lastBridge?.pivot} " + arr.lastBridge?.notes?.joinToString { "${if (it.bass) "b" else ""}${it.pc}@${it.off16}" })
            s.renderTo(s.t + 4 * s.beatS)
            arr.refreshState(); h.idle()
            s.renderTo(s.t + 4 * s.beatS)
            arr.refreshState(); h.idle()
            s.play(eighths(0.8f, 0, 1, 2, 3, 4, 3, 2, 1) + phrase(0.8f, 2 to 1.0, 1 to 1.0, 0 to 2.0) + rest(2.0))
            s.play(phrase(0.7f, 4 to 1.0, 3 to 1.0, 2 to 1.0, 1 to 1.0, 0 to 2.0) + rest(2.0))
            // home
            val home = perform.homeMaqamId() ?: "bayati"
            assertTrue(perform.modulate(home))
            s.renderTo(s.t + 4 * s.beatS)
            arr.refreshState(); h.idle()
            s.renderTo(s.t + 4 * s.beatS)
            arr.refreshState(); h.idle()
            assertEquals(ScaleType.MAQAM_BAYATI, h.project.scale)
            s.play(sixteenths(0.92f, 0, 1, 2, 3, 4, 5, 4, 3, 2, 3, 4, 5, 6, 7, 6, 5) + eighths(0.9f, 4, 3, 2, 1) + phrase(0.9f, 1 to 1.0, 0 to 1.0) + rest(2.0))
            s.play(phrase(0.6f, 2 to 1.0, 1 to 1.0, 0 to 2.0) + rest(1.0))
            endAndTail(s, 0, 0.7f)
            s.write()
            checks(s, 3)
            assertTrue("the takht played two transitions", s.bars.count { it.contains("TRANSITION") } >= 2)
        }
    }
}
