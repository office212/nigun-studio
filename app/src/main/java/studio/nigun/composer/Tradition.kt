package studio.nigun.composer

import studio.nigun.arranger.TakhtMaqam
import studio.nigun.model.MaqamInfo
import studio.nigun.model.ScaleFamily
import studio.nigun.model.ScaleType

/**
 * What the Compose screen's "tradition" panel asks for (round 6): a form, its maqam or shtayger, the
 * tonic, tempo, length, the taqsim's modulations, the seed (shown, so a piece can be written again)
 * and whether the band plays. [piece] writes it; the ViewModel turns it into a project.
 */
data class TraditionSpec(
    val form: ComposerForm,
    /** maqam id for the Arabic forms */
    val maqamId: String = "bayati",
    /** the scale for the Hasidic forms */
    val scale: ScaleType = ScaleType.SHTAYGER_AHAVA_RABBAH,
    /** tonic pitch class; -1 = the maqam's / scale's usual tonic */
    val root: Int = -1,
    /** BPM; 0 = the form's own */
    val tempo: Int = 0,
    /** 0 short, 1 normal, 2 long */
    val length: Int = 1,
    /** taqsim: 1 or 2 modulations */
    val modulations: Int = 1,
    val seed: Long = 1,
    val band: Boolean = true,
)

object Tradition {
    /** the maqamat offered (the ones the takht knows) */
    fun maqamat(): List<MaqamInfo> = TakhtMaqam.all
    /** the scales offered for the Hasidic forms: the shtaygers and Hijaz */
    fun jewishScales(): List<ScaleType> = ScaleType.entries.filter { it.family == ScaleFamily.JEWISH } + ScaleType.HIJAZ

    fun defaultTempo(f: ComposerForm): Int = when (f) {
        ComposerForm.TAQSIM -> 60; ComposerForm.SAMAI -> 100; ComposerForm.LONGA -> 132; ComposerForm.BASHRAF -> 96
        ComposerForm.MUWASHSHAH -> 104; ComposerForm.DULAB -> 100; ComposerForm.FREYLEKHS -> 138; ComposerForm.SLOW_NIGUN -> 66
    }

    /** the melody's instrument (the player can change it in the studio) */
    fun melodyPreset(f: ComposerForm): String = when (f) {
        ComposerForm.TAQSIM -> "oud.taqsim"; ComposerForm.LONGA -> "qanun"; ComposerForm.SAMAI, ComposerForm.BASHRAF -> "violin.arabic.tarab"
        ComposerForm.MUWASHSHAH, ComposerForm.DULAB -> "wind.ney"; ComposerForm.FREYLEKHS -> "klezmer.clarinet"; ComposerForm.SLOW_NIGUN -> "klezmer.violin"
    }

    fun rootOf(s: TraditionSpec): Int = if (s.root >= 0) s.root else if (s.form.jewish) s.scale.defaultRoot else (TakhtMaqam.byId(s.maqamId)?.tonic ?: 2)

    fun piece(s: TraditionSpec): FormPiece {
        val root = rootOf(s)
        val pc = if (s.form.jewish) {
            if (s.form == ComposerForm.FREYLEKHS) Nigunim.freylekhs(s.scale, root, s.seed, s.length)
            else Nigunim.slowNigun(s.scale, root, s.seed, s.length)
        } else {
            val m = TakhtMaqam.byId(s.maqamId) ?: TakhtMaqam.byId("bayati")!!
            Forms.build(s.form.arabic!!, m, root, s.seed, s.length, s.modulations).copy(seed = s.seed)
        }
        return if (s.tempo > 0 && s.form != ComposerForm.TAQSIM) pc.copy(tempo = s.tempo) else pc
    }
}
