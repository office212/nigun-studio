package studio.nigun.ui.perform

import android.content.pm.ActivityInfo
import android.content.res.Configuration
import android.os.Looper
import androidx.lifecycle.ViewModelProvider
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import studio.nigun.MainActivity
import studio.nigun.Screen
import studio.nigun.StudioViewModel
import studio.nigun.audio.NativeEngine
import studio.nigun.ui.StudioHarness
import studio.nigun.ui.StudioHarness.Companion.rms
import studio.nigun.ui.theme.LiveUi

/**
 * Turning the phone in the middle of playing: the real MainActivity (as on the phone), the band
 * running, then a rotation to landscape and back. The activity handles the rotation itself (it is
 * not recreated), the Play screen stays composed (its layout changes, the screen and its player do
 * not), and the band keeps sounding with no hole in the audio.
 */
@RunWith(RobolectricTestRunner::class) @GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "he-w411dp-h891dp-port-560dpi")
class RotationKeepsPlayingTest {
    @After fun restore() { LiveUi.enabled = true }

    private fun idle() = shadowOf(Looper.getMainLooper()).idle()

    /** 10 ms windows: the longest run of (near) silence, in ms */
    private fun longestSilenceMs(x: FloatArray, threshold: Double = 1e-4): Int {
        val w = 480; var run = 0; var best = 0
        for (i in 0 until x.size / w) { if (rms(x, i * w, (i + 1) * w) < threshold) { run++; best = maxOf(best, run) } else run = 0 }
        return best * 10
    }

    @Test fun rotatingMidPlayNeitherRecreatesNorStopsTheBand() {
        LiveUi.enabled = false
        val h = StudioHarness()           // a clean engine and project, as at a cold start
        h.vm.prefs.onboardingDone = true

        // the manifest: rotation is handled by the activity, not by recreating it
        val info = h.app.packageManager.getActivityInfo(android.content.ComponentName(h.app, MainActivity::class.java), 0)
        val needed = ActivityInfo.CONFIG_ORIENTATION or ActivityInfo.CONFIG_SCREEN_SIZE or ActivityInfo.CONFIG_SMALLEST_SCREEN_SIZE or ActivityInfo.CONFIG_SCREEN_LAYOUT
        assertEquals("MainActivity handles rotation itself", needed, info.configChanges and needed)

        val controller = Robolectric.buildActivity(MainActivity::class.java).setup()
        val activity = controller.get()
        val vm = ViewModelProvider(activity)[StudioViewModel::class.java]
        val deadline = System.currentTimeMillis() + 20_000
        while (vm.project.value == null && System.currentTimeMillis() < deadline) { idle(); Thread.sleep(10) }
        idle()
        assertEquals(Screen.PERFORM, vm.ui.value.screen)
        val player = vm.perform
        vm.perform.start(intro = false); idle()
        val audio = ArrayList<FloatArray>()
        audio += h.render(1.5).first
        assertTrue("the band plays before the rotation", rms(audio.last()) > 0.003)

        for (q in listOf("+land", "+port", "+land")) {
            RuntimeEnvironment.setQualifiers(q)
            controller.configurationChange(Configuration(activity.resources.configuration))
            idle()
            val now = controller.get()
            assertSame("$q: the activity is not recreated", activity, now)
            assertSame("$q: same view model", vm, ViewModelProvider(now)[StudioViewModel::class.java])
            assertSame("$q: same Play-screen controller", player, vm.perform)
            val land = activity.resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
            audio += h.render(1.5).first
            (vm.arranger as? studio.nigun.arranger.ArrangerControllerImpl)?.refreshState()
            println("  after $q: orientation ${if (land) "landscape" else "portrait"}, band running=${vm.arranger.ui.value.running}, rms ${"%.4f".format(rms(audio.last()))}")
            assertTrue("$q: the band is still running", vm.arranger.ui.value.running != 0)
            assertTrue("$q: the band still sounds", rms(audio.last()) > 0.003)
        }
        val all = audio.fold(FloatArray(0)) { a, b -> a + b }
        val gap = longestSilenceMs(all)
        println("  longest silence across three rotations: $gap ms")
        assertTrue("no hole in the music across rotations: $gap ms", gap <= 30)
        vm.perform.stop(ending = false); idle()
        // let the instrument recordings the app asked for finish loading before the activity goes
        // (a pack still loading keeps a poll on the main looper that would outlive this test)
        val until = System.currentTimeMillis() + 30_000
        var st = vm.audio.refreshLoading()
        while (st.busy && System.currentTimeMillis() < until) { h.render(0.05); idle(); Thread.sleep(20); st = vm.audio.refreshLoading() }
        assertTrue("instrument packs finished loading", !st.busy)
        // take the app's views off the window first: a Compose root left attached after the test keeps
        // later Compose tests in this process from ever going idle
        activity.findViewById<android.view.ViewGroup>(android.R.id.content).removeAllViews(); idle()
        controller.pause().stop().destroy(); idle()
        NativeEngine.nativeLive(NativeEngine.LIVE_ALL_OFF, 0, 0, 0f)
    }
}
