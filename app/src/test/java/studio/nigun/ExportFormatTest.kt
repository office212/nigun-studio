package studio.nigun

import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.file.Files
import org.junit.Assert.*
import org.junit.Test
import studio.nigun.export.ExportNames
import studio.nigun.export.WavFormat
import studio.nigun.midi.MidiParser
import studio.nigun.midi.MidiSink
import studio.nigun.ui.screens.EqCurve
import studio.nigun.ui.screens.TapStats

class ExportFormatTest {
    private fun le32(b: ByteArray, at: Int) = ByteBuffer.wrap(b, at, 4).order(ByteOrder.LITTLE_ENDIAN).int
    private fun le16(b: ByteArray, at: Int) = ByteBuffer.wrap(b, at, 2).order(ByteOrder.LITTLE_ENDIAN).short.toInt()

    @Test fun wavHeaderIsCanonical() {
        val frames = 48000L * 3
        val h = WavFormat.header(48000, 2, 24, frames * 2 * 3)
        assertEquals(44, h.size)
        assertEquals("RIFF", String(h, 0, 4)); assertEquals("WAVE", String(h, 8, 4))
        assertEquals("fmt ", String(h, 12, 4)); assertEquals(16, le32(h, 16))
        assertEquals(1, le16(h, 20))                 // PCM
        assertEquals(2, le16(h, 22)); assertEquals(48000, le32(h, 24))
        assertEquals(48000 * 6, le32(h, 28))         // byte rate
        assertEquals(6, le16(h, 32)); assertEquals(24, le16(h, 34))
        assertEquals("data", String(h, 36, 4)); assertEquals((frames * 6).toInt(), le32(h, 40))
        assertEquals(36 + (frames * 6).toInt(), le32(h, 4))
        // 32 bit is IEEE float
        assertEquals(3, le16(WavFormat.header(44100, 1, 32, 0), 20))
    }

    @Test fun wavWrittenInStreamIsPatchedAndReadBack() {
        val f = Files.createTempFile("nigun", ".wav").toFile()
        f.outputStream().use { o ->
            o.write(WavFormat.header(44100, 2, 16, 0))          // size unknown while streaming
            o.write(ByteArray(44100 * 4 * 2))                      // 2 s of silence
        }
        WavFormat.patchSizes(f)
        val info = WavFormat.read(f)!!
        assertEquals(44100, info.sampleRate); assertEquals(2, info.channels); assertEquals(16, info.bits)
        assertEquals(88200L, info.frames)
        assertEquals(2.0, info.seconds, 1e-9)
        assertEquals(44L, info.dataOffset)
        f.delete()
    }

    @Test fun readerSkipsUnknownChunks() {
        val f = Files.createTempFile("nigun", ".wav").toFile()
        val pcm = ByteArray(480 * 2)
        val fmt = WavFormat.header(48000, 1, 16, pcm.size.toLong()).copyOfRange(12, 36)
        val list = "LIST".toByteArray() + ByteBuffer.allocate(4).order(ByteOrder.LITTLE_ENDIAN).putInt(5).array() + ByteArray(6)  // odd size + pad
        val data = "data".toByteArray() + ByteBuffer.allocate(4).order(ByteOrder.LITTLE_ENDIAN).putInt(pcm.size).array() + pcm
        f.writeBytes("RIFF".toByteArray() + ByteArray(4) + "WAVE".toByteArray() + fmt + list + data)
        val info = WavFormat.read(f)!!
        assertEquals(480L, info.frames)
        assertNull(WavFormat.read(File(f.parentFile, "missing-${System.nanoTime()}.wav")))
        f.delete()
    }

    @Test fun stemNamesAreOrderedUniqueAndSafe() {
        val names = ExportNames.stems(listOf("Piano", "Bass/Sub", "Piano", "תופים", "  ", "a:b*c?"))
        assertEquals(listOf("01 Piano.wav", "02 Bass_Sub.wav", "03 Piano.wav", "04 תופים.wav", "05 Track.wav", "06 a_b_c_.wav"), names)
        assertEquals(names.size, names.toSet().size)
        val many = ExportNames.stems(List(120) { "T" })
        assertEquals("001 T.wav", many.first()); assertEquals("120 T.wav", many.last())
        names.forEach { n -> assertFalse(n.any { it in "\\/:*?\"<>|" }) }
    }

    @Test fun safeNameTrimsAndFallsBack() {
        assertEquals("My song", ExportNames.safe("  My   song. "))
        assertEquals("Nigun", ExportNames.safe("..."))
        assertEquals(80, ExportNames.safe("x".repeat(200)).length)
    }
}

