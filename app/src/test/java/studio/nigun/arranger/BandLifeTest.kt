package studio.nigun.arranger

import kotlin.math.abs
import kotlin.math.sqrt
import org.junit.Assert.assertTrue
import org.junit.Test
import studio.nigun.audio.NativeEngine
import studio.nigun.model.ScaleType

/** The band's notes as the engine plays them (offline arranging: the same code as the Play screen). */
object OfflineBand {
    data class Ev(val tick: Long, val part: Int, val note: Int, val on: Boolean, val vel: Float)

    fun mask(s: ScaleType) = s.mask(studio.nigun.model.Descent.AUTO)

    /** [bars] bars of main [variation] on the chord [chordPacked], from bar 0 (no intro). */
    fun play(style: BandStyle, bars: Int, variation: Int = 1, chordPacked: Int = ChordDetector.pack(Chord(0, ChordType.MAJ)),
             root: Int = 0, scale: ScaleType = style.scale ?: ScaleType.MAJOR, extra: List<Triple<Long, Int, Pair<Int, Int>>> = emptyList()): List<Ev> {
        val cmds = listOf(
            Triple(0L, ArrangerApi.CMD_OFFLINE_TEMPO, style.tempo to 0),
            Triple(0L, ArrangerApi.CMD_SCALE, root to mask(scale)),
            Triple(0L, ArrangerApi.CMD_CHORD, chordPacked to 0),
            Triple(0L, ArrangerApi.CMD_VARIATION, variation to 0),
            Triple(0L, ArrangerApi.CMD_START, 0 to 0),
        ) + extra
        val sorted = cmds.sortedBy { it.first }
        val r = NativeEngine.nativeArrangeOffline(StyleEncoder.encode(style), sorted.map { it.first }.toLongArray(),
            sorted.flatMap { listOf(it.second, it.third.first, it.third.second) }.toIntArray(), bars.toLong() * style.barTicks) ?: error("offline arranging failed")
        return (0 until r.size / 5).map { k -> Ev(r[k * 5], r[k * 5 + 1].toInt(), r[k * 5 + 2].toInt(), r[k * 5 + 3] == 1L, r[k * 5 + 4] / 1000f) }
    }
}

/**
 * "The accompaniment must sound like a band, not a loop": measured over 32 bars of every style.
 * Content (feel off): no two consecutive bars identical in all parts; how often a bar repeats one
 * heard before. Timing (feel on): every note within 0..25 ms behind the grid, each part varies.
 */
@org.junit.runner.RunWith(org.robolectric.RobolectricTestRunner::class)
@org.robolectric.annotation.Config(sdk = [34])
class BandLifeTest {
    private fun signatures(s: BandStyle, ev: List<OfflineBand.Ev>, bars: Int): List<String> {
        val bar = s.barTicks.toLong()
        return (0 until bars).map { b ->
            ev.filter { it.on && it.tick / bar == b.toLong() }.map { "${it.part}:${it.tick - b * bar}:${it.note}:${(it.vel * 100).toInt()}" }.sorted().joinToString(",")
        }
    }

    @Test fun noStyleLoopsOneBar() {
        val bars = 32
        val report = StringBuilder()
        val fails = ArrayList<String>()
        var sumRate = 0.0; var n = 0; var worst = 0.0; var worstId = ""
        for (s in StyleLibrary.all.filter { !it.rubato }) {
            for (v in listOf(0, 2)) {
                val ev = OfflineBand.play(s.copy(feel = 0), bars, v)
                val sig = signatures(s, ev, bars)
                val consecutive = (1 until bars).count { sig[it] == sig[it - 1] }
                val repeats = (1 until bars).count { b -> sig.subList(0, b).contains(sig[b]) }
                val rate = repeats.toDouble() / (bars - 1)
                sumRate += rate; n++
                if (rate > worst) { worst = rate; worstId = "${s.id} ${"ABCD"[v]}" }
                if (consecutive > 0) fails += "${s.id} ${"ABCD"[v]}: $consecutive consecutive identical bars"
                if (v == 2) report.appendLine(String.format("%-28s distinct bars %2d/32, repeat rate %.2f", s.id, sig.distinct().size, rate))
            }
        }
        println(report)
        println(String.format("mean repeat rate %.2f, worst %.2f (%s)", sumRate / n, worst, worstId))
        assertTrue(fails.joinToString("\n"), fails.isEmpty())
        assertTrue("mean repeat rate ${sumRate / n}", sumRate / n < 0.45)
    }

    @Test fun humanTimingWithinMusicalLimits() {
        val report = StringBuilder()
        val fails = ArrayList<String>()
        for (s in StyleLibrary.all.filter { !it.rubato }) {
            val exact = OfflineBand.play(s.copy(feel = 0), 16)
            val human = OfflineBand.play(s, 16)
            val tpm = 960.0 * s.tempo / 60000.0
            fun byKey(ev: List<OfflineBand.Ev>) = ev.filter { it.on }.groupBy { it.part to it.note }
            val a = byKey(exact); val b = byKey(human)
            val perPart = HashMap<Int, ArrayList<Double>>()
            var velDiff = 0
            for ((k, la) in a) {
                val lb = b[k] ?: continue
                for (i in 0 until minOf(la.size, lb.size)) {
                    perPart.getOrPut(k.first) { ArrayList() } += (lb[i].tick - la[i].tick) / tpm
                    if (abs(lb[i].vel - la[i].vel) > 0.005f) velDiff++
                }
            }
            val all = perPart.values.flatten()
            if (all.isEmpty()) continue
            val mn = all.min(); val mx = all.max()
            if (mn < -0.6 || mx > 25.6) fails += "${s.id}: ${"%.1f".format(mn)}..${"%.1f".format(mx)} ms"
            if (velDiff == 0) fails += "${s.id}: velocities never vary"
            val line = perPart.toSortedMap().entries.joinToString("  ") { (p, d) ->
                val m = d.average(); val sd = sqrt(d.sumOf { (it - m) * (it - m) } / d.size)
                if (d.size > 8 && sd < 0.3) fails += "${s.id} part $p: no jitter"
                "${s.parts[p].nameEn.ifBlank { s.parts[p].role.name }} ${"%.1f".format(m)}±${"%.1f".format(sd)}"
            }
            report.appendLine("${s.id.padEnd(28)} $line (ms behind the grid)")
        }
        println(report)
        assertTrue(fails.joinToString("\n"), fails.isEmpty())
    }
}
