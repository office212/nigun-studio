package studio.nigun.ui.perform

import android.view.InputDevice
import android.view.MotionEvent
import android.view.View
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.test.junit4.ComposeContentTestRule
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import com.github.takahirom.roborazzi.RoborazziOptions
import com.github.takahirom.roborazzi.RoborazziTaskType
import com.github.takahirom.roborazzi.captureRoboImage
import java.io.File
import kotlin.math.abs
import kotlin.math.ln
import kotlin.math.pow
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import studio.nigun.StudioViewModel
import studio.nigun.arranger.ArrangerApi
import studio.nigun.arranger.ChordMode
import studio.nigun.audio.NativeEngine
import studio.nigun.ui.StudioHarness
import studio.nigun.ui.StudioHarness.Companion.db
import studio.nigun.ui.StudioHarness.Companion.rms
import studio.nigun.ui.instruments.TouchCurve
import studio.nigun.ui.instruments.TouchSize
import studio.nigun.ui.theme.LiveUi
import studio.nigun.ui.theme.NigunTheme

/**
 * Real MotionEvents into the app's view, as the panel sends them: what MainActivity.dispatchTouchEvent does
 * (TouchSize.record) and then the Compose view. One finger at a time; [major] is the contact size in px.
 */
class Finger(private val view: View, private val rule: ComposeContentTestRule) {
    private var downAt = 0L
    private var t = 0L
    private fun ev(action: Int, p: Offset, major: Float): MotionEvent {
        val props = arrayOf(MotionEvent.PointerProperties().apply { id = 0; toolType = MotionEvent.TOOL_TYPE_FINGER })
        val c = arrayOf(MotionEvent.PointerCoords().apply { x = p.x; y = p.y; pressure = 1f; size = major / 200f; touchMajor = major; touchMinor = major * 0.8f })
        return MotionEvent.obtain(downAt, t, action, 1, props, c, 0, 0, 1f, 1f, 0, 0, InputDevice.SOURCE_TOUCHSCREEN, 0)
    }
    private fun send(e: MotionEvent): Boolean { TouchSize.record(e); val r = view.dispatchTouchEvent(e); e.recycle(); return r }
    fun down(p: Offset, major: Float = 60f) {
        // event times only ever go forward, across fingers and tests (the panel's clock does)
        t = android.os.SystemClock.uptimeMillis().coerceAtLeast(last + 20); downAt = t; last = t
        send(ev(MotionEvent.ACTION_DOWN, p, major))
    }
    fun move(p: Offset, dtMs: Long = 16) { t += dtMs; last = t; send(ev(MotionEvent.ACTION_MOVE, p, 60f)) }
    fun up(p: Offset, dtMs: Long = 16) { t += dtMs; last = t; send(ev(MotionEvent.ACTION_UP, p, 60f)); rule.waitForIdle() }
    companion object { private var last = 0L }
}

/**
 * Round 6, "playing that feels like an instrument", through the real app at the Galaxy S25 Ultra's landscape
 * size: the Play screen's keyboards (UI -> ViewModel -> JNI -> engine, audio from the engine's own callback).
 * Latency of the touch path, touch velocity to rendered level, glide and legato, vibrato, key sizes, the
 * keyboard following the hand and the octave swipe.
 */
@RunWith(RobolectricTestRunner::class) @GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "en-w891dp-h411dp-land-560dpi")
class PlayFeelTest {
    @get:Rule val rule = createComposeRule()
    @After fun restore() { LiveUi.enabled = true; TouchCurve.mode = TouchCurve.NORMAL; if (::h.isInitialized) quiet(h) }
    private lateinit var h: StudioHarness
    private lateinit var view: View
    private lateinit var finger: Finger
    private val sink by lazy { TimedSink(h.vm) }
    private fun say(s: String) = println("  $s")

