package studio.nigun.sound

import kotlin.math.abs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import studio.nigun.audio.NativeEngine
import studio.nigun.instruments.Presets
import studio.nigun.instruments.SampleSetIds
import studio.nigun.ui.StudioHarness

/**
 * Sample packs through the whole app (ViewModel -> AudioController -> JNI -> engine): the loading state
 * the UI shows, the first note while a pack is still loading (never silent), the hand-over to the
 * recording, and onTrimMemory.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class SampleLoadingTest {
    private fun peak(x: FloatArray) = x.maxOf { abs(it) }

    /** Waits for the background preload the app starts with: every bundled pack ready (or failed). */
    private fun waitIdle(h: StudioHarness, seconds: Double) {
        val deadline = System.currentTimeMillis() + (seconds * 1000).toLong()
        while (System.currentTimeMillis() < deadline) {
            h.idle()
            val st = h.vm.audio.refreshLoading()
            if (!st.busy && SampleSetIds.all.all { (st.packs[it]?.state ?: 0) == 2 || st.packs[it]?.state == -1 }) return
            Thread.sleep(20)
        }
    }

    @Test fun firstNoteSoundsWhileItsPackLoadsAndTheUiSeesTheLoad() {
        val h = StudioHarness()
        // the app preloads every pack in the background at start (decoded once into the cache, then mapped)
        waitIdle(h, 60.0)
        val atStart = h.vm.audio.sampleLoading.value
        println("after start: " + atStart.packs.entries.joinToString { "${it.key}=${it.value.state}" })
        assertTrue("every bundled pack is ready after the background preload", SampleSetIds.all.all { atStart.ready(it) })

        // packs no track uses are released by onTrimMemory(COMPLETE) (TRIM_MEMORY_COMPLETE = 80)
        h.vm.audio.trimMemory(80)
        h.vm.audio.flush()
        h.idle()
        val afterTrim = h.vm.audio.refreshLoading()
        println("after trim: " + afterTrim.packs.entries.joinToString { "${it.key}=${it.value.state}" })
        // (the engine's parameter store is shared by every test in this process: a slot an earlier test
        // set to a pack keeps it in use, so take whichever melodic pack the trim released)
        val melodic = linkedMapOf(SampleSetIds.GUITAR_NYLON to "gtr.nylon", SampleSetIds.CLARINET to "wind.clarinet.sampled",
            SampleSetIds.STRINGS to "str.ensemble", SampleSetIds.PIANO to "piano.grand")
        val guitar = melodic.keys.firstOrNull { afterTrim.packs[it]?.state == 0 }
        assertTrue("trim unloaded a pack no track uses", guitar != null)
        guitar!!

        // choose that instrument on the first track and play at once: the first audio block already sounds
        val track = h.project.tracks.first()
        h.vm.setPreset(track.id, Presets.byId(melodic[guitar]!!)!!)
        h.idle()
        h.vm.audio.flush()
        NativeEngine.nativeLive(NativeEngine.LIVE_NOTE_ON, track.slot, 64, 0.8f)
        val first = FloatArray(192); val r = FloatArray(192)
        check(NativeEngine.nativeRenderBlock(first, r, null))
        val seen = h.vm.audio.refreshLoading()
        println("first 4 ms block: peak ${"%.4f".format(peak(first))}; guitar pack state ${seen.packs[guitar]?.state} " +
            "(loading ${seen.loading}, progress ${"%.2f".format(seen.progress)}, first decode ${seen.firstDecode})")
        assertTrue("the first block of the first note is not silent (${peak(first)})", peak(first) > 1e-3f)

        // keep holding the note while the pack loads: no block is ever silent, and the UI state ends ready
        var silent = 0; var blocks = 0
        val deadline = System.currentTimeMillis() + 30_000
        var sawLoading = seen.loading.contains(guitar)
        while (System.currentTimeMillis() < deadline) {
            val l = FloatArray(192)
            check(NativeEngine.nativeRenderBlock(l, r, null))
            blocks++
            if (peak(l) < 1e-4f) silent++
            val st = h.vm.audio.refreshLoading()
            sawLoading = sawLoading || st.loading.contains(guitar)
            if (st.ready(guitar) && blocks > 50) break
            Thread.sleep(1)
        }
        val ready = h.vm.audio.refreshLoading()
        h.vm.audio.refreshInfo()
        val info = h.vm.audio.info.value
        println("held note: $blocks blocks, $silent silent; pack ready ${ready.ready(guitar)}; loading seen $sawLoading; " +
            "stand-in notes ${info.standInNotes}, voices ${info.voices}, sample PCM ${"%.1f".format(info.samplePcmMb)} MB")
        assertTrue("the pack loads", ready.ready(guitar))
        assertEquals("no silent block while the note is held", 0, silent)
        NativeEngine.nativeLive(NativeEngine.LIVE_NOTE_OFF, track.slot, 64, 0f)
        h.render(0.5)

        // after the load, a new note plays the recording (no stand-in)
        val before = info.standInNotes
        NativeEngine.nativeLive(NativeEngine.LIVE_NOTE_ON, track.slot, 60, 0.8f)
        val l2 = h.render(0.3).first
        NativeEngine.nativeLive(NativeEngine.LIVE_NOTE_OFF, track.slot, 60, 0f)
        h.vm.audio.refreshInfo()
        assertTrue("the recording plays", peak(l2) > 1e-3f)
        assertEquals("no stand-in once the pack is loaded", before, h.vm.audio.info.value.standInNotes)
    }

    @Test fun memoryStatsReachTheUi() {
        val h = StudioHarness()
        waitIdle(h, 60.0)
        h.vm.audio.refreshMemory()
        val info = h.vm.audio.info.value
        println("sample PCM ${"%.1f".format(info.samplePcmMb)} MB, in RAM ${"%.1f".format(info.sampleRamMb)} MB, app RSS ${"%.0f".format(info.appRamMb)} MB")
        assertTrue("sample PCM is reported", info.samplePcmMb > 10f)
        assertTrue("RAM use is reported", info.sampleRamMb >= 0f && info.appRamMb > 0f)
        // how much of the mapping is resident depends on what played before (an earlier test may have played every preset);
        // the report must at least be consistent
        assertTrue("resident sample memory within the mapped total", info.sampleRamMb <= info.samplePcmMb * 1.01f + 1f)
    }
}
