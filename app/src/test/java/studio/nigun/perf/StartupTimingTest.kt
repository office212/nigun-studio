package studio.nigun.perf

import android.os.Looper
import androidx.lifecycle.ViewModelProvider
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import studio.nigun.MainActivity
import studio.nigun.StartupTrace
import studio.nigun.StudioViewModel
import studio.nigun.audio.NativeEngine
import studio.nigun.ui.theme.LiveUi

/**
 * The app's real start on the host: MainActivity through Robolectric (create, start, resume, first
 * layout and draw), the view model, the project, the engine (host build), and the Play screen. Twice:
 * the first start after install (no project yet: the demo is built; no PCM cache: packs decode) and a
 * later start (the project and the cache exist). Prints StartupTrace's sections and the wall-clock
 * time to the first frame and to the Play screen drawn with the project.
 *
 * Host numbers (JVM + Robolectric on a shared x86 machine, interpreted/JIT-warming code, a software
 * canvas) are NOT the phone's: the phone reports its own in Settings. They show which steps cost what,
 * relative to each other, and that nothing slow stayed on the main thread.
 */
@RunWith(RobolectricTestRunner::class) @GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-port-560dpi")
class StartupTimingTest {
    @After fun restore() { LiveUi.enabled = true }
    private fun idle() = shadowOf(Looper.getMainLooper()).idle()

    /**
     * What a vsync does on the phone: measure, lay out and draw the window, then ViewRootImpl tells the
     * draw listeners (Robolectric runs no draw pass of its own).
     */
    private fun drawFrame(activity: android.app.Activity) {
        val decor = activity.window.decorView
        val w = 1440; val h = 3120
        decor.measure(android.view.View.MeasureSpec.makeMeasureSpec(w, android.view.View.MeasureSpec.EXACTLY),
            android.view.View.MeasureSpec.makeMeasureSpec(h, android.view.View.MeasureSpec.EXACTLY))
        decor.layout(0, 0, w, h)
        decor.draw(android.graphics.Canvas(bitmap))
        android.view.ViewTreeObserver::class.java.getDeclaredMethod("dispatchOnDraw").apply { isAccessible = true }.invoke(decor.viewTreeObserver)
    }
    private val bitmap by lazy { android.graphics.Bitmap.createBitmap(1440, 3120, android.graphics.Bitmap.Config.ARGB_8888) }

    private class Run(val firstFrameMs: Double, val fullyDrawnMs: Double, val melodyReadyMs: Double, val report: String)

    private fun launch(label: String): Run {
        StartupTrace.resetForTests()
        val t0 = System.nanoTime()
        fun ms() = (System.nanoTime() - t0) / 1e6
        val controller = Robolectric.buildActivity(MainActivity::class.java).setup()
        val setupMs = ms()
        val activity = controller.get()
        val vm = ViewModelProvider(activity)[StudioViewModel::class.java]
        val projectAtFirstFrame = vm.project.value != null
        drawFrame(activity)
        val drawMs = ms() - setupMs
        var firstFrame = if (StartupTrace.firstFrameMs >= 0) ms() else -1.0
        var fully = -1.0
        var melody = -1.0
        val deadline = System.currentTimeMillis() + 60_000
        while (System.currentTimeMillis() < deadline && (fully < 0 || melody < 0)) {
            idle()
            // Robolectric draws when the looper runs a frame: force one per turn, as vsync would
            drawFrame(activity)
            if (firstFrame < 0 && StartupTrace.firstFrameMs >= 0) firstFrame = ms()
            if (fully < 0 && StartupTrace.fullyDrawnMs >= 0) fully = ms()
            vm.audio.refreshLoading()   // (the app polls on a delayed post; Robolectric's paused clock never runs those)
            if (melody < 0 && StartupTrace.melodyReadyMs >= 0) melody = ms()
            NativeEngine.nativeRenderBlock(FloatArray(192), FloatArray(192), null)
            Thread.sleep(2)
        }
        val r = Run(firstFrame, fully, melody, StartupTrace.report())
        println("=== $label: first frame %.0f ms, Play screen with the project drawn %.0f ms, melody instrument ready %.0f ms (wall clock from buildActivity)".format(firstFrame, fully, melody))
        println("    activity create/start/resume (incl. the view model) %.0f ms; first measure+layout+draw %.0f ms; project already open at the first frame: %s".format(setupMs, drawMs, projectAtFirstFrame))
        println(r.report)
        // finish loading, then a clean exit as on the phone (the view model is cleared)
        val until = System.currentTimeMillis() + 30_000
        var st = vm.audio.refreshLoading()
        while (st.busy && System.currentTimeMillis() < until) { idle(); Thread.sleep(20); st = vm.audio.refreshLoading() }
        activity.findViewById<android.view.ViewGroup>(android.R.id.content).removeAllViews(); idle()
        controller.pause().stop().destroy(); idle()
        NativeEngine.nativeLive(NativeEngine.LIVE_ALL_OFF, 0, 0, 0f)
        return r
    }

    /**
     * What reading the project costs (parsing its JSON), the step round 6 moved from the main thread to the
     * save thread: the demo and a big song (the demo's notes x16: some 10 000 notes).
     */
    @Test fun projectReadCost() {
        val dir = kotlin.io.path.createTempDirectory("nigun-open").toFile()
        val repo = studio.nigun.data.ProjectRepository(dir)
        val demo = studio.nigun.model.DemoProject.build(true)
        val big = demo.copy(id = "big", tracks = demo.tracks.map { t -> t.copy(clips = t.clips.map { c ->
            c.copy(notes = (0 until 16).flatMap { k -> c.notes.map { n -> n.copy(start = n.start + k * c.length) } }, length = c.length * 16) }) })
        for (p in listOf(demo, big)) {
            repo.save(p)
            val bytes = java.io.File(repo.dir(p.id), "project.json").length()
            val notes = p.tracks.sumOf { t -> t.clips.sumOf { it.notes.size } }
            val times = (0 until 15).map { val t0 = System.nanoTime(); repo.open(p.id); (System.nanoTime() - t0) / 1e6 }
            val cold = times.first(); val warm = times.drop(5).sorted()[5]
            println("project read: ${p.id} %d notes, %.0f KB: first read %.1f ms, warm median %.1f ms".format(notes, bytes / 1024.0, cold, warm))
        }
        dir.deleteRecursively()
    }

    @Test fun startupMilestonesAndSections() {
        LiveUi.enabled = false
        val app = androidx.test.core.app.ApplicationProvider.getApplicationContext<android.app.Application>()
        app.filesDir.resolve("projects").deleteRecursively()
        app.getSharedPreferences("nigun", 0).edit().clear().commit()
        app.getSharedPreferences("nigun", 0).edit().putBoolean("onboarding.done", true).commit()
        val first = launch("first start after install (demo built, packs decoded)")
        val second = launch("later start (project and PCM cache exist, warm JVM)")
        for (r in listOf(first, second)) {
            assertTrue("the first frame was drawn", r.firstFrameMs >= 0)
            assertTrue("the Play screen was drawn with the project", r.fullyDrawnMs >= 0)
            assertTrue("the melody instrument became ready", r.melodyReadyMs >= 0)
        }
        // nothing on the main thread may block on disk-heavy work at a later start
        val main = StartupTrace.sections.filter { it.thread.contains("main", ignoreCase = true) || it.thread.startsWith("Test worker") || it.thread.startsWith("SDK") }
        println("main-thread sections of the later start: " + main.joinToString { "${it.name} ${"%.1f".format(it.ms)}" })
    }
}
