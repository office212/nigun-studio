package studio.nigun

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Test
import studio.nigun.audio.MasterParam
import studio.nigun.audio.TrackParam

/** The Kotlin parameter enums must match the C++ tables exactly: the order is the wire format. */
class ParamTablesTest {
    private fun parse(file: String, macro: String): List<List<String>> {
        val root = generateSequence(File("").absoluteFile) { it.parentFile }.first { File(it, "app/src/main/cpp/engine").exists() }
        val re = Regex("""^\s*$macro\((\w+),\s*([-\d.]+)f,\s*([-\d.]+)f,\s*([-\d.]+)f\)""")
        return File(root, "app/src/main/cpp/engine/$file").readLines().mapNotNull { re.find(it)?.groupValues?.drop(1) }
    }

    @Test fun trackParamsMatchEngine() {
        val c = parse("TrackParams.def", "P")
        assertEquals(c.size, TrackParam.entries.size)
        c.forEachIndexed { i, (name, def, min, max) ->
            val k = TrackParam.entries[i]
            assertEquals("index $i", name, k.name)
            assertEquals(def.toFloat(), k.def, 0f); assertEquals(min.toFloat(), k.min, 0f); assertEquals(max.toFloat(), k.max, 0f)
        }
    }

    @Test fun masterParamsMatchEngine() {
        val c = parse("MasterParams.def", "M")
        assertEquals(c.size, MasterParam.entries.size)
        c.forEachIndexed { i, (name, def, _, _) ->
            assertEquals(name, MasterParam.entries[i].name)
            assertEquals(def.toFloat(), MasterParam.entries[i].def, 0f)
        }
    }
}
