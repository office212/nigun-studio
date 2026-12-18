package studio.nigun.instruments

import studio.nigun.audio.TrackParam
import studio.nigun.audio.TrackParam.*
import studio.nigun.model.TrackType

object Kind {
    const val ANALOG = 0
    const val FM = 1
    const val PLUCK = 2
    const val ORGAN = 3
    const val PIANO = 4
    const val FORMANT = 5
    const val DRUMS = 6
    const val SAMPLER = 7
}

enum class Family { PIANO, KEYS, ORGAN, STRINGS, CHOIR, GUITAR, BASS, WIND, WORLD, MALLETS, LEAD, PAD, SYNTH, DRUMS, SAMPLER,
    /** Middle Eastern / Arabic instruments */
    ORIENTAL_STRINGS, ORIENTAL_WIND, ORIENTAL_PERCUSSION,
    /** Hasidic and klezmer band */
    KLEZMER }

data class Preset(
    val id: String,
    val family: Family,
    val en: String,
    val he: String,
    val params: Map<TrackParam, Float>,
    /**
     * Which physical instrument this preset is, e.g. "oud", "darbuka", "organ.tonewheel". The Play
     * screen draws that instrument. See InstrumentIds for the list; blank = derive from the kind.
     */
    val instrument: String = "",
) {
    val instrumentId: String get() = instrument.ifBlank { InstrumentIds.forKind(kind, family) }
    val kind: Int get() = (params[KIND] ?: 0f).toInt()
    val trackType: TrackType get() = when (kind) {
        Kind.DRUMS -> TrackType.DRUMS
        Kind.SAMPLER -> TrackType.SAMPLER
        else -> TrackType.INSTRUMENT
    }
    fun name(hebrew: Boolean) = if (hebrew) he else en
    /** Full parameter map by name (defaults for everything not set by the preset). */
    fun toParamMap(): Map<String, Float> = TrackParam.entries.associate { it.name to (params[it] ?: it.def) }
}

/** FM ratio knob value for an exact ratio from the engine's table. */
private val fmRatios = floatArrayOf(0.5f, 1f, 1.5f, 2f, 2.5f, 3f, 3.5f, 4f, 5f, 6f, 7f, 8f, 9f, 11f, 14f, 16f)
private fun ratio(r: Float): Float = (fmRatios.indexOfFirst { it >= r }.coerceAtLeast(0) + 0.5f) / 16f

private fun p(vararg pairs: Pair<TrackParam, Float>) = mapOf(*pairs)

object Presets {
    private val reverbSmall = p(REV_ON to 1f, REV_SIZE to 0.35f, REV_MIX to 0.18f)
    private val reverbHall = p(REV_ON to 1f, REV_SIZE to 0.75f, REV_MIX to 0.3f)
    private val chorus = p(CHO_ON to 1f, CHO_RATE to 0.7f, CHO_DEPTH to 0.5f, CHO_MIX to 0.45f)
    private val vibrato = p(LFO_RATE to 5.2f, LFO_DELAY to 0.35f, LFO_PITCH to 14f)

    private fun piano(id: String, en: String, he: String, vararg x: Pair<TrackParam, Float>, fx: Map<TrackParam, Float> = reverbSmall) =
        Preset(id, Family.PIANO, en, he, p(KIND to Kind.PIANO.toFloat(), K1 to 0.6f, K2 to 0.6f, K3 to 0.35f, K4 to 0.25f,
            K5 to 0.5f, K6 to 0.7f, K7 to 0.3f, CUTOFF to 18000f, VEL_SENS to 0.85f) + fx + mapOf(*x))
    private fun fm(id: String, fam: Family, en: String, he: String, vararg x: Pair<TrackParam, Float>, fx: Map<TrackParam, Float> = reverbSmall) =
        Preset(id, fam, en, he, p(KIND to Kind.FM.toFloat(), CUTOFF to 16000f, K8 to 0.7f, OSC2_LEVEL to 0f) + fx + mapOf(*x))
    private fun pluck(id: String, fam: Family, en: String, he: String, vararg x: Pair<TrackParam, Float>, fx: Map<TrackParam, Float> = reverbSmall) =
        Preset(id, fam, en, he, p(KIND to Kind.PLUCK.toFloat(), CUTOFF to 18000f, AMP_R to 0.15f, VEL_SENS to 0.6f) + fx + mapOf(*x))
    private fun organ(id: String, en: String, he: String, bars: String, vararg x: Pair<TrackParam, Float>, fx: Map<TrackParam, Float> = chorus) =
        Preset(id, Family.ORGAN, en, he, p(KIND to Kind.ORGAN.toFloat(), AMP_A to 0.004f, AMP_D to 1f, AMP_S to 1f, AMP_R to 0.06f,
            CUTOFF to 18000f, VEL_SENS to 0f, OSC2_LEVEL to 0f, NOISE_LEVEL to 0.2f, LFO_RATE to 6.5f, LFO_PITCH to 6f) + fx +
            bars.mapIndexed { i, c -> TrackParam.valueOf("K${i + 1}") to (c - '0') / 8f }.toMap() + mapOf(*x))
    private fun analog(id: String, fam: Family, en: String, he: String, vararg x: Pair<TrackParam, Float>, fx: Map<TrackParam, Float> = emptyMap()) =
        Preset(id, fam, en, he, p(KIND to Kind.ANALOG.toFloat()) + fx + mapOf(*x))
    private fun voice(id: String, en: String, he: String, vararg x: Pair<TrackParam, Float>) =
        Preset(id, Family.CHOIR, en, he, p(KIND to Kind.FORMANT.toFloat(), OSC1_WAVE to 1f, UNISON to 5f, UNISON_DETUNE to 14f,
            UNISON_SPREAD to 0.8f, AMP_A to 0.35f, AMP_D to 1f, AMP_S to 0.9f, AMP_R to 0.8f, CUTOFF to 7000f, K1 to 0f, K2 to 0.15f,
            K3 to 0.5f, LFO_RATE to 4.8f, LFO_DELAY to 0.5f, LFO_PITCH to 10f, VEL_SENS to 0.4f) + reverbHall + mapOf(*x))
    private fun drums(id: String, en: String, he: String, kit: Int, vararg x: Pair<TrackParam, Float>) =
        Preset(id, Family.DRUMS, en, he, p(KIND to Kind.DRUMS.toFloat(), K1 to kit / 4f, K2 to 0.5f, K3 to 0.5f, K4 to 0.5f,
            VEL_SENS to 1f) + mapOf(*x))

