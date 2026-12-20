package studio.nigun.ui.play

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import studio.nigun.model.ScaleType
import studio.nigun.model.TrackType
import studio.nigun.model.noteName
import studio.nigun.ui.StudioHarness
import studio.nigun.ui.instruments.Stage
import studio.nigun.ui.screens.PlayScreenContent
import studio.nigun.ui.theme.C
import studio.nigun.ui.theme.LiveUi
import studio.nigun.ui.theme.NigunTheme

/**
 * What a player can actually reach on every drawn melodic instrument, measured by touching it:
 * a grid of taps over the drawn instrument gives the notes visible without scrolling; the octave
 * buttons are then pressed to the ends to get the reachable range. Fails if an instrument shows
 * less than its minimum or cannot reach its real range. Writes docs/RANGES.md.
 */
object RangeProbe {
    /** minimum visible span (semitones, lowest to highest note) on an S25 Ultra in landscape */
    fun minVisible(id: String): Int = when (id) {
        "piano", "epiano", "harpsichord", "synth", "organ.tonewheel", "organ.church", "mallets" -> 30
        "accordion" -> 24
        "guitar", "bass", "bouzouki", "saz", "buzuq", "oud", "violin", "violin.arabic", "cello" -> 24
        "qanun", "santur", "harp" -> 30
        "rebab" -> 18
        else -> 12 // winds: one register of fingerings; the octave buttons give the rest
    }

    fun realRange(id: String): IntRange = studio.nigun.ui.instruments.InstrumentRanges.real(id)

    val bowed = setOf("violin", "violin.arabic", "cello", "rebab")
    val winds = setOf("ney", "kawala", "mizmar", "clarinet", "flute", "sax", "trumpet")

    /** Bowed: open strings to the end of the fingerboard (12 semitones of stopping), per octave setting. */
    fun bowedRange(id: String, octave: Int): IntRange {
        val t = studio.nigun.ui.instruments.Necks.of(id).tuning.map { it + (octave - 4) * 12 }
        return t.min()..(t.max() + 12)
    }
    /** Winds: every fingering (holes or valves), register key and breath, in a major scale on C. */
    fun windRange(id: String, octave: Int): IntRange {
        val spec = studio.nigun.ui.instruments.Winds.of(id)
        val notes = HashSet<Int>()
        for (mask in 0 until (1 shl spec.holes)) for (reg in listOf(false, true)) for (br in listOf(0.3f, 0.9f)) {
            val cov = BooleanArray(spec.holes) { (mask shr it) and 1 == 1 }
            val d = studio.nigun.ui.instruments.Winds.degree(spec, cov, reg, br)
            notes += ScaleType.MAJOR.degreeToPitch(0, d, 12 * (octave + spec.octaveOffset))
        }
        return notes.min()..notes.max()
    }
}

@RunWith(RobolectricTestRunner::class) @GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "en-w891dp-h411dp-land-xxhdpi")
class InstrumentRangeTest {
    /** LiveUi is a process-wide switch: put it back so later test classes keep their frame loops */
    @org.junit.After fun restoreLiveUi() { studio.nigun.ui.theme.LiveUi.enabled = true }
    @get:Rule val rule = createComposeRule()

