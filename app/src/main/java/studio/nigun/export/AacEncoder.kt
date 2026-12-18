package studio.nigun.export

import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaFormat
import android.media.MediaMuxer
import java.io.File
import java.io.IOException
import java.io.RandomAccessFile

/**
 * 16-bit PCM WAV -> AAC-LC in an .m4a (MPEG-4) container, with the platform encoder
 * (MediaCodec "audio/mp4a-latm") and MediaMuxer. Nothing is bundled.
 */
object AacEncoder {
    const val BITRATE = 256_000

    fun encode(wav: File, out: File, progress: (Float) -> Unit, cancelled: () -> Boolean) {
        val info = WavFormat.read(wav) ?: throw IOException("not a wav")
        require(info.bits == 16 && info.format == WavFormat.FORMAT_PCM) { "16-bit PCM expected" }
        val fmt = MediaFormat.createAudioFormat(MediaFormat.MIMETYPE_AUDIO_AAC, info.sampleRate, info.channels).apply {
            setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC)
            setInteger(MediaFormat.KEY_BIT_RATE, BITRATE)
            setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, 16384)
        }
        val codec = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_AUDIO_AAC)
        out.delete()
        val muxer = MediaMuxer(out.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
        var muxStarted = false
        val raf = RandomAccessFile(wav, "r")
        try {
            codec.configure(fmt, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
            codec.start()
            raf.seek(info.dataOffset)
            val frameBytes = info.channels * 2
            val total = info.dataBytes
            var read = 0L
            var inputDone = false
            var track = -1
            val bi = MediaCodec.BufferInfo()
            val chunk = ByteArray(8192 / frameBytes * frameBytes)
            while (true) {
                if (cancelled()) throw IOException("cancelled")
                if (!inputDone) {
                    val ii = codec.dequeueInputBuffer(10_000)
                    if (ii >= 0) {
                        val buf = codec.getInputBuffer(ii)!!
                        buf.clear()
                        val want = minOf(minOf(chunk.size, buf.remaining() / frameBytes * frameBytes).toLong(), total - read).toInt()
                        val pts = (read / frameBytes) * 1_000_000L / info.sampleRate
                        if (want <= 0) {
                            codec.queueInputBuffer(ii, 0, 0, pts, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                            inputDone = true
                        } else {
                            raf.readFully(chunk, 0, want)
                            buf.put(chunk, 0, want)
                            codec.queueInputBuffer(ii, 0, want, pts, 0)
                            read += want
                            progress(read.toFloat() / total.coerceAtLeast(1))
                        }
                    }
                }
                val oi = codec.dequeueOutputBuffer(bi, 10_000)
                if (oi == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                    track = muxer.addTrack(codec.outputFormat)
                    muxer.start(); muxStarted = true
                } else if (oi >= 0) {
                    val buf = codec.getOutputBuffer(oi)!!
                    if (bi.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG != 0) bi.size = 0
                    if (bi.size > 0 && muxStarted) {
                        buf.position(bi.offset); buf.limit(bi.offset + bi.size)
                        muxer.writeSampleData(track, buf, bi)
                    }
                    codec.releaseOutputBuffer(oi, false)
                    if (bi.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) break
                }
            }
        } catch (e: Exception) {
            runCatching { raf.close() }
            runCatching { codec.stop() }; codec.release()
            runCatching { if (muxStarted) muxer.stop() }; runCatching { muxer.release() }
            out.delete()
            throw if (e is IOException) e else IOException(e)
        }
        raf.close()
        runCatching { codec.stop() }; codec.release()
        muxer.stop(); muxer.release()
    }

    /** Duration of an encoded file, read back with MediaExtractor (what other apps will see). */
    fun durationSeconds(file: File): Double = runCatching {
        val ex = android.media.MediaExtractor()
        try {
            ex.setDataSource(file.absolutePath)
            val f = ex.getTrackFormat(0)
            if (f.containsKey(MediaFormat.KEY_DURATION)) f.getLong(MediaFormat.KEY_DURATION) / 1e6 else -1.0
        } finally { ex.release() }
    }.getOrDefault(-1.0)
}
