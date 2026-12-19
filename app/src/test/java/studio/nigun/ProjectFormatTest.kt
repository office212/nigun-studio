package studio.nigun

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.file.Files
import org.junit.Assert.*
import org.junit.Test
import studio.nigun.data.ProjectIo
import studio.nigun.data.ProjectRepository
import studio.nigun.data.RecordingMarker
import studio.nigun.model.*

class ProjectFormatTest {
    private val demo = DemoProject.build(hebrew = false)

    @Test fun jsonRoundTripIsExact() {
        val back = ProjectIo.fromJson(ProjectIo.toJson(demo))
        assertEquals(demo, back)
    }

    @Test fun unknownFieldsAreIgnoredAndNewerFormatsRejected() {
        val json = ProjectIo.toJson(demo).replaceFirst("{", "{\"futureField\":42,")
        assertEquals(demo, ProjectIo.fromJson(json))
        val newer = ProjectIo.toJson(demo.copy(formatVersion = 99))
        assertThrows(IllegalArgumentException::class.java) { ProjectIo.fromJson(newer) }
    }

    @Test fun packageExportImportRestoresTheSameState() {
        val dir = Files.createTempDirectory("nigun").toFile()
        File(dir, "audio").mkdirs()
        val wav = File(dir, "audio/take1.wav").apply { writeBytes(ByteArray(1000) { it.toByte() }) }
        val p = demo.copy(samples = listOf(SampleRef(0, "audio/take1.wav", 250, "take")), nextSampleId = 1)
        val bytes = ByteArrayOutputStream().also { ProjectIo.writePackage(p, dir, it) }.toByteArray()
        val target = Files.createTempDirectory("nigun-import").toFile()
        val back = ProjectIo.readPackage(ByteArrayInputStream(bytes), target)
        assertEquals(p, back)
        assertArrayEquals(wav.readBytes(), File(target, "audio/take1.wav").readBytes())
    }

    @Test fun repositorySurvivesInterruptedWrites() {
        val repo = ProjectRepository(Files.createTempDirectory("repo").toFile())
        repo.save(demo)
        val edited = demo.copy(name = "edited", tempo = 101f)
        repo.save(edited)
        assertEquals(edited, repo.load(demo.id))
        // simulate the phone dying mid-write: project.json truncated -> backup is used
        File(repo.dir(demo.id), "project.json").writeText("{\"formatVersion\":1,\"id\":")
        assertEquals(demo, repo.load(demo.id))
        // duplicate and delete
        val copy = repo.duplicate(demo.id, "copy")
        assertNotEquals(demo.id, copy.id)
        assertEquals(2, repo.list().size)
        repo.delete(copy.id)
        assertEquals(1, repo.list().size)
        // recording marker round trip
        val m = RecordingMarker("audio/rec.wav", "t1", 960, 3, 512)
        repo.writeMarker(demo.id, m)
        assertEquals(m, repo.readMarker(demo.id))
        repo.clearMarker(demo.id)
        assertNull(repo.readMarker(demo.id))
    }

    @Test fun drawnNoteSurvivesSaveAndReload() {
        // "a drawn note is heard, saved and survives a force close": the save path is the same one
        // autosave uses after every edit.
        val repo = ProjectRepository(Files.createTempDirectory("repo2").toFile())
        val t = demo.tracks.first()
        val clip = t.clips.first()
        val drawn = Note(84, 480, 240, 0.9f)
        val edited = demo.updateTrack(t.id) { it.copy(clips = listOf(clip.copy(notes = clip.notes + drawn))) }
        repo.save(edited)
        val reloaded = ProjectRepository(repo.dir(demo.id).parentFile!!).load(demo.id)  // fresh instance, like a new process
        assertTrue(reloaded.tracks.first().clips.first().notes.contains(drawn))
        val events = SnapshotEncoder.expandNotes(reloaded.tracks.first().clips.first())
        assertTrue(events.any { it.note == 84 && it.type == SnapshotEncoder.SEQ_ON && it.tick == 480L })
    }

    @Test fun clipLoopExpansion() {
        val c = Clip("c", ClipKind.MIDI, start = 1000, length = 3000, loopLength = 1000, notes = listOf(Note(60, 0, 100, 1f), Note(62, 900, 400, 1f)))
        val ev = SnapshotEncoder.expandNotes(c)
        val ons = ev.filter { it.type == SnapshotEncoder.SEQ_ON }.map { it.tick }
        assertEquals(listOf(1000L, 1900L, 2000L, 2900L, 3000L, 3900L), ons.sorted())
        // note crossing the clip end is cut there
        assertEquals(4000L, ev.filter { it.type == SnapshotEncoder.SEQ_OFF && it.note == 62 }.maxOf { it.tick })
    }

    @Test fun snapshotMatchesTheEngineFixture() {
        // The C++ test suite parses this same file (engine-tests/fixtures/demo_snapshot.bin), which
        // proves the Kotlin encoder and the C++ parser agree byte for byte.
        val bytes = SnapshotEncoder.encode(DemoProject.build(false))
        val bb = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        assertEquals(0x3153474E, bb.int); assertEquals(2, bb.int); assertEquals(4, bb.int); assertEquals(4, bb.int)
        assertEquals(12, bb.int); repeat(12) { bb.float }
        assertEquals(6, bb.int)
        val root = generateSequence(File("").absoluteFile) { it.parentFile }.first { File(it, "engine-tests").exists() }
        val fixture = File(root, "engine-tests/fixtures/demo_snapshot.bin")
        if (System.getenv("NIGUN_UPDATE_FIXTURES") == "1" || !fixture.exists()) { fixture.parentFile.mkdirs(); fixture.writeBytes(bytes) }
        assertArrayEquals("regenerate with NIGUN_UPDATE_FIXTURES=1 if the demo changed on purpose", fixture.readBytes(), bytes)
    }

    @Test fun midiExportIsWellFormed() {
        val out = ByteArrayOutputStream().also { ProjectIo.writeMidi(demo, it) }.toByteArray()
        assertEquals("MThd", String(out, 0, 4))
        val tracks = ((out[10].toInt() and 0xFF) shl 8) or (out[11].toInt() and 0xFF)
        assertEquals(1 + demo.tracks.size, tracks)
        val ppq = ((out[12].toInt() and 0xFF) shl 8) or (out[13].toInt() and 0xFF)
        assertEquals(PPQ, ppq)
        var count = 0; var i = 14
        while (i + 8 <= out.size) { if (String(out, i, 4) == "MTrk") count++; val len = ByteBuffer.wrap(out, i + 4, 4).int; i += 8 + len }
        assertEquals(tracks, count)
    }
}
