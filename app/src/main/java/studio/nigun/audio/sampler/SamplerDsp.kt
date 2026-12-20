package studio.nigun.audio.sampler

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * The signal processing of "Build an instrument" (docs/MY_INSTRUMENTS.md): onsets, pitch, loudness,
 * loop points. Plain Kotlin on float arrays (mono, any sample rate), so the same code runs on the phone
 * and in the JVM tests.
 */
object SamplerDsp {
    // ------------------------------------------------------------------ basics

    fun rms(x: FloatArray, from: Int, to: Int): Double {
        val a = from.coerceIn(0, x.size); val b = to.coerceIn(a, x.size)
        var s = 0.0
        for (i in a until b) s += x[i].toDouble() * x[i]
        return sqrt(s / max(1, b - a))
    }

    fun db(v: Double) = 20 * log10(max(v, 1e-12))

    fun peak(x: FloatArray, from: Int = 0, to: Int = x.size): Float {
        var p = 0f
        for (i in from.coerceAtLeast(0) until to.coerceAtMost(x.size)) p = max(p, abs(x[i]))
        return p
    }

    /** RMS envelope in dB, one value per [hop] samples over windows of 2 x hop. */
    fun envelopeDb(x: FloatArray, hop: Int): DoubleArray =
        DoubleArray(max(1, x.size / hop)) { db(rms(x, it * hop - hop / 2, it * hop + hop + hop / 2)) }

    // ------------------------------------------------------------------ FFT (radix 2, in place)

    fun fft(re: DoubleArray, im: DoubleArray) {
        val n = re.size
        var j = 0
        for (i in 1 until n) {
            var bit = n shr 1
            while (j and bit != 0) { j = j xor bit; bit = bit shr 1 }
            j = j xor bit
            if (i < j) { var t = re[i]; re[i] = re[j]; re[j] = t; t = im[i]; im[i] = im[j]; im[j] = t }
        }
        var len = 2
        while (len <= n) {
            val ang = -2 * PI / len
            val wr = cos(ang); val wi = sin(ang)
            var i = 0
            while (i < n) {
                var cr = 1.0; var ci = 0.0
                for (k in 0 until len / 2) {
                    val ar = re[i + k + len / 2] * cr - im[i + k + len / 2] * ci
                    val ai = re[i + k + len / 2] * ci + im[i + k + len / 2] * cr
                    re[i + k + len / 2] = re[i + k] - ar; im[i + k + len / 2] = im[i + k] - ai
                    re[i + k] += ar; im[i + k] += ai
                    val nr = cr * wr - ci * wi; ci = cr * wi + ci * wr; cr = nr
                }
                i += len
            }
            len = len shl 1
        }
    }

    // ------------------------------------------------------------------ onsets

