package studio.nigun.data

import java.io.File
import java.util.Calendar
import studio.nigun.model.Project

/**
 * Version history of a project: whole snapshots of project.json in <project>/versions/<time>-<reason>.json.
 * Audio is not copied: recorded files in audio/ are never deleted automatically, so every snapshot's audio
 * stays playable (and [ProjectRepository.pruneAudio] counts snapshots as users of a file).
 *
 * When a snapshot is taken:
 *  - [Reason.OPENED] when a project is opened (the state before this session's edits),
 *  - [Reason.SESSION] when the app goes to the background or another project is opened,
 *  - [Reason.BEFORE_CHANGE] before a big change: the scale, key or maqam changes, a track goes, the
 *    composer re-arranges, or at least a quarter (and 16) of the notes go at once ([isBigChange]),
 *  - [Reason.HOURLY] at most once an hour while editing,
 *  - [Reason.BEFORE_RESTORE] before a version is restored (so the restore itself can be undone),
 *  - [Reason.IMPORTED] when a project arrives from a backup.
 * A snapshot identical to the newest one (apart from save time and playhead) is not written again.
 *
 * Pruning ([prune]) keeps the newest [KEEP_RECENT] snapshots plus the newest one of every day of the last
 * [KEEP_DAYS] days, and deletes only other snapshot files of this folder: never project.json, its backup,
 * audio, or a damaged file kept for inspection (*.broken).
 */
class ProjectHistory internal constructor(private val repo: ProjectRepository, private val clock: () -> Long) {
    enum class Reason(val tag: String) {
        OPENED("opened"), SESSION("session"), BEFORE_CHANGE("before-change"), HOURLY("hourly"),
        BEFORE_RESTORE("before-restore"), IMPORTED("imported"), MANUAL("manual");
        companion object { fun of(tag: String) = entries.firstOrNull { it.tag == tag } ?: MANUAL }
    }

    /** One version as the history screen shows it. */
    data class Version(
        val file: String, val time: Long, val reason: Reason, val name: String,
        val tracks: Int, val notes: Int, val audioClips: Int, val bars: Int, val tempo: Float,
    )

    fun dir(id: String) = File(repo.dir(id), "versions").apply { mkdirs() }

    /** Snapshot files, newest first. */
    fun files(id: String): List<File> = File(repo.dir(id), "versions").listFiles()
        ?.filter { it.isFile && NAME.matches(it.name) }
        ?.sortedByDescending { timeOf(it.name) } ?: emptyList()

    private val summaries = HashMap<String, Version>()

    fun list(id: String): List<Version> = files(id).mapNotNull { f ->
        val key = f.absolutePath + ":" + f.length()
        synchronized(summaries) { summaries[key] } ?: runCatching {
            val p = ProjectIo.fromJson(f.readText())
            val m = NAME.matchEntire(f.name)!!
            Version(f.name, m.groupValues[1].toLong(), Reason.of(m.groupValues[2]), p.name, p.tracks.size, noteCount(p),
                p.tracks.sumOf { t -> t.clips.count { it.sampleId >= 0 } }, (p.contentEnd() / p.barTicks).toInt(), p.tempo)
        }.getOrNull()?.also { v -> synchronized(summaries) { summaries[key] = v } }
    }

    fun read(id: String, file: String): Project {
        require(NAME.matches(file)) { "not a version: $file" }
        return ProjectIo.fromJson(File(dir(id), file).readText()).copy(id = id)
    }

    /** Writes a snapshot of [p] unless the newest one already holds the same song. Returns the file name, or null. */
    @Synchronized
    fun snapshot(p: Project, reason: Reason): String? {
        val content = ProjectIo.toJson(normal(p))
        val newest = files(p.id).firstOrNull()
        if (newest != null && runCatching { ProjectIo.toJson(normal(ProjectIo.fromJson(newest.readText()))) == content }.getOrDefault(false)) return null
        var t = clock()
        newest?.let { t = maxOf(t, timeOf(it.name) + 1) }   // names stay unique and in order
        val name = "$t-${reason.tag}.json"
        repo.writeAtomic(File(dir(p.id), name), ProjectIo.toJson(p))
        prune(p.id)
        return name
    }

    /** Called after every save with the state saved before ([prev], null if unknown). */
    internal fun afterSave(prev: Project?, p: Project) {
        if (prev != null && isBigChange(prev, p)) snapshot(prev, Reason.BEFORE_CHANGE)
        val newest = files(p.id).firstOrNull()
        if (newest == null || clock() - timeOf(newest.name) >= HOUR) snapshot(p, Reason.HOURLY)
    }

    /**
     * Restores a version as the project's current state (same id, saved now). The state it replaces is
     * snapshotted first, so it stays in the history and the restore can itself be undone.
     */
    fun restore(id: String, file: String): Project {
        val old = read(id, file)
        runCatching { repo.load(id) }.getOrNull()?.let { snapshot(it, Reason.BEFORE_RESTORE) }
        val p = old.copy(id = id, modifiedAt = clock())
        repo.save(p)
        return p
    }

    /** Deletes snapshot files beyond the keep policy (see the class comment). Returns how many went. */
    @Synchronized
    fun prune(id: String): Int {
        val all = files(id)
        val keep = HashSet<String>()
        all.take(KEEP_RECENT).forEach { keep += it.name }
        val now = clock()
        val seenDays = HashSet<Long>()
        for (f in all) {   // newest first: the first of each day is that day's newest
            val t = timeOf(f.name)
            if (now - t > KEEP_DAYS * DAY) continue
            if (seenDays.add(dayOf(t))) keep += f.name
        }
        var n = 0
        for (f in all) if (f.name !in keep && f.delete()) n++
        return n
    }

    companion object {
        const val KEEP_RECENT = 20
        const val KEEP_DAYS = 30
        const val HOUR = 3_600_000L
        const val DAY = 86_400_000L
        private val NAME = Regex("""(\d+)-([a-z-]+)\.json""")
        fun timeOf(name: String) = NAME.matchEntire(name)?.groupValues?.get(1)?.toLongOrNull() ?: 0L
        private fun dayOf(t: Long): Long = Calendar.getInstance().run {
            timeInMillis = t
            get(Calendar.YEAR) * 1000L + get(Calendar.DAY_OF_YEAR)
        }
        fun noteCount(p: Project) = p.tracks.sumOf { t -> t.clips.sumOf { it.notes.size } }
        private fun normal(p: Project) = p.copy(modifiedAt = 0, playhead = 0)

        /** A change worth a snapshot of the state before it (it would be hard to put back by hand). */
        fun isBigChange(a: Project, b: Project): Boolean {
            if (a.scale != b.scale || a.keyRoot != b.keyRoot || a.school != b.school) return true
            if (a.composer != b.composer && a.composer != null) return true
            val ids = b.tracks.mapTo(HashSet()) { it.id }
            if (a.tracks.any { it.id !in ids }) return true
            val na = noteCount(a); val nb = noteCount(b)
            if (na - nb >= 16 && (na - nb) * 4 >= na) return true
            val audioA = a.tracks.sumOf { t -> t.clips.count { it.sampleId >= 0 } }
            val audioB = b.tracks.sumOf { t -> t.clips.count { it.sampleId >= 0 } }
            return audioB < audioA
        }
    }
}
