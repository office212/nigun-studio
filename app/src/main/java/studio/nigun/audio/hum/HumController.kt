package studio.nigun.audio.hum

import android.content.Context
import android.net.Uri
import androidx.lifecycle.viewModelScope
import java.io.File
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import studio.nigun.R
import studio.nigun.StudioViewModel
import studio.nigun.audio.NativeEngine
import studio.nigun.export.AudioImport
import studio.nigun.model.ScaleType

enum class HumPhase { IDLE, COUNT_IN, RECORDING, ANALYZING, READY, FAILED }

/** Everything the "hum a song" screen shows; the detection and every choice the player made on top of it. */
data class HumState(
    val phase: HumPhase = HumPhase.IDLE,
    /** input level while recording, 0..1 (peak) */
    val level: Float = 0f,
    val seconds: Float = 0f,
    /** count-in beat (1..4) while counting in */
    val countBeat: Int = 0,
    val countIn: Boolean = true,
    /** the take being analysed (a WAV in the app's cache) and what it was ("mic" or the imported file's name) */
    val takePath: String? = null,
    val source: String = "",
    val track: PitchTrack? = null,
    /** the sung notes (pitches with the singer's drift taken off) */
    val notes: List<HumNote> = emptyList(),
    val tempo: TempoEstimate? = null,
    /** scales and maqamat ranked by fit; [scale]/[root] start as the first and the player may change them */
    val ranks: List<ScaleFit> = emptyList(),
    val scale: ScaleType = ScaleType.MAJOR,
    val root: Int = 0,
    val bpm: Int = 100,
    val beatsPerBar: Int = 4,
    val quantize: Boolean = true,
    val transpose: Int = 0,
    val flavor: HumFlavor = HumFlavor.HASIDIC,
    val styleId: String = "hasidic.wedding",
    val melodyPresetId: String = "klezmer.clarinet",
    val repeats: Int = 2,
    val transcription: Transcription? = null,
    /** the project built from it (opened in the studio) */
    val builtId: String? = null,
    val analysisMs: Long = 0,
    val error: String? = null,
) {
    /** the fit the player has now (the detected one, or the one they chose) */
    val fit: ScaleFit? get() = ranks.firstOrNull { it.scale == scale && it.root == root }
        ?: ranks.firstOrNull()?.let { ScaleFit(scale, root, it.offsetCents, 0f, 0f) }
}

/**
 * The "hum a song" flow: record (or import) a hummed or sung melody, track its pitch, find the notes, tempo
 * and maqam, let the player correct them, then build a song around it (HumSong) and open it in the studio.
 * Recording uses the engine's own input path (the same as the sampler: Oboe input -> WAV); an imported file
 * goes through the same analysis as a recorded take.
 */
class HumController(private val vm: StudioViewModel) {
    private val _state = MutableStateFlow(HumState())
    val state: StateFlow<HumState> = _state
    private var meterJob: Job? = null
    private val ctx: Context get() = vm.getApplication()
    private fun takeDir() = File(ctx.cacheDir, "hum").apply { mkdirs() }

    fun setCountIn(on: Boolean) = _state.update { it.copy(countIn = on) }

    /** Count-in (four beats at the last tempo, shown on screen), then record from the microphone. */
    fun startRecording() {
        if (_state.value.phase == HumPhase.RECORDING || _state.value.phase == HumPhase.COUNT_IN) return
        vm.previewNotes(null)
        if (!vm.audio.isRunning) vm.audio.start()
        vm.audio.setInputEnabled(true)
        meterJob?.cancel()
        meterJob = vm.viewModelScope.launch {
            if (_state.value.countIn) {
                val beatMs = (60000.0 / _state.value.bpm.coerceIn(60, 160)).toLong()
                for (b in 1..4) { _state.update { it.copy(phase = HumPhase.COUNT_IN, countBeat = b, error = null) }; delay(beatMs) }
            }
            val f = File(takeDir(), "take-${System.currentTimeMillis()}.wav")
            if (!NativeEngine.nativeStartRecording(f.absolutePath, -1e18)) {
                _state.update { it.copy(phase = HumPhase.FAILED, error = "record") }; vm.toast(R.string.msg_record_failed); return@launch
            }
            _state.update { it.copy(phase = HumPhase.RECORDING, takePath = f.absolutePath, source = "mic", seconds = 0f, level = 0f, countBeat = 0) }
            val t0 = System.currentTimeMillis()
            while (isActive && _state.value.phase == HumPhase.RECORDING) {
                val peak = NativeEngine.nativeInputPeak()
                _state.update { it.copy(level = peak.coerceIn(0f, 1f), seconds = (System.currentTimeMillis() - t0) / 1000f) }
                delay(50)
            }
        }
    }

