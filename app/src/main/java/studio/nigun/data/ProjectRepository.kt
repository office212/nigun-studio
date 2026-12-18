package studio.nigun.data

import java.io.File
import java.io.FileOutputStream
import kotlinx.serialization.Serializable
import studio.nigun.model.Project
import studio.nigun.model.newId

data class ProjectSummary(val id: String, val name: String, val modifiedAt: Long, val tracks: Int, val tempo: Float, val bars: Int)

/** A recording in progress. Written before capture starts so a crash or power loss can be recovered. */
@Serializable
data class RecordingMarker(val file: String, val trackId: String, val startTick: Long, val sampleId: Int, val latencyFrames: Long)

/**
 * Projects live in filesDir/projects/<id>/project.json with their audio in audio/. Saves are
 * atomic (temp file, fsync, rename) and the previous version is kept as project.json.bak, so a
 * project survives the app being killed or the phone switching off mid-write.
 */
class ProjectRepository(private val root: File) {
    init { root.mkdirs() }

    fun dir(id: String) = File(root, id)
    fun audioDir(id: String) = File(dir(id), "audio").apply { mkdirs() }

    fun list(): List<ProjectSummary> = root.listFiles()?.filter { it.isDirectory }?.mapNotNull { d ->
        runCatching {
            val p = load(d.name)
            ProjectSummary(p.id, p.name, p.modifiedAt, p.tracks.size, p.tempo, (p.contentEnd() / p.barTicks).toInt())
        }.getOrNull()
    }?.sortedByDescending { it.modifiedAt } ?: emptyList()

    fun exists(id: String) = File(dir(id), "project.json").exists()

    fun load(id: String): Project {
        val f = File(dir(id), "project.json")
        val bak = File(dir(id), "project.json.bak")
        return runCatching { ProjectIo.fromJson(f.readText()) }
            .recoverCatching { ProjectIo.fromJson(bak.readText()) }
            .getOrThrow()
    }

    @Synchronized
    fun save(p: Project) {
        val d = dir(p.id).apply { mkdirs() }
        val tmp = File(d, "project.json.tmp")
        val cur = File(d, "project.json")
        FileOutputStream(tmp).use { out ->
            out.write(ProjectIo.toJson(p).toByteArray(Charsets.UTF_8))
            out.flush()
            out.fd.sync()
        }
        if (cur.exists()) cur.copyTo(File(d, "project.json.bak"), overwrite = true)
        if (!tmp.renameTo(cur)) { cur.delete(); tmp.renameTo(cur) }
    }

    fun delete(id: String) { dir(id).deleteRecursively() }

    fun duplicate(id: String, newName: String): Project {
        val src = load(id)
        val copyId = newId()
        dir(id).copyRecursively(dir(copyId), overwrite = true)
        val now = System.currentTimeMillis()
        val p = src.copy(id = copyId, name = newName, createdAt = now, modifiedAt = now)
        save(p)
        return p
    }

    fun markerFile(id: String) = File(dir(id), "recording.json")
    fun writeMarker(id: String, m: RecordingMarker) {
        markerFile(id).writeText(ProjectIo.json.encodeToString(RecordingMarker.serializer(), m))
    }
    fun readMarker(id: String): RecordingMarker? = markerFile(id).takeIf { it.exists() }?.let {
        runCatching { ProjectIo.json.decodeFromString(RecordingMarker.serializer(), it.readText()) }.getOrNull()
    }
    fun clearMarker(id: String) { markerFile(id).delete() }

    /** Removes audio files no longer referenced by the project. */
    fun pruneAudio(p: Project) {
        val used = p.samples.map { File(dir(p.id), it.file).canonicalPath }.toSet()
        audioDir(p.id).listFiles()?.forEach { f ->
            if (f.canonicalPath !in used && f.name.endsWith(".wav") && System.currentTimeMillis() - f.lastModified() > 60_000) f.delete()
        }
    }
}
