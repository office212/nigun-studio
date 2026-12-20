package studio.nigun.rhythm

import org.junit.Assert.assertTrue
import org.junit.Test
import studio.nigun.sound.RhythmLibraryPatterns

/**
 * Round 5: how many truly different core patterns the library has, and no two rhythms that are
 * meant to be different play the very same Main A (same notes on the same steps). The full count is
 * in docs/STYLE_SIMILARITY.md (StyleDistinctnessTest writes it).
 */
class RhythmLibraryPatternTest {
    @Test fun noRhythmIsACopyOfAnother() {
        val res = RhythmLibraryPatterns.analyse(RhythmLibrary.all)
        println("rhythms ${res.total}; exact copies ${res.exact.sumOf { it.size - 1 }}; distinct by sound class ${res.distinctByClass}; " +
            "distinct skeletons ${res.skeletons}; pairs >= 90 % ${res.near.size}")
        res.byClass.forEach { g -> println("  same by class: " + g.joinToString { it.id }) }
        res.near.sortedByDescending { it.third }.forEach { (a, b, s) -> println(String.format("  near %-22s %-22s %.2f", a.id, b.id, s)) }
        assertTrue("rhythms with exactly the same Main A: " + res.exact.joinToString("; ") { g -> g.joinToString(" = ") { it.id } }, res.exact.isEmpty())
        assertTrue("rhythms with the same pattern by sound class: " + res.byClass.joinToString("; ") { g -> g.joinToString(" = ") { it.id } }, res.byClass.isEmpty())
    }
}