    /** Stops the take and analyses it. */
    fun stopRecording() {
        val st = _state.value
        if (st.phase == HumPhase.COUNT_IN) { meterJob?.cancel(); _state.update { it.copy(phase = HumPhase.IDLE, countBeat = 0) }; return }
        if (st.phase != HumPhase.RECORDING) return
        _state.update { it.copy(phase = HumPhase.ANALYZING) }
        val res = NativeEngine.nativeStopRecording()
        if (!vm.prefs.monitoring) vm.audio.setInputEnabled(false)
        meterJob?.cancel()
        val path = st.takePath ?: return
        if (res[0] < 4800) { _state.update { it.copy(phase = HumPhase.FAILED, error = "short") }; vm.toast(R.string.msg_recording_too_short); return }
        vm.viewModelScope.launch { analyzeInBackground(path, "mic") }
    }

    /**
     * An audio file as the hum (WAV, MP3, M4A, anything the phone decodes): a WAV is copied as it is,
     * anything else decoded by the platform (export/AudioImport), then analysed like a recorded take.
     */
    fun importUri(uri: Uri, name: String = uri.lastPathSegment?.substringAfterLast('/') ?: "audio") {
        _state.update { it.copy(phase = HumPhase.ANALYZING, error = null) }
        vm.viewModelScope.launch {
            val out = File(takeDir(), "import-${System.currentTimeMillis()}.wav")
            val ok = withContext(Dispatchers.IO) { runCatching { importToWav(ctx, uri, out) }.isSuccess }
            if (!ok) { _state.update { it.copy(phase = HumPhase.FAILED, error = "import") }; vm.toast(R.string.msg_record_failed); return@launch }
            analyzeInBackground(out.absolutePath, name)
        }
    }

    private suspend fun analyzeInBackground(path: String, source: String) {
        val r = withContext(Dispatchers.Default) { runCatching { analyze(path, source) } }
        r.onFailure { e -> _state.update { it.copy(phase = HumPhase.FAILED, error = e.message) } }
    }

    /**
     * Pitch track -> notes -> tempo -> maqam/scale (with drift) -> style -> the melody on the grid. Blocking
     * (the screen calls it off the main thread; tests call it directly). Throws when nothing was sung.
     */
    fun analyze(path: String, source: String = "file"): HumState {
        val t0 = System.nanoTime()
        val track = PitchTrack.fromNative(NativeEngine.nativeTrackPitchFile(path, 0.01f)) ?: throw IOException("unreadable audio")
        val raw = NoteSegmenter.segment(track)
        if (raw.size < 2) throw IOException("no melody")
        val tempo = TempoTracker.estimate(raw)
        val (notes, ranks) = ScaleDetector.rankWithDrift(raw)
        val best = ranks.first()
        val flavor = HumSong.flavorFor(best.scale)
        val bpm = Math.round(tempo.bpm)
        val scale = HumSong.scaleFor(best.scale, flavor)
        val styleId = HumSong.defaultStyle(flavor, scale, tempo.bpm, 4)
        val ms = (System.nanoTime() - t0) / 1_000_000
        val st = _state.value.copy(phase = HumPhase.READY, takePath = path, source = source, track = track, notes = notes, tempo = tempo,
            ranks = ranks, scale = scale, root = best.root, bpm = bpm, flavor = flavor, styleId = styleId,
            beatsPerBar = studio.nigun.arranger.StyleLibrary.byId(styleId)?.beatsPerBar ?: 4,
            melodyPresetId = HumSong.melodyPresetFor(flavor), transpose = 0, builtId = null, analysisMs = ms, error = null)
        val done = retranscribe(st)
        _state.value = done
        return done
    }

    private fun retranscribe(s: HumState): HumState {
        val fit = s.fit ?: return s
        val tempo = (s.tempo ?: TempoEstimate(s.bpm.toFloat(), 0.0, 0f)).copy(bpm = s.bpm.toFloat())
        // a scale the player chose snaps to its own degrees with the singer's reference the detection found
        val tr = Transcriber.transcribe(s.notes, tempo, fit, HumOptions(quantize = s.quantize, transpose = s.transpose, beatsPerBar = s.beatsPerBar))
        return s.copy(transcription = tr, builtId = null)
    }

    private fun edit(f: (HumState) -> HumState) { _state.value = retranscribe(f(_state.value)) }

    /** The player's maqam / scale (its name in the chosen tradition) and tonic. */
    fun setScale(scale: ScaleType, root: Int) = edit { s ->
        // a scale outside the ranking gets a fit of its own so the notes snap to its degrees
        val ranks = if (s.ranks.any { it.scale == scale && it.root == root }) s.ranks
        else s.ranks + ScaleDetector.rank(s.notes, listOf(scale to 1f)).first { it.root == Math.floorMod(root, 12) }
        val flavorStyles = HumSong.styles(s.flavor, scale)
        s.copy(scale = scale, root = Math.floorMod(root, 12), ranks = ranks, styleId = if (s.styleId in flavorStyles) s.styleId else HumSong.defaultStyle(s.flavor, scale, s.bpm.toFloat(), s.beatsPerBar))
    }
    fun setTempo(bpm: Int) = edit { it.copy(bpm = bpm.coerceIn(40, 220)) }
    fun setQuantize(on: Boolean) = edit { it.copy(quantize = on) }
    fun setTranspose(semis: Int) = edit { it.copy(transpose = semis.coerceIn(-12, 12)) }
    fun setRepeats(n: Int) = _state.update { it.copy(repeats = n.coerceIn(1, 4), builtId = null) }
    fun setMelodyPreset(id: String) = _state.update { it.copy(melodyPresetId = id, builtId = null) }
    fun setFlavor(f: HumFlavor) = edit { s ->
        val sc = HumSong.scaleFor(s.scale, f)
        val ranks = if (s.ranks.any { it.scale == sc && it.root == s.root }) s.ranks else s.ranks + ScaleDetector.rank(s.notes, listOf(sc to 1f)).first { it.root == s.root }
        val style = HumSong.defaultStyle(f, sc, s.bpm.toFloat(), 4)
        s.copy(flavor = f, scale = sc, ranks = ranks, styleId = style, melodyPresetId = HumSong.melodyPresetFor(f),
            beatsPerBar = studio.nigun.arranger.StyleLibrary.byId(style)?.beatsPerBar ?: 4)
    }
    fun setStyle(id: String) = edit { s -> s.copy(styleId = id, beatsPerBar = studio.nigun.arranger.StyleLibrary.byId(id)?.beatsPerBar ?: s.beatsPerBar) }

