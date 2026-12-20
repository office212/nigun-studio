package studio.nigun.rhythm

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Ornament layers over the skeletons: each layer is exactly specified (derived from the skeleton by
 * [Ornaments]), switching it on adds exactly its strokes on the free steps, switching it off gives
 * back the part without it, and the skeleton strokes never move.
 */
class OrnamentLayersTest {
    @After fun reset() = RhythmLayers.clear()

    private val core = listOf("maqsum", "baladi", "saidi", "wahda", "wahda_w_nuss", "wahda_kabira", "masmoudi_kabir", "malfuf", "ayoub",
        "samai_darij", "samai_thaqil", "dawr_hindi", "nawari", "zaffa", "ciftetelli", "aqsaq", "dabke_wedding", "zaffa_wedding")

    private fun strokes(l: Map<Int, String>) = l.flatMap { (n, s) -> s.mapIndexedNotNull { i, c -> if (c != '-') Triple(n, i, c) else null } }.toSet()

    @Test fun everyCoreRhythmHasSwitchableLayersAndAClean() {
        val names = StringBuilder()
        for (id in core) {
            val r = RhythmLibrary.byId(id) ?: error("no $id")
            assertTrue("$id has layers", r.layers.size >= 4)
            // round 5: A is no longer the bare skeleton (Start plays A, and a bare doum-tek made every oriental
            // style sound the same): it plays layers by default, a step softer, and keeps its skeleton as its base;
            // chiftetelli keeps the clean A its musicians asked for
            if (id == "ciftetelli") assertTrue("$id: A is the clean skeleton", r.main.layerIds.isEmpty())
            else {
                assertTrue("$id: A plays a layer by default", r.main.layerIds.isNotEmpty())
                assertTrue("$id: A keeps its skeleton as its base", r.main.base != null)
                fun vel(l: Map<Int, String>) = l.values.sumOf { s -> s.sumOf { c -> (studio.nigun.rhythm.Rhythm.velocity(c) ?: 0f).toDouble() } }
                assertTrue("$id: A is lighter than the fullest variation", r.mains.drop(1).any { vel(it.lines) > vel(r.main.lines) })
            }
            assertTrue("$id: some variation plays a layer by default", r.mains.any { it.layerIds.isNotEmpty() })
            assertTrue("$id: the default layers add strokes somewhere", r.mains.any { p -> p.base != null && strokes(p.base).size < strokes(p.lines).size })
            names.appendLine("$id: " + r.layers.joinToString { "${it.id} (default ${it.defaultOn.sorted().joinToString("")})" })
        }
        println(names)
    }

    @Test fun switchingALayerOnAddsExactlyItsStrokesOnFreeSteps() {
        for (id in core) {
            val r = RhythmLibrary.byId(id)!!
            // the bare A (its skeleton), as the player's switches start from it; A plays its layers a step softer
            val a = r.resolve(r.main, emptySet())
            for (ly in r.layers) {
                val on = r.resolve(a, setOf(ly.id))
                val added = strokes(on.lines) - strokes(a.lines)
                val removed = strokes(a.lines) - strokes(on.lines)
                assertTrue("$id ${ly.id}: nothing of the skeleton removed or moved ($removed)", removed.isEmpty())
                // expected: every layer stroke whose instrument is free on that step
                val expected = HashSet<Triple<Int, Int, Char>>()
                for ((n, s) in ly.lines) for (i in 0 until a.steps) {
                    val c = s[i % s.length].let { if (a.label == "A") OrnamentLayer.soften(it) else it }
                    if (c == '-') continue
                    val busy = a.lines.any { (m, l) -> OrnamentLayer.instrumentOf(m) == OrnamentLayer.instrumentOf(n) && l[i] != '-' }
                    if (!busy) expected += Triple(n, i, c)
                }
                assertEquals("$id ${ly.id}: exactly the layer's strokes", expected, added)
            }
        }
    }

    @Test fun switchingDefaultLayersOffGivesBackTheBarePart() {
        for (id in core) {
            val r = RhythmLibrary.byId(id)!!
            for (p in r.mains.filter { it.layerIds.isNotEmpty() }) {
                val bare = r.resolve(p, emptySet())
                assertEquals("$id ${p.label}: base", p.base, bare.lines)
                assertTrue("$id ${p.label}: bare part has no more strokes", strokes(bare.lines).size <= strokes(p.lines).size)
                // the doums stay where they were
                assertEquals("$id ${p.label}: doums", p.lines[Dn.DOUM], bare.lines[Dn.DOUM])
            }
        }
    }

    @Test fun theSwitchesReachTheStepSequencerPartAndTheBand() {
        val r = RhythmLibrary.byId("maqsum")!!
        val b = r.mains.first { it.label == "B" }
        assertTrue("ka on in B by default", RhythmLayers.isOn(r, b, "ka"))
        RhythmLayers.set("maqsum", "ka", false)
        RhythmLayers.set("maqsum", "riq", true)
        val resolved = RhythmLayers.resolve(r, b)
        assertEquals(r.resolve(b, b.layerIds - "ka" + "riq").lines, resolved.lines)
        assertTrue("riq shakes now in B", resolved.lines.containsKey(Dn.RIQ))
        // the band built on maqsum takes the switches
        val before = studio.nigun.arranger.StyleLibrary.byId("rhythm.maqsum")!!
        val now = studio.nigun.arranger.StyleLibrary.current("rhythm.maqsum")!!
        fun drumNotes(s: studio.nigun.arranger.BandStyle) = s.sections.filter { it.kind == studio.nigun.arranger.SectionKind.MAIN }.flatMap { it.parts[0] }.map { it.note }
        assertTrue("riq in the band's drums now", Dn.RIQ in drumNotes(now) && drumNotes(before).count { it == Dn.RIQ } < drumNotes(now).count { it == Dn.RIQ })
        // and the encoded switches survive a restart
        val enc = RhythmLayers.encode()
        RhythmLayers.clear(); RhythmLayers.load(enc)
        assertEquals(false, RhythmLayers.overrides("maqsum")["ka"])
    }
}
