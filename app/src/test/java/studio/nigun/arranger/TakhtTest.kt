package studio.nigun.arranger

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import studio.nigun.model.Descent

/**
 * The takht measured from the notes the engine plays (offline arranging, the Play screen's code):
 * no part plays chords, no triad in the accompaniment of the drone and melodic families, at most two
 * voices in the light-chords drone, the bass on the maqam's anchors.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class TakhtTest {
    private val takht get() = StyleLibrary.all.filter { "takht" in it.tags || it.id.startsWith("wedding.") || it.id == "mizrahi.synth_maqam" } +
        listOf("takht.classic@saba", "takht.classic@sikah", "takht.classic@hijaz", "takht.classic@rast", "takht.wahda@huzam").map { StyleLibrary.byId(it)!! }

    private fun maqam(s: BandStyle) = TakhtMaqam.byId(s.tags.first { it.startsWith("maqam:") }.removePrefix("maqam:"))!!
    private fun acc(s: BandStyle) = s.tags.first { it.startsWith("acc:") }.removePrefix("acc:")

    private fun play(s: BandStyle, v: Int, bars: Int = 16): List<OfflineBand.Ev> {
        val m = maqam(s)
        return OfflineBand.play(s, bars, v, ChordDetector.pack(Chord(m.tonic, ChordType.ROOT)), m.tonic, m.scale)
    }

    /** Per tick of a note-on: the pitch classes sounding in [parts] (notes held over included). */
    private fun sounding(ev: List<OfflineBand.Ev>, parts: Set<Int>): Map<Long, Set<Int>> {
        val on = HashMap<Pair<Int, Int>, Long>()
        val spans = ArrayList<Triple<Long, Long, Int>>()   // start, end, pitch
        for (e in ev.sortedBy { it.tick }) {
            if (e.part !in parts) continue
            val k = e.part to e.note
            on.remove(k)?.let { st -> spans += Triple(st, e.tick, e.note) }
            if (e.on) on[k] = e.tick
        }
        val ticks = ev.filter { it.on && it.part in parts }.map { it.tick }.distinct()
        return ticks.associateWith { t -> spans.filter { it.first <= t && it.second > t }.map { Math.floorMod(it.third, 12) }.toSet() }
    }

    private fun hasTriad(pcs: Set<Int>) = pcs.any { r -> (r + 7) % 12 in pcs && ((r + 3) % 12 in pcs || (r + 4) % 12 in pcs) }

    @Test fun noChordsInTheTakht() {
        val report = StringBuilder()
        val fails = ArrayList<String>()
        for (s in takht) {
            val kind = acc(s)
            var maxPart = 0; var worstPart = ""; var triads = 0; var onsets = 0; var allPartsTriads = 0
            for (v in 0..3) {
                val ev = play(s, v)
                val pitched = s.parts.indices.filter { s.parts[it].role != PartRole.DRUMS }.toSet()
                // every part on its own: at most two pitch classes at once (an octave, a fifth, a drone pair)
                for (p in pitched) {
                    val mx = sounding(ev, setOf(p)).entries.maxByOrNull { it.value.size }
                    if (mx != null && mx.value.size > maxPart) { maxPart = mx.value.size; worstPart = "${s.parts[p].nameEn} ${"ABCD"[v]} at ${mx.key}: ${mx.value}" }
                }
                // the accompaniment (everything but the melodic leads: bass, drone, keyboard dyads) never makes a triad
                // ("Pluck" in the modern style plays Takht.oud, the oud's ornament line: a melody line like the oud's,
                // so its triads with the drone are incidental, as for the oud in the takht)
                val accParts = pitched.filter { s.parts[it].role != PartRole.PHRASE || s.parts[it].nameEn in setOf("Keyboard") }.toSet()
                val acc = sounding(ev, accParts)
                onsets += acc.size
                triads += acc.values.count { hasTriad(it) }
                allPartsTriads += sounding(ev, pitched).values.count { hasTriad(it) }
            }
            if (maxPart > 2) fails += "${s.id}: a part plays ${maxPart} pitch classes at once ($worstPart)"
            if (kind != TakhtMaqam.LIGHT && triads > 0) fails += "${s.id} ($kind): $triads triads in the accompaniment"
            report.appendLine(String.format("%-26s %-12s max per part %d, accompaniment triads %d of %d onsets, incidental triads with the melody lines %d",
                s.id, kind, maxPart, triads, onsets, allPartsTriads))
        }
        println(report)
        assertTrue(fails.joinToString("\n"), fails.isEmpty())
    }

    @Test fun bassOnTheMaqamsAnchors() {
        val report = StringBuilder()
        val fails = ArrayList<String>()
        for (s in takht) {
            val m = maqam(s)
            val anchors = TakhtMaqam.anchors(m).map { Math.floorMod(m.tonic + m.ascending[it].semi, 12) }.toSet()
            val bass = s.parts.indexOfFirst { it.role == PartRole.BASS }
            var n = 0; var onAnchor = 0; var inMaqam = 0; var downbeats = 0; var downOk = 0
            for (v in 0..3) {
                val ev = play(s, v).filter { it.on && it.part == bass }
                for (e in ev) {
                    val pc = Math.floorMod(e.note, 12)
                    n++
                    if (pc in anchors) onAnchor++
                    if (m.scale.contains(m.tonic, e.note, Descent.AUTO)) inMaqam++
                    // the bar's first note (on the downbeat, within the band's human lag) sits on the tonic or the ghammaz
                    if (e.tick % s.barTicks < 60) { downbeats++; if (pc in anchors) downOk++ }
                }
            }
            val share = onAnchor.toDouble() / n
            if (inMaqam != n) fails += "${s.id}: ${n - inMaqam} bass notes outside ${m.id}"
            if (share < 0.75) fails += "${s.id}: only ${"%.0f".format(share * 100)}% of the bass on tonic/ghammaz/emphasis"
            if (downOk != downbeats) fails += "${s.id}: ${downbeats - downOk} downbeats off the anchors"
            report.appendLine(String.format("%-26s %-9s bass notes %3d, on anchors %3.0f%%, in the maqam %3.0f%%, downbeats on anchors %d/%d",
                s.id, m.id, n, 100.0 * share, 100.0 * inMaqam / n, downOk, downbeats))
        }
        println(report)
        assertTrue(fails.joinToString("\n"), fails.isEmpty())
    }

    @Test fun takhtForAnotherMaqamSitsOnItsOwnTonicAndGhammaz() {
        val saba = StyleLibrary.byId("takht.classic@saba")!!
        val m = TakhtMaqam.byId("saba")!!
        assertEquals(studio.nigun.model.ScaleType.MAQAM_SABA, saba.scale)
        val drone = saba.parts.indexOfFirst { it.role == PartRole.PAD }
        val pcs = play(saba, 1).filter { it.on && it.part == drone }.map { Math.floorMod(it.note, 12) }.toSet()
        // Saba on D: the drone holds D and its ghammaz F
        assertEquals(setOf(m.tonic, Math.floorMod(m.tonic + TakhtMaqam.ghammazSemi(m), 12)), pcs)
    }
}
