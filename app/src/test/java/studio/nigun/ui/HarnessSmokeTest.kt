package studio.nigun.ui

import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class HarnessSmokeTest {
    @Test fun demoPlaysThroughTheWholeStack() {
        val h = StudioHarness()
        assertTrue(h.project.tracks.size == 6)
        h.playFromStart()
        val (l, r) = h.render(2.0)
        val rms = StudioHarness.rms(l)
        println("demo through ViewModel->JNI->engine: rms ${"%.4f".format(rms)} (${"%.1f".format(StudioHarness.db(rms))} dBFS)")
        assertTrue("demo is audible", rms > 0.01)
        assertTrue(StudioHarness.rms(r) > 0.01)
    }
}
