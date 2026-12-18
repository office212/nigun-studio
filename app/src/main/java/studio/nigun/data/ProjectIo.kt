package studio.nigun.data

import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream
import kotlinx.serialization.json.Json
import studio.nigun.instruments.Family
import studio.nigun.instruments.Presets
import studio.nigun.model.Project
import studio.nigun.model.SnapshotEncoder
import studio.nigun.model.TrackType

object ProjectIo {
    val json = Json { ignoreUnknownKeys = true; encodeDefaults = true; prettyPrint = false }

    fun toJson(p: Project): String = json.encodeToString(Project.serializer(), p)
    fun fromJson(s: String): Project {
        val p = json.decodeFromString(Project.serializer(), s)
        require(p.formatVersion <= Project.FORMAT_VERSION) { "Project was made by a newer version (format ${p.formatVersion})" }
        return p
    }

    /**
     * Portable package (.nigun): a zip with project.json and every referenced audio file, so a
     * project moves between phones intact.
     */
    fun writePackage(p: Project, projectDir: File, out: OutputStream) {
        ZipOutputStream(out).use { zip ->
            zip.putNextEntry(ZipEntry("project.json"))
            zip.write(toJson(p).toByteArray(Charsets.UTF_8))
            zip.closeEntry()
            for (s in p.samples) {
                val f = File(projectDir, s.file)
                if (!f.exists()) continue
                zip.putNextEntry(ZipEntry(s.file))
                f.inputStream().use { it.copyTo(zip) }
                zip.closeEntry()
            }
        }
    }

    /** Reads a package into `targetDir` (must be empty). Returns the project (id unchanged). */
    fun readPackage(input: InputStream, targetDir: File): Project {
        targetDir.mkdirs()
        var project: Project? = null
        ZipInputStream(input).use { zip ->
            while (true) {
                val e = zip.nextEntry ?: break
                val name = e.name
                // reject path traversal
                require(!name.contains("..") && !name.startsWith("/")) { "bad entry $name" }
                if (name == "project.json") {
                    project = fromJson(zip.readBytes().toString(Charsets.UTF_8))
                } else if (name.startsWith("audio/") && !e.isDirectory) {
                    val f = File(targetDir, name)
                    f.parentFile?.mkdirs()
                    f.outputStream().use { zip.copyTo(it) }
                }
                zip.closeEntry()
            }
        }
        return project ?: error("project.json missing")
    }

    // ------------------------------------------------------------------ Standard MIDI File
    /** General MIDI program for a preset family, so other software picks a sensible sound. */
    private fun gmProgram(presetId: String?): Int = when (Presets.byId(presetId)?.family) {
        Family.PIANO -> 0; Family.KEYS -> 4; Family.ORGAN -> 16; Family.GUITAR -> 25; Family.BASS -> 33
        Family.STRINGS -> 48; Family.CHOIR -> 52; Family.WIND -> 56; Family.WORLD -> 105; Family.MALLETS -> 11
        Family.LEAD -> 80; Family.PAD -> 88; Family.SYNTH -> 81; else -> 0
    }

    fun writeMidi(p: Project, out: OutputStream) {
        val tracks = ArrayList<ByteArray>()
        // conductor track
        tracks += trackChunk {
            meta(0, 0x58, byteArrayOf(p.timeSigNum.toByte(), Integer.numberOfTrailingZeros(p.timeSigDen).toByte(), 24, 8))
            val mpq = (60_000_000.0 / p.tempo).toInt()
            meta(0, 0x51, byteArrayOf((mpq shr 16).toByte(), (mpq shr 8).toByte(), mpq.toByte()))
            meta(0, 0x03, p.name.toByteArray(Charsets.UTF_8))
        }
        var ch = 0
        for (t in p.tracks) {
            if (t.type == TrackType.AUDIO) continue
            val channel = if (t.type == TrackType.DRUMS) 9 else MELODIC_CHANNELS[ch++ % MELODIC_CHANNELS.size]
            val events = t.clips.flatMap { SnapshotEncoder.expandNotes(it) }.sortedWith(compareBy({ it.tick }, { it.type }))
            tracks += trackChunk {
                meta(0, 0x03, t.name.toByteArray(Charsets.UTF_8))
                if (channel != 9) raw(0, byteArrayOf((0xC0 or channel).toByte(), gmProgram(t.presetId).toByte()))
                var last = 0L
                for (e in events) {
                    val delta = (e.tick - last).coerceAtLeast(0)
                    last = e.tick
                    val status = (if (e.type == SnapshotEncoder.SEQ_ON) 0x90 else 0x80) or channel
                    val vel = if (e.type == SnapshotEncoder.SEQ_ON) (e.velocity * 127).toInt().coerceIn(1, 127) else 0
                    raw(delta, byteArrayOf(status.toByte(), e.note.toByte(), vel.toByte()))
                }
            }
        }
        val header = ByteArrayOutputStream()
        header.write("MThd".toByteArray()); header.write(be32(6)); header.write(be16(1)); header.write(be16(tracks.size))
        header.write(be16(studio.nigun.model.PPQ))
        out.write(header.toByteArray())
        tracks.forEach { out.write(it) }
    }

    private class TrackWriter {
        val buf = ByteArrayOutputStream()
        fun vlq(v: Long) {
            var value = v
            val bytes = ArrayList<Int>()
            bytes += (value and 0x7F).toInt()
            value = value shr 7
            while (value > 0) { bytes += ((value and 0x7F) or 0x80).toInt(); value = value shr 7 }
            bytes.reversed().forEach { buf.write(it) }
        }
        fun meta(delta: Long, type: Int, data: ByteArray) { vlq(delta); buf.write(0xFF); buf.write(type); vlq(data.size.toLong()); buf.write(data) }
        fun raw(delta: Long, data: ByteArray) { vlq(delta); buf.write(data) }
    }

    private fun trackChunk(body: TrackWriter.() -> Unit): ByteArray {
        val w = TrackWriter()
        w.body()
        w.meta(0, 0x2F, ByteArray(0))
        val data = w.buf.toByteArray()
        return "MTrk".toByteArray() + be32(data.size) + data
    }

    private val MELODIC_CHANNELS = (0..15).filter { it != 9 }
    private fun be32(v: Int) = byteArrayOf((v shr 24).toByte(), (v shr 16).toByte(), (v shr 8).toByte(), v.toByte())
    private fun be16(v: Int) = byteArrayOf((v shr 8).toByte(), v.toByte())
}
