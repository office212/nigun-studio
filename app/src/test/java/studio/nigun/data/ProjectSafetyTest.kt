package studio.nigun.data

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.util.Calendar
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.random.Random
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.*
import org.junit.Test
import studio.nigun.model.*

/**
 * "Projects that are safe": atomic autosave, crash recovery, version history with pruning, backup and import,
 * and opening files of older (and newer) versions of the app without losing anything.
 */
class ProjectSafetyTest {
    private val demo = DemoProject.build(hebrew = false)
    private fun tmp(name: String) = Files.createTempDirectory(name).toFile()
    private fun notes(p: Project) = p.tracks.associate { t -> t.id to t.clips.flatMap { c -> c.notes } }
    private fun fixture(name: String) = javaClass.getResource("/upgrade/$name")!!.readText()

    // ------------------------------------------------------------------ 1. autosave is atomic
    @Test fun aWriteCutAtAnyByteLeavesThePreviousWholeState() {
        val root = tmp("cut")
        val repo = ProjectRepository(root)
        repo.save(demo)
        val v2 = demo.copy(name = "second", tempo = 99f)
        val size = ProjectIo.toJson(v2).toByteArray().size
        val rnd = Random(6)
        val cuts = (List(60) { rnd.nextInt(size) } + listOf(0, 1, size - 1)).distinct()
        for (cut in cuts) {
            repo.crashAfterBytes = cut.toLong()
            assertThrows(IOException::class.java) { repo.save(v2) }
            repo.crashAfterBytes = -1
            // a new process (fresh repository) opens the previous state, whole
            val opened = ProjectRepository(root).open(demo.id)
            assertEquals("cut at byte $cut", demo, opened.project)
            assertEquals(ProjectRepository.Source.MAIN, opened.source)
        }
        // the process dies between the two renames: project.json is gone for a moment; the finished temp file is used
        repo.crashBetweenRenames = true
        assertThrows(IOException::class.java) { repo.save(v2) }
        repo.crashBetweenRenames = false
        assertFalse(File(repo.dir(demo.id), "project.json").exists())
        val opened = ProjectRepository(root).open(demo.id)
        assertEquals(v2, opened.project)
        assertEquals(ProjectRepository.Source.PENDING, opened.source)
        assertEquals(v2, ProjectIo.fromJson(File(repo.dir(demo.id), "project.json").readText()))   // written back whole
        println("interrupted writes: ${cuts.size} cut points + a crash between renames, all reopened whole")
    }

    @Test fun aTornProjectFileFallsBackToTheBackupThenTheNewestVersionNeverEmpty() {
        val root = tmp("torn")
        var now = 1_800_000_000_000L
        val repo = ProjectRepository(root) { now }
        repo.save(demo)
        now += 1000
        val v2 = demo.copy(name = "v2")
        repo.save(v2)
        now += 1000
        val v3 = demo.copy(name = "v3")
        repo.save(v3)
        val main = File(repo.dir(demo.id), "project.json")
        val bak = File(repo.dir(demo.id), "project.json.bak")
        val rnd = Random(7)
        val full = main.readBytes()
        // project.json torn at a random byte (storage fault): the backup (v2) opens, and the user is told
        repeat(20) {
            main.writeBytes(full.copyOf(rnd.nextInt(full.size - 1)))
            val o = ProjectRepository(root) { now }.open(demo.id)
            assertEquals(v2, o.project)
            assertEquals(ProjectRepository.Source.BACKUP, o.source)
            main.writeBytes(full)
        }
        // both torn: the newest version snapshot opens (the first save made one), with the project's id
        main.writeBytes(full.copyOf(100)); bak.writeBytes(ByteArray(0))
        val o = ProjectRepository(root) { now }.open(demo.id)
        assertEquals(ProjectRepository.Source.VERSION, o.source)
        assertEquals(demo.id, o.project.id)
        assertTrue(o.project.tracks.isNotEmpty())
        // the damaged file is kept, not deleted
        assertTrue(File(repo.dir(demo.id), "versions").listFiles()!!.any { it.name.endsWith(".broken") && it.length() == 100L })
        // and project.json is whole again
        assertEquals(o.project, ProjectIo.fromJson(main.readText()))
    }

