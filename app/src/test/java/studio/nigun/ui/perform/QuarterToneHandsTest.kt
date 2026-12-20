package studio.nigun.ui.perform

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import java.io.File
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.ln
import kotlin.math.pow
import kotlin.math.sqrt
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import studio.nigun.arranger.ChordMode
import studio.nigun.model.Maqamat
import studio.nigun.model.ScaleType
import studio.nigun.model.quarterToneStates
import studio.nigun.model.scaleKeys
import studio.nigun.switchMaqam
import studio.nigun.ui.StudioApp
import studio.nigun.ui.StudioHarness
import studio.nigun.ui.instruments.KeyGeo
import studio.nigun.ui.instruments.Player
import studio.nigun.ui.instruments.isBlack
import studio.nigun.ui.theme.LiveUi
import studio.nigun.ui.theme.NigunTheme

/** Pitch of a held note over time: the strongest partial near a nominal pitch, frame by frame (100 ms, Hann). */
object PitchTrack {
    /** cents from [hz] of the strongest partial within +-[range] c, per 100 ms frame (hop 50 ms), quiet frames left out */
    fun frames(x: FloatArray, hz: Double, range: Double = 150.0): List<Double> {
        val n = 4800; val hop = 2400
        val win = DoubleArray(n) { 0.5 - 0.5 * cos(2 * Math.PI * it / (n - 1)) }
        val out = ArrayList<Double>()
        var peakE = 0.0
        val energies = ArrayList<Pair<Int, Double>>()
        var i = 0
        while (i + n <= x.size) { var e = 0.0; for (k in 0 until n) e += x[i + k].toDouble() * x[i + k]; energies += i to e; peakE = maxOf(peakE, e); i += hop }
        for ((start, e) in energies) {
            if (e < peakE * 0.05) continue
            fun mag(c: Double): Double {
                val w = 2 * Math.PI * hz * 2.0.pow(c / 1200) / 48000; val cw = 2 * cos(w)
                var s1 = 0.0; var s2 = 0.0
                for (k in 0 until n) { val s0 = x[start + k] * win[k] + cw * s1 - s2; s2 = s1; s1 = s0 }
                return sqrt(maxOf(0.0, s1 * s1 + s2 * s2 - cw * s1 * s2))
            }
            var best = -range; var bm = -1.0
            var c = -range
            while (c <= range) { val m = mag(c); if (m > bm) { bm = m; best = c }; c += 3.0 }
            // refine around the coarse peak, then a parabola through the three best points
            var lo = best - 3; var fine = best; var fm = bm
            c = lo; while (c <= best + 3) { val m = mag(c); if (m > fm) { fm = m; fine = c }; c += 0.5 }
            val a = mag(fine - 0.5); val b = fm; val d = mag(fine + 0.5)
            val den = a - 2 * b + d
            out += fine + (if (abs(den) > 1e-12) 0.25 * (a - d) / den else 0.0)
        }
        return out
    }
    /**
     * The held note's pitch: the mean of the frames with the outer 15 % on each side left out (a plucked
     * course's three strands beat, and a decaying frame can lock onto a body resonance; a symmetric vibrato
     * keeps its centre).
     */
    fun mean(l: List<Double>): Double { val s = l.sorted(); val k = (s.size * 0.15).toInt(); return s.subList(k, s.size - k).average() }
}