    /**
     * Note starts in a take. The onset function is the rise of the log spectrum in 40 bands from one frame
     * to the next (half-wave rectified, summed; magnitudes compressed relative to the loudest band of the
     * take so the noise floor does not flicker into onsets); a peak of it is a note when it stands over the
     * local median, the level rises at least [riseDb] over the 60 ms before (a new strike, not the beating
     * of a ringing string), and the note stands well above the take's noise floor. Of two onsets closer than
     * [minGapS] the first is kept (a flam, a double course) unless it is under half as strong as the second
     * (a touch of the string before the real stroke). A take that starts on the note has an onset at 0.
     * Returns sample positions of the start of each attack (where it rises out of the sound before it).
     */
    fun onsets(x: FloatArray, sr: Int, minGapS: Double = 0.2, riseDb: Double = 5.0): IntArray {
        if (x.size < sr / 10) return IntArray(0)
        val n = if (sr > 32000) 2048 else 1024
        val hop = n / 8
        val frames = (x.size - n) / hop + 1
        if (frames < 3) return intArrayOf(0)
        val win = DoubleArray(n) { 0.5 - 0.5 * cos(2 * PI * it / n) }
        val bands = 40
        val edges = IntArray(bands + 1) { b -> (40.0 * (min(12000.0, sr / 2.1) / 40.0).pow(b / bands.toDouble()) * n / sr).toInt().coerceIn(1, n / 2) }
        val mag = Array(frames) { DoubleArray(bands) }
        val energy = DoubleArray(frames)
        val re = DoubleArray(n); val im = DoubleArray(n)
        var top = 0.0
        for (f in 0 until frames) {
            val o = f * hop
            var e = 0.0
            for (i in 0 until n) { val v = x[o + i] * win[i]; re[i] = v; im[i] = 0.0; e += v * v }
            energy[f] = db(sqrt(e / n) * 2)
            fft(re, im)
            for (b in 0 until bands) {
                var m = 0.0
                for (k in edges[b] until max(edges[b] + 1, edges[b + 1])) m += re[k] * re[k] + im[k] * im[k]
                mag[f][b] = sqrt(m); top = max(top, mag[f][b])
            }
        }
        val ref = max(1e-12, top * 1e-3)
        val flux = DoubleArray(frames)
        for (f in 1 until frames) {
            var s = 0.0
            for (b in 0 until bands) s += max(0.0, ln(1 + mag[f][b] / ref) - ln(1 + mag[f - 1][b] / ref))
            flux[f] = s
        }
        val loudest = energy.max()
        val floor = min(energy.sorted()[(frames * 0.1).toInt().coerceIn(0, frames - 1)], loudest - 40)
        val gate = max(floor + 12, loudest - 50)
        val half = max(2, (0.25 * sr / hop).toInt())
        val minGap = max(1, (minGapS * sr / hop).toInt())
        val pre = max(1, (0.06 * sr / hop).toInt()); val post = max(1, (0.05 * sr / hop).toInt())
        val maxFlux = flux.max().coerceAtLeast(1e-9)
        val out = ArrayList<Int>()
        for (f in 1 until frames - 1) {
            if (flux[f] < flux[f - 1] || flux[f] < flux[f + 1]) continue
            val a = max(0, f - half); val b = min(frames, f + half)
            val local = flux.copyOfRange(a, b).sorted()
            val med = local[local.size / 2]
            if (flux[f] < med * 1.6 + 0.08 * maxFlux) continue
            var after = -300.0; for (k in f until min(frames, f + post + 1)) after = max(after, energy[k])
            var before = 300.0; for (k in max(0, f - pre) until f) before = min(before, energy[k])
            if (after < gate || after - before < riseDb) continue
            val last = out.lastOrNull()
            if (last != null && f - last < minGap) {
                if (flux[last] < 0.5 * flux[f]) out[out.size - 1] = f
                continue
            }
            out += f
        }
        val pos = out.map { f -> attackStart(x, sr, f * hop + n / 2) }.toMutableList()
        // a take that starts on the note (an imported file cut at the attack): an onset at its start
        if ((pos.firstOrNull() ?: Int.MAX_VALUE) > sr / 10) {
            var head = -300.0; for (k in 0 until min(frames, post + 1)) head = max(head, energy[k])
            if (head >= gate) pos.add(0, 0)
        }
        return pos.distinct().sorted().toIntArray()
    }

    /** Start of the attack around [near]: walks back from the attack peak to where |x| drops below 10 % of it. */
    fun attackStart(x: FloatArray, sr: Int, near: Int): Int {
        val a = (near - sr * 30 / 1000).coerceAtLeast(0)
        val b = (near + sr * 40 / 1000).coerceAtMost(x.size)
        if (b <= a) return a
        var pi = a; var pv = 0f
        for (i in a until b) if (abs(x[i]) > pv) { pv = abs(x[i]); pi = i }
        val thr = pv * 0.1f
        // smoothed magnitude over 0.5 ms so one zero crossing does not stop the walk
        val w = max(1, sr / 2000)
        var i = pi
        val lowest = (pi - sr * 60 / 1000).coerceAtLeast(0)
        while (i > lowest) {
            val m = peak(x, i - w, i)
            if (m < thr) break
            i -= w
        }
        return i.coerceAtLeast(0)
    }