    // ------------------------------------------------------------------ 2. crash during a recording
    // (through the app and the real native WAV repair: ProjectSafetyUiTest.aTakeCutByACrash...)

    // ------------------------------------------------------------------ 3. version history
    @Test fun bigChangesAndHoursMakeVersionsAndIdenticalOnesAreNotRepeated() {
        var now = 1_800_000_000_000L
        val repo = ProjectRepository(tmp("hist")) { now }
        repo.save(demo)
        assertEquals(1, repo.history.files(demo.id).size)            // the first save keeps a version
        now += 60_000
        repo.save(demo.copy(tempo = 100f))
        assertEquals(1, repo.history.files(demo.id).size)            // small edit within the hour: none
        now += 60_000
        val beforeMaqam = demo.copy(tempo = 100f)
        val other = ScaleType.entries.first { it != demo.scale && it.name.startsWith("MAQAM") }
        repo.save(beforeMaqam.copy(scale = other))                     // maqam change: the state before it is kept
        val v = repo.history.list(demo.id)
        assertEquals(2, v.size)
        assertEquals(ProjectHistory.Reason.BEFORE_CHANGE, v.first().reason)
        assertEquals(demo.scale, repo.history.read(demo.id, v.first().file).scale)
        // a track deleted: kept before
        now += 60_000
        val cur = repo.load(demo.id)
        repo.save(cur.copy(tracks = cur.tracks.drop(1)))
        assertEquals(ProjectHistory.Reason.BEFORE_CHANGE, repo.history.list(demo.id).first().reason)
        assertEquals(cur.tracks.size, repo.history.list(demo.id).first().tracks)
        // an hour later any save keeps one
        now += ProjectHistory.HOUR
        repo.save(repo.load(demo.id).copy(tempo = 104f))
        assertEquals(ProjectHistory.Reason.HOURLY, repo.history.list(demo.id).first().reason)
        // the same song again is not written twice
        val n = repo.history.files(demo.id).size
        assertNull(repo.history.snapshot(repo.load(demo.id).copy(playhead = 777), ProjectHistory.Reason.SESSION))
        assertEquals(n, repo.history.files(demo.id).size)
    }

    @Test fun restoreMakesANewCurrentStateAndKeepsTheReplacedOneInHistory() {
        var now = 1_800_000_000_000L
        val repo = ProjectRepository(tmp("restore")) { now }
        repo.save(demo)
        val first = repo.history.list(demo.id).single()
        now += 10_000
        val edited = demo.copy(name = "edited", tracks = demo.tracks.take(2))
        repo.save(edited)
        val before = repo.history.files(demo.id).size
        now += 10_000
        val restored = repo.history.restore(demo.id, first.file)
        assertEquals(demo.tracks, restored.tracks)
        assertEquals(demo.name, repo.load(demo.id).name)
        assertEquals(demo.id, repo.load(demo.id).id)
        val after = repo.history.list(demo.id)
        assertTrue(after.size > before)
        // the replaced state is there to go back to
        val replaced = after.first { it.reason == ProjectHistory.Reason.BEFORE_RESTORE }
        assertEquals("edited", repo.history.read(demo.id, replaced.file).name)
        assertEquals(2, replaced.tracks)
        assertTrue("the restored version itself stays", after.any { it.file == first.file })
    }

