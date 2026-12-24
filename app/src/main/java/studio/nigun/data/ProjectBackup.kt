package studio.nigun.data

import java.io.BufferedInputStream
import java.io.File
import java.io.FileNotFoundException
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream
import kotlinx.serialization.Serializable
import studio.nigun.audio.sampler.UserInstruments
import studio.nigun.model.Project
import studio.nigun.model.newId

/**
 * Backup and import of whole projects as one .zip file.
 *
 * One project: the .nigun layout the app always wrote (project.json and audio/ at the root), plus versions/
 * when the history is included; older apps read it as before and skip the versions.
 * Everything ("Back up all"): one folder per project, projects/<id>/ in the same layout, and beside them what
 * belongs to no single project: the setlists, the rhythms, scenes and maqam tunings the player saved, their
 * settings ([PARTS], each there only when it has something in it) and the built instruments no project uses.
 * nigun-backup.json, the list of the projects, comes last. Older apps take the projects and setlists and
 * skip the rest.
 *
 * Importing never overwrites anything: every project in the file becomes a new project; it keeps its id only
 * when no project with that id exists here, else it gets a new id and its name is marked as a copy. A file is
 * unpacked into a hidden folder first and moved into place only when it was read whole, so a bad or cut-off
 * file leaves nothing behind, and neither does one that needs more space than the phone has (there is no other
 * limit on its size). A bare project.json (not zipped) is accepted too.
 *
 * Instruments the player built (audio/sampler/UserInstruments) travel as instruments/<uid>.nsp + .json: those a
 * project uses in its folder, the others at the root of a full backup. An import installs the ones this phone does
 * not have and points the tracks at them (their engine ids can differ between phones).
 */
object ProjectBackup {
    const val MANIFEST = "nigun-backup.json"
    const val RHYTHMS = "my_rhythms.json"
    const val SCENES = "scenes.json"
    const val TUNINGS = "maqam-tunings.json"
    const val SETTINGS = "settings.json"
    /** the JSON files of a full backup that the app itself writes and reads (BackupActions.kt) */
    val PARTS = listOf(RHYTHMS, SCENES, TUNINGS, SETTINGS)

    @Serializable
    data class Manifest(val format: Int = 1, val created: Long = 0, val projects: List<Entry> = emptyList())
    @Serializable
    data class Entry(val id: String, val name: String, val versions: Int = 0)

    /** What a full backup holds beside the projects and setlists. */
    class Extras(
        /** [PARTS] file name -> its text */
        val files: Map<String, String> = emptyMap(),
        /** preset ids of built instruments that go in whether a project uses them or not (other ids are ignored) */
        val instruments: Collection<String> = emptyList(),
        /** how many of the player's lists are here but could not be read */
        val unreadable: Int = 0,
    )

    class Imported(
        val projects: List<Project>, val renamed: Int,
        /** the setlists of a full backup; null when it has some that can't be read */
        val setlists: List<Setlist>? = emptyList(),
        /** what else a full backup held ([PARTS] file name -> its text), for the caller to add */
        val parts: Map<String, String> = emptyMap(),
        val instruments: UserInstruments.Adopted = UserInstruments.Adopted(),
        /** built instruments (by uid) that these projects or setlists play and that neither the file nor this phone has */
        val missing: Set<String> = emptySet(),
    )

    /** One project, with its history when [withVersions]. */
    fun exportProject(repo: ProjectRepository, id: String, out: OutputStream, withVersions: Boolean) {
        ZipOutputStream(out).use { zip ->
            val n = addProject(zip, repo, id, "", withVersions, HashSet()) { _, e -> throw e }
            writeManifest(zip, Manifest(1, System.currentTimeMillis(), listOf(Entry(id, repo.load(id).name, n))))
        }
    }

