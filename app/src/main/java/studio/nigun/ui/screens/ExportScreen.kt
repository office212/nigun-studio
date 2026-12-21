package studio.nigun.ui.screens

import android.app.Activity
import android.content.Intent
import android.os.Build
import android.text.format.Formatter
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import studio.nigun.R
import studio.nigun.StudioViewModel
import studio.nigun.export.ExportKind
import studio.nigun.export.ExportOptions
import studio.nigun.export.ExportRange
import studio.nigun.export.ExportResult
import studio.nigun.export.ExportState
import studio.nigun.export.Exporter
import studio.nigun.ui.components.*
import studio.nigun.ui.theme.C
import studio.nigun.ui.theme.NumberStyle

internal fun fmtDuration(sec: Double): String {
    if (sec < 0) return "—"
    val m = (sec / 60).toInt()
    val s = sec - m * 60
    return String.format("%d:%04.1f", m, s)
}

@Composable
fun ExportScreen(vm: StudioViewModel) {
    val project by vm.project.collectAsState()
    val p = project ?: return
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val state by Exporter.state.collectAsState()
    var kind by rememberSaveable { mutableStateOf(ExportKind.WAV) }
    var range by rememberSaveable { mutableStateOf(ExportRange.SONG) }
    var bits by rememberSaveable { mutableIntStateOf(24) }
    var tail by rememberSaveable { mutableStateOf(true) }
    var note by remember { mutableStateOf<String?>(null) }
    var importing by remember { mutableStateOf(false) }

    val result = (state as? ExportState.Done)?.result
    val saveAs = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
        val uri = r.data?.data
        val res = result
        if (r.resultCode == Activity.RESULT_OK && uri != null && res != null) scope.launch {
            note = runCatching { withContext(Dispatchers.IO) { Exporter.writeTo(ctx, uri, res) } }
                .fold({ ctx.getString(R.string.ex_saved_as) }, { ctx.getString(R.string.ex_failed, it.message ?: "") })
        }
    }
    val openProject = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            importing = true
            scope.launch {
                val r = runCatching { withContext(Dispatchers.IO) { Exporter.importPackage(ctx, uri, vm.repo) } }
                importing = false
                r.onSuccess { vm.importedProject(it) }.onFailure { note = ctx.getString(R.string.ex_import_failed, it.message ?: "") }
            }
        }
    }

    Column(Modifier.fillMaxSize()) {
        MxHeader(vm, stringResource(R.string.more_export))
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            MxCard(stringResource(R.string.ex_what)) {
                KindRow(ExportKind.WAV, kind, R.string.ex_kind_wav, R.string.ex_kind_wav_desc) { kind = it }
                KindRow(ExportKind.AAC, kind, R.string.ex_kind_aac, R.string.ex_kind_aac_desc) { kind = it }
                KindRow(ExportKind.STEMS, kind, R.string.ex_kind_stems, R.string.ex_kind_stems_desc) { kind = it }
                KindRow(ExportKind.MIDI, kind, R.string.ex_kind_midi, R.string.ex_kind_midi_desc) { kind = it }
                KindRow(ExportKind.PROJECT, kind, R.string.ex_kind_project, R.string.ex_kind_project_desc) { kind = it }
                Text(stringResource(R.string.ex_no_mp3), color = C.text2, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 6.dp))
            }
            if (kind.audio) MxCard(stringResource(R.string.ex_options)) {
                val song = Exporter.range(p, ExportRange.SONG)
                val loopOk = p.loopEnd > p.loopStart
                Text(stringResource(R.string.ex_range), color = C.text2, style = MaterialTheme.typography.labelMedium)
                Segmented(
                    listOf(ExportRange.SONG to stringResource(R.string.ex_range_song, fmtDuration(p.ticksToSeconds(song.last + 1))),
                        ExportRange.LOOP to stringResource(R.string.ex_range_loop, fmtDuration(p.ticksToSeconds(p.loopEnd - p.loopStart)))),
                    if (loopOk) range else ExportRange.SONG, Modifier.fillMaxWidth(),
                ) { if (it == ExportRange.SONG || loopOk) range = it }
                if (kind != ExportKind.AAC) {
                    Spacer(Modifier.height(8.dp))
                    Text(stringResource(R.string.ex_bit_depth), color = C.text2, style = MaterialTheme.typography.labelMedium)
                    Segmented(listOf(24 to stringResource(R.string.ex_24bit), 16 to stringResource(R.string.ex_16bit)), bits, Modifier.fillMaxWidth()) { bits = it }
                }
                ToggleRow(stringResource(R.string.ex_tail), tail, sub = stringResource(R.string.ex_tail_sub)) { tail = it }
                if (kind == ExportKind.STEMS) {
                    val n = Exporter.audibleTracks(p).size
                    Text(stringResource(R.string.ex_stems_count, n), color = if (n == 0) C.warn else C.text2, style = MaterialTheme.typography.bodySmall)
                }
            }

            // ---- action / progress
            when (val s = state) {
                is ExportState.Running -> MxCard(stringResource(R.string.ex_rendering)) {
                    val total = ((s.stage + s.progress) / s.stages).coerceIn(0f, 1f)
                    LinearProgressIndicator(progress = { total }, Modifier.fillMaxWidth().height(10.dp).clip(RoundedCornerShape(5.dp)),
                        color = C.brass, trackColor = C.surface3)
                    Row(Modifier.fillMaxWidth().padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(String.format("%d%%", (total * 100).toInt()), Modifier.weight(1f), color = C.text, style = NumberStyle.copy(fontSize = 16.sp))
                        StudioButton(glyph = Glyph.CLOSE, label = stringResource(R.string.cancel)) { Exporter.cancel() }
                    }
                }
                else -> StudioButton(Modifier.fillMaxWidth().height(56.dp), glyph = Glyph.SHARE, label = stringResource(R.string.ex_export_button),
                    active = true, enabled = !(kind == ExportKind.STEMS && Exporter.audibleTracks(p).isEmpty())) {
                    note = null
                    Exporter.start(ctx, p, vm.dir, { vm.audio.flush() }, ExportOptions(kind, range, bits, tail))
                }
            }
            when (val s = state) {
                is ExportState.Failed -> Text(stringResource(R.string.ex_failed, s.message), color = C.record, style = MaterialTheme.typography.bodyMedium)
                is ExportState.Cancelled -> Text(stringResource(R.string.ex_cancelled), color = C.text2, style = MaterialTheme.typography.bodyMedium)
                else -> {}
            }
            if (result != null) ResultCard(result,
                onSaveAs = {
                    saveAs.launch(Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE)
                        .setType(Exporter.saveAsMime(result)).putExtra(Intent.EXTRA_TITLE, Exporter.saveAsName(result)))
                },
                onShare = { runCatching { ctx.startActivity(Exporter.shareIntent(ctx, result)) } },
            )
            note?.let { Text(it, color = C.text, style = MaterialTheme.typography.bodyMedium) }

            MxCard(stringResource(R.string.ex_import)) {
                Text(stringResource(R.string.ex_import_desc), color = C.text2, style = MaterialTheme.typography.bodySmall)
                Spacer(Modifier.height(6.dp))
                StudioButton(Modifier.fillMaxWidth(), glyph = Glyph.FOLDER, label = stringResource(if (importing) R.string.processing else R.string.import_project),
                    enabled = !importing) { openProject.launch(arrayOf("*/*")) }
            }
        }
    }
}

