package studio.nigun

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import studio.nigun.composer.ComposeSettings
import studio.nigun.composer.Composer
import studio.nigun.composer.Genre
import studio.nigun.composer.Mood
import studio.nigun.composer.Role
import studio.nigun.composer.Structure
import studio.nigun.data.ProjectIo
import studio.nigun.model.Descent
import studio.nigun.model.Project
import studio.nigun.model.ScaleType
import studio.nigun.model.inScale
import studio.nigun.model.scaleMask
import studio.nigun.model.withDescent

/** Rast and Nahawand descend differently than they ascend (musician review). */
class DescentTest {
    @Test fun rastAndNahawandHaveTheirDescendingForms() {
        val rast = ScaleType.MAQAM_RAST
        assertArrayEquals(intArrayOf(0, 2, 4, 5, 7, 9, 10), rast.intervals(true))
        assertEquals(-50f, rast.tuningCents(0)[11])     // B half-flat going up
        assertEquals(0f, rast.tuningCents(0)[10])       // B-flat going down
        assertEquals(-50f, rast.tuningCents(0)[4])      // E half-flat both ways
        val nah = ScaleType.MAQAM_NAHAWAND
        assertArrayEquals(intArrayOf(0, 2, 3, 5, 7, 8, 10), nah.intervals(true))
        assertTrue(nah.contains(0, 70, Descent.DESCENDING) && !nah.contains(0, 70, Descent.ASCENDING))
        assertTrue(nah.contains(0, 71, Descent.AUTO) && nah.contains(0, 70, Descent.AUTO))
        // scales without a descent are unchanged
        assertFalse(ScaleType.MAQAM_BAYATI.hasDescent)
        assertEquals(ScaleType.MAQAM_BAYATI.mask(), ScaleType.MAQAM_BAYATI.mask(Descent.AUTO))
    }

    /** The two forms never ask one pitch class for two tunings, so the 12-entry tuning table holds both. */
    @Test fun formsShareOneTuningTable() {
        for (s in ScaleType.entries) {
            val d = s.descIntervals ?: continue
            assertEquals(s.intervals.size, d.size)
            for ((i, iv) in d.withIndex()) {
                val k = s.intervals.indexOf(iv)
                if (k >= 0) assertEquals("$s degree $i", s.cents?.get(k) ?: 0f, s.descCents?.get(i) ?: 0f)
            }
        }
    }

    @Test fun stepFollowsMelodicDirection() {
        val rast = ScaleType.MAQAM_RAST
        // from C5 one step down: B-flat in AUTO and DESCENDING, B half-flat in ASCENDING
        assertEquals(70, rast.step(0, 72, -1, Descent.AUTO))
        assertEquals(70, rast.step(0, 72, -1, Descent.DESCENDING))
        assertEquals(71, rast.step(0, 72, -1, Descent.ASCENDING))
        // from A4 one step up: B half-flat in AUTO
        assertEquals(71, rast.step(0, 69, 1, Descent.AUTO))
        // from B-flat a step down is A, a step up is C
        assertEquals(69, rast.step(0, 70, -1, Descent.AUTO))
        assertEquals(72, rast.step(0, 70, 1, Descent.AUTO))
        // Nahawand on C: G Ab Bb C coming down
        val nah = ScaleType.MAQAM_NAHAWAND
        assertEquals(listOf(70, 68, 67), listOf(-1, -2, -3).map { nah.step(0, 72, it, Descent.AUTO) })
        assertEquals(listOf(68, 71, 72), listOf(1, 2, 3).map { nah.step(0, 67, it, Descent.AUTO) })
    }

    @Test fun projectChoiceIsSavedAndOldProjectsLoadAsAuto() {
        val p = Project(id = "x", name = "n", scale = ScaleType.MAQAM_RAST)
        assertEquals(Descent.AUTO, p.descent)
        val old = ProjectIo.toJson(p).replace(",\"descent\":\"AUTO\"", "")
        assertFalse(old.contains("descent"))
        assertEquals(p, ProjectIo.fromJson(old))
        val d = p.withDescent(Descent.DESCENDING)
        assertEquals(d, ProjectIo.fromJson(ProjectIo.toJson(d)))
        assertTrue(d.inScale(70) && !d.inScale(71))
        assertEquals(ScaleType.MAQAM_RAST.mask(Descent.AUTO), p.scaleMask())
    }

    @Test fun composerUsesTheDescendingFormOnDescendingLines() {
        fun melodies(descent: Descent) = (1L..30L).flatMap { seed ->
            val c = Composer.compose(ComposeSettings(Genre.ARABIC, Mood.HAPPY, 92, Structure.SHORT, 0, ScaleType.MAQAM_RAST, descent), seed)
            c.parts[Role.MELODY]!!.map { sec -> sec.sortedBy { it.start }.map { it.pitch } }
        }
        val up = melodies(Descent.ASCENDING)
        assertTrue("ascending form: no B-flat", up.flatten().none { Math.floorMod(it, 12) == 10 })
        val auto = melodies(Descent.AUTO)
        var bflat = 0; var fromAbove = 0
        for (line in auto) for (i in 1 until line.size) if (Math.floorMod(line[i], 12) == 10) { bflat++; if (line[i - 1] > line[i]) fromAbove++ }
        assertTrue("auto: B-flat is used", bflat > 10)
        assertTrue("auto: B-flat comes on descending lines ($fromAbove of $bflat)", fromAbove >= bflat * 0.8)
        val upB = auto.sumOf { line -> (1 until line.size).count { Math.floorMod(line[it], 12) == 11 && line[it - 1] < line[it] } }
        assertTrue("auto: B half-flat still used going up", upB > 0)
    }
}