    /** The Play screen's sink, timing the moment each note reaches the engine. */
    class TimedSink(vm: StudioViewModel) : PerformSink(vm) {
        var noteOnAt = 0L; var sentAt = 0L; var lastVelocity = 0f; var lastNote = -1
        val slides = ArrayList<Float>()
        override fun noteOn(note: Int, velocity: Float) { noteOnAt = System.nanoTime(); lastVelocity = velocity; lastNote = note; super.noteOn(note, velocity); sentAt = System.nanoTime() }
        override fun slide(seconds: Float) { slides += seconds; super.slide(seconds) }
        val vibratos = ArrayList<Float>()
        override fun vibrato(depth: Float) { vibratos += depth; super.vibrato(depth) }
    }

    private fun open(preset: String = "piano.grand", padShown: Boolean = false, size: KeySize = KeySize.COMFORT) {
        LiveUi.enabled = false
        h = StudioHarness()
        h.vm.prefs.onboardingDone = true
        h.vm.arranger.setChordMode(ChordMode.OFF)
        h.vm.perform.chordPadShown = padShown
        h.vm.perform.keySize = size
        h.vm.perform.setMelodyPreset(preset)
        h.vm.perform.keysFollow = true
        rule.setContent { view = LocalView.current; NigunTheme(true) { PerformScreen(h.vm, sink) } }
        rule.waitForIdle()
        finger = Finger(view, rule)
        // a player's range of contact sizes (px of touch major), learnt by TouchSize from earlier touches
        repeat(3) { listOf(34f, 96f, 60f).forEach { TouchSize.normalise(it, 0f) } }
        h.render(0.3)
    }

    private fun bounds(tag: String): Rect = rule.onNodeWithTag(tag).fetchSemanticsNode().boundsInRoot
    private val win get() = h.vm.perform.window
    /** Centre of [note]'s key on the piano keyboard, [depth] 0 (top) .. 1 (front edge) down the key. */
    private fun keyAt(note: Int, depth: Float = 0.75f): Offset {
        val b = bounds("perform.keys")
        val ww = b.width / win.visible
        val wi = Piano88.whiteIndex(note) - win.first
        return Offset(b.left + (wi + 0.5f) * ww, b.top + b.height * depth)
    }

    // ------------------------------------------------------------------ 1. latency
    @Test fun touchReachesTheEngineInsideTheTouchEventAndSoundsInTheNextBurst() {
        open("piano.grand")
        val inside = ArrayList<Double>(); val sent = ArrayList<Double>(); val onsets = ArrayList<Int>()
        val n = 40
        for (i in 0 until n) {
            val note = Piano88.whites[Piano88.whiteIndex(60) + (i % 5)]
            val p = keyAt(note)
            sink.noteOnAt = 0L
            val t0 = System.nanoTime()
            finger.down(p, 70f)
            val t1 = System.nanoTime()
            assertTrue("the note reached the engine before the touch event returned (no frame, no main-thread hop)", sink.noteOnAt in t0..t1)
            if (i >= 5) { inside += (sink.noteOnAt - t0) / 1e6; sent += (sink.sentAt - t0) / 1e6 }
            // the engine's next callback, one 96-frame burst (2 ms, a typical AAudio MMAP burst)
            val (l, r) = h.render(96.0 / 48000, block = 96)
            val first = (0 until 96).firstOrNull { abs(l[it]) > 1e-5f || abs(r[it]) > 1e-5f } ?: -1
            onsets += first
            finger.up(p)
            h.render(0.05, block = 96)
        }
        inside.sort(); sent.sort()
        say(String.format("touch event -> Play screen hands the note on: median %.3f ms, p95 %.3f ms (host JVM, %d presses)", inside[inside.size / 2], inside[inside.size * 95 / 100], inside.size))
        say(String.format("touch event -> note in the engine's lock-free queue: median %.3f ms, p95 %.3f ms", sent[sent.size / 2], sent[sent.size * 95 / 100]))
        val heard = onsets.filter { it >= 0 }
        say("first non-zero sample of the next 96-frame callback: frames ${heard.sorted().let { "${it.first()}..${it.last()}" }} (" +
            String.format("%.2f..%.2f ms", heard.min() * 1000.0 / 48000, heard.max() * 1000.0 / 48000) + "), ${heard.size} of ${onsets.size} presses in that callback")
        assertTrue("every press sounds in the first callback after it", heard.size == onsets.size)
        assertTrue(String.format("touch -> engine median %.2f ms on the host", sent[sent.size / 2]), sent[sent.size / 2] < 8.0)
    }

