package studio.nigun.data

import java.io.File
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import studio.nigun.model.newId

/**
 * One registration memory of the live mode: the whole Play state as one tap recalls it (instrument,
 * band style, variation, tempo, key and maqam with the quarter tones set by hand, the chord the band
 * holds, chord mode, the balance of band/drums/melody, the hall, the keyboard layout).
 */
@Serializable
data class Registration(
    val name: String = "",
    val presetId: String = "piano.grand",
    /** band style id, or null for the instrument on its own */
    val styleId: String? = null,
    /** A..D = 0..3 */
    val variation: Int = 0,
    val tempo: Int = 100,
    /** ScaleType name */
    val scale: String = "MAJOR",
    val root: Int = 0,
    /** 12 offsets in cents above [root] (quarter-tone buttons), null = the scale's own tuning */
    val quarterTones: List<Float>? = null,
    /** ChordMode name, "" = the player's own */
    val chordMode: String = "",
    /** the band's chord (ChordDetector.pack), or null to leave it as it is */
    val chord: Int? = null,
    val bandDb: Float = 0f,
    val drumsDb: Float = 0f,
    val melodyDb: Float = 0f,
    /** hall key (PerformController.spaceKeys) or null */
    val space: String? = null,
    /** KeyboardLayout name or null to leave it */
    val keyboardLayout: String? = null,
)

/** How the band goes from the song before into this one, with no silence. */
enum class SongTransition {
    /** the app decides: a drone bridge when the key or maqam changes, else a fill with the tempo ramping */
    AUTO,
    /** a fill, the tempo ramping over it, the new style from the next bar line */
    FILL,
    /** the old song's ending, the new song's intro the moment it ends */
    ENDING_INTRO,
}

/** A song of the evening: up to [Setlists.MEMORIES] registrations (the first opens the song) and the player's notes. */
@Serializable
data class LiveSong(
    val id: String,
    val name: String,
    val memories: List<Registration?> = List(Setlists.MEMORIES) { null },
    /** free text: key, tempo, who sings, cues */
    val notes: String = "",
    val transition: SongTransition = SongTransition.AUTO,
) {
    /** the registration the song opens with: the first memory that is set */
    val opening: Registration? get() = memories.firstOrNull { it != null }
}

@Serializable
data class Setlist(val id: String, val name: String, val songs: List<LiveSong> = emptyList(), val modifiedAt: Long = 0)

@Serializable
data class SetlistFile(val format: Int = 1, val setlists: List<Setlist> = emptyList(), val currentId: String? = null, val songIndex: Int = 0)

/**
 * The evening's setlists, in their own file (filesDir/setlists.json), written atomically (temp file, then a
 * rename) so a crash never leaves half a file; the previous file is kept as setlists.json.bak and read
 * when the main one cannot be. Backed up with the projects (data/ProjectBackup: setlists.json in a full backup).
 */
object Setlists {
    const val MEMORIES = 8
    const val FILE = "setlists.json"
    val json = Json { ignoreUnknownKeys = true; encodeDefaults = true; prettyPrint = false }

    fun file(filesDir: File) = File(filesDir, FILE)

    fun decode(text: String): SetlistFile = json.decodeFromString(SetlistFile.serializer(), text)
    fun encode(f: SetlistFile): String = json.encodeToString(SetlistFile.serializer(), f)

    fun load(filesDir: File): SetlistFile = read(filesDir) ?: SetlistFile()

    /** Like [load], but null when there are setlists here that can't be read. */
    fun read(filesDir: File): SetlistFile? {
        val files = listOf(file(filesDir), File(filesDir, "$FILE.bak")).filter { it.isFile }
        for (c in files) runCatching { return decode(c.readText()) }
        return if (files.isEmpty()) SetlistFile() else null
    }

    @Synchronized
    fun save(filesDir: File, data: SetlistFile) {
        val f = file(filesDir)
        val tmp = File(filesDir, "$FILE.tmp")
        tmp.writeText(encode(data))
        if (f.isFile) runCatching { f.copyTo(File(filesDir, "$FILE.bak"), overwrite = true) }
        if (!tmp.renameTo(f)) { f.delete(); tmp.renameTo(f) }
    }

    /**
     * The setlists of a backup that have to go in after the ones [here]: nothing here is replaced, and the same file
     * twice adds nothing twice. The songs tell whether a list is here already (an earlier import may have given it
     * another id). One that is here with other songs (it was changed since, on this phone or the other) comes in as a
     * list of its own. A name that is taken gets [copySuffix].
     */
    fun toAdd(here: List<Setlist>, incoming: List<Setlist>, copySuffix: String): List<Setlist> {
        val out = ArrayList<Setlist>()
        for (s in incoming.distinctBy { it.id }) {
            val known = here.any { it.id == s.id }
            if (if (s.songs.isEmpty()) known else here.any { it.songs == s.songs }) continue
            val names = (here + out).map { it.name }
            out += s.copy(id = if (known) newId() else s.id, name = generateSequence(s.name) { it + copySuffix }.first { it !in names })
        }
        return out
    }

    /**
     * Adds the setlists of a backup ([toAdd]). Returns how many. For a folder no app has open: the running app adds
     * them through LiveController.addSetlists.
     */
    @Synchronized
    fun merge(filesDir: File, incoming: SetlistFile, copySuffix: String): Int {
        val cur = load(filesDir)
        val add = toAdd(cur.setlists, incoming.setlists, copySuffix)
        if (add.isEmpty()) return 0
        save(filesDir, cur.copy(setlists = cur.setlists + add))
        return add.size
    }
}
