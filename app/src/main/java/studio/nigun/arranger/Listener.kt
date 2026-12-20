package studio.nigun.arranger

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt
import studio.nigun.audio.hum.HumFlavor
import studio.nigun.audio.hum.HumNote
import studio.nigun.audio.hum.HumSong
import studio.nigun.audio.hum.ScaleDetector
import studio.nigun.audio.hum.TempoTracker
import studio.nigun.model.ScaleType

/**
 * Round 6, "an accompanist that listens to me": hears the melody the player plays on the Play screen
 * (each note with its exact pitch in cents from the project's tuning, so a quarter tone set by a
 * button or the 24-tone keyboard is heard as one) and keeps three running estimates:
 *
 * - the **scale or maqam and its tonic**: the hum-to-song matcher ([ScaleDetector.rank], 15 candidates on
 *   12 roots, in cents) on the last notes, with the tonic weighed where phrases end; held with
 *   hysteresis (a different answer must win twice, the second time at a phrase end);
 * - the **pulse**: tempo and beat phase from the onsets ([TempoTracker.estimate], the same onset-grid fit as
 *   hum-to-song), the bar's "one" from where accented, long and phrase-opening notes fall; with too
 *   little pulse the playing is free (a taqsim);
 * - **phrases**: a rest (most of a beat, or 450 ms in free time) after the player let go of every key.
 *
 * Pure (no Android, no engine): the caller feeds notes with their time in ms and calls [update];
 * [snapshot] + [analyse] (heavy: run it off the UI thread) + [accept] do the estimating.
 */
class Listener {
    class Heard(val note: Int, val midi: Float, val vel: Float, val on: Long) {
        var off: Long = -1
        var phraseStart = false
        var phraseEnd = false
    }

    /** a scale or maqam on a tonic, and how sure (0..1) */
    data class Key(val scale: ScaleType, val root: Int, val confidence: Float, val fit: Float = 0f) {
        fun sameSoundAs(o: Key?): Boolean = o != null && root == o.root && degreeSet(scale, root) == degreeSet(o.scale, o.root)
        fun sameAs(o: Key?): Boolean = o != null && root == o.root && scale == o.scale
    }

    /** tempo, a beat time and the bar's "one" (ms on the caller's clock), how sure (0..1) */
    data class Pulse(val bpm: Float, val beatAtMs: Double, val downbeatAtMs: Double, val confidence: Float, val beatsPerBar: Int = 4,
                     /** mean distance of the onsets from the sixteenth grid, in sixteenths (0 = on the grid; ~0.25 = anywhere) */
                     val gridDev: Float = 0f) {
        /** a pulse a band can play with */
        val clocked: Boolean get() = confidence >= PULSE_OK && gridDev <= GRID_OK
        val beatMs: Double get() = 60000.0 / bpm
        val barMs: Double get() = beatMs * beatsPerBar
        /** the first bar line ("one") at or after [t] */
        fun nextDownbeat(t: Double): Double {
            val k = kotlin.math.ceil((t - downbeatAtMs) / barMs)
            return downbeatAtMs + k * barMs
        }
        /** the first beat at or after [t] */
        fun nextBeat(t: Double): Double = beatAtMs + kotlin.math.ceil((t - beatAtMs) / beatMs) * beatMs
    }

    enum class Event { PHRASE_END, KEY, PULSE }

    /** what the matcher needs, copied: [analyse] may run on another thread */
    class Snapshot(val notes: List<HumNote>, val finals: List<Pair<Float, Double>>, val first: Float?, val onsets: List<HumNote>, val origin: Long,
                   val phraseStarts: List<Long>, val vels: List<Float>, val atPhraseEnd: Boolean, val flavor: HumFlavor?)
    class Analysis(val key: Key?, val pulse: Pulse?, val atPhraseEnd: Boolean, val ranked: List<Key>, val computeMs: Double)

    val heard = ArrayList<Heard>()
    private val held = LinkedHashMap<Int, Heard>()
    private var origin = -1L
    private var phraseFrom = 0
    private var lastOff = -1L
    private var estimatedAt = 0
    private var phraseEndPending = false

    /** the stable estimate (null until sure enough) */
    var key: Key? = null
        private set
    /** the best answer of the last estimate (not yet stable, for the screen) */
    var candidate: Key? = null
        private set
    private var candidateRuns = 0
    /** estimates in a row that agreed with the stable key */
    var stableRuns = 0
        private set
    var pulse: Pulse? = null
        private set
    var phrases = 0
        private set
    /** phrase ends heard so far, on a rest or a long note */
    var cadences = 0
        private set
    private var lastCadenceAt = 0
    /** the notes of the last finished phrase */
    var lastPhrase: List<Heard> = emptyList()
        private set
    var lastPhraseEndMs = -1L
        private set
    /** the tradition's names for notes both share (Hijaz = Ahava Rabbah): set from the instrument */
    var flavorHint: HumFlavor? = null
    /** how long the last analysis took (ms) */
    var lastComputeMs = 0.0
        private set

