package studio.nigun.data

import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.util.zip.ZipFile
import kotlinx.coroutines.Job
import kotlinx.serialization.json.jsonObject
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeFalse
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import studio.nigun.R
import studio.nigun.Screen
import studio.nigun.SettingsFile
import studio.nigun.StudioViewModel
import studio.nigun.arranger.ArrangerControllerImpl
import studio.nigun.arranger.ChordMode
import studio.nigun.arranger.StyleLibrary
import studio.nigun.audio.TrackParam
import studio.nigun.audio.sampler.InstrumentBuilder
import studio.nigun.audio.sampler.SamplerSession
import studio.nigun.audio.sampler.UserInstrument
import studio.nigun.audio.sampler.UserInstruments
import studio.nigun.backupExtras
import studio.nigun.model.Project
import studio.nigun.model.SampleRef
import studio.nigun.model.ScaleType
import studio.nigun.model.TrackType
import studio.nigun.rhythm.MyRhythms
import studio.nigun.rhythm.RhythmLayers
import studio.nigun.rhythm.RhythmLibrary
import studio.nigun.sampler.MyInstrumentTest
import studio.nigun.saveTuningPreset
import studio.nigun.setDegreeOffset
import studio.nigun.tuningPresets
import studio.nigun.ui.StudioHarness
import studio.nigun.ui.instruments.TouchCurve
import studio.nigun.ui.live.settlePacks
import studio.nigun.ui.perform.KeySize
import studio.nigun.ui.perform.Scene
import studio.nigun.ui.perform.Scenes
import studio.nigun.ui.theme.LiveUi

