package studio.nigun.sound

import java.io.File
import kotlin.math.log10
import kotlin.math.max
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import studio.nigun.arranger.ArrangerControllerImpl
import studio.nigun.arranger.BandMix
import studio.nigun.arranger.BandStyle
import studio.nigun.arranger.StyleLibrary
import studio.nigun.audio.MasterParam
import studio.nigun.audio.NativeEngine
import studio.nigun.audio.ReverbSpace
import studio.nigun.rhythm.RhythmLibrary
import studio.nigun.ui.StudioHarness

/**
 * Every band style plays at the same loudness, so changing style does not jump in level.
 *
 * Each style's Main A plays through the whole app stack (arranger controller -> native band ->
 * instruments -> the reverb send in its default space) over a held C major chord, with the master's
 * compressor and limiter bypassed so the measurement is linear; its loudness is measured (ITU-R
 * BS.1770, gated) over three bars after the first. The style gains in [studio.nigun.arranger.StyleLevels]
 * bring every style to the median of the named styles.
 *
 * Generator: NIGUN_WRITE_STYLE_LEVELS=1 measures all 37 named styles and every rhythm-derived band
 * (272) and rewrites StyleLevels.kt (new gain = old gain + correction). Without it the test checks
 * the named styles and every 9th rhythm band against the +-1.5 LU window.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class StyleLevelTest {
    @After fun restoreLiveUi() { studio.nigun.ui.theme.LiveUi.enabled = true }

    companion object {
        const val WINDOW_LU = 1.5

        /** BS.1770-4 integrated loudness (K-weighting at 48 kHz, 400 ms blocks with 75 % overlap, -70 / -10 LU gates). */
        fun lufs(l: FloatArray, r: FloatArray): Double {
            fun kWeight(x: FloatArray): DoubleArray {
                val out = DoubleArray(x.size)
                var a1 = 0.0; var a2 = 0.0; var b1 = 0.0; var b2 = 0.0
                for (i in x.indices) {   // stage 1: high shelf
                    val v = x[i].toDouble()
                    val y = 1.53512485958697 * v + a1
                    a1 = -2.69169618940638 * v - -1.69065929318241 * y + a2
                    a2 = 1.19839281085285 * v - 0.73248077421585 * y
                    // stage 2: high-pass
                    val z = y + b1
                    b1 = -2.0 * y - -1.99004745483398 * z + b2
                    b2 = y - 0.99007225036621 * z
                    out[i] = z
                }
                return out
            }
            val kl = kWeight(l); val kr = kWeight(r)
            val block = 19200; val hop = 4800
            val ms = ArrayList<Double>()
            var s = 0
            while (s + block <= kl.size) {
                var e = 0.0
                for (i in s until s + block) e += kl[i] * kl[i] + kr[i] * kr[i]
                ms += e / block
                s += hop
            }
            fun loud(m: Double) = -0.691 + 10 * log10(max(m, 1e-20))
            val abs = ms.filter { loud(it) > -70 }
            if (abs.isEmpty()) return -120.0
            val rel = loud(abs.average()) - 10
            val gated = abs.filter { loud(it) > rel }
            return loud(gated.average())
        }
    }

    private lateinit var h: StudioHarness
    private val arr get() = h.vm.arranger as ArrangerControllerImpl

    /** Loudness of a style's Main A (LUFS), with the style gains as they are now. */
    private fun measure(style: BandStyle): Double {
        arr.stop(ending = false)
        h.render(0.3)
        // the previous style's reverb tails would ring into this one's measurement: clear them
        NativeEngine.nativeResetDsp()
        h.render(0.3)
        arr.refreshState()          // (the controller's poll runs on wall-clock time: read the engine now)
        arr.selectStyle(style)
        h.vm.setTempo(style.tempo.toFloat())   // every style at its own tempo, whatever the poll saw
        h.idle()
        check(h.project.tempo.toInt() == style.tempo) { "${style.id}: tempo ${h.project.tempo}, style ${style.tempo}" }
        // Main A: the native band is one per process and keeps the variation an earlier test left it on
        arr.variation(0)
        listOf(48, 52, 55).forEach { arr.keyDown(it, 0.8f) }
        arr.start(intro = false)
        h.idle()
        val barSeconds = style.barTicks / 960.0 * 60.0 / style.tempo.coerceIn(30, 300)
        val settle = if (style.rubato) 1.0 else barSeconds
        val len = if (style.rubato) 6.0 else (3 * barSeconds).coerceAtLeast(4.0)
        h.render(settle)
        val (l, r) = h.render(len)
        listOf(48, 52, 55).forEach { arr.keyUp(it) }
        arr.stop(ending = false)
        h.idle()
        return lufs(l, r)
    }

    @Test fun stylesPlayAtTheSameLoudness() {
        h = StudioHarness()
        // these tests play chords with the left hand: a fresh install starts with the chord buttons (ChordMode.OFF)
        h.vm.arranger.setChordMode(studio.nigun.arranger.ChordMode.FINGERED)
        studio.nigun.ui.theme.LiveUi.enabled = false
        studio.nigun.instruments.SampleSetIds.all.forEach { NativeEngine.nativeLoadSampleSet(it) }
        NativeEngine.nativeLoadSpace(ReverbSpace.DEFAULT.id)
        h.vm.setMaster(MasterParam.MASTERING_ON, 0f)
        h.vm.setMaster(MasterParam.LIMITER_ON, 0f)
        h.idle()
        val write = System.getenv("NIGUN_WRITE_STYLE_LEVELS") == "1"
        val named = StyleLibrary.all
        val derived = RhythmLibrary.all.map { StyleLibrary.forRhythm(it) }.filter { d -> named.none { it.id == d.id } }
        val styles = named + if (write) derived else derived.filterIndexed { i, _ -> i % 9 == 0 }
        val measured = LinkedHashMap<String, Double>()
        val t0 = System.currentTimeMillis()
        for (s in styles) measured[s.id] = measure(s)
        val target = named.map { measured[it.id]!! }.sorted().let { it[it.size / 2] }
        val report = StringBuilder()
        report.append(String.format("  %d styles in %.0f s; target (median of the named styles) %.1f LUFS\n", styles.size, (System.currentTimeMillis() - t0) / 1000.0, target))
        for (s in styles) report.append(String.format("  %-34s %6.1f LUFS  %+5.1f LU  (style gain %+.1f dB)\n", s.id, measured[s.id]!!, measured[s.id]!! - target, BandMix.styleGainDb(s.id)))
        val dev = measured.values.map { it - target }
        report.append(String.format("  spread: %+.1f .. %+.1f LU\n", dev.minOrNull(), dev.maxOrNull()))
        println(report)
        if (write) {
            // (capped at +13 dB: a part's fader stops at +6 dB; round 5's velocity law plays the taqsim
            // bands' soft drone (velocity 0.34-0.5) 4-6 dB softer than v0.1.16, and their parts sit at
            // -6 / -9 dB, so they need up to +13)
            val gains = styles.associate { s -> s.id to Math.round(minOf(13.0, BandMix.styleGainDb(s.id) + (target - measured[s.id]!!)) * 10) / 10.0 }
            val root = generateSequence(File("").absoluteFile) { it.parentFile }.first { File(it, "app/src/main/java").exists() }
            val f = File(root, "app/src/main/java/studio/nigun/arranger/StyleLevels.kt")
            val body = gains.entries.joinToString(",\n") { (k, v) -> "        \"$k\" to ${String.format(java.util.Locale.ROOT, "%.1f", v)}f" }
            f.writeText("""package studio.nigun.arranger

/**
 * Per-style gain (dB) that brings every style's band to the same loudness (Main A, a held chord,
 * BS.1770 through the real engine). Generated by StyleLevelTest: run it with
 * NIGUN_WRITE_STYLE_LEVELS=1 to measure every style again and rewrite this file. Do not edit by hand.
 * Target: ${String.format(java.util.Locale.ROOT, "%.1f", target)} LUFS with the master's compressor and limiter bypassed.
 */
internal object StyleLevels {
    val gainDb: Map<String, Float> = mapOf(
$body,
    )
}
""")
            println("  wrote ${f.path} (${gains.size} styles)")
            return
        }
        for (s in styles) {
            val d = measured[s.id]!! - target
            assertTrue("${s.id} plays at ${"%.1f".format(measured[s.id])} LUFS, ${"%+.1f".format(d)} LU from the other styles", kotlin.math.abs(d) <= WINDOW_LU)
        }
        h.vm.setMaster(MasterParam.MASTERING_ON, 1f)
        h.vm.setMaster(MasterParam.LIMITER_ON, 1f)
    }
}