    // ------------------------------------------------------------------ pitch

    /** One YIN estimate (de Cheveigné & Kawahara 2002) over x[from, from+n): (Hz, aperiodicity 0..1), Hz 0 = none. */
    fun yin(x: FloatArray, sr: Int, from: Int, n: Int, fmin: Double = 40.0, fmax: Double = 2000.0, threshold: Double = 0.12): Pair<Double, Double> {
        val tauMax = min(n / 2, (sr / fmin).toInt())
        val tauMin = max(2, (sr / fmax).toInt())
        if (from < 0 || from + n > x.size || tauMax <= tauMin + 2) return 0.0 to 1.0
        val w = n - tauMax
        val d = DoubleArray(tauMax + 1)
        for (tau in 1..tauMax) {
            var s = 0.0
            for (i in 0 until w) { val v = (x[from + i] - x[from + i + tau]).toDouble(); s += v * v }
            d[tau] = s
        }
        val cmnd = DoubleArray(tauMax + 1)
        cmnd[0] = 1.0
        var run = 0.0
        for (tau in 1..tauMax) { run += d[tau]; cmnd[tau] = if (run > 0) d[tau] * tau / run else 1.0 }
        var tau = -1
        var t = tauMin
        while (t < tauMax) {
            if (cmnd[t] < threshold) {
                while (t + 1 < tauMax && cmnd[t + 1] < cmnd[t]) t++
                tau = t; break
            }
            t++
        }
        if (tau < 0) {
            // no dip under the threshold: the global minimum, reported with its aperiodicity
            tau = (tauMin until tauMax).minBy { cmnd[it] }
        }
        val ap = cmnd[tau]
        val y0 = cmnd[(tau - 1).coerceAtLeast(1)]; val y1 = cmnd[tau]; val y2 = cmnd[(tau + 1).coerceAtMost(tauMax)]
        val den = y0 - 2 * y1 + y2
        val dt = if (abs(den) > 1e-12) 0.5 * (y0 - y2) / den else 0.0
        val period = tau + dt.coerceIn(-1.0, 1.0)
        return (sr / period) to ap
    }

    /** Magnitude of one frequency over x[from, from+n) with a Hann window (Goertzel). */
    fun toneMag(x: FloatArray, sr: Int, from: Int, n: Int, hz: Double): Double {
        val k = 2 * PI * hz / sr; val c = 2 * cos(k)
        var s1 = 0.0; var s2 = 0.0
        for (i in 0 until n) {
            val w = 0.5 - 0.5 * cos(2 * PI * i / (n - 1))
            val s0 = x[from + i] * w + c * s1 - s2; s2 = s1; s1 = s0
        }
        return sqrt(max(0.0, s1 * s1 + s2 * s2 - c * s1 * s2))
    }

    /**
     * The exact frequency of the partial nearest [hz]: a Goertzel sweep of +-[spanCents] in 0.5-cent steps
     * with a Hann window, then a parabola through the peak. On a held or ringing note of 0.3 s or more it
     * is accurate to a few tenths of a cent.
     */
    fun refineHz(x: FloatArray, sr: Int, from: Int, n: Int, hz: Double, spanCents: Double = 30.0): Double {
        if (n < 64 || from < 0 || from + n > x.size) return hz
        val steps = (2 * spanCents / 0.5).toInt()
        val m = DoubleArray(steps + 1) { toneMag(x, sr, from, n, hz * 2.0.pow((-spanCents + it * 0.5) / 1200)) }
        val i = (1 until steps).maxBy { m[it] }
        val a = m[i - 1]; val b = m[i]; val c = m[i + 1]
        val den = a - 2 * b + c
        val d = if (den != 0.0) 0.5 * (a - c) / den else 0.0
        return hz * 2.0.pow((-spanCents + (i + d.coerceIn(-1.0, 1.0)) * 0.5) / 1200)
    }

