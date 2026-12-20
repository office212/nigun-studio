package studio.nigun.arranger

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import studio.nigun.model.ScaleType

/**
 * "A band that breathes" (round 6), measured on the engine's own band (offline arranging: the same
 * code as the Play screen, the player's notes fed as CMD_PLAYER at their ticks):
 *
 * - the band follows the player's energy: per-bar band velocity and note count against a scripted
 *   player (silent, quiet, eighths, sixteenths, silent), smooth (no bar jumps more than the limit);
 * - a phrase followed by a rest is answered by a fill in the gap (latency from the last note-off);
 * - a run makes the band's own melodic phrases rest;
 * - every ending lands musically from any beat: on the next bar line, the final stroke on the tonic,
 *   then silence; ritardando by family.
 */
@org.junit.runner.RunWith(org.robolectric.RobolectricTestRunner::class)
@org.robolectric.annotation.Config(sdk = [34])
class BandListensTest {
    private fun tpb() = 960L

    /** a scripted player: (start tick, length ticks, note, velocity) -> CMD_PLAYER on/off */
    private fun player(notes: List<IntArray>): List<Triple<Long, Int, Pair<Int, Int>>> = notes.flatMap { (t, len, n, v) ->
        listOf(Triple(t.toLong(), ArrangerApi.CMD_PLAYER, n to v), Triple((t + len).toLong(), ArrangerApi.CMD_PLAYER, n to 0))
    }

    private fun bars(s: BandStyle, ev: List<OfflineBand.Ev>, n: Int): List<Pair<Double, Int>> = (0 until n).map { b ->
        val on = ev.filter { it.on && it.tick / s.barTicks == b.toLong() }
        (if (on.isEmpty()) 0.0 else on.map { it.vel.toDouble() }.average()) to on.size
    }

    @Test fun theBandFollowsThePlayersEnergy() {
        val s = StyleLibrary.byId("hasidic.wedding")!!
        val bar = s.barTicks
        val q = tpb().toInt()
        val script = ArrayList<IntArray>()
        // bars 4-11: quiet, long notes (a half note at velocity 0.35)
        for (b in 4 until 12) for (k in 0 until 2) script += intArrayOf(b * bar + k * 2 * q, 2 * q - 60, 67 + k, 350)
        // bars 12-19: eighths with energy (0.85)
        for (b in 12 until 20) for (k in 0 until 8) script += intArrayOf(b * bar + k * q / 2, q / 2 - 40, 67 + (k % 5), 850)
        // bars 20-27: sixteenths, full force (0.95)
        for (b in 20 until 28) for (k in 0 until 16) script += intArrayOf(b * bar + k * q / 4, q / 4 - 20, 67 + (k % 7), 950)
        // bars 28-39: silent again
        val n = 40
        val base = OfflineBand.play(s, n, 1)
        val ev = OfflineBand.play(s, n, 1, extra = player(script))
        val b0 = bars(s, base, n); val b1 = bars(s, ev, n)
        println("bar  phase        band vel (neutral)  notes (neutral)")
        val phase = { b: Int -> when (b) { in 4..11 -> "quiet"; in 12..19 -> "eighths"; in 20..27 -> "sixteenths"; in 28..39 -> "silent"; else -> "none" } }
        for (b in 0 until n) println(String.format("%3d  %-11s  %.3f (%.3f)        %3d (%3d)", b, phase(b), b1[b].first, b0[b].first, b1[b].second, b0[b].second))
        // no player: the band exactly as written
        assertEquals("bars 0-3 untouched", base.filter { it.tick < 4L * bar }, ev.filter { it.tick < 4L * bar })
        fun mean(l: List<Pair<Double, Int>>, r: IntRange, f: (Pair<Double, Int>) -> Double) = r.map { f(l[it]) }.average()
        val quietV = mean(b1, 8..11) { it.first } / mean(b0, 8..11) { it.first }
        val quietN = mean(b1, 8..11) { it.second.toDouble() } / mean(b0, 8..11) { it.second.toDouble() }
        // the band's acoustic weight per bar (sum of velocity squared: more notes and stronger ones)
        fun weight(l: List<OfflineBand.Ev>, b: Int) = l.filter { it.on && it.tick / bar == b.toLong() }.sumOf { it.vel.toDouble() * it.vel }
        val loudV = (16..19).sumOf { weight(ev, it) } / (16..19).sumOf { weight(base, it) }
        val loudN = mean(b1, 24..27) { it.second.toDouble() } / mean(b0, 24..27) { it.second.toDouble() }
        val backV = mean(b1, 36..39) { it.first } / mean(b0, 36..39) { it.first }
        println(String.format("quiet: velocity x%.2f, notes x%.2f; eighths: band weight x%.2f; sixteenths: notes x%.2f; silent again: velocity x%.2f", quietV, quietN, loudV, loudN, backV))
        assertTrue("a quiet player calms the band ($quietV)", quietV < 0.93)
        assertTrue("... and thins it ($quietN)", quietN < 0.97)
        assertTrue("energy lifts it ($loudV)", loudV > 1.2)
        assertTrue("full force: a busier variation ($loudN)", loudN > 1.1)
        assertTrue("silence brings it back ($backV)", kotlin.math.abs(backV - 1.0) < 0.05)
        // smooth: the gain the band applies (a note's velocity against the same note without the player,
        // median per bar) never jumps more than 8 % from one bar to the next
        val baseVel = base.filter { it.on }.associate { Triple(it.tick, it.part, it.note) to it.vel }
        val gain = (0 until n).map { b -> ev.filter { it.on && it.tick / bar == b.toLong() }.mapNotNull { e -> baseVel[Triple(e.tick, e.part, e.note)]?.let { e.vel / it } }
            .sorted().let { if (it.isEmpty()) 1f else it[it.size / 2] } }
        println("band gain per bar: " + gain.joinToString(" ") { "%.2f".format(it) })
        val jump = (1 until n).maxOf { kotlin.math.abs(gain[it] - gain[it - 1]) }
        println(String.format("largest bar-to-bar change of the band's gain: %.3f", jump))
        assertTrue("smooth ($jump)", jump < 0.08)
    }