    fun reset() {
        heard.clear(); held.clear(); origin = -1; phraseFrom = 0; lastOff = -1; estimatedAt = 0; phraseEndPending = false
        key = null; candidate = null; candidateRuns = 0; stableRuns = 0; pulse = null; phrases = 0; cadences = 0; lastCadenceAt = 0; lastPhrase = emptyList(); lastPhraseEndMs = -1
    }

    fun noteOn(note: Int, cents: Float, vel: Float, t: Long) {
        if (origin < 0) origin = t
        held.remove(note)?.let { it.off = t }
        val h = Heard(note, note + cents / 100f, vel, t)
        if (heard.size == phraseFrom) h.phraseStart = true
        // a long note closes a phrase too (a cadence), for the tonic's evidence (the answers wait for a rest)
        val prev = heard.lastOrNull()
        if (prev != null && !prev.phraseEnd && heard.size - lastCadenceAt >= 3) {
            val dur = (if (prev.off >= 0) prev.off else t) - prev.on
            val long = pulse?.takeIf { it.clocked }?.let { 1.75 * it.beatMs } ?: 1200.0
            if (dur >= long) { prev.phraseEnd = true; h.phraseStart = true; cadences++; lastCadenceAt = heard.size; phraseEndPending = true }
        }
        heard += h
        held[note] = h
        // a long session keeps its last few minutes of notes
        if (heard.size > 400) {
            val drop = heard.size - 300
            repeat(drop) { heard.removeAt(0) }
            phraseFrom = (phraseFrom - drop).coerceAtLeast(0); estimatedAt = (estimatedAt - drop).coerceAtLeast(0); lastCadenceAt = (lastCadenceAt - drop).coerceAtLeast(0)
        }
    }

    fun noteOff(note: Int, t: Long) {
        val h = held.remove(note) ?: return
        h.off = t
        if (held.isEmpty()) lastOff = t
    }

    val heldNotes: Set<Int> get() = held.keys
    val playing: Boolean get() = held.isNotEmpty()
    /** ms since the player last let go of every key (0 while a key is held, -1 before any note) */
    fun restMs(t: Long): Long = if (held.isNotEmpty()) 0 else if (lastOff < 0) -1 else t - lastOff

    /** the rest that ends a phrase: most of a beat when there is a pulse, else 450 ms */
    fun phraseGapMs(): Long = pulse?.takeIf { it.clocked }?.let { (0.9 * it.beatMs).toLong().coerceIn(280, 700) } ?: FREE_GAP_MS

    /** Phrase boundaries at [t]; [needsEstimate] says when to analyse. */
    fun update(t: Long): Set<Event> {
        val ev = HashSet<Event>()
        if (held.isEmpty() && lastOff >= 0 && heard.size > phraseFrom && t - lastOff >= phraseGapMs()) {
            val ph = heard.subList(phraseFrom, heard.size).toList()
            ph.last().phraseEnd = true
            lastPhrase = ph
            lastPhraseEndMs = lastOff
            phrases++
            if (heard.size - 1 >= lastCadenceAt) { cadences++; lastCadenceAt = heard.size }
            phraseFrom = heard.size
            phraseEndPending = true
            ev += Event.PHRASE_END
        }
        return ev
    }

    /** an estimate is due: a phrase ended, or four new notes */
    fun needsEstimate(): Boolean = heard.size >= MIN_NOTES && (phraseEndPending || heard.size - estimatedAt >= 4)

    /** Copies what [analyse] needs (the last ~40 notes / 30 s). */
    fun snapshot(t: Long): Snapshot {
        estimatedAt = heard.size
        val atEnd = phraseEndPending
        phraseEndPending = false
        val win = heard.filter { it.on >= t - 30_000 }.takeLast(40)
        fun s(ms: Long) = (ms - origin) / 1000.0
        // the matcher counts the last note as a likely tonic: stop at the last phrase end when one is in the window
        val lastEnd = win.indexOfLast { it.phraseEnd }
        val forKey = if (lastEnd >= MIN_NOTES - 1) win.subList(0, lastEnd + 1) else win
        val notes = forKey.map { HumNote(s(it.on), s(if (it.off >= 0) it.off else t), it.midi, it.vel, 1f) }
        val finals = win.filter { it.phraseEnd }.map { it.midi to s(if (it.off >= 0) it.off else t) - s(it.on) }
        val onWin = heard.filter { it.on >= t - 16_000 }.takeLast(28)
        val onsets = onWin.map { HumNote(s(it.on), s(if (it.off >= 0) it.off else t), it.midi, it.vel, 1f) }
        return Snapshot(notes, finals, heard.firstOrNull()?.takeIf { it.on >= t - 30_000 }?.midi, onsets, origin, onWin.filter { it.phraseStart }.map { it.on }, onWin.map { it.vel }, atEnd, flavorHint)
    }

