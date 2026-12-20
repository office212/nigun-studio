package studio.nigun

import android.os.Build
import android.os.Process
import android.os.SystemClock
import android.os.Trace
import java.util.concurrent.CopyOnWriteArrayList

/**
 * The app measures its own start, so the phone reports real numbers (Settings -> performance):
 *  - every step before the first frame runs in a [section]: an `android.os.Trace` section (visible in a
 *    Perfetto / systrace capture of the phone) and a duration kept here, with the thread it ran on;
 *  - milestones, in milliseconds since the process started (`Process.getStartUptimeMillis`, the moment
 *    Android forked the app): [firstFrameMs] (the first frame drawn), [fullyDrawnMs] (the Play screen
 *    with the project drawn; also reported to Android with `reportFullyDrawn`), [soundReadyMs] (the audio
 *    stream running with the project in the engine: a key plays from here on), [melodyReadyMs] (the
 *    Play screen instrument's recording mapped; before that its notes play on the light stand-in).
 * Recording costs a `System.nanoTime` pair per section; there are about fifteen of them per start.
 */
object StartupTrace {
    data class Section(val name: String, val ms: Float, val thread: String)

    private val list = CopyOnWriteArrayList<Section>()
    val sections: List<Section> get() = list.toList()

    @Volatile var firstFrameMs = -1L; private set
    @Volatile var fullyDrawnMs = -1L; private set
    @Volatile var soundReadyMs = -1L; private set
    @Volatile var melodyReadyMs = -1L; private set

    /** Uptime at which the process was started (Android 7+), or the first use of this object before that. */
    private val processStart: Long = if (Build.VERSION.SDK_INT >= 24) Process.getStartUptimeMillis().takeIf { it > 0 } ?: SystemClock.uptimeMillis()
        else SystemClock.uptimeMillis()

    /** Milliseconds since the process started. */
    fun sinceStart(): Long = SystemClock.uptimeMillis() - processStart

    inline fun <T> section(name: String, block: () -> T): T {
        Trace.beginSection(name)
        val t0 = System.nanoTime()
        try { return block() } finally {
            record(name, (System.nanoTime() - t0) / 1e6f)
            Trace.endSection()
        }
    }

    fun record(name: String, ms: Float) { if (list.size < 64) list += Section(name, ms, Thread.currentThread().name) }

    fun markFirstFrame() { if (firstFrameMs < 0) firstFrameMs = sinceStart() }
    fun markFullyDrawn() { if (fullyDrawnMs < 0) fullyDrawnMs = sinceStart() }
    fun markSoundReady() { if (soundReadyMs < 0) soundReadyMs = sinceStart() }
    fun markMelodyReady() { if (melodyReadyMs < 0) melodyReadyMs = sinceStart() }

    /** The slowest steps on the main thread (for the Settings line). */
    fun mainThreadSteps(limit: Int = 4): List<Section> =
        list.filter { it.thread == "main" }.sortedByDescending { it.ms }.take(limit)

    /** For tests: forget everything (the milestones count from the next [sinceStart]). */
    fun resetForTests() { list.clear(); firstFrameMs = -1; fullyDrawnMs = -1; soundReadyMs = -1; melodyReadyMs = -1 }

    /** One line per milestone and step, for logcat and tests. */
    fun report(): String = buildString {
        append("first frame ${firstFrameMs} ms, fully drawn ${fullyDrawnMs} ms, sound ready ${soundReadyMs} ms, melody instrument ready ${melodyReadyMs} ms (since process start)\n")
        for (s in list) append("  %-34s %8.1f ms  [%s]\n".format(s.name, s.ms, s.thread))
    }
}