    /** What [pitchOf] found in a slice. */
    data class Pitch(val hz: Double, val midi: Double, val voiced: Double, val stable: Boolean)

    /**
     * The pitch of one note: YIN over 40 ms frames from just after the attack (the median of the voiced
     * frames, octave jumps voted out), then the fundamental's exact frequency over the steady part.
     * [voiced] = the share of frames YIN found periodic; a sound with too few (a drum, a noise) is
     * unpitched: it keeps the key it was recorded for.
     */
    fun pitchOf(x: FloatArray, sr: Int, from: Int, to: Int, fmin: Double = 40.0, fmax: Double = 2000.0): Pitch? {
        val n = (0.046 * sr).toInt().coerceAtLeast((2.2 * sr / fmin).toInt()).coerceAtMost(sr / 4)
        val start = from + (0.03 * sr).toInt()
        val end = min(to, from + (1.2 * sr).toInt())
        if (end - start < n) return null
        val est = ArrayList<Double>()
        var frames = 0
        var p = start
        val hop = n / 2
        val loudest = rms(x, from, end)
        while (p + n <= end) {
            frames++
            if (rms(x, p, p + n) > loudest * 0.05) {
                val (hz, ap) = yin(x, sr, p, n, fmin, fmax)
                if (hz > 0 && ap < 0.2) est += hz
            }
            p += hop
        }
        if (frames == 0) return null
        val voiced = est.size.toDouble() / frames
        if (est.size < 2 || voiced < 0.3) return null
        // median in the log domain; then keep the estimates within 60 cents of it (octave slips voted out)
        val logs = est.map { ln(it) }.sorted()
        val med = logs[logs.size / 2]
        val near = logs.filter { abs(it - med) < 0.035 }
        val hz0 = exp(near.average())
        // the exact frequency of the fundamental over the first 0.5 s of the steady part (after 60 ms of attack),
        // where a player hears the note's pitch
        val a = from + (0.06 * sr).toInt()
        val len = min(to - a, (0.5 * sr).toInt())
        var hz = hz0
        var stable = false
        if (len >= (0.12 * sr).toInt() && len >= (8 * sr / hz0).toInt()) {
            val f1 = refineHz(x, sr, a, len, hz0)
            // a weak fundamental (a phone mic on a low string): the second partial, halved
            val m1 = toneMag(x, sr, a, len, f1)
            val f2 = refineHz(x, sr, a, len, 2 * hz0)
            val m2 = toneMag(x, sr, a, len, f2)
            hz = if (m1 >= 0.1 * m2) f1 else f2 / 2
            stable = abs(1200 * ln(hz / hz0) / ln(2.0)) < 30
            if (!stable) hz = hz0
        }
        val midi = 69 + 12 * ln(hz / 440.0) / ln(2.0)
        return Pitch(hz, midi, voiced, stable)
    }

    // ------------------------------------------------------------------ envelope shape, loops

    /** Level in dB over 20 ms windows of a slice, and the time (s) it takes to fall 30 dB from its peak (null = it does not). */
    fun decayTime(x: FloatArray, sr: Int, from: Int, to: Int): Double? {
        val hop = sr / 50
        var peakDb = -200.0; var peakAt = from
        var p = from
        while (p + hop <= to) { val d = db(rms(x, p, p + hop)); if (d > peakDb) { peakDb = d; peakAt = p }; p += hop }
        p = peakAt
        while (p + hop <= to) { if (db(rms(x, p, p + hop)) < peakDb - 30) return (p - peakAt).toDouble() / sr; p += hop }
        return null
    }

