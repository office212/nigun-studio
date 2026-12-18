package studio.nigun.export

import android.content.Context
import android.media.AudioFormat
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.IOException

/**
 * Decodes any audio file the phone can play (WAV, MP3, AAC/M4A, FLAC, OGG/Opus...) to a WAV the
 * native engine loads. Uses the platform decoders (MediaExtractor + MediaCodec), so no codec
 * library is shipped. The file keeps its own sample rate; the engine's loader resamples to 48 kHz.
 * More than two channels are reduced to the first two.
 */
object AudioImport {
    /**
     * Decodes `uri` into `outFile`. Returns the number of frames written.
     * Throws IOException when the file has no audio track or cannot be decoded.
     * Blocking: call it from Dispatchers.IO. `cancelled` is polled between buffers.
     */
    @JvmStatic
    @JvmOverloads
    fun decodeToWav(context: Context, uri: Uri, outFile: File, cancelled: () -> Boolean = { false }): Long {
        val ex = MediaExtractor()
        try {
            ex.setDataSource(context, uri, null)
            val track = (0 until ex.trackCount).firstOrNull { ex.getTrackFormat(it).getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true }
                ?: throw IOException("no audio track")
            ex.selectTrack(track)
            val inFormat = ex.getTrackFormat(track)
            val mime = inFormat.getString(MediaFormat.KEY_MIME)!!
            val codec = MediaCodec.createDecoderByType(mime)
            try {
                codec.configure(inFormat, null, null, 0)
                codec.start()
                return drain(ex, codec, inFormat, outFile, cancelled)
            } finally {
                runCatching { codec.stop() }
                codec.release()
            }
        } finally {
            ex.release()
        }
    }

    private fun drain(ex: MediaExtractor, codec: MediaCodec, inFormat: MediaFormat, outFile: File, cancelled: () -> Boolean): Long {
        var rate = inFormat.getInteger(MediaFormat.KEY_SAMPLE_RATE)
        var channels = inFormat.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
        var float = false
        outFile.parentFile?.mkdirs()
        val out = BufferedOutputStream(FileOutputStream(outFile), 1 shl 16)
        var headerWritten = false
        var outCh = minOf(channels, 2)
        var frames = 0L
        var scratch = ByteArray(0)
        val info = MediaCodec.BufferInfo()
        var inputDone = false
        var outputDone = false
        try {
            while (!outputDone) {
                if (cancelled()) throw IOException("cancelled")
                if (!inputDone) {
                    val ii = codec.dequeueInputBuffer(10_000)
                    if (ii >= 0) {
                        val buf = codec.getInputBuffer(ii)!!
                        val n = ex.readSampleData(buf, 0)
                        if (n < 0) {
                            codec.queueInputBuffer(ii, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                            inputDone = true
                        } else {
                            codec.queueInputBuffer(ii, 0, n, ex.sampleTime, 0)
                            ex.advance()
                        }
                    }
                }
                val oi = codec.dequeueOutputBuffer(info, 10_000)
                when {
                    oi == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                        val f = codec.outputFormat
                        rate = f.getInteger(MediaFormat.KEY_SAMPLE_RATE)
                        channels = f.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
                        float = f.containsKey(MediaFormat.KEY_PCM_ENCODING) && f.getInteger(MediaFormat.KEY_PCM_ENCODING) == AudioFormat.ENCODING_PCM_FLOAT
                        outCh = minOf(channels, 2)
                    }
                    oi >= 0 -> {
                        if (info.size > 0) {
                            if (!headerWritten) {
                                out.write(WavFormat.header(rate, outCh, if (float) 32 else 16, 0))
                                headerWritten = true
                            }
                            val buf = codec.getOutputBuffer(oi)!!
                            buf.position(info.offset); buf.limit(info.offset + info.size)
                            val bps = if (float) 4 else 2
                            if (scratch.size < info.size) scratch = ByteArray(info.size)
                            buf.get(scratch, 0, info.size)
                            val n = info.size / (bps * channels)
                            if (channels == outCh) out.write(scratch, 0, n * bps * channels)
                            else for (i in 0 until n) out.write(scratch, i * bps * channels, bps * outCh)
                            frames += n
                        }
                        codec.releaseOutputBuffer(oi, false)
                        if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) outputDone = true
                    }
                }
            }
            if (!headerWritten) throw IOException("no audio decoded")
        } catch (e: Exception) {
            runCatching { out.close() }
            outFile.delete()
            throw if (e is IOException) e else IOException(e)
        }
        out.close()
        WavFormat.patchSizes(outFile)
        return frames
    }
}
