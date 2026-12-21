package studio.nigun.data

import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.nio.channels.FileChannel
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.nio.file.StandardOpenOption
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import studio.nigun.model.Clip
import studio.nigun.model.ClipKind
import studio.nigun.model.PPQ
import studio.nigun.model.Project
import studio.nigun.model.SampleRef
import studio.nigun.model.newId

data class ProjectSummary(val id: String, val name: String, val modifiedAt: Long, val tracks: Int, val tempo: Float, val bars: Int)

/** A recording in progress. Written before capture starts so a crash or power loss can be recovered. */
@Serializable
data class RecordingMarker(val file: String, val trackId: String, val startTick: Long, val sampleId: Int, val latencyFrames: Long)

/** The project on disk was written by a newer version of the app: it is never read as something else or saved over. */
class NewerFormatException(val format: Int) : IOException("Project was made by a newer version (format $format)")

/**
 * Projects live in filesDir/projects/<id>/project.json with their audio in audio/ and their version
 * history in versions/ ([ProjectHistory]).
 *
 * Saving is atomic: the new state goes to project.json.tmp (written whole and fsynced), the current file
 * is renamed to project.json.bak, then the temp file is renamed to project.json. At every instant one of
 * project.json, project.json.tmp (complete) or project.json.bak holds a whole project, and [open] reads
 * them in that order, then the newest version snapshot: a project is never opened empty or half.
 *
 * Nothing here deletes a song: only [delete] (the user's own Delete) removes a project folder, history
 * pruning removes old snapshot files only, and audio files are never removed automatically.
 */
class ProjectRepository(private val root: File, private val clock: () -> Long = System::currentTimeMillis) {
    init { root.mkdirs() }

    val history = ProjectHistory(this, clock)

    /** Where the project last opened came from (not [Source.MAIN] = something was recovered). */
    enum class Source { MAIN, PENDING, BACKUP, VERSION }
    class Opened(val project: Project, val source: Source, val version: String? = null)

    fun dir(id: String) = File(root, id)
    fun audioDir(id: String) = File(dir(id), "audio").apply { mkdirs() }
    internal fun rootDir() = root

    /** Project folders (hidden folders, such as an import being unpacked, are not projects). */
    private fun projectDirs() = root.listFiles()?.filter { it.isDirectory && !it.name.startsWith(".") } ?: emptyList()

    fun list(): List<ProjectSummary> = projectDirs().mapNotNull { d ->
        runCatching {
            val p = load(d.name)
            ProjectSummary(p.id, p.name, p.modifiedAt, p.tracks.size, p.tempo, (p.contentEnd() / p.barTicks).toInt())
        }.getOrNull()
    }.sortedByDescending { it.modifiedAt }

    fun ids(): List<String> = projectDirs().map { it.name }

    fun exists(id: String) = File(dir(id), "project.json").exists() || File(dir(id), "project.json.bak").exists() ||
        File(dir(id), "project.json.tmp").exists()

    // ------------------------------------------------------------------ reading
    /** What the project's newest whole state is; reads only, repairs nothing. */
    fun load(id: String): Project = read(id).project

    private fun read(id: String): Opened {
        val d = dir(id)
        val main = File(d, "project.json")
        var first: Throwable? = null
        // a file from a newer app is never replaced by an older state: refuse to open instead
        main.takeIf { it.exists() }?.let { f ->
            runCatching { return Opened(parse(id, f.readText()), Source.MAIN) }.onFailure { e ->
                if (e is NewerFormatException) throw e
                first = e
            }
        }
        for ((name, src) in listOf("project.json.tmp" to Source.PENDING, "project.json.bak" to Source.BACKUP)) {
            val f = File(d, name)
            if (f.exists()) runCatching { return Opened(parse(id, f.readText()), src) }.onFailure { if (it is NewerFormatException) throw it; first = first ?: it }
        }
        for (v in history.files(id)) {
            runCatching { return Opened(parse(id, v.readText()).copy(id = id), Source.VERSION, v.name) }
        }
        throw first ?: IOException("no project in $id")
    }