    /**
     * Every project (each with its history when [withVersions]), the setlists and [extras]. Returns how many projects
     * went in; [onUnreadable] gets the id of each one that is here but could not be read, [Setlists.FILE] when the
     * setlists could not, and the name of each recording or instrument that is here but could not be opened.
     */
    fun exportAll(repo: ProjectRepository, out: OutputStream, withVersions: Boolean, now: Long = System.currentTimeMillis(),
                  extras: Extras = Extras(), onUnreadable: (String) -> Unit = {}): Int {
        val entries = ArrayList<Entry>()
        val carried = HashSet<String>()
        ZipOutputStream(out).use { zip ->
            for (id in repo.ids()) {
                val p = runCatching { repo.load(id) }.getOrNull()
                if (p == null) { if (repo.exists(id)) onUnreadable(id); continue }
                val n = addProject(zip, repo, id, "projects/$id/", withVersions, carried) { name, _ -> onUnreadable(name) }
                entries += Entry(p.id, p.name, n)
            }
            // the live mode's setlists travel with a full backup (an import adds the ones it does not have)
            repo.rootDir().parentFile?.let { dir ->
                val s = Setlists.read(dir)
                if (s == null) onUnreadable(Setlists.FILE) else if (s.setlists.isNotEmpty()) zip.putText(Setlists.FILE, Setlists.encode(s))
            }
            for (name in PARTS) extras.files[name]?.let { zip.putText(name, it) }
            for (f in UserInstruments.filesFor(extras.instruments)) if (f.name !in carried) put(zip, "instruments/" + f.name, f) { name, _ -> onUnreadable(name) }
            writeManifest(zip, Manifest(1, now, entries))
        }
        return entries.size
    }

    /** Written last: an import that finds it read the whole file. */
    private fun writeManifest(zip: ZipOutputStream, m: Manifest) = zip.putText(MANIFEST, ProjectIo.json.encodeToString(Manifest.serializer(), m))

    /** Puts the file [f] in as [name]; one that is here but can't be opened goes to [onUnopened]. */
    private fun put(zip: ZipOutputStream, name: String, f: File, onUnopened: (String, FileNotFoundException) -> Unit) =
        try { zip.putFile(name, f) } catch (e: FileNotFoundException) { onUnopened(name, e) }

    /** [carried] collects the file names of the built instruments that went in with the project. */
    private fun addProject(zip: ZipOutputStream, repo: ProjectRepository, id: String, prefix: String, withVersions: Boolean, carried: MutableSet<String>,
                           onUnopened: (String, FileNotFoundException) -> Unit): Int {
        val p = repo.load(id)
        val d = repo.dir(id)
        zip.putText(prefix + "project.json", ProjectIo.toJson(p))
        val audio = LinkedHashSet<String>()
        p.samples.forEach { audio += it.file }
        val presets = LinkedHashSet<String?>()
        p.tracks.forEach { presets += it.presetId }
        var versions = 0
        if (withVersions) for (f in repo.history.files(id)) {
            val text = runCatching { f.readText() }.getOrNull() ?: continue
            runCatching { ProjectIo.fromJson(text).let { v -> v.samples.forEach { audio += it.file }; v.tracks.forEach { presets += it.presetId } } }
            zip.putText(prefix + "versions/" + f.name, text)
            versions++
        }
        for (rel in audio) {
            val f = File(d, rel)
            if (!f.isFile || !safe(rel)) continue
            put(zip, prefix + rel, f, onUnopened)
        }
        for (f in UserInstruments.filesFor(presets, File(d, "instruments"))) { put(zip, prefix + "instruments/" + f.name, f, onUnopened); carried += f.name }
        return versions
    }

    internal fun safe(name: String) = name.isNotEmpty() && !name.startsWith("/") && !name.contains('\\') &&
        name.split('/').none { it == ".." || it == "." }