    // ------------------------------------------------------------------ 2. velocity
    /** Peak level (dB, 20 ms windows) of [note] struck with a contact of [major] px at [depth] down the key. */
    private fun strike(note: Int, major: Float, depth: Float, tag: String = "perform.keys", at: Offset? = null): Pair<Double, Float> {
        val p = at ?: keyAt(note, depth)
        finger.down(p, major)
        val v = sink.lastVelocity
        val (l, _) = h.render(0.4)
        finger.up(p)
        h.render(0.6)
        var best = 0.0
        for (i in 0 until l.size / 960) best = maxOf(best, rms(l, i * 960, (i + 1) * 960))
        return db(best) to v
    }

    @Test fun lightAndFirmTouchesSpanARealDynamicRangeOnEveryFamily() {
        open("piano.grand")
        val families = listOf("piano.grand" to "piano", "keys.tine" to "electric piano", "gtr.nylon" to "nylon guitar", "str.violin" to "violin (sampled)",
            "violin.arabic" to "Arabic violin", "world.oud" to "oud", "qanun.recorded" to "qanun", "wind.ney" to "ney", "wind.clarinet" to "clarinet",
            "klezmer.clarinet" to "klezmer clarinet", "mallet.marimba" to "marimba", "lead.mizrahi" to "Mizrahi lead", "organ.jazz" to "organ")
        val ranges = LinkedHashMap<String, Double>()
        for ((id, name) in families) {
            h.vm.perform.setMelodyPreset(id); rule.waitForIdle(); h.render(0.3)
            // a light tap high on the key against a firm strike at its front: the extremes a player reaches
            val (light, vl) = strike(67, 34f, 0.15f)
            val (mid, vm) = strike(67, 60f, 0.55f)
            val (firm, vf) = strike(67, 96f, 0.92f)
            ranges[name] = firm - light
            say(String.format("%-18s velocity %.2f / %.2f / %.2f -> peak %6.1f / %6.1f / %6.1f dBFS: light->firm %5.1f dB", name, vl, vm, vf, light, mid, firm, firm - light))
            assertTrue("$name: firm louder than medium louder than light", id.startsWith("organ") || (firm > mid && mid > light))
        }
        // velocity itself (the same for every instrument): what the touch is turned into
        say(String.format("touch -> velocity on the keyboard: light %.2f, firm %.2f", strikeVelocityOf(34f, 0.15f), strikeVelocityOf(96f, 0.92f)))
        for ((name, r) in ranges) if (name != "organ") assertTrue("$name: only $r dB between a light tap and a firm strike", r >= 9.0)
        say("organ: no touch dynamics by design (a tonewheel organ has none); the swell is the expression control")
    }

    private fun strikeVelocityOf(major: Float, depth: Float): Float {
        val c = TouchSize.normalise(major, 0f)
        return studio.nigun.ui.instruments.strikeVelocity(0.32f + 0.68f * depth, studio.nigun.ui.instruments.Tp(1, Offset.Zero, 0f, false, 0L, c))
    }