    /** Parses and remembers what this app does not understand in the file (fields of a newer app), to write them back. */
    private fun parse(id: String, text: String): Project {
        val obj = ProjectIo.json.parseToJsonElement(text).jsonObject
        val fmt = obj["formatVersion"]?.jsonPrimitive?.int ?: 1
        if (fmt > Project.FORMAT_VERSION) throw NewerFormatException(fmt)
        val p = ProjectIo.fromJson(text)
        synchronized(extras) { extras[id] = obj.filterKeys { it !in knownKeys } }
        return p
    }

    /**
     * Opens a project for editing. When the main file was damaged, the newest whole state is written back as
     * project.json at once (the damaged file is kept in versions/ as *.broken, never deleted) and the
     * caller is told where it came from.
     */
    @Synchronized
    fun open(id: String): Opened {
        val o = read(id)
        if (o.source != Source.MAIN) {
            val d = dir(id)
            val main = File(d, "project.json")
            if (main.exists() && main.length() > 0) runCatching {
                var n = 0
                while (File(history.dir(id), "${clock()}-$n.broken").exists()) n++
                main.copyTo(File(history.dir(id), "${clock()}-$n.broken"), overwrite = false)
            }
            writeAtomic(main, encode(o.project))
            File(d, "project.json.tmp").takeIf { it.exists() && o.source == Source.PENDING }?.delete()
        }
        lastSaved[id] = o.project
        return o
    }

    // ------------------------------------------------------------------ writing
    private val extras = HashMap<String, Map<String, JsonElement>>()
    private val lastSaved = HashMap<String, Project>()

    /** Test hooks: simulate the process dying after [crashAfterBytes] bytes of the temp file, or between the two renames. */
    internal var crashAfterBytes: Long = -1
    internal var crashBetweenRenames = false

    private fun encode(p: Project): String {
        val extra = synchronized(extras) { extras[p.id] }
        if (extra.isNullOrEmpty()) return ProjectIo.toJson(p)
        val obj = ProjectIo.json.encodeToJsonElement(Project.serializer(), p).jsonObject
        return JsonObject(obj + extra.filterKeys { it !in obj }).toString()
    }

