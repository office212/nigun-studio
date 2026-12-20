package studio.nigun.arranger

import studio.nigun.audio.TrackParam

/**
 * How the band and the Play screen's instrument sit in the mix, beyond each part's own volume:
 *  - every style is brought to the same loudness by a per-style gain ([StyleLevels], measured and
 *    written by StyleLevelTest), so changing style does not jump in level;
 *  - every part sends a little to the reverb bus (MasterParam.BUS_A_TYPE: by default the small
 *    hall), by role: the band plays in one room instead of each instrument in its own box. The
 *    presets' own insert reverbs stay (that is the instrument's character).
 *  - round 5, "the band behind the player, not on top of it": the player's instrument sits
 *    [MELODY_FRONT_DB] above its fader, phrase parts (counter-melodies) a little lower
 *    ([roleOffsetDb]); chord, pad and phrase parts lose their low end where the style has a bass (a
 *    low shelf, -9 dB under 220-250 Hz: the bass and the kick own it) and leave a pocket at 2.2 kHz
 *    (-4.5 dB, wide) where a melody's presence is. Measured on four band passages with their scenes' balance (docs/SOUND_RANKING.md,
 *    mix): melody minus band -1.1 / -1.7 / -2.9 / -5.6 LU before, +3.2 / +2.4 / 0.0 / -2.5 LU after;
 *    the share of the melody's own spectrum where the band was louder 22 / 48 / 50 / 45 % -> 15 / 27 / 22 / 31 %.
 *    Drums and bass keep their sound (their level is the scene's).
 * Used for the live band (ArrangerControllerImpl) and for the tracks a recorded take becomes, so the
 * recording sounds like what was heard.
 */
object BandMix {
    /** Reverb send of a band part, by role. */
    fun sendA(role: PartRole): Float = when (role) {
        PartRole.DRUMS -> 0.08f
        PartRole.BASS -> 0.02f
        PartRole.CHORD -> 0.14f
        PartRole.PAD -> 0.22f
        PartRole.PHRASE -> 0.18f
    }
    /** Reverb send of the Play screen's (right-hand) instrument. */
    const val MELODY_SEND_A = 0.16f
    /** The Play screen's instrument plays this much above its fader (the band is not lowered as a whole). */
    const val MELODY_FRONT_DB = 3f

    /**
     * The front goes into the instrument's own gain (GAIN), not onto the fader: the fader (VOLUME_DB)
     * stops at +6 dB, so fader + 3 dB left the top 3 dB of the melody fader (-30..+6) doing nothing
     * (round 6; several scenes sit at +3). GAIN reaches +15 dB, room for the front over the loudest
     * preset (+12, PresetLevels); were it ever short, the rest goes onto the fader ([melodyVolumeDb]).
     */
    fun melodyGainDb(presetGainDb: Float): Float = TrackParam.GAIN.clamp(presetGainDb + MELODY_FRONT_DB)

    /** The live slot's VOLUME_DB for a melody fader at [faderDb]: the fader itself (plus what GAIN could not take). */
    fun melodyVolumeDb(faderDb: Float, presetGainDb: Float): Float =
        TrackParam.VOLUME_DB.clamp(faderDb + (presetGainDb + MELODY_FRONT_DB - melodyGainDb(presetGainDb)))

    /**
     * Level of an accompanying part relative to the style's own balance, by role: a phrase part (a
     * counter-melody) steps back. Only phrases: chord and pad parts carry a style's body, and the
     * style's loudness (StyleLevels) must not move with its make-up.
     */
    fun roleOffsetDb(role: PartRole): Float = if (role == PartRole.PHRASE) -1.5f else 0f

    /**
     * The low cut and the melody pocket of a chord, pad or phrase part, given its preset's own values:
     * a preset that already uses a band of its equaliser keeps it (that is its character). The low cut
     * only where the style has a bass part to own the low end (a taqsim's drone or a rubato's pad is
     * the low end).
     */
    fun partEq(role: PartRole, preset: Map<TrackParam, Float>, styleHasBass: Boolean = true): Map<TrackParam, Float> {
        if (role != PartRole.CHORD && role != PartRole.PAD && role != PartRole.PHRASE) return emptyMap()
        val own = (preset[TrackParam.EQ_ON] ?: 0f) > 0.5f
        val m = mutableMapOf<TrackParam, Float>()
        if (!own) m += mapOf(TrackParam.EQ_ON to 1f, TrackParam.EQ_MID1_G to 0f, TrackParam.EQ_MID2_G to 0f, TrackParam.EQ_HIGH_G to 0f)
        if (styleHasBass && (!own || kotlin.math.abs(preset[TrackParam.EQ_LOW_G] ?: 0f) < 0.01f))
            m += mapOf(TrackParam.EQ_LOW_F to (if (role == PartRole.PAD) 250f else 220f), TrackParam.EQ_LOW_G to -9f)
        if (!own || kotlin.math.abs(preset[TrackParam.EQ_MID2_G] ?: 0f) < 0.01f)
            m += mapOf(TrackParam.EQ_MID2_F to 2200f, TrackParam.EQ_MID2_G to -4.5f, TrackParam.EQ_MID2_Q to 0.6f)
        return m
    }

    /** Gain of a whole style (dB), 0 for a style that was never measured. */
    fun styleGainDb(styleId: String?): Float = styleId?.let { StyleLevels.gainDb[it] } ?: 0f

    /** Mixer values of a band part: the part's volume with the style's gain and its role's offset, pan,
     *  reverb send, and the low cut / melody pocket ([partEq]) for the preset it plays. */
    fun partMix(style: BandStyle, part: StylePart, preset: Map<TrackParam, Float> = emptyMap()): Map<TrackParam, Float> = mapOf(
        TrackParam.VOLUME_DB to TrackParam.VOLUME_DB.clamp(part.volumeDb + styleGainDb(style.id) + roleOffsetDb(part.role)),
        TrackParam.PAN to part.pan.coerceIn(-1f, 1f),
        TrackParam.SEND_A to sendA(part.role),
    ) + partEq(part.role, preset, style.parts.any { it.role == PartRole.BASS })
}
