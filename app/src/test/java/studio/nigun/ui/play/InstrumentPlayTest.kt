package studio.nigun.ui.play

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import kotlin.math.hypot
import studio.nigun.audio.NativeEngine
import studio.nigun.audio.TrackParam
import studio.nigun.instruments.Presets
import studio.nigun.model.ScaleType
import studio.nigun.model.TrackType
import studio.nigun.ui.StudioHarness
import studio.nigun.ui.instruments.*
import studio.nigun.ui.screens.PlayScreenContent
import studio.nigun.ui.theme.C
import studio.nigun.ui.theme.NigunTheme

/** Records what the views send, and still forwards everything to the real engine. */
class RecSink(vm: studio.nigun.StudioViewModel) : LiveSink(vm) {
    val ons = ArrayList<Pair<Int, Float>>()
    val offs = ArrayList<Int>()
    val trills = ArrayList<Float>()
    val bends = ArrayList<Float>()
    val expr = ArrayList<Float>()
    override fun noteOn(note: Int, velocity: Float) { ons += note to velocity; super.noteOn(note, velocity) }
    override fun noteOff(note: Int) { offs += note; super.noteOff(note) }
    override fun trill(semis: Float) { trills += semis; super.trill(semis) }
    override fun bend(semis: Float) { bends += semis; super.bend(semis) }
    override fun expression(v: Float) { expr += v; super.expression(v) }
    fun notes() = ons.map { it.first }
    fun clear() { ons.clear(); offs.clear(); trills.clear(); bends.clear(); expr.clear() }
}

