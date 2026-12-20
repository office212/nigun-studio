package studio.nigun.model

import kotlinx.serialization.Serializable
import studio.nigun.audio.MasterParam
import studio.nigun.audio.TrackParam

@Serializable
enum class TrackType { INSTRUMENT, DRUMS, AUDIO, SAMPLER }

@Serializable
enum class ClipKind { MIDI, AUDIO }

@Serializable
data class Note(val pitch: Int, val start: Long, val length: Long, val velocity: Float) {
    val end: Long get() = start + length
}

@Serializable
data class AutoPoint(val tick: Long, val value: Float)

@Serializable
data class AutomationLane(val param: String, val points: List<AutoPoint> = emptyList(), val enabled: Boolean = true)

@Serializable
data class Clip(
    val id: String,
    val kind: ClipKind,
    val start: Long,
    val length: Long,
    val name: String = "",
    /** MIDI: notes repeat every `loopLength` ticks inside the clip (extend = loop the content). */
    val loopLength: Long = length,
    val notes: List<Note> = emptyList(),
    // audio
    val sampleId: Int = -1,
    /** frames skipped at the start of the sample (trim and latency compensation) */
    val sampleOffset: Long = 0,
    val gainDb: Float = 0f,
    val fadeIn: Long = 0,
    val fadeOut: Long = 0,
    /** composer role ("chords", "bass", "drums", "melody") so variations can find their clip */
    val role: String? = null,
    /** audio: the unprocessed recording, kept so noise reduction / pitch correction can be undone */
    val originalSampleId: Int = -1,
) {
    val end: Long get() = start + length
}

@Serializable
data class Track(
    val id: String,
    val name: String,
    val type: TrackType,
    val slot: Int,
    val color: Int = 0,
    val presetId: String? = null,
    /** Parameter values by TrackParam name. Missing entries use the engine default. */
    val params: Map<String, Float> = emptyMap(),
    val clips: List<Clip> = emptyList(),
    val automation: List<AutomationLane> = emptyList(),
    val armed: Boolean = false,
    val samplerSampleId: Int = -1,
    val slices: List<Float> = emptyList(),
    /** earlier takes recorded over the same place (newest first); not played, kept to choose from */
    val takes: List<Clip> = emptyList(),
) {
    fun param(p: TrackParam): Float = params[p.name] ?: p.def
    fun withParam(p: TrackParam, v: Float): Track = copy(params = params + (p.name to p.clamp(v)))
    fun paramArray(): FloatArray = FloatArray(TrackParam.entries.size) { param(TrackParam.entries[it]) }
}

@Serializable
data class SampleRef(
    val id: Int,
    /** path relative to the project folder, e.g. "audio/rec-1.wav" */
    val file: String,
    val frames: Long,
    val name: String = "",
)

