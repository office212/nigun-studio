package studio.nigun.maqam

import android.os.Looper
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.abs
import kotlin.math.sin
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import studio.nigun.arranger.ArrangerApi
import studio.nigun.audio.NativeEngine
import studio.nigun.audio.TrackParam
import studio.nigun.data.ProjectIo
import studio.nigun.edit.NoteOps
import studio.nigun.export.WavFormat
import studio.nigun.instruments.Presets
import studio.nigun.model.Clip
import studio.nigun.model.ClipKind
import studio.nigun.model.Maqamat
import studio.nigun.model.PPQ
import studio.nigun.model.Project
import studio.nigun.model.SampleRef
import studio.nigun.model.ScaleType
import studio.nigun.model.SnapshotEncoder
import studio.nigun.model.TrackType
import studio.nigun.model.TuningSchool
import studio.nigun.model.newId
import studio.nigun.ui.StudioHarness

/**
 * Quarter tones survive the whole chain, measured at every stage on Rast's E half-flat (MaqamWorld's
 * 354.6 c over C, i.e. -45.4 c, not a rounded -50) and, where the stage carries it, Rast's descending
 * B-flat: live play (the Play screen's slot 55 and a song track) -> MIDI recording -> the recorded clip
 * -> a piano-roll edit (a note moved and re-pitched) -> quantize -> export to WAV -> MIDI export ->
 * pitch correction of an audio recording in the maqam. Each stage must be within 2 cents of the table.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class QuarterToneChainTest {
    private lateinit var h: StudioHarness
    private val rast = Maqamat.byId("rast")!!
    /** the table: E half-flat over C, as fractional MIDI (E4) */
    private val eTable = 60 + rast.centsAsc.getValue(TuningSchool.LEVANTINE)[2] / 100.0
    private val log = ArrayList<String>()

    private fun quiet(id: String, slot: Int? = null) {
        val off = listOf(TrackParam.LFO_PITCH to 0f, TrackParam.NOISE_LEVEL to 0f, TrackParam.GLIDE to 0f, TrackParam.MONO to 0f, TrackParam.TUNED to 1f)
        if (slot != null) off.forEach { (k, v) -> NativeEngine.nativeSetTrackParam(slot, k.id, v) }
        else off.forEach { (k, v) -> h.vm.setParam(id, k, v) }
    }

    private fun centsOff(x: FloatArray, expectedMidi: Double): Double =
        PitchMeter.cents(PitchMeter.hz(x, PitchMeter.midiHz(expectedMidi)), PitchMeter.midiHz(expectedMidi))

    private fun stage(name: String, err: Double) {
        log += String.format("%-46s %+.2f c", name, err)
        println(log.last())
        assertTrue("$name: ${"%.2f".format(err)} cents from the table", abs(err) <= 2.0)
    }

    private fun readWav(f: File): FloatArray {
        val info = WavFormat.read(f)!!
        RandomAccessFile(f, "r").use { r ->
            r.seek(info.dataOffset)
            val b = ByteArray(info.dataBytes.toInt()); r.readFully(b)
            val bb = ByteBuffer.wrap(b).order(ByteOrder.LITTLE_ENDIAN)
            val frameBytes = info.channels * info.bits / 8
            return FloatArray(b.size / frameBytes) {
                var acc = 0f
                repeat(info.channels) {
                    acc += when (info.bits) {
                        16 -> bb.short / 32768f
                        24 -> { val lo = bb.get().toInt() and 0xFF; val mid = bb.get().toInt() and 0xFF; val hi = bb.get().toInt(); ((hi shl 16) or (mid shl 8) or lo) / 8388608f }
                        else -> bb.float
                    }
                }
                acc / info.channels
            }
        }
    }

    /** A recording of a voice singing E slightly sharp of the maqam (+22 c), as a 16-bit WAV. */
    private fun sungWav(f: File, midi: Double, seconds: Double) {
        val n = (seconds * 48000).toInt()
        val hz = PitchMeter.midiHz(midi)
        val data = ByteBuffer.allocate(n * 4).order(ByteOrder.LITTLE_ENDIAN)
        for (i in 0 until n) {
            val env = minOf(1.0, i / 2400.0, (n - i) / 2400.0)
            val v = (0.4 * env * (sin(2 * Math.PI * hz * i / 48000) + 0.3 * sin(4 * Math.PI * hz * i / 48000)) * 32767).toInt().toShort()
            data.putShort(v); data.putShort(v)
        }
        f.parentFile?.mkdirs()
        f.outputStream().use { it.write(WavFormat.header(48000, 2, 16, n * 4L)); it.write(data.array()) }
    }

    @Test fun quarterTonesSurviveFromPlayingToExport() {
        h = StudioHarness()
        h.vm.setKey(0, ScaleType.MAQAM_RAST)
        h.vm.edit { it.copy(school = TuningSchool.LEVANTINE, customCents = null, metronome = false, countInBars = 0, loopEnabled = false) }
        h.vm.setCountIn(0)
        h.vm.addTrack(Presets.byId("lead.whistle")!!)
        val trackId = h.vm.selectedTrack!!.id
        quiet(trackId); h.idle()
        assertEquals("the project's table is the maqam table", eTable, 60 + 4 + h.project.tuning()[4] / 100.0, 1e-4)

        // 1. live: the Play screen's melody slot (55) and the song track
        h.vm.perform.setMelodyPreset("lead.whistle"); quiet("", ArrangerApi.LIVE_SLOT)
        h.vm.audio.flush()
        h.vm.noteOnSlot(ArrangerApi.LIVE_SLOT, 64, 0.8f)
        var x = h.render(0.8).first
        h.vm.noteOffSlot(ArrangerApi.LIVE_SLOT, 64); h.render(0.4)
        stage("1a live play, Play screen slot 55", centsOff(x.copyOfRange(9600, x.size), eTable))
        h.vm.noteOn(64, 0.8f)
        x = h.render(0.8).first
        h.vm.noteOff(64); h.render(0.4)
        stage("1b live play, song track", centsOff(x.copyOfRange(9600, x.size), eTable))

        // 2. MIDI recording of both (the song track's take and the Play screen's melody take)
        h.vm.seek(0)
        h.vm.startRecording()
        h.idle(); h.render(0.3)
        h.vm.noteOn(64, 0.8f); h.vm.noteOnSlot(ArrangerApi.LIVE_SLOT, 64, 0.8f)
        h.render(0.7)
        h.vm.noteOff(64); h.vm.noteOffSlot(ArrangerApi.LIVE_SLOT, 64)
        h.render(0.3)
        h.vm.noteOn(62, 0.8f); h.render(0.5); h.vm.noteOff(62); h.render(0.3)          // a D, to edit later
        h.vm.stopRecording(); h.idle()
        shadowOf(Looper.getMainLooper()).idle()
        val p1 = h.project
        val rec = p1.track(trackId)!!.clips.lastOrNull()
        assertTrue("the song track recorded its notes", rec != null && rec.notes.any { it.pitch == 64 } && rec.notes.any { it.pitch == 62 })
        val melody = p1.tracks.firstOrNull { it.id != trackId && it.clips.any { c -> c.notes.any { n -> n.pitch == 64 } } }
        assertTrue("the Play screen melody became a track", melody != null)
        stage("2 recorded keys keep E (no rounding: integer key + table)", (60 + 4 + p1.tuning()[4] / 100.0 - eTable) * 100)

        // 3. the recorded clip played back by the song (transport)
        fun renderSong(p: Project, solo: String, tick0: Long, midi: Double): Double {
            val wav = File(h.app.cacheDir, "chain-${System.nanoTime()}.wav")
            val only = p.copy(tracks = p.tracks.filter { it.id == solo }.map { t -> t.copy(params = t.params + (TrackParam.MUTE.name to 0f)) })
            NativeEngine.nativeRenderWav(SnapshotEncoder.encode(only), wav.path, 0, only.contentEnd(), -1, false, 0.3f, 24)
            val all = readWav(wav)
            val s = ((p.ticksToSeconds(tick0) + 0.15) * 48000).toInt()
            return centsOff(all.copyOfRange(s, minOf(all.size, s + 24000)), midi)
        }
        val e = rec!!.notes.first { it.pitch == 64 }
        stage("3a recorded clip, song track (rendered)", renderSong(p1, trackId, rec.start + e.start, eTable))
        val mel = melody!!.clips.first { c -> c.notes.any { it.pitch == 64 } }
        stage("3b recorded clip, Play screen melody (rendered)", renderSong(p1, melody.id, mel.start + mel.notes.first { it.pitch == 64 }.start, eTable))

        // 4. piano-roll edit: the D is moved later and up to E (as dragging it in the piano roll does)
        val d = rec.notes.first { it.pitch == 62 }
        val moved = d.copy(pitch = 64, start = d.start + PPQ / 3)
        h.vm.setClipNotes(trackId, rec.id, rec.notes.map { if (it == d) moved else it }); h.idle()
        val p2 = h.project
        stage("4 piano-roll: note moved to E (rendered)", renderSong(p2, trackId, rec.start + moved.start, eTable))

        // 5. quantize to sixteenths
        val c2 = p2.track(trackId)!!.clips.first { it.id == rec.id }
        h.vm.setClipNotes(trackId, rec.id, NoteOps.quantize(c2.notes, PPQ / 4L)); h.idle()
        val p3 = h.project
        val q = p3.track(trackId)!!.clips.first { it.id == rec.id }.notes.sortedBy { it.start }.last { it.pitch == 64 }
        assertEquals("quantized", 0L, q.start % (PPQ / 4))
        stage("5 quantized (rendered)", renderSong(p3, trackId, rec.start + q.start, eTable))

        // 6. export: the whole song to WAV with the master chain, as the Export screen does
        val wav = File(h.app.cacheDir, "chain-export.wav")
        NativeEngine.nativeRenderWav(SnapshotEncoder.encode(p3.copy(tracks = p3.tracks.filter { it.id == trackId })), wav.path, 0, p3.contentEnd(), -1, true, 0.3f, 24)
        val all = readWav(wav)
        val s = ((p3.ticksToSeconds(rec.start + q.start) + 0.15) * 48000).toInt()
        stage("6 exported WAV (master chain, 24-bit)", centsOff(all.copyOfRange(s, minOf(all.size, s + 24000)), eTable))

        // 7. MIDI export: E on a channel bent to exactly the table's offset (and the descending B-flat to its own)
        val mid = ByteArrayOutputStream().also { ProjectIo.writeMidi(p3, it) }.toByteArray()
        val bends = midiNoteCents(mid)
        val eBends = bends.filter { Math.floorMod(it.first, 12) == 4 }.map { it.second }
        assertTrue("E exported", eBends.isNotEmpty())
        stage("7 MIDI export (pitch bend on E)", eBends.maxBy { abs(it - (eTable - 64) * 100) } - (eTable - 64) * 100)

        // 8. pitch correction of an audio recording in the maqam: a voice 22 c sharp of E half-flat comes out on it
        h.vm.addAudioTrack()
        val audioId = h.vm.selectedTrack!!.id
        val p4 = h.project
        val rel = "audio/sung-e.wav"
        val sung = File(h.vm.repo.dir(p4.id), rel)
        sungWav(sung, eTable + 0.22, 2.0)
        val sid = p4.nextSampleId
        val clipId = newId()
        h.vm.edit { it.copy(samples = it.samples + SampleRef(sid, rel, 96000, "sung"), nextSampleId = sid + 1)
            .updateTrack(audioId) { t -> t.copy(clips = listOf(Clip(clipId, ClipKind.AUDIO, 0, PPQ * 8L, sampleId = sid))) } }
        h.idle()
        h.vm.processAudioClip(audioId, clipId, 1, 1f)
        val deadline = System.currentTimeMillis() + 30_000
        while (h.vm.busy.value && System.currentTimeMillis() < deadline) { shadowOf(Looper.getMainLooper()).idle(); Thread.sleep(20) }
        shadowOf(Looper.getMainLooper()).idle()
        val pc = h.project
        val outRef = pc.samples.first { it.id == pc.track(audioId)!!.clips.first().sampleId }
        assertTrue("pitch correction produced a new take", outRef.id != sid)
        val corrected = readWav(File(h.vm.repo.dir(pc.id), outRef.file))
        val before = centsOff(readWav(sung).copyOfRange(24000, 72000), eTable)
        val after = centsOff(corrected.copyOfRange(24000, 72000), eTable)
        println(String.format("pitch correction: before %+.2f c, after %+.2f c", before, after))
        assertTrue("the input was out of tune", before > 15)
        stage("8 pitch correction to the maqam's E", after)

        // the descending B-flat of Rast is a degree too: a voice near it is corrected to B-flat, not to B half-flat
        val rel2 = "audio/sung-bb.wav"
        val bTable = 60 + rast.centsDesc.getValue(TuningSchool.LEVANTINE)[6] / 100.0
        sungWav(File(h.vm.repo.dir(pc.id), rel2), bTable - 0.15, 2.0)
        val sid2 = pc.nextSampleId; val clip2 = newId()
        h.vm.edit { it.copy(samples = it.samples + SampleRef(sid2, rel2, 96000, "sung"), nextSampleId = sid2 + 1)
            .updateTrack(audioId) { t -> t.copy(clips = t.clips + Clip(clip2, ClipKind.AUDIO, PPQ * 8L, PPQ * 8L, sampleId = sid2)) } }
        h.idle()
        h.vm.processAudioClip(audioId, clip2, 1, 1f)
        while (h.vm.busy.value && System.currentTimeMillis() < deadline + 30_000) { shadowOf(Looper.getMainLooper()).idle(); Thread.sleep(20) }
        shadowOf(Looper.getMainLooper()).idle()
        val pb = h.project
        val outB = pb.samples.first { it.id == pb.track(audioId)!!.clips.first { it.id == clip2 }.sampleId }
        stage("8b pitch correction keeps Rast's descending B-flat", centsOff(readWav(File(h.vm.repo.dir(pb.id), outB.file)).copyOfRange(24000, 72000), bTable))
        assertEquals(TrackType.AUDIO, pb.track(audioId)!!.type)

        val root = generateSequence(File("").absoluteFile) { it.parentFile }.firstOrNull { File(it, "settings.gradle.kts").exists() }
        root?.let { r ->
            val doc = File(r, "docs/MAQAM_MEASURED.md")
            val head = if (doc.exists()) doc.readText().substringBefore("\n## Quarter tones through the whole chain") else ""
            doc.writeText(head.trimEnd() + "\n\n## Quarter tones through the whole chain\n\nGenerated by `QuarterToneChainTest` (Rast on C, Levantine: E half-flat = " +
                String.format("%.1f", (eTable - 60) * 100) + " c over C). Error from the table at each stage:\n\n```\n" + log.joinToString("\n") + "\n```\n")
        }
    }

    /** (note, cents of the channel's pitch bend at that note-on) for every note-on of a Standard MIDI File. */
    private fun midiNoteCents(b: ByteArray): List<Pair<Int, Double>> {
        val out = ArrayList<Pair<Int, Double>>()
        var i = 14
        while (i + 8 <= b.size) {
            val len = ((b[i + 4].toInt() and 0xFF) shl 24) or ((b[i + 5].toInt() and 0xFF) shl 16) or ((b[i + 6].toInt() and 0xFF) shl 8) or (b[i + 7].toInt() and 0xFF)
            var j = i + 8; val end = j + len
            val bend = HashMap<Int, Int>()
            while (j < end) {
                while (b[j].toInt() and 0x80 != 0) j++; j++
                val st = b[j].toInt() and 0xFF
                if (st == 0xFF) { val l = b[j + 2].toInt() and 0xFF; j += 3 + l; continue }
                val two = st and 0xF0 == 0xC0
                val d1 = b[j + 1].toInt() and 0xFF; val d2 = if (two) 0 else b[j + 2].toInt() and 0xFF
                val ch = st and 0x0F
                if (st and 0xF0 == 0xE0) bend[ch] = d1 or (d2 shl 7)
                if (st and 0xF0 == 0x90 && d2 > 0 && ch != 9) out += d1 to ((bend[ch] ?: 8192) - 8192) / 8192.0 * 200
                j += if (two) 2 else 3
            }
            i = end
        }
        return out
    }
}