    val all: List<Preset> = listOf(
        // ---------------- pianos (modal synthesis, no samples)
        piano("piano.grand", "Concert Grand", "פסנתר כנף"),
        piano("piano.bright", "Bright Pop Piano", "פסנתר פופ בהיר", K1 to 0.88f, K5 to 0.6f, EQ_ON to 1f, EQ_HIGH_G to 3f),
        piano("piano.felt", "Soft Felt Piano", "פסנתר לבד רך", K1 to 0.12f, K5 to 0.2f, K7 to 0.55f, CUTOFF to 3200f),
        piano("piano.honky", "Honky-Tonk", "פסנתר בר", K1 to 0.7f, K4 to 1f, K3 to 0.5f),
        piano("piano.upright", "Lo-fi Upright", "פסנתר זקוף לו-פיי", K1 to 0.45f, K4 to 0.55f, SAT_ON to 1f, SAT_DRIVE to 0.35f,
            FLT_ON to 1f, FLT_FX_CUTOFF to 5500f, CHO_ON to 1f, CHO_DEPTH to 0.2f, CHO_MIX to 0.3f),
        piano("piano.dark", "Dark Cinematic Piano", "פסנתר קולנועי כהה", K1 to 0.3f, K2 to 0.9f, K6 to 1f, CUTOFF to 4500f, fx = reverbHall),
        // ---------------- electric pianos and keys (FM)
        fm("keys.tine", Family.KEYS, "Tine Electric Piano", "פסנתר חשמלי", K1 to ratio(1f), K2 to 0.2f, K3 to 0.45f, K5 to 0.45f, K6 to 0.4f,
            K7 to 0.05f, AMP_A to 0.002f, AMP_D to 2.5f, AMP_S to 0.35f, AMP_R to 0.4f, LFO_AMP to 0.18f, LFO_RATE to 4.5f, fx = chorus + reverbSmall),
        fm("keys.wurl", Family.KEYS, "Reed Electric Piano", "פסנתר חשמלי לשונית", K1 to ratio(1f), K2 to 0.33f, K3 to 0.3f, K4 to 0.35f,
            K5 to 0.2f, AMP_D to 1.6f, AMP_S to 0.4f, AMP_R to 0.3f, SAT_ON to 1f, SAT_DRIVE to 0.4f),
        fm("keys.glass", Family.KEYS, "Glass Keys", "קלידי זכוכית", K1 to ratio(14f), K2 to 0.12f, K3 to 0.5f, AMP_D to 2f, AMP_S to 0.2f,
            AMP_R to 0.8f, fx = reverbHall),
        fm("keys.clav", Family.KEYS, "Funky Clav", "קלביה פאנקי", K1 to ratio(3f), K2 to 0.35f, K3 to 0.2f, K4 to 0.5f, AMP_D to 0.5f,
            AMP_S to 0.2f, AMP_R to 0.08f, FILTER_TYPE to 1f, CUTOFF to 250f, fx = emptyMap()),
        analog("keys.harpsi", Family.KEYS, "Harpsichord", "צ'מבלו", OSC1_WAVE to 2f, PULSE_WIDTH to 0.18f, OSC2_WAVE to 1f, OSC2_SEMI to 12f,
            OSC2_LEVEL to 0.4f, CUTOFF to 3500f, FILTER_ENV to 2f, FLT_D to 0.3f, FLT_S to 0.2f, AMP_A to 0.001f, AMP_D to 1.4f, AMP_S to 0f,
            AMP_R to 0.25f, fx = reverbSmall),
        // ---------------- organs (drawbars)
        organ("organ.jazz", "Jazz Organ", "אורגן ג'אז", "888000000", OSC2_LEVEL to 0.6f, NOISE_LEVEL to 0.35f),
        organ("organ.gospel", "Gospel Full Organ", "אורגן גוספל מלא", "888888888", SAT_ON to 1f, SAT_DRIVE to 0.3f),
        organ("organ.rock", "Rock Organ", "אורגן רוק", "888800000", DIST_ON to 1f, DIST_DRIVE to 0.25f, DIST_TONE to 0.5f, DIST_MIX to 0.6f),
        organ("organ.soft", "Soft Flute Organ", "אורגן חלילים רך", "008400000", NOISE_LEVEL to 0f),
        organ("organ.church", "Church Pipe Organ", "אורגן כנסייה", "508604003", AMP_A to 0.06f, AMP_R to 0.5f, NOISE_LEVEL to 0f,
            LFO_PITCH to 0f, fx = reverbHall),
        // ---------------- strings
        analog("str.ensemble", Family.STRINGS, "String Ensemble", "אנסמבל מיתרים", OSC1_WAVE to 1f, UNISON to 7f, UNISON_DETUNE to 16f,
            UNISON_SPREAD to 0.9f, CUTOFF to 4200f, KEY_TRACK to 0.6f, AMP_A to 0.35f, AMP_D to 1f, AMP_S to 0.9f, AMP_R to 0.7f,
            LFO_RATE to 5f, LFO_DELAY to 0.4f, LFO_PITCH to 6f, VEL_SENS to 0.4f, fx = chorus + reverbHall),
        analog("str.slow", Family.STRINGS, "Slow Strings", "מיתרים איטיים", OSC1_WAVE to 1f, UNISON to 7f, UNISON_DETUNE to 20f,
            UNISON_SPREAD to 1f, CUTOFF to 3000f, AMP_A to 1.2f, AMP_S to 1f, AMP_R to 1.5f, LFO_RATE to 0.2f, LFO_CUTOFF to 0.4f,
            fx = chorus + reverbHall),
        analog("str.pizz", Family.STRINGS, "Pizzicato", "פיציקטו", OSC1_WAVE to 1f, UNISON to 3f, CUTOFF to 1800f, FILTER_ENV to 2.5f,
            FLT_D to 0.12f, FLT_S to 0f, AMP_A to 0.002f, AMP_D to 0.3f, AMP_S to 0f, AMP_R to 0.15f, fx = reverbHall),
        analog("str.cello", Family.STRINGS, "Cello Section", "צ'לו", OSC1_WAVE to 1f, OSC1_OCT to -1f, UNISON to 5f, UNISON_DETUNE to 10f,
            CUTOFF to 1900f, AMP_A to 0.25f, AMP_S to 0.95f, AMP_R to 0.6f, LFO_RATE to 5f, LFO_DELAY to 0.4f, LFO_PITCH to 9f, fx = reverbHall),
        analog("str.violin", Family.STRINGS, "Solo Violin", "כינור סולו", OSC1_WAVE to 1f, OSC2_WAVE to 2f, OSC2_LEVEL to 0.25f, PULSE_WIDTH to 0.3f,
            CUTOFF to 3600f, RESONANCE to 0.25f, AMP_A to 0.12f, AMP_S to 0.9f, AMP_R to 0.35f, MONO to 1f, GLIDE to 0.06f,
            LFO_RATE to 5.6f, LFO_DELAY to 0.25f, LFO_PITCH to 22f, EQ_ON to 1f, EQ_MID2_F to 2800f, EQ_MID2_G to 4f, fx = reverbHall),
        analog("str.tremolo", Family.STRINGS, "Tremolo Strings", "מיתרים טרמולו", OSC1_WAVE to 1f, UNISON to 6f, UNISON_DETUNE to 14f,
            CUTOFF to 3800f, AMP_A to 0.2f, AMP_S to 1f, AMP_R to 0.6f, LFO_RATE to 9f, LFO_AMP to 0.6f, fx = reverbHall),
        // ---------------- choir (formant synthesis)
        voice("choir.aah", "Choir Aah", "מקהלה אָה"),
        voice("choir.ooh", "Choir Ooh", "מקהלה אוּ", K1 to 1f),
        voice("choir.female", "Female Voices", "קולות נשים", K1 to 0.2f, K3 to 0.85f),
        voice("choir.chant", "Male Chant", "שירת גברים", OSC1_OCT to -1f, K1 to 0.75f, K3 to 0.15f, UNISON to 4f),
        voice("choir.breath", "Breathy Voices", "קולות נשימה", K1 to 0.35f, K2 to 0.6f, AMP_A to 0.8f),
        // ---------------- guitars (Karplus-Strong)
        pluck("gtr.nylon", Family.GUITAR, "Nylon Guitar", "גיטרה קלאסית", K1 to 0.42f, K2 to 0.45f, K3 to 0.2f, K4 to 0.55f, K5 to 0.75f),
        pluck("gtr.steel", Family.GUITAR, "Steel Acoustic", "גיטרה אקוסטית", K1 to 0.78f, K2 to 0.22f, K3 to 0.15f, K4 to 0.65f, K5 to 0.5f,
            fx = reverbSmall + p(CHO_ON to 1f, CHO_DEPTH to 0.15f, CHO_MIX to 0.25f)),
        pluck("gtr.clean", Family.GUITAR, "Clean Electric", "גיטרה חשמלית נקייה", K1 to 0.6f, K2 to 0.3f, K3 to 0.3f, K4 to 0.75f, K5 to 0f,
            fx = chorus + p(DLY_ON to 1f, DLY_MIX to 0.18f, DLY_FEEDBACK to 0.25f)),
        pluck("gtr.crunch", Family.GUITAR, "Crunch Guitar", "גיטרה קראנץ'", K1 to 0.65f, K2 to 0.28f, K3 to 0.25f, K4 to 0.8f, K5 to 0f,
            fx = p(DIST_ON to 1f, DIST_DRIVE to 0.55f, DIST_TONE to 0.45f, EQ_ON to 1f, EQ_MID1_F to 800f, EQ_MID1_G to 3f) + reverbSmall),
        pluck("gtr.lead", Family.GUITAR, "Lead Distortion", "גיטרה מעוותת", K1 to 0.7f, K2 to 0.2f, K3 to 0.3f, K4 to 0.95f, K5 to 0f,
            fx = p(DIST_ON to 1f, DIST_DRIVE to 0.9f, DIST_TONE to 0.55f, DLY_ON to 1f, DLY_MIX to 0.25f) + reverbSmall),
        pluck("gtr.mute", Family.GUITAR, "Muted Funk Guitar", "גיטרה מושתקת", K1 to 0.6f, K2 to 0.5f, K3 to 0.35f, K4 to 0.05f, AMP_R to 0.04f,
            fx = p(COMP_ON to 1f, COMP_THRESH to -24f, COMP_RATIO to 4f)),
        pluck("gtr.12", Family.GUITAR, "Twelve-String", "גיטרה 12 מיתרים", K1 to 0.85f, K2 to 0.18f, K3 to 0.12f, K4 to 0.7f, K5 to 0.4f,
            fx = p(CHO_ON to 1f, CHO_DEPTH to 0.8f, CHO_MIX to 0.6f, CHO_RATE to 0.4f) + reverbSmall),
        // ---------------- basses
        pluck("bass.finger", Family.BASS, "Finger Bass", "בס אצבעות", K1 to 0.32f, K2 to 0.6f, K3 to 0.25f, K4 to 0.5f, K5 to 0.3f,
            fx = p(COMP_ON to 1f, COMP_THRESH to -20f, COMP_RATIO to 3f)),
        pluck("bass.pick", Family.BASS, "Pick Bass", "בס מפרט", K1 to 0.62f, K2 to 0.4f, K3 to 0.12f, K4 to 0.45f,
            fx = p(COMP_ON to 1f, SAT_ON to 1f, SAT_DRIVE to 0.3f)),
        pluck("bass.upright", Family.BASS, "Upright Bass", "קונטרבס", K1 to 0.28f, K2 to 0.72f, K3 to 0.3f, K4 to 0.35f, K5 to 0.85f),
        analog("bass.synth", Family.BASS, "Classic Synth Bass", "בס סינתיסייזר", OSC1_WAVE to 1f, SUB_LEVEL to 0.5f, CUTOFF to 500f,
            RESONANCE to 0.3f, FILTER_ENV to 3f, FLT_D to 0.25f, FLT_S to 0.2f, AMP_A to 0.002f, AMP_D to 0.4f, AMP_S to 0.7f, AMP_R to 0.12f,
            MONO to 1f, GLIDE to 0.03f, KEY_TRACK to 0.3f),
        analog("bass.808", Family.BASS, "Sub 808", "סאב 808", OSC1_WAVE to 0f, CUTOFF to 18000f, AMP_A to 0.002f, AMP_D to 1.8f, AMP_S to 0.5f,
            AMP_R to 0.3f, MONO to 1f, GLIDE to 0.05f, fx = p(SAT_ON to 1f, SAT_DRIVE to 0.45f)),
        analog("bass.acid", Family.BASS, "Acid Bass", "בס אסיד", OSC1_WAVE to 1f, CUTOFF to 380f, RESONANCE to 0.85f, FILTER_ENV to 4f,
            FLT_D to 0.18f, FLT_S to 0.05f, AMP_S to 0.8f, AMP_R to 0.08f, MONO to 1f, GLIDE to 0.06f, fx = p(DIST_ON to 1f, DIST_DRIVE to 0.3f, DIST_MIX to 0.5f)),
        analog("bass.reese", Family.BASS, "Reese Bass", "בס ריס", OSC1_WAVE to 1f, OSC2_WAVE to 1f, OSC2_LEVEL to 0.8f, OSC2_DETUNE to 18f,
            UNISON to 3f, UNISON_DETUNE to 10f, CUTOFF to 900f, AMP_S to 1f, AMP_R to 0.2f, MONO to 1f, fx = chorus),
        fm("bass.fm", Family.BASS, "FM Bass", "בס FM", K1 to ratio(1f), K2 to 0.35f, K3 to 0.2f, K4 to 0.3f, AMP_D to 0.8f, AMP_S to 0.4f,
            AMP_R to 0.1f, MONO to 1f, fx = emptyMap()),
        // ---------------- wind and brass
        analog("wind.brass", Family.WIND, "Brass Section", "כלי נשיפה ממתכת", OSC1_WAVE to 1f, UNISON to 3f, UNISON_DETUNE to 8f, CUTOFF to 1300f,
            FILTER_ENV to 2.2f, FLT_A to 0.06f, FLT_D to 0.3f, FLT_S to 0.5f, AMP_A to 0.03f, AMP_S to 0.9f, AMP_R to 0.2f, VEL_SENS to 0.8f,
            LFO_RATE to 5f, LFO_DELAY to 0.4f, LFO_PITCH to 6f, fx = reverbSmall),
        analog("wind.trumpet", Family.WIND, "Trumpet", "חצוצרה", OSC1_WAVE to 1f, CUTOFF to 1700f, RESONANCE to 0.2f, FILTER_ENV to 2.5f,
            FLT_A to 0.04f, FLT_D to 0.2f, FLT_S to 0.6f, AMP_A to 0.03f, AMP_S to 0.9f, AMP_R to 0.12f, MONO to 1f, GLIDE to 0.02f,
            fx = reverbSmall + vibrato),
        analog("wind.horns", Family.WIND, "Soft Horns", "קרנות רכות", OSC1_WAVE to 1f, UNISON to 3f, CUTOFF to 800f, FILTER_ENV to 1f,
            FLT_A to 0.15f, AMP_A to 0.15f, AMP_S to 0.9f, AMP_R to 0.4f, fx = reverbHall),
        analog("wind.flute", Family.WIND, "Flute", "חליל", OSC1_WAVE to 3f, NOISE_LEVEL to 0.1f, CUTOFF to 4500f, AMP_A to 0.07f, AMP_S to 0.9f,
            AMP_R to 0.2f, MONO to 1f, GLIDE to 0.03f, LFO_RATE to 5.2f, LFO_DELAY to 0.35f, LFO_PITCH to 12f, fx = reverbHall),
        analog("wind.ney", Family.WIND, "Ney Flute", "חליל נאי", OSC1_WAVE to 0f, NOISE_LEVEL to 0.3f, CUTOFF to 2600f, RESONANCE to 0.1f,
            AMP_A to 0.12f, AMP_S to 0.9f, AMP_R to 0.3f, MONO to 1f, GLIDE to 0.08f, LFO_RATE to 4.6f, LFO_DELAY to 0.3f, LFO_PITCH to 18f,
            fx = reverbHall),
        analog("wind.clarinet", Family.WIND, "Clarinet", "קלרינט", OSC1_WAVE to 2f, PULSE_WIDTH to 0.5f, CUTOFF to 2200f, KEY_TRACK to 0.8f,
            AMP_A to 0.04f, AMP_S to 0.9f, AMP_R to 0.12f, MONO to 1f, GLIDE to 0.05f, fx = reverbSmall + vibrato),
        analog("wind.sax", Family.WIND, "Saxophone", "סקסופון", OSC1_WAVE to 1f, OSC2_WAVE to 2f, OSC2_LEVEL to 0.35f, CUTOFF to 2400f,
            RESONANCE to 0.3f, FILTER_ENV to 1f, AMP_A to 0.04f, AMP_S to 0.85f, AMP_R to 0.15f, MONO to 1f, GLIDE to 0.04f,
            fx = reverbSmall + vibrato + p(DIST_ON to 1f, DIST_DRIVE to 0.15f, DIST_MIX to 0.4f)),
        analog("wind.harmonica", Family.WIND, "Harmonica", "מפוחית", OSC1_WAVE to 2f, PULSE_WIDTH to 0.28f, NOISE_LEVEL to 0.05f,
            CUTOFF to 2800f, AMP_A to 0.03f, AMP_S to 0.9f, AMP_R to 0.1f, LFO_RATE to 6f, LFO_AMP to 0.15f, fx = reverbSmall),
        analog("wind.accordion", Family.WIND, "Accordion", "אקורדיון", OSC1_WAVE to 1f, OSC2_WAVE to 2f, OSC2_LEVEL to 0.6f, OSC2_DETUNE to 10f,
            CUTOFF to 3200f, AMP_A to 0.03f, AMP_S to 1f, AMP_R to 0.1f, LFO_RATE to 5.5f, LFO_AMP to 0.1f, fx = reverbSmall),
        // ---------------- world plucked strings
        pluck("world.oud", Family.WORLD, "Oud", "עוד", K1 to 0.55f, K2 to 0.55f, K3 to 0.1f, K4 to 0.45f, K5 to 0.95f,
            fx = reverbSmall + p(SAT_ON to 1f, SAT_DRIVE to 0.15f)),
        pluck("world.bouzouki", Family.WORLD, "Bouzouki", "בוזוקי", K1 to 0.85f, K2 to 0.18f, K3 to 0.08f, K4 to 0.6f, K5 to 0.4f,
            fx = reverbSmall + p(CHO_ON to 1f, CHO_DEPTH to 0.6f, CHO_MIX to 0.5f)),
        pluck("world.qanun", Family.WORLD, "Qanun", "קאנון", K1 to 0.9f, K2 to 0.2f, K3 to 0.1f, K4 to 0.6f, K5 to 0.6f,
            fx = reverbHall + p(CHO_ON to 1f, CHO_DEPTH to 0.3f, CHO_MIX to 0.3f)),
        pluck("world.sitar", Family.WORLD, "Sitar-style Strings", "מיתרי סיטאר", K1 to 0.95f, K2 to 0.08f, K3 to 0.05f, K4 to 0.85f, K5 to 0.2f,
            fx = p(EQ_ON to 1f, EQ_MID2_F to 3200f, EQ_MID2_G to 9f, EQ_MID2_Q to 3f, CHO_ON to 1f, CHO_MIX to 0.3f) + reverbSmall),
        pluck("world.harp", Family.WORLD, "Harp", "נבל", K1 to 0.5f, K2 to 0.4f, K3 to 0.45f, K4 to 0.8f, K5 to 0.3f, fx = reverbHall),
        pluck("world.koto", Family.WORLD, "Koto", "קוטו", K1 to 0.72f, K2 to 0.32f, K3 to 0.12f, K4 to 0.55f, K5 to 0.5f, fx = reverbHall),
        // ---------------- mallets and bells (FM)
        fm("mallet.marimba", Family.MALLETS, "Marimba", "מרימבה", K1 to ratio(4f), K2 to 0.18f, K3 to 0.05f, AMP_A to 0.001f, AMP_D to 0.6f,
            AMP_S to 0f, AMP_R to 0.3f),
        fm("mallet.vibes", Family.MALLETS, "Vibraphone", "ויברפון", K1 to ratio(4f), K2 to 0.1f, K3 to 0.3f, AMP_D to 3f, AMP_S to 0f,
            AMP_R to 1f, LFO_RATE to 5f, LFO_AMP to 0.3f, fx = reverbHall),
        fm("mallet.bell", Family.MALLETS, "FM Bell", "פעמון", K1 to ratio(3.5f), K2 to 0.45f, K3 to 0.8f, AMP_D to 4f, AMP_S to 0f, AMP_R to 2f,
            fx = reverbHall),
        fm("mallet.musicbox", Family.MALLETS, "Music Box", "תיבת נגינה", K1 to ratio(4f), K2 to 0.22f, K3 to 0.12f, K5 to 0.3f,
            AMP_D to 1.2f, AMP_S to 0f, AMP_R to 0.6f, OSC1_OCT to 1f, fx = reverbHall),
        fm("mallet.kalimba", Family.MALLETS, "Kalimba", "קלימבה", K1 to ratio(5f), K2 to 0.2f, K3 to 0.04f, AMP_D to 0.9f, AMP_S to 0f, AMP_R to 0.4f),
        fm("mallet.steel", Family.MALLETS, "Steel Drum", "תוף פלדה", K1 to ratio(2f), K2 to 0.25f, K3 to 0.15f, K4 to 0.2f, AMP_D to 1f,
            AMP_S to 0f, AMP_R to 0.4f),
        // ---------------- leads
        analog("lead.saw", Family.LEAD, "Saw Lead", "ליד מסור", OSC1_WAVE to 1f, UNISON to 3f, UNISON_DETUNE to 10f, CUTOFF to 4500f,
            RESONANCE to 0.25f, AMP_S to 0.9f, AMP_R to 0.2f, MONO to 1f, GLIDE to 0.04f, fx = p(DLY_ON to 1f, DLY_MIX to 0.2f) + reverbSmall),
        analog("lead.square", Family.LEAD, "Square Lead", "ליד ריבוע", OSC1_WAVE to 2f, CUTOFF to 3500f, AMP_S to 0.9f, AMP_R to 0.15f,
            MONO to 1f, GLIDE to 0.03f, LFO_RATE to 5.5f, LFO_DELAY to 0.3f, LFO_PITCH to 10f, fx = reverbSmall),
        analog("lead.supersaw", Family.LEAD, "Supersaw", "סופרסו", OSC1_WAVE to 1f, UNISON to 7f, UNISON_DETUNE to 28f, UNISON_SPREAD to 1f,
            CUTOFF to 9000f, AMP_S to 1f, AMP_R to 0.3f, fx = reverbHall + p(DLY_ON to 1f, DLY_MIX to 0.15f)),
        analog("lead.chip", Family.LEAD, "Chip Lead", "ליד 8 ביט", OSC1_WAVE to 2f, PULSE_WIDTH to 0.25f, CUTOFF to 18000f, AMP_A to 0.001f,
            AMP_S to 1f, AMP_R to 0.05f, VEL_SENS to 0f),
        analog("lead.whistle", Family.LEAD, "Whistle", "שריקה", OSC1_WAVE to 0f, NOISE_LEVEL to 0.04f, AMP_A to 0.05f, AMP_S to 1f, AMP_R to 0.2f,
            MONO to 1f, GLIDE to 0.07f, LFO_RATE to 5.5f, LFO_DELAY to 0.2f, LFO_PITCH to 16f, fx = reverbHall),
        analog("lead.theremin", Family.LEAD, "Theremin", "תרמין", OSC1_WAVE to 0f, OSC2_WAVE to 3f, OSC2_LEVEL to 0.3f, CUTOFF to 6000f,
            AMP_A to 0.06f, AMP_S to 1f, AMP_R to 0.35f, MONO to 1f, GLIDE to 0.12f, LFO_RATE to 6f, LFO_PITCH to 14f, fx = reverbHall),
        analog("lead.air", Family.LEAD, "Air Synth", "סינת' אוויר", OSC1_WAVE to 1f, OSC2_WAVE to 2f, OSC2_LEVEL to 0.5f, OSC2_SEMI to 7f,
            CUTOFF to 1200f, RESONANCE to 0.6f, AMP_A to 0.04f, AMP_S to 1f, AMP_R to 0.5f, MONO to 1f, GLIDE to 0.1f,
            fx = reverbHall + p(DLY_ON to 1f, DLY_MIX to 0.3f)),
        // ---------------- pads
        analog("pad.warm", Family.PAD, "Warm Pad", "פד חם", OSC1_WAVE to 1f, UNISON to 5f, UNISON_DETUNE to 14f, CUTOFF to 1500f,
            AMP_A to 0.8f, AMP_S to 1f, AMP_R to 1.6f, LFO_RATE to 0.25f, LFO_CUTOFF to 0.5f, fx = chorus + reverbHall),
        fm("pad.glass", Family.PAD, "Glass Pad", "פד זכוכית", K1 to ratio(3f), K2 to 0.12f, K3 to 1f, K7 to 0.5f, AMP_A to 1f, AMP_S to 1f,
            AMP_R to 2f, fx = chorus + reverbHall),
        analog("pad.dark", Family.PAD, "Dark Pad", "פד כהה", OSC1_WAVE to 1f, OSC2_WAVE to 1f, OSC2_LEVEL to 0.6f, OSC2_SEMI to -12f,
            UNISON to 4f, CUTOFF to 550f, RESONANCE to 0.3f, AMP_A to 1.2f, AMP_S to 1f, AMP_R to 2f, fx = reverbHall),
        analog("pad.shimmer", Family.PAD, "Shimmer Pad", "פד מנצנץ", OSC1_WAVE to 1f, OSC2_WAVE to 0f, OSC2_SEMI to 12f, OSC2_LEVEL to 0.5f,
            UNISON to 7f, UNISON_DETUNE to 22f, UNISON_SPREAD to 1f, CUTOFF to 6000f, AMP_A to 1.5f, AMP_S to 1f, AMP_R to 2.5f,
            fx = chorus + p(REV_ON to 1f, REV_SIZE to 0.95f, REV_MIX to 0.45f)),
        analog("pad.sweep", Family.PAD, "Sweep Pad", "פד סוויפ", OSC1_WAVE to 1f, UNISON to 5f, CUTOFF to 300f, RESONANCE to 0.55f,
            FILTER_ENV to 4.5f, FLT_A to 3f, FLT_S to 0.7f, FLT_R to 2f, AMP_A to 0.6f, AMP_S to 1f, AMP_R to 2f, fx = reverbHall),
        // ---------------- synth keys and plucks
        analog("synth.pluck", Family.SYNTH, "Synth Pluck", "פלאק סינת'", OSC1_WAVE to 1f, UNISON to 3f, CUTOFF to 700f, FILTER_ENV to 4f,
            FLT_D to 0.18f, FLT_S to 0f, AMP_A to 0.001f, AMP_D to 0.4f, AMP_S to 0f, AMP_R to 0.25f, fx = p(DLY_ON to 1f, DLY_MIX to 0.25f) + reverbSmall),
        analog("synth.stab", Family.SYNTH, "Chord Stab", "סטאב אקורד", OSC1_WAVE to 1f, UNISON to 5f, UNISON_DETUNE to 18f, CUTOFF to 1600f,
            FILTER_ENV to 2.5f, FLT_D to 0.15f, FLT_S to 0.2f, AMP_A to 0.001f, AMP_D to 0.35f, AMP_S to 0.2f, AMP_R to 0.2f, fx = reverbSmall),
        analog("synth.brass", Family.SYNTH, "Synth Brass", "בראס סינת'", OSC1_WAVE to 1f, OSC2_WAVE to 1f, OSC2_LEVEL to 0.7f, OSC2_DETUNE to 9f,
            CUTOFF to 900f, FILTER_ENV to 3f, FLT_A to 0.08f, FLT_D to 0.5f, FLT_S to 0.4f, AMP_A to 0.03f, AMP_S to 0.9f, AMP_R to 0.3f, fx = chorus),
        analog("synth.keys", Family.SYNTH, "Poly Keys", "קלידים פוליפוניים", OSC1_WAVE to 2f, PULSE_WIDTH to 0.35f, OSC2_WAVE to 1f, OSC2_LEVEL to 0.4f,
            CUTOFF to 2500f, FILTER_ENV to 1.5f, FLT_D to 0.4f, AMP_D to 1f, AMP_S to 0.5f, AMP_R to 0.4f, LFO_RATE to 0.3f, LFO_PITCH to 3f, fx = chorus),
        // ---------------- drum kits (synthesised)
        drums("drums.acoustic", "Studio Acoustic Kit", "ערכת תופים אקוסטית", 0, REV_ON to 1f, REV_SIZE to 0.25f, REV_MIX to 0.12f),
        drums("drums.tight", "Tight Pop Kit", "ערכת פופ הדוקה", 0, K3 to 0.35f, K4 to 0.75f, COMP_ON to 1f, COMP_THRESH to -18f, COMP_RATIO to 4f),
        drums("drums.808", "Boom 808 Kit", "ערכת 808", 1, SAT_ON to 1f, SAT_DRIVE to 0.25f),
        drums("drums.909", "Punch 909 Kit", "ערכת 909", 2, COMP_ON to 1f, COMP_THRESH to -16f),
        drums("drums.lofi", "Lo-fi Kit", "ערכת לו-פיי", 3, FLT_ON to 1f, FLT_FX_CUTOFF to 7000f, SAT_ON to 1f, SAT_DRIVE to 0.4f),
        drums("drums.world", "Middle Eastern & World Percussion", "כלי הקשה מזרחיים ועולמיים", 4, REV_ON to 1f, REV_SIZE to 0.4f, REV_MIX to 0.15f),
        // ---------------- sampler
        Preset("sampler.basic", Family.SAMPLER, "Sampler", "סמפלר", p(KIND to Kind.SAMPLER.toFloat(), K1 to 0f, K2 to 1f, K3 to 0.5f, K4 to 0f,
            K5 to 0f, AMP_A to 0.002f, AMP_S to 1f, AMP_R to 0.15f, CUTOFF to 18000f, VEL_SENS to 0.6f)),
        Preset("sampler.pads", Family.SAMPLER, "Sample Pads (slices)", "פדים מסמפל", p(KIND to Kind.SAMPLER.toFloat(), K1 to 0f, K2 to 1f,
            K3 to 0.5f, K4 to 0f, K5 to 1f, AMP_A to 0.001f, AMP_S to 1f, AMP_R to 0.05f, CUTOFF to 18000f, VEL_SENS to 0.7f)),
    )