    @Synchronized
    fun save(p: Project) {
        val d = dir(p.id).apply { mkdirs() }
        val cur = File(d, "project.json")
        // never overwrite a project a newer version of the app wrote (its fields would be lost)
        if (cur.exists() && !lastSaved.containsKey(p.id)) {
            val fmt = runCatching { ProjectIo.json.parseToJsonElement(cur.readText()).jsonObject["formatVersion"]?.jsonPrimitive?.int }.getOrNull()
            if (fmt != null && fmt > Project.FORMAT_VERSION) throw NewerFormatException(fmt)
            if (!synchronized(extras) { extras.containsKey(p.id) }) runCatching { parse(p.id, cur.readText()) }
        }
        val prev = lastSaved[p.id]
        val tmp = File(d, "project.json.tmp")
        writeFully(tmp, encode(p).toByteArray(Charsets.UTF_8))
        if (cur.exists()) Files.move(cur.toPath(), File(d, "project.json.bak").toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
        if (crashBetweenRenames) throw IOException("simulated crash between renames")
        Files.move(tmp.toPath(), cur.toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
        syncDir(d)
        lastSaved[p.id] = p
        runCatching { history.afterSave(prev, p) }
    }

    private fun writeFully(f: File, bytes: ByteArray) {
        FileOutputStream(f).use { out ->
            if (crashAfterBytes in 0 until bytes.size) {
                out.write(bytes, 0, crashAfterBytes.toInt()); out.flush()
                throw IOException("simulated crash after $crashAfterBytes bytes")
            }
            out.write(bytes)
            out.flush()
            out.fd.sync()
        }
    }

    /** Temp file, fsync, rename: [target] holds either its old or its new content, never a part. */
    fun writeAtomic(target: File, text: String) {
        target.parentFile?.mkdirs()
        val tmp = File(target.parentFile, target.name + ".tmp")
        FileOutputStream(tmp).use { it.write(text.toByteArray(Charsets.UTF_8)); it.flush(); it.fd.sync() }
        Files.move(tmp.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
        target.parentFile?.let { syncDir(it) }
    }

    /** Makes a finished audio file durable before a project refers to it. */
    fun syncFile(f: File) { runCatching { FileChannel.open(f.toPath(), StandardOpenOption.WRITE).use { it.force(true) } } }
    private fun syncDir(d: File) { runCatching { FileChannel.open(d.toPath(), StandardOpenOption.READ).use { it.force(true) } } }

    fun delete(id: String) { dir(id).deleteRecursively(); lastSaved.remove(id); synchronized(extras) { extras.remove(id) } }

    fun duplicate(id: String, newName: String): Project {
        val src = load(id)
        val copyId = newId()
        dir(id).copyRecursively(dir(copyId), overwrite = true)
        val now = clock()
        val p = src.copy(id = copyId, name = newName, createdAt = now, modifiedAt = now)
        save(p)
        return p
    }

    // ------------------------------------------------------------------ recording in progress
    fun markerFile(id: String) = File(dir(id), "recording.json")
    fun writeMarker(id: String, m: RecordingMarker) {
        writeAtomic(markerFile(id), ProjectIo.json.encodeToString(RecordingMarker.serializer(), m))
    }
    fun readMarker(id: String): RecordingMarker? = markerFile(id).takeIf { it.exists() }?.let {
        runCatching { ProjectIo.json.decodeFromString(RecordingMarker.serializer(), it.readText()) }.getOrNull()
    }
    fun clearMarker(id: String) { markerFile(id).delete() }

    /**
     * A recording cut short by a crash or power loss: the WAV is repaired from what reached the disk
     * ([repairWav] fixes its header and returns its frames, the native engine's repairWav in the app), placed on
     * its track as [takeName] and saved; only then is the marker removed, so a second crash cannot lose it.
     * Returns null when there was nothing to recover.
     */
    fun recoverRecording(p: Project, repairWav: (File) -> Long, takeName: String): Project? {
        val m = readMarker(p.id) ?: return null
        val f = File(dir(p.id), m.file)
        val t = p.track(m.trackId)
        val frames = if (f.exists()) repairWav(f) else -1
        if (frames <= m.latencyFrames + 480 || t == null || p.samples.any { it.file == m.file }) { clearMarker(p.id); return null }
        syncFile(f)
        val spt = 48000.0 * 60.0 / (p.tempo * PPQ)
        val lenTicks = ((frames - m.latencyFrames) / spt).toLong()
        val clip = Clip(newId(), ClipKind.AUDIO, m.startTick, lenTicks, name = takeName, sampleId = m.sampleId, sampleOffset = m.latencyFrames)
        val sid = if (p.samples.any { it.id == m.sampleId }) maxOf(p.nextSampleId, (p.samples.maxOfOrNull { it.id } ?: -1) + 1) else m.sampleId
        val out = p.copy(samples = p.samples + SampleRef(sid, m.file, frames, "take"), nextSampleId = maxOf(p.nextSampleId, sid + 1))
            .updateTrack(t.id) { it.copy(clips = it.clips + clip.copy(sampleId = sid)) }
        save(out)
        clearMarker(p.id)
        return out
    }

    /**
     * Removes audio files that neither the project, its backup file nor any version in its history refers to.
     * Not called automatically; files younger than a minute (a take being written) are always kept.
     */
    fun pruneAudio(p: Project) {
        val referenced = HashSet<String>()
        fun add(q: Project) { q.samples.forEach { referenced += File(dir(p.id), it.file).canonicalPath } }
        add(p)
        listOf("project.json", "project.json.bak", "project.json.tmp").map { File(dir(p.id), it) }.filter { it.exists() }
            .forEach { f -> runCatching { add(ProjectIo.fromJson(f.readText())) } }
        history.files(p.id).forEach { f -> runCatching { add(ProjectIo.fromJson(f.readText())) }.onFailure { return } }
        readMarker(p.id)?.let { referenced += File(dir(p.id), it.file).canonicalPath }
        audioDir(p.id).listFiles()?.forEach { f ->
            if (f.canonicalPath !in referenced && f.name.endsWith(".wav") && clock() - f.lastModified() > 60_000) f.delete()
        }
    }

    companion object {
        /** The top-level fields this version of the app writes; anything else in a file is kept as it was. */
        val knownKeys: Set<String> by lazy {
            ProjectIo.json.encodeToJsonElement(Project.serializer(), Project(id = "x", name = "x")).jsonObject.keys
        }
    }
}