    @Test fun pruningKeepsTwentyAndOneADayForThirtyDaysAndNeverTouchesProjectOrAudio() {
        var now = 1_800_000_000_000L
        val repo = ProjectRepository(tmp("prune")) { now }
        val wav = "audio/old-take.wav"
        val withAudio = demo.copy(samples = listOf(SampleRef(0, wav, 48000, "t")), nextSampleId = 1)
        File(repo.dir(demo.id), wav).apply { parentFile.mkdirs(); writeBytes(ByteArray(4000) { 7 }) }
        repo.save(withAudio)
        val ever = ArrayList<Long>(repo.history.files(demo.id).map { ProjectHistory.timeOf(it.name) })
        // 60 days of work, 5 versions a day (every four hours), each a different song
        val start = now
        for (day in 0 until 60) for (k in 0 until 5) {
            now = start + day * ProjectHistory.DAY + k * 4 * ProjectHistory.HOUR
            val name = repo.history.snapshot(demo.copy(tempo = 60f + day + k * 0.1f, samples = if (day < 3) withAudio.samples else emptyList()), ProjectHistory.Reason.MANUAL)
            ever += ProjectHistory.timeOf(name!!)
        }
        // the current project no longer uses the take: only old versions do
        repo.save(demo.copy(tempo = 200f))
        val kept = repo.history.files(demo.id).map { ProjectHistory.timeOf(it.name) }.toSet()
        // expected: of every version ever written, the newest 20 + the newest of each calendar day of the last 30 days
        fun day(t: Long) = Calendar.getInstance().run { timeInMillis = t; get(Calendar.YEAR) * 1000 + get(Calendar.DAY_OF_YEAR) }
        val all = ever.sortedDescending()
        val expected = HashSet(all.take(20))
        val seen = HashSet<Int>()
        for (t in all) if (now - t <= 30 * ProjectHistory.DAY && seen.add(day(t))) expected += t
        assertEquals(expected, kept)
        assertTrue(kept.size in 40..55)
        println("pruning: ${ever.size} versions over 60 days -> ${kept.size} kept")
        // the project and its audio are untouched
        assertEquals(200f, repo.load(demo.id).tempo)
        assertTrue(File(repo.dir(demo.id), wav).exists())
        // audio cleanup (never automatic) keeps a file any version or the backup still refers to
        File(repo.dir(demo.id), wav).setLastModified(0)
        repo.history.snapshot(withAudio.copy(name = "uses the take"), ProjectHistory.Reason.MANUAL)
        repo.save(demo.copy(tempo = 201f))   // neither project.json nor its backup refer to the take now
        val orphan = File(repo.dir(demo.id), "audio/orphan.wav").apply { writeBytes(ByteArray(100)); setLastModified(0) }
        repo.pruneAudio(repo.load(demo.id))
        assertTrue("audio referenced by a version survives", File(repo.dir(demo.id), wav).exists())
        assertFalse("audio nothing refers to goes (only when asked)", orphan.exists())
    }

    // ------------------------------------------------------------------ 4. backup and import
    private fun projectWithAudio(repo: ProjectRepository, name: String): Project {
        val p0 = DemoProject.build(false).copy(id = newId(), name = name)
        val wav = File(repo.dir(p0.id), "audio/take.wav").apply { parentFile.mkdirs(); writeBytes(Random(name.hashCode()).nextBytes(10_000)) }
        val p = p0.copy(samples = listOf(SampleRef(0, "audio/take.wav", (wav.length() / 2), "take")), nextSampleId = 1)
        repo.save(p)
        return p
    }

