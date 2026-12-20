package studio.nigun.sound

import kotlin.math.max
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import studio.nigun.audio.MasterParam
import studio.nigun.audio.NativeEngine
import studio.nigun.audio.TrackParam
import studio.nigun.instruments.Presets
import studio.nigun.model.Clip
import studio.nigun.model.ClipKind
import studio.nigun.model.Project
import studio.nigun.model.SnapshotEncoder
import studio.nigun.model.Track

/**
 * The default master chain on dense material: the seven-part band passage and the app's demo song
 * play through the real engine with the default glue compressor and limiter. The limiter must hold
 * the true peak at its -1 dBTP ceiling, and must not be working all the time (that is what sounds
 * squashed and pumping): mean gain reduction under 1 dB, more than 1 dB of reduction less than 10 %
 * of the time (20 % for the demo song, which is mastered loud on purpose).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class MixHeadroomTest {
    @Test fun denseMixesAreNotConstantlyLimited() {
        NativeEngine.nativeCreate()
        MasterParam.entries.forEach { NativeEngine.nativeSetMasterParam(it.id, it.def) }
        val report = StringBuilder()
        val stats = ArrayList<Triple<String, Double, Pair<Double, Double>>>()
        for (demo in SoundDemoSpec.demos().filter { it.name == "band" || it.name == "demo-song" }) {
            val tracks = demo.parts.mapIndexed { slot, part ->
                val preset = Presets.byId(part.preset)!!
                val params = preset.toParamMap().toMutableMap()
                part.mix.forEach { (k, v) -> params[k.name] = v }
                (preset.params[TrackParam.SMP_SET] ?: 0f).toInt().let { if (it > 0) check(NativeEngine.nativeLoadSampleSet(it)) }
                Track(id = "t$slot", name = part.preset, type = preset.trackType, slot = slot, presetId = preset.id, params = params,
                    clips = listOf(Clip("c$slot", ClipKind.MIDI, 0L, demo.bars * 3840L, notes = part.notes)))
            }
            MasterParam.entries.forEach { NativeEngine.nativeSetMasterParam(it.id, demo.master[it] ?: it.def) }
            NativeEngine.nativeSetMasterParam(MasterParam.TEMPO.id, demo.tempo)
            NativeEngine.nativeSetMasterParam(MasterParam.METRONOME_ON.id, 0f)
            val project = Project(id = "headroom-${demo.name}", name = demo.name, tempo = demo.tempo, tracks = tracks)
            NativeEngine.nativeStopTransport()
            check(NativeEngine.nativeCommitSong(SnapshotEncoder.encode(project)) == null)
            tracks.forEach { NativeEngine.nativeSetTrackParams(it.slot, it.paramArray()) }
            NativeEngine.nativeResetDsp()
            NativeEngine.nativePlay(0.0, 0)
            val seconds = demo.bars * 4 * 60.0 / demo.tempo
            val block = 480
            val blocks = (seconds * 48000 / block).toInt()
            val l = FloatArray(block); val r = FloatArray(block)
            val meters = FloatArray(NativeEngine.METER_SIZE)
            val base = NativeEngine.MAX_TRACKS * NativeEngine.METER_STRIDE
            var sumGr = 0.0; var over1 = 0; var maxGr = 0.0; var tp = -120.0
            NativeEngine.nativeMeters(meters)
            for (b in 0 until blocks) {
                check(NativeEngine.nativeRenderBlock(l, r, null))
                NativeEngine.nativeMeters(meters)
                val gr = meters[base + 6].toDouble()
                sumGr += gr; if (gr > 1.0) over1++; maxGr = max(maxGr, gr)
                tp = meters[base + 5].toDouble()
            }
            val lufs = meters[base + 4].toDouble()
            NativeEngine.nativeStopTransport()
            val mean = sumGr / blocks
            val frac = over1.toDouble() / blocks
            report.append("${demo.name}: ${"%.1f".format(lufs)} LUFS, true peak ${"%.2f".format(tp)} dBTP, limiter GR mean " +
                "${"%.2f".format(mean)} dB, max ${"%.1f".format(maxGr)} dB, >1 dB for ${"%.0f".format(frac * 100)} % of the time\n")
            stats += Triple(demo.name, tp, mean to frac)
        }
        println(report)
        for ((name, tp, mf) in stats) {
            assertTrue("$name: true peak $tp dBTP over the -1 dBTP ceiling", tp <= -0.9)
            assertTrue("$name: mean limiter gain reduction ${mf.first} dB", mf.first < 1.0)
            // the demo song is mastered loud on purpose (it drives the limiter +3 dB, a "Loud" master
            // the Mix screen's limiter test relies on): its peaks may be held down more often
            val maxFrac = if (name == "demo-song") 0.20 else 0.10
            assertTrue("$name: limiting more than 1 dB ${mf.second * 100} % of the time", mf.second < maxFrac)
        }
    }
}
