package studio.nigun.sound

import java.io.File
import org.junit.Test

/**
 * Writes the before/after demo specs (see SoundDemoSpec) to build/sound-demos/. Rendering and
 * encoding is done by scripts/demos/render_demos.sh with this round's engine and with v0.1.9's.
 */
class SoundDemoExportTest {
    @Test fun exportSpecs() {
        val dir = File("build/sound-demos")
        SoundDemoSpec.write(File(dir, "after.spec"), old = false)
        SoundDemoSpec.write(File(dir, "before.spec"), old = true)
        check(File(dir, "after.spec").length() > 1000)
    }
}
