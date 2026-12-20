package studio.nigun.sound

import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Writes build/sound-demos/r4.spec: the "after" side of docs/audio/r4-ab ([R4DemoSpec]) from this
 * tree's arranger, styles and presets. Rendered by scripts/demos/render_r4.sh next to the frozen
 * v0.1.12 spec (scripts/demos/specs/r4-before.spec).
 */
// Robolectric: the native arranger is loaded in the same (sandbox) class loader as every other engine test
@RunWith(RobolectricTestRunner::class) @Config(sdk = [34])
class R4DemoExportTest {
    @Test fun exportSpec() {
        val f = File("build/sound-demos/r4.spec")
        R4DemoSpec.write(f, before = false, header = "R4 A/B after side (this tree): written by R4DemoExportTest")
        val text = f.readText()
        for (name in listOf("piano", "strings", "drums", "hasidic-wedding", "mizrahi-rast", "takht", "dabke"))
            assertTrue("$name in the spec", text.contains("demo $name "))
        // every band passage has its band (several tracks with notes) and the lead
        text.split("\ndemo ").drop(4).forEach { d -> assertTrue("band + lead: ${d.substringBefore(' ')}", d.split("\ntrack ").size - 1 >= 4) }
    }
}
