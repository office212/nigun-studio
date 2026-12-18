package studio.nigun.export

import java.io.File
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Plain-JVM WAV helpers (no Android types, so they are unit tested on the build machine).
 * The canonical 44-byte header: RIFF / WAVE / "fmt " (16 bytes) / "data".
 */
object WavFormat {
    const val HEADER_BYTES = 44
    const val FORMAT_PCM = 1
    const val FORMAT_FLOAT = 3

    data class Info(val sampleRate: Int, val channels: Int, val bits: Int, val format: Int, val dataBytes: Long, val dataOffset: Long) {
        val frames: Long get() = if (channels <= 0 || bits < 8) 0 else dataBytes / (channels * (bits / 8))
        val seconds: Double get() = if (sampleRate <= 0) 0.0 else frames.toDouble() / sampleRate
    }

    /** Builds a header for `dataBytes` bytes of audio. 32-bit means IEEE float, 8/16/24 mean PCM. */
    fun header(sampleRate: Int, channels: Int, bits: Int, dataBytes: Long): ByteArray {
        require(channels in 1..8) { "channels $channels" }
        require(bits == 8 || bits == 16 || bits == 24 || bits == 32) { "bits $bits" }
        val data = dataBytes.coerceIn(0, 0xFFFF_FFFFL - 36)
        val blockAlign = channels * bits / 8
        return ByteBuffer.allocate(HEADER_BYTES).order(ByteOrder.LITTLE_ENDIAN).apply {
            put("RIFF".toByteArray(Charsets.US_ASCII)); putInt((36 + data).toInt())
            put("WAVE".toByteArray(Charsets.US_ASCII))
            put("fmt ".toByteArray(Charsets.US_ASCII)); putInt(16)
            putShort((if (bits == 32) FORMAT_FLOAT else FORMAT_PCM).toShort())
            putShort(channels.toShort()); putInt(sampleRate); putInt(sampleRate * blockAlign)
            putShort(blockAlign.toShort()); putShort(bits.toShort())
            put("data".toByteArray(Charsets.US_ASCII)); putInt(data.toInt())
        }.array()
    }

    /** Reads the format and data chunk of a WAV file (skips unknown chunks such as LIST). */
    fun read(file: File): Info? = runCatching {
        RandomAccessFile(file, "r").use { f ->
            val b4 = ByteArray(4)
            fun tag(): String { f.readFully(b4); return String(b4, Charsets.US_ASCII) }
            fun u32(): Long { f.readFully(b4); return ByteBuffer.wrap(b4).order(ByteOrder.LITTLE_ENDIAN).int.toLong() and 0xFFFF_FFFFL }
            if (tag() != "RIFF") return null
            u32()
            if (tag() != "WAVE") return null
            var rate = 0; var ch = 0; var bits = 0; var fmt = 0
            while (f.filePointer + 8 <= f.length()) {
                val id = tag(); val size = u32()
                val start = f.filePointer
                if (id == "fmt ") {
                    val bb = ByteArray(minOf(size, 40L).toInt()).also { f.readFully(it) }
                    val buf = ByteBuffer.wrap(bb).order(ByteOrder.LITTLE_ENDIAN)
                    fmt = buf.getShort(0).toInt() and 0xFFFF; ch = buf.getShort(2).toInt(); rate = buf.getInt(4); bits = buf.getShort(14).toInt()
                    if (fmt == 0xFFFE && bb.size >= 26) fmt = buf.getShort(24).toInt() and 0xFFFF
                } else if (id == "data") {
                    val avail = f.length() - start
                    val data = if (size == 0L || size > avail) avail else size
                    return Info(rate, ch, bits, fmt, data, start)
                }
                f.seek(start + size + (size and 1))
            }
            null
        }
    }.getOrNull()

    /** Rewrites the size fields after the data was written in a stream of unknown length. */
    fun patchSizes(file: File) {
        RandomAccessFile(file, "rw").use { f ->
            val data = f.length() - HEADER_BYTES
            val bb = ByteBuffer.allocate(4).order(ByteOrder.LITTLE_ENDIAN)
            f.seek(4); f.write(bb.putInt(0, (36 + data).toInt()).array())
            f.seek(40); f.write(bb.putInt(0, data.toInt()).array())
        }
    }
}

/** File names for exports: safe on every file system, readable in Hebrew and English. */
object ExportNames {
    private val illegal = Regex("[\\\\/:*?\"<>|\\p{Cntrl}]")

    fun safe(name: String, fallback: String = "Nigun"): String {
        val s = name.replace(illegal, "_").trim().trim('.').replace(Regex("\\s+"), " ")
        return (s.ifEmpty { fallback }).take(80)
    }

    /**
     * One WAV per track: "01 Piano.wav", "02 Bass.wav"... in track order; duplicate names stay
     * unique because of the number, and the number keeps the arrangement order in a file browser.
     */
    fun stems(trackNames: List<String>): List<String> {
        val width = maxOf(2, trackNames.size.toString().length)
        return trackNames.mapIndexed { i, n -> "${(i + 1).toString().padStart(width, '0')} ${safe(n, "Track")}.wav" }
    }
}