    /** The edited melody alone, in the chosen maqam's tuning (quarter tones heard), on the melody sound. */
    fun listen(on: Boolean) {
        val s = _state.value
        val tr = s.transcription
        if (!on || tr == null) { vm.previewNotes(null); return }
        vm.previewNotes(tr.notes.map { it.note }, loop = false) { p -> p.copy(scale = s.scale, keyRoot = Math.floorMod(s.root + s.transpose, 12), tempo = s.bpm.toFloat(), customCents = null) }
    }

    /** Builds the song, saves it as a new project with the voice on a muted track, and opens it. Returns its id. */
    fun build(): String? {
        val s = _state.value
        val tr = s.transcription ?: return null
        vm.previewNotes(null)
        val he = vm.ui.value.hebrew
        val id = studio.nigun.model.newId()
        val voice = s.takePath?.let { File(it) }?.takeIf { it.exists() }
        var rel: String? = null; var frames = 0L
        if (voice != null) runCatching {
            val r = "audio/hum-${System.currentTimeMillis()}.wav"
            val dst = File(vm.repo.dir(id), r).also { it.parentFile?.mkdirs() }
            voice.copyTo(dst, overwrite = true)
            rel = r
            frames = framesAt48k(dst)
        }
        val styleName = studio.nigun.arranger.StyleLibrary.byId(s.styleId)?.let { if (he) it.nameHe else it.nameEn } ?: ""
        val name = vm.getApplication<android.app.Application>().getString(R.string.hum_song_name, styleName)
        val built = HumSong.build(HumSong.Request(tr, s.scale, Math.floorMod(s.root + s.transpose, 12), s.bpm, s.styleId, s.melodyPresetId, s.repeats, name, he,
            rel, frames, s.notes.firstOrNull()?.start ?: 0.0), projectId = id) ?: return null
        vm.repo.save(built.project); vm.refreshProjects(); vm.openProject(built.project.id)
        built.melodyTrackId?.let { vm.selectTrack(it) }
        _state.update { it.copy(builtId = built.project.id) }
        return built.project.id
    }

    fun reset() { vm.previewNotes(null); _state.value = HumState(countIn = _state.value.countIn) }

    companion object {
        /** A WAV is taken as it is (the engine reads every PCM and float WAV); anything else is decoded by the platform. */
        fun importToWav(ctx: Context, uri: Uri, out: File) {
            val head = ByteArray(12)
            val n = ctx.contentResolver.openInputStream(uri)?.use { it.read(head) } ?: throw IOException("cannot open")
            if (n == 12 && String(head, 0, 4, Charsets.US_ASCII) == "RIFF" && String(head, 8, 4, Charsets.US_ASCII) == "WAVE") {
                ctx.contentResolver.openInputStream(uri)?.use { i -> out.outputStream().use { o -> i.copyTo(o) } } ?: throw IOException("cannot open")
            } else if (AudioImport.decodeToWav(ctx, uri, out) <= 0) throw IOException("no audio")
        }

        /** frames at the engine's 48 kHz of a WAV (header rate and data size) */
        fun framesAt48k(f: File): Long = runCatching {
            val b = f.inputStream().use { s -> ByteArray(4096).also { s.read(it) } }
            val bb = java.nio.ByteBuffer.wrap(b).order(java.nio.ByteOrder.LITTLE_ENDIAN)
            var i = 12; var rate = 48000; var blockAlign = 4; var data = -1L
            while (i + 8 <= b.size) {
                val id = String(b, i, 4, Charsets.US_ASCII); val len = bb.getInt(i + 4).toLong() and 0xFFFFFFFFL
                if (id == "fmt ") { rate = bb.getInt(i + 12); blockAlign = bb.getShort(i + 20).toInt() }
                if (id == "data") { data = if (len == 0L || len == 0xFFFFFFFFL) f.length() - i - 8 else len; break }
                i += 8 + len.toInt() + (len.toInt() and 1)
            }
            if (data < 0 || blockAlign <= 0) 0L else data / blockAlign * 48000L / rate
        }.getOrDefault(0L)
    }
}