    @Test fun fullBackupRoundTripsAndImportingAgainMakesCopiesNotOverwrites() {
        var now = 1_800_000_000_000L
        val src = ProjectRepository(tmp("bk-src")) { now }
        val a = projectWithAudio(src, "Alef")
        val b = projectWithAudio(src, "Bet")
        now += ProjectHistory.HOUR
        src.save(a.copy(tempo = 77f))
        val a2 = src.load(a.id)
        val zip = ByteArrayOutputStream().also { assertEquals(2, ProjectBackup.exportAll(src, it, withVersions = true)) }.toByteArray()

        val dst = ProjectRepository(tmp("bk-dst")) { now }
        val r = ProjectBackup.import(dst, ByteArrayInputStream(zip))
        assertEquals(2, r.projects.size); assertEquals(0, r.renamed)
        assertEquals(a2.copy(), dst.load(a.id))
        assertEquals(b, dst.load(b.id))
        assertArrayEquals(File(src.dir(a.id), "audio/take.wav").readBytes(), File(dst.dir(a.id), "audio/take.wav").readBytes())
        assertTrue("history came along", dst.history.files(a.id).size >= src.history.files(a.id).size)

        // importing the same file again: two more projects, new ids, the originals untouched
        val r2 = ProjectBackup.import(dst, ByteArrayInputStream(zip), " (copy)")
        assertEquals(2, r2.renamed)
        assertEquals(4, dst.list().size)
        assertTrue(r2.projects.none { it.id == a.id || it.id == b.id })
        assertEquals(a2, dst.load(a.id))
        val copyA = r2.projects.single { it.name == "Alef (copy)" }
        assertEquals(notes(a2), notes(dst.load(copyA.id)))
        assertArrayEquals(File(src.dir(a.id), "audio/take.wav").readBytes(), File(dst.dir(copyA.id), "audio/take.wav").readBytes())
        // a version of the copy restores into the copy, not into the original
        val v = dst.history.list(copyA.id).last()
        val restored = dst.history.restore(copyA.id, v.file)
        assertEquals(copyA.id, restored.id)
        assertEquals(a2, dst.load(a.id))
    }

    @Test fun theOlderSingleProjectFileAndABareJsonImportToo() {
        val src = ProjectRepository(tmp("legacy-src"))
        val a = projectWithAudio(src, "Legacy")
        // the .nigun file every earlier version exported
        val nigun = ByteArrayOutputStream().also { ProjectIo.writePackage(a, src.dir(a.id), it) }.toByteArray()
        val dst = ProjectRepository(tmp("legacy-dst"))
        val p = ProjectBackup.import(dst, ByteArrayInputStream(nigun)).projects.single()
        assertEquals(a.tracks, p.tracks)
        assertArrayEquals(File(src.dir(a.id), "audio/take.wav").readBytes(), File(dst.dir(p.id), "audio/take.wav").readBytes())
        // one project with its history in the same layout; an older app reads it as before (it skips versions/)
        val one = ByteArrayOutputStream().also { ProjectBackup.exportProject(src, a.id, it, true) }.toByteArray()
        assertEquals(a, ProjectIo.readPackage(ByteArrayInputStream(one), tmp("old-reader")))
        // a bare project.json
        val bare = ProjectBackup.import(dst, ByteArrayInputStream(fixture("device-fields-v0.1.16.json").toByteArray())).projects.single()
        assertEquals(404, ProjectHistory.noteCount(bare))
        assertEquals(2, dst.list().size)
    }

    @Test fun aBadFileImportsNothingAndLeavesNothingBehind() {
        val dst = ProjectRepository(tmp("bad"))
        dst.save(demo)
        val evil = ByteArrayOutputStream().also { o ->
            ZipOutputStream(o).use { z ->
                z.putNextEntry(ZipEntry("project.json")); z.write(ProjectIo.toJson(demo).toByteArray()); z.closeEntry()
                z.putNextEntry(ZipEntry("../../escape.wav")); z.write(ByteArray(10)); z.closeEntry()
            }
        }.toByteArray()
        assertThrows(IOException::class.java) { ProjectBackup.import(dst, ByteArrayInputStream(evil)) }
        val cut = ByteArrayOutputStream().also { ProjectBackup.exportAll(dst, it, true) }.toByteArray().let { it.copyOf(it.size / 3) }
        assertThrows(Exception::class.java) { ProjectBackup.import(dst, ByteArrayInputStream(cut)) }
        assertEquals(listOf(demo.id), dst.rootDir().listFiles()!!.map { it.name })   // no stray folders
        assertEquals(demo, dst.load(demo.id))
    }

