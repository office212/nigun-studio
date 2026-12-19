package studio.nigun.ui.play

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.junit4.ComposeContentTestRule
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.text.TextLayoutResult
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import studio.nigun.model.ScaleType
import studio.nigun.model.TrackType
import studio.nigun.ui.StudioHarness
import studio.nigun.ui.instruments.Stage
import studio.nigun.ui.screens.PlayScreenContent
import studio.nigun.ui.theme.C
import studio.nigun.ui.theme.NigunTheme

/** No text on the Play screen is cut off, for every instrument and both views. */
object TextFit {
    fun check(rule: ComposeContentTestRule) {
        val h = StudioHarness()
        h.vm.setKey(0, ScaleType.MAQAM_RAST)
        var id by mutableStateOf("piano")
        var dark by mutableStateOf(true)
        rule.setContent { NigunTheme(dark) { Box(Modifier.fillMaxSize().background(C.bg)) { PlayScreenContent(h.vm, id) } } }
        val bad = ArrayList<String>()
        for (pads in listOf(false, true)) for (i in Stage.drawn) {
            val drums = Stage.isPercussion(i)
            h.vm.selectTrack(h.project.tracks.first { if (drums) it.type == TrackType.DRUMS else it.type == TrackType.INSTRUMENT }.id)
            h.vm.prefs.setInstrumentView(i, if (pads) "pads" else "instrument")
            id = "x"; rule.waitForIdle(); id = i; rule.waitForIdle()
            val nodes = rule.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsActions.GetTextLayoutResult)).fetchSemanticsNodes()
            for (n in nodes) {
                val results = ArrayList<TextLayoutResult>()
                n.config.getOrNull(SemanticsActions.GetTextLayoutResult)?.action?.invoke(results)
                val text = n.config.getOrNull(SemanticsProperties.Text)?.joinToString() ?: "?"
                // didOverflowWidth is always true for text measured with unbounded width (inside a scrolling
                // row), so compare the text's own width with the space it got instead
                if (results.any { r -> r.multiParagraph.maxIntrinsicWidth > r.size.width + 1.5f && r.lineCount == 1 || r.multiParagraph.didExceedMaxLines || (0 until r.lineCount).any { r.isLineEllipsized(it) } }) bad += "$i${if (pads) " (pads)" else ""}: \"$text\" " + results.joinToString { "need ${it.multiParagraph.maxIntrinsicWidth} got ${it.size} lines ${it.lineCount}" }
            }
        }
        assertTrue("cut-off text:\n" + bad.distinct().joinToString("\n"), bad.isEmpty())
    }
}

@RunWith(RobolectricTestRunner::class) @GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "en-w411dp-h860dp-port-xhdpi")
class PlayTextFitEnPortTest { @get:Rule val rule = createComposeRule(); @Test fun fits() = TextFit.check(rule) }

@RunWith(RobolectricTestRunner::class) @GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "iw-w411dp-h860dp-port-xhdpi")
class PlayTextFitHePortTest { @get:Rule val rule = createComposeRule(); @Test fun fits() = TextFit.check(rule) }

@RunWith(RobolectricTestRunner::class) @GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "en-w860dp-h411dp-land-xhdpi")
class PlayTextFitEnLandTest { @get:Rule val rule = createComposeRule(); @Test fun fits() = TextFit.check(rule) }

@RunWith(RobolectricTestRunner::class) @GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "iw-w860dp-h411dp-land-xhdpi")
class PlayTextFitHeLandTest { @get:Rule val rule = createComposeRule(); @Test fun fits() = TextFit.check(rule) }
