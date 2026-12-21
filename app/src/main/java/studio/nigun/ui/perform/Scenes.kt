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
    /** ChordMode name for this scene, or "" = the player's own choice (chord buttons on a new install, the left hand if chosen) */
    val chordMode: String = "",
    val bandDb: Float = 0f,
    val drumsDb: Float = 0f,
    val melodyDb: Float = 0f,
    /** reverb space key (room, hall, wedding, sanctuary, plate) or null to leave the mix alone */
    val space: String? = null,
    /** start the band at once (true for band scenes) */
    val start: Boolean = true,
    val user: Boolean = false,
    /**
     * The scene's quarter tones: 12 offsets in cents by semitone above [root], added to the scale's (maqam's)
     * own tuning, as the quarter-tone buttons set them. null = the scale's own (older scenes, built-in ones).
     */
    val quarterTones: List<Float>? = null,
)

object Scenes {
    /**
     * Round 6: the balances were measured scene by scene (SceneBalanceTest: the same 16-beat melody on
     * the scene's instrument over its band, BS.1770): in 8 of the 13 band scenes the player was less
     * than 2 LU over the band (Mizrahi in Rast -0.7, takht 0.0, sama'i +0.1, Levantine wedding +0.4,
     * pop -0.3, jazz +0.8, dabke +0.9, modern Mizrahi +1.7). The melody comes up (its fader + 2 dB in
     * those scenes) and, where that was not enough, the band (not the drums' groove alone) comes down
     * 1 dB; every band scene now puts the player at least 2 LU in front (docs/SOUND_RANKING.md, round 6).
     */
    val builtIn: List<Scene> = listOf(
        Scene("scene.hasidic", "Hasidic wedding", "חתונה חסידית", "klezmer.clarinet", "hasidic.wedding", 144,
            ScaleType.SHTAYGER_AHAVA_RABBAH.name, 2, bandDb = 0f, drumsDb = -1f, melodyDb = 1f, space = "wedding"),
        Scene("scene.nigun", "Slow nigun", "ניגון איטי", "klezmer.violin", "hasidic.slow_nigun", 66,
            ScaleType.MINOR.name, 9, bandDb = -2f, drumsDb = -4f, melodyDb = 2f, space = "sanctuary"),
        Scene("scene.rast", "Mizrahi in Rast", "מזרחי ראסט", "violin.arabic.tarab", "mizrahi.wedding_rast", 124,
            ScaleType.MAQAM_RAST.name, 0, bandDb = -1f, drumsDb = -1f, melodyDb = 3f, space = "wedding"),
        Scene("scene.dabke", "Dabke", "דבקה", "mizmar", "wedding.dabke", 124,
            ScaleType.MAQAM_BAYATI.name, 2, chordMode = ChordMode.OFF.name, bandDb = 0f, drumsDb = 0f, melodyDb = 2f, space = "wedding"),
        // ---- Arabic (the takht and the weddings; taqsim scenes play in free time with a drone that follows you)
        Scene("scene.takht", "Classical takht", "טאח'ת קלאסי", "violin.arabic.tarab", "takht.classic", 96,
            ScaleType.MAQAM_BAYATI.name, 2, chordMode = ChordMode.OFF.name, bandDb = -2f, drumsDb = -2f, melodyDb = 3f, space = "hall"),
        Scene("scene.taqsim_oud", "Oud taqsim", "תקסים עוד", "world.oud", "taqsim.bayati", 60,
            ScaleType.MAQAM_BAYATI.name, 2, chordMode = ChordMode.OFF.name, bandDb = -3f, melodyDb = 3f, space = "hall"),
        Scene("scene.taqsim_qanun", "Qanun taqsim", "תקסים קאנון", "world.qanun", "taqsim.rast", 60,
            ScaleType.MAQAM_RAST.name, 0, chordMode = ChordMode.OFF.name, bandDb = -3f, melodyDb = 2f, space = "hall"),
        Scene("scene.levant_wedding", "Levantine wedding", "חתונה לבנטינית", "mizmar", "wedding.levant", 132,
            ScaleType.MAQAM_RAST.name, 0, chordMode = ChordMode.OFF.name, bandDb = 0f, drumsDb = 0f, melodyDb = 2f, space = "wedding"),
        Scene("scene.samai", "Sama'i", "סמאעי", "violin.arabic.tarab", "takht.samai", 110,
            ScaleType.MAQAM_RAST.name, 0, chordMode = ChordMode.OFF.name, bandDb = -2f, drumsDb = -2f, melodyDb = 3f, space = "hall"),
        Scene("scene.muwashshah", "Muwashshah", "מוושח", "wind.ney", "takht.muwashshah", 104,
            ScaleType.MAQAM_HIJAZ.name, 2, chordMode = ChordMode.OFF.name, bandDb = -1f, drumsDb = -2f, melodyDb = 1f, space = "hall"),
        Scene("scene.mizrahi_synth", "Modern Mizrahi", "מזרחי מודרני", "lead.mizrahi", "mizrahi.synth_maqam", 104,
            ScaleType.MAQAM_RAST.name, 0, chordMode = ChordMode.OFF.name, bandDb = 0f, drumsDb = 0f, melodyDb = 2f, space = "room"),
        Scene("scene.piano", "Piano alone", "פסנתר לבד", "piano.grand", null, 90,
            ScaleType.MAJOR.name, 0, chordMode = ChordMode.OFF.name, space = "hall", start = false),
        Scene("scene.pop", "Pop", "פופ", "keys.tine", "pop.8beat", 104, ScaleType.MAJOR.name, 0, bandDb = -1f, drumsDb = -1f, melodyDb = 2f, space = "room"),
        Scene("scene.jazz", "Jazz", "ג'אז", "wind.altosax", "jazz.swing", 132, ScaleType.MAJOR.name, 5, bandDb = -1f, melodyDb = 2f, space = "room"),
    )

    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    fun decode(s: String?): List<Scene> = runCatching { json.decodeFromString<List<Scene>>(s ?: "") }.getOrDefault(emptyList())
    fun encode(list: List<Scene>): String = json.encodeToString(kotlinx.serialization.builtins.ListSerializer(Scene.serializer()), list)
}
