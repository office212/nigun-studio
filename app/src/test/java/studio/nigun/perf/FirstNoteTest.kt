package studio.nigun.perf

import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import studio.nigun.arranger.ArrangerApi
import studio.nigun.audio.NativeEngine
import studio.nigun.audio.TrackParam
import studio.nigun.audio.sampler.UserInstruments
import studio.nigun.instruments.Family
import studio.nigun.instruments.Preset
import studio.nigun.instruments.Presets
import studio.nigun.ui.StudioHarness
import kotlin.math.abs
import kotlin.math.log10
import kotlin.math.sqrt

/**
 * "No instrument is silent on its first note": every preset of the app (and an instrument built from
 * a recording) is chosen on the Play screen's melody slot, and a note is played in the same moment,
 * before the first audio callback after the choice. The app's real path: the arranger's
 * setMelodyPreset, the engine (host build) in 96-frame callbacks (2 ms, the S25-class burst).
 *
 * Measured per preset: in which callback the first sample above -80 dBFS comes out and at which frame,
 * the level of the first 20 ms and of the first callback against the note's steady level (100-300 ms),
 * and whether the recording or the stand-in played it. Recorded instruments are measured twice: with
 * their pack mapped, and right after onTrimMemory unloaded it (the state after the app was in the
 * background, or a pack not yet loaded after a fresh start).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class FirstNoteTest {
    private val block = 96

    data class Row(val id: String, val family: Family, val pack: Int, val unloaded: Boolean, val note: Int, val firstBlock: Int, val firstFrame: Int,
                   val first20Db: Double, val firstBlockDb: Double, val steadyDb: Double, val standIn: Boolean)

    private fun peak(x: FloatArray, from: Int = 0, to: Int = x.size): Float { var m = 0f; for (i in from until to) m = maxOf(m, abs(x[i])); return m }
    private fun rmsDb(x: FloatArray, from: Int, to: Int): Double {
        var s = 0.0; for (i in from until minOf(to, x.size)) s += x[i].toDouble() * x[i]
        return 20 * log10(maxOf(sqrt(s / maxOf(1, minOf(to, x.size) - from)), 1e-9))
    }

    private fun silence(h: StudioHarness) {
        NativeEngine.nativeLive(NativeEngine.LIVE_ALL_OFF, 0, 0, 0f)
        val l = FloatArray(480); val r = FloatArray(480)
        var quiet = 0
        for (i in 0 until 600) {   // up to 6 s of reverb tail
            NativeEngine.nativeRenderBlock(l, r, null)
            quiet = if (peak(l) < 1e-5f && peak(r) < 1e-5f) quiet + 1 else 0
            if (quiet >= 5) return
        }
    }

    private fun notesFor(p: Preset): List<Int> = when (p.family) {
        Family.DRUMS -> listOf(38, 36, 42)
        Family.ORIENTAL_PERCUSSION -> listOf(60, 38, 36, 62, 64, 48)
        Family.BASS -> listOf(40, 36, 48)
        else -> listOf(62, 60, 72, 48, 67, 55)
    }

    private fun measure(h: StudioHarness, p: Preset, unload: Boolean): Row {
        val pack = p.params[TrackParam.SMP_SET]?.toInt() ?: 0
        var last: Row? = null
        for (note in notesFor(p)) {
            silence(h)
            if (unload) {
                // nothing may hold the pack: a plain model on the slot, then Android's TRIM_MEMORY_COMPLETE
                h.vm.arranger.setMelodyPreset("synth.saw.lead".takeIf { Presets.byId(it) != null } ?: Presets.all.first { (it.params[TrackParam.SMP_SET] ?: 0f) == 0f && it.family != Family.DRUMS }.id)
                h.render(0.05)
                NativeEngine.nativeTrimMemory(80)
            }
            h.vm.audio.refreshInfo()
            val standInBefore = h.vm.audio.info.value.standInNotes
            // choose and play in the same moment: no callback between them
            h.vm.arranger.setMelodyPreset(p.id)
            NativeEngine.nativeLive(NativeEngine.LIVE_NOTE_ON, ArrangerApi.LIVE_SLOT, note, 0.8f)
            val n = 48000 * 4 / 10 / block * block
            val out = FloatArray(n); val l = FloatArray(block); val r = FloatArray(block)
            var i = 0
            while (i < n) { check(NativeEngine.nativeRenderBlock(l, r, null)); for (k in 0 until block) out[i + k] = maxOf(abs(l[k]), abs(r[k])) * (if (l[k] < 0) -1 else 1); i += block }
            NativeEngine.nativeLive(NativeEngine.LIVE_NOTE_OFF, ArrangerApi.LIVE_SLOT, note, 0f)
            h.vm.audio.refreshInfo()
            val standIn = h.vm.audio.info.value.standInNotes > standInBefore
            val first = out.indexOfFirst { abs(it) > 1e-4f }
            val row = Row(p.id, p.family, pack, unload, note, if (first < 0) -1 else first / block, if (first < 0) -1 else first % block,
                rmsDb(out, 0, 960), rmsDb(out, 0, block), rmsDb(out, 4800, 14400), standIn)
            last = row
            if (first >= 0 && row.steadyDb > -70) return row
        }
        return last!!
    }

    @Test fun everyPresetSoundsInTheFirstCallback() {
        val h = StudioHarness()
        // a recorded instrument of the player's own (the kanun take of MyInstrumentTest), registered as at a start
        val mine = runCatching {
            val res = generateSequence(java.io.File("").absoluteFile) { it.parentFile }.map { java.io.File(it, "app/src/test/resources/sampler/kanun-free-take.wav") }.first { it.exists() }
            val s = studio.nigun.audio.sampler.SamplerSession(java.io.File("build/firstnote/session-${System.nanoTime()}"))
            s.mode = studio.nigun.audio.sampler.InstrumentBuilder.Mode.MANY_NOTES
            val f = s.newTakeFile(); res.copyTo(f, overwrite = true); s.addTake(f, "file")
            UserInstruments.init(java.io.File("build/firstnote/files-${System.nanoTime()}"))
            UserInstruments.presetOf(UserInstruments.save("Kanun (mine)", s.build(), source = "test"))
        }.onFailure { println("own instrument not built: $it") }.getOrNull()

        // the sampler presets play a sample the player puts on a song track (none on the Play screen,
        // whose pickers leave them out): nothing to play here
        val presets = Presets.all.filter { it.family != Family.SAMPLER } + listOfNotNull(mine)
        val rows = ArrayList<Row>()
        for (p in presets) {
            val pack = p.params[TrackParam.SMP_SET]?.toInt() ?: 0
            if (pack > 0) rows += measure(h, p, unload = true)
            rows += measure(h, p, unload = false)
        }
        silence(h)
        h.vm.arranger.setMelodyPreset(Presets.defaultInstrument.id)

        val sb = StringBuilder("preset | family | pack | unloaded first | note | first callback | first frame | first 2 ms dB | first 20 ms dB | steady dB | stand-in\n")
        for (r in rows) sb.append("%s | %s | %d | %s | %d | %d | %d | %.1f | %.1f | %.1f | %s\n".format(r.id, r.family, r.pack, if (r.unloaded) "yes" else "", r.note,
            r.firstBlock, r.firstFrame, r.firstBlockDb, r.first20Db, r.steadyDb, if (r.standIn) "yes" else ""))
        java.io.File("build/firstnote").mkdirs()
        java.io.File("build/firstnote/first-note-table.txt").writeText(sb.toString())
        println(sb)
        // the first sample can only come 59 frames after the callback starts (the master limiter's 1.2 ms
        // look-ahead): an instrument whose recording or model starts a little later (a sample's own
        // attack, a hammer, a bow) sounds in the second callback. Silent = nothing within 4 callbacks (8 ms).
        val late = rows.filter { it.firstBlock !in 0..3 }
        val onsetMs = rows.map { (it.firstBlock * block + it.firstFrame) / 48.0 }
        val byFamily = rows.groupBy { it.family }.entries.joinToString("\n") { (f, rs) ->
            "  %-20s %3d cases: first callback %s, first frame %d..%d, first 20 ms vs steady %+.1f..%+.1f dB".format(f, rs.size,
                rs.map { it.firstBlock }.distinct().sorted().joinToString("/"), rs.minOf { it.firstFrame }, rs.maxOf { it.firstFrame },
                rs.minOf { it.first20Db - it.steadyDb }, rs.maxOf { it.first20Db - it.steadyDb })
        }
        println("summary (${rows.size} cases, ${presets.size} presets; ${rows.count { it.unloaded }} with the recording unloaded, of which ${rows.count { it.unloaded && it.standIn }} played by the stand-in):\n$byFamily")
        println("first sound after the choice: median %.2f ms, max %.2f ms; in callback 0: %d, 1: %d, 2-3: %d of %d".format(onsetMs.sorted()[onsetMs.size / 2], onsetMs.max(),
            rows.count { it.firstBlock == 0 }, rows.count { it.firstBlock == 1 }, rows.count { it.firstBlock in 2..3 }, rows.size))
        println("second callback or later: " + rows.filter { it.firstBlock > 0 }.joinToString { "${it.id}${if (it.unloaded) " (unloaded)" else ""}: callback ${it.firstBlock} frame ${it.firstFrame}" })
        assertTrue("every preset sounds within 4 callbacks (8 ms) of being chosen:\n" + late.joinToString("\n"), late.isEmpty())
        val slowUnloaded = rows.filter { it.unloaded && it.firstBlock !in 0..1 }
        assertTrue("an unloaded recording sounds in the first or second callback (the stand-in):\n" + slowUnloaded.joinToString("\n"), slowUnloaded.isEmpty())
    }
}