    /** Applies an analysis with hysteresis; returns what changed. */
    fun accept(a: Analysis): Set<Event> {
        lastComputeMs = a.computeMs
        val ev = HashSet<Event>()
        val c = a.key
        if (c != null) {
            stableRuns = if (key != null && c.sameAs(key)) stableRuns + 1 else 0
            candidateRuns = if (c.sameAs(candidate)) candidateRuns + 1 else 1
            candidate = c
            val k = key
            when {
                k == null -> if (c.confidence >= KEY_FIRST && (candidateRuns >= 2 || c.confidence >= 0.8f)) { key = c; ev += Event.KEY }
                c.sameAs(k) -> key = k.copy(confidence = c.confidence, fit = c.fit)
                // a different answer must win twice, the second time where a phrase ends (once, at a phrase end, when it is clear)
                a.atPhraseEnd && ((candidateRuns >= 2 && c.confidence >= KEY_CHANGE) || c.confidence >= 0.9f) -> { key = c; ev += Event.KEY }
            }
        }
        a.pulse?.let { p ->
            val old = pulse
            pulse = if (old != null && abs(p.bpm / old.bpm - 1f) < 0.04f && p.confidence < old.confidence * 0.7f) old.copy(confidence = (old.confidence + p.confidence) / 2) else p
            if (old == null || abs(pulse!!.bpm - old.bpm) >= 1f) ev += Event.PULSE
        }
        return ev
    }

    /** notes heard; time since the first; free time (a taqsim): enough notes and no pulse */
    fun span(t: Long): Long = if (origin < 0) 0 else t - origin
    fun isFree(t: Long): Boolean = heard.size >= 10 && span(t) >= 6000 && pulse.let { it == null || it.confidence < FREE_CONF || it.gridDev > GRID_FREE }
    /** beats of the player's music so far (on the current pulse) */
    fun beatsHeard(t: Long): Double = pulse?.let { span(t) / it.beatMs } ?: 0.0