    @Test fun maqamKeyboardHasTheSameDynamicRange() {
        open("world.oud")
        h.vm.perform.applyScene(h.vm.perform.scenes.first { it.id == "scene.rast" }); rule.waitForIdle()
        h.vm.arranger.stop(false); h.render(0.3)
        h.vm.perform.setMelodyPreset("world.oud")
        h.vm.perform.keyboardLayout = KeyboardLayout.MAQAM; rule.waitForIdle(); h.render(0.2)
        val b = bounds("perform.maqamKeys")
        // the third key of the lowest tier: struck high and lightly, then low and firmly
        val kw = b.width / (b.width / (LayoutKeys.MAQAM_KEY_DP * rule.density.density)).toInt()
        val tiers = LayoutKeys.tiers(b.height / rule.density.density)
        val rowH = b.height / tiers
        fun at(depth: Float) = Offset(b.left + kw * 2.5f, b.bottom - rowH + rowH * depth)
        for (preset in listOf("world.oud", "violin.arabic", "qanun.recorded")) {
            h.vm.perform.setMelodyPreset(preset); rule.waitForIdle(); h.render(0.3)
            val (light, _) = strike(0, 34f, 0f, at = at(0.12f))
            val (firm, _) = strike(0, 96f, 0f, at = at(0.92f))
            say(String.format("maqam keyboard, %-15s light tap high on the key %6.1f dBFS, firm strike at its front %6.1f dBFS = %5.1f dB", preset, light, firm, firm - light))
            assertTrue("$preset on the maqam keyboard: ${firm - light} dB", firm - light >= 9.0)
        }
        h.vm.perform.keyboardLayout = KeyboardLayout.PIANO
    }

    // ------------------------------------------------------------------ 3. glide, legato and vibrato
    /** Pitch (Hz) of 20 ms frames every 5 ms (autocorrelation, 150..1000 Hz), 0 where unvoiced. */
    private fun pitchTrack(x: FloatArray): DoubleArray {
        val win = 960; val hop = 240
        return DoubleArray((x.size - win - 400) / hop) { f ->
            val o = f * hop
            var e = 0.0; for (i in 0 until win) e += x[o + i] * x[o + i].toDouble()
            if (e < 1e-6) return@DoubleArray 0.0
            // normalised difference function (YIN), first dip under 0.15
            val maxLag = 48000 / 150; val minLag = 48000 / 1000
            val d = DoubleArray(maxLag + 1)
            for (lag in 1..maxLag) { var s = 0.0; for (i in 0 until win) { val q = x[o + i] - x[o + i + lag]; s += q * q }; d[lag] = s }
            var run = 0.0; var best = -1
            for (lag in 1..maxLag) { run += d[lag]; val n = d[lag] * lag / maxOf(run, 1e-12); if (lag >= minLag && n < 0.15 && best < 0) best = lag; if (best > 0 && lag > best && d[lag] > d[lag - 1]) break }
            if (best < 0) 0.0 else {
                var l = best; while (l + 1 <= maxLag && d[l + 1] < d[l]) l++
                val a = d[l - 1]; val b = d[l]; val c = if (l + 1 <= maxLag) d[l + 1] else b
                48000.0 / (l + 0.5 * (a - c) / (a - 2 * b + c).let { if (it == 0.0) 1.0 else it })
            }
        }
    }
    /** 16-bit mono WAV at 48 kHz (a file to listen to). */
    private fun writeMonoWav(f: File, x: FloatArray) {
        val out = java.io.DataOutputStream(java.io.BufferedOutputStream(f.outputStream()))
        fun i32(v: Int) { out.write(v and 255); out.write((v shr 8) and 255); out.write((v shr 16) and 255); out.write((v shr 24) and 255) }
        fun i16(v: Int) { out.write(v and 255); out.write((v shr 8) and 255) }
        out.writeBytes("RIFF"); i32(36 + x.size * 2); out.writeBytes("WAVEfmt "); i32(16); i16(1); i16(1); i32(48000); i32(96000); i16(2); i16(16)
        out.writeBytes("data"); i32(x.size * 2)
        for (v in x) i16((v.coerceIn(-1f, 1f) * 32767).toInt())
        out.close()
    }
    private fun cents(hz: Double, ref: Double) = 1200 * ln(hz / ref) / ln(2.0)
    private fun midiHz(n: Int) = 440.0 * 2.0.pow((n - 69) / 12.0)

