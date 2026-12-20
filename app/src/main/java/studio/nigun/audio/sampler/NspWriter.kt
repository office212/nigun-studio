package studio.nigun.audio.sampler

import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.roundToInt

/**
 * Writes a sample pack in format 2, the layout the engine reads (engine/SampleSet.h, the same bytes as
 * scripts/samples/nsp.py write_pack). Every recording is stored as lossless 16-bit PCM ("NPCM" streams):
 * a pack built on the phone needs no encoder, and nothing the player recorded is smeared.
 */
object NspWriter {
    const val ZONE_ONESHOT = 1
    const val ZONE_FIXED_PITCH = 4
    const val TRIG_ATTACK = 0
    private const val ZONE_STRIDE = 60

    /** One recording: mono or interleaved PCM in -1..1 at [rate] Hz; loopEnd > loopStart = a sustain loop (frames). */
    class Sample(val pcm: FloatArray, val rate: Int, val channels: Int = 1, val loopStart: Int = 0, val loopEnd: Int = 0)

    /** One zone (the fields of SampleZone; see SampleSet.h). */
    data class Zone(
        val sample: Int, val loKey: Int, val hiKey: Int, val root: Int, val loVel: Int = 0, val hiVel: Int = 127,
        val tuneCents: Float = 0f, val gain: Float = 1f, val velGainLo: Float = 0.4f, val pan: Float = 0f,
        val rrCount: Int = 1, val rrIndex: Int = 0, val flags: Int = 0, val choke: Int = -1, val decay: Float = 0f,
        val trigger: Int = TRIG_ATTACK, val xfInHi: Int = 0, val xfOutLo: Int = 0, val rtDecay: Float = 0f,
        val offset: Int = 0, val offsetRand: Int = 0, val legatoOffset: Int = 0, val releaseTime: Float = 0f,
    )

    fun pcmStream(s: Sample): ByteArray {
        val frames = s.pcm.size / s.channels
        val b = ByteBuffer.allocate(16 + s.pcm.size * 2).order(ByteOrder.LITTLE_ENDIAN)
        b.put("NPCM".toByteArray()); b.putShort(s.channels.toShort()); b.putShort(0); b.putInt(s.rate); b.putInt(frames)
        for (v in s.pcm) b.putShort((v.coerceIn(-1f, 1f) * 32767f).roundToInt().toShort())
        return b.array()
    }

    fun write(samples: List<Sample>, zones: List<Zone>, gain: Float = 1f, flags: Int = 0, autoXfade: Float = 0f): ByteArray {
        val streams = samples.map { pcmStream(it) }
        val headSize = 24 + 16
        val table = samples.size * 16 + zones.size * ZONE_STRIDE
        val head = ByteBuffer.allocate(headSize + table).order(ByteOrder.LITTLE_ENDIAN)
        head.put("NSPK".toByteArray()); head.putInt(2); head.putInt(samples.size); head.putInt(zones.size); head.putInt(flags); head.putFloat(gain)
        head.putInt(ZONE_STRIDE); head.putFloat(autoXfade); head.putInt(0); head.putInt(0)
        var off = headSize + table
        samples.forEachIndexed { i, s ->
            head.putInt(off); head.putInt(streams[i].size); head.putInt(s.loopStart); head.putInt(s.loopEnd)
            off += streams[i].size
        }
        for (z in zones) {
            val start = head.position()
            head.put(z.loKey.toByte()); head.put(z.hiKey.toByte()); head.put(z.loVel.toByte()); head.put(z.hiVel.toByte())
            head.put(z.root.toByte()); head.put(z.rrCount.toByte()); head.put(z.rrIndex.toByte()); head.put(z.flags.toByte())
            head.put(z.choke.toByte()); head.put(0); head.put(0); head.put(0)
            head.putInt(z.sample); head.putFloat(z.tuneCents); head.putFloat(z.gain); head.putFloat(z.velGainLo); head.putFloat(z.pan); head.putFloat(z.decay)
            head.put(z.trigger.toByte()); head.put(z.xfInHi.toByte()); head.put(z.xfOutLo.toByte()); head.put(0)
            head.putFloat(z.rtDecay); head.putInt(z.offset); head.putInt(z.offsetRand); head.putInt(z.legatoOffset); head.putFloat(z.releaseTime)
            check(head.position() - start == ZONE_STRIDE)
        }
        val out = ByteArrayOutputStream(off)
        out.write(head.array())
        streams.forEach { out.write(it) }
        return out.toByteArray()
    }

    /** What [read] returns: the zones and each sample's frames and loop, for checks and the instrument page. */
    class Parsed(val zones: List<Zone>, val samples: List<Sample>)

    /** Reads a pack written by [write] (NPCM streams only). */
    fun read(bytes: ByteArray): Parsed {
        val b = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        val magic = ByteArray(4).also { b.get(it) }
        require(String(magic) == "NSPK") { "not a sample pack" }
        val version = b.int; val ns = b.int; val nz = b.int; b.int; b.float
        var stride = 36
        if (version >= 2) { stride = b.int; b.float; b.int; b.int }
        val heads = (0 until ns).map { intArrayOf(b.int, b.int, b.int, b.int) }
        val zones = (0 until nz).map {
            val st = b.position()
            fun u() = b.get().toInt() and 255
            val lo = u(); val hi = u(); val lv = u(); val hv = u(); val root = u(); val rrc = u(); val rri = u(); val fl = u()
            val choke = b.get().toInt(); b.get(); b.get(); b.get()
            val s = b.int; val tune = b.float; val g = b.float; val vgl = b.float; val pan = b.float; val dec = b.float
            var z = Zone(s, lo, hi, root, lv, hv, tune, g, vgl, pan, rrc, rri, fl, choke, dec)
            if (stride >= 60) {
                val trig = u(); val xi = u(); val xo = u(); u()
                z = z.copy(trigger = trig, xfInHi = xi, xfOutLo = xo, rtDecay = b.float, offset = b.int, offsetRand = b.int, legatoOffset = b.int, releaseTime = b.float)
            }
            b.position(st + stride)
            z
        }
        val samples = heads.map { (off, size, ls, le) ->
            val sb = ByteBuffer.wrap(bytes, off, size).order(ByteOrder.LITTLE_ENDIAN)
            val m = ByteArray(4).also { sb.get(it) }
            require(String(m) == "NPCM") { "only PCM streams" }
            val ch = sb.short.toInt(); sb.short; val rate = sb.int; val frames = sb.int
            Sample(FloatArray(frames * ch) { sb.short / 32767f }, rate, ch, ls, le)
        }
        return Parsed(zones, samples)
    }
}