    /**
     * True when the sound holds its level (a bowed, blown or sung note, an organ): from 25 % to 75 % of the
     * slice after its peak the level falls less than 9 dB and the slice is longer than 0.5 s. A plucked or
     * struck note decays (a guitar or qanun falls 15-30 dB over the same stretch).
     */
    fun isSustained(x: FloatArray, sr: Int, from: Int, to: Int): Boolean {
        if (to - from < sr / 2) return false
        val hop = sr / 50
        var peakDb = -200.0; var peakAt = from
        var p = from
        while (p + hop <= to) { val d = db(rms(x, p, p + hop)); if (d > peakDb) { peakDb = d; peakAt = p }; p += hop }
        val span = to - peakAt
        if (span < sr / 3) return false
        val a = db(rms(x, peakAt + span / 4 - hop, peakAt + span / 4 + hop))
        val b = db(rms(x, peakAt + span * 3 / 4 - hop, peakAt + span * 3 / 4 + hop))
        return a - b < 9 && peakDb - a < 12
    }

    /**
     * A sustain loop inside x[from, to): the end is put shortly before [to]; the start is the position in the
     * steady middle whose waveform best matches the one before the end (normalised cross-correlation over two
     * periods, searched over every sample of the candidate range, with a preference for longer loops), so the
     * seam lands in phase. Returns (loopStart, loopEnd, correlation) or null when no candidate correlates.
     */
    fun findLoop(x: FloatArray, sr: Int, from: Int, to: Int, hz: Double): Triple<Int, Int, Double>? {
        val period = if (hz > 0) sr / hz else sr / 200.0
        val w = (2.5 * period).toInt().coerceIn(sr / 1000, sr / 20)
        val le = to - (0.02 * sr).toInt()
        val minLen = max((0.25 * sr).toInt(), (20 * period).toInt())
        val lo = from + (to - from) / 4
        val hi = le - minLen
        if (hi <= lo + w) return null
        fun ncc(a: Int, b: Int): Double {
            var s = 0.0; var ea = 0.0; var eb = 0.0
            for (i in 0 until w) { val u = x[a - w + i].toDouble(); val v = x[b - w + i].toDouble(); s += u * v; ea += u * u; eb += v * v }
            return s / sqrt(max(1e-18, ea * eb))
        }
        var best = -2.0; var bestAt = -1
        // coarse: every quarter period; then fine around the best
        val step = max(1, (period / 4).toInt())
        var c = lo + w
        while (c <= hi) {
            val score = ncc(c, le) + 0.02 * (le - c).toDouble() / (to - from)   // a longer loop sounds less repetitive
            if (score > best) { best = score; bestAt = c }
            c += step
        }
        if (bestAt < 0) return null
        for (f in (bestAt - step).coerceAtLeast(lo + w)..(bestAt + step).coerceAtMost(hi)) {
            val score = ncc(f, le) + 0.02 * (le - f).toDouble() / (to - from)
            if (score > best) { best = score; bestAt = f }
        }
        val corr = ncc(bestAt, le)
        if (corr < 0.5) return null
        return Triple(bestAt, le, corr)
    }

    /**
     * Crossfades the end of the loop [ls, le) into the audio before its start, so that reading on from le - 1
     * to ls continues the waveform: x[le - F + k] = (1 - a) x[le - F + k] + a x[ls - F + k], a rising from 0
     * to 1 (linear for well-correlated audio, equal power otherwise).
     */
    fun crossfadeLoop(x: FloatArray, ls: Int, le: Int, fadeFrames: Int, corr: Double) {
        val f = min(fadeFrames, min(ls, (le - ls) / 2))
        if (f < 2) return
        for (k in 0 until f) {
            val t = (k + 1).toDouble() / f
            val (ga, gb) = if (corr > 0.8) (1 - t) to t else cos(t * PI / 2) to sin(t * PI / 2)
            val i = le - f + k
            x[i] = (ga * x[i] + gb * x[ls - f + k]).toFloat()
        }
    }