    /** A finger lands on E4 and slides right to A4 (four white keys) in about 190 ms, then holds. Audio of it all. */
    private fun slideE4toA4(): FloatArray {
        val notes = listOf(64, 65, 67, 69)
        val out = ArrayList<Float>()
        fun take(sec: Double) { out += h.render(sec, block = 96).first.toList() }
        win.reveal(64); win.reveal(69); rule.waitForIdle()
        finger.down(keyAt(64), 70f); take(0.35)
        val from = keyAt(64); val to = keyAt(69)
        val steps = 12
        for (s in 1..steps) {
            val p = Offset(from.x + (to.x - from.x) * s / steps, from.y)
            finger.move(p, 16); take(0.016)
        }
        take(0.4)
        finger.up(to)
        assertEquals(notes.last(), 69)
        return out.toFloatArray()
    }

    @Test fun slidingAlongTheKeysGlidesOnMonoInstruments() {
        open("violin.arabic")
        assertTrue("the Arabic violin plays one note at a time", h.vm.perform.melodyGlides)
        assertTrue("Glide is on by default and shown", h.vm.perform.glideActive)
        rule.onNodeWithTag("pf.glide").fetchSemanticsNode()
        val glide = slideE4toA4()
        val gSlides = sink.slides.toList()
        h.render(1.0)
        // Glide off (the button): every key is struck anew
        rule.onNodeWithTag("pf.glide").performClick()
        rule.waitForIdle()
        assertTrue(!h.vm.perform.glideActive)
        sink.slides.clear()
        val strike = slideE4toA4()
        assertTrue("no glide sent with Glide off", sink.slides.isEmpty())
        h.vm.perform.glide = true

        fun analyse(x: FloatArray, what: String): Triple<Double, Double, Double> {
            val pt = pitchTrack(x)
            val t0 = (0.35 * 48000 / 240).toInt() - 4
            val t1 = ((0.35 + 0.2 + 0.1) * 48000 / 240).toInt()
            val seg = (t0 until minOf(t1, pt.size)).map { pt[it] }.filter { it > 0 }
            var maxJump = 0.0
            for (i in 1 until seg.size) maxJump = maxOf(maxJump, abs(cents(seg[i], seg[i - 1])))
            // off the semitone grid by more than 25 cents: the pitch was between notes
            val between = seg.count { hz -> val m = 69 + cents(hz, 440.0) / 100; abs(m - Math.round(m)) > 0.25 }
            // level: the quietest 5 ms in the transition against the held note before it
            val before = rms(x, (0.2 * 48000).toInt(), (0.34 * 48000).toInt())
            var dip = Double.MAX_VALUE
            for (i in (0.35 * 48000).toInt() until (0.6 * 48000).toInt() step 240) dip = minOf(dip, rms(x, i, i + 240))
            val dipDb = db(dip) - db(before)
            say(String.format("%-10s pitch frames %d in the slide, largest step between 5 ms frames %.0f cents, %d frames between semitones, deepest level dip %.1f dB",
                what, seg.size, maxJump, between, dipDb))
            return Triple(maxJump, between.toDouble(), dipDb)
        }
        val g = analyse(glide, "glide on")
        val s = analyse(strike, "glide off")
        say("glide times sent with Glide on (s): " + gSlides.joinToString { String.format("%.3f", it) })
        File("../docs/audio/feel").mkdirs()
        writeMonoWav(File("../docs/audio/feel/violin-slide-glide.wav"), glide)
        writeMonoWav(File("../docs/audio/feel/violin-slide-strike.wav"), strike)
        // glide: the pitch passes through the notes' in-between (off the semitone grid) and the level never dips;
        // glide off: the pitch only ever sits on the semitones (each key struck anew)
        assertTrue("glide: the pitch passes between the notes (${g.second} frames)", g.second >= 4)
        assertTrue("glide off: the pitch steps from semitone to semitone (${s.second} frames between)", s.second <= 2)
        assertTrue("glide: no new attack (level dip ${g.third} dB)", g.third > -3.0)
    }

