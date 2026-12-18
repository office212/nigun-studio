package studio.nigun.export

import android.content.ClipData
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.core.content.FileProvider
import java.io.File
import java.io.IOException
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import studio.nigun.audio.NativeEngine
import studio.nigun.audio.TrackParam
import studio.nigun.data.ProjectIo
import studio.nigun.data.ProjectRepository
import studio.nigun.model.Project
import studio.nigun.model.SnapshotEncoder
import studio.nigun.model.newId

enum class ExportKind(val ext: String, val mime: String, val audio: Boolean) {
    WAV("wav", "audio/x-wav", true),
    AAC("m4a", "audio/mp4", true),
    STEMS("zip", "application/zip", true),
    MIDI("mid", "audio/midi", false),
    PROJECT("nigun", "application/octet-stream", false),
}

enum class ExportRange { SONG, LOOP }

data class ExportOptions(val kind: ExportKind, val range: ExportRange = ExportRange.SONG, val bits: Int = 24, val tail: Boolean = true)

data class ExportResult(
    val kind: ExportKind,
    val baseName: String,
    val files: List<File>,
    /** measured from the written file (WAV header or the container), -1 when not applicable */
    val seconds: Double,
    val bytes: Long,
    /** where the automatic copy went (e.g. "Music/Nigun Studio"), null on Android 8-9 */
    val savedTo: String?,
)

sealed interface ExportState {
    data object Idle : ExportState
    data class Running(val kind: ExportKind, val progress: Float, val stage: Int, val stages: Int) : ExportState
    data class Done(val result: ExportResult) : ExportState
    data class Failed(val message: String) : ExportState
    data object Cancelled : ExportState
}

/**
 * Renders and packages exports. Lives outside the screen so leaving the Export screen does not
 * abandon a render half way; the state is a flow the screen observes.
 */
object Exporter {
    const val SHARED_FOLDER = "Nigun Studio"
    const val TAIL_SECONDS = 2.5f

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val _state = MutableStateFlow<ExportState>(ExportState.Idle)
    val state: StateFlow<ExportState> = _state
    @Volatile private var cancelled = false

    val running: Boolean get() = _state.value is ExportState.Running

    fun reset() { if (!running) _state.value = ExportState.Idle }

    fun cancel() {
        cancelled = true
        NativeEngine.nativeCancelRender()
    }

    fun exportDir(context: Context) = File(context.cacheDir, "exports").apply { mkdirs() }

    /** Tick range for a render. */
    fun range(p: Project, r: ExportRange): LongRange =
        if (r == ExportRange.LOOP && p.loopEnd > p.loopStart) p.loopStart until p.loopEnd else 0L until p.contentEnd()

    /** Tracks that are heard in the current mix (not muted; when something is soloed, only soloed ones). */
    fun audibleTracks(p: Project) = p.tracks.filter { t ->
        val anySolo = p.tracks.any { it.param(TrackParam.SOLO) > 0.5f }
        t.param(TrackParam.MUTE) < 0.5f && (!anySolo || t.param(TrackParam.SOLO) > 0.5f) && t.clips.isNotEmpty()
    }

    fun start(context: Context, project: Project, projectDir: File, flush: () -> Unit, opt: ExportOptions) {
        if (running) return
        cancelled = false
        val app = context.applicationContext
        _state.value = ExportState.Running(opt.kind, 0f, 0, 1)
        scope.launch {
            _state.value = try {
                flush()
                ExportState.Done(run(app, project, projectDir, opt))
            } catch (e: Exception) {
                if (cancelled) ExportState.Cancelled else ExportState.Failed(e.message ?: e.javaClass.simpleName)
            }
        }
    }

    private suspend fun run(context: Context, p: Project, projectDir: File, opt: ExportOptions): ExportResult {
        val dir = exportDir(context)
        dir.listFiles()?.forEach { it.deleteRecursively() }   // previous exports were already saved or shared
        val base = ExportNames.safe(p.name)
        val r = range(p, opt.range)
        val start = r.first; val end = r.last + 1
        val tail = if (opt.tail) TAIL_SECONDS else 0f
        val files = ArrayList<File>()
        var seconds = -1.0
        when (opt.kind) {
            ExportKind.WAV -> {
                val f = File(dir, "$base.wav")
                render(p, f, start, end, -1, true, tail, opt.bits, 0, 1)
                files += f
                seconds = WavFormat.read(f)?.seconds ?: -1.0
            }
            ExportKind.AAC -> {
                val tmp = File(dir, "render-for-aac.wav")
                render(p, tmp, start, end, -1, true, tail, 16, 0, 2)
                val f = File(dir, "$base.m4a")
                AacEncoder.encode(tmp, f, { _state.value = ExportState.Running(opt.kind, it, 1, 2) }, { cancelled })
                tmp.delete()
                files += f
                seconds = AacEncoder.durationSeconds(f)
            }
            ExportKind.STEMS -> {
                val tracks = audibleTracks(p)
                if (tracks.isEmpty()) throw IOException("no audible tracks")
                val sub = File(dir, "$base stems").apply { mkdirs() }
                val names = ExportNames.stems(tracks.map { it.name })
                tracks.forEachIndexed { i, t ->
                    val f = File(sub, names[i])
                    render(p, f, start, end, t.slot, false, tail, opt.bits, i, tracks.size)
                    files += f
                }
                seconds = WavFormat.read(files.first())?.seconds ?: -1.0
            }
            ExportKind.MIDI -> {
                val f = File(dir, "$base.mid")
                f.outputStream().use { ProjectIo.writeMidi(p, it) }
                files += f
                seconds = p.ticksToSeconds(p.contentEnd())
            }
            ExportKind.PROJECT -> {
                val f = File(dir, "$base.nigun")
                f.outputStream().use { ProjectIo.writePackage(p, projectDir, it) }
                files += f
            }
        }
        if (cancelled) throw IOException("cancelled")
        val savedTo = if (Build.VERSION.SDK_INT >= 29) {
            val sub = if (opt.kind == ExportKind.STEMS) "$base stems" else null
            var where: String? = null
            for (f in files) where = saveToShared(context, f, opt.kind, sub)
            where
        } else null
        return ExportResult(opt.kind, base, files, seconds, files.sumOf { it.length() }, savedTo)
    }

