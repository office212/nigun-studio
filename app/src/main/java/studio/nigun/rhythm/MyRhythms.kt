package studio.nigun.rhythm

import java.io.File
import kotlin.math.roundToInt
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import studio.nigun.model.Clip
import studio.nigun.model.Project
import studio.nigun.model.Track

/**
 * The player's own rhythms: a drum clip edited in the step sequencer, saved by name. Kept in the
 * app's private storage (my_rhythms.json), listed first in the rhythm library and playable with a
 * band on the Play screen like any other rhythm.
 */
object MyRhythms {
    const val PREFIX = "my."

    @Serializable
    data class Stored(
        val id: String, val name: String, val style: String, val num: Int, val den: Int, val stepsPerBar: Int,
        val tempo: Int, val kit: String, val lines: Map<Int, String>, val swing: Float = 0f,
    )

    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    private fun file(dir: File) = File(dir, "my_rhythms.json")

    fun load(dir: File): List<Rhythm> = runCatching {
        json.decodeFromString<List<Stored>>(file(dir).readText()).map(::toRhythm)
    }.getOrDefault(emptyList())

    private fun store(dir: File, list: List<Stored>) {
        val f = file(dir); val tmp = File(dir, "my_rhythms.json.tmp")
        tmp.writeText(json.encodeToString(kotlinx.serialization.builtins.ListSerializer(Stored.serializer()), list))
        tmp.renameTo(f)
    }

    private fun stored(dir: File): List<Stored> = runCatching { json.decodeFromString<List<Stored>>(file(dir).readText()) }.getOrDefault(emptyList())

    /** The file as it is, for a backup; null when nothing was saved yet, empty (no list) when it can't be read. */
    fun text(dir: File): String? = file(dir).takeIf { it.isFile }?.let { f -> runCatching { f.readText() }.getOrDefault("") }

    /** Adds the rhythms of a backup that are not here yet (by id), after the ones here; never replaces one. Returns how many. */
    fun add(dir: File, incoming: List<Stored>): Int {
        val here = stored(dir)
        val have = here.map { it.id }.toSet()
        val new = incoming.filter { it.id.startsWith(PREFIX) && it.id !in have }.distinctBy { it.id }
        if (new.isEmpty()) return 0
        store(dir, here + new)
        RhythmLibrary.mine = (here + new).map(::toRhythm)
        return new.size
    }

    /** Can [s] be played? One that can't must not get into the file: [load] would then find no rhythm at all. */
    fun playable(s: Stored): Boolean = s.num > 0 && s.den > 0 && s.stepsPerBar > 0 && runCatching { toRhythm(s) }.isSuccess

    /** completed like the library rhythms: a variation, fill, intro and ending derived in its idiom */
    fun toRhythm(s: Stored): Rhythm = Autogen.complete(Rhythm(
        id = s.id, en = s.name, he = s.name, style = runCatching { Style.valueOf(s.style) }.getOrDefault(Style.POP),
        num = s.num, den = s.den, stepsPerBar = s.stepsPerBar, tempo = s.tempo, tempoMin = (s.tempo * 0.7f).toInt(),
        tempoMax = (s.tempo * 1.3f).toInt(), swing = s.swing, kit = s.kit,
        parts = listOf(RhythmPart(PartKind.MAIN, "A", s.lines)),
    ))

    /** Which band family suits a drum track's kit. */
    fun styleFor(kitPresetId: String?): Style = when {
        kitPresetId == null -> Style.POP
        listOf("oriental", "darbuka", "riq", "tabl", "arab").any { kitPresetId.contains(it) } -> Style.MIZRAHI
        listOf("wedding", "klezmer").any { kitPresetId.contains(it) } -> Style.HASIDIC
        kitPresetId.contains("jazz") -> Style.JAZZ
        listOf("808", "909", "electro", "house").any { kitPresetId.contains(it) } -> Style.ELECTRONIC
        else -> Style.POP
    }

    /** A drum clip as step lines on the project's grid (16ths in x/4, 8ths doubled in x/8). */
    fun fromClip(p: Project, track: Track, full: Clip, name: String): Stored {
        val clip = full.copy(length = full.loopLength.coerceAtLeast(p.barTicks))
        val num = p.timeSigNum; val den = p.timeSigDen
        val stepsPerBar = num * (if (den == 8) 2 else 4)
        val bars = maxOf(1, (clip.length / p.barTicks).toInt()).coerceAtMost(8)
        val steps = stepsPerBar * bars
        val stepTicks = p.barTicks.toDouble() / stepsPerBar
        val lines = HashMap<Int, CharArray>()
        for (n in studio.nigun.edit.Takes.expand(clip)) {
            val i = (n.start / stepTicks).roundToInt()
            if (i !in 0 until steps) continue
            val c = when { n.velocity >= 0.95f -> 'X'; n.velocity >= 0.7f -> 'x'; n.velocity >= 0.45f -> 'o'; else -> '.' }
            val row = lines.getOrPut(n.pitch) { CharArray(steps) { '-' } }
            if (row[i] == '-' || Rhythm.velocity(c)!! > Rhythm.velocity(row[i])!!) row[i] = c
        }
        return Stored(PREFIX + System.currentTimeMillis().toString(36), name.ifBlank { "My rhythm" }, styleFor(track.presetId).name,
            num, den, stepsPerBar, p.tempo.roundToInt(), track.presetId ?: "drums.acoustic", lines.mapValues { String(it.value) })
    }

    fun save(dir: File, s: Stored): List<Rhythm> {
        val all = listOf(s) + stored(dir).filter { it.id != s.id }
        store(dir, all)
        return all.map(::toRhythm).also { RhythmLibrary.mine = it }
    }

    fun delete(dir: File, id: String): List<Rhythm> {
        val all = stored(dir).filter { it.id != id }
        store(dir, all)
        return all.map(::toRhythm).also { RhythmLibrary.mine = it }
    }
}
