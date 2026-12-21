package studio.nigun.studio

import android.os.Looper
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.abs
import kotlin.math.log10
import kotlin.math.sqrt
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import studio.nigun.audio.MasterParam
import studio.nigun.audio.NativeEngine
import studio.nigun.audio.TrackParam
import studio.nigun.data.ProjectIo
import studio.nigun.edit.Automation
import studio.nigun.export.ExportKind
import studio.nigun.export.ExportOptions
import studio.nigun.export.ExportState
import studio.nigun.export.Exporter
import studio.nigun.export.WavFormat
import studio.nigun.instruments.Presets
import studio.nigun.model.AutoPoint
import studio.nigun.model.Clip
import studio.nigun.model.ClipKind
import studio.nigun.model.Note
import studio.nigun.model.PPQ
import studio.nigun.model.SnapshotEncoder
import studio.nigun.model.TrackType
import studio.nigun.model.newId
import studio.nigun.ui.StudioHarness

/**
 * The studio's mix, measured on rendered audio: automation (the rendered level follows the drawn volume
 * curve, pan follows its lane, a send lane opens the reverb), automation written by moving a knob while
 * the song plays, one-tap mastering to a loudness target (−14 and −9 LUFS, measured on the exported WAV),
 * stems that add up to the mix, and MIDI with one track per instrument and the quarter tones.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class StudioMixTest {
    private fun waitFor(h: StudioHarness, what: () -> Boolean) {
        val deadline = System.currentTimeMillis() + 120_000
        while (!what() && System.currentTimeMillis() < deadline) { shadowOf(Looper.getMainLooper()).idle(); Thread.sleep(20) }
        shadowOf(Looper.getMainLooper()).idle()
        check(what()) { "timed out" }
    }

    private fun readStereo(f: File): Pair<FloatArray, FloatArray> {
        val info = WavFormat.read(f)!!
        RandomAccessFile(f, "r").use { r ->
            r.seek(info.dataOffset)
            val b = ByteArray(info.dataBytes.toInt()); r.readFully(b)
            val bb = ByteBuffer.wrap(b).order(ByteOrder.LITTLE_ENDIAN)
            val n = b.size / (info.channels * info.bits / 8)
            val L = FloatArray(n); val R = FloatArray(n)
            fun s(): Float = when (info.bits) { 16 -> bb.short / 32768f; 24 -> { val lo = bb.get().toInt() and 0xFF; val mi = bb.get().toInt() and 0xFF; val hi = bb.get().toInt(); ((hi shl 16) or (mi shl 8) or lo) / 8388608f }; else -> bb.float }
            for (i in 0 until n) { L[i] = s(); R[i] = if (info.channels > 1) s() else L[i] }
            return L to R
        }
    }

    private fun rmsDb(x: FloatArray, a: Int, b: Int): Double {
        var s = 0.0; for (i in a until b) s += x[i].toDouble() * x[i]
        return 10 * log10(maxOf(s / (b - a), 1e-20))
    }

    /** A held organ-like chord on one track, 8 bars at 120 BPM (2 s a bar), nothing else in the song. */
    private fun toneProject(h: StudioHarness): String {
        h.vm.newProject(); h.idle()
        h.vm.addTrack(Presets.byId("organ.church")!!); h.idle()
        val t = h.project.tracks.last()
        // one held note (no chord: neighbouring harmonics would beat and move the level by themselves)
        val notes = listOf(Note(57, 0, PPQ * 32L, 0.8f))
        h.vm.edit { p -> p.copy(tempo = 120f).updateTrack(t.id) { it.copy(clips = listOf(Clip(newId(), ClipKind.MIDI, 0, PPQ * 32L, notes = notes))) }
            .withMaster(MasterParam.MASTERING_ON, 0f).withMaster(MasterParam.LIMITER_ON, 0f) }
        listOf(TrackParam.SEND_A, TrackParam.SEND_B, TrackParam.LFO_AMP, TrackParam.CHO_ON, TrackParam.DLY_ON, TrackParam.REV_ON, TrackParam.ROT_ON)
            .forEach { h.vm.setParam(t.id, it, 0f) }
        h.idle(); h.vm.audio.flush()
        return t.id
    }

    private fun render(h: StudioHarness, name: String, master: Boolean = false, solo: Int = -1, tail: Float = 0f, bits: Int = 24): Pair<FloatArray, FloatArray> {
        h.vm.audio.flush()
        val f = File(h.app.cacheDir, "$name.wav")
        val p = h.project
        assertTrue(NativeEngine.nativeRenderWav(SnapshotEncoder.encode(p), f.absolutePath, 0, p.contentEnd(), solo, master, tail, bits) > 0)
        return readStereo(f)
    }

    @Test fun renderedLevelFollowsTheAutomation() {
        val h = StudioHarness()
        val id = toneProject(h)
        val bar = PPQ * 4L
        // a V: 0 dB, down to -24 dB at bar 4, back up to 0 dB at bar 8 (in the lane's own dB)
        val curve = listOf(AutoPoint(0, 0f), AutoPoint(bar, 0f), AutoPoint(4 * bar, -24f), AutoPoint(7 * bar, 0f))
        val (flat, _) = render(h, "flat")
        h.vm.setAutomation(id, TrackParam.VOLUME_DB, curve); h.idle()
        val (L, R) = render(h, "auto-vol")
        // 100 ms windows; the level relative to bar 0 against the lane's value at the window's centre
        val win = 4800
        var worst = 0.0; var sumErr = 0.0; var n = 0
        val rows = StringBuilder()
        for (w in 10 until (L.size / win) - 1) {
            val centre = (w + 0.5) * win
            val tick = (centre / 48000.0 * 2 * PPQ).toLong()     // 120 BPM: 2 beats a second
            if (tick >= 8 * bar) break
            val want = Automation.valueAt(curve, tick, 0f).toDouble()
            val got = rmsDb(L, w * win, (w + 1) * win) - rmsDb(flat, w * win, (w + 1) * win)
            val err = got - want
            worst = maxOf(worst, abs(err)); sumErr += abs(err); n++
            if (w % 10 == 0) rows.append(String.format("  t %5.1f s  lane %6.1f dB  rendered %6.1f dB  (%+.2f)\n", centre / 48000, want, got, err))
        }
        println("Volume automation, rendered level vs the lane (100 ms windows, relative to the same song without the lane):\n$rows" +
            String.format("  mean |error| %.2f dB, worst %.2f dB over %d windows", sumErr / n, worst, n))
        assertTrue("mean ${sumErr / n}", sumErr / n < 0.5)
        assertTrue("worst $worst", worst < 1.5)

        // pan: hard left to hard right over the song; L/R balance follows the equal-power law
        h.vm.setAutomation(id, TrackParam.VOLUME_DB, emptyList())
        h.vm.setAutomation(id, TrackParam.PAN, listOf(AutoPoint(0, -1f), AutoPoint(8 * bar, 1f))); h.idle()
        val (pl, pr) = render(h, "auto-pan")
        val panRows = (1..7).map { b ->
            val a = (b * 2.0 * 48000).toInt()
            val bal = rmsDb(pr, a, a + 9600) - rmsDb(pl, a, a + 9600)
            val pan = -1.0 + 2.0 * b / 8
            val th = (pan + 1) * Math.PI / 4
            val want = 20 * log10(maxOf(Math.sin(th), 1e-6) / maxOf(Math.cos(th), 1e-6))
            Triple(pan, bal, want)
        }
        println("Pan automation, R-L balance (dB) vs the equal-power law: " + panRows.joinToString { (p, b, w) -> String.format("pan %+.2f: %+.1f (%+.1f)", p, b, w) })
        panRows.forEach { (_, b, w) -> assertEquals(w, b, 1.0) }

        // reverb send lane: closed for bars 1-4, open for bars 5-8; the wet tail exists only where it is open
        h.vm.setAutomation(id, TrackParam.PAN, emptyList())
        val (dl, _) = render(h, "send-dry")
        h.vm.setAutomation(id, TrackParam.SEND_A, listOf(AutoPoint(0, 0f), AutoPoint(4 * bar - 1, 0f), AutoPoint(4 * bar, 1f))); h.idle()
        val (wl, _) = render(h, "send-wet")
        fun diffDb(a: Int, b: Int): Double { var s = 0.0; for (i in a until b) { val d = wl[i] - dl[i]; s += d.toDouble() * d }; return 10 * log10(maxOf(s / (b - a), 1e-20)) - rmsDb(dl, a, b) }
        val closed = diffDb(2 * 48000, 7 * 48000); val open = diffDb(10 * 48000, 15 * 48000)
        println(String.format("Reverb send automation: wet signal relative to dry, send closed %.1f dB, send open %.1f dB", closed, open))
        assertTrue(closed < -60 && open > -20)
    }

    @Test fun movingAKnobWhilePlayingWritesTheLane() {
        val h = StudioHarness()
        val id = toneProject(h)
        h.vm.setAutoWrite(true)
        h.vm.seek(0); h.vm.play(); h.idle()
        h.render(0.5)
        h.vm.beginGesture()
        val moves = listOf(-3f, -6f, -9f, -12f, -9f, -6f)
        for (v in moves) { h.vm.setParam(id, TrackParam.VOLUME_DB, v); h.idle(); h.render(0.25) }
        h.vm.endGesture()
        h.vm.stop(); h.idle()
        val lane = h.project.track(id)!!.automation.first { it.param == TrackParam.VOLUME_DB.name }.points
        println("Write: ${moves.size} knob moves while playing -> lane " + lane.joinToString { String.format("%.2f beats %.0f dB", it.tick.toDouble() / PPQ, it.value) })
        assertTrue(lane.size >= moves.size)
        assertEquals(-6f, lane.last().value, 0.01f)
        assertTrue("written in time order as the song moved", lane.zipWithNext().all { (a, b) -> b.tick > a.tick })
        // one gesture = one undo step: undo removes the whole written pass
        h.vm.undo(); h.idle()
        assertTrue(h.project.track(id)!!.automation.none { it.param == TrackParam.VOLUME_DB.name && it.points.isNotEmpty() })
        // and without "write" a knob move while playing changes the knob, not the lane
        h.vm.setAutoWrite(false)
        h.vm.play(); h.idle(); h.render(0.2)
        h.vm.setParam(id, TrackParam.VOLUME_DB, -4f); h.idle()
        h.vm.stop()
        assertEquals(-4f, h.project.track(id)!!.param(TrackParam.VOLUME_DB), 0.01f)
        assertTrue(h.project.track(id)!!.automation.none { it.points.isNotEmpty() })
    }

    @Test fun oneTapMasteringHitsTheLoudnessTarget() {
        val h = StudioHarness()
        h.vm.newDemo(); h.idle()
        val rows = ArrayList<String>()
        for (target in listOf(-14f, -9f, -16f)) {
            h.vm.setMaster(MasterParam.MST_TARGET_LUFS, target); h.idle()
            h.vm.masterToTarget()
            waitFor(h) { !h.vm.mastering.value }
            val res = h.vm.masterResult.value!!
            // the exported WAV, as the Export screen renders it (master on, 2.5 s tail), measured on the file
            val f = File(h.app.cacheDir, "mastered${target.toInt()}.wav")
            val p = h.project
            h.vm.audio.flush()
            assertTrue(NativeEngine.nativeRenderWav(SnapshotEncoder.encode(p), f.absolutePath, 0, p.contentEnd(), -1, true, Exporter.TAIL_SECONDS, 24) > 0)
            val m = NativeEngine.nativeMeasureLoudness(f.absolutePath)!!
            rows += String.format("  target %5.1f: limiter drive +%.1f dB (%d passes; %.1f LUFS before the limiter) -> exported WAV %.2f LUFS, true peak %.2f dBTP, sample peak %.2f dBFS",
                target, res.driveDb, res.passes, res.lufsBeforeLimiter, m[0], m[1], m[2])
            println(rows.last())
        }
        println("One-tap mastering of the demo song (ceiling −1 dBTP):\n" + rows.joinToString("\n"))
        for (r in rows) {
            val target = r.substringAfter("target").trim().substringBefore(":").toDouble()
            val got = r.substringAfter("exported WAV ").substringBefore(" LUFS").toDouble()
            val tp = r.substringAfter("true peak ").substringBefore(" dBTP").toDouble()
            assertEquals("target $target", target, got, 0.5)
            assertTrue("true peak $tp", tp <= h.project.master(MasterParam.LIMITER_CEILING) + 0.3)
        }
        // undo puts the previous drive back
        val drive = h.project.master(MasterParam.LIMITER_GAIN)
        h.vm.undo(); h.idle()
        assertTrue(abs(h.project.master(MasterParam.LIMITER_GAIN) - drive) > 0.01f)
    }

    @Test fun stemsAddUpToTheMixAndMidiKeepsTracksAndQuarterTones() {
        val h = StudioHarness()
        h.vm.newDemo(); h.idle()
        // an ASCII name: this test machine's JVM has no UTF-8 file names (LANG unset), a phone always has
        h.vm.edit { it.copy(scale = studio.nigun.model.ScaleType.MAQAM_RAST, keyRoot = 0, name = "Studio demo") }; h.idle()
        // the app's own stems export (Export screen path): one WAV per audible track, master chain off
        Exporter.start(h.app, h.project, h.vm.repo.dir(h.project.id), { h.vm.audio.flush() }, ExportOptions(ExportKind.STEMS, tail = true))
        waitFor(h) { Exporter.state.value !is ExportState.Running }
        val done = Exporter.state.value as? ExportState.Done ?: error("export: ${Exporter.state.value}")
        val stems = done.result.files.map { readStereo(it) }
        // the reference mix as 32-bit float: without the master chain (no limiter) the demo's bus sum
        // peaks just over full scale (+0.8 dBFS on a few drum hits over the bass), which a 24-bit file
        // clips while the stems, each under full scale, do not: that clipping, not the stems, made the
        // difference (-58 dB). Summed in float, the stems are the mix to the stems' 24-bit resolution.
        val mix = render(h, "mix-nomaster", master = false, tail = Exporter.TAIL_SECONDS, bits = 32)
        val lens = stems.map { it.first.size }.toSet()
        println("Stems: ${stems.size} files, lengths (frames) $lens, mix ${mix.first.size}")
        assertEquals(1, lens.size)
        assertEquals(mix.first.size, lens.first())
        val n = mix.first.size
        var err = 0.0; var sig = 0.0
        for (i in 0 until n) for (ch in 0..1) {
            val m = if (ch == 0) mix.first[i] else mix.second[i]
            val s = stems.sumOf { (if (ch == 0) it.first[i] else it.second[i]).toDouble() }
            err += (s - m) * (s - m); sig += m.toDouble() * m
        }
        val resid = 10 * log10(err / sig)
        println(String.format("Stems summed vs the mix (master chain off): residual %.1f dB below the mix (24-bit stems, float mix)", resid))
        assertTrue("residual $resid dB", resid < -60)

        // MIDI: one track chunk per instrument / drum track (+ the conductor), quarter tones as pitch bend
        val p = h.project
        val mid = ByteArrayOutputStream().also { ProjectIo.writeMidi(p, it) }.toByteArray()
        var chunks = 0; var i = 14
        while (i + 8 <= mid.size) { if (String(mid, i, 4) == "MTrk") chunks++; i += 8 + ByteBuffer.wrap(mid, i + 4, 4).int }
        val midiTracks = p.tracks.count { it.type != TrackType.AUDIO }
        println("MIDI: $chunks track chunks for $midiTracks instrument/drum tracks + conductor")
        assertEquals(midiTracks + 1, chunks)
        val bends = (0 until mid.size - 2).count { (mid[it].toInt() and 0xF0) == 0xE0 }
        assertTrue("Rast's half-flats are pitch bends", bends > 0)
    }
}