    /**
     * Imports every project in [input] as new projects (see the class comment). [copySuffix] marks a renamed copy. The
     * setlists go into the file beside the projects; the running app adds them itself ([mergeSetlists] false), because
     * its live mode holds a copy in memory that it writes back at every change.
     */
    fun import(repo: ProjectRepository, input: InputStream, copySuffix: String = " (copy)", mergeSetlists: Boolean = true): Imported {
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
            // a backup made here ends with its manifest: without it (or with projects missing) the file was cut short
            val manifest = File(stage, MANIFEST).takeIf { it.isFile }?.let { ProjectIo.json.decodeFromString(Manifest.serializer(), it.readText()) }
            // what a full backup holds beside its projects (in a one-project file everything at the root is that project's)
            val full = manifest != null && stage !in folders
            fun part(name: String) = File(stage, name).takeIf { full && it.isFile && it.length() <= MAX_PART }?.let { f -> runCatching { f.readText() }.getOrNull() }
            val setlists = part(Setlists.FILE)?.let { t -> runCatching { Setlists.decode(t) } } ?: Result.success(SetlistFile())
            val parts = PARTS.mapNotNull { n -> part(n)?.let { n to it } }.toMap()
            val loose = File(stage, "instruments").takeIf { full && it.isDirectory }
            if (folders.isEmpty() && setlists.getOrNull()?.setlists.isNullOrEmpty() && parts.isEmpty() && loose == null) throw IOException("no project in this file")
            if (manifest == null && folders.any { it != stage }) throw IOException("the backup file is incomplete")
            if (manifest != null && folders.size < manifest.projects.size) throw IOException("the backup file is incomplete")
            // read everything first: a file that fails to read adds nothing
            val parsed = folders.map { it to ProjectIo.fromJson(File(it, "project.json").readText()) }
            val out = ArrayList<Project>()
            var renamed = 0
            var adopted = UserInstruments.Adopted()
            for ((folder, p) in parsed) {
                val clash = repo.dir(p.id).exists() || out.any { it.id == p.id } || !safe(p.id) || p.id.startsWith(".")
                val id = if (clash) newId() else p.id
                if (clash) renamed++
                val target = repo.dir(id)
                val src = if (folder == stage) File(stage, ".one").also { one ->
                    one.mkdirs()
                    stage.listFiles()?.filter { it.name != ".one" && it.name != "projects" && it.name != MANIFEST }?.forEach { it.renameTo(File(one, it.name)) }
                } else folder
                // the player's own instruments that came with it; the project's copy goes once they are all in place
                File(src, "instruments").takeIf { it.isDirectory }?.let { dir ->
                    val a = UserInstruments.adopt(dir, keepHidden = full)
                    adopted += a
                    if (a.complete) dir.deleteRecursively()
                }
                val q = UserInstruments.remap(p.copy(id = id, name = if (clash) p.name + copySuffix else p.name))
                repo.writeAtomic(File(src, "project.json"), ProjectIo.toJson(q))
                // one rename: the project appears whole or not at all
                Files.move(src.toPath(), target.toPath(), StandardCopyOption.ATOMIC_MOVE)
                runCatching { repo.history.snapshot(q, ProjectHistory.Reason.IMPORTED) }
                out += q
            }
            // the instruments no project uses come after the projects' own (there is room for 64)
            loose?.let { adopted += UserInstruments.adopt(it, keepHidden = true) }
            // setlists of a full backup: added beside the ones here, never over them
            if (mergeSetlists) repo.rootDir().parentFile?.let { dir -> runCatching { Setlists.merge(dir, setlists.getOrThrow(), copySuffix) } }
            // a .nigun file of v0.1.45 or older comes without the instruments its song plays
            val played = out.flatMap { it.tracks }.map { it.presetId } +
                setlists.getOrNull()?.setlists.orEmpty().flatMap { it.songs }.flatMap { it.memories }.map { it?.presetId }
            val missing = played.mapNotNull { UserInstruments.uidOf(it) }.filter { UserInstruments.byUid(it) == null }.toSet() - adopted.noRoom - adopted.failed
            return Imported(out, renamed, setlists.getOrNull()?.setlists, parts, adopted, missing)
        } finally {
            stage.deleteRecursively()
        }
    }

    private fun unzip(input: InputStream, target: File) {
        val base = target.canonicalPath + File.separator
        ZipInputStream(input).use { zip ->
            while (true) {
                val e = zip.nextEntry ?: break
                val name = e.name
                if (!safe(name)) throw IOException("bad entry $name")
                val f = File(target, name)
                if (!f.canonicalPath.startsWith(base)) throw IOException("bad entry $name")
                if (e.isDirectory) { f.mkdirs(); continue }
                f.parentFile?.mkdirs()
                f.outputStream().use { zip.copyTo(it) }
                zip.closeEntry()
            }
        }
    }

    /** far above any real rhythms, scenes, tunings, settings or setlists file: these are read into memory */
    private const val MAX_PART = 16L shl 20
}
