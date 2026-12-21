package studio.nigun.audio.hum

import kotlin.math.abs
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min

/**
 * Hum a song, step 1 and 2: the voice's pitch over time (engine/PitchTracker.cpp, pYIN-style, in
 * cents, never rounded to semitones) and the notes in it.
 */
class PitchTrack(val hop: Float, val f0: FloatArray, val voicing: FloatArray, val db: FloatArray, val clarity: FloatArray) {
    val size get() = f0.size
    /** float MIDI pitch (69 = A440), NaN when unvoiced */
    fun midi(i: Int): Float = if (f0[i] > 0f) (69.0 + 12.0 * ln(f0[i] / 440.0) / ln(2.0)).toFloat() else Float.NaN
    fun time(i: Int): Double = i * hop.toDouble()
    val seconds: Double get() = size * hop.toDouble()

    companion object {
        /** From the native layout: [hop, n, then f0, voicing, dB, clarity per frame]. */
        fun fromNative(a: FloatArray?): PitchTrack? {
            if (a == null || a.size < 2) return null
            val n = a[1].toInt()
            if (a.size < 2 + n * 4) return null
            return PitchTrack(a[0], FloatArray(n) { a[2 + it * 4] }, FloatArray(n) { a[3 + it * 4] }, FloatArray(n) { a[4 + it * 4] }, FloatArray(n) { a[5 + it * 4] })
        }
    }
}

/**
 * One sung note: [start, end) in seconds, [midi] the pitch it was sung at (float MIDI: 63.55 is an E
 * a little more than a quarter tone low), [level] in dBFS, [confidence] 0..1 (voicing and steadiness),
 * [slideIn] true when the voice slid into it from the previous note (the slide belongs to this note).
 */
data class HumNote(val start: Double, val end: Double, val midi: Float, val level: Float, val confidence: Float, val slideIn: Boolean = false) {
    val duration get() = end - start
}

object NoteSegmenter {
    /** notes shorter than this are blips (a breath, a click, the edge of a slide), not notes */
    const val MIN_NOTE_S = 0.07
    /** pitch movement inside +-[STABLE] semitones over +-40 ms counts as one held pitch (vibrato is up to ~45 c here) */
    const val STABLE = 0.6f
    /** two held parts closer than this are one note (a wobble, not a step) */
    const val SAME_NOTE = 0.45f
    /** a level dip this deep between two loud parts re-articulates a repeated note ("mm-mm") */
    const val DIP_DB = 6f

    fun segment(t: PitchTrack): List<HumNote> {
        val n = t.size
        if (n == 0) return emptyList()
        val maxDb = (0 until n).filter { t.f0[it] > 0f }.maxOfOrNull { t.db[it] } ?: return emptyList()
        val gate = max(maxDb - 38f, -62f)
        val voiced = BooleanArray(n) { t.f0[it] > 0f && t.db[it] > gate && t.voicing[it] > 0.3f }
        // bridge dropouts of up to 30 ms when the pitch on both sides agrees (a YIN miss, not a gap)
        run {
            var i = 0
            while (i < n) {
                if (!voiced[i] && i > 0 && voiced[i - 1]) {
                    var j = i
                    while (j < n && !voiced[j] && j - i < 4) j++
                    if (j < n && voiced[j] && j - i <= 3 && abs(t.midi(j) - t.midi(i - 1)) < 1f && (i until j).all { t.db[it] > gate - 6f }) {
                        for (k in i until j) voiced[k] = true
                    }
                    i = j
                } else i++
            }
        }
        val m = FloatArray(n) { if (voiced[it]) { val v = t.midi(it); if (v.isNaN()) t.midi(maxOf(0, it - 1)) else v } else Float.NaN }
        // fill bridged frames by interpolation
        for (i in 0 until n) if (voiced[i] && m[i].isNaN()) {
            val a = (i downTo 0).firstOrNull { !m[it].isNaN() }; val b = (i until n).firstOrNull { !m[it].isNaN() }
            m[i] = when { a != null && b != null -> (m[a] + m[b]) / 2; a != null -> m[a]; b != null -> m[b]; else -> 60f }
        }
        val out = ArrayList<HumNote>()
        var i = 0
        while (i < n) {
            if (!voiced[i]) { i++; continue }
            var j = i
            while (j < n && voiced[j]) j++
            if ((j - i) * t.hop >= MIN_NOTE_S) out += segmentRun(t, m, i, j)
            i = j
        }
        return dropStrays(mergeBlips(out))
    }

    /** a short note more than an octave and a bit from the middle of the take is a tracking error (a cough, a creak) */
    private fun dropStrays(notes: List<HumNote>): List<HumNote> {
        if (notes.size < 4) return notes
        val mid = median(notes.map { it.midi })
        return notes.filter { abs(it.midi - mid) <= 15f || it.duration >= 0.35 }
    }

    private fun median(v: List<Float>): Float { if (v.isEmpty()) return Float.NaN; val s = v.sorted(); return if (s.size % 2 == 1) s[s.size / 2] else (s[s.size / 2 - 1] + s[s.size / 2]) / 2 }

