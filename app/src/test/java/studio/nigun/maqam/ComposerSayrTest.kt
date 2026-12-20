package studio.nigun.maqam

import org.junit.Assert.assertTrue
import org.junit.Test
import studio.nigun.composer.ComposeSettings
import studio.nigun.composer.Composer
import studio.nigun.composer.Genre
import studio.nigun.composer.Mood
import studio.nigun.composer.Role
import studio.nigun.composer.Structure
import studio.nigun.model.Maqamat
import studio.nigun.model.PPQ
import studio.nigun.model.ScaleType
import studio.nigun.model.ghammazDegree
import studio.nigun.model.passingDegrees

/** Arabic melodies from the composer follow the maqam: sayr stations, emphasis and passing degrees. */
class ComposerSayrTest {
    @Test fun melodiesFollowTheSayr() {
        for (s in listOf(ScaleType.MAQAM_RAST, ScaleType.MAQAM_BAYATI, ScaleType.MAQAM_SABA, ScaleType.MAQAM_SIKAH, ScaleType.MAQAM_HUZAM, ScaleType.MAQAM_IRAQ)) {
            val m = Maqamat.forScale(s)!!
            val passingPcs = Maqamat.passingDegrees(m).map { Math.floorMod(m.tonic + m.ascending[it].semi, 12) }.toSet()
            val gh = Math.floorMod(m.tonic + m.ascending[Maqamat.ghammazDegree(m)].semi, 12)
            var strongPassing = 0; var strong = 0; var weakPassing = 0; var weak = 0; var reachedGh = 0; var sections = 0; var endTonic = 0
            for (seed in 1L..20L) {
                val c = Composer.compose(ComposeSettings(Genre.ARABIC, Mood.CALM, 92, Structure.SHORT, scale = s), seed)
                for (sec in c.parts[Role.MELODY]!!) {
                    if (sec.isEmpty()) continue
                    sections++
                    val long = sec.filter { it.length >= PPQ / 2 }                  // ornaments are short notes
                    long.forEach { n ->
                        val pc = Math.floorMod(n.pitch, 12)
                        if (n.start % PPQ == 0L) { strong++; if (pc in passingPcs) strongPassing++ } else { weak++; if (pc in passingPcs) weakPassing++ }
                    }
                    if (sec.any { Math.floorMod(it.pitch, 12) == gh }) reachedGh++
                    if (Math.floorMod(sec.maxBy { it.start }.pitch - m.tonic, 12) == 0) endTonic++
                }
            }
            val sp = strongPassing.toDouble() / strong; val wp = weakPassing.toDouble() / maxOf(1, weak)
            println(String.format("%s: passing degrees on strong beats %.2f, weak %.2f; ghammaz reached %d/%d; tonic ending %d/%d", m.id, sp, wp, reachedGh, sections, endTonic, sections))
            assertTrue("${m.id}: passing degrees rarely on strong beats ($sp)", sp < 0.12)
            assertTrue("${m.id}: the melody reaches the ghammaz", reachedGh >= sections * 0.8)
            assertTrue("${m.id}: sections close on the tonic", endTonic >= sections * 0.9)
        }
    }
}