    @Test fun pianoNeverGlidesAndShowsNoGlideButton() {
        open("piano.grand")
        assertTrue(!h.vm.perform.melodyGlides)
        assertTrue(rule.onAllNodesWithTagCompat("pf.glide") == 0)
        sink.slides.clear()
        slideE4toA4()
        assertTrue("the piano strikes each key of a glissando", sink.slides.isEmpty())
    }

    private fun ComposeContentTestRule.onAllNodesWithTagCompat(tag: String) =
        onAllNodes(androidx.compose.ui.test.hasTestTag(tag)).fetchSemanticsNodes().size

    @Test fun wobblingAHeldFingerAddsVibrato() {
        open("lead.chip")
        win.reveal(69); rule.waitForIdle()
        val p = keyAt(69, 0.5f)
        fun spread(wobble: Boolean): Double {
            finger.down(p, 70f)
            val out = ArrayList<Float>()
            out += h.render(0.15).first.toList()
            val keyH = bounds("perform.keys").height
            for (i in 0 until 30) {
                // the finger rocks up the key and back, 0.25-0.45 of the key's height from where it struck
                val dy = if (wobble) keyH * (if (i % 2 == 0) 0.45f else 0.25f) else 0f
                finger.move(Offset(p.x, p.y - dy), 16); out += h.render(0.016).first.toList()
            }
            out += h.render(0.3).first.toList()
            finger.up(p); h.render(0.6)
            sink.vibratos.clear()
            val pt = pitchTrack(out.toFloatArray()).filter { it > 0 }.drop(30)
            val c = pt.map { cents(it, midiHz(69)) }
            return (c.maxOrNull() ?: 0.0) - (c.minOrNull() ?: 0.0)
        }
        val still = spread(false)
        val wob = spread(true)
        say(String.format("synth lead A4 held: pitch spread %.0f cents with the finger still, %.0f cents when it wobbles", still, wob))
        assertTrue("a wobbling finger adds vibrato ($still -> $wob cents)", wob > still + 15)
    }

    // ------------------------------------------------------------------ 4. key sizes, following, the octave swipe
    @Test fun bigKeysFollowTheHandAndTheRailSwipesAnOctave() {
        open("piano.grand")
        val mmPerDp = PlayLayoutS25.MM_PER_DP
        fun whiteMm() = bounds("perform.keys").width / rule.density.density / win.visible * mmPerDp
        say(String.format("big keys, chord buttons hidden: %.0f white keys, %.1f mm each", win.visible, whiteMm()))
        assertTrue(whiteMm() >= 9.0)
        // follow: the rightmost white key played, then lifted -> the window moves right by a third
        val firstBefore = win.first
        val right = Piano88.whites[(win.first + win.visible - 1).toInt()]
        finger.down(keyAt(right), 60f); h.render(0.05)
        assertEquals("nothing moves while the finger is down", firstBefore, win.first, 0.001f)
        finger.up(keyAt(right)); rule.mainClock.advanceTimeBy(400); rule.waitForIdle()
        say(String.format("played %s at the right edge: window %.0f -> %.0f (white keys)", studio.nigun.model.noteName(right), firstBefore, win.first))
        assertTrue("the keyboard followed the hand", win.first > firstBefore + 2f)
        assertTrue("whole keys", win.first == Math.round(win.first).toFloat())
        // the lock: follow off
        h.vm.perform.keysFollow = false
        val f2 = win.first
        val right2 = Piano88.whites[(win.first + win.visible - 1).toInt()]
        finger.down(keyAt(right2), 60f); finger.up(keyAt(right2)); rule.mainClock.advanceTimeBy(400); rule.waitForIdle()
        assertEquals("follow off: the keys stay", f2, win.first, 0.001f)
        h.vm.perform.keysFollow = true
        // the rail: a quick swipe left = one octave up
        val rail = bounds("perform.rail")
        val f3 = win.first
        finger.down(Offset(rail.center.x + 120f, rail.center.y), 50f)
        for (i in 1..5) finger.move(Offset(rail.center.x + 120f - 60f * i, rail.center.y), 16)
        finger.up(Offset(rail.center.x - 180f, rail.center.y)); rule.mainClock.advanceTimeBy(400); rule.waitForIdle()
        say(String.format("swipe on the rail: window %.0f -> %.0f", f3, win.first))
        assertEquals("a swipe = one octave", f3 + 7f, win.first, 0.001f)
        // a slow drag follows the finger and settles on whole keys
        val f4 = win.first
        val ww = bounds("perform.keys").width / win.visible
        finger.down(Offset(rail.center.x, rail.center.y), 50f)
        for (i in 1..10) finger.move(Offset(rail.center.x + ww * 0.25f * i, rail.center.y), 60)
        finger.up(Offset(rail.center.x + ww * 2.5f, rail.center.y), 60); rule.mainClock.advanceTimeBy(400); rule.waitForIdle()
        say(String.format("slow drag of 2.5 keys on the rail: window %.0f -> %.1f", f4, win.first))
        assertTrue("dragged right = lower keys, settled on a whole key", win.first == Math.round(win.first).toFloat() && win.first in (f4 - 3f)..(f4 - 2f))
        // no rail touch ever played a note
        h.vm.perform.keySize = KeySize.THREE_OCTAVES; rule.waitForIdle()
        say(String.format("3 octaves: %.0f white keys, %.1f mm each", win.visible, whiteMm()))
        assertTrue(win.visible >= 21f)
        assertEquals("kept across restarts", "THREE_OCTAVES", h.vm.prefs.keySize)
    }
}

