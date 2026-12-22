package studio.nigun.sound

import java.io.File
import org.junit.Test

/**
 * Writes round 7's probe and A/B specs (R7ProbeSpec) to build/sound-r7/, for scripts/demos/render_ab_r7.sh
 * and scripts/demos/r7audit.py (the same measurements as SoundQualityR7Test, offline, on any engine build).
 */
class R7SpecExportTest {
    @Test fun exportSpecs() {
        val dir = File("build/sound-r7")
        R7ProbeSpec.writeProbes(File(dir, "probes.spec"))
        R7ProbeSpec.writeAb(File(dir, "ab.spec"))
        R7ProbeSpec.writeBowStart(File(dir, "bowstart.spec"))
        R7ProbeSpec.writeRange(File(dir, "range.spec"))
        // second pass A/B: the bowed presets and the ouds (their parameters are v0.1.32's but for GAIN, which the loudness match removes)
        R7ProbeSpec.writeAb(File(dir, "ab2.spec"), R7ProbeSpec.bowedPresets + R7ProbeSpec.ouds)
        R7ProbeSpec.writeProbes(File(dir, "bowed-probes.spec"), R7ProbeSpec.bowedPresets)
        check(File(dir, "ab.spec").length() > 1000)
    }
}
