package studio.nigun.arranger

import kotlin.math.abs
import kotlin.math.log10
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import studio.nigun.audio.MasterParam
import studio.nigun.audio.NativeEngine
import studio.nigun.audio.TrackParam
import studio.nigun.instruments.Presets
import studio.nigun.ui.StudioHarness

/**
 * The Play screen's melody fader (-30..+6 dB) is audible over its whole range. The instrument plays
 * [BandMix.MELODY_FRONT_DB] above its fader; that used to be added onto the fader, whose engine
 * parameter stops at +6 dB, so the fader's top 3 dB did nothing (round 6). Measured: the rendered
 * level of a held note on the live slot at fader positions up to the top.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class MelodyFaderTest {
    private val masters = listOf(MasterParam.MASTERING_ON, MasterParam.LIMITER_ON)
    @After fun restore() {
        studio.nigun.ui.theme.LiveUi.enabled = true
        NativeEngine.nativeLive(NativeEngine.LIVE_ALL_OFF, 0, 0, 0f)
    }

    private fun db(x: FloatArray, a: Int, b: Int): Double {
        var s = 0.0
        for (i in a until b) s += x[i].toDouble() * x[i]
        return 10 * log10(s / (b - a) + 1e-20)
    }

    @Test fun theWholeFaderIsAudible() {
        studio.nigun.ui.theme.LiveUi.enabled = false
        val h = StudioHarness()
        val levels = LinkedHashMap<Float, Double>()
        // a square lead (steady, the same every time; an organ's rotor is not); and the instrument with the highest GAIN of
        // all melodic presets (wind.clarinet.sampled, +11.9: its front needs GAIN's room above +12)
        val loudest = Presets.all.filter { it.kind != studio.nigun.instruments.Kind.DRUMS }.maxBy { it.params[TrackParam.GAIN] ?: 0f }
        for (presetId in listOf("lead.square", loudest.id)) {
            h.vm.arranger.setMelodyPreset(presetId); h.idle()
            // linear measurement: the master compressor and limiter would hide the top of the fader
            val saved = masters.map { NativeEngine.nativeGetMasterParam(it.id) }
            masters.forEach { NativeEngine.nativeSetMasterParam(it.id, 0f) }
            try {
                levels.clear()
                for (fader in listOf(-6f, 0f, 3f, 4.5f, 6f)) {
                    h.vm.arranger.setVolumes(melodyDb = fader); h.idle()
                    h.render(0.05)
                    // the same start every time (an organ's rotor, a voice's random phases): only the fader differs
                    NativeEngine.nativeResetDsp(); h.render(0.02)
                    NativeEngine.nativeLive(NativeEngine.LIVE_NOTE_ON, ArrangerApi.LIVE_SLOT, 60, 0.8f)
                    val (l, _) = h.render(0.6)
                    NativeEngine.nativeLive(NativeEngine.LIVE_NOTE_OFF, ArrangerApi.LIVE_SLOT, 60, 0f)
                    NativeEngine.nativeLive(NativeEngine.LIVE_ALL_OFF, 0, 0, 0f)
                    h.render(1.5)
                    levels[fader] = db(l, 14400, l.size)
                }
            } finally {
                masters.forEachIndexed { i, m -> NativeEngine.nativeSetMasterParam(m.id, saved[i]) }
            }
            val ref = levels[0f]!!
            println("  $presetId (GAIN ${loudest.params[TrackParam.GAIN].takeIf { presetId == loudest.id } ?: "-"}): " +
                levels.entries.joinToString { (f, l) -> String.format("fader %+.1f -> %+.2f dB", f, l - ref) })
            for ((f, l) in levels) {
                // every fader step is heard as itself, the top 3 dB included (before: +3, +4.5 and +6 all
                // played +3 dB: wind.clarinet.sampled measured +2.94 / +3.10 / +3.03)
                assertTrue("$presetId: fader ${"%+.1f".format(f)} plays ${"%+.2f".format(l - ref)} dB from fader 0", abs(l - ref - f) < 0.4)
            }
            assertTrue("$presetId: +6 is louder than +3 (${levels[6f]!! - levels[3f]!!} dB)", levels[6f]!! - levels[3f]!! > 1.2)
        }
    }
}