/**
 * Each drawn instrument is touched where its parts are drawn; the test checks which note the view
 * sent and that the engine (host build, through JNI) really sounded it.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "en-w411dp-h860dp-port-xhdpi")
class InstrumentPlayTest {
    @get:Rule val rule = createComposeRule()
    private lateinit var h: StudioHarness
    private lateinit var sink: RecSink
    private var id by mutableStateOf("piano")

    private fun start(instrument: String, drums: Boolean, preset: String? = null, scale: ScaleType = ScaleType.MAJOR) {
        h = StudioHarness()
        h.vm.setKey(0, scale)
        // AudioController.sync only re-commits the song on structural changes, so a key/maqam change
        // alone does not reach the engine yet (see maqamChangeAloneReachesTheEngine); adding the
        // track under test is structural and carries the tuning with it.
        if (preset != null) h.vm.addTrack(Presets.byId(preset)!!)
        else h.vm.selectTrack(h.project.tracks.first { if (drums) it.type == TrackType.DRUMS else it.type == TrackType.INSTRUMENT }.id)
        h.vm.prefs.setInstrumentView(instrument, "instrument")
        sink = RecSink(h.vm)
        id = instrument
        rule.setContent { NigunTheme(true) { Box(Modifier.fillMaxSize().background(C.bg)) { PlayScreenContent(h.vm, id, sink) } } }
        rule.waitForIdle()
        h.render(0.2)
    }

    private fun size(tag: String): Size = rule.onNodeWithTag(tag).fetchSemanticsNode().size.let { Size(it.width.toFloat(), it.height.toFloat()) }
    private fun tap(tag: String, p: Offset) { rule.onNodeWithTag(tag).performTouchInput { down(p); up() }; rule.waitForIdle() }
    private fun slot() = h.vm.selectedTrack!!.slot

    /** zero-crossing rate: a brightness measure (doum is dark, tek is bright) */
    private fun zcr(x: FloatArray): Double { var c = 0; for (i in 1 until x.size) if ((x[i] >= 0) != (x[i - 1] >= 0)) c++; return c.toDouble() / x.size }

    private fun hitAndRender(tag: String, p: Offset): FloatArray { tap(tag, p); return h.render(0.35).first }

    @Test fun drumKitPiecesPlayWhereTheyAreDrawn() {
        start("drumkit", drums = true)
        val pieces = DrumKitLayout.of(size("stage.drumkit"), wedding = false)
        fun piece(k: PieceKind) = pieces.first { it.kind == k }
        val cases = listOf(
            piece(PieceKind.SNARE).c to 38,
            piece(PieceKind.SNARE).c + Offset(piece(PieceKind.SNARE).r * 0.92f, 0f) to 37,
            piece(PieceKind.RIDE).c to 53,
            piece(PieceKind.RIDE).c + Offset(piece(PieceKind.RIDE).r * 0.7f, 0f) to 51,
            piece(PieceKind.CRASH).c + Offset(0f, piece(PieceKind.CRASH).r * 0.6f) to 49,
            piece(PieceKind.HIHAT).c to 46,
            piece(PieceKind.TOM1).c to 50, piece(PieceKind.TOM2).c to 47, piece(PieceKind.FLOOR).c to 43,
            piece(PieceKind.KICK).c to 36, piece(PieceKind.KICK_PEDAL).c to 36,
        )
        for ((p, note) in cases) {
            sink.clear()
            val audio = hitAndRender("stage.drumkit", p)
            assertEquals("note at $p", listOf(note), sink.notes())
            assertTrue("note $note is heard", StudioHarness.rms(audio) > 0.003)
        }
        // hold the hi-hat pedal: the pedal chick, then the hat closes
        sink.clear()
        rule.onNodeWithTag("stage.drumkit").performTouchInput {
            down(0, piece(PieceKind.HAT_PEDAL).c); down(1, piece(PieceKind.HIHAT).c); up(1); up(0)
        }
        rule.waitForIdle()
        assertEquals(listOf(44, 42), sink.notes())
    }

    @Test fun weddingKitHasThePoykAndItsCymbal() {
        start("drumkit.wedding", drums = true)
        val pieces = DrumKitLayout.of(size("stage.drumkit"), wedding = true)
        sink.clear(); tap("stage.drumkit", pieces.first { it.kind == PieceKind.POYK }.c)
        tap("stage.drumkit", pieces.first { it.kind == PieceKind.POYK_CYMBAL }.c)
        assertEquals(listOf(109, 110), sink.notes())
    }

    @Test fun darbukaDoumInTheCentreTekOnTheRim() {
        start("darbuka", drums = true)
        val (c, r) = DarbukaLayout.center(size("stage.darbuka"))
        sink.clear(); val doum = hitAndRender("stage.darbuka", c)
        assertEquals(listOf(84), sink.notes())
        sink.clear(); val tek = hitAndRender("stage.darbuka", c + Offset(r * 0.9f, 0f))
        assertEquals(listOf(85), sink.notes())
        sink.clear(); tap("stage.darbuka", c - Offset(r * 0.9f, 0f)); assertEquals(listOf(86), sink.notes())
        sink.clear(); tap("stage.darbuka", c - Offset(0f, r * 0.62f)); assertEquals(listOf(87), sink.notes())
        println("darbuka: doum rms %.4f zcr %.4f | tek rms %.4f zcr %.4f".format(StudioHarness.rms(doum), zcr(doum), StudioHarness.rms(tek), zcr(tek)))
        assertTrue(StudioHarness.rms(doum) > 0.003 && StudioHarness.rms(tek) > 0.003)
        assertTrue("doum is darker than tek", zcr(doum) < zcr(tek))
        // velocity follows the strike position: the very centre of the doum is stronger than near its edge
        sink.clear(); tap("stage.darbuka", c); tap("stage.darbuka", c + Offset(r * 0.45f, 0f))
        assertTrue(sink.ons[0].second > sink.ons[1].second)
        // the roll: hold the button
        sink.clear()
        rule.onNodeWithTag("repeat.Roll").performTouchInput { down(center) }
        rule.waitForIdle()
        rule.mainClock.advanceTimeBy(500)
        rule.onNodeWithTag("repeat.Roll").performTouchInput { up() }
        rule.waitForIdle()
        val roll = sink.notes()
        assertTrue("roll alternates tek and ka: $roll", roll.size >= 5 && roll.zipWithNext().all { (a, b) -> a != b } && roll.toSet() == setOf(85, 86))
    }

    @Test fun frameDrumsSagatTablAndHandPercussion() {
        start("riq", drums = true)
        for (fid in listOf("riq", "daf", "bendir", "mazhar")) {
            id = fid; rule.waitForIdle()
            val spec = FrameDrums.of(fid)
            val (c, r) = FrameDrums.center(size("stage.$fid"), spec)
            sink.clear()
            tap("stage.$fid", c)
            tap("stage.$fid", c + Offset(r * spec.skinFrac * 0.85f, 0f))
            tap("stage.$fid", c + Offset(0f, r * (spec.skinFrac + 1f) / 2))
            assertEquals(fid, listOf(spec.doum, spec.tak, spec.jingle ?: spec.tak), sink.notes())
        }
        id = "sagat"; rule.waitForIdle()
        val cyms = SagatLayout.of(size("stage.sagat"))
        sink.clear(); cyms.forEach { tap("stage.sagat", it.first) }
        assertEquals(listOf(105, 106, 105, 106), sink.notes())
        id = "tabl"; rule.waitForIdle()
        val (lh, rh) = TablLayout.heads(size("stage.tabl"))
        sink.clear(); tap("stage.tabl", lh.center); tap("stage.tabl", rh.center)
        assertEquals(listOf(112, 113), sink.notes())
        id = "percussion"; rule.waitForIdle()
        val cells = PercussionLayout.cells(size("stage.percussion"))
        sink.clear(); cells.forEach { tap("stage.percussion", it.first) }
        assertEquals(PercussionLayout.drums.map { it.center }, sink.notes())
        val audio = h.render(0.3).first
        assertTrue(StudioHarness.rms(audio) > 0.002)
    }

    @Test fun pianoKeysPlayTheMaqamPitch() {
        start("piano", drums = false, preset = "piano.grand", scale = ScaleType.MAQAM_RAST)
        val g = PianoLayout.geos(size("stage.keys"), 4)
        val lower = g[1]                                    // C4 tier
        val e4 = lower.centerOf(64)
        rule.onNodeWithTag("stage.keys").performTouchInput { down(e4) }
        rule.waitForIdle()
        assertEquals(listOf(64), sink.notes())
        val x = h.render(0.6).first.copyOfRange(4800, 28800)
        rule.onNodeWithTag("stage.keys").performTouchInput { up() }
        val eHalfFlat = 329.63 * Math.pow(2.0, -50.0 / 1200)
        val atQuarter = StudioHarness.tone(x, eHalfFlat); val atE = StudioHarness.tone(x, 329.63); val atEb = StudioHarness.tone(x, 311.13)
        println("tuning=" + h.project.tuning().toList() + " scale=" + h.project.scale + " TUNED=" + NativeEngine.nativeGetTrackParam(slot(), TrackParam.TUNED.id) + " preset=" + h.vm.selectedTrack?.presetId)
        println("Rast E key: E½♭ %.5f  E %.5f  Eb %.5f".format(atQuarter, atE, atEb))
        assertTrue("E key sounds E half-flat", atQuarter > atE * 1.5 && atQuarter > atEb * 1.5)
    }

    @Test fun trillAlternatesWithTheNextMaqamDegree() {
        start("piano", drums = false, preset = "keys.tine", scale = ScaleType.MAQAM_RAST)
        val e4 = PianoLayout.geos(size("stage.keys"), 4)[1].centerOf(64)
        rule.onNodeWithTag("stage.keys").performTouchInput { down(e4) }
        rule.onNodeWithTag("orn.TRILL").performTouchInput { down(1, center) }
        rule.waitForIdle()
        // E½♭ -> F is about three quarter tones: 1.434 semitones in MaqamWorld's Rast (E 354.6 c, F 498.0 c over C)
        val t = h.project.tuning()
        assertEquals(1f + (t[5] - t[4]) / 100f, sink.trills.last(), 1e-4f)
        assertEquals(1.434f, sink.trills.last(), 0.01f)
        val x = h.render(1.0, block = 96).first
        val e = 329.63 * Math.pow(2.0, t[4] / 1200.0); val f = 349.23 * Math.pow(2.0, t[5] / 1200.0)
        var eWins = 0; var fWins = 0
        var i = 4800
        while (i + 1440 <= x.size) {
            val w = x.copyOfRange(i, i + 1440)
            val a = StudioHarness.tone(w, e); val b = StudioHarness.tone(w, f)
            if (a > b * 1.3) eWins++ else if (b > a * 1.3) fWins++
            i += 1440
        }
        println("trill windows: E½♭ $eWins, F $fWins")
        assertTrue("both notes of the trill are heard", eWins >= 3 && fWins >= 3)
        rule.onNodeWithTag("orn.TRILL").performTouchInput { up(1) }
        rule.onNodeWithTag("stage.keys").performTouchInput { up() }
        rule.waitForIdle()
        assertEquals(0f, sink.trills.last())
    }

    @Test fun drawbarPullChangesTheEngineAndTheSound() {
        start("organ.tonewheel", drums = false, preset = "organ.jazz")
        val k4 = TrackParam.K4
        assertEquals(0f, NativeEngine.nativeGetTrackParam(slot(), k4.id), 1e-4f)
        h.vm.noteOn(60, 0.8f)
        val before = h.render(0.4).first.copyOfRange(9600, 19200)
        val hgt = size("drawbar.3").height
        rule.onNodeWithTag("drawbar.3").performTouchInput { down(Offset(width / 2f, hgt * 0.2f)); moveBy(Offset(0f, hgt * 0.72f)); up() }
        rule.waitForIdle()
        h.vm.audio.flush()
        val v = NativeEngine.nativeGetTrackParam(slot(), k4.id)
        assertEquals("4' drawbar pulled all the way", 1f, v, 1e-4f)
        val after = h.render(0.4).first.copyOfRange(9600, 19200)
        h.vm.noteOff(60)
        val c5 = 523.25
        val ratioBefore = StudioHarness.tone(before, c5) / StudioHarness.tone(before, 261.63)
        val ratioAfter = StudioHarness.tone(after, c5) / StudioHarness.tone(after, 261.63)
        println("4' partial / 8' fundamental: before %.3f after %.3f".format(ratioBefore, ratioAfter))
        assertTrue("the 4' (octave) partial appears", ratioAfter > ratioBefore * 3)
    }

    @Test fun stringsWindsAndBellows() {
        start("guitar", drums = false)
        // guitar: tap the low string in the strum zone (open E), and fret 3 on it (G)
        var sz = size("stage.guitar")
        var g = NeckGeo(sz, 6, Necks.guitar.neckFrac, Necks.guitar.frets + 0.5f)
        sink.clear()
        tap("stage.guitar", g.pt(g.L * 0.85f, g.stringAt(0)))
        tap("stage.guitar", g.pt((g.posOf(2f) + g.posOf(3f)) / 2, g.stringAt(0)))
        assertEquals(listOf(40, 43), sink.notes())
        // strum across all six strings
        sink.clear()
        rule.onNodeWithTag("stage.guitar").performTouchInput {
            down(g.pt(g.L * 0.85f, g.stringAt(0) - 4f))
            for (s in 1..5) moveTo(g.pt(g.L * 0.85f, g.stringAt(s)))
            up()
        }
        rule.waitForIdle()
        assertEquals(listOf(40, 45, 50, 55, 59, 64), sink.notes())

        // oud (Rast): finger the quarter-tone E on the C string, pluck with the risha
        h.vm.setKey(0, ScaleType.MAQAM_RAST); rule.waitForIdle()
        id = "oud"; rule.waitForIdle()
        sz = size("stage.oud")
        g = NeckGeo(sz, 6, Necks.oud.neckFrac, 12f)
        sink.clear()
        val ePos = g.posOf(3.5f)
        rule.onNodeWithTag("stage.oud").performTouchInput {
            down(0, g.pt(ePos + 3f, g.stringAt(0)))            // a little off: the maqam magnet catches it
            down(1, g.pt(g.L * 0.8f, g.stringAt(0))); up(1)
        }
        rule.waitForIdle()
        val n = sink.notes().last()
        // the sounding pitch: the key's tuning (MaqamWorld's E half-flat, -45.4 c in Rast) plus the bend
        val t = h.project.tuning()
        fun tuned(k: Int) = k + t[Math.floorMod(k, 12)] / 100f
        val pitch = tuned(n) + sink.bends.last()
        assertEquals("oud plays E half-flat over C2: ${sink.ons} ${sink.bends}", tuned(40), pitch, 0.02f)
        // lifting the finger while the string rings glides it back to the open C (a pull-off)
        rule.onNodeWithTag("stage.oud").performTouchInput { up(0) }
        rule.waitForIdle()
        assertEquals(tuned(36), tuned(40) + sink.bends.last(), 0.02f)

        // violin: finger and bow; bow speed drives expression, lifting the bow stops the note
        id = "violin"; rule.waitForIdle()
        sz = size("stage.violin")
        g = NeckGeo(sz, 4, Necks.violin.neckFrac, 12f)
        sink.clear()
        rule.onNodeWithTag("stage.violin").performTouchInput {
            val a = g.L * 0.72f
            down(0, g.pt(a, g.stringAt(1)))
            for (k in 1..8) moveTo(0, g.pt(a + k * 12f * (if (k % 2 == 0) 1 else -1), g.stringAt(1)))
            up(0)
        }
        rule.waitForIdle()
        assertEquals(listOf(62), sink.notes())
        assertTrue("bowing moves the expression", sink.expr.distinct().size >= 3)
        assertEquals(listOf(62), sink.offs)

        // qanun: one course per maqam degree; a sweep plays every course it crosses
        id = "qanun"; rule.waitForIdle()
        sz = size("stage.qanun")
        val density = org.robolectric.RuntimeEnvironment.getApplication().resources.displayMetrics.density
        val bg = BoardGeo(sz, BoardStyle.QANUN, BoardGeo.courses(sz, BoardStyle.QANUN, density))
        sink.clear()
        tap("stage.qanun", bg.pt(bg.extent(0).second - 30f, bg.courseAt(0)))
        assertEquals(listOf(48), sink.notes())
        sink.clear()
        rule.onNodeWithTag("stage.qanun").performTouchInput {
            down(bg.pt(bg.Lw * 0.7f, bg.courseAt(0))); for (i in 1..4) moveTo(bg.pt(bg.Lw * 0.7f, bg.courseAt(i))); up()
        }
        rule.waitForIdle()
        assertEquals(listOf(48, 50, 52, 53, 55), sink.notes().distinct())

        // ney: breathe, cover all holes -> tonic; uncover the lowest -> next degree
        id = "ney"; rule.waitForIdle()
        sz = size("stage.ney")
        val spec = Winds.of("ney"); val wg = Winds.Geo(sz, spec)
        sink.clear()
        rule.onNodeWithTag("stage.ney").performTouchInput {
            wg.holes.forEachIndexed { i, a -> down(i, wg.pt(a, wg.W / 2)) }
            down(9, wg.breath.center)
            up(5)
            up(9); for (i in 0..4) up(i)
        }
        rule.waitForIdle()
        // the ney sounds in its real octave: all holes covered = C4 (it used to start a wrong octave low, at C3)
        assertEquals(listOf(60, 62), sink.notes())

        // accordion: bellows drag changes expression
        id = "accordion"; rule.waitForIdle()
        sink.clear()
        rule.onNodeWithTag("bellows").performTouchInput { down(centerLeft + Offset(20f, 0f)); moveBy(Offset(60f, 0f)); moveBy(Offset(200f, 0f)); up() }
        rule.waitForIdle()
        assertTrue(sink.expr.size >= 2 && sink.expr.last() == 1f && sink.expr.dropLast(1).any { it != 1f })
    }

    /**
     * Known gap outside the Play screen: AudioController.sync re-commits the song (which carries the
     * tuning) only on structural changes, so choosing a maqam alone leaves the engine in the old
     * tuning until the next structural edit. Fix: include p.tuning() in the structural check.
     */
    @Test fun maqamChangeAloneReachesTheEngine() {
        h = StudioHarness()
        h.vm.selectTrack(h.project.tracks.first().id)
        h.vm.setKey(0, ScaleType.MAQAM_RAST)
        h.vm.noteOn(64, 0.8f)
        val x = h.render(0.6).first.copyOfRange(4800, 28800)
        assertTrue(StudioHarness.tone(x, 320.24) > StudioHarness.tone(x, 329.63))
    }

    @Suppress("unused") private fun dist(a: Offset, b: Offset) = hypot(a.x - b.x, a.y - b.y)
}
