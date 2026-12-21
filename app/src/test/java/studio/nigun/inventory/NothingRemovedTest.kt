package studio.nigun.inventory

import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import studio.nigun.Screen
import studio.nigun.arranger.StyleLibrary
import studio.nigun.instruments.Presets
import studio.nigun.model.Maqamat
import studio.nigun.model.ScaleType
import studio.nigun.rhythm.RhythmLibrary
import java.io.File

/**
 * "Everything that exists still exists": the ids of every built-in instrument preset, band style,
 * rhythm, maqam, scale and screen of the last release (v0.1.19, listed in
 * src/test/resources/inventory/v0.1.19.txt, made by this test on that release's code) are all still
 * here. Saved projects refer to these ids; a missing one would be a lost sound or a lost song setting.
 * Run with the environment variable INVENTORY_DUMP=<file> to write the current list.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class NothingRemovedTest {
    private fun current(): List<String> =
        Presets.all.map { "preset ${it.id}" } +
        StyleLibrary.all.map { "style ${it.id}" } +
        RhythmLibrary.all.map { "rhythm ${it.id}" } +
        Maqamat.all.map { "maqam ${it.id}" } +
        ScaleType.entries.map { "scale ${it.name}" } +
        Screen.entries.map { "screen ${it.name}" }

    @Test fun everythingOfTheLastReleaseIsStillHere() {
        val now = current().toSortedSet()
        System.getenv("INVENTORY_DUMP")?.let { File(it).writeText(now.joinToString("\n") + "\n") }
        val old = javaClass.classLoader!!.getResourceAsStream("inventory/v0.1.19.txt")?.bufferedReader()?.readLines()?.filter { it.isNotBlank() }
            ?: return println("no inventory file (dump run)")
        val missing = old.filter { it !in now }
        val byKind = now.groupBy { it.substringBefore(' ') }.mapValues { it.value.size }
        val oldByKind = old.groupBy { it.substringBefore(' ') }.mapValues { it.value.size }
        println("v0.1.19: $oldByKind\nnow:     $byKind\nmissing: ${missing.size}")
        assertTrue("missing since v0.1.19:\n" + missing.joinToString("\n"), missing.isEmpty())
    }
}
