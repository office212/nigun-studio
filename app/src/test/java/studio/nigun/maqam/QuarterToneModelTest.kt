package studio.nigun.maqam

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import studio.nigun.data.ProjectIo
import studio.nigun.model.Project
import studio.nigun.model.QuarterTones
import studio.nigun.model.ScaleType
import studio.nigun.model.quarterKey
import studio.nigun.model.quarterToneOffsets
import studio.nigun.model.quarterToneStates
import studio.nigun.model.scaleKeys
import studio.nigun.model.withQuarterTone
import studio.nigun.model.withQuarterToneOffsets
import studio.nigun.model.withoutQuarterTones
import studio.nigun.ui.perform.Scenes

/** The quarter-tone buttons, the 24-tone keys and the names on the keys (round 5), without the engine. */
class QuarterToneModelTest {
    private val major = Project(id = "t", name = "t", keyRoot = 2, scale = ScaleType.MAJOR)
    private val rast = Project(id = "r", name = "r", keyRoot = 0, scale = ScaleType.MAQAM_RAST)

    @Test fun names() {
        assertEquals("E½♭", QuarterTones.name(4, -45.4f, false))
        assertEquals("E½♭", QuarterTones.name(3, 50f, false))      // E♭ raised a quarter tone reads from the E
        assertEquals("F½♯", QuarterTones.name(6, -50f, false))     // F♯ lowered reads from the F
        assertEquals("מי½♭", QuarterTones.name(4, -50f, true))
        assertEquals("E5½♭", QuarterTones.noteLabel(76, -50f, false))
        assertEquals("E4½♭", QuarterTones.noteLabel(63, 50f, false))
        assertEquals("B♭4", QuarterTones.noteLabel(70, 0f, false))
        // Hijaz's raised flat (+27 c, MaqamWorld) is not a quarter tone
        assertFalse(QuarterTones.isQuarter(27.3f)); assertTrue(QuarterTones.isQuarter(-32.7f))
    }

    @Test fun buttonsInAScaleThatIsNotAMaqam() {
        val p = major.withQuarterTone(4, QuarterTones.HALF_FLAT)
        assertEquals(-50f, p.tuning()[4], 0.01f)
        assertEquals(QuarterTones.HALF_FLAT, p.quarterToneStates()[4])
        assertTrue(p.scaleOffsets.containsKey("MAJOR"))
        // kept per scale: another scale and back
        val back = p.copy(scale = ScaleType.MINOR).copy(scale = ScaleType.MAJOR)
        assertEquals(-50f, back.tuning()[4], 0.01f)
        assertEquals(0f, p.withoutQuarterTones().tuning()[4], 0.01f)
        assertEquals(0f, p.withQuarterTone(4, QuarterTones.NATURAL).tuning()[4], 0.01f)
        assertTrue("natural again leaves no offsets", p.withQuarterTone(4, QuarterTones.NATURAL).scaleOffsets.isEmpty())
    }

    @Test fun buttonsInAMaqamReturnToItsOwnValue() {
        val own = rast.tuning()[4]
        assertTrue("Rast E is a half-flat", own < -30f)
        assertEquals(QuarterTones.HALF_FLAT, rast.quarterToneStates()[4])
        val nat = rast.withQuarterTone(4, QuarterTones.NATURAL)
        assertEquals(0f, nat.tuning()[4], 0.01f)
        val again = nat.withQuarterTone(4, QuarterTones.HALF_FLAT)
        assertEquals("Rast's own E½♭, not -50", own, again.tuning()[4], 0.01f)
        assertTrue(again.maqamOffsets.isEmpty())
    }

    @Test fun sceneOffsetsRoundTrip() {
        val p = major.withQuarterTone(4, QuarterTones.HALF_FLAT).withQuarterTone(11, QuarterTones.HALF_FLAT)
        val o = p.quarterToneOffsets()!!
        val fresh = major.withQuarterToneOffsets(o)
        assertEquals(-50f, fresh.tuning()[4], 0.01f); assertEquals(-50f, fresh.tuning()[11], 0.01f)
        assertNull(major.quarterToneOffsets())
        assertEquals(major, major.withQuarterToneOffsets(null))
    }

    @Test fun twentyFourToneKeys() {
        val m = major.copy(keyRoot = 0)
        assertEquals(studio.nigun.model.QuarterKey(64, -50f, true), m.quarterKey(2 * 64 - 1))      // E½♭: E lowered
        assertEquals(studio.nigun.model.QuarterKey(60, 50f, true), m.quarterKey(2 * 60 + 1))       // C½♯: C raised
        assertEquals(studio.nigun.model.QuarterKey(65, 0f, false), m.quarterKey(2 * 65))           // F
        val k = rast.quarterKey(2 * 64 - 1)
        assertEquals(64, k.note); assertFalse("Rast already plays its E½♭", k.retune); assertEquals(rast.tuning()[4], k.cents, 0.01f)
        assertTrue("E natural in Rast retunes E", rast.quarterKey(2 * 64).retune)
    }

    @Test fun maqamKeyboardHasOnlyTheMaqamsNotes() {
        val keys = rast.scaleKeys(60, 72)
        assertEquals(listOf(60, 62, 64, 65, 67, 69, 70, 71, 72), keys.map { it.note })   // B♭ is Rast's descending form
        assertTrue(keys.first { it.note == 60 }.tonic)
        assertTrue(keys.first { it.note == 67 }.ghammaz)
        assertTrue(keys.first { it.note == 70 }.descentOnly)
    }

    @Test fun olderFilesStillLoad() {
        val p = ProjectIo.json.decodeFromString(Project.serializer(), """{"id":"x","name":"old"}""")
        assertTrue(p.scaleOffsets.isEmpty())
        val sc = Scenes.decode("""[{"id":"u.1","nameEn":"a","nameHe":"a","presetId":"piano.grand"}]""")
        assertNull(sc.single().quarterTones)
        val withQt = Scenes.decode(Scenes.encode(listOf(sc.single().copy(quarterTones = List(12) { if (it == 2) -50f else 0f }))))
        assertEquals(-50f, withQt.single().quarterTones!![2], 0f)
    }
}
