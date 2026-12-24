package studio.nigun.audio.sampler

import java.io.File
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.serialization.Serializable
import studio.nigun.audio.NativeEngine
import studio.nigun.audio.TrackParam
import studio.nigun.audio.TrackParam.*
import studio.nigun.data.ProjectIo
import studio.nigun.instruments.Family
import studio.nigun.instruments.InstrumentIds
import studio.nigun.instruments.Kind
import studio.nigun.instruments.Preset
import studio.nigun.model.Project
import studio.nigun.model.newId

/** An instrument the player built (filesDir/instruments/<uid>.nsp + <uid>.json). */
@Serializable
data class UserInstrument(
    val uid: String,
    val name: String,
    /** pack id in the engine (64..127), stored in projects as the track's SMP_SET; kept across starts */
    val engineId: Int,
    val created: Long = 0,
    val sustained: Boolean = false,
    /** the keys it plays well (the recorded notes and [InstrumentBuilder.Options.extend] beyond); every key 0..127 sounds */
    val lowKey: Int = 0,
    val highKey: Int = 127,
    val roots: List<Int> = emptyList(),
    /** measured cents of each root's recording (the first take of its loudest layer) */
    val cents: List<Float> = emptyList(),
    val layers: Int = 1,
    val roundRobins: Int = 1,
    val notes: Int = 0,
    val pitched: Boolean = true,
    /** what the Play screen draws for it (InstrumentIds) */
    val look: String = InstrumentIds.PIANO,
    /** where the recordings came from ("mic", a file name) */
    val source: String = "",
    /** deleted while a project still uses it: out of the lists, kept so the song still sounds */
    val hidden: Boolean = false,
    val format: Int = 1,
)

/**
 * The player's own instruments ("My instruments" / "הכלים שלי"): built by InstrumentBuilder, stored as
 * format-2 sample packs in app storage, registered with the engine under pack ids 64..127 (persisted in
 * each instrument's JSON), offered as presets "user.<uid>" in every instrument list and the search, and
 * carried in backups and .nigun files (data/ProjectBackup: instruments/<uid>.nsp + .json).
 */
object UserInstruments {
    const val PREFIX = "user."
    const val FIRST_ID = 64
    const val LAST_ID = 127

    private var dir: File? = null
    private val _list = MutableStateFlow<List<UserInstrument>>(emptyList())
    /** every instrument, hidden ones too */
    val all: StateFlow<List<UserInstrument>> = _list

    @Synchronized
    fun init(filesDir: File) {
        val d = File(filesDir, "instruments").apply { mkdirs() }
        dir = d
        val loaded = d.listFiles { f -> f.name.endsWith(".json") }.orEmpty().mapNotNull { f ->
            runCatching { ProjectIo.json.decodeFromString(UserInstrument.serializer(), f.readText()) }.getOrNull()
                ?.takeIf { File(d, "${it.uid}.nsp").isFile }
        }.sortedBy { it.created }
        // ids are unique and in range (a file copied in by hand could clash): later ones move
        val used = HashSet<Int>()
        val fixed = loaded.map { u ->
            if (u.engineId in FIRST_ID..LAST_ID && used.add(u.engineId)) u
            else {
                val id = (FIRST_ID..LAST_ID).firstOrNull { it !in used && loaded.none { o -> o.engineId == it } } ?: return@map null
                used += id
                u.copy(engineId = id).also { writeMeta(it) }
            }
        }.filterNotNull()
        _list.value = fixed
        fixed.forEach { register(it) }
    }

    fun dir(): File? = dir
    fun packFile(uid: String): File? = dir?.let { File(it, "$uid.nsp") }
    fun metaFile(uid: String): File? = dir?.let { File(it, "$uid.json") }

    private fun register(u: UserInstrument) {
        val f = packFile(u.uid) ?: return
        runCatching { NativeEngine.nativeRegisterUserPack(u.engineId, f.absolutePath, u.sustained) }
    }

    private fun writeMeta(u: UserInstrument) {
        val f = metaFile(u.uid) ?: return
        val tmp = File(f.parentFile, f.name + ".tmp")
        tmp.writeText(ProjectIo.json.encodeToString(UserInstrument.serializer(), u))
        if (!tmp.renameTo(f)) { f.delete(); tmp.renameTo(f) }
    }