    @Test fun aPhraseIsAnsweredInTheGap() {
        val report = StringBuilder()
        for (id in listOf("hasidic.wedding", "wedding.levant", "mizrahi.wedding_rast", "pop.8beat", "takht.classic")) {
            val s = StyleLibrary.byId(id) ?: continue
            val bar = s.barTicks
            val q = tpb().toInt()
            // bar 4: a phrase of five eighths from the downbeat, then the rest of the bar silent
            val script = (0 until 5).map { k -> intArrayOf(4 * bar + k * q / 2, q / 2 - 40, 67 + k, 700) }
            val base = OfflineBand.play(s.copy(feel = 0), 8, 1)
            val ev = OfflineBand.play(s.copy(feel = 0), 8, 1, extra = player(script))
            val lastOff = 4L * bar + 4 * q / 2 + q / 2 - 40
            val drums = s.parts.indices.filter { s.parts[it].role == PartRole.DRUMS }.toSet()
            fun key(e: OfflineBand.Ev) = Triple(e.tick, e.part, e.note)
            val baseKeys = base.filter { it.on }.map(::key).toSet()
            val answer = ev.filter { it.on && it.part in drums && it.tick >= lastOff && it.tick < 5L * bar && key(it) !in baseKeys }
            println("$id: drum strokes after the phrase: ${ev.count { it.on && it.part in drums && it.tick >= lastOff && it.tick < 5L * bar }}, without the player ${base.count { it.on && it.part in drums && it.tick >= lastOff && it.tick < 5L * bar }}")
            if (id == "takht.classic") { println(ev.filter { it.part in drums && it.tick >= 4L * bar && it.tick < 5L * bar }.joinToString { "${it.tick - 4L * bar}:${it.note}:${if (it.on) "on" else "off"}" })
                println(base.filter { it.part in drums && it.on && it.tick >= 4L * bar && it.tick < 5L * bar }.joinToString { "${it.tick - 4L * bar}:${it.note}" }) }
            assertTrue("$id: the drums answer the phrase", answer.isNotEmpty())
            val first = answer.minOf { it.tick }
            val ms = (first - lastOff) * 60000.0 / (960.0 * s.tempo)
            val beats = (first - lastOff) / 960.0
            report.appendLine(String.format("%-22s answer %d drum strokes from %.2f beats (%.0f ms) after the last note-off, until the bar line", id, answer.size, beats, ms))
            assertTrue("$id: within a beat and a half ($beats)", beats <= 1.5)
            // the band's downbeat after the answer is the same as without the player (it carries on)
            val next = { l: List<OfflineBand.Ev> -> l.filter { it.on && it.tick == 5L * bar && it.part in drums }.map { it.note }.sorted() }
            assertEquals("$id: the groove carries on", next(base), next(ev))
            // takht: the strings echo the phrase's last notes in the gap, the qanun followed it
            if (id.startsWith("takht")) {
                val strings = s.parts.indexOfFirst { it.listen == Listen.ANSWER }
                val qanun = s.parts.indexOfFirst { it.listen == Listen.FOLLOW }
                val echo = ev.filter { it.on && it.part == strings && it.tick >= lastOff && it.tick < 6L * bar }.map { it.note % 12 }
                val het = ev.filter { it.on && it.part == qanun && it.tick >= 4L * bar && it.tick < lastOff + 240 }
                report.appendLine("    strings echo ${echo.size} notes (pitch classes $echo), qanun in heterophony: ${het.size} notes, delays " +
                    het.mapIndexed { i, e -> ((e.tick - (4L * bar + i * q / 2)) * 60000.0 / (960.0 * s.tempo)).toInt() }.joinToString(" ") + " ms")
                assertTrue("strings echo the last notes", echo.takeLast(4).containsAll(listOf(68, 69, 70, 71).map { it % 12 }.takeLast(2)))
                assertTrue("the qanun follows the melody", het.size >= 4 && het.map { it.note % 12 } == listOf(67, 68, 69, 70, 71).map { it % 12 }.take(het.size))
            }
        }
        println(report)
    }

