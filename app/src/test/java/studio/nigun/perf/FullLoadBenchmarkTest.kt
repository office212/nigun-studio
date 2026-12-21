package studio.nigun.perf

import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import studio.nigun.arranger.StyleLibrary
import studio.nigun.audio.MasterParam
import studio.nigun.audio.NativeEngine
import studio.nigun.audio.TrackParam
import studio.nigun.instruments.Presets
import studio.nigun.instruments.SampleSetIds
import studio.nigun.model.AutoPoint
import studio.nigun.model.AutomationLane
import studio.nigun.ui.StudioHarness
import kotlin.math.PI
import kotlin.math.sin

/**
 * The heaviest realistic moment of the Play screen, through the real app stack (view model, arranger,
 * accompanist, JNI, the engine's host build), timed per audio callback:
 *  - the band style with the most parts (8), its recorded instruments, energy following on;
 *  - the melody on a recorded violin, a note every 150 ms with glide, velocities varying;
 *  - the convolution reverb (the project's default space, wedding hall) and each part's inserts;
 *  - the microphone monitored (a sung signal into the input) and captured to a WAV file,
 *    and the take recorded (Play-screen MIDI recording of band and melody);
 *  - the listening accompanist ticking every 8.3 ms frame (120 Hz), on the "UI" thread (here the
 *    test thread, timed on its own: it is not in the audio callback);
 *  - volume and filter automation on every song track.
 * Callbacks of 96 frames (2 ms, the S25 class of burst) and 192 frames (4 ms), 20 s each.
 *
 * The time of nativeRenderBlock includes the JNI copy of two 96-float arrays (well under 1 us). Host
 * numbers: an x86-64 VM with 4 shared cores, not the phone (docs/PERFORMANCE.md section 8).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class FullLoadBenchmarkTest {
    private fun waitPacks(h: StudioHarness) {
        val deadline = System.currentTimeMillis() + 90_000
        while (System.currentTimeMillis() < deadline) {
            h.idle()
            val st = h.vm.audio.refreshLoading()
            if (!st.busy && SampleSetIds.all.all { (st.packs[it]?.state ?: 0) == 2 || st.packs[it]?.state == -1 }) return
            Thread.sleep(20)
        }
    }

    data class Stats(val mean: Double, val p50: Double, val p99: Double, val p999: Double, val max: Double)
    private fun stats(us: DoubleArray): Stats {
        val s = us.sorted()
        return Stats(us.average(), s[s.size / 2], s[(s.size * 0.99).toInt()], s[(s.size * 0.999).toInt()], s.last())
    }

    /** This thread's CPU time (ns): java.lang.management is not on the Android compile classpath, the test JVM has it. */
    private val cpuTime: () -> Long = run {
        val bean = Class.forName("java.lang.management.ManagementFactory").getMethod("getThreadMXBean").invoke(null)
        val m = Class.forName("java.lang.management.ThreadMXBean").getMethod("getCurrentThreadCpuTime")
        ({ m.invoke(bean) as Long })
    }

    /** One style under the whole load, [seconds] per burst size; returns the report lines. */
    private fun run(h: StudioHarness, styleId: String, bursts: IntArray, seconds: Double): String {
        val vm = h.vm
        val style = StyleLibrary.byId(styleId)!!
        vm.perform.selectStyle(style.id)
        vm.perform.setMelodyPreset("str.violin")
        vm.perform.glide = true
        vm.perform.listen.enabled = true
        h.idle()
        vm.startRecording(fromPlayScreen = true)
        h.idle()
        vm.perform.start(intro = false)
        h.idle()
        val wav = java.io.File("build/perf/mic-capture-${style.id}.wav").apply { parentFile.mkdirs() }
        val capture = NativeEngine.nativeStartRecording(wav.absolutePath, 0.0)
        h.render(0.5)
        (vm.arranger as? studio.nigun.arranger.ArrangerControllerImpl)?.refreshState()
        val head = "style ${style.id} (${style.parts.size} parts: ${style.parts.joinToString { it.presetId }}); band running ${vm.arranger.ui.value.running}, " +
            "recording ${vm.ui.value.rec}, mic captured $capture, monitoring ${vm.prefs.monitoring}, reverb space ${vm.project.value!!.master(MasterParam.BUS_A_TYPE).toInt()}"
        println(head)
        val out = StringBuilder(head).append('\n')
        val melody = intArrayOf(62, 64, 65, 67, 69, 67, 65, 64, 62, 60, 62, 64)
        val slot = studio.nigun.arranger.ArrangerApi.LIVE_SLOT
        for (burst in bursts) {
            val n = (seconds * 48000 / burst).toInt()
            val wall = DoubleArray(n); val thread = DoubleArray(n)
            val l = FloatArray(burst); val r = FloatArray(burst); val input = FloatArray(burst)
            var phase = 0.0
            var held = -1; var nextNote = 0.0; var k = 0; var nextFrame = 0.0
            val tickUs = ArrayList<Double>()
            var maxVoices = 0
            for (b in 0 until n) {
                val t = b * burst / 48000.0
                // the hands, between callbacks (the UI thread on the phone; not timed as audio)
                if (t >= nextNote) {
                    val note = melody[k++ % melody.size]
                    if (held >= 0) NativeEngine.nativeLive(NativeEngine.LIVE_SLIDE, slot, 0, 0.06f)
                    NativeEngine.nativeLive(NativeEngine.LIVE_NOTE_ON, slot, note, 0.5f + 0.4f * ((k * 7) % 5) / 4f)
                    if (held >= 0) NativeEngine.nativeLive(NativeEngine.LIVE_NOTE_OFF, slot, held, 0f)
                    held = note; nextNote += 0.15
                }
                if (t >= nextFrame) {
                    val t0 = System.nanoTime(); vm.perform.listenTick(); tickUs += (System.nanoTime() - t0) / 1e3
                    nextFrame += 1 / 120.0
                }
                // a sung voice into the microphone: 220 Hz with vibrato and two harmonics
                for (i in 0 until burst) {
                    phase += 2 * PI * (220.0 * (1 + 0.01 * sin(2 * PI * 5.5 * (t + i / 48000.0)))) / 48000
                    input[i] = (0.2 * sin(phase) + 0.08 * sin(2 * phase) + 0.04 * sin(3 * phase)).toFloat()
                }
                val c0 = cpuTime()
                val t0 = System.nanoTime()
                NativeEngine.nativeRenderBlock(l, r, input)
                wall[b] = (System.nanoTime() - t0) / 1e3
                thread[b] = (cpuTime() - c0) / 1e3
                if (b % 250 == 0) { vm.audio.refreshInfo(); maxVoices = maxOf(maxVoices, vm.audio.info.value.voices) }
            }
            if (held >= 0) NativeEngine.nativeLive(NativeEngine.LIVE_NOTE_OFF, slot, held, 0f)
            val skip = n / 20   // the first second warms caches
            val w = stats(wall.copyOfRange(skip, n)); val c = stats(thread.copyOfRange(skip, n))
            val budget = burst / 48.0 * 1000   // us
            val tk = stats(tickUs.toDoubleArray())
            val line = ("  %d-frame callbacks (budget %.0f us), %d of them, up to %d voices:\n" +
                "    wall clock : mean %.0f us (%.1f %%), p50 %.0f, p99 %.0f (%.1f %%), p99.9 %.0f, max %.0f us (%.1f %%)\n" +
                "    thread CPU : mean %.0f us (%.1f %%), p50 %.0f, p99 %.0f (%.1f %%), p99.9 %.0f, max %.0f us (%.1f %%)\n" +
                "    accompanist tick per 120 Hz frame (UI thread): mean %.0f us, p99 %.0f, max %.0f us").format(
                burst, budget, n, maxVoices, w.mean, 100 * w.mean / budget, w.p50, w.p99, 100 * w.p99 / budget, w.p999, w.max, 100 * w.max / budget,
                c.mean, 100 * c.mean / budget, c.p50, c.p99, 100 * c.p99 / budget, c.p999, c.max, 100 * c.max / budget, tk.mean, tk.p99, tk.max)
            val worst = (skip until n).sortedByDescending { thread[it] }.take(5)
            val worstLine = "    slowest callbacks (thread CPU): " + worst.joinToString { "%.0f us at %.2f s".format(thread[it], it * burst / 48000.0) }
            println(line); println(worstLine); out.append(line).append('\n').append(worstLine).append('\n')
            assertTrue("p99 (thread CPU) under half the callback budget at $burst frames: ${c.p99} us", c.p99 < budget / 2)
        }
        NativeEngine.nativeStopRecording()
        vm.stopRecording()
        vm.perform.stop(ending = false)
        h.render(0.3)
        h.idle()
        return out.toString()
    }

    @Test fun heaviestPlayScreenMomentFitsTheCallback() {
        val h = StudioHarness()
        waitPacks(h)
        val vm = h.vm
        // automation on every song track (volume and filter, a point every beat)
        vm.edit { p -> p.copy(tracks = p.tracks.map { t -> t.copy(automation = listOf(
            AutomationLane(TrackParam.VOLUME_DB.name, (0 until 256).map { AutoPoint(it * 480L, -6f + 4f * sin(it * 0.3).toFloat()) }),
            AutomationLane(TrackParam.CUTOFF.name, (0 until 256).map { AutoPoint(it * 480L, 4000f + 3000f * sin(it * 0.2).toFloat()) }),
        )) }) }
        vm.perform.ensureReady()
        // reverb: the project's space (convolution), loaded now; the microphone monitored
        val spaceOk = NativeEngine.nativeLoadSpace(vm.project.value!!.master(MasterParam.BUS_A_TYPE).toInt())
        assertTrue("reverb space loads", spaceOk)
        vm.audio.setMonitoring(true)
        vm.audio.setInputEnabled(true)
        // the style with the most parts, then the most recorded instruments; a takht (qanun heterophony,
        // round 6) and the Levantine wedding dabke
        val heaviest = StyleLibrary.all.maxWith(compareBy({ it.parts.size }, { s -> s.parts.count { (Presets.byId(it.presetId)?.params?.get(TrackParam.SMP_SET) ?: 0f) > 0f } }))
        val report = StringBuilder()
        report.append(run(h, heaviest.id, intArrayOf(96, 192), 20.0))
        report.append(run(h, "takht.classic", intArrayOf(96), 15.0))
        report.append(run(h, "wedding.levant", intArrayOf(96), 15.0))
        vm.audio.setMonitoring(false)
        h.idle()
        java.io.File("build/perf/full-load.txt").writeText(report.toString())
    }
}
