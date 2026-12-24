package studio.nigun.data

import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileNotFoundException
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

/** Puts [text] in as [name]. */
internal fun ZipOutputStream.putText(name: String, text: String) {
    putNextEntry(ZipEntry(name))
    write(text.toByteArray(Charsets.UTF_8))
    closeEntry()
}

/** Puts the file [f] in as [name]. One that was deleted in the meantime is left out; one that is there but can't be opened throws. */
internal fun ZipOutputStream.putFile(name: String, f: File) {
    val data = try { f.inputStream() } catch (e: FileNotFoundException) { if (f.exists()) throw e; return }
    data.use { putNextEntry(ZipEntry(name)); it.copyTo(this); closeEntry() }
}

object ProjectIo {
    val json = Json { ignoreUnknownKeys = true; encodeDefaults = true; prettyPrint = false }

    fun toJson(p: Project): String = json.encodeToString(Project.serializer(), p)
    fun fromJson(s: String): Project {
        val p = json.decodeFromString(Project.serializer(), s)
        require(p.formatVersion <= Project.FORMAT_VERSION) { "Project was made by a newer version (format ${p.formatVersion})" }
        return p
    }

    /**
     * Portable package (.nigun): a zip with project.json, every referenced audio file and the instruments the
     * player built that the project plays (instruments/<uid>.nsp + .json), so a project moves between phones
     * intact. ProjectBackup.import reads it; apps from before built instruments skip that folder.
     */
    fun writePackage(p: Project, projectDir: File, out: OutputStream) {
        ZipOutputStream(out).use { zip ->
            zip.putText("project.json", toJson(p))
            for (name in p.samples.map { it.file }.distinct()) if (ProjectBackup.safe(name)) zip.putFile(name, File(projectDir, name))
            for (f in studio.nigun.audio.sampler.UserInstruments.filesFor(p.tracks.map { it.presetId }, File(projectDir, "instruments"))) zip.putFile("instruments/" + f.name, f)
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
        // Quarter tones and every other tuning: MIDI notes are 12-tone, so a note whose pitch class is tuned
        // off equal temperament plays on a channel whose pitch bend is set to that offset (bend range +-2
        // semitones, RPN 0, on every channel: -50 cents = 8192 - 2048; any cents value, never rounded to a
        // grid). Channels are shared out over the whole song in time order: a note takes a channel of its
        // track already bent to its offset, else an idle one of its track (re-bent before the note), else a
        // new one; only when all 15 melodic channels are busy does it borrow one of another track (right
        // pitch, possibly the other track's program).
        val tuning = p.tuning()
        class Ch(val ch: Int) { var program = -1; var bend = Float.NaN; var sounding = 0; var owner = -1 }
        val chans = MELODIC_CHANNELS.map { Ch(it) }
        data class Ev(val track: Int, val tick: Long, val on: Boolean, val note: Int, val vel: Float, val cents: Float, val program: Int)
        val perTrack = HashMap<Int, ArrayList<Pair<Long, ByteArray>>>()
        val names = ArrayList<Pair<Int, String>>()
        val all = ArrayList<Ev>()
        p.tracks.forEachIndexed { ti, t ->
            if (t.type == TrackType.AUDIO) return@forEachIndexed
            names += ti to t.name
            perTrack[ti] = ArrayList()
            val drums = t.type == TrackType.DRUMS
            val tuned = !drums && t.param(studio.nigun.audio.TrackParam.TUNED) > 0.5f
            val prog = if (drums) -1 else gmProgram(t.presetId)
            for (e in t.clips.flatMap { SnapshotEncoder.expandNotes(it) })
                all += Ev(ti, e.tick, e.type == SnapshotEncoder.SEQ_ON, e.note, e.velocity, if (tuned) tuning[Math.floorMod(e.note, 12)] else 0f, prog)
        }
        all.sortWith(compareBy<Ev>({ it.tick }, { if (it.on) 1 else 0 }))
        val held = HashMap<Pair<Int, Int>, ArrayDeque<Ch?>>()   // (track, note) -> channels of its sounding notes (null = drums)
        fun emit(ev: Ev, bytes: ByteArray) { perTrack.getValue(ev.track) += ev.tick to bytes }
        fun setup(ev: Ev, c: Ch) {
            if (c.program != ev.program) { emit(ev, byteArrayOf((0xC0 or c.ch).toByte(), ev.program.toByte())); c.program = ev.program }
            if (c.bend.isNaN()) {
                emit(ev, byteArrayOf((0xB0 or c.ch).toByte(), 101, 0)); emit(ev, byteArrayOf((0xB0 or c.ch).toByte(), 100, 0))
                emit(ev, byteArrayOf((0xB0 or c.ch).toByte(), 6, 2)); emit(ev, byteArrayOf((0xB0 or c.ch).toByte(), 38, 0))
                emit(ev, byteArrayOf((0xB0 or c.ch).toByte(), 101, 127)); emit(ev, byteArrayOf((0xB0 or c.ch).toByte(), 100, 127))
            }
            if (c.bend != ev.cents) {
                val bend = Math.round(8192 + ev.cents / 200f * 8192f).coerceIn(0, 16383)
                emit(ev, byteArrayOf((0xE0 or c.ch).toByte(), (bend and 0x7F).toByte(), (bend shr 7).toByte()))
                c.bend = ev.cents
            }
            c.owner = ev.track
        }
        for (ev in all) {
            if (ev.program < 0) {   // drums: channel 10, never bent
                val st = if (ev.on) 0x99 else 0x89
                emit(ev, byteArrayOf(st.toByte(), ev.note.toByte(), if (ev.on) (ev.vel * 127).toInt().coerceIn(1, 127).toByte() else 0))
                continue
            }
            val key = ev.track to ev.note
            if (!ev.on) {
                val c = held[key]?.removeFirstOrNull() ?: continue
                c.sounding--
                emit(ev, byteArrayOf((0x80 or c.ch).toByte(), ev.note.toByte(), 0))
                continue
            }
            val mine = chans.filter { it.owner == ev.track }
            val c = mine.firstOrNull { it.bend == ev.cents && it.program == ev.program }
                ?: chans.firstOrNull { it.owner < 0 }
                ?: mine.firstOrNull { it.sounding == 0 }
                ?: chans.firstOrNull { it.sounding == 0 && it.bend == ev.cents }
                ?: chans.firstOrNull { it.sounding == 0 }
                ?: chans.firstOrNull { it.bend == ev.cents }
                ?: chans.minBy { it.sounding }
            setup(ev, c)
            c.sounding++
            held.getOrPut(key) { ArrayDeque() }.addLast(c)
            emit(ev, byteArrayOf((0x90 or c.ch).toByte(), ev.note.toByte(), (ev.vel * 127).toInt().coerceIn(1, 127).toByte()))
        }
        for ((ti, name) in names) {
            tracks += trackChunk {
                meta(0, 0x03, name.toByteArray(Charsets.UTF_8))
                var last = 0L
                for ((tick, bytes) in perTrack.getValue(ti)) { raw((tick - last).coerceAtLeast(0), bytes); last = tick }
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
