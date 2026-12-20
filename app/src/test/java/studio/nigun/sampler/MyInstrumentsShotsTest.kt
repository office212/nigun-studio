package studio.nigun.sampler

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import com.github.takahirom.roborazzi.RoborazziOptions
import com.github.takahirom.roborazzi.RoborazziTaskType
import com.github.takahirom.roborazzi.captureRoboImage
import java.io.File
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import studio.nigun.Screen
import studio.nigun.audio.TrackParam
import studio.nigun.audio.sampler.InstrumentBuilder
import studio.nigun.audio.sampler.UserInstruments
import studio.nigun.data.ProjectBackup
import studio.nigun.instruments.Family
import studio.nigun.instruments.InstrumentIds
import studio.nigun.instruments.Presets
import studio.nigun.ui.StudioApp
import studio.nigun.ui.StudioHarness
import studio.nigun.ui.sampler.BuildFlow
import studio.nigun.ui.theme.LiveUi
import studio.nigun.ui.theme.NigunTheme

/**
 * The "Build an instrument" flow in the app (Galaxy S25 Ultra size, 412 x 891 dp at 560 dpi), screenshots
 * in docs/screenshots/sampler: the list, the two ways, the guided plan, a guided prompt, the result of a free
 * take with its notes cut, saved, the instrument in the list, in the Play screen's picker and in the search.
 * Then a backup of a song that uses it, imported on a "new phone" (no instruments): the instrument comes with it.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class MyInstrumentsShotsTest {
    @get:Rule val rule = createComposeRule()
    @After fun restore() { LiveUi.enabled = true; BuildFlow.reset() }
    private val out = File("../docs/screenshots/sampler").apply { mkdirs() }
    private fun shot(name: String) {
        rule.waitForIdle()
        rule.onRoot().captureRoboImage(File(out, "$name.png").path, roborazziOptions = RoborazziOptions(taskType = RoborazziTaskType.Record))
    }

    private fun flow(prefix: String) {
        LiveUi.enabled = false
        val h = StudioHarness()
        File(h.app.filesDir, "instruments").deleteRecursively()
        UserInstruments.init(h.app.filesDir)
        BuildFlow.reset()
        h.vm.navigate(Screen.MY_INSTRUMENTS)
        rule.setContent { NigunTheme(true) { StudioApp(h.vm) } }
        rule.waitForIdle()
        shot("${prefix}1-list-empty")
        rule.onNodeWithTag("mi.build").performClick(); shot("${prefix}2-how")
        // guided: the plan, then the first prompts
        rule.onNodeWithTag("mi.mode.guided").performClick()
        BuildFlow.low = 52; BuildFlow.high = 64; BuildFlow.stepSize = 3; BuildFlow.dynamics = 2
        shot("${prefix}3-plan")
        rule.onNodeWithTag("mi.plan.start").performScrollTo().performClick(); rule.waitForIdle()
        val s = BuildFlow.session!!
        for (name in listOf("guitar-52-soft.wav", "guitar-52-loud.wav", "guitar-55-soft.wav")) {
            val f = s.newTakeFile(); MyInstrumentTest.res(name).copyTo(f, overwrite = true); s.addTake(f, "mic")
        }
        BuildFlow.refresh()
        shot("${prefix}4-guided-prompt")
        // a free take of a real kanun, built
        BuildFlow.reset()
        rule.onNodeWithTag("mi.build").performClick(); rule.waitForIdle()
        rule.onNodeWithTag("mi.mode.free").performClick(); rule.waitForIdle()
        val f = BuildFlow.session!!.newTakeFile(); MyInstrumentTest.res("kanun-free-take.wav").copyTo(f, overwrite = true)
        BuildFlow.session!!.addTake(f, "kanun_moderate_Chromatic.mp3")
        BuildFlow.refresh()
        shot("${prefix}5-free-take")
        BuildFlow.result = BuildFlow.buildNow()
        BuildFlow.name = if (prefix.startsWith("he")) "קאנון שלי" else "My kanun"
        BuildFlow.look = InstrumentIds.QANUN
        BuildFlow.step = BuildFlow.Step.RESULT
        shot("${prefix}6-result")
        rule.onNodeWithTag("mi.save").performScrollTo().performClick()
        val deadline = System.currentTimeMillis() + 10_000
        while (BuildFlow.step != BuildFlow.Step.SAVED && System.currentTimeMillis() < deadline) { rule.waitForIdle(); Thread.sleep(20) }
        assertEquals(BuildFlow.Step.SAVED, BuildFlow.step)
        shot("${prefix}7-saved")
        val u = BuildFlow.saved!!
        BuildFlow.reset(); shot("${prefix}8-list")
        // in the instrument family list and the search
        assertTrue(Presets.family(Family.MINE).any { it.id == UserInstruments.PREFIX + u.uid })
        rule.onNodeWithTag("mi.item.${u.uid}").assertExists()
        // "Play it": the Play screen's keyboard now plays it
        h.vm.perform.setMelodyPreset(UserInstruments.PREFIX + u.uid)
        h.vm.tab(Screen.PERFORM); rule.waitForIdle()
        shot("${prefix}9-play")
        assertEquals(UserInstruments.PREFIX + u.uid, h.vm.perform.melodyPresetId)
    }

    @Test @Config(sdk = [34], qualifiers = "w412dp-h891dp-port-560dpi")
    fun flowEnglish() = flow("")

    @Test @Config(sdk = [34], qualifiers = "iw-w412dp-h891dp-port-560dpi")
    fun flowHebrew() = flow("he-")

    /** A song with a user instrument, backed up, imported where the instrument is not installed: it comes along and plays. */
    @Test @Config(sdk = [34])
    fun backupCarriesTheInstrument() {
        LiveUi.enabled = false
        val h = StudioHarness()
        File(h.app.filesDir, "instruments").deleteRecursively()
        UserInstruments.init(h.app.filesDir)
        val s = studio.nigun.audio.sampler.SamplerSession(File(h.app.cacheDir, "takes")).also { it.mode = InstrumentBuilder.Mode.MANY_NOTES }
        val f = s.newTakeFile(); MyInstrumentTest.res("kanun-free-take.wav").copyTo(f, overwrite = true); s.addTake(f, "file")
        val u = UserInstruments.save("Kanun", s.build())
        h.vm.addTrack(UserInstruments.preset(UserInstruments.PREFIX + u.uid)!!); h.idle()
        h.vm.saveNow(); h.idle()
        val pid = h.project.id
        val zip = File(h.app.cacheDir, "song.zip")
        zip.outputStream().use { ProjectBackup.exportProject(h.vm.repo, pid, it, true) }
        val names = java.util.zip.ZipFile(zip).use { z -> z.entries().toList().map { it.name } }
        assertTrue("the instrument is in the backup: $names", names.contains("instruments/${u.uid}.nsp") && names.contains("instruments/${u.uid}.json"))
        // a new phone: no instruments, and the id this one had is taken by another instrument there
        File(h.app.filesDir, "instruments").deleteRecursively()
        UserInstruments.init(h.app.filesDir)
        val other = UserInstruments.save("Other", s.build())
        assertEquals(u.engineId, other.engineId)
        val imported = zip.inputStream().use { ProjectBackup.import(h.vm.repo, it) }.projects.single()
        val back = UserInstruments.byUid(u.uid)
        assertNotNull("installed from the backup", back)
        val t = imported.tracks.first { it.presetId == UserInstruments.PREFIX + u.uid }
        assertEquals("the track points at the instrument's id on this phone", back!!.engineId, t.param(TrackParam.SMP_SET).toInt())
        assertTrue(back.engineId != other.engineId)
        assertTrue(studio.nigun.audio.NativeEngine.nativeLoadSampleSet(back.engineId))
    }
}
