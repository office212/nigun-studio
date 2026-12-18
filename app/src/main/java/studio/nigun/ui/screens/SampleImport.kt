package studio.nigun.ui.screens

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import studio.nigun.R
import studio.nigun.StudioViewModel
import studio.nigun.export.AudioImport
import studio.nigun.model.Track
import studio.nigun.model.TrackType
import studio.nigun.ui.components.Glyph
import studio.nigun.ui.components.StudioButton
import studio.nigun.ui.theme.C

/** Imports any audio file the phone can decode (WAV, MP3, AAC, FLAC, OGG…) into the project. */
@Composable
fun rememberAudioImporter(vm: StudioViewModel, onDone: (rel: String, frames: Long, name: String) -> Unit): Pair<() -> Unit, Boolean> {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        val p = vm.project.value ?: return@rememberLauncherForActivityResult
        if (uri == null) return@rememberLauncherForActivityResult
        busy = true
        scope.launch {
            val rel = "audio/import-${System.currentTimeMillis()}.wav"
            val out = File(vm.repo.dir(p.id), rel).also { it.parentFile?.mkdirs() }
            val frames = withContext(Dispatchers.IO) { runCatching { AudioImport.decodeToWav(ctx, uri, out) }.getOrDefault(-1L) }
            busy = false
            if (frames <= 0) { out.delete(); vm.toast(R.string.msg_record_failed); return@launch }
            // the engine resamples to 48 kHz on load; frames in the project are at 48 kHz
            vm.audio.flush()
            val name = uri.lastPathSegment?.substringAfterLast('/') ?: "audio"
            onDone(rel, frames, name)
        }
    }
    return Pair({ launcher.launch(arrayOf("audio/*")) }, busy)
}

@Composable
fun SampleImport(vm: StudioViewModel, track: Track) {
    val (open, busy) = rememberAudioImporter(vm) { rel, frames, name -> vm.assignImported(track.id, rel, frames, name) }
    if (busy) CircularProgressIndicator(color = C.brass)
    else StudioButton(glyph = Glyph.FOLDER, label = stringResource(R.string.import_audio)) { open() }
}

/** Import into an audio track at the playhead. */
@Composable
fun AudioTrackImport(vm: StudioViewModel, track: Track) {
    if (track.type != TrackType.AUDIO) return
    val (open, busy) = rememberAudioImporter(vm) { rel, frames, name -> vm.importAudioClip(track.id, rel, frames, name) }
    if (busy) CircularProgressIndicator(color = C.brass)
    else StudioButton(glyph = Glyph.FOLDER, label = stringResource(R.string.import_audio)) { open() }
}