    // ------------------------------------------------------------------ 5. upgrade safety
    @Test fun projectsFromOlderVersionsOpenAndSaveWithoutLosingAnything() {
        for (name in listOf("fields-v0.1.5.json", "device-fields-v0.1.9.json", "device-fields-v0.1.16.json", "device-round5-chordtrack.json")) {
            val text = fixture(name)
            val id = ProjectIo.json.parseToJsonElement(text).jsonObject["id"]!!.jsonPrimitive.content
            val root = tmp("up")
            File(root, "$id/project.json").apply { parentFile.mkdirs(); writeText(text) }
            val repo = ProjectRepository(root)
            val p = repo.open(id).project
            val raw = ProjectIo.json.parseToJsonElement(text).jsonObject
            assertEquals(name, 404, ProjectHistory.noteCount(p))
            assertEquals(name, 6, p.tracks.size)
            repo.save(p.copy(tempo = p.tempo + 1))
            val back = ProjectRepository(root).load(id)
            assertEquals(name, notes(p), notes(back))
            assertEquals(name, p.tracks.map { it.params }, back.tracks.map { it.params })
            assertEquals(name, p.customCents, back.customCents)
            // every field the old file had is still written
            val saved = ProjectIo.json.parseToJsonElement(File(root, "$id/project.json").readText()).jsonObject
            assertTrue(name, saved.keys.containsAll(raw.keys))
        }
        // the round-5 fields with content survive a save
        val repo = ProjectRepository(tmp("r5"))
        val r5 = demo.copy(chordTrack = ChordTrack(listOf(ChordMark(0, 9, "MIN"), ChordMark(1920, 2, "ROOT", maqam = "bayati"))),
            scaleOffsets = mapOf("MINOR" to List(12) { if (it == 4) -50f else 0f }), maqamOffsets = mapOf("rast" to List(12) { it * 1f }),
            samples = listOf(SampleRef(0, "audio/x.wav", 10)))
        repo.save(r5)
        assertEquals(r5, ProjectRepository(repo.rootDir()).load(r5.id))
    }

    @Test fun fieldsOfANewerAppAreKeptAndANewerFormatIsNeverOverwritten() {
        val root = tmp("future")
        val d = File(root, demo.id).apply { mkdirs() }
        // a later app (same format) added a field this one does not know: it survives our save
        val future = ProjectIo.toJson(demo).replaceFirst("{", "{\"lyrics\":{\"lines\":[\"ya ribon\"]},")
        File(d, "project.json").writeText(future)
        val repo = ProjectRepository(root)
        val p = repo.open(demo.id).project
        repo.save(p.copy(tempo = 133f))
        val saved = ProjectIo.json.parseToJsonElement(File(d, "project.json").readText()).jsonObject
        assertEquals("{\"lines\":[\"ya ribon\"]}", saved["lyrics"].toString())
        assertEquals(133f, ProjectRepository(root).load(demo.id).tempo)
        // and also when the first thing this process does is save (no open first)
        File(d, "project.json").writeText(future)
        ProjectRepository(root).save(demo.copy(tempo = 140f))
        assertNotNull(ProjectIo.json.parseToJsonElement(File(d, "project.json").readText()).jsonObject["lyrics"])

        // a file in a newer format: not opened (no fallback to an older backup) and never saved over
        val newer = ProjectIo.toJson(demo.copy(formatVersion = Project.FORMAT_VERSION + 1))
        File(d, "project.json").writeText(newer)
        val r2 = ProjectRepository(root)
        assertThrows(NewerFormatException::class.java) { r2.open(demo.id) }
        assertThrows(NewerFormatException::class.java) { r2.save(demo) }
        assertEquals(newer, File(d, "project.json").readText())
        assertEquals(Project.FORMAT_VERSION + 1, ProjectIo.json.parseToJsonElement(File(d, "project.json").readText()).jsonObject["formatVersion"]!!.jsonPrimitive.int)
    }
}
