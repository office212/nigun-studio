package studio.nigun.ui.live

import android.content.res.Configuration
import android.os.Looper
import android.view.KeyEvent
import android.view.WindowManager
import androidx.lifecycle.ViewModelProvider
import java.io.File
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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
 * The live mode as a stage for a whole evening, on the real MainActivity: the screen stays on while it is
 * open (FLAG_KEEP_SCREEN_ON) and not after, Back asks instead of leaving, a page turner turns songs, and
 * rotating in the middle of a song neither recreates anything nor stops the band (as RotationKeepsPlayingTest
 * for the Play screen).
 */
@RunWith(RobolectricTestRunner::class) @GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "he-w891dp-h411dp-land-560dpi")
class LiveStageTest {
    @After fun restore() { LiveUi.enabled = true }

    private fun idle() = shadowOf(Looper.getMainLooper()).idle()

    private fun longestSilenceMs(x: FloatArray, threshold: Double = 1e-4): Int {
        val w = 480; var run = 0; var best = 0
        for (i in 0 until x.size / w) { if (rms(x, i * w, (i + 1) * w) < threshold) { run++; best = maxOf(best, run) } else run = 0 }
        return best * 10
    }

    @Test fun screenStaysOnBackAsksPageTurnerTurnsAndRotationKeepsPlaying() {
        LiveUi.enabled = false
        val app = androidx.test.core.app.ApplicationProvider.getApplicationContext<android.app.Application>()
        listOf("setlists.json", "setlists.json.bak").forEach { File(app.filesDir, it).delete() }
        val h = StudioHarness()
        h.vm.prefs.onboardingDone = true

        val controller = Robolectric.buildActivity(MainActivity::class.java).setup()
        val activity = controller.get()
        val vm = ViewModelProvider(activity)[StudioViewModel::class.java]
        val deadline = System.currentTimeMillis() + 20_000
        while (vm.project.value == null && System.currentTimeMillis() < deadline) { idle(); Thread.sleep(10) }
        idle()
        fun keepOn() = activity.window.attributes.flags and WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON != 0
        assertFalse("the Play screen lets the screen sleep", keepOn())

        vm.navigate(Screen.LIVE); idle()
        assertEquals(Screen.LIVE, vm.ui.value.screen)
        assertTrue("FLAG_KEEP_SCREEN_ON while the live mode is open", keepOn())
        println("  live mode open: FLAG_KEEP_SCREEN_ON = ${keepOn()}")
        // the first evening (made from the three wedding scenes when there is none)
        assertEquals(3, vm.live.songs.size)

        // Back asks (a dialog), it does not leave the stage
        activity.onBackPressedDispatcher.onBackPressed(); idle()
        assertEquals("Back does not leave the live mode", Screen.LIVE, vm.ui.value.screen)
        // Back again answers the question with "stay" (the question is drawn on the stage, not in a dialog window)
        activity.onBackPressedDispatcher.onBackPressed(); idle()
        assertEquals("still on the stage", Screen.LIVE, vm.ui.value.screen)
        // and the next Back asks again rather than leaving
        activity.onBackPressedDispatcher.onBackPressed(); idle()
        assertEquals(Screen.LIVE, vm.ui.value.screen)
        activity.onBackPressedDispatcher.onBackPressed(); idle()

        // a Bluetooth page turner: Page Down = next song (band stopped: at once)
        val down = KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_PAGE_DOWN)
        assertTrue(activity.dispatchKeyEvent(down)); activity.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_PAGE_DOWN)); idle()
        assertEquals("Page Down turned to song 2", 1, vm.live.songIndex)
        activity.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_PAGE_UP)); idle()
        assertEquals("Page Up back to song 1", 0, vm.live.songIndex)
        // volume keys: the phone's volume unless chosen in the setlist sheet
        assertFalse(vm.live.handleKey(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_VOLUME_UP)))
        vm.live.volumeKeysTurn = true
        assertTrue(vm.live.handleKey(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_VOLUME_UP)))
        assertEquals(1, vm.live.songIndex)
        vm.live.volumeKeysTurn = false
        vm.live.goTo(0); idle()

        // the band plays; three rotations
        vm.perform.start(intro = false); idle()
        val live = vm.live
        val audio = ArrayList<FloatArray>()
        audio += h.render(1.5).first
        assertTrue("the band plays before the rotation", rms(audio.last()) > 0.003)
        for (q in listOf("+port", "+land", "+port")) {
            RuntimeEnvironment.setQualifiers(q)
            controller.configurationChange(Configuration(activity.resources.configuration))
            idle()
            assertSame("$q: not recreated", activity, controller.get())
            assertSame("$q: same live controller", live, vm.live)
            assertEquals("$q: still on the live screen", Screen.LIVE, vm.ui.value.screen)
            assertTrue("$q: the screen still stays on", keepOn())
            audio += h.render(1.5).first
            (vm.arranger as? studio.nigun.arranger.ArrangerControllerImpl)?.refreshState()
            assertTrue("$q: the band is still running", vm.arranger.ui.value.running != 0)
            assertTrue("$q: the band still sounds", rms(audio.last()) > 0.003)
            println("  after $q: band running=${vm.arranger.ui.value.running}, rms %.4f".format(rms(audio.last())))
        }
        val all = audio.fold(FloatArray(0)) { a, b -> a + b }
        val gap = longestSilenceMs(all)
        println("  longest silence across three rotations in the live mode: $gap ms")
        assertTrue("no hole across rotations: $gap ms", gap <= 30)

        // leaving: the screen may sleep again
        vm.tab(Screen.PERFORM); idle()
        assertFalse("FLAG_KEEP_SCREEN_ON cleared after leaving", keepOn())
        vm.perform.stop(ending = false); idle()
        settlePacks(h, vm, h.vm)
        activity.findViewById<android.view.ViewGroup>(android.R.id.content).removeAllViews(); idle()
        controller.pause().stop().destroy(); idle()
        NativeEngine.nativeLive(NativeEngine.LIVE_ALL_OFF, 0, 0, 0f)
    }
}
