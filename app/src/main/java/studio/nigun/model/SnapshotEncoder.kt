package studio.nigun.model

import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import studio.nigun.audio.TrackParam

/**
 * Builds the binary song snapshot consumed by Song::parse() in the engine. Clips are expanded
 * to absolute note events here, so the audio thread only walks sorted arrays.
 */
object SnapshotEncoder {
    private const val MAGIC = 0x3153474E
    private const val VERSION = 2
    const val SEQ_OFF = 0
    const val SEQ_ON = 1

    data class Event(val tick: Long, val type: Int, val note: Int, val velocity: Float)

    fun expandNotes(clip: Clip): List<Event> {
        if (clip.kind != ClipKind.MIDI || clip.length <= 0) return emptyList()
        val out = ArrayList<Event>()
        val period = clip.loopLength.coerceAtLeast(1)
        var rep = 0L
        while (rep * period < clip.length) {
            val base = rep * period
            for (n in clip.notes) {
                if (n.start < 0 || n.start >= period) continue
                val localOn = base + n.start
                if (localOn >= clip.length) continue
                val on = clip.start + localOn
                val off = minOf(on + n.length.coerceAtLeast(1), clip.end)
                out += Event(on, SEQ_ON, n.pitch.coerceIn(0, 127), n.velocity.coerceIn(0f, 1f))
                out += Event(off, SEQ_OFF, n.pitch.coerceIn(0, 127), 0f)
            }
            rep++
        }
        return out
    }

    /** ticksPerSecond is needed to convert fades; audio regions stay sample-locked. */
    fun encode(p: Project): ByteArray {
        val bos = ByteArrayOutputStream(64 * 1024)
        val bb = ByteBuffer.allocate(64).order(ByteOrder.LITTLE_ENDIAN)
        fun i32(v: Int) { bb.clear(); bb.putInt(v); bos.write(bb.array(), 0, 4) }
        fun i64(v: Long) { bb.clear(); bb.putLong(v); bos.write(bb.array(), 0, 8) }
        fun f32(v: Float) { bb.clear(); bb.putFloat(v); bos.write(bb.array(), 0, 4) }
        i32(MAGIC); i32(VERSION)
        i32(p.timeSigNum); i32(p.timeSigDen)
        val tuning = p.tuning()
        i32(12); for (c in tuning) f32(c)
        i32(p.tracks.size)
        for (t in p.tracks) {
            i32(t.slot)
            i32(t.param(TrackParam.KIND).toInt())
            i32(t.samplerSampleId)
            i32(t.slices.size)
            t.slices.forEach { f32(it) }
            val events = t.clips.flatMap { expandNotes(it) }
                .sortedWith(compareBy<Event>({ it.tick }, { it.type }))
            i32(events.size)
            for (e in events) { i64(e.tick); i32(e.type or (e.note shl 8)); f32(e.velocity) }
            val audio = t.clips.filter { it.kind == ClipKind.AUDIO && it.sampleId >= 0 }
            i32(audio.size)
            for (c in audio) {
                i64(c.start); i64(c.end); i32(c.sampleId); i64(c.sampleOffset)
                f32(Math.pow(10.0, c.gainDb / 20.0).toFloat()); i64(c.fadeIn); i64(c.fadeOut)
            }
            val lanes = t.automation.filter { it.enabled && it.points.isNotEmpty() && runCatching { TrackParam.valueOf(it.param) }.isSuccess }
            i32(lanes.size)
            for (l in lanes) {
                val param = TrackParam.valueOf(l.param)
                i32(param.id); i32(l.points.size)
                l.points.sortedBy { it.tick }.forEach { i64(it.tick); f32(param.clamp(it.value)) }
            }
        }
        return bos.toByteArray()
    }
}