    /** One voiced run [a, b): held parts become notes; the movement between them goes to the note it leads into. */
    private fun segmentRun(t: PitchTrack, m: FloatArray, a: Int, b: Int): List<HumNote> {
        val len = b - a
        val sm = FloatArray(len) { k -> median((maxOf(0, k - 2)..minOf(len - 1, k + 2)).map { m[a + it] }) }
        val stable = BooleanArray(len) { k ->
            val lo = maxOf(0, k - 3); val hi = minOf(len - 1, k + 3)
            (lo..hi).all { abs(sm[it] - sm[k]) < STABLE }
        }
        // held cores, at least 50 ms
        data class Core(var s: Int, var e: Int, var pitch: Float)
        val cores = ArrayList<Core>()
        var k = 0
        while (k < len) {
            if (!stable[k]) { k++; continue }
            var e = k
            while (e < len && stable[e]) e++
            if ((e - k) * t.hop >= 0.039) cores += Core(k, e, median((k until e).map { m[a + it] }))
            k = e
        }
        // a short note at the end of a run, reached by a slide and left by a breath, may never hold still for
        // 40 ms: the tail after the last held part is a note of its own when it is long and a step away
        cores.lastOrNull()?.let { lc ->
            val tail = len - lc.e
            if (tail * t.hop >= 0.07) {
                val p = median((lc.e + tail / 3 until len).map { m[a + it] })
                if (abs(p - lc.pitch) > 0.8f) cores += Core(lc.e + tail / 3, len, p)
            }
        }
        if (cores.isEmpty()) {
            // a run that never holds still (a long slide): one note at its middle pitch
            return listOf(HumNote(t.time(a), t.time(b), median((a until b).map { m[it] }), (a until b).maxOf { t.db[it] }, 0.3f))
        }
        // a slow glide can drift inside one "stable" core: split where it has moved a whole step
        val split = ArrayList<Core>()
        for (c in cores) {
            var s = c.s
            var ref = median((s until minOf(c.e, s + 5)).map { sm[it] })
            for (q in c.s until c.e) {
                if (abs(sm[q] - ref) > 0.8f && q - s >= 5) {
                    split += Core(s, q, median((s until q).map { m[a + it] })); s = q
                    ref = median((s until minOf(c.e, s + 5)).map { sm[it] })
                }
            }
            split += Core(s, c.e, median((s until c.e).map { m[a + it] }))
        }
        // repeated notes: a level dip inside one held pitch
        val dipped = ArrayList<Core>()
        for (c in split) {
            var s = c.s
            for (q in c.s + 6 until c.e - 6) {
                val d = t.db[a + q]
                val before = (maxOf(c.s, q - 15) until q).maxOf { t.db[a + it] }
                val after = (q + 1..minOf(c.e - 1, q + 15)).maxOf { t.db[a + it] }
                val isMin = d <= t.db[a + q - 1] && d <= t.db[a + q + 1]
                if (isMin && d < before - DIP_DB && d < after - DIP_DB && q - s >= 6) {
                    dipped += Core(s, q, median((s until q).map { m[a + it] })); s = q
                }
            }
            dipped += Core(s, c.e, median((s until c.e).map { m[a + it] }))
        }
        // neighbouring cores at the same pitch with nothing between them but a wobble are one note
        val merged = ArrayList<Pair<Core, Boolean>>()   // core, re-articulated (must stay separate)
        for ((idx, c) in dipped.withIndex()) {
            val prev = merged.lastOrNull()?.first
            val rearticulated = idx > 0 && dipped[idx - 1].e == c.s && split.none { it.s == c.s }
            if (prev != null && !rearticulated && abs(prev.pitch - c.pitch) < SAME_NOTE && c.s - prev.e < 12) {
                prev.e = c.e; prev.pitch = median((prev.s until prev.e).map { m[a + it] })
            } else merged += c to rearticulated
        }
        val notes = ArrayList<HumNote>()
        for ((idx, pair) in merged.withIndex()) {
            val c = pair.first
            val s = if (idx == 0) 0 else merged[idx - 1].first.e      // the slide into this note is part of it
            val e = if (idx == merged.size - 1) len else merged[idx + 1].first.let { nx -> if (nx.s > c.e) c.e + (nx.s - c.e) / 3 else c.e }
            val start = if (idx == 0) 0 else s
            // pitch: the median of the held core (vibrato averages out), trimmed 20 ms at both ends
            val core = (c.s + 2 until c.e - 2).map { m[a + it] }.ifEmpty { (c.s until c.e).map { m[a + it] } }
            val conf = ((c.s until c.e).map { t.voicing[a + it] }.average().toFloat() * ((c.e - c.s).toFloat() / maxOf(1, e - start)).coerceIn(0.3f, 1f))
            notes += HumNote(t.time(a + start), t.time(a + e), median(core), (c.s until c.e).maxOf { t.db[a + it] }, conf.coerceIn(0f, 1f), slideIn = idx > 0 && !pair.second && c.s > s + 2)
        }
        // the end of each note is the start of the next inside a run (legato)
        for (q in 0 until notes.size - 1) notes[q] = notes[q].copy(end = notes[q + 1].start)
        return notes
    }

    /** too short to be a note: given to the neighbour it touches (or dropped when alone) */
    private fun mergeBlips(notes: List<HumNote>): List<HumNote> {
        val out = ArrayList<HumNote>()
        for (nt in notes) {
            if (nt.duration >= MIN_NOTE_S) { out += nt; continue }
            val prev = out.lastOrNull()
            if (prev != null && nt.start - prev.end < 0.02) out[out.size - 1] = prev.copy(end = nt.end)
        }
        return out
    }
}
