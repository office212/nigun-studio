package studio.nigun.sound

import android.content.Context
import android.media.AudioDeviceInfo
import android.media.AudioManager
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.AudioDeviceInfoBuilder
import studio.nigun.audio.MasterParam
import studio.nigun.audio.NativeEngine
import studio.nigun.audio.OutputProfile
import studio.nigun.ui.StudioHarness
import studio.nigun.ui.StudioHarness.Companion.db
import studio.nigun.ui.StudioHarness.Companion.rms
import studio.nigun.ui.StudioHarness.Companion.tone

/**
 * The output profile follows the device: the phone's speaker gets the speaker profile (deep bass
 * kept out, louder), headphones/USB/Bluetooth the untouched mix, and the user's override wins. Device
 * changes arrive through the real AudioDeviceCallback (Robolectric's AudioManager), the engine's
 * master parameter follows, and the rendered demo song shows the difference.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class OutputProfileTest {
    @After fun restoreLiveUi() { studio.nigun.ui.theme.LiveUi.enabled = true }

    @Test fun decisionTable() {
        val spk = AudioDeviceInfo.TYPE_BUILTIN_SPEAKER
        val earpiece = AudioDeviceInfo.TYPE_BUILTIN_EARPIECE
        fun auto(vararg t: Int) = OutputProfile.resolve(OutputProfile.AUTO, t.toList())
        assertEquals(OutputProfile.SPEAKER, auto(earpiece, spk))
        assertEquals(OutputProfile.HEADPHONES, auto(spk, AudioDeviceInfo.TYPE_WIRED_HEADPHONES))
        assertEquals(OutputProfile.HEADPHONES, auto(spk, AudioDeviceInfo.TYPE_USB_HEADSET))
        assertEquals(OutputProfile.HEADPHONES, auto(spk, AudioDeviceInfo.TYPE_BLUETOOTH_A2DP))
        assertEquals(OutputProfile.HEADPHONES, auto(spk, AudioDeviceInfo.TYPE_BLE_HEADSET))
        assertEquals(OutputProfile.HEADPHONES, auto(spk, AudioDeviceInfo.TYPE_HDMI))
        assertEquals(OutputProfile.HEADPHONES, auto(spk, AudioDeviceInfo.TYPE_USB_DEVICE))
        // nothing known about the outputs: leave the mix untouched
        assertEquals(OutputProfile.HEADPHONES, auto())
        // the user's choice wins
        assertEquals(OutputProfile.HEADPHONES, OutputProfile.resolve(OutputProfile.HEADPHONES, listOf(spk)))
        assertEquals(OutputProfile.SPEAKER, OutputProfile.resolve(OutputProfile.SPEAKER, listOf(spk, AudioDeviceInfo.TYPE_WIRED_HEADSET)))
        assertEquals(1f, OutputProfile.engineValue(OutputProfile.SPEAKER))
        assertEquals(0f, OutputProfile.engineValue(OutputProfile.HEADPHONES))
    }

    @Test fun followsTheDeviceAndShapesTheSound() {
        val h = StudioHarness()
        studio.nigun.ui.theme.LiveUi.enabled = false
        studio.nigun.instruments.SampleSetIds.all.forEach { NativeEngine.nativeLoadSampleSet(it) }
        val am = shadowOf(h.app.getSystemService(Context.AUDIO_SERVICE) as AudioManager)
        val speaker = AudioDeviceInfoBuilder.newBuilder().setType(AudioDeviceInfo.TYPE_BUILTIN_SPEAKER).build()
        val wired = AudioDeviceInfoBuilder.newBuilder().setType(AudioDeviceInfo.TYPE_WIRED_HEADPHONES).build()
        fun engine() = NativeEngine.nativeGetMasterParam(MasterParam.OUTPUT_PROFILE.id)
        fun bassAndLevel(): Pair<Double, Double> {
            h.vm.stop(); h.idle(); h.render(0.3)
            h.playFromStart()
            val (l, _) = h.render(3.0)
            val bass = (40..120 step 5).sumOf { tone(l, it.toDouble()) }
            return db(bass) to db(rms(l))
        }
        // the phone's speaker alone
        am.addOutputDevice(speaker, true); h.idle()
        assertEquals(OutputProfile.SPEAKER, h.vm.audio.activeProfile.value)
        assertEquals(1f, engine())
        val (spkBass, spkLvl) = bassAndLevel()
        // wired headphones plugged in: the callback switches to the full-range profile
        am.addOutputDevice(wired, true); h.idle()
        assertEquals(OutputProfile.HEADPHONES, h.vm.audio.activeProfile.value)
        assertEquals(0f, engine())
        val (hpBass, hpLvl) = bassAndLevel()
        println(String.format("  speaker profile: bass 40-120 Hz %+.1f dB, level %+.1f dB relative to the headphone profile", spkBass - hpBass, spkLvl - hpLvl))
        assertTrue("the speaker profile keeps the deep bass out (${spkBass - hpBass} dB)", spkBass < hpBass - 15)
        // unplugged: back to the speaker
        am.removeOutputDevice(wired, true); h.idle()
        assertEquals(1f, engine())
        // the user's override wins over the device, and AUTO follows it again
        h.vm.audio.setOutputProfile(OutputProfile.HEADPHONES)
        assertEquals(0f, engine())
        assertEquals(OutputProfile.HEADPHONES, h.vm.audio.outputProfile.value)
        h.vm.audio.setOutputProfile(OutputProfile.AUTO)
        assertEquals(1f, engine())
        // a project sync (any edit) keeps the device's profile: it is not a project setting
        h.vm.setMaster(MasterParam.MASTER_VOLUME_DB, -1f); h.idle(); h.vm.audio.flush()
        assertEquals(1f, engine())
        // leave the process-wide engine as the next test expects it
        am.removeOutputDevice(speaker, true); h.idle()
        assertEquals(0f, engine())
        h.vm.setMaster(MasterParam.MASTER_VOLUME_DB, 0f); h.idle()
    }
}