/**
 * The same light tap and firm strike on the drawn instruments of the Play-an-instrument screen (piano,
 * drum kit, darbuka), with real MotionEvents carrying the finger's contact size.
 */
@RunWith(RobolectricTestRunner::class) @GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "en-w411dp-h891dp-port-560dpi")
class DrawnInstrumentVelocityTest {
    @get:Rule val rule = createComposeRule()
    @After fun restore() { LiveUi.enabled = true; if (::h.isInitialized) quiet(h) }
    private lateinit var h: StudioHarness
    private lateinit var view: View
    private val notes = ArrayList<Pair<Int, Float>>()

    private fun start(instrument: String, drums: Boolean, preset: String? = null) {
        LiveUi.enabled = false
        h = StudioHarness()
        if (preset != null) h.vm.addTrack(studio.nigun.instruments.Presets.byId(preset)!!)
        else h.vm.selectTrack(h.project.tracks.first { if (drums) it.type == studio.nigun.model.TrackType.DRUMS else it.type == studio.nigun.model.TrackType.INSTRUMENT }.id)
        h.vm.prefs.setInstrumentView(instrument, "instrument")
        val sink = object : studio.nigun.ui.instruments.LiveSink(h.vm) {
            override fun noteOn(note: Int, velocity: Float) { notes += note to velocity; super.noteOn(note, velocity) }
        }
        rule.setContent { view = LocalView.current; NigunTheme(true) { androidx.compose.foundation.layout.Box(androidx.compose.ui.Modifier.fillMaxSize()) {
            studio.nigun.ui.screens.PlayScreenContent(h.vm, instrument, sink) } } }
        rule.waitForIdle()
        repeat(3) { listOf(34f, 96f, 60f).forEach { TouchSize.normalise(it, 0f) } }
        // every bundled pack loaded (blocking): no note may sound on the stand-in while its recordings load
        for (id in listOf(studio.nigun.instruments.SampleSetIds.PIANO, studio.nigun.instruments.SampleSetIds.PERCUSSION)) NativeEngine.nativeLoadSampleSet(id)
        // nothing else may sound (an earlier test's band ending in this process): let it finish
        NativeEngine.nativeArrCommand(ArrangerApi.CMD_STOP, 0, 0)
        var quiet = 0.0
        for (i in 0 until 20) { quiet = db(rms(h.render(0.25).first)); if (quiet < -70.0) break }
        assertTrue("silence before measuring ($quiet dBFS)", quiet < -60.0)
    }