@Serializable
data class Project(
    val formatVersion: Int = FORMAT_VERSION,
    val id: String,
    val name: String,
    val createdAt: Long = 0,
    val modifiedAt: Long = 0,
    val tempo: Float = 120f,
    val timeSigNum: Int = 4,
    val timeSigDen: Int = 4,
    val keyRoot: Int = 0,
    val scale: ScaleType = ScaleType.MAJOR,
    val loopEnabled: Boolean = false,
    val loopStart: Long = 0,
    val loopEnd: Long = PPQ * 16L,
    val metronome: Boolean = false,
    val countInBars: Int = 1,
    val tracks: List<Track> = emptyList(),
    val master: Map<String, Float> = emptyMap(),
    val samples: List<SampleRef> = emptyList(),
    val nextSampleId: Int = 0,
    val playhead: Long = 0,
    val composer: studio.nigun.composer.ComposerMeta? = null,
    /** Hand-tuned cents per pitch class (C..B). When set it replaces the scale's own tuning. */
    val customCents: List<Float>? = null,
    /**
     * Ascending / descending / both (auto by melodic direction) form of a maqam that descends
     * differently (Rast, Nahawand). Missing in older projects, which load as AUTO.
     */
    val descent: Descent = Descent.AUTO,
    /**
     * Whose intonation the maqam is played in (Levantine, Egyptian, Iraqi, Turkish): they tune the neutral
     * degrees differently (docs/MAQAMAT.md). Missing in older projects, which load as LEVANTINE.
     */
    val school: TuningSchool = TuningSchool.LEVANTINE,
    /**
     * The player's own fine tuning per maqam (by maqam id): 12 offsets in cents by semitone above the
     * tonic, added to the maqam's tuning in the chosen school. Kept per maqam, so switching maqam and
     * back keeps it. Qanun mandals write here too. Missing in older projects (= none).
     */
    val maqamOffsets: Map<String, List<Float>> = emptyMap(),
    /**
     * The chord track: the band's chords as played (chord buttons or the left hand) while recording on the
     * Play screen, editable afterwards. Missing in older projects (= empty).
     */
    val chordTrack: ChordTrack = ChordTrack(),
    /**
     * The same for a scale that is not a maqam (major, minor, the shtaygers), by ScaleType name: 12 offsets
     * in cents by semitone above the key, set by the quarter-tone buttons (a half-flat E in a Hasidic tune).
     * Missing in older projects (= none).
     */
    val scaleOffsets: Map<String, List<Float>> = emptyMap(),
) {
    /**
     * Effective tuning (cents per pitch class) the engine plays with: the hand-set table if any, else the
     * maqam's tuning in the project's school (both forms; see [MaqamTuning.table]) plus the player's offsets,
     * else the scale's own (24-tone) offsets plus the player's ([scaleOffsets]).
     */
    fun tuning(): FloatArray = customCents?.takeIf { it.size == 12 }?.toFloatArray()
        ?: Maqamat.forScale(scale)?.let { m -> MaqamTuning.table(m, keyRoot, school, descent, maqamOffsets[m.id]) }
        ?: scale.tuningCents(keyRoot).also { t ->
            scaleOffsets[scale.name]?.takeIf { it.size == 12 }?.let { o -> for (k in 0 until 12) t[Math.floorMod(keyRoot + k, 12)] += o[k] }
        }
    val beatTicks: Long get() = PPQ * 4L / timeSigDen
    val barTicks: Long get() = beatTicks * timeSigNum
    fun master(p: MasterParam): Float = when (p) {
        MasterParam.TEMPO -> tempo
        MasterParam.METRONOME_ON -> if (metronome) 1f else 0f
        else -> master[p.name] ?: p.def
    }
    fun withMaster(p: MasterParam, v: Float) = copy(master = master + (p.name to p.clamp(v)))
    fun track(id: String?): Track? = tracks.firstOrNull { it.id == id }
    fun freeSlot(): Int? = (0 until studio.nigun.arranger.ArrangerApi.LIVE_SLOT).firstOrNull { s -> tracks.none { it.slot == s } }
    /** End of the last clip, at least one bar. */
    fun contentEnd(): Long = maxOf(barTicks, tracks.flatMap { it.clips }.maxOfOrNull { it.end } ?: 0L)
    fun ticksToSeconds(t: Long): Double = t.toDouble() / PPQ * 60.0 / tempo
    fun updateTrack(id: String, f: (Track) -> Track) = copy(tracks = tracks.map { if (it.id == id) f(it) else it })

    companion object { const val FORMAT_VERSION = 1 }
}

/**
 * One chord of the chord track at [tick] (song ticks): [root] / [bass] pitch classes, [type] a
 * studio.nigun.arranger.ChordType name (ROOT = a maqam centre: the band's drone and bass on that note).
 * [maqam]: the band modulated into this maqam (id) here.
 */
@Serializable
data class ChordMark(val tick: Long, val root: Int, val type: String = "MAJ", val bass: Int = -1, val maqam: String? = null)

/**
 * A band take recorded on the Play screen: the style, where it ran, and the tracks its parts became
 * (part index -> track id), so the band can be arranged again from an edited chord track.
 */
@Serializable
data class BandTakeRef(
    val styleId: String, val start: Long, val end: Long, val parts: Map<Int, String> = emptyMap(), val variation: Int = 0,
    /** key and scale (ScaleType name) the take started in */
    val keyRoot: Int = 0, val scale: String = "MAJOR",
)

@Serializable
data class ChordTrack(val marks: List<ChordMark> = emptyList(), val takes: List<BandTakeRef> = emptyList()) {
    /** the chord sounding at [tick] (the last mark at or before it) */
    fun at(tick: Long): ChordMark? = marks.lastOrNull { it.tick <= tick }
    fun sorted(): ChordTrack = copy(marks = marks.sortedBy { it.tick })
}

/**
 * The descent choice of the project, for the UI toggle (no ViewModel needed):
 * `vm.edit { it.withDescent(Descent.DESCENDING) }`. The composer reads it through
 * [studio.nigun.composer.ComposeSettings.descent] (`settings.copy(descent = project.descent)`), the
 * arranger snaps maqam phrases into [scaleMask].
 */
fun Project.withDescent(mode: Descent): Project = copy(descent = mode)

/** Keys of the project's scale relative to [Project.keyRoot] (bit per semitone) in the form(s) its descent choice allows. */
fun Project.scaleMask(): Int = scale.mask(descent)

/** True when [pitch] belongs to the project's scale in the allowed form(s). */
fun Project.inScale(pitch: Int): Boolean = scale.contains(keyRoot, pitch, descent)

fun newId(): String = java.util.UUID.randomUUID().toString().substring(0, 12)

/** Track colours (indices into the theme palette). */
const val TRACK_COLOR_COUNT = 8