/**
 * "Back up all" holds everything the player made or chose, not only the songs: a new phone gets back the setlists, the
 * saved rhythms, scenes and maqam tunings, every built instrument and the settings, through both import buttons (they
 * share StudioViewModel.importBackup). What is on the phone already is never replaced, one part that can't be read
 * doesn't stop the others, and the file stays one that released versions can read.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "en")
class FullBackupTest {
    private val app = androidx.test.core.app.ApplicationProvider.getApplicationContext<android.app.Application>()
    private val file = File(app.cacheDir, "nigun-backup.zip")
    private val phones = ArrayList<StudioHarness>()
    private val restarted = ArrayList<StudioViewModel>()

    @Before fun start() { LiveUi.enabled = false }
    @After fun end() {
        phones.lastOrNull()?.let { h -> settlePacks(h, *(phones.map { it.vm } + restarted).toTypedArray()) }
        wipe(); LiveUi.enabled = true
    }

    /** What the app keeps beside the songs and the settings (StudioHarness clears those two). */
    private fun wipe() {
        for (n in listOf(Setlists.FILE, "${Setlists.FILE}.bak", "${Setlists.FILE}.tmp", "my_rhythms.json")) File(app.filesDir, n).deleteRecursively()
        File(app.filesDir, "instruments").deleteRecursively()
        UserInstruments.init(app.filesDir)
        RhythmLibrary.mine = emptyList()
        RhythmLayers.onChange = {}
        RhythmLayers.clear()
        TouchCurve.mode = TouchCurve.NORMAL
    }
    private fun newPhone(): StudioHarness { wipe(); return StudioHarness().also { phones += it } }

    private fun StudioHarness.finish(job: Job) {
        val until = System.currentTimeMillis() + 30_000
        while (!job.isCompleted) { check(System.currentTimeMillis() < until) { "not finished" }; idle(); Thread.sleep(2) }
        idle()
    }
    private fun StudioHarness.message() = vm.ui.value.let { app.getString(it.message!!, it.messageArg) }
    private fun StudioHarness.backUpAll(): String { finish(vm.backup({ file.outputStream() })); return message() }
    private fun StudioHarness.importFile(): List<Project> {
        var got: List<Project>? = null
        finish(vm.importBackup({ file.inputStream() }) { got = it })
        return got!!
    }
    private fun names() = ZipFile(file).use { z -> z.entries().toList().map { it.name } }
    private fun text(name: String) = ZipFile(file).use { z -> z.getInputStream(z.getEntry(name)).bufferedReader().readText() }
    private fun preset(u: UserInstrument) = UserInstruments.PREFIX + u.uid

    /** A full backup file with these parts and no songs, as another phone could have written it. */
    private fun fileWith(vararg parts: Pair<String, String>) =
        file.outputStream().use { ProjectBackup.exportAll(ProjectRepository(File(app.cacheDir, "no-songs")), it, true, extras = ProjectBackup.Extras(mapOf(*parts))) }

    @Test fun everythingThePlayerMadeComesBackOnANewPhone() {
        val old = newPhone()
        val vm = old.vm
        val inSong = UserInstruments.save("In a song", built)
        val unused = UserInstruments.save("Not used yet", built)
        val inScene = UserInstruments.save("Deleted, but a scene plays it", built)
        val deleted = UserInstruments.save("Deleted", built)
        vm.addTrack(UserInstruments.preset(preset(inSong))!!); old.idle()
        val drums = old.project.tracks.first { it.type == TrackType.DRUMS }
        vm.saveMyRhythm(drums.id, drums.clips.first().id, "My beat")
        val rhythm = RhythmLibrary.mine.single()
        vm.setKey(2, ScaleType.MAQAM_BAYATI); vm.setDegreeOffset(1, -12f)
        val tuning = vm.saveTuningPreset("My bayati")!!
        vm.perform.setMelodyPreset(preset(inScene)); old.idle()
        val scene = vm.perform.saveScene("My scene")
        UserInstruments.delete(inScene.uid, inUse = true); UserInstruments.delete(deleted.uid, inUse = true)
        vm.live.ensureSetlist(hebrew = false); vm.live.setNotes(0, "the bride enters")
        val setlist = vm.live.data.setlists.single()
        // settings through the setters the screens use
        vm.setTheme("light")
        vm.prefs.hapticStrength = 0.9f; vm.prefs.recordMode = "OVERDUB"; vm.prefs.touchCurve = TouchCurve.HARD
        vm.prefs.setInstrumentView("guitar", "pads"); vm.prefs.favoriteStyles = setOf("style.one", "style.two")
        vm.perform.keySize = KeySize.THREE_OCTAVES; vm.perform.bendRange = 0.5f; vm.perform.listen.auto = true
        vm.arranger.setChordMode(ChordMode.SINGLE_FINGER)
        val layer = RhythmLibrary.byId("maqsum")!!.layers.first().id
        RhythmLayers.set("maqsum", layer, true)
        // what belongs to this phone alone
        vm.prefs.roundTripFrames = 4321; vm.prefs.bufferBursts = 3; vm.prefs.outputProfile = "SPEAKER"; vm.prefs.monitoring = true

        assertEquals("Backup saved (1 projects)", old.backUpAll())
        val names = names()
        assertEquals("the list of songs comes last", ProjectBackup.MANIFEST, names.last())
        assertTrue("$names", names.containsAll(ProjectBackup.PARTS + Setlists.FILE + "instruments/${unused.uid}.nsp" + "instruments/${unused.uid}.json" + "instruments/${inScene.uid}.nsp"))
        assertEquals("an instrument goes in once", listOf("projects/${old.project.id}/instruments/${inSong.uid}.nsp"), names.filter { it.endsWith("${inSong.uid}.nsp") })
        assertTrue("a deleted one that nothing plays stays out", names.none { deleted.uid in it })
        assertFalse("released versions would take the file for one song", "project.json" in names)
        assertEquals("the settings the player chose, and nothing else",
            setOf("theme", "hapticStrength", "rec.mode", "touch.curve", "view.guitar", "styles.fav", "perform.keySize", "perform.bendRange", "listen.auto", "perform.chordMode", "rhythm.layers"),
            ProjectIo.json.parseToJsonElement(text(ProjectBackup.SETTINGS)).jsonObject.keys)

        // a new phone where the Play and Live screens were opened before the import (they hold copies in memory), with
        // an instrument of its own in the first place
        val new = newPhone()
        val n = new.vm
        UserInstruments.save("Of this phone", built)
        n.perform; assertTrue(n.live.data.setlists.isEmpty())
        val songs = new.importFile()
        assertEquals("Imported 1 projects as new projects · Added: Setlists (1), My rhythms (1), My scenes (1), My tunings (1), My instruments (2), Settings", new.message())
        println("  message: " + new.message())

        assertEquals(old.project.name, songs.single().name)
        assertEquals("the song plays its instrument from its place on this phone", UserInstruments.byUid(inSong.uid)!!.engineId,
            songs.single().tracks.first { it.presetId == preset(inSong) }.param(TrackParam.SMP_SET).toInt())
        assertFalse("no second copy in the song's folder", File(n.repo.dir(songs.single().id), "instruments").exists())
        assertEquals(setOf("Of this phone", "In a song", "Not used yet"), UserInstruments.visible().map { it.name }.toSet())
        assertTrue("deleted there, so not in the lists here either", UserInstruments.byUid(inScene.uid)!!.hidden)
        assertNotNull("but the scene plays it", UserInstruments.preset(n.perform.scenes.first { it.id == scene.id }.presetId))
        assertEquals(listOf(tuning), n.tuningPresets())
        assertEquals(rhythm, RhythmLibrary.byId(rhythm.id))
        assertEquals(listOf(setlist), n.live.data.setlists)
        // the screens' next change keeps what came in
        n.live.newSetlist("Tonight"); n.perform.saveScene("Another")
        n.saveMyRhythm(new.project.tracks.first { it.type == TrackType.DRUMS }.let { d -> d.id.also { check(d.clips.isNotEmpty()) } }, new.project.tracks.first { it.type == TrackType.DRUMS }.clips.first().id, "Another beat")
        assertTrue(setlist in Setlists.load(app.filesDir).setlists)
        assertTrue(scene in Scenes.decode(n.prefs.userScenes))
        assertTrue(rhythm in MyRhythms.load(app.filesDir))

        // settings: on the screen at once, and kept
        assertEquals("light", n.ui.value.theme); assertEquals("light", n.prefs.theme)
        assertEquals(0.9f, n.prefs.hapticStrength); assertEquals("OVERDUB", n.prefs.recordMode)
        assertEquals(TouchCurve.HARD, n.prefs.touchCurve); assertEquals(TouchCurve.HARD, TouchCurve.mode)
        assertEquals("pads", n.prefs.instrumentView("guitar")); assertEquals(setOf("style.one", "style.two"), n.prefs.favoriteStyles)
        assertEquals(KeySize.THREE_OCTAVES, n.perform.keySize); assertEquals(0.5f, n.perform.bendRange); assertTrue(n.perform.listen.auto && n.prefs.listenAuto)
        assertEquals(ChordMode.SINGLE_FINGER, n.arranger.ui.value.chordMode); assertEquals("SINGLE_FINGER", n.prefs.chordMode)
        assertEquals(true, RhythmLayers.overrides("maqsum")[layer]); assertTrue(layer in n.prefs.rhythmLayers!!)
        assertEquals("measured on the other phone", listOf(-1, 0, "AUTO", false), listOf(n.prefs.roundTripFrames, n.prefs.bufferBursts, n.prefs.outputProfile, n.prefs.monitoring))

        // the same file once more: the song comes as a copy, nothing else comes twice
        val before = listOf(n.live.data, n.perform.scenes, MyRhythms.load(app.filesDir), n.tuningPresets(), UserInstruments.all.value, n.prefs.stored() - "lastProject")
        assertEquals("${old.project.name} (imported)", new.importFile().single().name)
        assertEquals("Imported 1 projects as new projects", new.message())
        assertEquals(before, listOf(n.live.data, n.perform.scenes, MyRhythms.load(app.filesDir), n.tuningPresets(), UserInstruments.all.value, n.prefs.stored() - "lastProject"))
    }

    @Test fun whatIsHereIsNeverReplaced() {
        val h = newPhone()
        val vm = h.vm
        val mine = vm.perform.saveScene("Mine")
        vm.setKey(2, ScaleType.MAQAM_BAYATI); vm.setDegreeOffset(1, -12f)
        val tuning = vm.saveTuningPreset("Bayati")!!
        vm.perform.glide = false; vm.arranger.setChordMode(ChordMode.OFF); vm.prefs.favoriteStyles = setOf("style.one")
        RhythmLayers.set("maqsum", "a", false)
        vm.live.ensureSetlist(hebrew = false)
        val list = vm.live.data.setlists.single()
        val new = list.copy(id = "new", name = "New", songs = list.songs.drop(1))
        val other = tuning.copy(offsets = List(12) { 5f })
        file.outputStream().use { out ->
            // the same ids with other content, as after a change on this phone
            val phone = File(app.cacheDir, "other-phone").apply { deleteRecursively(); mkdirs() }
            Setlists.save(phone, SetlistFile(setlists = listOf(list.copy(name = "changed since"), new)))
            ProjectBackup.exportAll(ProjectRepository(File(phone, "projects")), out, true, extras = ProjectBackup.Extras(mapOf(
                ProjectBackup.SCENES to Scenes.encode(listOf(mine.copy(nameEn = "changed since"), mine.copy(id = "user.new", nameEn = "New"), mine.copy(id = "scene.hasidic", nameEn = "A built-in one's id"))),
                ProjectBackup.TUNINGS to """[${listOf(tuning, other, tuning.copy(name = "New")).joinToString { json(it) }}]""",
                ProjectBackup.SETTINGS to """{"perform.glide":true,"perform.chordMode":"FINGERED","perform.bendRange":1.5,"styles.fav":["style.two"],"rhythm.layers":{"maqsum":{"a":true,"b":true}}}""",
            )))
        }
        repeat(2) { assertTrue(h.importFile().isEmpty()) }   // no songs in it: both imports go well
        assertEquals(listOf(list, new), vm.live.data.setlists)
        assertEquals("the setlist that was open stays open", list.id, vm.live.setlist?.id)
        assertEquals(listOf("Mine", "New"), Scenes.decode(vm.prefs.userScenes).map { it.nameEn })
        assertEquals(listOf(tuning, other.copy(name = "Bayati (imported)"), tuning.copy(name = "New")), vm.tuningPresets())
        assertFalse(vm.perform.glide); assertEquals(ChordMode.OFF, vm.arranger.ui.value.chordMode)
        assertEquals("never set here", 1.5f, vm.perform.bendRange)
        assertEquals(setOf("style.one", "style.two"), vm.prefs.favoriteStyles)
        assertEquals(mapOf("a" to false, "b" to true), RhythmLayers.overrides("maqsum"))
    }

    /** The backup as a safety net: an evening that was changed since comes back beside the one here, once. */
    @Test fun aSetlistChangedSinceComesInBesideTheOneHere() {
        val h = newPhone()
        val live = h.vm.live
        live.ensureSetlist(hebrew = false)
        val saved = live.setlist!!
        h.backUpAll()
        h.importFile()
        assertEquals("the same list again", "Imported 1 projects as new projects", h.message()); assertEquals(listOf(saved), live.data.setlists)
        repeat(saved.songs.size) { live.deleteSong(0) }
        val spoiled = live.setlist!!
        h.importFile()
        assertEquals("Imported 1 projects as new projects · Added: Setlists (1)", h.message())
        val (here, back) = live.data.setlists
        assertEquals("not replaced", spoiled, here); assertEquals("still the open one", spoiled, live.setlist)
        assertEquals(saved.copy(id = back.id, name = "My evening (imported)"), back); assertTrue(back.id != here.id)
        h.importFile()
        assertEquals(listOf(here, back), live.data.setlists); assertEquals(live.data, Setlists.load(app.filesDir))
        // the good one is here, though under the id its import gave it: it doesn't come in again
        live.deleteSetlist(here.id)
        h.importFile()
        assertEquals("Imported 1 projects as new projects", h.message()); assertEquals(listOf(back), live.data.setlists)
        // every phone's first list has the same name; an empty list has nothing to bring back
        val other = newPhone()
        other.vm.live.ensureSetlist(hebrew = false)
        val own = other.vm.live.setlist!!
        repeat(2) { other.importFile() }
        assertEquals(listOf(own, saved.copy(name = "My evening (imported)")), other.vm.live.data.setlists)
        assertEquals(emptyList<Any>(), Setlists.toAdd(listOf(own), listOf(own.copy(songs = emptyList())), " (imported)"))
    }

    @Test fun aPartThatCannotBeReadDoesNotStopTheOthers() {
        val h = newPhone()
        val drums = h.project.tracks.first { it.type == TrackType.DRUMS }
        val beat = MyRhythms.fromClip(h.project, drums, drums.clips.first(), "Good")
        val scene = Scene("user.good", "Good", "Good", "piano.grand")
        fileWith(
            ProjectBackup.RHYTHMS to """[{"id":"my.half"},${json(beat)},${json(beat.copy(id = "my.zero", num = 0))}]""",
            ProjectBackup.SCENES to """[{"id":"user.half"},${Scenes.encode(listOf(scene)).trim('[', ']')}]""",
            ProjectBackup.TUNINGS to """[{"name":"No school","maqam":"bayati","school":"MARTIAN","offsets":[0,0,0,0,0,0,0,0,0,0,0,0]},{"name":"Short","maqam":"bayati","school":"EGYPTIAN","offsets":[1,2]}]""",
            ProjectBackup.SETTINGS to """{"theme":5,"touch.curve":"1","hapticStrength":9,"perform.keySize":"GIANT","haptics":"false","perform.glide":1,"roundTrip":77,"monitoring":true,"ui.lastScreen":"LIVE","unknown":true,"rec.punch":true,"view.guitar":"cinema","rhythm.layers":{"maqsum":{"a":"yes"}},"styles.fav":[3,"style.two"]}""",
        )
        val before = h.vm.prefs.stored()
        h.importFile()
        assertEquals("Added: My rhythms (1), My scenes (1), Settings · Items that could not be added: 5", h.message())
        assertEquals(listOf("Good"), MyRhythms.load(app.filesDir).map { it.en })
        assertEquals(listOf(scene), Scenes.decode(h.vm.prefs.userScenes))
        assertTrue(h.vm.tuningPresets().isEmpty())
        assertEquals("only settings that exist, with a value they can have", mapOf("rec.punch" to true, "styles.fav" to setOf("style.two")),
            h.vm.prefs.stored().filter { (k, v) -> before[k] != v } - "scenes.user")
        // not even JSON
        fileWith(ProjectBackup.RHYTHMS to "{ broken", ProjectBackup.SETTINGS to "[]", ProjectBackup.SCENES to Scenes.encode(listOf(scene.copy(id = "user.two"))))
        h.importFile()
        assertEquals("Added: My scenes (1) · Items that could not be added: 2", h.message())
        assertEquals(1, MyRhythms.load(app.filesDir).size)
        // a list here that can't be read: the backup says so instead of leaving it out without a word
        File(app.filesDir, "my_rhythms.json").writeText("{ broken")
        assertEquals("Backup saved (1 projects) · Items that could not be read and are not in it: 1", h.backUpAll())
        assertFalse(ProjectBackup.RHYTHMS in names())
        Setlists.file(app.filesDir).writeText("{ broken")
        assertEquals("Backup saved (1 projects) · Items that could not be read and are not in it: 2", h.backUpAll())
        assertFalse(Setlists.FILE in names())
    }

    @Test fun aSongThatCannotBeReadIsReported() {
        val h = newPhone()
        val broken = File(h.vm.repo.rootDir(), "broken").apply { mkdirs() }
        File(broken, "project.json").writeText("{ broken")
        assertEquals("Backup saved (1 projects) · Items that could not be read and are not in it: 1", h.backUpAll())
        assertTrue(names().none { it.startsWith("projects/broken/") })
        assertEquals(1, h.importFile().size)
    }

    @Test fun aRecordingThatCannotBeOpenedIsReported() {
        val h = newPhone()
        val p = h.project
        h.vm.repo.save(p.copy(id = "sung", name = "Sung", samples = listOf(SampleRef(0, "audio/a.wav", 1), SampleRef(1, "audio/b.wav", 1))))
        for (n in listOf("a", "b")) File(h.vm.repo.dir("sung"), "audio/$n.wav").apply { parentFile!!.mkdirs(); writeText(n) }
        val shut = File(h.vm.repo.dir("sung"), "audio/b.wav").apply { setReadable(false) }
        assumeFalse("root opens everything", shut.canRead())
        assertEquals("Backup saved (2 projects) · Items that could not be read and are not in it: 1", h.backUpAll())
        assertTrue("projects/sung/audio/a.wav" in names()); assertFalse("projects/sung/audio/b.wav" in names())
        // the file of that song alone is not made without it
        h.finish(h.vm.backup({ file.outputStream() }, "sung"))
        assertTrue(h.message(), h.message().startsWith("Backup failed"))
    }

    @Test fun aBackupWithoutSongsIsStillABackup() {
        val h = newPhone()
        val repo = ProjectRepository(File(app.cacheDir, "phone2/projects").apply { deleteRecursively() })
        fun written(extras: ProjectBackup.Extras) = ByteArrayOutputStream().also { ProjectBackup.exportAll(repo, it, true, extras = extras) }.toByteArray().inputStream()
        assertEquals("[1]", ProjectBackup.import(repo, written(ProjectBackup.Extras(mapOf(ProjectBackup.SCENES to "[1]")))).parts[ProjectBackup.SCENES])
        val u = UserInstruments.save("Loose", built)
        val withInstrument = written(ProjectBackup.Extras(instruments = listOf(preset(u))))
        UserInstruments.delete(u.uid, inUse = false)
        assertEquals(setOf(u.uid), ProjectBackup.import(repo, withInstrument).instruments.installed)
        val empty = assertThrows(IOException::class.java) { ProjectBackup.import(repo, written(ProjectBackup.Extras())) }
        assertEquals("no project in this file", empty.message)
        assertTrue("nothing left behind", repo.rootDir().listFiles().orEmpty().isEmpty())
        assertNotNull(h.vm.project.value)
    }

    /** There is room for 64 built instruments. What doesn't fit is said, and a song's own copy is not thrown away. */
    @Test fun instrumentsThatDoNotFitAreReported() {
        val old = newPhone()
        val inSong = UserInstruments.save("In a song", built); val unused = UserInstruments.save("Not used yet", built)
        old.vm.addTrack(UserInstruments.preset(preset(inSong))!!); old.idle()
        old.backUpAll()
        val h = newPhone()
        val d = UserInstruments.dir()!!
        for (i in 0 until 63) {
            File(d, "own$i.nsp").writeBytes(ByteArray(4))
            File(d, "own$i.json").writeText(ProjectIo.json.encodeToString(UserInstrument.serializer(), unused.copy(uid = "own$i", engineId = UserInstruments.FIRST_ID + i, name = "Own $i")))
        }
        UserInstruments.init(app.filesDir)
        assertEquals(63, UserInstruments.visible().size)
        val song = h.importFile().single()
        assertEquals("Imported 1 projects as new projects · Added: My instruments (1) · Instruments that did not fit (there is room for 64): 1", h.message())
        assertNotNull("the one the song plays comes first", UserInstruments.byUid(inSong.uid)); assertNull(UserInstruments.byUid(unused.uid))
        assertEquals(64, UserInstruments.visible().size)
        assertEquals(UserInstruments.byUid(inSong.uid)!!.engineId, song.tracks.first { it.presetId == preset(inSong) }.param(TrackParam.SMP_SET).toInt())
        // none fits: the song keeps the files it came with
        UserInstruments.delete(inSong.uid, inUse = false)
        File(d, "own63.nsp").writeBytes(ByteArray(4))
        File(d, "own63.json").writeText(ProjectIo.json.encodeToString(UserInstrument.serializer(), unused.copy(uid = "own63", engineId = UserInstruments.LAST_ID, name = "Own 63")))
        UserInstruments.init(app.filesDir)
        val copy = h.importFile().single()
        assertEquals("Imported 1 projects as new projects · Instruments that did not fit (there is room for 64): 2", h.message())
        assertTrue(File(h.vm.repo.dir(copy.id), "instruments/${inSong.uid}.nsp").isFile)
        // nothing but its own folder holds it now: the next backup and its project file take it from there
        h.backUpAll()
        assertTrue(names().toString(), names().containsAll(listOf("nsp", "json").map { "projects/${copy.id}/instruments/${inSong.uid}.$it" }))
        file.outputStream().use { ProjectIo.writePackage(h.vm.repo.load(copy.id), h.vm.repo.dir(copy.id), it) }
        assertTrue(names().toString(), names().containsAll(listOf("nsp", "json").map { "instruments/${inSong.uid}.$it" }))
    }

    /** On a full phone the message says what could not be written, and what is here stays as it is. */
    @Test fun whatCannotBeWrittenIsReported() {
        val old = newPhone()
        val u = UserInstruments.save("Mine", built)
        val recording = UserInstruments.packFile(u.uid)!!.readBytes()
        old.vm.live.ensureSetlist(hebrew = false)
        old.backUpAll()
        val h = newPhone()
        assertTrue(h.vm.live.data.setlists.isEmpty())
        // the instrument's recording is here, but its description is damaged: it is in no list
        val pack = UserInstruments.packFile(u.uid)!!.apply { writeBytes(recording) }
        UserInstruments.metaFile(u.uid)!!.writeText("")
        UserInstruments.init(app.filesDir)
        // a folder in the place of the file that is written first: writing fails, as it does on a full phone
        val full = listOf(File(pack.parentFile, "${u.uid}.json.tmp"), File(app.filesDir, "${Setlists.FILE}.tmp")).onEach { File(it, "x").mkdirs() }
        h.importFile()
        assertEquals("Imported 1 projects as new projects · Items that could not be added: 2", h.message())
        assertArrayEquals("the recording that was here", recording, pack.readBytes())
        assertTrue("not shown as if they were kept", h.vm.live.data.setlists.isEmpty())
        full.forEach { it.deleteRecursively() }
        h.importFile()
        assertEquals("Imported 1 projects as new projects · Added: Setlists (1), My instruments (1)", h.message())
        assertEquals(h.vm.live.data, Setlists.load(app.filesDir))
    }

    @Test fun anInstrumentDeletedHereComesBackAndIsNamed() {
        val h = newPhone()
        val u = UserInstruments.save("Mine", built)
        h.backUpAll()
        UserInstruments.delete(u.uid, inUse = true)
        assertTrue(UserInstruments.visible().isEmpty())
        h.importFile()
        assertEquals("Imported 1 projects as new projects · Added: My instruments (1)", h.message())
        assertEquals(listOf(u), UserInstruments.visible())
        // two songs that carry the same instruments: what went in with either of them is not missing
        val both = UserInstruments.Adopted(noRoom = setOf("a"), failed = setOf("b")) + UserInstruments.Adopted(installed = setOf("a", "b"), failed = setOf("c"))
        assertEquals(listOf(setOf("a", "b"), emptySet(), setOf("c")), listOf(both.installed, both.noRoom, both.failed))
    }

    /** The project file of the Export screen (.nigun) carries the built instruments its song plays. */
    @Test fun aNigunFileCarriesItsInstruments() {
        val old = newPhone()
        val u = UserInstruments.save("Mine", built); UserInstruments.save("Not in this song", built)
        old.vm.addTrack(UserInstruments.preset(preset(u))!!); old.idle()
        val song = old.project
        file.outputStream().use { ProjectIo.writePackage(song, old.vm.dir, it) }
        assertEquals(listOf("project.json", "instruments/${u.uid}.nsp", "instruments/${u.uid}.json"), names())
        // versions from before built instruments read it with this and pass the folder over
        assertEquals(song, ProjectIo.readPackage(file.inputStream(), File(app.cacheDir, "old-reader").apply { deleteRecursively(); mkdirs() }))
        val h = newPhone()
        UserInstruments.save("Of this phone", built)
        val got = h.importFile().single()
        assertEquals("Imported 1 projects as new projects · Added: My instruments (1)", h.message())
        assertEquals(UserInstruments.byUid(u.uid)!!.engineId, got.tracks.first { it.presetId == preset(u) }.param(TrackParam.SMP_SET).toInt())
        // v0.1.45 and older wrote it without the instruments: the import says that one is missing, where it is
        file.writeText(ProjectIo.toJson(song))
        h.importFile()
        assertEquals("Imported 1 projects as new projects", h.message())
        val third = newPhone()
        third.importFile()
        assertEquals("Imported 1 projects as new projects · Instruments missing from the file: 1", third.message())
    }

    /** The song that is open plays an instrument the import has just brought, and undo doesn't take it away again. */
    @Test fun theOpenSongFindsAnInstrumentThatHasJustCome() {
        val old = newPhone()
        val u = UserInstruments.save("Mine", built)
        file.outputStream().use { ProjectBackup.exportAll(ProjectRepository(File(app.cacheDir, "no-songs")), it, true, extras = ProjectBackup.Extras(instruments = listOf(preset(u)))) }
        val track = UserInstruments.preset(preset(u))!!
        assertEquals(UserInstruments.FIRST_ID, u.engineId)
        val h = newPhone()
        h.vm.addTrack(track); h.vm.edit { it.copy(name = "Edited") }; h.idle()
        UserInstruments.save("Of this phone", built)   // now has the place the song knows
        h.importFile()
        val id = UserInstruments.byUid(u.uid)!!.engineId
        assertTrue(id != u.engineId)
        fun place() = h.project.tracks.first { it.presetId == preset(u) }.param(TrackParam.SMP_SET).toInt()
        assertEquals(id, place())
        h.vm.undo(); assertTrue(h.project.name != "Edited"); assertEquals(id, place())
        h.vm.redo(); assertEquals(id, place())
        assertNotNull(old.vm.project.value)
    }

    @Test fun theChordModeTheAppStartedWithIsNotASetting() {
        val h = newPhone()
        assertNotNull("chosen by the app at its first start", h.vm.prefs.chordMode)
        assertNull("nothing chosen by the player: no settings in the backup", SettingsFile.write(h.vm.prefs))
        assertTrue(h.vm.backupExtras().files.isEmpty())
        h.vm.arranger.setChordMode(ChordMode.FINGERED)
        assertEquals("""{"perform.chordMode":"FINGERED"}""", SettingsFile.write(h.vm.prefs))
    }

    /** Ornament switches are kept from the first one on: the app can start on the Rhythms screen, long before Play is opened. */
    @Test fun ornamentSwitchesAreKeptBeforePlayIsOpened() {
        val h = newPhone()
        val layer = RhythmLibrary.byId("maqsum")!!.layers.first().id
        RhythmLayers.set("maqsum", layer, true)
        h.backUpAll()
        assertEquals("""{"rhythm.layers":{"maqsum":{"$layer":true}}}""", text(ProjectBackup.SETTINGS))
        h.vm.perform
        assertEquals("opening Play doesn't bring back older ones", mapOf(layer to true), RhythmLayers.overrides("maqsum"))
        // a restart: a new view model reads them before any screen shows them
        RhythmLayers.clear()
        restarted += StudioViewModel(app)
        assertEquals(mapOf(layer to true), RhythmLayers.overrides("maqsum"))
    }

    /** An import can end while the player does something that holds a setting for the moment. */
    @Test fun importedSettingsWaitForWhatIsGoingOn() {
        val h = newPhone()
        val vm = h.vm
        fileWith(ProjectBackup.SETTINGS to """{"perform.chordMode":"FINGERED","rec.punch":true,"perform.bendRange":1.5}""")
        vm.perform.useSong()
        vm.navigate(Screen.RECORD)
        h.importFile()
        assertEquals("the whole keyboard is melody in song mode", ChordMode.OFF, vm.arranger.ui.value.chordMode)
        assertFalse("the Record screen shows its own copy", vm.prefs.punch)
        assertEquals(1.5f, vm.perform.bendRange)
        vm.perform.selectStyle(StyleLibrary.all.first().id)
        assertEquals(ChordMode.FINGERED, vm.arranger.ui.value.chordMode); assertEquals("FINGERED", vm.prefs.chordMode)
        vm.navigate(Screen.PROJECTS)
        h.importFile()
        assertTrue(vm.prefs.punch)
        // a band that plays keeps its mode too (a free taqsim needs the whole keyboard); one that has stopped doesn't
        for (playing in listOf(true, false)) {
            val n = newPhone()
            n.vm.perform.startTaqsim()
            if (!playing) n.vm.arranger.stop(false)
            n.render(0.1); (n.vm.arranger as ArrangerControllerImpl).refreshState()
            assertEquals(playing, n.vm.arranger.ui.value.running != 0)
            n.importFile()
            assertEquals(if (playing) ChordMode.OFF else ChordMode.FINGERED, n.vm.arranger.ui.value.chordMode)
            assertEquals("FINGERED", n.vm.prefs.chordMode)
            n.vm.perform.applyScene(Scene("user.any", "Any", "Any", "piano.grand"))
            assertEquals("a scene that names none", ChordMode.FINGERED, n.vm.arranger.ui.value.chordMode)
        }
    }

    private fun json(t: studio.nigun.MaqamTuningPreset) = ProjectIo.json.encodeToString(studio.nigun.MaqamTuningPreset.serializer(), t)
    private fun json(s: MyRhythms.Stored) = ProjectIo.json.encodeToString(MyRhythms.Stored.serializer(), s)

    companion object {
        /** built once from a real recording (a kanun take) */
        private val built: InstrumentBuilder.Result by lazy {
            val dir = java.nio.file.Files.createTempDirectory("takes").toFile()
            val s = SamplerSession(dir).also { it.mode = InstrumentBuilder.Mode.MANY_NOTES }
            val f = s.newTakeFile(); MyInstrumentTest.res("kanun-free-take.wav").copyTo(f, overwrite = true); s.addTake(f, "file")
            s.build().also { dir.deleteRecursively() }
        }
    }
}
