package studio.nigun.arranger

import studio.nigun.audio.TrackParam

/**
 * How the band and the Play screen's instrument sit in the mix, beyond each part's own volume:
 *  - every style is brought to the same loudness by a per-style gain ([StyleLevels], measured and
 *    written by StyleLevelTest), so changing style does not jump in level;
 *  - every part sends a little to the reverb bus (MasterParam.BUS_A_TYPE: by default the small
 *    hall), by role: the band plays in one room instead of each instrument in its own box. The
 *    presets' own insert reverbs stay (that is the instrument's character).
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

    /** Gain of a whole style (dB), 0 for a style that was never measured. */
    fun styleGainDb(styleId: String?): Float = styleId?.let { StyleLevels.gainDb[it] } ?: 0f

    /** Mixer values of a band part: the part's volume with the style's gain, pan, reverb send. */
    fun partMix(style: BandStyle, part: StylePart): Map<TrackParam, Float> = mapOf(
        TrackParam.VOLUME_DB to TrackParam.VOLUME_DB.clamp(part.volumeDb + styleGainDb(style.id)),
        TrackParam.PAN to part.pan.coerceIn(-1f, 1f),
        TrackParam.SEND_A to sendA(part.role),
    )
}