@Composable
private fun KindRow(k: ExportKind, sel: ExportKind, title: Int, desc: Int, onSelect: (ExportKind) -> Unit) {
    val on = k == sel
    Row(
        Modifier.fillMaxWidth().heightIn(min = 56.dp).clip(studio.nigun.ui.theme.Shapes.medium).background(if (on) C.surface3 else C.surface)
            .clickable(role = Role.RadioButton) { onSelect(k) }.semantics { selected = on }.padding(horizontal = 10.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(20.dp).clip(RoundedCornerShape(50)).background(if (on) C.brass else C.outline), contentAlignment = Alignment.Center) {
            Box(Modifier.size(8.dp).clip(RoundedCornerShape(50)).background(if (on) C.onBrass else C.surface))
        }
        Column(Modifier.weight(1f).padding(start = 12.dp)) {
            Text(stringResource(title), color = C.text, style = MaterialTheme.typography.bodyLarge)
            Text(stringResource(desc), color = C.text2, style = MaterialTheme.typography.bodySmall)
        }
    }
    Spacer(Modifier.height(4.dp))
}

@Composable
private fun ResultCard(r: ExportResult, onSaveAs: () -> Unit, onShare: () -> Unit) {
    val ctx = LocalContext.current
    MxCard(stringResource(R.string.ex_done)) {
        val name = if (r.files.size == 1) r.files.first().name else stringResource(R.string.ex_n_files, r.files.size)
        MxReadout(stringResource(R.string.ex_file), name)
        Row(Modifier.fillMaxWidth()) {
            if (r.seconds >= 0) MxReadout(stringResource(R.string.ex_duration), fmtDuration(r.seconds), Modifier.weight(1f))
            MxReadout(stringResource(R.string.ex_size), Formatter.formatShortFileSize(ctx, r.bytes), Modifier.weight(1f))
        }
        Text(
            if (r.savedTo != null) stringResource(R.string.ex_saved_to, r.savedTo) else stringResource(R.string.ex_not_saved_old_android),
            color = if (r.savedTo != null) C.sage else C.warn, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(vertical = 6.dp),
        )
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            StudioButton(Modifier.weight(1f), glyph = Glyph.FOLDER, label = stringResource(R.string.ex_save_as), active = Build.VERSION.SDK_INT < 29, onClick = onSaveAs)
            StudioButton(Modifier.weight(1f), glyph = Glyph.SHARE, label = stringResource(R.string.ex_share), onClick = onShare)
        }
        if (r.files.size > 1) Text(stringResource(R.string.ex_stems_save_as_zip), color = C.text2, style = MaterialTheme.typography.bodySmall,
            modifier = Modifier.padding(top = 4.dp))
    }
}