    /**
     * Evens out the slow pitch drift of a held note (a wind player sinking a few cents over a long tone), so
     * that the whole recording, its attack and its loop, sits on one pitch and the instrument is in tune
     * wherever a note is in it: the pitch is measured every 50 ms (the fundamental over 100 ms), smoothed over
     * 250 ms (vibrato stays, only the drift goes), and the recording is re-read at the speed that brings each
     * moment to the median pitch (4-point interpolation). Returns the corrected copy and the reference
     * frequency, or null when the drift is already under 2 cents.
     */
    fun flattenDrift(x: FloatArray, sr: Int, from: Int, to: Int, hz: Double): Pair<FloatArray, Double>? {
        val hop = sr / 20; val win = sr / 10
        if (to - from < 4 * win || hz <= 0) return null
        val t = ArrayList<Int>(); val c = ArrayList<Double>()
        var p = from
        while (p + win <= to) {
            val f = refineHz(x, sr, p, win, hz, 40.0)
            t += p + win / 2; c += 1200 * ln(f / hz) / ln(2.0)
            p += hop
        }
        if (c.size < 5) return null
        val sm = c.indices.map { i -> c.subList(max(0, i - 2), min(c.size, i + 3)).sorted().let { it[it.size / 2] } }
        val ref = sm.sorted()[sm.size / 2]
        if (sm.maxOf { abs(it - ref) } < 2.0) return null
        fun centsAt(i: Double): Double {
            if (i <= t.first()) return sm.first()
            if (i >= t.last()) return sm.last()
            var k = 0
            while (t[k + 1] < i) k++
            val u = (i - t[k]) / (t[k + 1] - t[k])
            return sm[k] + (sm[k + 1] - sm[k]) * u
        }
        val out = FloatArray(x.size)
        var pos = 0.0
        var n = 0
        while (n < out.size && pos < x.size - 2) {
            val i = pos.toInt(); val fr = (pos - i).toFloat()
            val y0 = x[max(0, i - 1)]; val y1 = x[i]; val y2 = x[i + 1]; val y3 = x[min(x.size - 1, i + 2)]
            val c1 = 0.5f * (y2 - y0); val c2 = y0 - 2.5f * y1 + 2f * y2 - 0.5f * y3; val c3 = 0.5f * (y3 - y0) + 1.5f * (y1 - y2)
            out[n++] = ((c3 * fr + c2) * fr + c1) * fr + y1
            // read faster where the recording is flat, slower where it is sharp
            pos += 2.0.pow((ref - centsAt(pos)) / 1200)
        }
        return out.copyOf(n) to hz * 2.0.pow(ref / 1200)
    }

    /** Raised-cosine fade over x[from, from+n) in (rising = true) or out. */
    fun fade(x: FloatArray, from: Int, n: Int, rising: Boolean) {
        for (k in 0 until n) {
            val i = from + k
            if (i < 0 || i >= x.size) continue
            val t = (k + 0.5) / n
            val g = 0.5 - 0.5 * cos(PI * (if (rising) t else 1 - t))
            x[i] = (x[i] * g).toFloat()
        }
    }

    /** Largest 4th difference of x over [from, to), relative to [ref] (a click: a jump that 4th differences magnify). */
    fun clickiness(x: FloatArray, from: Int, to: Int, ref: Float): Double {
        var m = 0.0
        for (i in max(from, 4) until min(to, x.size)) {
            val d = x[i] - 4.0 * x[i - 1] + 6.0 * x[i - 2] - 4.0 * x[i - 3] + x[i - 4]
            m = max(m, abs(d))
        }
        return m / max(1e-9, ref.toDouble())
    }

    /** Frequency of a fractional MIDI note (A4 = 440 Hz). */
    fun note(midi: Double) = 440.0 * 2.0.pow((midi - 69) / 12)
}
