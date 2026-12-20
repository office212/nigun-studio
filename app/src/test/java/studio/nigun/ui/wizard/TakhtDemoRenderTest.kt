package studio.nigun.ui.wizard

import java.io.File
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import studio.nigun.arranger.Chord
import studio.nigun.arranger.ChordType
import studio.nigun.arranger.SectionKind
import studio.nigun.arranger.StyleLibrary
import studio.nigun.audio.NativeEngine
import studio.nigun.composer.ArabicForm
import studio.nigun.model.Project
import studio.nigun.model.ScaleType
import studio.nigun.model.SnapshotEncoder
import studio.nigun.ui.StudioHarness

/**
 * The "new" side of the A/B files in docs/audio/takht (the old side is rendered by a later step from
 * the previous version): a whole Levantine dabke (intro, Main A-D with a fill into each, ending) and
 * a classical takht (a bashraf's khanat and taslim over the takht in Bayati, violin melody). The
 * arrangement is defined here and rendered by the app's own engine and exporter, so it is
 * reproducible: same code, same file. Each song is built the way the guided-song wizard builds it, as a
 * new project that is opened in the studio: the engine renders with the open project's tempo and
 * instruments, as Export does (round 6: these were built aside and rendered at the tempo of whatever
 * project was open, 120 BPM instead of 132 and 96).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class TakhtDemoRenderTest {
    @After fun restoreLiveUi() { studio.nigun.ui.theme.LiveUi.enabled = true }
    private val out = File("../docs/audio/takht").apply { mkdirs() }

    /** renders [p], which must be the open project (its tempo and instruments are in the engine, as for Export) */
    private fun render(h: StudioHarness, p: Project, name: String): Pair<Double, FloatArray> {
        h.idle(); h.vm.audio.flush()
        assertEquals("the open project", h.project.id, p.id)
        val wav = File(h.app.cacheDir, "$name.wav")
        val frames = NativeEngine.nativeRenderWav(SnapshotEncoder.encode(p), wav.path, 0, p.contentEnd(), -1, true, 2.0f, 16)
        assertTrue("$name rendered", frames > 0)
        // read back the 16-bit stereo WAV (left channel) for the measurements
        val bytes = wav.readBytes()
        val data = bytes.indexOfData()
        val n = (bytes.size - data) / 4
        val left = FloatArray(n) { i -> ((bytes[data + i * 4].toInt() and 0xFF) or (bytes[data + i * 4 + 1].toInt() shl 8)).toShort() / 32768f }
        val mp3 = File(out, "$name.mp3")
        val ok = runCatching {
            ProcessBuilder("ffmpeg", "-v", "error", "-y", "-i", wav.path, "-c:a", "libmp3lame", "-b:a", "96k", "-map_metadata", "-1", mp3.path)
                .redirectErrorStream(true).start().waitFor()
        }.getOrDefault(-1)
        if (ok != 0) wav.copyTo(File(out, "$name.wav"), overwrite = true)
        println("  $name: %.1f s -> %s".format(frames / 48000.0, if (ok == 0) mp3.path else "WAV (no ffmpeg)"))
        // rendered at the song's own tempo: its length is the song's plus the 2 s tail
        assertEquals("$name: rendered at the song's tempo (${p.tempo} BPM)", p.ticksToSeconds(p.contentEnd()) + 2.0, frames / 48000.0, 0.6)
        return frames / 48000.0 to left
    }

    /** the guided-song wizard's "build": a new project, saved and opened */
    private fun build(h: StudioHarness, plan: SongPlan, melodyPresetId: String, suggestMelody: Boolean): Project {
        val id = h.vm.buildGuidedSong(plan, suggestMelody, melodyPresetId)
        assertTrue("built", id != null); h.idle()
        assertEquals("the new song is open", id, h.project.id)
        return h.project
    }

    private fun ByteArray.indexOfData(): Int {
        for (i in 12 until size - 8) if (this[i] == 'd'.code.toByte() && this[i + 1] == 'a'.code.toByte() && this[i + 2] == 't'.code.toByte() && this[i + 3] == 'a'.code.toByte()) return i + 8
        return 44
    }

    private fun rms(x: FloatArray, a: Int, b: Int): Double { var s = 0.0; for (i in a until minOf(b, x.size)) s += x[i] * x[i].toDouble(); return kotlin.math.sqrt(s / maxOf(1, minOf(b, x.size) - a)) }

    @Test fun dabkeAndClassicalTakht() {
        studio.nigun.ui.theme.LiveUi.enabled = false
        val h = StudioHarness()
        // ---- a whole dabke: intro, A B C D (four bars each, a fill into each), the ending
        val dabke = StyleLibrary.byId("wedding.levant")!!
        val tonic = Chord(0, ChordType.ROOT)
        val plan = SongPlan(dabke.id, 132, 0, ScaleType.MAQAM_RAST, listOf(tonic), listOf(tonic),
            blocks = listOf(SongBlock(SongPart.VERSE, 4, 0), SongBlock(SongPart.CHORUS, 4, 1), SongBlock(SongPart.VERSE, 4, 2), SongBlock(SongPart.CHORUS, 4, 3)))
        val p = build(h, plan, "mizmar", suggestMelody = false)
        assertEquals(132f, p.tempo)
        val layout = SongTimeline.build(plan, dabke, 0)
        val (sec, audio) = render(h, p, "dabke")
        val barS = dabke.barTicks * 60.0 / (960.0 * plan.tempo)
        val introBars = layout.introBars
        println("  dabke: intro $introBars bars, body ${(layout.bodyEnd - layout.bodyStart) / dabke.barTicks} bars, ending ${(dabke.section(SectionKind.ENDING, 1)!!.bars)} bars")
        // every block plays, louder from A to D; the ending closes into silence
        val blockRms = (0 until 4).map { b -> val a = ((introBars + b * 4) * barS * 48000).toInt(); rms(audio, a, a + (4 * barS * 48000).toInt()) }
        println("  dabke block rms A..D: " + blockRms.joinToString { "%.3f".format(it) })
        assertTrue("every block sounds", blockRms.all { it > 0.01 })
        assertTrue("D is fuller than A", blockRms[3] > blockRms[0])
        val tail = rms(audio, audio.size - 24000, audio.size)
        assertTrue("ends in silence (tail rms $tail)", tail < 0.01)
        assertTrue("a whole dabke: $sec s", sec > 30)

        // ---- the classical takht: a bashraf in Bayati (khana / taslim) over the takht, violin melody
        val tplan = SongPlan("takht.classic", 96, 2, ScaleType.MAQAM_BAYATI, listOf(Chord(2, ChordType.ROOT)), listOf(Chord(2, ChordType.ROOT)), form = ArabicForm.BASHRAF)
        val tp = build(h, tplan, "violin.arabic.tarab", suggestMelody = true)
        assertEquals(96f, tp.tempo)
        assertEquals(ScaleType.MAQAM_BAYATI, tp.scale)
        assertTrue("tuned: E half-flat in the project", tp.tuning()[4] < -40f)
        val (tsec, taudio) = render(h, tp, "takht-classic")
        assertTrue("the takht demo: $tsec s", tsec > 40 && rms(taudio, 0, taudio.size) > 0.01)
    }
}
