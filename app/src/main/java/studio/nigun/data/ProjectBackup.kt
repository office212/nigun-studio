package studio.nigun.data

import java.io.BufferedInputStream
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream
import kotlinx.serialization.Serializable
import studio.nigun.model.Project
import studio.nigun.model.newId

/**
 * Backup and import of whole projects as one .zip file.
 *
 * One project: the .nigun layout the app always wrote (project.json and audio/ at the root), plus versions/
 * when the history is included; older apps read it as before and skip the versions.
 * All projects: nigun-backup.json (a list of what is inside) and one folder per project,
 * projects/<id>/ in the same layout.
 *
 * Importing never overwrites anything: every project in the file becomes a new project; it keeps its id only
 * when no project with that id exists here, else it gets a new id and its name is marked as a copy. A file is
 * unpacked into a hidden folder first and moved into place only when it was read whole, so a bad or cut-off
 * file leaves nothing behind. A bare project.json (not zipped) is accepted too.
 *
 * Instruments the player built (audio/sampler/UserInstruments) that a project uses travel with it as
 * instruments/<uid>.nsp + .json; an import installs the ones this phone does not have and points the tracks at
 * them (their engine ids can differ between phones).
 */
object ProjectBackup {
    const val MANIFEST = "nigun-backup.json"

    @Serializable
    data class Manifest(val format: Int = 1, val created: Long = 0, val projects: List<Entry> = emptyList())
    @Serializable
    data class Entry(val id: String, val name: String, val versions: Int = 0)

    class Imported(val projects: List<Project>, val renamed: Int)

    /** One project, with its history when [withVersions]. */
    fun exportProject(repo: ProjectRepository, id: String, out: OutputStream, withVersions: Boolean) {
        ZipOutputStream(out).use { zip ->
            val n = addProject(zip, repo, id, "", withVersions)
            writeManifest(zip, Manifest(1, System.currentTimeMillis(), listOf(Entry(id, repo.load(id).name, n))))
        }
    }

    /** Every project (each with its history when [withVersions]). Returns how many went in. */
    fun exportAll(repo: ProjectRepository, out: OutputStream, withVersions: Boolean, now: Long = System.currentTimeMillis()): Int {
        val entries = ArrayList<Entry>()
        ZipOutputStream(out).use { zip ->
            for (id in repo.ids()) {
                val p = runCatching { repo.load(id) }.getOrNull() ?: continue
                val n = addProject(zip, repo, id, "projects/$id/", withVersions)
                entries += Entry(p.id, p.name, n)
            }
            // the live mode's setlists travel with a full backup (an import adds the ones it does not have)
            repo.rootDir().parentFile?.let { Setlists.file(it) }?.takeIf { it.isFile }?.let { f ->
                zip.putNextEntry(ZipEntry(Setlists.FILE)); f.inputStream().use { it.copyTo(zip) }; zip.closeEntry()
            }
            writeManifest(zip, Manifest(1, now, entries))
        }
        return entries.size
    }

    /** Written last: an import that finds it read the whole file. */
    private fun writeManifest(zip: ZipOutputStream, m: Manifest) {
        zip.putNextEntry(ZipEntry(MANIFEST))
        zip.write(ProjectIo.json.encodeToString(Manifest.serializer(), m).toByteArray())
        zip.closeEntry()
    }

    private fun addProject(zip: ZipOutputStream, repo: ProjectRepository, id: String, prefix: String, withVersions: Boolean): Int {
        val p = repo.load(id)
        val d = repo.dir(id)
        zip.putNextEntry(ZipEntry(prefix + "project.json"))
        zip.write(ProjectIo.toJson(p).toByteArray(Charsets.UTF_8))
        zip.closeEntry()
        val audio = LinkedHashSet<String>()
        p.samples.forEach { audio += it.file }
        val presets = LinkedHashSet<String?>()
        p.tracks.forEach { presets += it.presetId }
        var versions = 0
        if (withVersions) for (f in repo.history.files(id)) {
            val text = runCatching { f.readText() }.getOrNull() ?: continue
            runCatching { ProjectIo.fromJson(text).let { v -> v.samples.forEach { audio += it.file }; v.tracks.forEach { presets += it.presetId } } }
            zip.putNextEntry(ZipEntry(prefix + "versions/" + f.name))
            zip.write(text.toByteArray(Charsets.UTF_8))
            zip.closeEntry()
            versions++
        }
        for (rel in audio) {
            val f = File(d, rel)
            if (!f.isFile || !safe(rel)) continue
            zip.putNextEntry(ZipEntry(prefix + rel))
            f.inputStream().use { it.copyTo(zip) }
            zip.closeEntry()
        }
        for (f in studio.nigun.audio.sampler.UserInstruments.filesFor(presets)) {
            zip.putNextEntry(ZipEntry(prefix + "instruments/" + f.name))
            f.inputStream().use { it.copyTo(zip) }
            zip.closeEntry()
        }
        return versions
    }