    @Test fun everyInstrumentShowsAndReachesItsRange() {
        LiveUi.enabled = false
        val h = StudioHarness()
        h.vm.setKey(0, ScaleType.MAQAM_RAST)  // played in a maqam, as a qanun or harp would be
        val sink = RecSink(h.vm)
        var id by androidx.compose.runtime.mutableStateOf("piano")
        rule.setContent { NigunTheme(true) { Box(Modifier.fillMaxSize().background(C.bg)) { PlayScreenContent(h.vm, id, sink) } } }
        val rows = ArrayList<String>()
        val bad = ArrayList<String>()
        for (i in Stage.drawn.filter { !Stage.isPercussion(it) }) {
            h.vm.selectTrack(h.project.tracks.first { it.type == TrackType.INSTRUMENT }.id)
            h.vm.prefs.setInstrumentView(i, "instrument")
            id = "x"; rule.waitForIdle(); id = i; rule.waitForIdle()
            fun probe(): Set<Int> {
                sink.clear()
                val nodes = rule.onAllNodes(SemanticsMatcher("stage canvas") { n -> n.config.getOrNull(SemanticsProperties.TestTag)?.startsWith("stage.") == true })
                val count = nodes.fetchSemanticsNodes().size
                for (k in 0 until count) {
                    val node = nodes[k]
                    val sz = node.fetchSemanticsNode().size
                    val nx = 36; val ny = 10
                    for (gx in 0 until nx) for (gy in 0 until ny) {
                        val p = Offset(sz.width * (gx + 0.5f) / nx, sz.height * (gy + 0.5f) / ny)
                        node.performTouchInput { down(p); up() }
                    }
                }
                rule.waitForIdle()
                return sink.notes().toSet()
            }
            val octs = studio.nigun.ui.instruments.InstrumentRanges.octaves(i)
            val home = studio.nigun.ui.instruments.InstrumentRanges.home(i)
            val formula = i in RangeProbe.bowed || i in RangeProbe.winds
            fun fr(o: Int) = if (i in RangeProbe.bowed) RangeProbe.bowedRange(i, o) else RangeProbe.windRange(i, o)
            val visible: Set<Int> = if (formula) fr(home).toSet() else probe()
            val reach = HashSet(visible)
            if (formula) octs.forEach { reach += fr(it) } else
            // octave buttons to both ends
            for (dir in listOf("−", "+")) {
                repeat(8) {
                    val b = rule.onAllNodesWithContentDescription(octaveDesc(h)).fetchSemanticsNodes()
                    if (b.isEmpty()) return@repeat
                    val btn = rule.onAllNodesWithContentDescription(octaveDesc(h))[if (dir == "−") 0 else b.size - 1]
                    btn.performClick(); rule.waitForIdle()
                    reach += probe()
                }
            }
            val span = if (visible.isEmpty()) 0 else visible.max() - visible.min()
            val real = RangeProbe.realRange(i)
            val reachOk = reach.isNotEmpty() && reach.min() <= real.first && reach.max() >= real.last
            val visOk = span >= RangeProbe.minVisible(i)
            rows += "| $i | ${if (visible.isEmpty()) "—" else noteName(visible.min()) + "–" + noteName(visible.max())} | $span | ${RangeProbe.minVisible(i)} | " +
                "${if (reach.isEmpty()) "—" else noteName(reach.min()) + "–" + noteName(reach.max())} | ${noteName(real.first)}–${noteName(real.last)} | ${if (formula) "fingerings" else "touch"} | ${if (visOk && reachOk) "ok" else "FAIL"} |"
            if (!visOk) bad += "$i shows $span semitones, needs ${RangeProbe.minVisible(i)}"
            if (!reachOk) bad += "$i reaches ${reach.minOrNull()?.let(::noteName)}–${reach.maxOrNull()?.let(::noteName)}, real range ${noteName(real.first)}–${noteName(real.last)}"
        }
        File("../docs").takeIf { it.isDirectory }?.let { d ->
            File(d, "RANGES.md").writeText(
                "# Instrument ranges — measured by touch\n\nGenerated by `InstrumentRangeTest` (app/src/test): every drawn melodic instrument is shown at Galaxy S25 Ultra " +
                    "landscape size and tapped on a 36 × 10 grid; the notes it plays are the visible range. The octave buttons are then pressed to both ends " +
                    "for the reachable range. Bowed and wind instruments only sound with a bow or breath touch, so for them every fingering and stopping position is enumerated from the same functions the views use (`Necks`, `Winds.degree`). Minimum visible span and the real range of each instrument are written in the test.\n\n" +
                    "| Instrument | Visible | Span | Min span | Reachable | Real range | Measured by | Result |\n|---|---|---|---|---|---|---|---|\n" + rows.joinToString("\n") + "\n")
        }
        println(rows.joinToString("\n"))
        assertTrue("ranges:\n" + bad.joinToString("\n"), bad.isEmpty())
    }

    private fun octaveDesc(h: StudioHarness) = h.app.getString(studio.nigun.R.string.octave)
}
