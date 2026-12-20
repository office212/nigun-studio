package studio.nigun

import org.junit.Assert.*
import org.junit.Test
import studio.nigun.composer.*
import studio.nigun.model.*

class ComposerTest {
    private val settings = ComposeSettings(Genre.POP, Mood.HAPPY, 104, Structure.SONG)

    @Test fun sameSettingsGiveDifferentSongs() {
        val a = Composer.compose(settings)
        val b = Composer.compose(settings)
        assertNotEquals("two runs must differ", a.parts, b.parts)
        // but a seed reproduces exactly
        assertEquals(Composer.compose(settings, 42).parts, Composer.compose(settings, 42).parts)
    }

    @Test fun everyGenreMoodAndStructureProducesPlayableEditableClips() {
        for (g in Genre.entries) for (m in Mood.entries) for (st in Structure.entries) {
            val c = Composer.compose(ComposeSettings(g, m, g.tempo, st), seed = (g.ordinal * 100 + m.ordinal * 10 + st.ordinal).toLong())
            val p = ProjectFactory.fromComposition(Project(id = "x", name = "x"), c, hebrew = false, replaceTracks = true)
            assertTrue("$g $m $st has tracks", p.tracks.size >= 4)
            val bars = c.meta.sections.sumOf { it.bars }
            assertEquals(bars * p.barTicks, p.loopEnd)
            for (t in p.tracks) for (clip in t.clips) {
                assertEquals(ClipKind.MIDI, clip.kind)
                assertNotNull(clip.role)
                for (n in clip.notes) {
                    assertTrue("$g $m $st ${t.name} pitch ${n.pitch}", n.pitch in 0..127)
                    assertTrue("$g $m $st ${t.name} note inside clip", n.start >= 0 && n.start < clip.length)
                    assertTrue(n.length > 0 && n.velocity in 0f..1f)
                }
            }
            val melody = p.tracks.first { t -> t.clips.any { it.role == "melody" } }
            val scaleNotes = melody.clips.flatMap { it.notes }.count { c.meta.scale.contains(c.meta.keyRoot, it.pitch, c.meta.settings.descent) }
            val total = melody.clips.sumOf { it.notes.size }
            assertTrue("$g $m melody mostly in scale ($scaleNotes/$total)", total == 0 || scaleNotes >= total * 0.85)
        }
    }

    @Test fun maqamGenresUseMaqamTuningAndOrnaments() {
        for (m in Mood.entries) {
            val c = Composer.compose(ComposeSettings(Genre.ARABIC, m, 92, Structure.SHORT), seed = 11L + m.ordinal)
            assertTrue("$m uses a maqam", c.meta.scale.isMaqam)
            assertEquals("traditional tonic", c.meta.scale.defaultRoot, c.meta.keyRoot)
            val p = ProjectFactory.fromComposition(Project(id = "x", name = "x"), c, false, true)
            assertEquals("project plays in the maqam's tuning", c.meta.scale, p.scale)
            if (c.meta.scale.hasQuarterTones) assertTrue(p.tuning().any { it <= -25f })
            val mel = p.tracks.first { t -> t.clips.any { it.role == "melody" } }.clips.flatMap { it.notes }
            assertTrue("ornaments: short grace or trill notes present", mel.count { it.length <= PPQ / 4 } >= 2)
            val drums = p.tracks.first { t -> t.clips.any { it.role == "drums" } }.clips.flatMap { it.notes }
            assertTrue("$m: darbuka doum/tek from the rhythm library", drums.any { it.pitch == 84 } && drums.any { it.pitch == 85 })
        }
        // a chosen maqam is respected, e.g. Rast with its quarter-flat E and B
        val rast = Composer.compose(ComposeSettings(Genre.ARABIC, Mood.HAPPY, 92, Structure.LOOP, scale = ScaleType.MAQAM_RAST), seed = 3)
        val p = ProjectFactory.fromComposition(Project(id = "x", name = "x"), rast, false, true)
        // MaqamWorld's E and B half-flat (354.6 c over C, 361.6 c over G), not rounded quarter tones
        assertEquals(-45.4f, p.tuning()[4], 0.1f); assertEquals(-36.4f, p.tuning()[11], 0.1f)
        val h = Composer.compose(ComposeSettings(Genre.HASIDIC, Mood.HAPPY, 140, Structure.SHORT), seed = 5)
        assertEquals(ScaleType.SHTAYGER_AHAVA_RABBAH, h.meta.scale)
    }

    @Test fun variationChangesOnlyItsTrack() {
        val c = Composer.compose(settings, 7)
        val p = ProjectFactory.fromComposition(Project(id = "x", name = "x"), c, false, true)
        val varied = ProjectFactory.applyVariation(p, Role.BASS, Composer.vary(p.composer!!, Role.BASS, 99))
        val bassBefore = p.tracks.first { t -> t.clips.any { it.role == "bass" } }
        val bassAfter = varied.tracks.first { it.id == bassBefore.id }
        assertNotEquals(bassBefore.clips.map { it.notes }, bassAfter.clips.map { it.notes })
        p.tracks.filter { it.id != bassBefore.id }.forEach { t -> assertEquals(t, varied.tracks.first { it.id == t.id }) }
        // the chords are unchanged, so the new bass still follows them: first note of each bar is the chord root
        val meta = p.composer!!
        val sec = meta.sections.first()
        val clip = bassAfter.clips.first { it.start == 0L }
        sec.chords.forEachIndexed { bar, ch ->
            val first = clip.notes.filter { it.start >= bar * p.barTicks && it.start < (bar + 1) * p.barTicks }.minByOrNull { it.start } ?: return@forEachIndexed
            assertEquals("bar $bar", ch.root, Math.floorMod(first.pitch, 12))
        }
    }
}
