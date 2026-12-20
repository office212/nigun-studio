package studio.nigun.maqam

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.ln
import kotlin.math.pow
import kotlin.math.sqrt

/**
 * Measures the frequency of the strongest partial near an expected one in rendered audio: a Hann window,
 * a Goertzel sweep of +-[spanCents] in 0.5-cent steps, then a parabola through the peak. On a steady tone
 * of half a second or more it is accurate to a few tenths of a cent.
 */
object PitchMeter {
    private fun mag(x: FloatArray, w: DoubleArray, f: Double): Double {
        val k = 2 * PI * f / 48000; val c = 2 * cos(k)
        var s1 = 0.0; var s2 = 0.0
        for (i in x.indices) { val s0 = x[i] * w[i] + c * s1 - s2; s2 = s1; s1 = s0 }
        return sqrt(maxOf(0.0, s1 * s1 + s2 * s2 - c * s1 * s2))
    }

    fun hz(x: FloatArray, around: Double, spanCents: Double = 70.0): Double {
        val n = x.size
        val w = DoubleArray(n) { 0.5 - 0.5 * cos(2 * PI * it / (n - 1)) }
        val steps = (2 * spanCents / 0.5).toInt()
        val m = DoubleArray(steps + 1) { mag(x, w, around * 2.0.pow((-spanCents + it * 0.5) / 1200)) }
        val i = (1 until steps).maxBy { m[it] }
        val a = m[i - 1]; val b = m[i]; val c = m[i + 1]
        val d = 0.5 * (a - c) / (a - 2 * b + c).let { if (it == 0.0) 1e-12 else it }
        return around * 2.0.pow((-spanCents + (i + d) * 0.5) / 1200)
    }

    fun cents(hz: Double, ref: Double) = 1200 * ln(hz / ref) / ln(2.0)
    /** Frequency of a fractional MIDI note (A4 = 440 Hz). */
    fun midiHz(note: Double) = 440.0 * 2.0.pow((note - 69) / 12)
}