    private suspend fun render(p: Project, out: File, start: Long, end: Long, solo: Int, master: Boolean, tail: Float, bits: Int, stage: Int, stages: Int) {
        if (cancelled) throw IOException("cancelled")
        val bytes = SnapshotEncoder.encode(p)
        val poll = scope.launch {
            while (isActive) {
                _state.value = ExportState.Running((_state.value as? ExportState.Running)?.kind ?: ExportKind.WAV,
                    NativeEngine.nativeRenderProgress(), stage, stages)
                delay(50)
            }
        }
        val frames = try {
            NativeEngine.nativeRenderWav(bytes, out.absolutePath, start, end, solo, master, tail, bits)
        } finally { poll.cancel() }
        if (frames < 0) { out.delete(); throw IOException(if (cancelled) "cancelled" else "render failed") }
    }

    // ------------------------------------------------------------------ saving and sharing
    /** Copies into the shared Music (audio) or Download (other files) folder. API 29+. Returns the folder shown to the user. */
    private fun saveToShared(context: Context, f: File, kind: ExportKind, sub: String?): String? {
        if (Build.VERSION.SDK_INT < 29) return null
        val audio = kind.audio
        val mime = if (kind == ExportKind.STEMS) "audio/x-wav" else kind.mime
        val collection = if (audio) MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
            else MediaStore.Downloads.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
        val top = if (audio) Environment.DIRECTORY_MUSIC else Environment.DIRECTORY_DOWNLOADS
        val rel = "$top/$SHARED_FOLDER" + (sub?.let { "/" + ExportNames.safe(it) } ?: "")
        val r = context.contentResolver
        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, f.name)
            put(MediaStore.MediaColumns.MIME_TYPE, mime)
            put(MediaStore.MediaColumns.RELATIVE_PATH, rel)
            put(MediaStore.MediaColumns.IS_PENDING, 1)
        }
        val uri = r.insert(collection, values) ?: throw IOException("MediaStore refused $rel")
        try {
            r.openOutputStream(uri)?.use { o -> f.inputStream().use { it.copyTo(o) } } ?: throw IOException("cannot write")
            values.clear(); values.put(MediaStore.MediaColumns.IS_PENDING, 0)
            r.update(uri, values, null, null)
        } catch (e: Exception) {
            r.delete(uri, null, null); throw e
        }
        return rel
    }

    /** Suggested name for "Save as…". Stems are offered as one zip. */
    fun saveAsName(res: ExportResult): String = when (res.kind) {
        ExportKind.STEMS -> "${res.baseName} stems.zip"
        else -> res.files.first().name
    }
    fun saveAsMime(res: ExportResult): String = res.kind.mime

    /** Writes the result to a document the user picked (SAF CREATE_DOCUMENT). */
    fun writeTo(context: Context, uri: Uri, res: ExportResult) {
        context.contentResolver.openOutputStream(uri, "w")?.use { o ->
            if (res.kind == ExportKind.STEMS) {
                ZipOutputStream(o).use { zip ->
                    zip.setLevel(1)   // WAV barely compresses; keep it quick
                    for (f in res.files) { zip.putNextEntry(ZipEntry(f.name)); f.inputStream().use { it.copyTo(zip) }; zip.closeEntry() }
                }
            } else res.files.first().inputStream().use { it.copyTo(o) }
        } ?: throw IOException("cannot open destination")
    }

    /** System share sheet (Quick Share, messaging, Drive... whatever the phone offers). */
    fun shareIntent(context: Context, res: ExportResult): Intent {
        val auth = context.packageName + ".files"
        val uris = res.files.map { FileProvider.getUriForFile(context, auth, it) }
        val mime = if (res.kind == ExportKind.STEMS) "audio/x-wav" else res.kind.mime
        val send = if (uris.size == 1) Intent(Intent.ACTION_SEND).apply { putExtra(Intent.EXTRA_STREAM, uris[0]) }
        else Intent(Intent.ACTION_SEND_MULTIPLE).apply { putParcelableArrayListExtra(Intent.EXTRA_STREAM, ArrayList(uris)) }
        send.type = mime
        send.clipData = ClipData.newRawUri(res.baseName, uris[0]).apply { uris.drop(1).forEach { addItem(ClipData.Item(it)) } }
        send.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        return Intent.createChooser(send, null)
    }

    // ------------------------------------------------------------------ import
    /** Reads a .nigun package into a new project folder with a fresh id and saves it. */
    fun importPackage(context: Context, uri: Uri, repo: ProjectRepository): Project {
        val id = newId()
        val dir = repo.dir(id)
        try {
            val p = context.contentResolver.openInputStream(uri)?.use { ProjectIo.readPackage(it, dir) } ?: throw IOException("cannot open")
            val now = System.currentTimeMillis()
            val imported = p.copy(id = id, modifiedAt = now, playhead = 0)
            repo.save(imported)
            return imported
        } catch (e: Exception) {
            dir.deleteRecursively()
            throw e
        }
    }
}
