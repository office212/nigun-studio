package studio.nigun.arranger

import kotlin.math.abs
import org.junit.Assert.assertTrue
import org.junit.Test
import studio.nigun.audio.hum.HumFlavor
import studio.nigun.audio.hum.ScaleDetector
import studio.nigun.model.ScaleType

/**
 * The listener on its own (pure, no app): a confusion table over 10 scales and maqamat x 3 tonics x 3
 * tempi, each a generated melody of six 2-bar phrases (stepwise lines from the scale's own degrees in
 * its own cents, the usual phrase shapes: up from the tonic, around the third, the upper jins, down to
 * the tonic), beat one accented, 8 ms of timing jitter. Prints the table: expected -> heard (the same
 * notes under another name, Hijaz / Ahava Rabbah, count as heard), the tonic, the tempo.
 * These melodies are synthetic: they show the matcher's limits on clean input, not a player's.
 */
class ListenerMatrixTest {
    private val scales = listOf(ScaleType.MAJOR, ScaleType.MINOR, ScaleType.HARMONIC_MINOR, ScaleType.MAQAM_RAST, ScaleType.MAQAM_BAYATI,
        ScaleType.MAQAM_SABA, ScaleType.MAQAM_SIKAH, ScaleType.MAQAM_HIJAZ, ScaleType.MAQAM_NAHAWAND, ScaleType.MAQAM_KURD)
    private val shapes = listOf(
        listOf(0, 1, 2, 3, 4, 3, 2, 1, 0), listOf(2, 3, 4, 3, 2, 1, 2), listOf(4, 5, 6, 7, 6, 5, 4),
        listOf(4, 3, 2, 3, 2, 1, 0), listOf(-1, 0, 1, 2, 1, 0), listOf(0, 2, 1, 3, 2, 1, 0),
    )

    data class Run(val scale: ScaleType, val root: Int, val bpm: Int, val heard: Listener.Key?, val pulse: Listener.Pulse?) {
        val sameNotes get() = heard != null && heard.root == root && Listener.degreeSet(heard.scale, heard.root) == Listener.degreeSet(scale, root)
        val tempoOk get() = pulse != null && abs(pulse.bpm - bpm) <= bpm * 0.03f
    }

    private fun run(scale: ScaleType, root: Int, bpm: Int, seed: Long): Run {
        val l = Listener()
        l.flavorHint = if (scale.isMaqam) HumFlavor.MIZRAHI else HumFlavor.HASIDIC
        val tun = ScaleDetector.tuning(scale, root)
        val iv = scale.intervals
        fun midi(deg: Int): Int { val o = Math.floorDiv(deg, iv.size); val d = Math.floorMod(deg, iv.size); return 60 + root - (if (root > 6) 12 else 0) + 12 * o + iv[d] }
        val rnd = java.util.Random(seed)
        val beat = 60000.0 / bpm
        var t = 500.0
        var now = 0L
        fun tickTo(ms: Double) {
            while (now < ms) {
                now += 16
                l.update(now)
                if (l.needsEstimate()) l.accept(Listener.analyse(l.snapshot(now)))
            }
        }
        for (ph in shapes) {
            val start = t
            val rhythm = listOf(1.0, 0.5, 0.5, 1.0)
            var pos = 0.0
            ph.forEachIndexed { i, d ->
                val last = i == ph.size - 1
                val len = if (last) (8.0 - 1.0 - pos).coerceAtLeast(1.0) else rhythm[i % rhythm.size]
                val at = start + pos * beat + rnd.nextGaussian() * 8
                tickTo(at)
                val n = midi(d)
                l.noteOn(n, tun[Math.floorMod(n, 12)], if (pos % 4.0 == 0.0) 0.85f else 0.6f, at.toLong())
                tickTo(at + len * beat * 0.85)
                l.noteOff(n, (at + len * beat * 0.85).toLong())
                pos += len
            }
            t = start + 8 * beat
        }
        tickTo(t + 1000)
        return Run(scale, root, bpm, l.key, l.pulse)
    }

    @Test fun confusionTable() {
        val runs = ArrayList<Run>()
        var seed = 1L
        for (s in scales) for (r in listOf(0, 2, 7)) for (b in listOf(84, 112, 136)) runs += run(s, r, b, seed++)
        println("  expected            | heard (tonic, tempo) per run")
        for (s in scales) {
            val rs = runs.filter { it.scale == s }
            val counts = rs.groupingBy { if (it.sameNotes) "OK" else it.heard?.let { k -> "${k.scale}@${k.root}" } ?: "none" }.eachCount()
            println("  %-20s | %2d/%d right, tempo %2d/%d  %s".format(s, rs.count { it.sameNotes }, rs.size, rs.count { it.tempoOk }, rs.size,
                counts.filterKeys { it != "OK" }.entries.joinToString { "${it.key} x${it.value}" }))
        }
        val wrongTempo = runs.filter { !it.tempoOk }.map { "${it.scale}@${it.bpm}: %.1f".format(it.pulse?.bpm ?: 0f) }
        println("  tempo misses: $wrongTempo")
        val right = runs.count { it.sameNotes }; val tempo = runs.count { it.tempoOk }
        println("  total: maqam and tonic %d/%d, tempo %d/%d".format(right, runs.size, tempo, runs.size))
        assertTrue("most runs right", right >= runs.size * 0.8 && tempo >= runs.size * 0.8)
    }
}