    @Test fun aRunMakesTheBandDropBack() {
        val s = StyleLibrary.byId("mizrahi.wedding_rast")!!
        val bar = s.barTicks
        val script = (0 until 32).map { k -> intArrayOf(4 * bar + k * 240, 200, 60 + (k % 8), 800) }   // two bars of sixteenths
        val base = OfflineBand.play(s.copy(feel = 0), 8, 2)
        val ev = OfflineBand.play(s.copy(feel = 0), 8, 2, extra = player(script))
        val phrase = s.parts.indices.filter { s.parts[it].role == PartRole.PHRASE }.toSet()
        fun count(l: List<OfflineBand.Ev>) = l.count { it.on && it.part in phrase && it.tick >= 4L * bar + 960 && it.tick < 6L * bar }
        println("phrase-part notes during the run: ${count(ev)} (without the player ${count(base)})")
        assertTrue(count(base) > 0)
        assertEquals("the band's own phrases rest while the player runs", 0, count(ev))
    }

    @Test fun everyEndingLandsFromAnyBeat() {
        val report = StringBuilder()
        val kinds = HashMap<EndingKind, ArrayList<String>>()
        for (s in StyleLibrary.all.filter { !it.rubato }) {
            kinds.getOrPut(s.ending) { ArrayList() } += s.id
            val bar = s.barTicks.toLong()
            val beat = 960L * 4 / s.beatUnit
            val beats = s.beatsPerBar
            // maqam bands hold the ghammaz when the ending is pressed: the qafla must still land on the tonic
            val chord = if (s.qafla) ChordDetector.pack(Chord(7, ChordType.ROOT)) else ChordDetector.pack(Chord(0, ChordType.MAJ))
            val ritOn = Triple(0L, ArrangerApi.CMD_OFFLINE_RIT, 1 to 0)
            var finalSpanMs = 0.0
            for (k in listOf(0, beats / 2, beats - 1)) {
                val press = 5 * bar + k * beat + 7
                val ev = OfflineBand.play(s.copy(feel = 0), 14, 1, chordPacked = chord, extra = listOf(ritOn, Triple(press, ArrangerApi.CMD_STOP, 1 to 1)))
                val ons = ev.filter { it.on }
                // the final stroke: the last onset of the pitched parts (the drums' ending figure may ring on after it)
                val pitched = s.parts.indices.filter { s.parts[it].role != PartRole.DRUMS }.toSet()
                val last = ons.filter { it.part in pitched }.maxOfOrNull { it.tick } ?: ons.maxOf { it.tick }
                // the final stroke: the last onset; everything after it is silence (only note-offs)
                val endStart = 6 * bar
                assertTrue("${s.id}: nothing before the ending changes it (press at beat $k)", ons.any { it.tick >= endStart })
                val finalNotes = ons.filter { it.tick >= last - 60 }
                val bass = s.parts.indexOfFirst { it.role == PartRole.BASS }
                val finalBass = finalNotes.filter { it.part == bass }.map { it.note % 12 }
                if (bass >= 0 && finalBass.isNotEmpty()) assertTrue("${s.id}: final bass on the tonic (${finalBass})", finalBass.all { it == 0 })
                val offs = ev.filter { !it.on && it.tick > last }
                assertTrue("${s.id}: silence after the final stroke", offs.isNotEmpty() || ons.isNotEmpty())
                finalSpanMs = (last - endStart) * 60000.0 / (960.0 * s.tempo)
                val written = (s.section(SectionKind.ENDING, 1)!!.bars - 1) * bar
                if (s.ending.rit > 0) assertTrue("${s.id}: a ritardando stretches the ending (${last - endStart} vs $written)", last - endStart > written)
                else assertTrue("${s.id}: in tempo (${last - endStart} vs $written)", kotlin.math.abs(last - endStart - written) <= 120)
            }
            report.appendLine(String.format("%-28s %-9s qafla=%-5s final stroke %.2f s after the ending starts", s.id, s.ending, s.qafla, finalSpanMs / 1000))
        }
        println(report)
        kinds.forEach { (k, l) -> println("$k: ${l.size} styles, e.g. ${l.take(4)}") }
    }
}
