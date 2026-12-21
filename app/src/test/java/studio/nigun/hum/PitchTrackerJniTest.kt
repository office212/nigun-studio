package studio.nigun.hum

import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import studio.nigun.audio.NativeEngine
import studio.nigun.audio.hum.PitchTrack
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.ln
import kotlin.math.sin

/**
 * The pitch tracker through the app's own path (JNI, the library loaded in the app's process): a plain
 * 220 Hz sine at 48 kHz must read 220 Hz in nearly every frame. Prints every stage per frame (level,
 * voicing = the candidates' summed probability, clarity, chosen f0), so a machine where the tracker
 * breaks shows where. (Added after the CI image moved to Ubuntu 26.04 and the tracker found no pitch
 * there inside the JVM, while the same code passed in the C++ engine tests on that image.)
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class PitchTrackerJniTest {
    @Test fun aSineReadsItsPitchThroughJni() {
        val sr = 48000
        val x = FloatArray(sr) { i -> if (i < sr / 10) 0f else (0.3 * sin(2 * PI * 220.0 * i / sr)).toFloat() }
        val t = PitchTrack.fromNative(NativeEngine.nativeTrackPitch(x, sr, 0.01f))!!
        val sb = StringBuilder("frame | dB | voicing | clarity | f0\n")
        for (i in 0 until t.size step 4) sb.append("%3d | %.1f | %.3f | %.3f | %.2f\n".format(i, t.db[i], t.voicing[i], t.clarity[i], t.f0[i]))
        println(sb)
        val tone = (15 until t.size - 5)
        val good = tone.count { t.f0[it] > 0 && abs(1200 * ln(t.f0[it] / 220.0) / ln(2.0)) < 5 }
        println("voiced and within 5 c of 220 Hz: $good of ${tone.count()}; max voicing ${t.voicing.max()}; NaN f0 ${t.f0.count { it.isNaN() }}, NaN voicing ${t.voicing.count { it.isNaN() }}, NaN dB ${t.db.count { it.isNaN() }}")
        assertTrue("$good of ${tone.count()} frames read 220 Hz", good >= tone.count() * 9 / 10)
    }

    private fun stats(t: PitchTrack?): String = if (t == null) "null track" else
        "frames ${t.size}, voiced ${t.f0.count { it > 0 }}, max voicing ${t.voicing.maxOrNull()}, dB ${t.db.minOrNull()}..${t.db.maxOrNull()}, f0 median ${t.f0.filter { it > 0 }.sorted().let { if (it.isEmpty()) 0f else it[it.size / 2] }}"

    /** The same hum file through the file path (readWav in the engine) and as samples read here. */
    @Test fun theRastHumReadsTheSameThroughTheFileAndAsSamples() {
        val f = generateSequence(java.io.File("").absoluteFile) { it.parentFile }.map { java.io.File(it, "app/src/test/resources/hum/rast-hum-synthetic.wav") }.first { it.exists() }
        val viaFile = PitchTrack.fromNative(NativeEngine.nativeTrackPitchFile(f.absolutePath, 0.01f))
        // 16-bit PCM read here: skip to the data chunk
        val b = f.readBytes(); val bb = java.nio.ByteBuffer.wrap(b).order(java.nio.ByteOrder.LITTLE_ENDIAN)
        var pos = 12; var rate = 0; var ch = 1; var bits = 16; var data = 0; var len = 0
        while (pos + 8 <= b.size) {
            val id = String(b, pos, 4); val sz = bb.getInt(pos + 4)
            if (id == "fmt ") { ch = bb.getShort(pos + 10).toInt(); rate = bb.getInt(pos + 12); bits = bb.getShort(pos + 22).toInt() }
            if (id == "data") { data = pos + 8; len = minOf(sz, b.size - data); break }
            pos += 8 + sz + (sz and 1)
        }
        val n = len / (bits / 8) / ch
        val x = FloatArray(n) { i -> if (bits == 16) bb.getShort(data + i * 2 * ch) / 32768f else bb.getFloat(data + i * 4 * ch) }
        val viaSamples = PitchTrack.fromNative(NativeEngine.nativeTrackPitch(x, rate, 0.01f))
        val msg = "file ${f.length()} bytes, $rate Hz, $ch ch, $bits bit, $n frames | via file: ${stats(viaFile)} | via samples: ${stats(viaSamples)}"
        println(msg)
        assertTrue(msg, (viaFile?.f0?.count { it > 0 } ?: 0) > 100 && (viaSamples?.f0?.count { it > 0 } ?: 0) > 100)
    }
}
