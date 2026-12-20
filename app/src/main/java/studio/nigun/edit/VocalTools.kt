package studio.nigun.edit

import java.io.File
import studio.nigun.audio.NativeEngine
import studio.nigun.model.Descent
import studio.nigun.model.Project

/**
 * The studio's vocal tools (engine/Vocal.cpp) with the project's scale: pitch correction that snaps a
 * sung take to the maqam's own degrees (its cents, so E half-flat stays E half-flat; the descending
 * form on falling lines when the project allows both forms) and harmony voices made from the take.
 */
object VocalTools {
    /** How a harmony voice is built. Western: the scale's own third. Maqam: a fourth below, or an ison drone. */
    enum class Harmony(val mode: Int) { THIRD_UP(0), THIRD_DOWN(1), FOURTH_DOWN(2), ISON(3) }

    /** The two harmony voices the studio offers for a project's scale (see docs/STUDIO.md for the musical choice). */
    fun harmoniesFor(p: Project): List<Harmony> =
        if (p.scale.isMaqam) listOf(Harmony.FOURTH_DOWN, Harmony.ISON) else listOf(Harmony.THIRD_UP, Harmony.THIRD_DOWN)

    /** Ascending and descending masks as the project's descent choice allows them. */
    fun masks(p: Project): Pair<Int, Int> = when (p.descent) {
        Descent.ASCENDING -> p.scale.mask(Descent.ASCENDING).let { it to it }
        Descent.DESCENDING -> p.scale.mask(Descent.DESCENDING).let { it to it }
        Descent.AUTO -> p.scale.mask(Descent.ASCENDING) to p.scale.mask(Descent.DESCENDING)
    }

    /** Correction presets: retune speed (ms) and how much vibrato is kept. */
    enum class Style(val speedMs: Float, val vibrato: Float) { NATURAL(80f, 1f), TIGHT(25f, 0.5f), HARD(0f, 0f) }

    data class Report(val notes: Int, val errorBeforeCents: Float, val errorAfterCents: Float)

    fun correct(p: Project, src: File, out: File, amount: Float, speedMs: Float, vibrato: Float): Report? {
        val (a, d) = masks(p)
        val r = NativeEngine.nativeCorrectVocal(src.absolutePath, out.absolutePath, p.keyRoot, a, d, p.tuning(), amount, speedMs, vibrato) ?: return null
        return Report(r[0].toInt(), r[2], r[3])
    }

    fun harmonize(p: Project, src: File, out: File, h: Harmony): Boolean {
        val (a, d) = masks(p)
        return NativeEngine.nativeHarmonizeVocal(src.absolutePath, out.absolutePath, p.keyRoot, a, d, p.tuning(), h.mode) != null
    }

    fun harmonyTarget(p: Project, melody: Float, h: Harmony, prev: Float = 0f): Float {
        val (a, d) = masks(p)
        return NativeEngine.nativeHarmonyTarget(p.keyRoot, a, d, p.tuning(), melody, h.mode, prev)
    }
}
