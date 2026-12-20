package studio.nigun.ui.perform

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import studio.nigun.arranger.ChordMode
import studio.nigun.model.ScaleType

/**
 * A ready-to-play setup: one tap loads the instrument, the band style, tempo, maqam, the balance of
 * band/drums/melody, the hall, and (for band scenes) starts the band.
 */
@Serializable
data class Scene(
    val id: String,
    val nameEn: String,
    val nameHe: String,
    /** melody instrument (preset id) */
    val presetId: String,
    /** band style id, or null for an instrument on its own */
    val styleId: String? = null,
    val tempo: Int = 100,
    val scale: String = ScaleType.MAJOR.name,
    val root: Int = 0,
    val chordMode: String = ChordMode.FINGERED.name,
    val bandDb: Float = 0f,
    val drumsDb: Float = 0f,
    val melodyDb: Float = 0f,
    /** reverb space key (room, hall, wedding, sanctuary, plate) or null to leave the mix alone */
    val space: String? = null,
    /** start the band at once (true for band scenes) */
    val start: Boolean = true,
    val user: Boolean = false,
)

object Scenes {
    val builtIn: List<Scene> = listOf(
        Scene("scene.hasidic", "Hasidic wedding", "חתונה חסידית", "klezmer.clarinet", "hasidic.wedding", 144,
            ScaleType.SHTAYGER_AHAVA_RABBAH.name, 2, bandDb = 0f, drumsDb = -1f, melodyDb = 1f, space = "wedding"),
        Scene("scene.nigun", "Slow nigun", "ניגון איטי", "klezmer.violin", "hasidic.slow_nigun", 66,
            ScaleType.MINOR.name, 9, bandDb = -2f, drumsDb = -4f, melodyDb = 2f, space = "sanctuary"),
        Scene("scene.rast", "Mizrahi in Rast", "מזרחי ראסט", "violin.arabic.tarab", "mizrahi.wedding_rast", 124,
            ScaleType.MAQAM_RAST.name, 0, bandDb = 0f, drumsDb = 0f, melodyDb = 1f, space = "wedding"),
        Scene("scene.dabke", "Dabke", "דבקה", "mizmar", "oriental.dabke", 116,
            ScaleType.MAQAM_BAYATI.name, 2, bandDb = 0f, drumsDb = 1f, melodyDb = 0f, space = "wedding"),
        Scene("scene.piano", "Piano alone", "פסנתר לבד", "piano.grand", null, 90,
            ScaleType.MAJOR.name, 0, chordMode = ChordMode.OFF.name, space = "hall", start = false),
        Scene("scene.pop", "Pop", "פופ", "keys.tine", "pop.8beat", 104, ScaleType.MAJOR.name, 0, space = "room"),
        Scene("scene.jazz", "Jazz", "ג'אז", "wind.altosax", "jazz.swing", 132, ScaleType.MAJOR.name, 5, bandDb = -1f, space = "room"),
    )

    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    fun decode(s: String?): List<Scene> = runCatching { json.decodeFromString<List<Scene>>(s ?: "") }.getOrDefault(emptyList())
    fun encode(list: List<Scene>): String = json.encodeToString(kotlinx.serialization.builtins.ListSerializer(Scene.serializer()), list)
}
