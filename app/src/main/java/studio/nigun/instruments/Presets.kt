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
    /** Bowed string waveguide (violin, Arabic violin, cello, rebab, kamancheh). */
    const val BOWED = 8
    /** Reed + bore waveguide (clarinet, sax, mizmar, duduk). */
    const val REED = 9
    /** Air jet + bore waveguide (ney, kawala, flute). */
    const val FLUTE = 10
    /** Lip valve + bore waveguide (trumpet, trombone, horn). */
    const val BRASS = 11
    /** Hammered multi-course strings (santur, cimbalom, dulcimer). */
    const val HAMMERED = 12
    /** Plucked courses with body, buzz and sympathetic strings (oud, qanun, buzuq, saz, bouzouki, mandolin). */
    const val LUTE = 13
    /** Church pipe organ: stops as ranks. */
    const val PIPE = 14
    /** Transistor combo organ. */
    const val COMBO = 15
    /** Free reeds: accordion, harmonium, melodica. */
    const val FREEREED = 16
    /** Multisampled recordings from a bundled sample pack (SMP_SET picks it, see SampleSetIds). */
    const val SAMPLED = 17

    /** Kinds whose amplitude envelope drives the mechanism (bow, breath, bellows). */
    fun isBlown(kind: Int) = kind == BOWED || kind == REED || kind == FLUTE || kind == BRASS || kind == FREEREED
    /** Kinds whose strings ring on their own (no attack/decay/sustain controls). */
    fun isStruck(kind: Int) = kind == PIANO || kind == PLUCK || kind == HAMMERED || kind == LUTE
}

/**
 * Bundled sample packs (app/src/main/assets/samples, engine: SampleSet.cpp samplePackAsset()).
 * Sources and licences: app/src/main/assets/THIRD_PARTY_ASSETS.md.
 */
object SampleSetIds {
    /** Salamander Grand Piano V3 (Yamaha C5), Alexander Holm, CC BY 3.0: 30 notes x 12 velocity layers */
    const val PIANO = 1
    /** VSCO-2-CE violin and cello sections, CC0 */
    const val STRINGS = 2
    /** MuldjordKit (CC BY 4.0) kit pieces; VCSL (CC0) hand percussion; FreePats darbuka (CC0); riq and mazhar strokes (CC BY 4.0) */
    const val PERCUSSION = 3
    /** Meta Nylon Guitar (Meta Open Sound), CC0: finger, light pick, firm pick */
    const val GUITAR_NYLON = 4
    /** VSCO-2-CE clarinet, CC0: 3 velocity layers */
    const val CLARINET = 5
    /** Meta Steel Guitar (Meta Open Sound), CC0: 3 velocity layers */
    const val GUITAR_STEEL = 6
    /** VSCO-2-CE solo violin, arco with vibrato, CC0 */
    const val VIOLIN_SOLO = 7
    /** Karoryfer x bigcat cello, CC0: 4 velocity layers x 2 bow strokes */
    const val CELLO_SOLO = 8
    /** VSCO-2-CE violin and cello section pizzicato, CC0 */
    const val STRINGS_PIZZ = 9
    /** Karoryfer Meatbass double bass pizzicato, CC0: 4 layers x 3 round robins */
    const val BASS_UPRIGHT = 10
    /** Karoryfer Growlybass (jazz bass, fingers), CC0: 4 layers x 3 round robins */
    const val BASS_ELECTRIC = 11
    /** VSCO-2-CE trumpet, CC0 */
    const val TRUMPET = 12
    /** VCSL tenor saxophone, CC0 */
    const val SAX_TENOR = 13
    /** Karoryfer Weresax alto saxophone, CC0 */
    const val SAX_ALTO = 14
    /** FreePats Button Accordion HN (Hohner), CC0 */
    const val ACCORDION = 15
    /** Kanun notes by Barış Bozkurt (Freesound 211133, CompMusic), CC0: one take per semitone, partial */
    const val QANUN_REC = 16
    /** Ney notes cut from avnonsen's recordings (Freesound 440815-7), CC0: 13 pitches, partial */
    const val NEY_REC = 17
    /** Aluminium doumbek by pjcohen (Freesound pack 23315), CC BY 4.0: doum, rim (tek/ka), slap */
    const val DARBUKA_METAL = 18
    val all = listOf(PIANO, STRINGS, PERCUSSION, GUITAR_NYLON, CLARINET, GUITAR_STEEL, VIOLIN_SOLO, CELLO_SOLO, STRINGS_PIZZ,
        BASS_UPRIGHT, BASS_ELECTRIC, TRUMPET, SAX_TENOR, SAX_ALTO, ACCORDION, QANUN_REC, NEY_REC, DARBUKA_METAL)
    fun asset(id: Int) = when (id) {
        PIANO -> "samples/piano_grand.nsp"; STRINGS -> "samples/strings_ensemble.nsp"; PERCUSSION -> "samples/percussion.nsp"
        GUITAR_NYLON -> "samples/guitar_nylon.nsp"; CLARINET -> "samples/clarinet.nsp"; GUITAR_STEEL -> "samples/guitar_steel.nsp"
        VIOLIN_SOLO -> "samples/violin_solo.nsp"; CELLO_SOLO -> "samples/cello_solo.nsp"; STRINGS_PIZZ -> "samples/strings_pizz.nsp"
        BASS_UPRIGHT -> "samples/bass_upright.nsp"; BASS_ELECTRIC -> "samples/bass_electric.nsp"; TRUMPET -> "samples/trumpet.nsp"
        SAX_TENOR -> "samples/sax_tenor.nsp"; SAX_ALTO -> "samples/sax_alto.nsp"; ACCORDION -> "samples/accordion.nsp"
        QANUN_REC -> "samples/qanun_rec.nsp"; NEY_REC -> "samples/ney_rec.nsp"; DARBUKA_METAL -> "samples/darbuka_metal.nsp"
        else -> ""
    }
}

