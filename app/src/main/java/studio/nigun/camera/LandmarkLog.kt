package studio.nigun.camera

import java.util.Locale

/**
 * A plain-text recording of what the hand model saw: one line per frame, so a real session on the phone can be
 * replayed through the gesture engine in a JVM test exactly as it played (AirPipelineTest replays the fixtures in
 * src/test/resources/air). No image data, only the 21 landmarks per hand.
 *
 * ```
 * # nigun-landmarks v1 aspect=0.75
 * <t_ns>;<score>,<x0>,<y0>,...,<x20>,<y20>|<second hand>...
 * ```
 * A frame with no hand is `<t_ns>;`.
 */
object LandmarkLog {
    const val HEADER = "# nigun-landmarks v1"

    fun write(frames: List<HandFrame>): String = buildString {
        val aspect = frames.firstOrNull()?.aspect ?: 0.75f
        append(HEADER).append(" aspect=").append(fmt(aspect)).append('\n')
        for (f in frames) {
            append(f.tNanos).append(';')
            f.hands.forEachIndexed { i, h ->
                if (i > 0) append('|')
                append(fmt(h.score))
                for (v in h.xy) append(',').append(fmt(v))
            }
            append('\n')
        }
    }

    fun parse(text: String): List<HandFrame> {
        var aspect = 0.75f
        val out = ArrayList<HandFrame>()
        for (raw in text.lineSequence()) {
            val line = raw.trim()
            if (line.isEmpty()) continue
            if (line.startsWith("#")) {
                Regex("aspect=([0-9.]+)").find(line)?.let { aspect = it.groupValues[1].toFloat() }
                continue
            }
            val semi = line.indexOf(';')
            require(semi > 0) { "bad landmark line: $line" }
            val t = line.substring(0, semi).toLong()
            val rest = line.substring(semi + 1)
            val hands = if (rest.isBlank()) emptyList() else rest.split('|').map { h ->
                val v = h.split(',').map { it.toFloat() }
                require(v.size == 1 + Lm.COUNT * 2) { "a hand needs a score and ${Lm.COUNT * 2} coordinates, got ${v.size}" }
                HandObs(v.subList(1, v.size).toFloatArray(), v[0])
            }
            out += HandFrame(t, hands, aspect)
        }
        return out
    }

    private fun fmt(v: Float) = String.format(Locale.US, "%.4f", v).trimEnd('0').trimEnd('.').ifEmpty { "0" }
}

/**
 * Collects frames for [LandmarkLog] for a fixed time. Fed on the tracking thread, read on the UI thread.
 * Recording is off unless asked for, and stops by itself.
 */
class LandmarkRecorder(private val maxFrames: Int = 60 * 30) {
    private val frames = ArrayList<HandFrame>()
    @Volatile var recording = false; private set
    private var until = 0L

    @Synchronized fun start(nowNanos: Long, seconds: Int) { frames.clear(); until = nowNanos + seconds * 1_000_000_000L; recording = true }

    /** Adds a frame while recording; returns true on the frame that ends the recording. */
    @Synchronized fun add(f: HandFrame, nowNanos: Long): Boolean {
        if (!recording) return false
        frames += HandFrame(f.tNanos, f.hands.map { HandObs(it.xy.copyOf(), it.score) }, f.aspect)
        if (nowNanos >= until || frames.size >= maxFrames) { recording = false; return true }
        return false
    }

    @Synchronized fun stop() { recording = false }
    @Synchronized fun size() = frames.size
    @Synchronized fun text(): String = LandmarkLog.write(frames)
}
