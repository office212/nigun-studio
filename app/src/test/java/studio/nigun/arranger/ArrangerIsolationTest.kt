package studio.nigun.arranger

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import studio.nigun.audio.NativeEngine
import studio.nigun.ui.StudioHarness

/**
 * A new arranger controller starts the band in the variation it shows, whatever variation the engine's
 * band was left in (the engine is one per process and keeps its variation between starts; it outlives a
 * controller, as a view model can be rebuilt while the process lives). Round 6: ChordPadTest's takht
 * failed when run after PerformFlowTest: the screen said Main A, the engine still played Main D, whose
 * bass walks (the Bayati window: F 52 % / D 47 % instead of D 100 %).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ArrangerIsolationTest {
    @After fun restore() {
        studio.nigun.ui.theme.LiveUi.enabled = true
        NativeEngine.nativeArrCommand(ArrangerApi.CMD_VARIATION, 0, 0)
    }

    private fun engineVariation(): Int = IntArray(16).also { NativeEngine.nativeArrState(it) }[ArrangerApi.ST_VARIATION]

    @Test fun aNewControllerStartsInTheVariationItShows() {
        studio.nigun.ui.theme.LiveUi.enabled = false
        val first = StudioHarness()
        first.vm.perform.selectStyle("pop.8beat"); first.idle()
        first.vm.arranger.variation(3); first.idle()
        first.render(0.05)
        assertEquals("the first controller left the band in Main D", 3, engineVariation())
        val second = StudioHarness()
        second.vm.perform.selectStyle("pop.8beat"); second.idle()
        second.render(0.05)
        assertEquals("the new controller shows Main A", 0, second.vm.arranger.ui.value.variation)
        assertEquals("and the engine's band starts in Main A", 0, engineVariation())
        second.vm.perform.start(intro = false); second.idle()
        second.render(0.3)
        assertEquals("playing Main A", 0, engineVariation())
        NativeEngine.nativeArrCommand(ArrangerApi.CMD_STOP, 0, 0); second.render(0.05)
    }
}