class MidiParserTest {
    private class Rec : MidiSink {
        val log = ArrayList<String>()
        override fun noteOn(note: Int, velocity: Float) { log += "on $note ${(velocity * 127).toInt()}" }
        override fun noteOff(note: Int) { log += "off $note" }
        override fun bend(semitones: Float) { log += "bend ${"%.2f".format(semitones)}" }
        override fun mod(v: Float) { log += "mod ${(v * 127).toInt()}" }
        override fun sustain(on: Boolean) { log += "sus $on" }
        override fun expression(v: Float) { log += "expr ${"%.2f".format(v)}" }
    }
    private fun feed(vararg b: Int): List<String> {
        val r = Rec(); val p = MidiParser(r)
        val bytes = ByteArray(b.size) { b[it].toByte() }
        p.feed(bytes, 0, bytes.size)
        return r.log
    }

    @Test fun notesWithRunningStatusAndVelocityZeroOff() {
        assertEquals(listOf("on 60 100", "on 64 90", "off 60", "off 64"), feed(0x90, 60, 100, 64, 90, 60, 0, 0x80, 64, 0))
    }
    @Test fun realtimeBytesAndSysexAreIgnored() {
        assertEquals(listOf("on 60 100"), feed(0xF0, 0x7E, 0x01, 0xF7, 0x91, 0xF8, 60, 0xFE, 100))
    }
    @Test fun controllersAndBend() {
        assertEquals(listOf("bend 0.00", "bend 2.00", "bend -2.00", "mod 127", "sus true", "sus false", "expr 1.00", "expr 0.50"),
            feed(0xE0, 0, 64, 0xE0, 0x7F, 0x7F, 0xE0, 0, 0, 0xB0, 1, 127, 64, 100, 64, 10, 7, 127, 11, 64))
    }
    @Test fun programChangeTakesOneByteAndDoesNotDesync() {
        assertEquals(listOf("on 62 80"), feed(0xC0, 5, 0x90, 62, 80))
    }
}

class EqAndTapMathTest {
    @Test fun flatEqIsFlat() {
        val b = EqCurve.bands(100f, 0f, 500f, 0f, 1f, 2500f, 0f, 1f, 8000f, 0f)
        for (f in listOf(30.0, 200.0, 1000.0, 5000.0, 15000.0)) assertEquals(0.0, EqCurve.responseDb(b, f), 1e-6)
    }
    @Test fun peakBandReachesItsGainAtItsFrequency() {
        val b = EqCurve.bands(100f, 0f, 1000f, 6f, 1.4f, 2500f, 0f, 1f, 8000f, 0f)
        assertEquals(6.0, EqCurve.responseDb(b, 1000.0), 0.05)
        assertTrue(EqCurve.responseDb(b, 100.0) < 0.5)
    }
    @Test fun shelvesReachTheirGainFarFromTheCorner() {
        val b = EqCurve.bands(200f, -9f, 500f, 0f, 1f, 2500f, 0f, 1f, 4000f, 5f)
        assertEquals(-9.0, EqCurve.responseDb(b, 25.0), 0.4)
        assertEquals(5.0, EqCurve.responseDb(b, 18000.0), 0.4)
    }
    @Test fun tapStatsUseTheNearestClick() {
        val clicks = List(16) { 1000.0 + it * 600.0 }
        val taps = clicks.map { it + 120.0 } + listOf(5000.0 + 330.0)  // the last one is between clicks: still matched
        val off = TapStats.offsets(clicks, taps)
        assertEquals(17, off.size)
        assertEquals(120.0, TapStats.median(off), 1e-9)
        assertEquals(0.0, TapStats.spread(off.take(16)), 1e-9)
    }
}

/** Measured contrast of the extra pairs used by the mixer, effects, export and settings screens. */
class MixScreensContrastTest {
    private val panelTop = 0xFF1F2226; private val masterStrip = 0xFF2A2620; private val well = 0xFF0B0C0E
    private fun check(fg: Long, bg: Long, min: Double) =
        assertTrue("${java.lang.Long.toHexString(fg)} on ${java.lang.Long.toHexString(bg)}", studio.nigun.ui.theme.Palette.contrast(fg, bg) >= min)

    @Test fun textOnPanelsMasterStripAndGraphs() {
        val P = studio.nigun.ui.theme.Palette
        for (bg in listOf(panelTop, masterStrip, well, P.SURFACE_3)) {
            check(P.TEXT, bg, 7.0); check(P.TEXT_2, bg, 4.5); check(P.BRASS, bg, 4.5)
            check(P.SAGE, bg, 4.5); check(P.WARN, bg, 4.5); check(P.RECORD, bg, 4.5)
        }
        // active EQ band buttons: dark label on the band colour
        for (c in listOf(0xFFD9824B, 0xFFE8C547, 0xFF6FC98F, 0xFF4FB3A9)) check(P.BG, c, 4.5)
    }
}
