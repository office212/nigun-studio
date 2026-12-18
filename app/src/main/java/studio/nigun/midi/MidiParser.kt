package studio.nigun.midi

/** What the studio does with incoming MIDI. Values are already scaled. */
interface MidiSink {
    fun noteOn(note: Int, velocity: Float)
    fun noteOff(note: Int)
    /** semitones, ±2 range */
    fun bend(semitones: Float)
    fun mod(v: Float)
    fun sustain(on: Boolean)
    fun expression(v: Float)
}

/**
 * Byte-stream MIDI 1.0 parser: running status, real-time bytes interleaved anywhere, SysEx skipped.
 * All channels are accepted (a keyboard on any channel plays the selected track).
 * One parser per port, because running status is per stream.
 */
class MidiParser(private val sink: MidiSink) {
    private var status = 0
    private var need = 0
    private val data = IntArray(2)
    private var count = 0
    private var inSysex = false
    /** CC7 (volume) and CC11 (expression) are combined so either pedal works. */
    private var cc7 = 1f
    private var cc11 = 1f

    fun feed(bytes: ByteArray, offset: Int, length: Int) {
        for (i in offset until offset + length) byte(bytes[i].toInt() and 0xFF)
    }

    fun byte(b: Int) {
        if (b >= 0xF8) return                       // real-time: clock, start, stop, active sensing
        if (b == 0xF0) { inSysex = true; status = 0; return }
        if (b == 0xF7) { inSysex = false; return }
        if (inSysex && b < 0x80) return
        if (b >= 0x80) {
            inSysex = false
            if (b >= 0xF0) { status = 0; need = if (b == 0xF2) 2 else if (b == 0xF1 || b == 0xF3) 1 else 0; count = 0; return }
            status = b; count = 0
            need = when (b and 0xF0) { 0xC0, 0xD0 -> 1; else -> 2 }
            return
        }
        if (status == 0) { if (need > 0 && ++count >= need) { count = 0; need = 0 }; return }  // system common data
        data[count++] = b
        if (count < need) return
        count = 0
        dispatch(status and 0xF0, data[0], data[1])
    }

    private fun dispatch(type: Int, d1: Int, d2: Int) {
        when (type) {
            0x90 -> if (d2 == 0) sink.noteOff(d1) else sink.noteOn(d1, d2 / 127f)
            0x80 -> sink.noteOff(d1)
            0xE0 -> sink.bend(((d2 shl 7) or d1).minus(8192) / 8192f * 2f)
            0xB0 -> when (d1) {
                1 -> sink.mod(d2 / 127f)
                64 -> sink.sustain(d2 >= 64)
                7 -> { cc7 = d2 / 127f; sink.expression(cc7 * cc11) }
                11 -> { cc11 = d2 / 127f; sink.expression(cc7 * cc11) }
                123, 120 -> sink.sustain(false)
            }
        }
    }
}
