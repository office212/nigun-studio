package studio.nigun

import android.os.Looper
import java.lang.reflect.Method
import org.robolectric.Shadows.shadowOf
import org.robolectric.TestLifecycleApplication

/**
 * The app under Robolectric (named in robolectric.properties): NigunApp, plus one step after every test,
 * before Robolectric resets the main Looper: run what the test left posted to it.
 *
 * Why: Compose applies global snapshot writes through one pipeline for the whole JVM. On a write,
 * GlobalSnapshotManager sets its "sent" flag and resumes its consumer on AndroidUiDispatcher.Main, which
 * posts one message to the main Looper and sets its own "scheduled" flag; only that message clears both.
 * A test that writes snapshot state (the Play screen's controllers, a view model, PenDraw...) and ends
 * without idling the main Looper leaves the message queued; Robolectric's reset clears the queue without
 * running it, both flags stay set for the rest of the JVM, and no global write is applied again. Every
 * later Compose test then waits on pending snapshot changes forever: AppNotIdleException, "Compose did
 * not get idle". Which tests failed depended on the class order in the single test JVM (in CI:
 * BandBreathesDemoTest, then ChordPadTest, PerformFlowTest, PlayFeelTest...; every class passed alone).
 */
class TestNigunApp : NigunApp(), TestLifecycleApplication {
    override fun beforeTest(method: Method) {}
    override fun prepareTest(test: Any) {}
    override fun afterTest(method: Method) {
        if (Looper.myLooper() != Looper.getMainLooper()) return
        runCatching { shadowOf(Looper.getMainLooper()).idle() }
            .onFailure { System.err.println("TestNigunApp: main-looper work left by ${method.name} failed at teardown: $it") }
    }
}
