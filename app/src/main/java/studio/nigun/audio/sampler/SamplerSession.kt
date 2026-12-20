package studio.nigun.audio.sampler

import java.io.File
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import studio.nigun.export.WavFormat

/** Reads a WAV (16/24-bit PCM or 32-bit float, any channels) as mono float at its own rate. */
object WavMono {
    fun read(f: File): Pair<FloatArray, Int> {
        val info = WavFormat.read(f) ?: error("not a WAV file")
        val frameBytes = info.channels * info.bits / 8
        require(frameBytes > 0) { "bad WAV" }
        val frames = info.frames.toInt()
        val out = FloatArray(frames)
        RandomAccessFile(f, "r").use { r ->
            r.seek(info.dataOffset)
            val chunk = ByteArray(frameBytes * 8192)
            var done = 0
            while (done < frames) {
                val n = minOf(8192, frames - done)
                r.readFully(chunk, 0, n * frameBytes)
                val bb = ByteBuffer.wrap(chunk, 0, n * frameBytes).order(ByteOrder.LITTLE_ENDIAN)
                for (i in 0 until n) {
                    var acc = 0f
                    repeat(info.channels) {
                        acc += when {
                            info.format == WavFormat.FORMAT_FLOAT && info.bits == 32 -> bb.float
                            info.bits == 16 -> bb.short / 32768f
                            info.bits == 24 -> { val lo = bb.get().toInt() and 0xFF; val mid = bb.get().toInt() and 0xFF; val hi = bb.get().toInt(); ((hi shl 16) or (mid shl 8) or lo) / 8388608f }
                            info.bits == 32 -> bb.int / 2147483648f
                            else -> (bb.get().toInt() and 0xFF) / 128f - 1f
                        }
                    }
                    out[done + i] = acc / info.channels
                }
                done += n
            }
        }
        return out to info.sampleRate
    }

    /** Writes mono 16-bit PCM (for tests and the demo files). */
    fun write(f: File, x: FloatArray, rate: Int) {
        val bb = ByteBuffer.allocate(x.size * 2).order(ByteOrder.LITTLE_ENDIAN)
        for (v in x) bb.putShort((v.coerceIn(-1f, 1f) * 32767f).toInt().toShort())
        f.parentFile?.mkdirs()
        f.outputStream().use { it.write(WavFormat.header(rate, 1, 16, x.size * 2L)); it.write(bb.array()) }
    }
}

/**
 * One "Build an instrument" session: the takes (recorded with the microphone or imported, both arrive as a
 * WAV file in [workDir]), the guided plan of notes to play, and the build. No UI and no audio device here:
 * the screen (ui/sampler) records or imports into [newTakeFile] and calls [addTake]; tests do the same with a
 * file.
 */
class SamplerSession(val workDir: File) {
    data class TakeRef(val file: File, val prompt: Int?, val dynamic: Int?, val source: String, val seconds: Double)

    var mode: InstrumentBuilder.Mode = InstrumentBuilder.Mode.ONE_NOTE_PER_TAKE
    /** guided: (note, dynamic 0 soft .. 2 loud) to play, in order */
    var plan: List<Pair<Int, Int>> = emptyList()
        private set
    var dynamics: Int = 1
        private set
    private val _takes = MutableStateFlow<List<TakeRef>>(emptyList())
    val takes: StateFlow<List<TakeRef>> = _takes
    private var counter = 0

    init { workDir.mkdirs() }

    fun setPlan(low: Int, high: Int, step: Int, dynamics: Int) {
        this.dynamics = dynamics.coerceIn(1, 3)
        plan = InstrumentBuilder.plan(minOf(low, high), maxOf(low, high), step, this.dynamics)
    }

    /** The next note the guided flow asks for (the first one without a take), or null when all are done. */
    fun nextPrompt(): Pair<Int, Int>? = plan.firstOrNull { p -> _takes.value.none { it.prompt == p.first && it.dynamic == p.second } }
    fun promptIndex(): Int = nextPrompt()?.let { plan.indexOf(it) } ?: plan.size

    fun newTakeFile(): File = File(workDir, "take-${System.currentTimeMillis()}-${counter++}.wav")

    /** Adds a recorded or imported take (guided: for [prompt], default the next prompt). */
    fun addTake(file: File, source: String, prompt: Pair<Int, Int>? = if (mode == InstrumentBuilder.Mode.ONE_NOTE_PER_TAKE) nextPrompt() else null): TakeRef {
        val info = WavFormat.read(file)
        val t = TakeRef(file, prompt?.first, prompt?.second, source, info?.seconds ?: 0.0)
        // a new take for a prompt replaces the earlier one ("again")
        _takes.value = _takes.value.filter { prompt == null || !(it.prompt == prompt.first && it.dynamic == prompt.second) } + t
        return t
    }

    fun remove(t: TakeRef) { _takes.value = _takes.value - t; t.file.delete() }

    fun load(t: TakeRef): InstrumentBuilder.Take {
        val (x, rate) = WavMono.read(t.file)
        return InstrumentBuilder.Take(x, rate, t.prompt, if (dynamics > 1) t.dynamic else null, t.file.name)
    }

    fun build(character: InstrumentBuilder.Character = InstrumentBuilder.Character.AUTO): InstrumentBuilder.Result =
        InstrumentBuilder.build(_takes.value.map { load(it) }, InstrumentBuilder.Options(mode, character))

    fun clear() { _takes.value.forEach { it.file.delete() }; _takes.value = emptyList() }
}
