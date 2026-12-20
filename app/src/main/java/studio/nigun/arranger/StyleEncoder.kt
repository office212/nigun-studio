package studio.nigun.arranger

import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Writes a [BandStyle] as the binary blob the native arranger reads (layout in
 * app/src/main/cpp/engine/Arranger.h; little endian, version 1). Presets, names and volumes are not
 * in the blob: the controller applies them to the band slots through the normal track parameters.
 */
object StyleEncoder {
    const val MAGIC = 0x5954534E   // "NSTY"
    const val VERSION = 1

    fun encode(style: BandStyle): ByteArray {
        val parts = style.parts.take(ArrangerApi.MAX_PARTS)
        val sections = style.sections.take(255)
        val out = ByteArrayOutputStream()
        fun buf(n: Int) = ByteBuffer.allocate(n).order(ByteOrder.LITTLE_ENDIAN)
        val head = buf(16)
        head.putInt(MAGIC).putInt(VERSION)
        head.putShort(style.beatsPerBar.coerceIn(1, 32).toShort()).putShort(style.beatUnit.toShort())
        head.put(((if (style.chordFollow) 1 else 0) or (if (style.rubato) 2 else 0) or (style.ending.rit shl 2) or (if (style.qafla) 16 else 0)).toByte())
        head.put(parts.size.toByte()).put(sections.size.toByte()).put(style.feel.coerceIn(0, 200).toByte())
        out.write(head.array())
        for (p in parts) {
            val lo = p.low.coerceIn(0, 127); val hi = p.high.coerceIn(lo, 127)
            val lag = (p.lagMs?.let { 0x80 or it.coerceIn(0, 25) } ?: 0) or (p.listen.ordinal shl 5)
            out.write(byteArrayOf(p.role.ordinal.toByte(), lo.toByte(), hi.toByte(), lag.toByte()))
        }
        for (s in sections) {
            val h = buf(4)
            h.put(s.kind.ordinal.toByte()).put(s.index.coerceIn(0, 255).toByte()).putShort(s.bars.coerceIn(1, 64).toShort())
            out.write(h.array())
            for (i in parts.indices) {
                val notes = s.parts.getOrNull(i).orEmpty().filter { it.note in 0..127 && it.length > 0 && it.tick >= 0 }
                val b = buf(4 + notes.size * 13)
                b.putInt(notes.size)
                for (n in notes) b.putInt(n.tick).putInt(n.length).put(n.note.toByte()).putFloat(n.velocity.coerceIn(0f, 1f))
                out.write(b.array())
            }
        }
        return out.toByteArray()
    }
}