enum class Family { PIANO, KEYS, ORGAN, STRINGS, CHOIR, GUITAR, BASS, WIND, WORLD, MALLETS, LEAD, PAD, SYNTH, DRUMS, SAMPLER,
    /** Middle Eastern / Arabic instruments */
    ORIENTAL_STRINGS, ORIENTAL_WIND, ORIENTAL_PERCUSSION,
    /** Hasidic and klezmer band */
    KLEZMER,
    /** Instruments the player built from recordings (audio/sampler/UserInstruments): not in [Presets.all] */
    MINE }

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
    // Insert reverbs, trimmed in round 3 so a band of 6-8 parts stays clear: room 0.18 -> 0.14,
    // hall 0.30 -> 0.22, church 0.42 -> 0.34 (the reverb also no longer takes the bass, see Effects.cpp)
    private val reverbSmall = p(REV_ON to 1f, REV_SIZE to 0.35f, REV_MIX to 0.14f)
    private val reverbHall = p(REV_ON to 1f, REV_SIZE to 0.75f, REV_DAMP to 0.45f, REV_MIX to 0.22f)
    private val reverbChurch = p(REV_ON to 1f, REV_SIZE to 0.97f, REV_DAMP to 0.3f, REV_MIX to 0.34f)
    private val chorus = p(CHO_ON to 1f, CHO_RATE to 0.7f, CHO_DEPTH to 0.5f, CHO_MIX to 0.45f)
    private val vibrato = p(LFO_RATE to 5.2f, LFO_DELAY to 0.35f, LFO_PITCH to 14f)
    private val rotarySlow = p(ROT_ON to 1f, ROT_FAST to 0f, ROT_MIX to 1f)
    private val rotaryFast = p(ROT_ON to 1f, ROT_FAST to 1f, ROT_MIX to 1f)
    private fun vib(rate: Float, cents: Float, delay: Float = 0.3f) = p(LFO_RATE to rate, LFO_PITCH to cents, LFO_DELAY to delay)

    private fun piano(id: String, en: String, he: String, vararg x: Pair<TrackParam, Float>, fx: Map<TrackParam, Float> = reverbSmall) =
        Preset(id, Family.PIANO, en, he, p(KIND to Kind.PIANO.toFloat(), K1 to 0.6f, K2 to 0.6f, K3 to 0.35f, K4 to 0.25f,
            K5 to 0.5f, K6 to 0.7f, K7 to 0.3f, CUTOFF to 18000f, VEL_SENS to 0.85f) + fx + mapOf(*x), InstrumentIds.PIANO)
    /**
     * Multisampled instrument. K1 velocity darkens soft notes, K2 spreads notes across the stereo field by
     * pitch, K3 the early reflections of a small room around the instrument, K4 hit-to-hit variation.
     */
    private fun sampled(id: String, fam: Family, en: String, he: String, set: Int, inst: String, vararg x: Pair<TrackParam, Float>,
                        fx: Map<TrackParam, Float> = reverbSmall) =
        Preset(id, fam, en, he, p(KIND to Kind.SAMPLED.toFloat(), SMP_SET to set.toFloat(), AMP_A to 0.001f, AMP_D to 1f, AMP_S to 1f,
            AMP_R to 0.3f, CUTOFF to 18000f, VEL_SENS to 0.85f, K1 to 0.3f, K2 to 0.3f, K3 to 0.3f, K4 to 0.3f) + fx + mapOf(*x), inst)
    private fun fm(id: String, fam: Family, en: String, he: String, vararg x: Pair<TrackParam, Float>, fx: Map<TrackParam, Float> = reverbSmall,
                   inst: String = "") =
        Preset(id, fam, en, he, p(KIND to Kind.FM.toFloat(), CUTOFF to 16000f, K8 to 0.7f, OSC2_LEVEL to 0f) + fx + mapOf(*x), inst)
    private fun pluck(id: String, fam: Family, en: String, he: String, vararg x: Pair<TrackParam, Float>, fx: Map<TrackParam, Float> = reverbSmall,
                      inst: String = "") =
        Preset(id, fam, en, he, p(KIND to Kind.PLUCK.toFloat(), CUTOFF to 18000f, AMP_R to 0.15f, VEL_SENS to 0.6f) + fx + mapOf(*x), inst)
    /** Tonewheel organ: drawbars as a 9-digit registration string, like on the real instrument. */
    private fun organ(id: String, en: String, he: String, bars: String, vararg x: Pair<TrackParam, Float>,
                      fx: Map<TrackParam, Float> = rotarySlow, fam: Family = Family.ORGAN) =
        Preset(id, fam, en, he, p(KIND to Kind.ORGAN.toFloat(), AMP_A to 0.002f, AMP_D to 1f, AMP_S to 1f, AMP_R to 0.05f,
            CUTOFF to 18000f, VEL_SENS to 0f, OSC2_LEVEL to 0f, NOISE_LEVEL to 0.4f, SUB_LEVEL to 0.3f, LFO_PITCH to 0f) + fx +
            bars.mapIndexed { i, c -> TrackParam.valueOf("K${i + 1}") to (c - '0') / 8f }.toMap() + mapOf(*x), InstrumentIds.ORGAN_TONEWHEEL)
    /** Pipe organ: stops 16' bourdon, 8' principal, 8' flute, 4' octave, 4' flute, 2', mixture, 8' trumpet (0-8). */
    private fun pipe(id: String, en: String, he: String, stops: String, wind: Float, vararg x: Pair<TrackParam, Float>,
                     fx: Map<TrackParam, Float> = reverbChurch) =
        Preset(id, Family.ORGAN, en, he, p(KIND to Kind.PIPE.toFloat(), AMP_A to 0.01f, AMP_D to 1f, AMP_S to 1f, AMP_R to 0.12f,
            CUTOFF to 18000f, VEL_SENS to 0f) + fx + stops.also { require(it.length == 8) { "8 stops: $id" } }
            .mapIndexed { i, c -> TrackParam.valueOf("K${i + 1}") to (c - '0') / 8f }.toMap() + p(K9 to wind) + mapOf(*x), InstrumentIds.ORGAN_CHURCH)
    private fun combo(id: String, en: String, he: String, vararg x: Pair<TrackParam, Float>, fx: Map<TrackParam, Float> = reverbSmall,
                      fam: Family = Family.ORGAN) =
        Preset(id, fam, en, he, p(KIND to Kind.COMBO.toFloat(), AMP_A to 0.002f, AMP_D to 1f, AMP_S to 1f, AMP_R to 0.04f, CUTOFF to 18000f,
            VEL_SENS to 0f, K9 to 0f) + fx + mapOf(*x), InstrumentIds.ORGAN_COMBO)
    private fun freeReed(id: String, fam: Family, en: String, he: String, vararg x: Pair<TrackParam, Float>, fx: Map<TrackParam, Float> = reverbSmall,
                         inst: String = InstrumentIds.ACCORDION) =
        Preset(id, fam, en, he, p(KIND to Kind.FREEREED.toFloat(), AMP_A to 0.03f, AMP_D to 0.6f, AMP_S to 0.9f, AMP_R to 0.08f,
            CUTOFF to 18000f, VEL_SENS to 0.6f) + fx + mapOf(*x), inst)
    private fun bowed(id: String, fam: Family, en: String, he: String, inst: String, body: Int, vararg x: Pair<TrackParam, Float>,
                      fx: Map<TrackParam, Float> = reverbHall) =
        Preset(id, fam, en, he, p(KIND to Kind.BOWED.toFloat(), K4 to body / 4f, AMP_A to 0.09f, AMP_D to 1f, AMP_S to 1f, AMP_R to 0.22f,
            CUTOFF to 18000f, VEL_SENS to 0.6f, LFO_RATE to 5.6f, LFO_DELAY to 0.35f, LFO_PITCH to 18f) + fx + mapOf(*x), inst)
    private fun reed(id: String, fam: Family, en: String, he: String, inst: String, type: Int, vararg x: Pair<TrackParam, Float>,
                     fx: Map<TrackParam, Float> = reverbSmall) =
        Preset(id, fam, en, he, p(KIND to Kind.REED.toFloat(), K1 to type / 3f, AMP_A to 0.035f, AMP_D to 1f, AMP_S to 1f, AMP_R to 0.08f,
            CUTOFF to 18000f, VEL_SENS to 0.6f, MONO to 1f, GLIDE to 0.04f) + vibrato + fx + mapOf(*x), inst)
    private fun flute(id: String, fam: Family, en: String, he: String, inst: String, vararg x: Pair<TrackParam, Float>,
                      fx: Map<TrackParam, Float> = reverbHall) =
        Preset(id, fam, en, he, p(KIND to Kind.FLUTE.toFloat(), AMP_A to 0.07f, AMP_D to 1f, AMP_S to 1f, AMP_R to 0.12f,
            CUTOFF to 18000f, VEL_SENS to 0.6f, MONO to 1f, GLIDE to 0.05f, LFO_RATE to 5f, LFO_DELAY to 0.4f, LFO_PITCH to 12f,
            K9 to 0f) + fx + mapOf(*x), inst)   // K9: the ney's measured radiation (round 6), set on the ney presets
    private fun brass(id: String, fam: Family, en: String, he: String, inst: String, vararg x: Pair<TrackParam, Float>,
                      fx: Map<TrackParam, Float> = reverbSmall) =
        Preset(id, fam, en, he, p(KIND to Kind.BRASS.toFloat(), AMP_A to 0.03f, AMP_D to 1f, AMP_S to 1f, AMP_R to 0.09f,
            CUTOFF to 18000f, VEL_SENS to 0.55f, MONO to 1f, GLIDE to 0.03f, K4 to 0f, K6 to 0.3f) + vibrato + fx + mapOf(*x), inst)
    private fun hammered(id: String, fam: Family, en: String, he: String, body: Int, vararg x: Pair<TrackParam, Float>,
                         fx: Map<TrackParam, Float> = reverbHall) =
        Preset(id, fam, en, he, p(KIND to Kind.HAMMERED.toFloat(), K8 to body / 2f, AMP_R to 0.4f, CUTOFF to 18000f, VEL_SENS to 0.6f) + fx + mapOf(*x),
            InstrumentIds.SANTUR)
    /** Lutes: 0 oud, 1 qanun, 2 buzuq, 3 saz, 4 bouzouki, 5 mandolin. */
    private fun lute(id: String, fam: Family, en: String, he: String, inst: String, type: Int, vararg x: Pair<TrackParam, Float>,
                     fx: Map<TrackParam, Float> = reverbSmall) =
        Preset(id, fam, en, he, p(KIND to Kind.LUTE.toFloat(), K1 to type / 5f, AMP_R to 0.18f, CUTOFF to 18000f, VEL_SENS to 0.6f,
            K9 to 0.5f) + fx + mapOf(*x), inst)
    private fun analog(id: String, fam: Family, en: String, he: String, vararg x: Pair<TrackParam, Float>, fx: Map<TrackParam, Float> = emptyMap(),
                       inst: String = "") =
        Preset(id, fam, en, he, p(KIND to Kind.ANALOG.toFloat()) + fx + mapOf(*x), inst)
    private fun voice(id: String, en: String, he: String, vararg x: Pair<TrackParam, Float>) =
        Preset(id, Family.CHOIR, en, he, p(KIND to Kind.FORMANT.toFloat(), OSC1_WAVE to 1f, UNISON to 5f, UNISON_DETUNE to 14f,
            UNISON_SPREAD to 0.8f, AMP_A to 0.35f, AMP_D to 1f, AMP_S to 0.9f, AMP_R to 0.8f, CUTOFF to 7000f, K1 to 0f, K2 to 0.15f,
            K3 to 0.5f, LFO_RATE to 4.8f, LFO_DELAY to 0.5f, LFO_PITCH to 10f, VEL_SENS to 0.4f) + reverbHall + mapOf(*x), InstrumentIds.VOICE)
    /** Drum kit knob positions: 0 acoustic, 1 wedding, 2 808, 3 jazz, 4 909, 5 rock, 6 lo-fi, 7 oriental, 8 world (clay). */
    private fun drums(id: String, en: String, he: String, kit: Int, vararg x: Pair<TrackParam, Float>, fam: Family = Family.DRUMS,
                      inst: String = InstrumentIds.DRUMKIT, sampled: Boolean = false, set: Int = SampleSetIds.PERCUSSION) =
        Preset(id, fam, en, he, p(KIND to Kind.DRUMS.toFloat(), K1 to kit / 8f, K2 to 0.5f, K3 to 0.5f, K4 to 0.5f,
            VEL_SENS to 1f) + (if (sampled) p(SMP_SET to set.toFloat()) else emptyMap()) + mapOf(*x), inst)
    private const val KIT_ACOUSTIC = 0; private const val KIT_WEDDING = 1; private const val KIT_808 = 2; private const val KIT_JAZZ = 3
    private const val KIT_909 = 4; private const val KIT_ROCK = 5; private const val KIT_LOFI = 6; private const val KIT_ORIENTAL = 7
    private const val KIT_WORLD = 8

    /** Every preset, its GAIN set from the measured balance table (PresetLevels, see PresetLevelTest). */
    val all: List<Preset> get() = leveled
    private val leveled: List<Preset> by lazy {
        unleveled.map { p -> PresetLevels.gainDb[p.id]?.let { g -> p.copy(params = p.params + (GAIN to g)) } ?: p }
    }
    private val unleveled: List<Preset> = listOf(
        // ---------------- pianos: the recorded Salamander grand (Yamaha C5), and the modal synthesis models
        sampled("piano.grand", Family.PIANO, "Concert Grand", "פסנתר כנף", SampleSetIds.PIANO, InstrumentIds.PIANO, AMP_R to 0.32f,
            K1 to 0.25f, K2 to 0.55f, K3 to 0.25f, K4 to 0.25f, VEL_SENS to 0.8f),
        sampled("piano.bright", Family.PIANO, "Bright Pop Piano", "פסנתר פופ בהיר", SampleSetIds.PIANO, InstrumentIds.PIANO, AMP_R to 0.25f,
            K1 to 0.1f, K2 to 0.45f, K3 to 0.2f, EQ_ON to 1f, EQ_HIGH_F to 6000f, EQ_HIGH_G to 3.5f, EQ_MID1_F to 300f, EQ_MID1_G to -2f,
            COMP_ON to 1f, COMP_THRESH to -20f, COMP_RATIO to 2.5f, COMP_ATTACK to 15f),
        sampled("piano.felt", Family.PIANO, "Soft Felt Piano", "פסנתר לבד רך", SampleSetIds.PIANO, InstrumentIds.PIANO, AMP_R to 0.5f,
            K1 to 0.6f, K3 to 0.45f, CUTOFF to 2600f, VEL_SENS to 0.6f, fx = reverbHall),
        piano("piano.modal", "Modal Grand (synthesised)", "פסנתר כנף מסונתז"),
        piano("piano.honky", "Honky-Tonk", "פסנתר בר", K1 to 0.7f, K4 to 1f, K3 to 0.5f),
        piano("piano.upright", "Lo-fi Upright", "פסנתר זקוף לו-פיי", K1 to 0.45f, K4 to 0.55f, SAT_ON to 1f, SAT_DRIVE to 0.35f,
            FLT_ON to 1f, FLT_FX_CUTOFF to 5500f, CHO_ON to 1f, CHO_DEPTH to 0.2f, CHO_MIX to 0.3f),
        sampled("piano.dark", Family.PIANO, "Dark Cinematic Piano", "פסנתר קולנועי כהה", SampleSetIds.PIANO, InstrumentIds.PIANO,
            AMP_R to 0.6f, K1 to 0.4f, K2 to 0.8f, K3 to 0.4f, CUTOFF to 4200f, fx = reverbHall),
        sampled("piano.stage", Family.PIANO, "Stage Piano", "פסנתר במה", SampleSetIds.PIANO, InstrumentIds.PIANO, AMP_R to 0.22f,
            K1 to 0.1f, K2 to 0.3f, K3 to 0.1f, COMP_ON to 1f, COMP_THRESH to -22f, COMP_RATIO to 3f, EQ_ON to 1f, EQ_MID2_F to 2200f,
            EQ_MID2_G to 2.5f, fx = emptyMap()),
        sampled("piano.mellow", Family.PIANO, "Warm Ballad Piano", "פסנתר בלדה חם", SampleSetIds.PIANO, InstrumentIds.PIANO, AMP_R to 0.45f,
            K1 to 0.45f, K2 to 0.6f, K3 to 0.35f, CUTOFF to 6000f, fx = reverbHall + p(CHO_ON to 1f, CHO_DEPTH to 0.2f, CHO_MIX to 0.2f)),
        piano("piano.modal.bright", "Bright Modal Piano (synthesised)", "פסנתר מסונתז בהיר", K1 to 0.88f, K5 to 0.6f, EQ_ON to 1f, EQ_HIGH_G to 3f),
        // ---------------- electric pianos and keys
        fm("keys.tine", Family.KEYS, "Tine Electric Piano", "פסנתר חשמלי", K1 to ratio(1f), K2 to 0.2f, K3 to 0.45f, K5 to 0.45f, K6 to 0.4f,
            K7 to 0.05f, AMP_A to 0.002f, AMP_D to 2.5f, AMP_S to 0.35f, AMP_R to 0.4f, LFO_AMP to 0.18f, LFO_RATE to 4.5f, fx = chorus + reverbSmall,
            inst = InstrumentIds.EPIANO),
        fm("keys.wurl", Family.KEYS, "Reed Electric Piano", "פסנתר חשמלי לשונית", K1 to ratio(1f), K2 to 0.33f, K3 to 0.3f, K4 to 0.35f,
            K5 to 0.2f, AMP_D to 1.6f, AMP_S to 0.4f, AMP_R to 0.3f, SAT_ON to 1f, SAT_DRIVE to 0.4f, inst = InstrumentIds.EPIANO),
        fm("keys.suitcase", Family.KEYS, "Suitcase EP with Tremolo", "פסנתר חשמלי עם טרמולו", K1 to ratio(1f), K2 to 0.14f, K3 to 0.8f,
            K5 to 0.7f, K6 to 0.25f, K7 to 0.1f, AMP_D to 3f, AMP_S to 0.5f, AMP_R to 0.5f, LFO_RATE to 5.5f, LFO_AMP to 0.55f,
            fx = reverbSmall, inst = InstrumentIds.EPIANO),
        fm("keys.glass", Family.KEYS, "Glass Keys", "קלידי זכוכית", K1 to ratio(14f), K2 to 0.12f, K3 to 0.5f, AMP_D to 2f, AMP_S to 0.2f,
            AMP_R to 0.8f, fx = reverbHall, inst = InstrumentIds.EPIANO),
        fm("keys.clav", Family.KEYS, "Funky Clav", "קלביה פאנקי", K1 to ratio(3f), K2 to 0.35f, K3 to 0.2f, K4 to 0.5f, AMP_D to 0.5f,
            AMP_S to 0.2f, AMP_R to 0.08f, FILTER_TYPE to 1f, CUTOFF to 250f, fx = emptyMap(), inst = InstrumentIds.EPIANO),
        fm("keys.celesta", Family.KEYS, "Celesta", "צ'לסטה", K1 to ratio(4f), K2 to 0.06f, K3 to 0.2f, K5 to 0.15f, K6 to 0.1f,
            AMP_D to 1.4f, AMP_S to 0f, AMP_R to 0.5f, OSC1_OCT to 1f, fx = reverbHall, inst = InstrumentIds.EPIANO),
        analog("keys.harpsi", Family.KEYS, "Harpsichord", "צ'מבלו", OSC1_WAVE to 2f, PULSE_WIDTH to 0.18f, OSC2_WAVE to 1f, OSC2_SEMI to 12f,
            OSC2_LEVEL to 0.4f, CUTOFF to 3500f, FILTER_ENV to 2f, FLT_D to 0.3f, FLT_S to 0.2f, AMP_A to 0.001f, AMP_D to 1.4f, AMP_S to 0f,
            AMP_R to 0.25f, fx = reverbSmall, inst = InstrumentIds.HARPSICHORD),
        pluck("keys.harpsi.lute", Family.KEYS, "Harpsichord Lute Stop", "צ'מבלו רגיסטר לאוטה", K1 to 0.95f, K2 to 0.62f, K3 to 0.06f,
            K4 to 0.3f, K5 to 0.15f, AMP_R to 0.05f, fx = reverbSmall, inst = InstrumentIds.HARPSICHORD),
        // ---------------- tonewheel organs (drawbars, key click, leakage, percussion, rotary speaker)
        organ("organ.jazz", "Jazz Organ (perc, slow rotor)", "אורגן ג'אז", "888000000", OSC2_LEVEL to 0.7f, NOISE_LEVEL to 0.6f),
        organ("organ.gospel", "Gospel Full Organ (fast rotor)", "אורגן גוספל מלא", "888888888", SAT_ON to 1f, SAT_DRIVE to 0.35f, fx = rotaryFast),
        organ("organ.rock", "Rock Organ (overdrive)", "אורגן רוק", "888800000", DIST_ON to 1f, DIST_DRIVE to 0.45f, DIST_TONE to 0.45f,
            DIST_MIX to 0.8f, fx = rotaryFast),
        organ("organ.soft", "Soft Flute Organ", "אורגן חלילים רך", "008400000", NOISE_LEVEL to 0f, SUB_LEVEL to 0.15f, fx = reverbSmall),
        organ("organ.ballad", "Ballad Organ (slow rotor)", "אורגן בלדה", "838000000", NOISE_LEVEL to 0.25f, fx = rotarySlow + reverbSmall),
        organ("organ.blues", "Blues Organ (3rd perc, click)", "אורגן בלוז", "888000008", OSC2_LEVEL to 1f, NOISE_LEVEL to 1f, SUB_LEVEL to 0.6f,
            SAT_ON to 1f, SAT_DRIVE to 0.5f, fx = rotarySlow),
        organ("organ.mizrahi", "Mizrahi Wedding Organ", "אורגן חתונה מזרחי", "006802006", LFO_RATE to 6.8f, LFO_PITCH to 18f,
            NOISE_LEVEL to 0.2f, fx = reverbSmall + p(DLY_ON to 1f, DLY_MIX to 0.15f, DLY_FEEDBACK to 0.2f)),
        organ("organ.reggae", "Reggae Bubble Organ", "אורגן רגאיי", "008006000", OSC2_LEVEL to 0f, NOISE_LEVEL to 0.8f, AMP_R to 0.02f,
            FILTER_TYPE to 1f, CUTOFF to 400f, fx = reverbSmall),
        // ---------------- church pipe organs (ranks, chiff, wind; big room)
        pipe("organ.church", "Church Organ: Principal Chorus", "אורגן כנסייה: מקהלת פרינציפל", "08080640", 0.35f),
        pipe("organ.church.plenum", "Church Organ: Full Plenum", "אורגן כנסייה: מלוא העוגב", "68686888", 0.3f, AMP_R to 0.2f),
        pipe("organ.church.flute", "Church Organ: Flutes 8' 4' (tremulant)", "אורגן כנסייה: חלילים", "00808000", 0.8f, LFO_RATE to 5.5f,
            LFO_AMP to 0.25f),
        pipe("organ.church.trumpet", "Church Organ: Trumpet 8' Solo", "אורגן כנסייה: חצוצרה 8", "00000008", 0.25f),
        pipe("organ.church.bourdon", "Church Organ: Bourdon 16' + 8'", "אורגן כנסייה: בורדון 16", "80600000", 0.6f),
        // ---------------- transistor combo organs and reed organs
        combo("organ.combo", "Combo Organ (bright, vibrato)", "אורגן קומבו בהיר", K1 to 0f, K2 to 1f, K3 to 0.8f, K4 to 0f, K5 to 1f, K6 to 0.6f,
            K7 to 0.5f, K8 to 0.55f),
        combo("organ.combo.flute", "Combo Organ Flute Tabs", "אורגן קומבו חליל", K1 to 0.6f, K2 to 1f, K3 to 0f, K4 to 0f, K5 to 0.05f,
            K6 to 0f, K7 to 0.25f, K8 to 0.4f),
        combo("organ.combo.surf", "Sixties Combo with Percussion", "אורגן שנות ה-60", K1 to 0f, K2 to 0.7f, K3 to 0.7f, K4 to 0.7f, K5 to 0.6f,
            K6 to 0.85f, K7 to 0f, K9 to 0.35f),
        freeReed("organ.harmonium", Family.ORGAN, "Harmonium", "הרמוניום", K1 to 0.4f, K2 to 1f, K3 to 0f, K4 to 0f, K5 to 0.5f, K6 to 0f,
            K7 to 0.6f, K8 to 0.5f, K9 to 0.7f, AMP_A to 0.12f, AMP_R to 0.15f, fx = reverbHall),
        // ---------------- strings
        sampled("str.ensemble", Family.STRINGS, "String Ensemble", "אנסמבל מיתרים", SampleSetIds.STRINGS, InstrumentIds.VIOLIN,
            AMP_A to 0.03f, AMP_R to 0.45f, K1 to 0.35f, K2 to 0.35f, K3 to 0.35f, K4 to 0.2f, VEL_SENS to 0.6f, fx = reverbHall),
        sampled("str.slow", Family.STRINGS, "Slow Strings", "מיתרים איטיים", SampleSetIds.STRINGS, InstrumentIds.VIOLIN,
            AMP_A to 0.7f, AMP_R to 1.2f, K1 to 0.5f, K2 to 0.5f, K3 to 0.45f, K4 to 0.2f, VEL_SENS to 0.4f, CUTOFF to 7000f,
            fx = reverbHall + p(CHO_ON to 1f, CHO_DEPTH to 0.25f, CHO_MIX to 0.25f)),
        sampled("str.cello", Family.STRINGS, "Cello Section", "קבוצת צ'לו", SampleSetIds.STRINGS, InstrumentIds.CELLO,
            AMP_A to 0.04f, AMP_R to 0.5f, K1 to 0.35f, K2 to 0.2f, K3 to 0.35f, K4 to 0.2f, VEL_SENS to 0.6f, fx = reverbHall),
        analog("str.ensemble.analog", Family.STRINGS, "String Machine (analog)", "מכונת מיתרים אנלוגית", OSC1_WAVE to 1f, UNISON to 7f, UNISON_DETUNE to 16f,
            UNISON_SPREAD to 0.9f, CUTOFF to 4200f, KEY_TRACK to 0.6f, AMP_A to 0.35f, AMP_D to 1f, AMP_S to 0.9f, AMP_R to 0.7f,
            LFO_RATE to 5f, LFO_DELAY to 0.4f, LFO_PITCH to 6f, VEL_SENS to 0.4f, fx = chorus + reverbHall, inst = InstrumentIds.VIOLIN),
        analog("str.slow.analog", Family.STRINGS, "Slow Analog Strings", "מיתרים אנלוגיים איטיים", OSC1_WAVE to 1f, UNISON to 7f, UNISON_DETUNE to 20f,
            UNISON_SPREAD to 1f, CUTOFF to 3000f, AMP_A to 1.2f, AMP_S to 1f, AMP_R to 1.5f, LFO_RATE to 0.2f, LFO_CUTOFF to 0.4f,
            fx = chorus + reverbHall, inst = InstrumentIds.VIOLIN),
        sampled("str.pizz", Family.STRINGS, "Pizzicato Strings", "פיציקטו", SampleSetIds.STRINGS_PIZZ, InstrumentIds.VIOLIN,
            AMP_R to 0.3f, K1 to 0.2f, K2 to 0.3f, K3 to 0.35f, K4 to 0.3f, VEL_SENS to 0.75f, fx = reverbHall),
        analog("str.pizz.analog", Family.STRINGS, "Pizzicato (analog)", "פיציקטו אנלוגי", OSC1_WAVE to 1f, UNISON to 3f, CUTOFF to 1800f, FILTER_ENV to 2.5f,
            FLT_D to 0.12f, FLT_S to 0f, AMP_A to 0.002f, AMP_D to 0.3f, AMP_S to 0f, AMP_R to 0.15f, fx = reverbHall, inst = InstrumentIds.VIOLIN),
        analog("str.cello.analog", Family.STRINGS, "Analog Low Strings", "מיתרים נמוכים אנלוגיים", OSC1_WAVE to 1f, OSC1_OCT to -1f, UNISON to 5f, UNISON_DETUNE to 10f,
            CUTOFF to 1900f, AMP_A to 0.25f, AMP_S to 0.95f, AMP_R to 0.6f, LFO_RATE to 5f, LFO_DELAY to 0.4f, LFO_PITCH to 9f, fx = reverbHall,
            inst = InstrumentIds.CELLO),
        analog("str.tremolo", Family.STRINGS, "Tremolo Strings", "מיתרים טרמולו", OSC1_WAVE to 1f, UNISON to 6f, UNISON_DETUNE to 14f,
            CUTOFF to 3800f, AMP_A to 0.2f, AMP_S to 1f, AMP_R to 0.6f, LFO_RATE to 9f, LFO_AMP to 0.6f, fx = reverbHall, inst = InstrumentIds.VIOLIN),
        // recorded solo violin: its vibrato is in the recording (no LFO); mono with a short glide for legato lines
        sampled("str.violin", Family.STRINGS, "Solo Violin", "כינור סולו", SampleSetIds.VIOLIN_SOLO, InstrumentIds.VIOLIN,
            AMP_A to 0.03f, AMP_R to 0.35f, K1 to 0.15f, K2 to 0.1f, K3 to 0.3f, K4 to 0.25f, VEL_SENS to 0.55f, MONO to 1f,
            GLIDE to 0.05f, LFO_PITCH to 0f, fx = reverbHall),
        bowed("str.violin.model", Family.STRINGS, "Solo Violin (bowed model)", "כינור סולו (מודל קשת)", InstrumentIds.VIOLIN, 0, K1 to 0.45f, K2 to 0.45f,
            K3 to 0.55f, K5 to 0.6f, K6 to 0.2f, K7 to 0.7f, K8 to 0.3f, MONO to 1f, GLIDE to 0.05f),
        bowed("str.violin.romantic", Family.STRINGS, "Romantic Violin (wide vibrato)", "כינור רומנטי", InstrumentIds.VIOLIN, 0, K1 to 0.35f,
            K2 to 0.3f, K3 to 0.4f, K5 to 0.35f, K6 to 0.05f, K7 to 0.9f, K8 to 0f, AMP_A to 0.25f, LFO_RATE to 6.2f, LFO_PITCH to 30f,
            LFO_DELAY to 0.2f, MONO to 1f, GLIDE to 0.08f),
        bowed("str.fiddle", Family.STRINGS, "Folk Fiddle", "כינור עממי", InstrumentIds.VIOLIN, 0, K1 to 0.8f, K2 to 0.2f, K3 to 0.75f,
            K5 to 0.95f, K6 to 0.6f, K7 to 0.4f, K8 to 0.8f, AMP_A to 0.03f, AMP_R to 0.1f, LFO_PITCH to 6f, fx = reverbSmall),
        bowed("str.viola", Family.STRINGS, "Solo Viola", "ויולה סולו", InstrumentIds.VIOLIN, 1, K1 to 0.5f, K2 to 0.55f, K3 to 0.45f, K5 to 0.4f,
            K6 to 0.15f, K7 to 0.8f, MONO to 1f, GLIDE to 0.05f),
        sampled("str.cello.solo", Family.STRINGS, "Solo Cello", "צ'לו סולו", SampleSetIds.CELLO_SOLO, InstrumentIds.CELLO,
            AMP_A to 0.04f, AMP_R to 0.4f, K1 to 0.1f, K2 to 0.1f, K3 to 0.3f, K4 to 0.25f, VEL_SENS to 0.6f, MONO to 1f,
            GLIDE to 0.06f, LFO_PITCH to 0f, fx = reverbHall),
        bowed("str.cello.solo.model", Family.STRINGS, "Solo Cello (bowed model)", "צ'לו סולו (מודל קשת)", InstrumentIds.CELLO, 2, K1 to 0.5f, K2 to 0.5f,
            K3 to 0.5f, K5 to 0.45f, K6 to 0.2f, K7 to 0.85f, K8 to 0.3f, AMP_A to 0.12f, LFO_PITCH to 16f, MONO to 1f, GLIDE to 0.06f),
        bowed("str.contrabass", Family.STRINGS, "Bowed Contrabass", "קונטרבס בקשת", InstrumentIds.CELLO, 2, K1 to 0.7f, K2 to 0.65f,
            K3 to 0.35f, K5 to 0.15f, K6 to 0.35f, K7 to 1f, AMP_A to 0.15f, LFO_PITCH to 6f, OSC1_OCT to -1f, fx = reverbSmall),
        // ---------------- choir (formant synthesis)
        voice("choir.aah", "Choir Aah", "מקהלה אָה"),
        voice("choir.ooh", "Choir Ooh", "מקהלה אוּ", K1 to 1f),
        voice("choir.female", "Female Voices", "קולות נשים", K1 to 0.2f, K3 to 0.85f),
        voice("choir.chant", "Male Chant", "שירת גברים", OSC1_OCT to -1f, K1 to 0.75f, K3 to 0.15f, UNISON to 4f),
        voice("choir.breath", "Breathy Voices", "קולות נשימה", K1 to 0.35f, K2 to 0.6f, AMP_A to 0.8f),
        voice("choir.solo", "Solo Voice Eh", "קול סולו אֶה", K1 to 0.25f, K2 to 0.05f, K3 to 0.6f, UNISON to 1f, MONO to 1f, GLIDE to 0.06f,
            LFO_RATE to 5.6f, LFO_PITCH to 22f, AMP_A to 0.12f),
        // ---------------- guitars (Karplus-Strong)
        sampled("gtr.nylon", Family.GUITAR, "Nylon Guitar", "גיטרה קלאסית", SampleSetIds.GUITAR_NYLON, InstrumentIds.GUITAR,
            AMP_R to 0.35f, K1 to 0.1f, K2 to 0.25f, K3 to 0.35f, K4 to 0.35f, VEL_SENS to 0.75f),
        pluck("gtr.nylon.model", Family.GUITAR, "Nylon Guitar (string model)", "גיטרה קלאסית מסונתזת", K1 to 0.42f, K2 to 0.45f, K3 to 0.2f, K4 to 0.55f, K5 to 0.75f,
            inst = InstrumentIds.GUITAR),
        sampled("gtr.steel", Family.GUITAR, "Steel Acoustic", "גיטרה אקוסטית", SampleSetIds.GUITAR_STEEL, InstrumentIds.GUITAR,
            AMP_R to 0.35f, K1 to 0.1f, K2 to 0.25f, K3 to 0.3f, K4 to 0.35f, VEL_SENS to 0.75f),
        pluck("gtr.steel.model", Family.GUITAR, "Steel Acoustic (string model)", "גיטרה אקוסטית מסונתזת", K1 to 0.78f, K2 to 0.22f, K3 to 0.15f, K4 to 0.65f, K5 to 0.5f,
            fx = reverbSmall + p(CHO_ON to 1f, CHO_DEPTH to 0.15f, CHO_MIX to 0.25f), inst = InstrumentIds.GUITAR),
        pluck("gtr.clean", Family.GUITAR, "Clean Electric", "גיטרה חשמלית נקייה", K1 to 0.6f, K2 to 0.3f, K3 to 0.3f, K4 to 0.75f, K5 to 0f,
            fx = chorus + p(DLY_ON to 1f, DLY_MIX to 0.18f, DLY_FEEDBACK to 0.25f), inst = InstrumentIds.GUITAR),
        pluck("gtr.crunch", Family.GUITAR, "Crunch Guitar", "גיטרה קראנץ'", K1 to 0.65f, K2 to 0.28f, K3 to 0.25f, K4 to 0.8f, K5 to 0f,
            fx = p(DIST_ON to 1f, DIST_DRIVE to 0.55f, DIST_TONE to 0.45f, EQ_ON to 1f, EQ_MID1_F to 800f, EQ_MID1_G to 3f) + reverbSmall,
            inst = InstrumentIds.GUITAR),
        pluck("gtr.lead", Family.GUITAR, "Lead Distortion", "גיטרה מעוותת", K1 to 0.7f, K2 to 0.2f, K3 to 0.3f, K4 to 0.95f, K5 to 0f,
            fx = p(DIST_ON to 1f, DIST_DRIVE to 0.9f, DIST_TONE to 0.55f, DLY_ON to 1f, DLY_MIX to 0.25f) + reverbSmall, inst = InstrumentIds.GUITAR),
        pluck("gtr.mute", Family.GUITAR, "Muted Funk Guitar", "גיטרה מושתקת", K1 to 0.6f, K2 to 0.5f, K3 to 0.35f, K4 to 0.05f, AMP_R to 0.04f,
            fx = p(COMP_ON to 1f, COMP_THRESH to -24f, COMP_RATIO to 4f), inst = InstrumentIds.GUITAR),
        pluck("gtr.12", Family.GUITAR, "Twelve-String", "גיטרה 12 מיתרים", K1 to 0.85f, K2 to 0.18f, K3 to 0.12f, K4 to 0.7f, K5 to 0.4f,
            fx = p(CHO_ON to 1f, CHO_DEPTH to 0.8f, CHO_MIX to 0.6f, CHO_RATE to 0.4f) + reverbSmall, inst = InstrumentIds.GUITAR),
        pluck("gtr.jazz", Family.GUITAR, "Jazz Archtop", "גיטרת ג'אז", K1 to 0.25f, K2 to 0.7f, K3 to 0.4f, K4 to 0.45f, K5 to 0.9f,
            CUTOFF to 2600f, fx = reverbSmall, inst = InstrumentIds.GUITAR),
        pluck("gtr.flamenco", Family.GUITAR, "Flamenco Guitar", "גיטרת פלמנקו", K1 to 0.9f, K2 to 0.35f, K3 to 0.08f, K4 to 0.35f, K5 to 0.6f,
            EQ_ON to 1f, EQ_MID2_F to 3000f, EQ_MID2_G to 4f, inst = InstrumentIds.GUITAR),
        // ---------------- basses
        sampled("bass.finger", Family.BASS, "Finger Bass", "בס אצבעות", SampleSetIds.BASS_ELECTRIC, InstrumentIds.BASS,
            AMP_R to 0.12f, K1 to 0.1f, K2 to 0f, K3 to 0.1f, K4 to 0.3f, VEL_SENS to 0.7f,
            fx = p(COMP_ON to 1f, COMP_THRESH to -20f, COMP_RATIO to 3f)),
        pluck("bass.finger.model", Family.BASS, "Finger Bass (string model)", "בס אצבעות מסונתז", K1 to 0.32f, K2 to 0.6f, K3 to 0.25f, K4 to 0.5f, K5 to 0.3f,
            fx = p(COMP_ON to 1f, COMP_THRESH to -20f, COMP_RATIO to 3f), inst = InstrumentIds.BASS),
        pluck("bass.pick", Family.BASS, "Pick Bass", "בס מפרט", K1 to 0.62f, K2 to 0.4f, K3 to 0.12f, K4 to 0.45f,
            fx = p(COMP_ON to 1f, SAT_ON to 1f, SAT_DRIVE to 0.3f), inst = InstrumentIds.BASS),
        sampled("bass.upright", Family.BASS, "Upright Bass", "קונטרבס", SampleSetIds.BASS_UPRIGHT, InstrumentIds.BASS,
            AMP_R to 0.15f, K1 to 0.1f, K2 to 0f, K3 to 0.2f, K4 to 0.3f, VEL_SENS to 0.7f),
        pluck("bass.upright.model", Family.BASS, "Upright Bass (string model)", "קונטרבס מסונתז", K1 to 0.28f, K2 to 0.72f, K3 to 0.3f, K4 to 0.35f, K5 to 0.85f,
            inst = InstrumentIds.BASS),
        pluck("bass.fretless", Family.BASS, "Fretless Bass", "בס פרטלס", K1 to 0.4f, K2 to 0.55f, K3 to 0.45f, K4 to 0.75f, K5 to 0.5f,
            MONO to 1f, GLIDE to 0.06f, fx = chorus + p(COMP_ON to 1f), inst = InstrumentIds.BASS),
        analog("bass.synth", Family.BASS, "Classic Synth Bass", "בס סינתיסייזר", OSC1_WAVE to 1f, SUB_LEVEL to 0.5f, CUTOFF to 500f,
            RESONANCE to 0.3f, FILTER_ENV to 3f, FLT_D to 0.25f, FLT_S to 0.2f, AMP_A to 0.002f, AMP_D to 0.4f, AMP_S to 0.7f, AMP_R to 0.12f,
            MONO to 1f, GLIDE to 0.03f, KEY_TRACK to 0.3f, inst = InstrumentIds.SYNTH),
        analog("bass.808", Family.BASS, "Sub 808", "סאב 808", OSC1_WAVE to 0f, CUTOFF to 18000f, AMP_A to 0.002f, AMP_D to 1.8f, AMP_S to 0.5f,
            AMP_R to 0.3f, MONO to 1f, GLIDE to 0.05f, fx = p(SAT_ON to 1f, SAT_DRIVE to 0.45f), inst = InstrumentIds.SYNTH),
        analog("bass.acid", Family.BASS, "Acid Bass", "בס אסיד", OSC1_WAVE to 1f, CUTOFF to 380f, RESONANCE to 0.85f, FILTER_ENV to 4f,
            FLT_D to 0.18f, FLT_S to 0.05f, AMP_S to 0.8f, AMP_R to 0.08f, MONO to 1f, GLIDE to 0.06f,
            fx = p(DIST_ON to 1f, DIST_DRIVE to 0.3f, DIST_MIX to 0.5f), inst = InstrumentIds.SYNTH),
        analog("bass.reese", Family.BASS, "Reese Bass", "בס ריס", OSC1_WAVE to 1f, OSC2_WAVE to 1f, OSC2_LEVEL to 0.8f, OSC2_DETUNE to 18f,
            UNISON to 3f, UNISON_DETUNE to 10f, CUTOFF to 900f, AMP_S to 1f, AMP_R to 0.2f, MONO to 1f, fx = chorus, inst = InstrumentIds.SYNTH),
        fm("bass.fm", Family.BASS, "FM Bass", "בס FM", K1 to ratio(1f), K2 to 0.35f, K3 to 0.2f, K4 to 0.3f, AMP_D to 0.8f, AMP_S to 0.4f,
            AMP_R to 0.1f, MONO to 1f, fx = emptyMap(), inst = InstrumentIds.SYNTH),
        // ---------------- wind and brass
        analog("wind.brass", Family.WIND, "Brass Section", "קבוצת כלי נשיפה ממתכת", OSC1_WAVE to 1f, UNISON to 3f, UNISON_DETUNE to 8f, CUTOFF to 1300f,
            FILTER_ENV to 2.2f, FLT_A to 0.06f, FLT_D to 0.3f, FLT_S to 0.5f, AMP_A to 0.03f, AMP_S to 0.9f, AMP_R to 0.2f, VEL_SENS to 0.8f,
            LFO_RATE to 5f, LFO_DELAY to 0.4f, LFO_PITCH to 6f, fx = reverbSmall, inst = InstrumentIds.BRASS),
        // recorded trumpet without vibrato: the LFO adds vibrato that fades in after 0.35 s
        sampled("wind.trumpet", Family.WIND, "Trumpet", "חצוצרה", SampleSetIds.TRUMPET, InstrumentIds.TRUMPET,
            AMP_A to 0.008f, AMP_R to 0.12f, K1 to 0.1f, K2 to 0f, K3 to 0.25f, K4 to 0.25f, VEL_SENS to 0.6f, MONO to 1f,
            GLIDE to 0.03f, LFO_RATE to 5.4f, LFO_DELAY to 0.35f, LFO_PITCH to 12f),
        brass("wind.trumpet.model", Family.WIND, "Trumpet (lip model)", "חצוצרה (מודל שפתיים)", InstrumentIds.TRUMPET, K1 to 0.5f, K2 to 0.6f, K3 to 0.45f),
        brass("wind.trumpet.harmon", Family.WIND, "Harmon-Muted Trumpet", "חצוצרה עם עמעם", InstrumentIds.TRUMPET, K2 to 0.45f, K3 to 0.2f,
            K4 to 0.9f, LFO_PITCH to 8f),
        brass("wind.flugelhorn", Family.WIND, "Flugelhorn", "פליגלהורן", InstrumentIds.TRUMPET, K1 to 0.35f, K2 to 0.35f, K3 to 0f,
            AMP_A to 0.06f, fx = reverbHall),
        brass("wind.trombone", Family.WIND, "Trombone (slide)", "טרומבון", InstrumentIds.BRASS, K1 to 0.4f, K2 to 0.55f, K3 to 0.6f,
            GLIDE to 0.12f, LFO_PITCH to 6f),
        brass("wind.horns", Family.WIND, "French Horn", "קרן יער", InstrumentIds.BRASS, K1 to 0.3f, K2 to 0.3f, K3 to 0f, K4 to 0.4f,
            AMP_A to 0.08f, AMP_R to 0.25f, LFO_PITCH to 0f, fx = reverbHall),
        flute("wind.flute", Family.WIND, "Concert Flute (jet model)", "חליל צד", InstrumentIds.FLUTE, K1 to 0.45f, K2 to 0.6f, K3 to 0.15f,
            K4 to 0.6f, K5 to 0.25f, K6 to 0f, K7 to 0.6f),
        flute("wind.piccolo", Family.WIND, "Piccolo", "פיקולו", InstrumentIds.FLUTE, K1 to 0.6f, K2 to 0.75f, K3 to 0.1f, K4 to 1f, K5 to 0.4f,
            K6 to 0f, K7 to 0.8f, OSC1_OCT to 1f, LFO_PITCH to 8f, fx = reverbSmall),
        flute("wind.shakuhachi", Family.WIND, "Bamboo Flute (breath tremolo)", "חליל במבוק", InstrumentIds.FLUTE, K1 to 0.05f, K2 to 0.2f,
            K3 to 1f, K4 to 0.45f, K5 to 1f, K6 to 0.1f, K7 to 0.3f, K8 to 0.7f, LFO_PITCH to 0f, AMP_A to 0.15f),
        sampled("wind.clarinet.sampled", Family.WIND, "Clarinet", "קלרינט מוקלט", SampleSetIds.CLARINET, InstrumentIds.CLARINET,
            AMP_A to 0.01f, AMP_R to 0.15f, K1 to 0.4f, K2 to 0f, K3 to 0.3f, K4 to 0.2f, VEL_SENS to 0.6f, MONO to 1f, GLIDE to 0.03f),   // K1 0.15 -> 0.4 (round 7)
        reed("wind.clarinet", Family.WIND, "Clarinet (reed model)", "קלרינט", InstrumentIds.CLARINET, 0, K2 to 0.4f, K3 to 0.5f, K4 to 0.15f,
            K5 to 0.45f, K6 to 0.4f, K7 to 0f, LFO_PITCH to 4f),
        sampled("wind.sax", Family.WIND, "Tenor Saxophone", "סקסופון טנור", SampleSetIds.SAX_TENOR, InstrumentIds.SAX,
            AMP_A to 0.01f, AMP_R to 0.12f, K1 to 0.1f, K2 to 0f, K3 to 0.25f, K4 to 0.25f, VEL_SENS to 0.6f, MONO to 1f,
            GLIDE to 0.03f, LFO_RATE to 5f, LFO_DELAY to 0.4f, LFO_PITCH to 10f),
        reed("wind.sax.model", Family.WIND, "Tenor Saxophone (reed model)", "סקסופון טנור (מודל)", InstrumentIds.SAX, 1, K2 to 0.6f, K3 to 0.45f, K4 to 0.35f,
            K5 to 0.6f, K6 to 0.7f, K7 to 0.15f, K8 to 0.3f, OSC1_OCT to -1f),
        sampled("wind.altosax", Family.WIND, "Alto Sax", "סקסופון אלט", SampleSetIds.SAX_ALTO, InstrumentIds.SAX,
            AMP_A to 0.01f, AMP_R to 0.12f, K1 to 0.1f, K2 to 0f, K3 to 0.25f, K4 to 0.25f, VEL_SENS to 0.6f, MONO to 1f,
            GLIDE to 0.03f, LFO_RATE to 5.2f, LFO_DELAY to 0.4f, LFO_PITCH to 10f),
        reed("wind.altosax.model", Family.WIND, "Alto Sax (bright, reed model)", "סקסופון אלט (מודל)", InstrumentIds.SAX, 1, K2 to 0.8f, K3 to 0.3f, K4 to 0.2f,
            K5 to 0.9f, K6 to 1f, K7 to 0f, K8 to 0.7f, DIST_ON to 1f, DIST_DRIVE to 0.15f, DIST_MIX to 0.3f),
        reed("wind.oboe", Family.WIND, "Oboe-like Double Reed", "אבוב", InstrumentIds.MIZMAR, 2, K2 to 0.2f, K3 to 0.7f, K4 to 0.05f,
            K5 to 0.25f, K6 to 0.15f, K7 to 0f, LFO_PITCH to 10f, fx = reverbHall),
        analog("wind.harmonica", Family.WIND, "Harmonica", "מפוחית", OSC1_WAVE to 2f, PULSE_WIDTH to 0.28f, NOISE_LEVEL to 0.05f,
            CUTOFF to 2800f, AMP_A to 0.03f, AMP_S to 0.9f, AMP_R to 0.1f, LFO_RATE to 6f, LFO_AMP to 0.15f, fx = reverbSmall,
            inst = InstrumentIds.ACCORDION),
        sampled("wind.accordion", Family.WIND, "Accordion", "אקורדיון", SampleSetIds.ACCORDION, InstrumentIds.ACCORDION,
            AMP_A to 0.03f, AMP_R to 0.13f, K1 to 0.08f, K2 to 0.1f, K3 to 0.25f, K4 to 0.2f, VEL_SENS to 0.4f),   // K1 0.2 -> 0.08 (round 7: the touch's tone)
        freeReed("wind.accordion.musette", Family.WIND, "Accordion (French musette)", "אקורדיון מוזט", K1 to 0f, K2 to 1f, K3 to 0.9f, K4 to 0.9f,
            K5 to 0f, K6 to 0.5f, K7 to 0f, K8 to 0.6f, K9 to 0.2f, LFO_RATE to 5.5f, LFO_AMP to 0.08f),
        freeReed("wind.melodica", Family.WIND, "Melodica", "מלודיקה", K1 to 0f, K2 to 1f, K3 to 0f, K4 to 0f, K5 to 0f, K6 to 0f, K7 to 0f,
            K8 to 0.9f, K9 to 0.5f, MONO to 0f, AMP_A to 0.015f),
        // ---------------- world strings and hammered dulcimers
        pluck("world.sitar", Family.WORLD, "Sitar-style Strings", "מיתרי סיטאר", K1 to 0.95f, K2 to 0.08f, K3 to 0.05f, K4 to 0.85f, K5 to 0.2f,
            fx = p(EQ_ON to 1f, EQ_MID2_F to 3200f, EQ_MID2_G to 9f, EQ_MID2_Q to 3f, CHO_ON to 1f, CHO_MIX to 0.3f) + reverbSmall,
            inst = InstrumentIds.SAZ),
        pluck("world.harp", Family.WORLD, "Harp", "נבל", K1 to 0.5f, K2 to 0.4f, K3 to 0.45f, K4 to 0.8f, K5 to 0.3f, fx = reverbHall,
            inst = InstrumentIds.HARP),
        pluck("world.koto", Family.WORLD, "Koto", "קוטו", K1 to 0.72f, K2 to 0.32f, K3 to 0.12f, K4 to 0.55f, K5 to 0.5f, fx = reverbHall,
            inst = InstrumentIds.HARP),
        lute("world.mandolin", Family.WORLD, "Mandolin", "מנדולינה", InstrumentIds.BOUZOUKI, 5, K2 to 0.75f, K3 to 0.5f, K4 to 0.5f, K5 to 0.5f),
        lute("world.balalaika", Family.WORLD, "Balalaika (tremolo picking)", "בללייקה", InstrumentIds.BOUZOUKI, 5, K2 to 0.9f, K3 to 0.25f,
            K4 to 0.2f, K5 to 1f, K7 to 0f, LFO_RATE to 9f, LFO_AMP to 0.7f, LFO_SHAPE to 2f),
        hammered("world.dulcimer", Family.WORLD, "Hammered Dulcimer", "דולצימר מוקש", 2, K1 to 0.6f, K2 to 0.5f, K3 to 0.4f, K4 to 0.5f,
            K5 to 0.4f, K6 to 0.3f, K7 to 0f),
        // ---------------- mallets and bells (FM)
        fm("mallet.marimba", Family.MALLETS, "Marimba", "מרימבה", K1 to ratio(4f), K2 to 0.18f, K3 to 0.05f, AMP_A to 0.001f, AMP_D to 0.6f,
            AMP_S to 0f, AMP_R to 0.3f, inst = InstrumentIds.MALLETS),
        fm("mallet.vibes", Family.MALLETS, "Vibraphone", "ויברפון", K1 to ratio(4f), K2 to 0.1f, K3 to 0.3f, AMP_D to 3f, AMP_S to 0f,
            AMP_R to 1f, LFO_RATE to 5f, LFO_AMP to 0.3f, fx = reverbHall, inst = InstrumentIds.MALLETS),
        fm("mallet.bell", Family.MALLETS, "FM Bell", "פעמון", K1 to ratio(3.5f), K2 to 0.45f, K3 to 0.8f, AMP_D to 4f, AMP_S to 0f, AMP_R to 2f,
            fx = reverbHall, inst = InstrumentIds.MALLETS),
        fm("mallet.musicbox", Family.MALLETS, "Music Box", "תיבת נגינה", K1 to ratio(4f), K2 to 0.22f, K3 to 0.12f, K5 to 0.3f,
            AMP_D to 1.2f, AMP_S to 0f, AMP_R to 0.6f, OSC1_OCT to 1f, fx = reverbHall, inst = InstrumentIds.MALLETS),
        fm("mallet.kalimba", Family.MALLETS, "Kalimba", "קלימבה", K1 to ratio(5f), K2 to 0.2f, K3 to 0.04f, AMP_D to 0.9f, AMP_S to 0f, AMP_R to 0.4f,
            inst = InstrumentIds.MALLETS),
        fm("mallet.steel", Family.MALLETS, "Steel Drum", "תוף פלדה", K1 to ratio(2f), K2 to 0.25f, K3 to 0.15f, K4 to 0.2f, AMP_D to 1f,
            AMP_S to 0f, AMP_R to 0.4f, inst = InstrumentIds.MALLETS),
        fm("mallet.xylophone", Family.MALLETS, "Xylophone", "קסילופון", K1 to ratio(7f), K2 to 0.3f, K3 to 0.02f, K5 to 0.6f, K6 to 0.05f,
            AMP_D to 0.25f, AMP_S to 0f, AMP_R to 0.12f, OSC1_OCT to 1f, inst = InstrumentIds.MALLETS),
        fm("mallet.glock", Family.MALLETS, "Glockenspiel", "פעמונייה", K1 to ratio(2.5f), K2 to 0.08f, K3 to 0.4f, K5 to 0.5f, K6 to 0.3f,
            AMP_D to 2.5f, AMP_S to 0f, AMP_R to 1.2f, OSC1_OCT to 2f, fx = reverbHall, inst = InstrumentIds.MALLETS),
        // ---------------- leads
        analog("lead.saw", Family.LEAD, "Saw Lead", "ליד מסור", OSC1_WAVE to 1f, UNISON to 3f, UNISON_DETUNE to 10f, CUTOFF to 4500f,
            RESONANCE to 0.25f, AMP_S to 0.9f, AMP_R to 0.2f, MONO to 1f, GLIDE to 0.04f, fx = p(DLY_ON to 1f, DLY_MIX to 0.2f) + reverbSmall,
            inst = InstrumentIds.SYNTH),
        analog("lead.square", Family.LEAD, "Square Lead", "ליד ריבוע", OSC1_WAVE to 2f, CUTOFF to 3500f, AMP_S to 0.9f, AMP_R to 0.15f,
            MONO to 1f, GLIDE to 0.03f, LFO_RATE to 5.5f, LFO_DELAY to 0.3f, LFO_PITCH to 10f, fx = reverbSmall, inst = InstrumentIds.SYNTH),
        analog("lead.supersaw", Family.LEAD, "Supersaw", "סופרסו", OSC1_WAVE to 1f, UNISON to 7f, UNISON_DETUNE to 28f, UNISON_SPREAD to 1f,
            CUTOFF to 9000f, AMP_S to 1f, AMP_R to 0.3f, fx = reverbHall + p(DLY_ON to 1f, DLY_MIX to 0.15f), inst = InstrumentIds.SYNTH),
        analog("lead.chip", Family.LEAD, "Chip Lead", "ליד 8 ביט", OSC1_WAVE to 2f, PULSE_WIDTH to 0.25f, CUTOFF to 18000f, AMP_A to 0.001f,
            AMP_S to 1f, AMP_R to 0.05f, VEL_SENS to 0f, inst = InstrumentIds.SYNTH),
        analog("lead.whistle", Family.LEAD, "Whistle", "שריקה", OSC1_WAVE to 0f, NOISE_LEVEL to 0.04f, AMP_A to 0.05f, AMP_S to 1f, AMP_R to 0.2f,
            MONO to 1f, GLIDE to 0.07f, LFO_RATE to 5.5f, LFO_DELAY to 0.2f, LFO_PITCH to 16f, fx = reverbHall, inst = InstrumentIds.SYNTH),
        analog("lead.theremin", Family.LEAD, "Theremin", "תרמין", OSC1_WAVE to 0f, OSC2_WAVE to 3f, OSC2_LEVEL to 0.3f, CUTOFF to 6000f,
            AMP_A to 0.06f, AMP_S to 1f, AMP_R to 0.35f, MONO to 1f, GLIDE to 0.12f, LFO_RATE to 6f, LFO_PITCH to 14f, fx = reverbHall,
            inst = InstrumentIds.SYNTH),
        analog("lead.air", Family.LEAD, "Air Synth", "סינת' אוויר", OSC1_WAVE to 1f, OSC2_WAVE to 2f, OSC2_LEVEL to 0.5f, OSC2_SEMI to 7f,
            CUTOFF to 1200f, RESONANCE to 0.6f, AMP_A to 0.04f, AMP_S to 1f, AMP_R to 0.5f, MONO to 1f, GLIDE to 0.1f,
            fx = reverbHall + p(DLY_ON to 1f, DLY_MIX to 0.3f), inst = InstrumentIds.SYNTH),
        analog("lead.mizrahi", Family.LEAD, "Mizrahi Synth Lead", "ליד מזרחי", OSC1_WAVE to 2f, PULSE_WIDTH to 0.35f, OSC2_WAVE to 1f,
            OSC2_LEVEL to 0.45f, OSC2_DETUNE to 6f, CUTOFF to 5200f, RESONANCE to 0.2f, AMP_A to 0.01f, AMP_S to 1f, AMP_R to 0.18f, MONO to 1f,
            GLIDE to 0.05f, LFO_RATE to 6.5f, LFO_DELAY to 0.25f, LFO_PITCH to 22f,
            fx = reverbSmall + p(DLY_ON to 1f, DLY_MIX to 0.22f, DLY_FEEDBACK to 0.3f, DLY_BEATS to 0.5f), inst = InstrumentIds.SYNTH),
        analog("lead.sync", Family.LEAD, "Hard Lead (detuned square + saw)", "ליד חד", OSC1_WAVE to 2f, PULSE_WIDTH to 0.12f, OSC2_WAVE to 1f,
            OSC2_SEMI to 12f, OSC2_LEVEL to 0.6f, CUTOFF to 7000f, FILTER_DRIVE to 0.6f, AMP_S to 1f, AMP_R to 0.12f, MONO to 1f,
            fx = p(DIST_ON to 1f, DIST_DRIVE to 0.35f, DIST_MIX to 0.5f), inst = InstrumentIds.SYNTH),
        // ---------------- pads
        analog("pad.warm", Family.PAD, "Warm Pad", "פד חם", OSC1_WAVE to 1f, UNISON to 5f, UNISON_DETUNE to 14f, CUTOFF to 1500f,
            AMP_A to 0.8f, AMP_S to 1f, AMP_R to 1.6f, LFO_RATE to 0.25f, LFO_CUTOFF to 0.5f, fx = chorus + reverbHall, inst = InstrumentIds.SYNTH),
        fm("pad.glass", Family.PAD, "Glass Pad", "פד זכוכית", K1 to ratio(3f), K2 to 0.12f, K3 to 1f, K7 to 0.5f, AMP_A to 1f, AMP_S to 1f,
            AMP_R to 2f, fx = chorus + reverbHall, inst = InstrumentIds.SYNTH),
        analog("pad.dark", Family.PAD, "Dark Pad", "פד כהה", OSC1_WAVE to 1f, OSC2_WAVE to 1f, OSC2_LEVEL to 0.6f, OSC2_SEMI to -12f,
            UNISON to 4f, CUTOFF to 550f, RESONANCE to 0.3f, AMP_A to 1.2f, AMP_S to 1f, AMP_R to 2f, fx = reverbHall, inst = InstrumentIds.SYNTH),
        analog("pad.shimmer", Family.PAD, "Shimmer Pad", "פד מנצנץ", OSC1_WAVE to 1f, OSC2_WAVE to 0f, OSC2_SEMI to 12f, OSC2_LEVEL to 0.5f,
            UNISON to 7f, UNISON_DETUNE to 22f, UNISON_SPREAD to 1f, CUTOFF to 6000f, AMP_A to 1.5f, AMP_S to 1f, AMP_R to 2.5f,
            fx = chorus + p(REV_ON to 1f, REV_SIZE to 0.95f, REV_MIX to 0.45f), inst = InstrumentIds.SYNTH),
        analog("pad.sweep", Family.PAD, "Sweep Pad", "פד סוויפ", OSC1_WAVE to 1f, UNISON to 5f, CUTOFF to 300f, RESONANCE to 0.55f,
            FILTER_ENV to 4.5f, FLT_A to 3f, FLT_S to 0.7f, FLT_R to 2f, AMP_A to 0.6f, AMP_S to 1f, AMP_R to 2f, fx = reverbHall,
            inst = InstrumentIds.SYNTH),
        freeReed("pad.reeds", Family.PAD, "Breathing Reed Pad", "פד לשוניות נושם", K1 to 0.8f, K2 to 0.6f, K3 to 0.5f, K4 to 0.5f, K5 to 0.3f,
            K6 to 0.3f, K7 to 1f, K8 to 0.3f, K9 to 0.3f, AMP_A to 1.2f, AMP_R to 1.5f, LFO_RATE to 0.3f, LFO_AMP to 0.3f,
            fx = chorus + reverbHall, inst = InstrumentIds.SYNTH),
        // ---------------- synth keys and plucks
        analog("synth.pluck", Family.SYNTH, "Synth Pluck", "פלאק סינת'", OSC1_WAVE to 1f, UNISON to 3f, CUTOFF to 700f, FILTER_ENV to 4f,
            FLT_D to 0.18f, FLT_S to 0f, AMP_A to 0.001f, AMP_D to 0.4f, AMP_S to 0f, AMP_R to 0.25f,
            fx = p(DLY_ON to 1f, DLY_MIX to 0.25f) + reverbSmall, inst = InstrumentIds.SYNTH),
        analog("synth.stab", Family.SYNTH, "Chord Stab", "סטאב אקורד", OSC1_WAVE to 1f, UNISON to 5f, UNISON_DETUNE to 18f, CUTOFF to 1600f,
            FILTER_ENV to 2.5f, FLT_D to 0.15f, FLT_S to 0.2f, AMP_A to 0.001f, AMP_D to 0.35f, AMP_S to 0.2f, AMP_R to 0.2f, fx = reverbSmall,
            inst = InstrumentIds.SYNTH),
        analog("synth.brass", Family.SYNTH, "Synth Brass", "בראס סינת'", OSC1_WAVE to 1f, OSC2_WAVE to 1f, OSC2_LEVEL to 0.7f, OSC2_DETUNE to 9f,
            CUTOFF to 900f, FILTER_ENV to 3f, FLT_A to 0.08f, FLT_D to 0.5f, FLT_S to 0.4f, AMP_A to 0.03f, AMP_S to 0.9f, AMP_R to 0.3f, fx = chorus,
            inst = InstrumentIds.SYNTH),
        analog("synth.keys", Family.SYNTH, "Poly Keys", "קלידים פוליפוניים", OSC1_WAVE to 2f, PULSE_WIDTH to 0.35f, OSC2_WAVE to 1f, OSC2_LEVEL to 0.4f,
            CUTOFF to 2500f, FILTER_ENV to 1.5f, FLT_D to 0.4f, AMP_D to 1f, AMP_S to 0.5f, AMP_R to 0.4f, LFO_RATE to 0.3f, LFO_PITCH to 3f,
            fx = chorus, inst = InstrumentIds.SYNTH),
        fm("synth.digital", Family.SYNTH, "Digital Bell Keys", "קלידים דיגיטליים", K1 to ratio(9f), K2 to 0.4f, K3 to 0.25f, K4 to 0.2f,
            K7 to 0.15f, AMP_D to 1.2f, AMP_S to 0.3f, AMP_R to 0.5f, fx = chorus + reverbSmall, inst = InstrumentIds.SYNTH),
        analog("synth.arp", Family.SYNTH, "Arp Blip", "בליפ ארפג'יו", OSC1_WAVE to 2f, PULSE_WIDTH to 0.5f, CUTOFF to 2400f, RESONANCE to 0.5f,
            FILTER_ENV to 3f, FLT_D to 0.08f, FLT_S to 0f, AMP_A to 0.001f, AMP_D to 0.15f, AMP_S to 0f, AMP_R to 0.06f,
            fx = p(DLY_ON to 1f, DLY_MIX to 0.35f, DLY_FEEDBACK to 0.45f, DLY_BEATS to 0.375f), inst = InstrumentIds.SYNTH),
        // ---------------- drum kits: recorded strokes where the percussion pack has them (sampled = true), synthesised otherwise
        drums("drums.acoustic", "Studio Acoustic Kit", "ערכת תופים אקוסטית", KIT_ACOUSTIC, REV_ON to 1f, REV_SIZE to 0.25f, REV_MIX to 0.12f, sampled = true),
        drums("drums.acoustic.synth", "Synthesised Acoustic Kit", "ערכת תופים מסונתזת", KIT_ACOUSTIC, REV_ON to 1f, REV_SIZE to 0.25f,
            REV_MIX to 0.12f),
        drums("drums.tight", "Tight Pop Kit", "ערכת פופ הדוקה", KIT_ACOUSTIC, K3 to 0.2f, K4 to 0.85f, K2 to 0.62f, COMP_ON to 1f,
            COMP_THRESH to -24f, COMP_RATIO to 6f, COMP_MAKEUP to 4f, sampled = true),
        drums("drums.808", "Boom 808 Kit", "ערכת 808", KIT_808, SAT_ON to 1f, SAT_DRIVE to 0.25f),
        drums("drums.909", "Punch 909 Kit", "ערכת 909", KIT_909, COMP_ON to 1f, COMP_THRESH to -16f),
        drums("drums.lofi", "Lo-fi Kit", "ערכת לו-פיי", KIT_LOFI, FLT_ON to 1f, FLT_FX_CUTOFF to 7000f, SAT_ON to 1f, SAT_DRIVE to 0.4f),
        drums("drums.jazz", "Jazz Kit (brushes feel)", "ערכת ג'אז", KIT_JAZZ, REV_ON to 1f, REV_SIZE to 0.45f, REV_MIX to 0.18f),
        drums("drums.rock", "Big Rock Kit", "ערכת רוק", KIT_ROCK, COMP_ON to 1f, COMP_THRESH to -20f, COMP_RATIO to 4f, COMP_MAKEUP to 4f, REV_ON to 1f,
            REV_SIZE to 0.6f, REV_MIX to 0.2f, sampled = true),
        drums("drums.world", "Middle Eastern & World Percussion", "כלי הקשה מזרחיים ועולמיים", KIT_WORLD, REV_ON to 1f, REV_SIZE to 0.4f,
            REV_MIX to 0.15f, inst = InstrumentIds.PERCUSSION),
        drums("drums.oriental", "Oriental Ensemble Kit", "ערכת אנסמבל מזרחי", KIT_ORIENTAL, REV_ON to 1f, REV_SIZE to 0.55f, REV_MIX to 0.2f,
            inst = InstrumentIds.PERCUSSION, sampled = true),
        drums("drums.wedding", "Wedding Band Kit", "ערכת תופי חתונה", KIT_WEDDING, COMP_ON to 1f, COMP_THRESH to -18f, COMP_RATIO to 4f,
            REV_ON to 1f, REV_SIZE to 0.5f, REV_MIX to 0.15f, inst = InstrumentIds.WEDDING_DRUMS),
        // ---------------- sampler
        Preset("sampler.basic", Family.SAMPLER, "Sampler", "סמפלר", p(KIND to Kind.SAMPLER.toFloat(), K1 to 0f, K2 to 1f, K3 to 0.5f, K4 to 0f,
            K5 to 0f, AMP_A to 0.002f, AMP_S to 1f, AMP_R to 0.15f, CUTOFF to 18000f, VEL_SENS to 0.6f), InstrumentIds.SAMPLER),
        Preset("sampler.pads", Family.SAMPLER, "Sample Pads (slices)", "פדים מסמפל", p(KIND to Kind.SAMPLER.toFloat(), K1 to 0f, K2 to 1f,
            K3 to 0.5f, K4 to 0f, K5 to 1f, AMP_A to 0.001f, AMP_S to 1f, AMP_R to 0.05f, CUTOFF to 18000f, VEL_SENS to 0.7f), InstrumentIds.SAMPLER),

        // ================= Arabic and Middle Eastern instruments =================
        // ---- lutes: oud, qanun, buzuq, saz, bouzouki
        lute("world.oud", Family.ORIENTAL_STRINGS, "Oud (Arabic)", "עוד", InstrumentIds.OUD, 0, K2 to 0.55f, K3 to 0.5f, K4 to 0.5f, K5 to 0.5f,
            K6 to 0f, K7 to 0.3f, K8 to 0.45f, MONO to 0f, VEL_SENS to 0.75f, fx = reverbSmall + p(SAT_ON to 1f, SAT_DRIVE to 0.12f)),
        lute("oud.turkish", Family.ORIENTAL_STRINGS, "Turkish Ud (bright, light)", "עוד טורקי", InstrumentIds.OUD, 0, K2 to 0.85f, K3 to 0.25f,
            K4 to 0.4f, K5 to 0.3f, K6 to 0f, K7 to 0.5f, K8 to 0.7f, EQ_ON to 1f, EQ_MID2_F to 2600f, EQ_MID2_G to 4f),
        lute("oud.iraqi", Family.ORIENTAL_STRINGS, "Iraqi Oud (deep)", "עוד עיראקי עמוק", InstrumentIds.OUD, 0, K2 to 0.3f, K3 to 0.8f, K4 to 0.35f,
            K5 to 0.8f, K6 to 0f, K7 to 0.6f, K8 to 0.25f, EQ_ON to 1f, EQ_LOW_F to 140f, EQ_LOW_G to 5f, fx = reverbHall),
        lute("oud.taqsim", Family.ORIENTAL_STRINGS, "Oud Taqsim (slides, mono)", "עוד לטקסים", InstrumentIds.OUD, 0, K2 to 0.6f, K3 to 0.4f,
            K4 to 1f, K5 to 0.5f, K6 to 0f, K7 to 0.8f, K8 to 0.35f, MONO to 1f, GLIDE to 0.09f, AMP_R to 0.3f, VEL_SENS to 0.75f, fx = reverbHall),
        lute("world.qanun", Family.ORIENTAL_STRINGS, "Qanun", "קאנון", InstrumentIds.QANUN, 1, K2 to 0.95f, K3 to 0.3f, K4 to 0.6f, K5 to 0.5f,
            K6 to 0f, K8 to 0.35f, AMP_R to 0.5f, VEL_SENS to 0.75f, fx = reverbHall),
        // recorded kanun (Barış Bozkurt, CompMusic, CC0): one take per semitone F3-E6, a single dynamic, lossy source
        sampled("qanun.recorded", Family.ORIENTAL_STRINGS, "Qanun (recorded notes)", "קאנון מוקלט", SampleSetIds.QANUN_REC, InstrumentIds.QANUN,
            AMP_R to 0.6f, K1 to 0.45f, K2 to 0.3f, K3 to 0.3f, K4 to 0.35f, VEL_SENS to 0.7f, fx = reverbHall),
        lute("qanun.bright", Family.ORIENTAL_STRINGS, "Qanun (hard picks, dry)", "קאנון יבש וחד", InstrumentIds.QANUN, 1, K2 to 1f, K3 to 0.2f,
            K4 to 0.5f, K5 to 0.9f, K6 to 0f, K8 to 0.8f, AMP_R to 0.25f, fx = reverbSmall),
        lute("buzuq", Family.ORIENTAL_STRINGS, "Buzuq", "בוזוק", InstrumentIds.BUZUQ, 2, K2 to 0.7f, K3 to 0.5f, K4 to 0.6f, K5 to 0.5f,
            K6 to 0.3f, K7 to 0.5f, K8 to 0.5f),
        lute("saz", Family.ORIENTAL_STRINGS, "Saz / Baglama (buzz, drones)", "סאז / בגלמה", InstrumentIds.SAZ, 3, K2 to 0.8f, K3 to 0.35f,
            K4 to 0.7f, K5 to 0.6f, K6 to 0.6f, K7 to 0.9f, K8 to 0.6f),
        lute("saz.cura", Family.ORIENTAL_STRINGS, "Cura Saz (small, high)", "סאז ג'ורה", InstrumentIds.SAZ, 3, K2 to 1f, K3 to 0.15f, K4 to 0.3f,
            K5 to 0.2f, K6 to 0.15f, K7 to 0.2f, K8 to 0.9f, OSC1_OCT to 1f),
        lute("world.bouzouki", Family.ORIENTAL_STRINGS, "Bouzouki (octave courses)", "בוזוקי", InstrumentIds.BOUZOUKI, 4, K2 to 0.8f, K3 to 0.35f,
            K4 to 0.7f, K5 to 0.4f, K7 to 0.4f, K8 to 0.5f, fx = reverbSmall + p(CHO_ON to 1f, CHO_DEPTH to 0.25f, CHO_MIX to 0.25f)),
        // ---- hammered and bowed
        hammered("santur", Family.ORIENTAL_STRINGS, "Santur", "סנטור", 0, K1 to 0.75f, K2 to 1f, K3 to 0.45f, K4 to 0.7f, K5 to 0.3f, K6 to 0.6f,
            K7 to 0f),
        hammered("santur.felt", Family.ORIENTAL_STRINGS, "Santur with Felt Mallets", "סנטור במקושי לבד", 0, K1 to 0.1f, K2 to 1f, K3 to 0.25f,
            K4 to 0.85f, K5 to 0.5f, K6 to 0.2f, K7 to 0f, VEL_SENS to 0.4f),
        // Arabic bowed strings: a narrow vibrato centred on the note (about +-15 c, fading in), so the quarter
        // tones stay heard as quarter tones (round 5; the tarab violin had +-34 c)
        bowed("violin.arabic", Family.ORIENTAL_STRINGS, "Arabic Violin (slides)", "כינור ערבי", InstrumentIds.ARABIC_VIOLIN, 1, K1 to 0.4f,
            K2 to 0.35f, K3 to 0.5f, K5 to 0.3f, K6 to 0.15f, K7 to 0.85f, K8 to 0.2f, MONO to 1f, GLIDE to 0.12f, LFO_RATE to 6f,
            LFO_PITCH to 16f, LFO_DELAY to 0.25f),
        bowed("violin.arabic.tarab", Family.ORIENTAL_STRINGS, "Tarab Violin (lyrical, hall)", "כינור טרב", InstrumentIds.ARABIC_VIOLIN, 1,
            K1 to 0.3f, K2 to 0.55f, K3 to 0.35f, K5 to 0.15f, K6 to 0.05f, K7 to 1f, K8 to 0f, AMP_A to 0.28f, AMP_R to 0.45f, MONO to 1f,
            GLIDE to 0.18f, LFO_RATE to 5.2f, LFO_PITCH to 18f, LFO_DELAY to 0.4f,
            fx = p(REV_ON to 1f, REV_SIZE to 0.9f, REV_MIX to 0.4f, DLY_ON to 1f, DLY_MIX to 0.12f)),
        // polyphonic: two keys at once are a double stop (two strings under one bow), not a legato step
        bowed("violin.arabic.double", Family.ORIENTAL_STRINGS, "Arabic Violin (double stops)", "כינור ערבי בדאבל סטופ",
            InstrumentIds.ARABIC_VIOLIN, 1, K1 to 0.55f, K2 to 0.3f, K3 to 0.6f, K5 to 0.45f, K6 to 0.3f, K7 to 0.7f, K8 to 0.45f,
            AMP_A to 0.05f, AMP_R to 0.15f, MONO to 0f, GLIDE to 0f, LFO_RATE to 6.5f, LFO_PITCH to 14f, LFO_DELAY to 0.2f, fx = reverbSmall),
        bowed("rebab", Family.ORIENTAL_STRINGS, "Rebab (spike fiddle)", "רבאב", InstrumentIds.REBAB, 3, K1 to 0.65f, K2 to 0.3f, K3 to 0.45f,
            K5 to 0.5f, K6 to 0.5f, K7 to 0.9f, K8 to 0.4f, MONO to 1f, GLIDE to 0.1f, LFO_PITCH to 15f, fx = reverbSmall),
        bowed("kamancheh", Family.ORIENTAL_STRINGS, "Kamancheh", "כמנצ'ה", InstrumentIds.REBAB, 4, K1 to 0.45f, K2 to 0.25f, K3 to 0.6f, K5 to 0.75f,
            K6 to 0.3f, K7 to 0.8f, K8 to 0.2f, MONO to 1f, GLIDE to 0.08f, LFO_RATE to 6.5f, LFO_PITCH to 15f),
        bowed("cello.arabic", Family.ORIENTAL_STRINGS, "Arabic Cello (takht bass)", "צ'לו ערבי", InstrumentIds.CELLO, 2, K1 to 0.6f, K2 to 0.3f,
            K3 to 0.6f, K5 to 0.7f, K6 to 0.3f, K7 to 0.6f, K8 to 0.6f, AMP_A to 0.05f, GLIDE to 0.08f, MONO to 1f, LFO_PITCH to 12f,
            fx = reverbSmall),
        // ---- winds: ney, kawala, mizmar, duduk
        flute("wind.ney", Family.ORIENTAL_WIND, "Ney (breathy, rises into notes)", "נאי", InstrumentIds.NEY, K1 to 0.3f, K2 to 0.45f, K3 to 0.65f,
            K4 to 0.25f, K5 to 0.6f, K6 to 0.6f, K7 to 0.4f, K8 to 0.15f, GLIDE to 0.035f, LFO_RATE to 4.8f, K9 to 1f, LFO_PITCH to 16f),
        // recorded ney notes cut from home recordings (avnonsen, CC0): 13 pitches F4-C6, partial
        sampled("ney.recorded", Family.ORIENTAL_WIND, "Ney (recorded notes)", "נאי מוקלט", SampleSetIds.NEY_REC, InstrumentIds.NEY,
            AMP_A to 0.06f, AMP_R to 0.2f, K1 to 0.3f, K2 to 0f, K3 to 0.3f, K4 to 0.3f, VEL_SENS to 0.4f, MONO to 1f, GLIDE to 0.08f,
            LFO_PITCH to 0f, fx = reverbHall),
        flute("ney.turkish", Family.ORIENTAL_WIND, "Turkish Ney (airy, dark)", "נאי טורקי", InstrumentIds.NEY, K1 to 0.15f, K2 to 0.3f, K3 to 0.9f,
            K4 to 0.05f, K5 to 0.4f, K6 to 0.4f, K7 to 0.2f, K8 to 0.4f, AMP_A to 0.18f, K9 to 1f, LFO_PITCH to 10f, GLIDE to 0.035f,
            fx = p(REV_ON to 1f, REV_SIZE to 0.92f, REV_MIX to 0.4f)),
        flute("kawala", Family.ORIENTAL_WIND, "Kawala (bright cane)", "קוואלה", InstrumentIds.KAWALA, K1 to 0.95f, K2 to 0.85f, K3 to 0.6f,
            K4 to 1f, K5 to 0.85f, K6 to 0.25f, K7 to 0.9f, K8 to 0f, AMP_A to 0.03f, LFO_RATE to 6.2f, K9 to 1f, LFO_PITCH to 20f, fx = reverbSmall),
        reed("mizmar", Family.ORIENTAL_WIND, "Mizmar (Saidi double reed)", "מזמאר", InstrumentIds.MIZMAR, 2, K2 to 0.9f, K3 to 0.4f, K4 to 0.25f,
            K5 to 1f, K6 to 0.9f, K7 to 0.2f, LFO_RATE to 6.5f, LFO_PITCH to 18f, GLIDE to 0.06f),
        reed("zurna", Family.ORIENTAL_WIND, "Zurna (outdoor, piercing)", "זורנה", InstrumentIds.MIZMAR, 2, K2 to 1f, K3 to 0.15f, K4 to 0.45f,
            K5 to 0.75f, K6 to 1f, K7 to 0.55f, LFO_PITCH to 8f, DIST_ON to 1f, DIST_DRIVE to 0.3f, DIST_MIX to 0.4f),
        reed("duduk", Family.ORIENTAL_WIND, "Duduk / Mey (soft double reed)", "דודוק", InstrumentIds.MIZMAR, 3, K2 to 0.15f, K3 to 0.8f,
            K4 to 0.35f, K5 to 0.2f, K6 to 0.5f, K7 to 0f, AMP_A to 0.12f, GLIDE to 0.1f, LFO_RATE to 5f, LFO_PITCH to 12f, fx = reverbHall),
        reed("clarinet.turkish", Family.ORIENTAL_WIND, "Turkish G Clarinet (glissando)", "קלרינט טורקי", InstrumentIds.CLARINET, 0, K2 to 0.85f,
            K3 to 0.2f, K4 to 0.3f, K5 to 0.95f, K6 to 0.9f, K7 to 0.2f, GLIDE to 0.15f, LFO_RATE to 6.8f, LFO_PITCH to 28f, LFO_DELAY to 0.15f),
        // ---- percussion: each preset plays its own instrument's strokes (see DrumKits.orientalRows)
        drums("perc.darbuka", "Darbuka (clay, dry)", "דרבוקה", KIT_WORLD, REV_ON to 1f, REV_SIZE to 0.3f, REV_MIX to 0.1f,
            fam = Family.ORIENTAL_PERCUSSION, inst = InstrumentIds.DARBUKA, sampled = true),
        drums("perc.darbuka.egyptian", "Egyptian Darbuka (aluminium, ringing)", "דרבוקה מצרית", KIT_ORIENTAL, K3 to 0.7f, K4 to 0.75f,
            REV_ON to 1f, REV_SIZE to 0.55f, REV_MIX to 0.2f, fam = Family.ORIENTAL_PERCUSSION, inst = InstrumentIds.DARBUKA,
            sampled = true, set = SampleSetIds.DARBUKA_METAL),
        drums("perc.doholla", "Doholla (bass darbuka)", "דוחולה", KIT_ORIENTAL, K2 to 0.38f, K3 to 0.8f, REV_ON to 1f, REV_SIZE to 0.5f,
            REV_MIX to 0.15f, fam = Family.ORIENTAL_PERCUSSION, inst = InstrumentIds.DARBUKA, sampled = true),
        drums("perc.riq", "Riq", "ריק", KIT_ORIENTAL, K4 to 0.6f, REV_ON to 1f, REV_SIZE to 0.35f, REV_MIX to 0.12f,
            fam = Family.ORIENTAL_PERCUSSION, inst = InstrumentIds.RIQ, sampled = true),
        drums("perc.daf", "Daf (ring jingles)", "דף", KIT_ORIENTAL, REV_ON to 1f, REV_SIZE to 0.6f, REV_MIX to 0.2f,
            fam = Family.ORIENTAL_PERCUSSION, inst = InstrumentIds.DAF),
        drums("perc.bendir", "Bendir (snare buzz)", "בנדיר", KIT_ORIENTAL, REV_ON to 1f, REV_SIZE to 0.45f, REV_MIX to 0.15f,
            fam = Family.ORIENTAL_PERCUSSION, inst = InstrumentIds.BENDIR, sampled = true),
        drums("perc.mazhar", "Mazhar (heavy jingles)", "מזהר", KIT_ORIENTAL, REV_ON to 1f, REV_SIZE to 0.45f, REV_MIX to 0.15f,
            fam = Family.ORIENTAL_PERCUSSION, inst = InstrumentIds.MAZHAR, sampled = true),
        drums("perc.sagat", "Sagat (finger cymbals)", "צאגאת", KIT_ORIENTAL, REV_ON to 1f, REV_SIZE to 0.5f, REV_MIX to 0.2f,
            fam = Family.ORIENTAL_PERCUSSION, inst = InstrumentIds.SAGAT, sampled = true),
        drums("perc.katem", "Katem (deep frame drum)", "קתם", KIT_ORIENTAL, REV_ON to 1f, REV_SIZE to 0.55f, REV_MIX to 0.18f,
            fam = Family.ORIENTAL_PERCUSSION, inst = InstrumentIds.BENDIR),
        drums("perc.tabl", "Tabl Baladi (big drum)", "תבל בלדי", KIT_ORIENTAL, REV_ON to 1f, REV_SIZE to 0.6f, REV_MIX to 0.18f,
            fam = Family.ORIENTAL_PERCUSSION, inst = InstrumentIds.TABL),
        drums("perc.tof", "Tof (frame drum)", "תוף מרים", KIT_WORLD, K3 to 0.8f, REV_ON to 1f, REV_SIZE to 0.5f, REV_MIX to 0.15f,
            fam = Family.ORIENTAL_PERCUSSION, inst = InstrumentIds.DAF, sampled = true),

        // ================= Hasidic and klezmer band =================
        reed("klezmer.clarinet", Family.KLEZMER, "Klezmer Clarinet (krekhts via bend)", "קלרינט כליזמר", InstrumentIds.CLARINET, 0,
            K2 to 0.75f, K3 to 0.3f, K4 to 0.2f, K5 to 0.85f, K6 to 0.7f, K7 to 0.1f, GLIDE to 0.07f, LFO_RATE to 6.4f, LFO_PITCH to 24f,
            LFO_DELAY to 0.2f, fx = reverbSmall + p(EQ_ON to 1f, EQ_MID2_F to 2400f, EQ_MID2_G to 3f)),
        reed("klezmer.clarinet.eb", Family.KLEZMER, "E-flat Clarinet (piercing)", "קלרינט מי במול", InstrumentIds.CLARINET, 0, K2 to 1f,
            K3 to 0.1f, K4 to 0.1f, K5 to 1f, K6 to 1f, K7 to 0.3f, OSC1_OCT to 1f, GLIDE to 0.05f, LFO_RATE to 7f, LFO_PITCH to 20f,
            DIST_ON to 1f, DIST_DRIVE to 0.12f, DIST_MIX to 0.3f),
        bowed("klezmer.violin", Family.KLEZMER, "Klezmer Fiddle (sobbing)", "כינור כליזמר", InstrumentIds.VIOLIN, 0, K1 to 0.6f, K2 to 0.25f,
            K3 to 0.65f, K5 to 0.75f, K6 to 0.35f, K7 to 0.6f, K8 to 0.5f, MONO to 1f, GLIDE to 0.1f, LFO_RATE to 6.6f, LFO_PITCH to 28f,
            LFO_DELAY to 0.15f, fx = reverbSmall),
        freeReed("klezmer.accordion", Family.KLEZMER, "Klezmer Accordion (dry, punchy)", "אקורדיון כליזמר", K1 to 0.7f, K2 to 1f, K3 to 0.4f,
            K4 to 0f, K5 to 0.8f, K6 to 0.25f, K7 to 0.2f, K8 to 1f, K9 to 0.1f, AMP_A to 0.012f, AMP_R to 0.05f),
        freeReed("klezmer.accordion.bandoneon", Family.KLEZMER, "Bandoneon-style Bellows (cassotto)", "אקורדיון קסוטו", K1 to 0.9f, K2 to 0.8f,
            K3 to 0f, K4 to 0f, K5 to 0f, K6 to 0f, K7 to 1f, K8 to 0.2f, K9 to 0.4f, AMP_A to 0.2f, AMP_R to 0.25f, LFO_RATE to 0.7f,
            LFO_AMP to 0.2f, fx = reverbHall),
        brass("klezmer.trumpet", Family.KLEZMER, "Wedding Trumpet (growl)", "חצוצרת חתונה", InstrumentIds.TRUMPET, K1 to 0.6f, K2 to 0.85f,
            K3 to 0.9f, K5 to 0.35f, K6 to 0.6f, K7 to 0.6f, LFO_RATE to 6f, LFO_PITCH to 16f),
        brass("klezmer.trombone", Family.KLEZMER, "Klezmer Trombone (smears)", "טרומבון כליזמר", InstrumentIds.BRASS, K1 to 0.45f, K2 to 0.7f,
            K3 to 0.75f, K5 to 0.2f, K6 to 0.8f, GLIDE to 0.2f, LFO_PITCH to 10f),
        pluck("klezmer.guitar", Family.KLEZMER, "Wedding Rhythm Guitar", "גיטרת קצב לחתונה", K1 to 0.82f, K2 to 0.42f, K3 to 0.18f, K4 to 0.3f,
            K5 to 0.35f, AMP_R to 0.06f, fx = p(COMP_ON to 1f, COMP_THRESH to -22f, COMP_RATIO to 5f) + reverbSmall, inst = InstrumentIds.GUITAR),
        pluck("klezmer.bass", Family.KLEZMER, "Klezmer Slap Bass", "בס כליזמר", K1 to 0.55f, K2 to 0.62f, K3 to 0.08f, K4 to 0.25f, K5 to 0.9f,
            AMP_R to 0.05f, fx = p(COMP_ON to 1f, COMP_THRESH to -18f, SAT_ON to 1f, SAT_DRIVE to 0.25f), inst = InstrumentIds.BASS),
        hammered("klezmer.cimbalom", Family.KLEZMER, "Tsimbl / Cimbalom", "צימבל", 1, K1 to 0.5f, K2 to 0.6f, K3 to 0.55f, K4 to 0.55f,
            K5 to 0.2f, K6 to 0.4f, K7 to 1f, AMP_R to 0.25f),
        flute("klezmer.flute", Family.KLEZMER, "Hasidic Flute (chalil, pure)", "חליל חסידי", InstrumentIds.FLUTE, K1 to 0.5f, K2 to 0.55f,
            K3 to 0f, K4 to 0.55f, K5 to 0.1f, K6 to 0f, K7 to 0.55f, LFO_RATE to 6.8f, LFO_PITCH to 26f, LFO_DELAY to 0.1f, fx = reverbSmall),
        reed("klezmer.sax", Family.KLEZMER, "Hasidic Wedding Sax", "סקסופון חתונה חסידית", InstrumentIds.SAX, 1, K2 to 0.9f, K3 to 0.25f,
            K4 to 0.25f, K5 to 1f, K6 to 0.9f, K7 to 0.25f, K8 to 1f, LFO_RATE to 6.2f, LFO_PITCH to 22f,
            fx = reverbSmall + p(DLY_ON to 1f, DLY_MIX to 0.12f)),
        organ("klezmer.organ", "Simcha Keyboard Organ", "אורגן שמחה", "886400000", OSC2_LEVEL to 0.5f, NOISE_LEVEL to 0.5f, LFO_RATE to 6f,
            LFO_PITCH to 8f, fx = rotaryFast + reverbSmall, fam = Family.KLEZMER),
        drums("klezmer.drums", "Wedding Drums (poyk, splash)", "תופי חתונה", KIT_WEDDING, K3 to 0.65f, K4 to 0.7f, REV_ON to 1f,
            REV_SIZE to 0.45f, REV_MIX to 0.15f, fam = Family.KLEZMER, inst = InstrumentIds.WEDDING_DRUMS, sampled = true),
        drums("klezmer.poyk", "Poyk (bass drum with cymbal)", "פויק", KIT_WEDDING, K2 to 0.45f, K3 to 0.9f, REV_ON to 1f, REV_SIZE to 0.55f,
            REV_MIX to 0.2f, fam = Family.KLEZMER, inst = InstrumentIds.WEDDING_DRUMS),
    )

    /** Which notes each percussion preset is about (its own strokes), used by tests and the Play screen. */
    fun mainNotes(p: Preset): List<Int> = when (p.id) {
        "perc.darbuka", "perc.darbuka.egyptian" -> listOf(84, 85, 86, 87, 107, 108)
        "perc.doholla" -> listOf(111, 84, 86)
        "perc.riq" -> listOf(96, 97, 88)
        "perc.daf" -> listOf(98, 99, 100)
        "perc.bendir" -> listOf(101, 102)
        "perc.mazhar" -> listOf(103, 104)
        "perc.sagat" -> listOf(105, 106)
        "perc.tabl" -> listOf(112, 113)
        "perc.katem" -> listOf(114, 115)
        "perc.tof" -> listOf(89, 90)
        "klezmer.poyk" -> listOf(109, 110)
        // the wedding kit's own sound is the poyk and its cymbal (the kit pieces are the shared recorded kit)
        "klezmer.drums" -> listOf(36, 38, 109, 110, 42, 49)
        "drums.world", "drums.oriental" -> listOf(84, 85, 86, 88, 89, 98)
        else -> listOf(36, 38, 42, 46, 49, 51, 45)
    }

    private val byId = all.associateBy { it.id }
    /** A bundled preset, or one of the player's own instruments ("user.<uid>", hidden ones too). */
    fun byId(id: String?): Preset? = id?.let { byId[it] ?: studio.nigun.audio.sampler.UserInstruments.preset(it) }
    fun family(f: Family) = if (f == Family.MINE) studio.nigun.audio.sampler.UserInstruments.presets() else all.filter { it.family == f }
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
        kind == Kind.PIPE -> ORGAN_CHURCH
        kind == Kind.COMBO -> ORGAN_COMBO
        kind == Kind.FREEREED -> ACCORDION
        kind == Kind.BOWED -> VIOLIN
        kind == Kind.REED -> CLARINET
        kind == Kind.FLUTE -> FLUTE
        kind == Kind.BRASS -> TRUMPET
        kind == Kind.HAMMERED -> SANTUR
        kind == Kind.LUTE -> OUD
        kind == Kind.FORMANT -> VOICE
        family == Family.GUITAR -> GUITAR
        family == Family.BASS -> BASS
        family == Family.KEYS -> EPIANO
        family == Family.MALLETS -> MALLETS
        family == Family.STRINGS -> VIOLIN
        else -> SYNTH
    }
}