    private fun level(at: Offset, major: Float): Pair<Double, Float> {
        val f = Finger(view, rule)
        notes.clear()
        f.down(at, major)
        val (l, _) = h.render(0.35)
        f.up(at); h.render(0.7)
        var best = 0.0
        for (i in 0 until l.size / 960) best = maxOf(best, rms(l, i * 960, (i + 1) * 960))
        return db(best) to (notes.firstOrNull()?.second ?: -1f)
    }
    private fun bounds(tag: String) = rule.onNodeWithTag(tag).fetchSemanticsNode().boundsInRoot

    private fun report(name: String, light: Pair<Double, Float>, firm: Pair<Double, Float>, minDb: Double = 9.0) {
        println(String.format("  %-22s light tap v %.2f %6.1f dBFS, firm strike v %.2f %6.1f dBFS: %5.1f dB", name, light.second, light.first, firm.second, firm.first, firm.first - light.first))
        assertTrue("the view turns a light tap and a firm strike into far-apart velocities", firm.second - light.second >= 0.5f)
        assertTrue("$name: ${firm.first - light.first} dB between a light tap and a firm strike", firm.first - light.first >= minDb)
    }

    @Test fun drawnPiano() {
        start("piano", drums = false, preset = "piano.grand")
        val b = bounds("stage.keys")
        val geo = studio.nigun.ui.instruments.PianoLayout.geos(androidx.compose.ui.geometry.Size(b.width, b.height), 4).first()
        val k = geo.whiteRect(3)
        fun at(d: Float) = Offset(b.left + k.center.x, b.top + k.top + k.height * d)
        report("drawn piano (keys)", level(at(0.15f), 34f), level(at(0.92f), 96f))
    }

    @Test fun drawnDrumKit() {
        start("drumkit", drums = true)
        val kb = bounds("stage.drumkit")
        val snare = studio.nigun.ui.instruments.DrumKitLayout.of(androidx.compose.ui.geometry.Size(kb.width, kb.height), wedding = false)
            .first { it.kind == studio.nigun.ui.instruments.PieceKind.SNARE }
        val c = Offset(kb.left + snare.c.x, kb.top + snare.c.y)
        level(c, 60f)   // the first hit of a fresh process may sound on the stand-in while the kit's recordings load
        // recorded strokes follow the engine's velocity law (round 6): 13 dB from velocity 0.31 to 1.0
        report("drum kit (snare)", level(c, 34f), level(c, 96f), minDb = 11.0)
    }

    @Test fun drawnDarbuka() {
        start("darbuka", drums = true)
        val db0 = bounds("stage.darbuka")
        val (dc, _) = studio.nigun.ui.instruments.DarbukaLayout.center(androidx.compose.ui.geometry.Size(db0.width, db0.height))
        val d = Offset(db0.left + dc.x, db0.top + dc.y)
        level(d, 60f)
        // round 6: the recorded strokes take their level from the engine's velocity law (0.6 x VEL_SENS) and
        // their timbre from the layer; before, the FreePats doum's two layers (1.5 dB apart) left 3.0 dB here
        report("darbuka (doum)", level(d, 34f), level(d, 96f), minDb = 11.0)
    }
}

/** Leaves the process-wide engine as a fresh start would: nothing sounding, no glide on the Play screen's slot. */
internal fun quiet(h: StudioHarness) {
    NativeEngine.nativeLive(NativeEngine.LIVE_SLIDE, ArrangerApi.LIVE_SLOT, 0, 0f)
    NativeEngine.nativeLive(NativeEngine.LIVE_VIBRATO, ArrangerApi.LIVE_SLOT, 0, 0f)
    NativeEngine.nativeArrCommand(ArrangerApi.CMD_STOP, 0, 0)
    NativeEngine.nativeLive(NativeEngine.LIVE_ALL_OFF, 0, 0, 0f)
    if (h.vm.playing) h.vm.stop()
    h.render(1.5)
    NativeEngine.nativeResetDsp()
    h.render(0.05)
}