/**
 * Round 5, acceptance: the quarter tone reaches the finger. Every measurement is a key pressed on screen
 * through the real Play-screen parts and the real engine, the sound rendered and its pitch measured.
 *  - piano layout (the Play screen's keyboard): choose the maqam, press the key the keyboard marks ½♭
 *  - maqam layout: the same key on the maqam keyboard
 *  - the quarter-tone buttons: a Hasidic scene (no quarter tones), E½♭ button, press E
 *  - the 24-tone keyboard: the E½♭ step in a major scale (retunes E), Rast's E½♭ step (Rast's own value)
 *  - the Arabic violin, kamancheh and ney: mean pitch of a held note with their vibrato on, within 3 c
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w891dp-h411dp-land-xxhdpi")
class QuarterToneHandsTest {
    @get:Rule val rule = createComposeRule()
    @After fun restore() { LiveUi.enabled = true }
    private lateinit var h: StudioHarness
    private val table = StringBuilder()
    private val problems = ArrayList<String>()
    private fun soft(ok: Boolean, what: String) { if (!ok) problems += what }
    /**
     * The instrument the table is measured on: a steady organ (no rotor, no vibrato), so what is measured is
     * the tuning the finger gets. The physical models add their own life on top: the qanun's three strings
     * per course are detuned against each other (1.6 c) and beat, a hard pluck starts sharp; the recorded
     * grand piano's samples sit up to ~5 c off equal temperament note by note (it is measured against its own
     * natural below); the bowed strings and the ney have their own test (mean pitch with vibrato).
     */
    private val TABLE_INSTRUMENT = "organ.soft"

    private val maqamat = listOf(ScaleType.MAQAM_RAST, ScaleType.MAQAM_BAYATI, ScaleType.MAQAM_SIKAH, ScaleType.MAQAM_SABA, ScaleType.MAQAM_HUZAM,
        ScaleType.MAQAM_IRAQ, ScaleType.MAQAM_SUZNAK, ScaleType.MAQAM_HIJAZ, ScaleType.MAQAM_NAHAWAND)

    private fun quietBand() {
        h.vm.arranger.stop(false)
        h.vm.arranger.setChordMode(ChordMode.OFF)
        rule.waitForIdle(); h.render(0.8)
    }

    /** Renders a held note and returns its mean pitch (cents from 12-TET) after [skip] seconds. */
    private fun holdAndMeasure(note: Int, seconds: Double = 1.2, skip: Double = 0.3, press: () -> Unit, release: () -> Unit): Pair<Double, List<Double>> {
        // only this note: what still rings from the last one (a qanun course rings on) is stopped first
        studio.nigun.audio.NativeEngine.nativeLive(studio.nigun.audio.NativeEngine.LIVE_ALL_OFF, 0, 0, 0f)
        h.render(0.5)
        press(); rule.waitForIdle()
        val (l, _) = h.render(seconds)
        release(); rule.waitForIdle(); h.render(0.5)
        val f0 = 440.0 * 2.0.pow((note - 69) / 12.0)
        // the strongest partial within 70 c of the pitch the project's tuning asks for (a neighbouring
        // semitone, ringing in a qanun's sympathetic strings, stays outside); a wrong pitch still shows
        val expect = h.project.tuning()[Math.floorMod(note, 12)].toDouble()
        val fr = PitchTrack.frames(l.copyOfRange((skip * 48000).toInt(), l.size), f0 * 2.0.pow(expect / 1200), 70.0).map { it + expect }
        println("  frames $note: " + fr.joinToString(" ") { String.format("%+.0f", it) } + "   tuning " + h.project.tuning()[Math.floorMod(note, 12)])
        return PitchTrack.mean(fr) to fr
    }

    private fun pianoPoint(note: Int, size: Size): Offset {
        val win = h.vm.perform.window
        val ww = size.width / win.visible
        val i0 = floor(win.first).toInt()
        val frac = win.first - i0
        val g = KeyGeo(Rect(-frac * ww, 0f, -frac * ww + (win.visible.toInt() + 2) * ww, size.height), Piano88.whites[i0], win.visible.toInt() + 2)
        return if (isBlack(note)) g.centerOf(note) else g.centerOf(note).copy(y = size.height * 0.88f)
    }

    private fun row(maqam: String, layout: String, key: String, table: Float, measured: Double) {
        this.table.appendLine(String.format("| %-10s | %-14s | %-8s | %+7.1f | %+7.1f | %+5.1f |", maqam, layout, key, table, measured, measured - table))
    }

    private fun header() {
        table.appendLine("| maqam      | layout         | key      | table c | measured | diff |")
        table.appendLine("|------------|----------------|----------|---------|----------|------|")
    }

    /** The scale's third degree above middle C (maqamat without quarter tones: Hijaz's F♯, Nahawand's E♭). */
    private fun thirdDegree(): Int { val p = h.project; val start = 60 + Math.floorMod(p.keyRoot - 60, 12); return p.scaleKeys(start, start + 12)[2].note }

    /** The quarter-tone keys of the current maqam in one octave from the tonic above middle C. */
    private fun markedKeys(): List<Int> {
        val p = h.project
        val start = 60 + Math.floorMod(p.keyRoot - 60, 12)
        val t = p.tuning()
        return (start until start + 12).filter { QuarterMarks.isQuarter(t[Math.floorMod(it, 12)]) }
    }

    @Test fun pianoLayoutAndButtonsOnThePlayScreen() {
        LiveUi.enabled = false
        h = StudioHarness()
        rule.setContent { NigunTheme(true) { Column(Modifier.fillMaxSize()) { QuarterToneRow(h.vm); Box(Modifier.weight(1f)) { StudioApp(h.vm) } } } }
        rule.waitForIdle()
        header()
        val keysNode = { rule.onNodeWithTag("perform.keys") }
        fun press(note: Int): Double {
            h.vm.perform.revealForTests(note); rule.waitForIdle()
            val sz = keysNode().fetchSemanticsNode().size
            val pt = pianoPoint(note, Size(sz.width.toFloat(), sz.height.toFloat()))
            return holdAndMeasure(note, press = { keysNode().performTouchInput { down(1, pt) } }, release = { keysNode().performTouchInput { up(1) } }).first
        }
        // 1. Rast and Bayati as scenes (one tap), the rest as the maqam picker sets them
        rule.onNodeWithTag("scene.scene.rast").performClick(); rule.waitForIdle()
        quietBand()
        h.vm.perform.setMelodyPreset(TABLE_INSTRUMENT); rule.waitForIdle()
        var failures = 0
        for (s in maqamat) {
            val m = Maqamat.forScale(s)!!
            if (s != ScaleType.MAQAM_RAST) { h.vm.switchMaqam(m, m.tonic); rule.waitForIdle(); quietBand() }
            val t = h.project.tuning()
            val keys = markedKeys().ifEmpty { listOf(thirdDegree()) }
            for (n in keys) {
                val c = press(n)
                val label = QuarterTones_label(n, t)
                row(m.nameEn, "piano", label, t[Math.floorMod(n, 12)], c)
                if (abs(c - t[Math.floorMod(n, 12)]) > 3) failures++
            }
        }
        // 2. the quarter-tone buttons: the Hasidic scene has no quarter tones; E½♭ by button, then E on the keyboard
        rule.onNodeWithTag("scene.scene.hasidic").performClick(); rule.waitForIdle()
        quietBand()
        h.vm.perform.setMelodyPreset(TABLE_INSTRUMENT); rule.waitForIdle()
        assertEquals(0, h.project.quarterToneStates()[4])
        rule.onNodeWithTag("qt.4").performClick(); rule.waitForIdle()
        assertEquals(-1, h.project.quarterToneStates()[4])
        val e = press(76)
        row("Hasidic", "button E½♭", "E5", -50f, e)
        soft(abs(e + 50) <= 3, "button E½♭ then E: $e")
        // B½♭ too (a second button), and half-sharp F (two taps)
        rule.onNodeWithTag("qt.11").performClick(); rule.waitForIdle()
        val b = press(71); row("Hasidic", "button B½♭", "B4", -50f, b); soft(abs(b + 50) <= 3, "B½♭ $b")
        rule.onNodeWithTag("qt.5").performClick(); rule.onNodeWithTag("qt.5").performClick(); rule.waitForIdle()
        val f = press(77); row("Hasidic", "button F½♯", "F5", 50f, f); soft(abs(f - 50) <= 3, "F½♯ $f")
        // the buttons are part of a saved scene: save, go elsewhere, come back
        val sc = h.vm.perform.saveScene("mine")
        rule.onNodeWithTag("scene.scene.pop").performClick(); rule.waitForIdle(); quietBand()
        h.vm.perform.applyScene(sc); rule.waitForIdle(); quietBand()
        h.vm.perform.setMelodyPreset(TABLE_INSTRUMENT); rule.waitForIdle()
        val again = press(76); row("my scene", "saved buttons", "E5", -50f, again); soft(abs(again + 50) <= 3, "scene kept E½♭: $again")
        // reset: back to the scale's own E
        rule.onNodeWithTag("qt.reset").performClick(); rule.waitForIdle()
        println("after reset: tuning " + h.project.tuning().joinToString() + " offsets " + h.project.scaleOffsets + " custom " + h.project.customCents)
        val nat = press(76); row("Hasidic", "reset", "E5", 0f, nat); soft(abs(nat) <= 3, "reset $nat")
        // the recorded grand piano: E½♭ by button against the same key natural (its own intonation)
        h.vm.perform.setMelodyPreset("piano.grand"); rule.waitForIdle(); h.render(0.5)
        val pNat = press(76)
        rule.onNodeWithTag("qt.4").performClick(); rule.waitForIdle()
        val pQ = press(76)
        row("Hasidic", "piano.grand E½♭", "E5", -50f, pQ - pNat)
        this.table.appendLine(String.format("|            | (piano itself) | E5 nat. |    0.0 | %+7.1f |       |", pNat))
        soft(abs(pQ - pNat + 50) <= 3, "piano E½♭ against its own E: ${pQ - pNat}")
        rule.onNodeWithTag("qt.reset").performClick(); rule.waitForIdle()
        h.vm.perform.setMelodyPreset(TABLE_INSTRUMENT); rule.waitForIdle()
        // 3. buttons in a maqam: Rast's E½♭ to natural and back to Rast's own -45.4
        h.vm.switchMaqam(Maqamat.forScale(ScaleType.MAQAM_RAST)!!, 0); rule.waitForIdle(); quietBand()
        assertEquals(-1, h.project.quarterToneStates()[4])
        rule.onNodeWithTag("qt.4").performClick(); rule.onNodeWithTag("qt.4").performClick(); rule.waitForIdle()   // ½♭ -> ½♯ -> natural
        val rn = press(76); row("Rast", "button natural", "E5", 0f, rn); soft(abs(rn) <= 3, "Rast E natural $rn")
        rule.onNodeWithTag("qt.4").performClick(); rule.waitForIdle()
        val rq = press(76); row("Rast", "button ½♭", "E5", h.project.tuning()[4], rq)
        assertEquals("Rast's own E½♭ restored", Maqamat.forScale(ScaleType.MAQAM_RAST)!!.let { studio.nigun.model.MaqamTuning.table(it, 0, h.project.school, h.project.descent)[4] }, h.project.tuning()[4], 0.01f)
        soft(abs(rq - h.project.tuning()[4]) <= 3, "Rast E½♭ $rq")
        println("QUARTER TONES FROM THE FINGER (piano layout and buttons)\n$table")
        File("build/quartertones-piano.md").writeText(table.toString())
        assertEquals("keys off the table by more than 3 c:\n$table\n$problems", 0, failures + problems.size)
    }

    @Test fun maqamAnd24ToneKeyboards() {
        LiveUi.enabled = false
        h = StudioHarness()
        h.vm.perform.ensureReady()
        rule.setContent {
            NigunTheme(true) {
                Column(Modifier.fillMaxSize()) {
                    QuarterToneRow(h.vm)
                    KeyboardLayoutSwitch(h.vm, Modifier.fillMaxWidth())
                    Box(Modifier.weight(1f)) {
                        val pc = remember { Player(h.vm, PerformSink(h.vm), null) }
                        val p by h.vm.project.collectAsState()
                        pc.project = p!!
                        val lay = h.vm.perform.keyboardLayout
                        if (lay == KeyboardLayout.PIANO) ScrollKeyboard(pc, h.vm.perform.window) else MaqamKeyboard(h.vm, pc, lay)
                    }
                }
            }
        }
        rule.waitForIdle()
        header()
        rule.onNodeWithTag("kb.MAQAM").performClick(); rule.waitForIdle()
        assertEquals(KeyboardLayout.MAQAM, h.vm.perform.keyboardLayout)
        assertEquals("the layout is kept", "MAQAM", h.vm.prefs.keyboardLayout)
        h.vm.perform.setMelodyPreset(TABLE_INSTRUMENT); rule.waitForIdle()
        val density = rule.density.density
        var failures = 0
        fun pressLayout(tag: String, id: Int, note: Int, q24: Boolean): Double {
            val node = rule.onNodeWithTag(tag)
            val sz = node.fetchSemanticsNode().size
            val size = Size(sz.width.toFloat(), sz.height.toFloat())
            val keys = if (q24) LayoutKeys.q24(h.project, h.vm.perform.window.lowNote, size, density, false)
                else LayoutKeys.maqam(h.project, h.vm.perform.window.lowNote, size, density, false)
            val k = keys.first { it.id == id }
            val pt = Offset(k.rect.center.x, k.rect.top + k.rect.height * 0.8f)
            return holdAndMeasure(note, press = { node.performTouchInput { down(1, pt) } }, release = { node.performTouchInput { up(1) } }).first
        }
        for (s in maqamat) {
            val m = Maqamat.forScale(s)!!
            h.vm.switchMaqam(m, m.tonic); rule.waitForIdle(); quietBand()
            h.vm.perform.window.first = Piano88.whiteIndex(60 + Math.floorMod(m.tonic - 60, 12) - 1).toFloat()
            rule.waitForIdle()
            val t = h.project.tuning()
            val keys = markedKeys().ifEmpty { listOf(thirdDegree()) }
            for (n in keys) {
                val c = pressLayout("perform.maqamKeys", n, n, false)
                row(m.nameEn, "maqam keys", QuarterTones_label(n, t), t[Math.floorMod(n, 12)], c)
                if (abs(c - t[Math.floorMod(n, 12)]) > 3) failures++
            }
        }
        // the 24-tone keyboard: a major scale (no quarter tones), the E½♭ step retunes E and plays it
        rule.onNodeWithTag("kb.QUARTER24").performClick(); rule.waitForIdle()
        h.vm.setKey(0, ScaleType.MAJOR); rule.waitForIdle(); quietBand()
        h.vm.perform.window.first = Piano88.whiteIndex(60).toFloat(); rule.waitForIdle()
        val eq = pressLayout("perform.q24", 2 * 64 - 1, 64, true)
        row("Major", "24-tone", "E4½♭", -50f, eq); if (abs(eq + 50) > 3) failures++
        val cq = pressLayout("perform.q24", 2 * 60 + 1, 60, true)
        row("Major", "24-tone", "C4½♯", 50f, cq); if (abs(cq - 50) > 3) failures++
        val en = pressLayout("perform.q24", 2 * 64, 64, true)
        row("Major", "24-tone", "E4", 0f, en); if (abs(en) > 3) failures++
        // in Rast the E½♭ step is Rast's own E (no retuning)
        h.vm.switchMaqam(Maqamat.forScale(ScaleType.MAQAM_RAST)!!, 0); rule.waitForIdle(); quietBand()
        val before = h.project.tuning()[4]
        val rq = pressLayout("perform.q24", 2 * 64 - 1, 64, true)
        row("Rast", "24-tone", "E4½♭", before, rq); if (abs(rq - before) > 3) failures++
        assertEquals("Rast's E untouched by its own step", before, h.project.tuning()[4], 0.01f)
        println("QUARTER TONES FROM THE FINGER (maqam and 24-tone layouts)\n$table")
        File("build/quartertones-layouts.md").writeText(table.toString())
        assertEquals("keys off the table by more than 3 c:\n$table", 0, failures)
    }

    @Test fun arabicBowedAndNeyCentreOnTheTable() {
        LiveUi.enabled = false
        h = StudioHarness()
        rule.setContent { NigunTheme(true) { StudioApp(h.vm) } }
        rule.waitForIdle()
        // the takht scene: Bayati on D, E½♭
        rule.onNodeWithTag("scene.scene.takht").performClick(); rule.waitForIdle()
        quietBand()
        val keysNode = { rule.onNodeWithTag("perform.keys") }
        val out = StringBuilder("| instrument | vibrato (preset) | mean c | table c | diff | swing c (5-95 %) |\n|---|---|---|---|---|---|\n")
        var bad = 0
        for (pr in listOf("violin.arabic.tarab", "violin.arabic", "kamancheh", "wind.ney", "rebab", "violin.arabic.double")) {
            h.vm.perform.setMelodyPreset(pr); rule.waitForIdle()
            h.render(0.6)
            val n = 76
            h.vm.perform.revealForTests(n); rule.waitForIdle()
            val sz = keysNode().fetchSemanticsNode().size
            val pt = pianoPoint(n, Size(sz.width.toFloat(), sz.height.toFloat()))
            val (mean, fr) = holdAndMeasure(n, seconds = 3.0, skip = 0.8, press = { keysNode().performTouchInput { down(1, pt) } }, release = { keysNode().performTouchInput { up(1) } })
            val tab = h.project.tuning()[4].toDouble()
            val sorted = fr.sorted()
            val swing = (sorted[(sorted.size * 0.95).toInt().coerceAtMost(sorted.size - 1)] - sorted[(sorted.size * 0.05).toInt()]) / 2
            val vib = studio.nigun.instruments.Presets.byId(pr)!!.params[studio.nigun.audio.TrackParam.LFO_PITCH] ?: 0f
            out.appendLine(String.format("| %s | ±%.0f c | %+.1f | %+.1f | %+.1f | ±%.1f |", pr, vib, mean, tab, mean - tab, swing))
            if (abs(mean - tab) > 3) bad++
        }
        println("HELD E½♭ (Bayati on D), mean pitch with vibrato\n$out")
        File("build/quartertones-bowed.md").writeText(out.toString())
        assertEquals("instruments off the half-flat:\n$out", 0, bad)
    }

    @Suppress("FunctionName")
    private fun QuarterTones_label(n: Int, t: FloatArray) = studio.nigun.model.QuarterTones.noteLabel(n, t[Math.floorMod(n, 12)], false)
}