    fun byUid(uid: String) = _list.value.firstOrNull { it.uid == uid }
    fun uidOf(presetId: String?): String? = presetId?.takeIf { it.startsWith(PREFIX) }?.removePrefix(PREFIX)
    fun visible(): List<UserInstrument> = _list.value.filter { !it.hidden }

    // ------------------------------------------------------------------ presets

    fun presetOf(u: UserInstrument): Preset = Preset(
        PREFIX + u.uid, Family.MINE, u.name, u.name,
        mapOf(KIND to Kind.SAMPLED.toFloat(), SMP_SET to u.engineId.toFloat(), AMP_A to 0.001f, AMP_D to 1f, AMP_S to 1f,
            AMP_R to (if (u.sustained) 0.25f else 0.3f), CUTOFF to 18000f, VEL_SENS to 0.85f,
            K1 to 0.2f, K2 to 0.3f, K3 to 0.25f, K4 to 0.1f, REV_ON to 1f, REV_SIZE to 0.35f, REV_MIX to 0.14f),
        u.look,
    )
    /** Hidden ones too: a project that still uses a deleted instrument keeps its name and sound. */
    fun preset(id: String): Preset? = uidOf(id)?.let { byUid(it) }?.let { presetOf(it) }
    fun presets(): List<Preset> = visible().map { presetOf(it) }

    // ------------------------------------------------------------------ saving

    class Full : Exception("no free instrument slot")

    /** Stores a built instrument and makes it playable at once. Blocking (file I/O): call off the main thread. */
    @Synchronized
    fun save(name: String, r: InstrumentBuilder.Result, look: String = InstrumentIds.PIANO, source: String = "", now: Long = System.currentTimeMillis()): UserInstrument {
        val d = dir ?: error("UserInstruments.init first")
        val id = (FIRST_ID..LAST_ID).firstOrNull { i -> _list.value.none { it.engineId == i } } ?: throw Full()
        val uid = newId()
        val pack = File(d, "$uid.nsp")
        val tmp = File(d, "$uid.nsp.tmp")
        tmp.writeBytes(r.pack)
        check(tmp.renameTo(pack)) { "cannot write the instrument" }
        val cents = r.roots.map { root -> r.slices.filter { it.root == root }.maxByOrNull { it.layer * 100 - it.rr }?.cents?.toFloat() ?: 0f }
        val u = UserInstrument(uid, name.ifBlank { "My instrument" }, id, now, r.sustained, r.lowKey, r.highKey, r.roots, cents, r.layers, r.roundRobins,
            r.slices.size, r.pitched, look, source)
        writeMeta(u)
        _list.value = _list.value + u
        register(u)
        return u
    }

    @Synchronized
    fun rename(uid: String, name: String) {
        val u = byUid(uid) ?: return
        val n = u.copy(name = name.ifBlank { u.name })
        writeMeta(n)
        _list.value = _list.value.map { if (it.uid == uid) n else it }
    }

    @Synchronized
    fun setLook(uid: String, look: String) {
        val u = byUid(uid) ?: return
        val n = u.copy(look = look)
        writeMeta(n)
        _list.value = _list.value.map { if (it.uid == uid) n else it }
    }

    /**
     * Removes an instrument. When a project still uses it ([inUse]) it is only hidden from the lists: its file
     * stays so that the song keeps its sound (nothing the player made is ever lost by a delete here).
     * Returns true when the file itself was deleted.
     */
    @Synchronized
    fun delete(uid: String, inUse: Boolean): Boolean {
        val u = byUid(uid) ?: return false
        if (inUse) {
            val n = u.copy(hidden = true)
            writeMeta(n)
            _list.value = _list.value.map { if (it.uid == uid) n else it }
            return false
        }
        runCatching { NativeEngine.nativeUnregisterUserPack(u.engineId) }
        packFile(uid)?.delete(); metaFile(uid)?.delete()
        _list.value = _list.value.filter { it.uid != uid }
        return true
    }

    // ------------------------------------------------------------------ projects and backups

    /**
     * The user instruments a project uses (by preset id), as files to put into its backup. One that had no place on
     * this phone when the project was imported is still in the project's own instruments folder ([own]).
     */
    fun filesFor(presetIds: Collection<String?>, own: File? = null): List<File> =
        presetIds.mapNotNull { uidOf(it) }.distinct().flatMap { uid ->
            listOfNotNull(dir, own).map { d -> listOf(File(d, "$uid.nsp"), File(d, "$uid.json")) }.firstOrNull { f -> f.all { it.isFile } }.orEmpty()
        }

