package studio.nigun.audio.hum

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.math.roundToLong
import studio.nigun.model.Note
import studio.nigun.model.PPQ

/** A note of the edited melody, with where it came from (for the strip and the accuracy report). */
data class MelodyNote(
    val note: Note,
    /** the sung pitch (float MIDI) and how far it was from the degree it was snapped to, cents */
    val sungMidi: Float,
    val deviationCents: Float,
    /** start in the take, seconds */
    val takeStart: Double,
)

/** What the player chose on the screen; defaults are the app's choices. */
data class HumOptions(
    /** snap onsets to the grid (true) or keep the sung timing on the beat grid (false) */
    val quantize: Boolean = true,
    /** grid in beats: 0.5 = eighths, 0.25 = sixteenths */
    val grid: Double = 0.5,
    /** semitones up or down (the maqam's quarter tones move with the key) */
    val transpose: Int = 0,
    val beatsPerBar: Int = 4,
)

/** The melody on the song's grid: [notes] start at tick 0 = the first bar line; [bars] long. */
data class Transcription(val notes: List<MelodyNote>, val bars: Int, val barTicks: Long, val pickupTicks: Long)

object Transcriber {
    /**
     * Notes on the grid: onsets through the drift-following beat tracker, rounded to the grid (or kept);
     * a note lasts until the next one when the gap is shorter than the grid (sung legato), else its own
     * rounded length; pitches snapped to the fit's degrees. The bar line is put where the long notes and
     * the last note fall on beat one.
     */
    fun transcribe(notes: List<HumNote>, tempo: TempoEstimate, fit: ScaleFit, opt: HumOptions = HumOptions()): Transcription {
        val beatTicks = PPQ.toLong()
        val barTicks = beatTicks * opt.beatsPerBar
        if (notes.isEmpty()) return Transcription(emptyList(), 1, barTicks, 0)
        val pos = TempoTracker.beatPositions(notes, tempo.bpm, opt.grid)
        val period = 60.0 / tempo.bpm
        val maxDb = notes.maxOf { it.level }
        data class Raw(val start: Double, val end: Double, val hn: HumNote)
        val raw = notes.indices.map { i ->
            val s = pos[i]
            // the end on the same local grid: the next onset's position minus the silence before it
            val e = if (i + 1 < notes.size) pos[i + 1] - (notes[i + 1].start - notes[i].end) / period else s + notes[i].duration / period
            Raw(s, max(e, s + 0.1), notes[i])
        }
        // the bar line: try every grid step within one bar as the first note's place
        val gridSteps = (opt.beatsPerBar / opt.grid).roundToInt()
        var bestOff = 0; var bestScore = Double.NEGATIVE_INFINITY
        for (k in 0 until gridSteps) {
            val off = k * opt.grid
            var sc = 0.0
            for ((i, r) in raw.withIndex()) {
                val b = r.start + off
                val inBar = ((b % opt.beatsPerBar) + opt.beatsPerBar) % opt.beatsPerBar
                val len = (r.end - r.start)
                val downbeat = abs(inBar) < 0.13 || abs(inBar - opt.beatsPerBar) < 0.13
                val half = opt.beatsPerBar % 2 == 0 && abs(inBar - opt.beatsPerBar / 2.0) < 0.13
                if (downbeat) sc += 1.0 + len + (if (i == raw.size - 1) 2.0 else 0.0)
                else if (half) sc += 0.4 * len
                if (inBar % 1.0 > 0.2 && inBar % 1.0 < 0.8 && len >= 1.0) sc -= 0.5   // a long note off the beat is unlikely
            }
            sc -= 0.15 * k   // prefer starting on the bar line (no pickup) when it is a tie
            if (sc > bestScore) { bestScore = sc; bestOff = k }
        }
        val off = bestOff * opt.grid
        fun q(b: Double) = if (opt.quantize) (b / opt.grid).roundToLong() * opt.grid else b
        val out = ArrayList<MelodyNote>()
        var prevEnd = 0.0
        for ((i, r) in raw.withIndex()) {
            var s = q(r.start + off)
            if (s < prevEnd - 1e-6 && opt.quantize) s = prevEnd
            val nextStart = raw.getOrNull(i + 1)?.let { q(it.start + off) }
            var e = q(r.end + off)
            if (e <= s) e = s + opt.grid
            // sung legato (or a gap shorter than the grid): hold until the next note
            if (nextStart != null && (nextStart - e) < opt.grid * 0.99) e = nextStart
            if (nextStart != null && e > nextStart) e = nextStart
            if (e <= s) e = s + (if (opt.quantize) opt.grid else 0.1)
            val (key, dev) = ScaleDetector.snap(r.hn.midi, fit)
            val vel = (0.95f - (maxDb - r.hn.level) / 20f * 0.45f).coerceIn(0.45f, 0.95f)
            out += MelodyNote(Note(key + opt.transpose, (s * beatTicks).roundToLong(), max(30L, ((e - s) * beatTicks * 0.97).roundToLong()), vel),
                r.hn.midi, dev, r.hn.start)
            prevEnd = e
        }
        val endTick = out.maxOf { it.note.end }
        val bars = max(1, ((endTick + barTicks - 1) / barTicks).toInt())
        return Transcription(out, bars, barTicks, (off * beatTicks).roundToLong())
    }
}
