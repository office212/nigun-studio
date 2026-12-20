package studio.nigun.ui.screens

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onLast
import com.github.takahirom.roborazzi.captureRoboImage
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import java.io.File
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import studio.nigun.R
import studio.nigun.Screen
import studio.nigun.data.ProjectHistory
import studio.nigun.data.ProjectIo
import studio.nigun.ui.StudioApp
import studio.nigun.ui.StudioHarness
import studio.nigun.ui.theme.LiveUi
import studio.nigun.ui.theme.NigunTheme

/** Autosave, crash recovery and the version history through the app itself (ViewModel and Projects screen). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w412dp-h915dp-xxhdpi")
class ProjectSafetyUiTest {
    @get:Rule val rule = createComposeRule()
    @Before fun off() { LiveUi.enabled = false }
    @After fun on() { LiveUi.enabled = true }

    private fun waitFor(h: StudioHarness, ms: Long = 5000, cond: () -> Boolean): Long {
        val t0 = System.nanoTime()
        while (!cond()) {
            check((System.nanoTime() - t0) / 1_000_000 < ms) { "timed out" }
            h.idle(); Thread.sleep(5)
        }
        return (System.nanoTime() - t0) / 1_000_000
    }

    @Test fun everyEditIsOnDiskWithinTwoSecondsAndADamagedFileOpensFromTheLastGoodSave() {
        val h = StudioHarness()
        val vm = h.vm
        val p = vm.project.value!!
        val file = File(vm.repo.dir(p.id), "project.json")
        vm.edit { it.copy(tempo = 111f) }
        val ms = waitFor(h) { runCatching { ProjectIo.fromJson(file.readText()).tempo == 111f }.getOrDefault(false) }
        println("autosave: edit on disk after $ms ms")
        assertTrue("on disk within 2 s (was $ms ms)", ms < 2000)
        // a drag (gesture) is saved when it ends
        vm.beginGesture(); vm.edit { it.copy(tempo = 112f) }; vm.endGesture()
        val ms2 = waitFor(h) { runCatching { ProjectIo.fromJson(file.readText()).tempo == 112f }.getOrDefault(false) }
        assertTrue(ms2 < 2000)

        // the app dies and project.json is found torn at the next start: the last good save opens, the user is told
        vm.edit { it.copy(tempo = 113f) }
        waitFor(h) { runCatching { ProjectIo.fromJson(file.readText()).tempo == 113f }.getOrDefault(false) }
        vm.newProject()   // work on another song, then the file of the first is found torn
        h.idle()
        assertNotEquals(p.id, vm.project.value!!.id)
        file.writeText(file.readText().substring(0, 500))
        vm.openProject(p.id)
        h.idle()
        assertEquals(R.string.msg_project_recovered, vm.ui.value.message)
        val back = vm.project.value!!
        assertEquals(p.id, back.id)
        assertEquals(p.tracks.size, back.tracks.size)
        assertEquals(113f, back.tempo)   // the last good save
    }

    @Test fun theHistoryDialogRestoresAVersionAndKeepsTheReplacedOne() {
        val h = StudioHarness()
        val vm = h.vm
        val p = vm.project.value!!
        rule.setContent { NigunTheme(true) { StudioApp(vm) } }
        vm.keepVersion()
        waitFor(h) { vm.repo.history.list(p.id).isNotEmpty() }
        vm.edit { it.copy(name = "Changed name", tracks = it.tracks.drop(1)) }
        vm.navigate(Screen.PROJECTS)
        rule.waitForIdle()
        // open the history of the current project
        val ctx = androidx.test.core.app.ApplicationProvider.getApplicationContext<android.app.Application>()
        rule.waitUntil(10_000) { h.idle(); rule.onAllNodesWithText("Changed name").fetchSemanticsNodes().isNotEmpty() }
        rule.onAllNodes(androidx.compose.ui.test.hasContentDescription(ctx.getString(R.string.versions))).onFirst()
            .performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        rule.waitForIdle(); waitFor(h) { vm.versions.value.isNotEmpty() }; rule.waitForIdle()
        rule.onNodeWithText(ctx.getString(R.string.versions_title, "Changed name")).assertExists()
        rule.onAllNodesWithText(ctx.getString(R.string.version_restore)).onFirst().assertExists()
        rule.onAllNodes(androidx.compose.ui.test.isRoot()).onLast().captureRoboImage("build/outputs/roborazzi/project-history-dialog.png",
            roborazziOptions = com.github.takahirom.roborazzi.RoborazziOptions(taskType = com.github.takahirom.roborazzi.RoborazziTaskType.Record))
        // restore the version kept before the edit (the newest kept is the state before the track went)
        val target = vm.versions.value.first { it.tracks == p.tracks.size }
        val idx = vm.versions.value.indexOf(target)
        rule.onAllNodesWithText(ctx.getString(R.string.version_restore))[idx].performClick()
        rule.waitForIdle()
        // the confirm dialog's button
        val buttons = rule.onAllNodesWithText(ctx.getString(R.string.version_restore))
        buttons[buttons.fetchSemanticsNodes().size - 1].performClick()
        waitFor(h) { vm.project.value?.tracks?.size == p.tracks.size }
        rule.waitForIdle()
        assertEquals(p.tracks.size, vm.project.value!!.tracks.size)
        assertEquals(p.id, vm.project.value!!.id)
        // the replaced state ("Changed name", one track less) is in the history
        val hist = vm.repo.history.list(p.id)
        assertTrue(hist.any { it.reason == ProjectHistory.Reason.BEFORE_RESTORE && it.name == "Changed name" && it.tracks == p.tracks.size - 1 })
        assertEquals(p.tracks.size, ProjectIo.fromJson(File(vm.repo.dir(p.id), "project.json").readText()).tracks.size)
    }

    /** A WAV as the native WavWriter leaves it when the process dies: header still says 0 frames, data cut mid-frame. */
    private fun tornWav(f: File, frames: Int, extraBytes: Int) {
        val b = java.nio.ByteBuffer.allocate(44 + frames * 2 + extraBytes).order(java.nio.ByteOrder.LITTLE_ENDIAN)
        b.put("RIFF".toByteArray()).putInt(36).put("WAVE".toByteArray()).put("fmt ".toByteArray()).putInt(16)
            .putShort(1).putShort(1).putInt(48000).putInt(48000 * 2).putShort(2).putShort(16)
            .put("data".toByteArray()).putInt(0)
        repeat(frames) { b.putShort((Math.sin(it * 0.05) * 8000).toInt().toShort()) }
        repeat(extraBytes) { b.put(1) }
        f.parentFile!!.mkdirs(); f.writeBytes(b.array())
    }

    @Test fun aTakeCutByACrashIsRepairedPlacedAndSavedBeforeItsMarkerGoes() {
        val h = StudioHarness()
        val vm = h.vm
        val vocal = studio.nigun.model.Track(studio.nigun.model.newId(), "Vocal", studio.nigun.model.TrackType.AUDIO, 9)
        vm.edit { it.copy(tracks = it.tracks + vocal) }
        vm.saveNow()
        val p = vm.project.value!!
        // the app dies two seconds into a take: marker written, WAV header never updated, last frame half written
        val rel = "audio/rec-crash.wav"
        vm.repo.writeMarker(p.id, studio.nigun.data.RecordingMarker(rel, vocal.id, 1920, p.nextSampleId, 512))
        tornWav(File(vm.repo.dir(p.id), rel), 48000 * 2, 1)
        // next start (another project was open; this one is opened again)
        vm.newProject(); h.idle()
        vm.openProject(p.id); h.idle()
        assertEquals(R.string.msg_recording_recovered, vm.ui.value.message)
        val clip = vm.project.value!!.track(vocal.id)!!.clips.single()
        assertEquals(1920L, clip.start)
        assertEquals(96000L, vm.project.value!!.samples.single { it.file == rel }.frames)
        // the native repair fixed the WAV header (data size = 96000 frames x 2 bytes)
        val hdr = java.nio.ByteBuffer.wrap(File(vm.repo.dir(p.id), rel).readBytes(), 40, 4).order(java.nio.ByteOrder.LITTLE_ENDIAN).int
        assertEquals(96000 * 2, hdr)
        // saved before the marker went: a second crash right now loses nothing
        assertNull(vm.repo.readMarker(p.id))
        val onDisk = studio.nigun.data.ProjectRepository(vm.repo.dir(p.id).parentFile!!).load(p.id)
        assertEquals(1, onDisk.track(vocal.id)!!.clips.size)
        assertTrue(onDisk.samples.any { it.file == rel })
    }
}