    /** What [adopt] did, by uid: put in place or back into the lists now, no free place left for it, or could not be read or written. */
    class Adopted(val installed: Set<String> = emptySet(), val noRoom: Set<String> = emptySet(), val failed: Set<String> = emptySet()) {
        /** every instrument of the folder is on this phone now */
        val complete: Boolean get() = noRoom.isEmpty() && failed.isEmpty()
        /** Two folders of one import: an instrument that went in from either of them is not missing. */
        operator fun plus(o: Adopted) = (installed + o.installed).let { i -> Adopted(i, noRoom + o.noRoom - i, failed + o.failed - i) }
    }

    /**
     * Installs the instruments of an imported backup (a folder with <uid>.nsp + <uid>.json) that are not here
     * yet; one already here (the same uid) is kept as it is. A hidden one comes back into the lists, except
     * with [keepHidden] when it was hidden (deleted while a song used it) on the phone the backup is from.
     */
    @Synchronized
    fun adopt(folder: File, keepHidden: Boolean = false): Adopted {
        val metas = folder.listFiles { f -> f.name.endsWith(".json") }.orEmpty().sortedBy { it.name }
        val d = dir ?: return Adopted(failed = metas.map { it.name.removeSuffix(".json") }.toSet())
        val installed = LinkedHashSet<String>(); val noRoom = LinkedHashSet<String>(); val failed = LinkedHashSet<String>()
        for (m in metas) {
            val u = runCatching { ProjectIo.json.decodeFromString(UserInstrument.serializer(), m.readText()) }.getOrNull()
                ?.takeIf { it.uid.matches(Regex("[A-Za-z0-9_-]{1,64}")) }
            if (u == null) { failed += m.name.removeSuffix(".json"); continue }
            val pack = File(folder, "${u.uid}.nsp")
            val hide = keepHidden && u.hidden
            val here = byUid(u.uid)
            if (here != null) {
                if (here.hidden && !hide) runCatching { val n = here.copy(hidden = false); writeMeta(n); _list.value = _list.value.map { if (it.uid == n.uid) n else it }; installed += n.uid }
                continue
            }
            if (!pack.isFile) { failed += u.uid; continue }
            val id = (FIRST_ID..LAST_ID).firstOrNull { i -> _list.value.none { it.engineId == i } }
            if (id == null) { noRoom += u.uid; continue }
            val target = File(d, "${u.uid}.nsp")
            val tmp = File(d, "${u.uid}.nsp.tmp")
            val n = u.copy(engineId = id, hidden = hide)
            // the recording goes in last: one that can't be written (a full phone) leaves nothing behind, never touches a
            // recording that is here (its description could be damaged) and doesn't stop the others
            runCatching {
                pack.copyTo(tmp, overwrite = true)
                writeMeta(n)
                check(tmp.renameTo(target)) { "cannot write the instrument" }
            }.onSuccess {
                _list.value = _list.value + n
                register(n)
                installed += u.uid
            }.onFailure {
                tmp.delete(); metaFile(u.uid)?.let { f -> f.delete(); File(d, f.name + ".tmp").delete() }
                failed += u.uid
            }
        }
        return Adopted(installed, noRoom, failed)
    }

    /** Points the tracks that play a user instrument at its current engine id (ids can differ between phones). */
    fun remap(p: Project): Project {
        if (p.tracks.none { it.presetId?.startsWith(PREFIX) == true }) return p
        var changed = false
        val tracks = p.tracks.map { t ->
            val uid = uidOf(t.presetId) ?: return@map t
            val u = byUid(uid)
            if (u == null) {
                // an instrument that is not on this phone: never let its id play another one of the player's instruments
                val id = t.param(TrackParam.SMP_SET).toInt()
                return@map if (id in FIRST_ID..LAST_ID && _list.value.any { it.engineId == id }) { changed = true; t.withParam(TrackParam.SMP_SET, 0f) } else t
            }
            if (t.param(TrackParam.SMP_SET).toInt() == u.engineId) t else { changed = true; t.withParam(TrackParam.SMP_SET, u.engineId.toFloat()) }
        }
        return if (changed) p.copy(tracks = tracks) else p
    }
}
