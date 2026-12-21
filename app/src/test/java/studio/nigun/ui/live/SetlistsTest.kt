package studio.nigun.ui.live

import java.io.ByteArrayOutputStream
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import studio.nigun.StudioViewModel
import studio.nigun.data.ProjectBackup
import studio.nigun.data.ProjectRepository
import studio.nigun.data.Setlists
import studio.nigun.data.SongTransition
import studio.nigun.ui.StudioHarness
import studio.nigun.ui.perform.Scenes

/**
 * The evening's setlists survive: every change is written at once (atomically, with a .bak), a restart
 * (a new view model, as after the app was killed) finds the same setlist, song and memories; a full
 * backup carries them and an import adds them without replacing what is there; a reorder by drag keeps
 * the song that is playing.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class SetlistsTest {
    @org.junit.After fun restore() { studio.nigun.ui.theme.LiveUi.enabled = true }

    @Test fun setlistsSurviveARestartAndTravelWithTheBackup() {
        // no polling loops on the main looper (a band left running would keep later Compose tests from going idle)
        studio.nigun.ui.theme.LiveUi.enabled = false
        val app = androidx.test.core.app.ApplicationProvider.getApplicationContext<android.app.Application>()
        listOf("setlists.json", "setlists.json.bak").forEach { File(app.filesDir, it).delete() }
        val h = StudioHarness()
        val live = h.vm.live
        live.ensureSetlist(hebrew = true)
        assertEquals("a first evening from the three wedding scenes", 3, live.songs.size)
        assertEquals("חתונה חסידית", live.songs[0].name)
        // a song from what is set now, a memory stored, a transition chosen, a reorder
        h.vm.perform.applyScene(Scenes.builtIn.first { it.id == "scene.takht" }); h.idle()
        h.vm.perform.stop(ending = false); h.render(0.05)
        live.addSongFromCurrent("Takht")
        live.goTo(1)
        live.store(3, "Ney solo")
        live.setTransition(2, SongTransition.ENDING_INTRO)
        live.setNotes(0, "D, 144, the bride enters")
        live.moveSong(3, 0)
        assertEquals("Takht", live.songs[0].name)
        assertEquals("the song playing stays the one playing", "מזרחי ראסט", live.song?.name)
        val before = Setlists.encode(live.data)

        // a restart: a new view model reads the file
        val again = StudioViewModel(app)
        assertEquals(before, Setlists.encode(again.live.data))
        assertEquals(2, again.live.songIndex)
        assertEquals("Ney solo", again.live.song?.memories?.get(3)?.name)
        assertEquals("maqam and style of the takht memory", "MAQAM_BAYATI", again.live.songs[0].opening?.scale)
        println("  setlist after a restart: ${again.live.songs.map { it.name }}, song ${again.live.songIndex + 1}, file ${Setlists.file(app.filesDir).length()} bytes")

        // a damaged main file: the .bak is read
        Setlists.save(app.filesDir, live.data)
        Setlists.file(app.filesDir).writeText("{ broken")
        assertEquals(4, Setlists.load(app.filesDir).setlists.first().songs.size)
        Setlists.save(app.filesDir, live.data)

        // a full backup carries the setlists; importing on a phone that has none adds them
        val zip = ByteArrayOutputStream()
        ProjectBackup.exportAll(h.vm.repo, zip, withVersions = false)
        val other = File(app.filesDir.parentFile, "other-phone").apply { deleteRecursively(); mkdirs() }
        val repo2 = ProjectRepository(File(other, "projects"))
        ProjectBackup.import(repo2, zip.toByteArray().inputStream())
        val got = Setlists.load(other)
        assertEquals(1, got.setlists.size)
        assertEquals(live.data.setlists.first().songs.map { it.name }, got.setlists.first().songs.map { it.name })
        // importing the same backup again adds nothing twice
        ProjectBackup.import(repo2, zip.toByteArray().inputStream())
        assertEquals(1, Setlists.load(other).setlists.size)
        assertNotNull(got.setlists.first().songs.first().opening)
        assertTrue(Setlists.file(other).isFile)
        other.deleteRecursively()
        studio.nigun.audio.NativeEngine.nativeArrCommand(studio.nigun.arranger.ArrangerApi.CMD_STOP, 0, 0); h.render(0.05)
        settlePacks(h, h.vm, again)
    }
}