    companion object {
        const val MIN_NOTES = 6
        const val FREE_GAP_MS = 450L
        /** pulse confidence a band can follow */
        const val PULSE_OK = 0.30f
        /** below this the playing is free time */
        const val FREE_CONF = 0.20f
        /** onsets this close to the sixteenths (mean, in sixteenths) are clocked; beyond [GRID_FREE] free */
        const val GRID_OK = 0.10f
        const val GRID_FREE = 0.14f
        const val KEY_FIRST = 0.40f
        const val KEY_CHANGE = 0.50f

        /** pitch classes with their quarter-tone state: two scales that play the same notes compare equal */
        fun degreeSet(scale: ScaleType, root: Int): Set<Int> = ScaleDetector.degreeCents(scale, root).map { (it / 50f).roundToInt() % 24 }.toSet()

        /** The heavy part: the matcher, the tonic where phrases end, the pulse. Pure. */
        fun analyse(s: Snapshot): Analysis {
            val t0 = System.nanoTime()
            var key: Key? = null
            val keys = ArrayList<Key>()
            if (s.notes.size >= MIN_NOTES && s.notes.map { Math.floorMod(kotlin.math.round(it.midi).toInt(), 12) }.toSet().size >= 4) {
                val ranks = ScaleDetector.rank(s.notes)
                // where phrases end is where the tonic is: the matcher's score plus the share of phrase finals on the root
                val fw = s.finals.sumOf { 0.5 + it.second.coerceAtMost(2.0) }
                fun finalsOn(f: studio.nigun.audio.hum.ScaleFit): Double {
                    if (fw <= 0) return 0.0
                    val rc = f.root * 100.0 + ScaleDetector.tuning(f.scale, f.root)[f.root]
                    return s.finals.filter { (m, _) -> val d = abs(((m * 100.0 - f.offsetCents - rc) % 1200 + 1800) % 1200 - 600); d < 60 }
                        .sumOf { 0.5 + it.second.coerceAtMost(2.0) } / fw
                }
                // played notes are exact (the keyboard's own cents): a note outside a scale is real evidence, so the
                // hum matcher's prior (meant for sung pitches) is softened to its fifth root
                val priors = ScaleDetector.CANDIDATES.toMap()
                val scored = ranks.map { f ->
                    val pr = (priors[f.scale] ?: 1f).toDouble()
                    val rc = f.root * 100.0 + ScaleDetector.tuning(f.scale, f.root)[f.root]
                    // melodies often open on their tonic: a small cue
                    val opens = s.first?.let { m -> abs(((m * 100.0 - f.offsetCents - rc) % 1200 + 1800) % 1200 - 600) < 60 } == true
                    f to (f.score - f.fit * pr + f.fit * Math.pow(pr, 0.2) + 0.10 * finalsOn(f) + (if (opens) 0.03 else 0.0))
                }.sortedByDescending { it.second }
                val (best, bs) = scored.first()
                val set = degreeSet(best.scale, best.root)
                val rival = scored.firstOrNull { (f, _) -> f.root != best.root || degreeSet(f.scale, f.root) != set }?.second ?: 0.0
                val conf = ((bs - rival) / maxOf(1e-3, bs) * 6 + best.fit - 0.5).toFloat().coerceIn(0f, 1f)
                val flavor = s.flavor ?: HumSong.flavorFor(best.scale)
                key = Key(HumSong.scaleFor(best.scale, flavor), best.root, conf, best.fit)
                val seen = HashSet<Pair<ScaleType, Int>>()
                for ((f, _) in scored) if (seen.add(f.scale to f.root) && keys.size < 5) keys += Key(f.scale, f.root, 0f, f.fit)
            }
            val pulse = if (s.onsets.size >= 5) pulseOf(s) else null
            return Analysis(key, pulse, s.atPhraseEnd, keys, (System.nanoTime() - t0) / 1e6)
        }

        /** Tempo and phase by the hum-to-song grid fit; the "one" where accented, long and phrase-opening notes fall. */
        fun pulseOf(s: Snapshot): Pulse {
            val est = TempoTracker.estimate(s.onsets)
            val beat = 60.0 / est.bpm
            // refine the phase on the onsets' own beats (vector strength at the beat period)
            var c = 0.0; var sn = 0.0
            for (n in s.onsets) { val a = 2 * PI * n.start / beat; c += cos(a); sn += sin(a) }
            var phase = atan2(sn, c) / (2 * PI) * beat
            if (phase < 0) phase += beat
            val meanVel = s.vels.average().toFloat()
            val score = DoubleArray(4)
            for (n in s.onsets) {
                val b = (n.start - phase) / beat
                val idx = kotlin.math.round(b).toInt()
                if (abs(b - idx) > 0.2) continue
                val dur = (n.duration / beat).coerceAtMost(2.0)
                val startsPhrase = s.phraseStarts.any { abs((it - s.origin) / 1000.0 - n.start) < 1e-3 }
                score[Math.floorMod(idx, 4)] += 1.0 + 3.0 * (n.level - meanVel) + 0.5 * dur + (if (startsPhrase) 1.0 else 0.0)
            }
            val r = score.indices.maxBy { score[it] }
            val beatAt = s.origin + phase * 1000
            // how well the onsets sit on the sixteenths: a free taqsim fits some tempo by chance, never its grid
            val dev = s.onsets.map { n -> val b = (n.start - phase) / (beat / 4); abs(b - kotlin.math.round(b)) }.average()
            return Pulse(est.bpm, beatAt, beatAt + r * beat * 1000, est.confidence, gridDev = dev.toFloat())
        }

        /**
         * The local tempo near [bpm] (+-[range]) from onsets (ms): the beat period whose grid (and its eighths)
         * the onsets fit best. For following a player's drift once the band plays.
         */
        fun localTempo(onsetsMs: List<Long>, bpm: Float, range: Float = 0.08f): Float {
            if (onsetsMs.size < 6) return bpm
            var best = bpm; var bestS = -1.0
            var b = bpm * (1 - range)
            while (b <= bpm * (1 + range)) {
                val beat = 60000.0 / b
                var c1 = 0.0; var s1 = 0.0; var c2 = 0.0; var s2 = 0.0
                for (t in onsetsMs) {
                    val a = 2 * PI * (t - onsetsMs[0]) / beat
                    c1 += cos(a); s1 += sin(a); c2 += cos(2 * a); s2 += sin(2 * a)
                }
                val sc = 0.6 * sqrt(c1 * c1 + s1 * s1) + 0.4 * sqrt(c2 * c2 + s2 * s2)
                if (sc > bestS) { bestS = sc; best = b }
                b += 0.25f
            }
            return best
        }
    }
}