    private val byId = all.associateBy { it.id }
    fun byId(id: String?): Preset? = id?.let { byId[it] }
    fun family(f: Family) = all.filter { it.family == f }
    val defaultInstrument get() = byId("piano.grand")!!
    val defaultDrums get() = byId("drums.acoustic")!!
}

/**
 * Instrument identities shared by the presets (sound) and the instrument views (what is drawn on
 * the Play screen). Several presets can share one identity (e.g. many organ sounds, one organ).
 */
object InstrumentIds {
    // keyboards
    const val PIANO = "piano"; const val EPIANO = "epiano"; const val ORGAN_TONEWHEEL = "organ.tonewheel"
    const val ORGAN_CHURCH = "organ.church"; const val ORGAN_COMBO = "organ.combo"; const val ACCORDION = "accordion"
    const val HARPSICHORD = "harpsichord"; const val SYNTH = "synth"
    // strings
    const val GUITAR = "guitar"; const val BASS = "bass"; const val VIOLIN = "violin"; const val CELLO = "cello"
    const val HARP = "harp"; const val OUD = "oud"; const val QANUN = "qanun"; const val BUZUQ = "buzuq"; const val SAZ = "saz"
    const val SANTUR = "santur"; const val REBAB = "rebab"; const val ARABIC_VIOLIN = "violin.arabic"; const val BOUZOUKI = "bouzouki"
    // wind
    const val NEY = "ney"; const val KAWALA = "kawala"; const val MIZMAR = "mizmar"; const val CLARINET = "clarinet"
    const val TRUMPET = "trumpet"; const val FLUTE = "flute"; const val SAX = "sax"; const val BRASS = "brass"
    // percussion
    const val DRUMKIT = "drumkit"; const val DARBUKA = "darbuka"; const val RIQ = "riq"; const val DAF = "daf"
    const val BENDIR = "bendir"; const val MAZHAR = "mazhar"; const val SAGAT = "sagat"; const val TABL = "tabl"
    const val WEDDING_DRUMS = "drumkit.wedding"; const val PERCUSSION = "percussion"
    // other
    const val MALLETS = "mallets"; const val VOICE = "voice"; const val SAMPLER = "sampler"

    fun forKind(kind: Int, family: Family): String = when {
        kind == Kind.DRUMS -> DRUMKIT
        kind == Kind.SAMPLER -> SAMPLER
        kind == Kind.PIANO -> PIANO
        kind == Kind.ORGAN -> ORGAN_TONEWHEEL
        kind == Kind.FORMANT -> VOICE
        family == Family.GUITAR -> GUITAR
        family == Family.BASS -> BASS
        family == Family.KEYS -> EPIANO
        family == Family.MALLETS -> MALLETS
        family == Family.STRINGS -> VIOLIN
        else -> SYNTH
    }
}