    private fun safe(name: String) = name.isNotEmpty() && !name.startsWith("/") && !name.contains('\\') &&
        name.split('/').none { it == ".." || it == "." }

    /** Imports every project in [input] as new projects (see the class comment). [copySuffix] marks a renamed copy. */
    fun import(repo: ProjectRepository, input: InputStream, copySuffix: String = " (copy)"): Imported {
        val stage = File(repo.rootDir(), ".import-" + newId()).apply { mkdirs() }
        try {
            val buf = BufferedInputStream(input)
            buf.mark(4)
            val head = ByteArray(2).also { buf.read(it) }
            buf.reset()
            if (head[0] == 'P'.code.toByte() && head[1] == 'K'.code.toByte()) unzip(buf, stage)
            else File(stage, "project.json").writeBytes(buf.readBytes())   // a bare project file
            // where the projects are: the root (one project) or projects/<id>/ (a full backup)
            val folders = buildList {
                if (File(stage, "project.json").isFile) add(stage)
                File(stage, "projects").listFiles()?.filter { File(it, "project.json").isFile }?.sortedBy { it.name }?.let { addAll(it) }
            }
            if (folders.isEmpty()) throw IOException("no project in this file")
            // a backup made here ends with its manifest: without it (or with projects missing) the file was cut short
            val manifest = File(stage, MANIFEST).takeIf { it.isFile }?.let { ProjectIo.json.decodeFromString(Manifest.serializer(), it.readText()) }
            if (manifest == null && folders.any { it != stage }) throw IOException("the backup file is incomplete")
            if (manifest != null && folders.size < manifest.projects.size) throw IOException("the backup file is incomplete")
            // read everything first: a file that fails to read adds nothing
            val parsed = folders.map { it to ProjectIo.fromJson(File(it, "project.json").readText()) }
            val out = ArrayList<Project>()
            var renamed = 0
            for ((folder, p) in parsed) {
                val clash = repo.dir(p.id).exists() || out.any { it.id == p.id } || !safe(p.id) || p.id.startsWith(".")
                val id = if (clash) newId() else p.id
                if (clash) renamed++
                val target = repo.dir(id)
                val src = if (folder == stage) File(stage, ".one").also { one ->
                    one.mkdirs()
                    stage.listFiles()?.filter { it.name != ".one" && it.name != "projects" && it.name != MANIFEST }?.forEach { it.renameTo(File(one, it.name)) }
                } else folder
                // the player's own instruments that came with it
                File(src, "instruments").takeIf { it.isDirectory }?.let { runCatching { studio.nigun.audio.sampler.UserInstruments.adopt(it) } }
                val q = studio.nigun.audio.sampler.UserInstruments.remap(p.copy(id = id, name = if (clash) p.name + copySuffix else p.name))
                repo.writeAtomic(File(src, "project.json"), ProjectIo.toJson(q))
                // one rename: the project appears whole or not at all
                Files.move(src.toPath(), target.toPath(), StandardCopyOption.ATOMIC_MOVE)
                runCatching { repo.history.snapshot(q, ProjectHistory.Reason.IMPORTED) }
                out += q
            }
            // setlists of a full backup: added beside the ones here, never over them
            File(stage, Setlists.FILE).takeIf { it.isFile }?.let { f ->
                repo.rootDir().parentFile?.let { dir -> runCatching { Setlists.merge(dir, Setlists.decode(f.readText())) } }
            }
            return Imported(out, renamed)
        } finally {
            stage.deleteRecursively()
        }
    }

    private fun unzip(input: InputStream, target: File) {
        val base = target.canonicalPath + File.separator
        var total = 0L
        ZipInputStream(input).use { zip ->
            while (true) {
                val e = zip.nextEntry ?: break
                val name = e.name
                if (!safe(name)) throw IOException("bad entry $name")
                val f = File(target, name)
                if (!f.canonicalPath.startsWith(base)) throw IOException("bad entry $name")
                if (e.isDirectory) { f.mkdirs(); continue }
                f.parentFile?.mkdirs()
                f.outputStream().use { total += zip.copyTo(it) }
                if (total > MAX_BYTES) throw IOException("file too large")
                zip.closeEntry()
            }
        }
    }

    private const val MAX_BYTES = 8L shl 30
}
