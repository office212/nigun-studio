package studio.nigun.ui.screens

import android.text.format.DateUtils
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import studio.nigun.R
import studio.nigun.Screen
import studio.nigun.StudioViewModel
import studio.nigun.data.ProjectSummary
import studio.nigun.ui.components.*
import studio.nigun.ui.theme.C
import studio.nigun.ui.theme.NumberStyle

@Composable
fun ProjectsScreen(vm: StudioViewModel) {
    val list by vm.projects.collectAsState()
    val current by vm.project.collectAsState()
    var confirmDelete by remember { mutableStateOf<ProjectSummary?>(null) }
    var renaming by remember { mutableStateOf(false) }
    var history by remember { mutableStateOf<ProjectSummary?>(null) }
    val ctx = androidx.compose.ui.platform.LocalContext.current
    val backupAll = androidx.activity.compose.rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.CreateDocument("application/zip")) { uri ->
        if (uri != null) vm.backup({ ctx.contentResolver.openOutputStream(uri, "wt") })
    }
    val importBackup = androidx.activity.compose.rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) vm.importBackup({ ctx.contentResolver.openInputStream(uri) })
    }
    LaunchedEffect(Unit) { vm.saveNow(); vm.refreshProjects() }
    Column(Modifier.fillMaxSize()) {
        ScreenHeader(vm, stringResource(R.string.projects), showBack = current != null)
        Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            StudioButton(Modifier.weight(1f), glyph = Glyph.PLUS, label = stringResource(R.string.new_project)) { vm.newProject() }
            StudioButton(Modifier.weight(1f), glyph = Glyph.SPARK, label = stringResource(R.string.compose)) {
                if (current == null) vm.newDemo()
                vm.navigate(Screen.COMPOSE)
            }
        }
        Row(Modifier.fillMaxWidth().padding(12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            StudioButton(Modifier.weight(1f), label = stringResource(R.string.new_demo)) { vm.newDemo() }
            StudioButton(Modifier.weight(1f), glyph = Glyph.FOLDER, label = stringResource(R.string.import_project)) { vm.navigate(Screen.EXPORT) }
        }
        // backup of everything the player made (every project with its history, and the rest) as one .zip, and import of
        // such a file: its projects become new projects, nothing here is replaced
        Row(Modifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp, bottom = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            StudioButton(Modifier.weight(1f), glyph = Glyph.SHARE, label = stringResource(R.string.backup_all)) {
                backupAll.launch("nigun-backup-" + java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.ROOT).format(java.util.Date()) + ".zip")
            }
            StudioButton(Modifier.weight(1f), glyph = Glyph.FOLDER, label = stringResource(R.string.import_backup)) {
                importBackup.launch(arrayOf("application/zip", "application/octet-stream", "application/json", "*/*"))
            }
        }
        // demos to play over at once: one row on a wide screen, stacked on a phone held upright
        if (androidx.compose.ui.platform.LocalConfiguration.current.screenWidthDp >= 600)
            Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                StudioViewModel.DemoKind.entries.forEach { k -> StudioButton(Modifier.weight(1f), glyph = Glyph.PLAY, label = stringResource(k.nameRes)) { vm.newDemo(k) } }
            }
        else Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            StudioViewModel.DemoKind.entries.forEach { k -> StudioButton(Modifier.fillMaxWidth(), glyph = Glyph.PLAY, label = stringResource(k.nameRes)) { vm.newDemo(k) } }
        }
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(list, key = { it.id }) { s ->
                val isCurrent = s.id == current?.id
                // the name gets the whole width (four buttons beside it would cut it); details and buttons below
                Column(Modifier.fillMaxWidth().panel().clickable { vm.openProject(s.id) }.padding(start = 14.dp, end = 4.dp, top = 8.dp, bottom = 8.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(end = 10.dp)) {
                        Text(s.name, color = C.text, style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, false))
                        if (isCurrent) { Spacer(Modifier.width(8.dp)); Pill(stringResource(R.string.current), C.brass) }
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(stringResource(R.string.project_meta, s.tracks, s.tempo, s.bars), color = C.text2, style = NumberStyle.copy(textDirection = androidx.compose.ui.text.style.TextDirection.Content))
                            Text(stringResource(R.string.edited_at, DateUtils.getRelativeTimeSpanString(s.modifiedAt).toString()), color = C.text2, style = MaterialTheme.typography.bodySmall)
                        }
                        if (isCurrent) StudioButton(glyph = Glyph.PEN, description = stringResource(R.string.rename)) { renaming = true }
                        StudioButton(glyph = Glyph.UNDO, description = stringResource(R.string.versions)) { history = s }
                        StudioButton(glyph = Glyph.COPY, description = stringResource(R.string.duplicate)) { vm.duplicateProject(s.id) }
                        Spacer(Modifier.width(4.dp))
                        StudioButton(glyph = Glyph.TRASH, description = stringResource(R.string.delete)) { confirmDelete = s }
                    }
                }
            }
        }
    }
    confirmDelete?.let { s ->
        AlertDialog(
            onDismissRequest = { confirmDelete = null }, containerColor = C.surface2,
            text = { Text(stringResource(R.string.delete_confirm, s.name), color = C.text) },
            confirmButton = { TextButton(onClick = { vm.deleteProject(s.id); confirmDelete = null }) { Text(stringResource(R.string.delete), color = C.record) } },
            dismissButton = { TextButton(onClick = { confirmDelete = null }) { Text(stringResource(R.string.cancel), color = C.text) } },
        )
    }
    history?.let { s -> VersionsDialog(vm, s, isCurrent = s.id == current?.id) { history = null } }
    if (renaming) current?.let { p -> TextPrompt(stringResource(R.string.rename), p.name, { renaming = false }) { vm.renameProject(it); vm.refreshProjects() } }
}

@Composable
fun TextPrompt(title: String, initial: String, onDismiss: () -> Unit, onOk: (String) -> Unit) {
    var text by remember { mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = onDismiss, containerColor = C.surface2,
        title = { Text(title, color = C.text) },
        text = { OutlinedTextField(text, { text = it }, singleLine = true) },
        confirmButton = { TextButton(onClick = { onOk(text.trim()); onDismiss() }) { Text(stringResource(R.string.ok), color = C.brass) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel), color = C.text) } },
    )
}

/**
 * The version history of one project: every kept version with its date, why it was kept and what it held,
 * and Restore (the state it replaces is kept in the history too). Also: keep this version now, and back up
 * this project with its history as one .zip.
 */
@Composable
fun VersionsDialog(vm: StudioViewModel, s: ProjectSummary, isCurrent: Boolean, onDismiss: () -> Unit) {
    val versions by vm.versions.collectAsState()
    var confirm by remember { mutableStateOf<studio.nigun.data.ProjectHistory.Version?>(null) }
    val ctx = androidx.compose.ui.platform.LocalContext.current
    LaunchedEffect(s.id) { vm.loadVersions(s.id) }
    val backupOne = androidx.activity.compose.rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.CreateDocument("application/zip")) { uri ->
        if (uri != null) vm.backup({ ctx.contentResolver.openOutputStream(uri, "wt") }, onlyId = s.id)
    }
    fun date(t: Long) = DateUtils.formatDateTime(ctx, t, DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_SHOW_TIME or DateUtils.FORMAT_ABBREV_MONTH)
    AlertDialog(
        onDismissRequest = onDismiss, containerColor = C.surface2,
        title = { Text(stringResource(R.string.versions_title, s.name), color = C.text, maxLines = 2, overflow = TextOverflow.Ellipsis) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(stringResource(R.string.versions_policy), color = C.text2, style = MaterialTheme.typography.bodySmall)
                if (versions.isEmpty()) Text(stringResource(R.string.versions_empty), color = C.text2, style = MaterialTheme.typography.bodyMedium)
                LazyColumn(Modifier.heightIn(max = 380.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(versions, key = { it.file }) { v ->
                        Row(Modifier.fillMaxWidth().panel().padding(start = 10.dp, end = 4.dp, top = 6.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(date(v.time), color = C.text, style = MaterialTheme.typography.titleSmall)
                                Text(stringResource(reasonLabel(v.reason)), color = C.brass, style = MaterialTheme.typography.labelMedium)
                                Text(stringResource(R.string.version_meta, v.tracks, v.notes, v.audioClips, v.bars), color = C.text2,
                                    style = MaterialTheme.typography.bodySmall.copy(textDirection = androidx.compose.ui.text.style.TextDirection.Content))
                            }
                            TextButton(onClick = { confirm = v }) { Text(stringResource(R.string.version_restore), color = C.brass) }
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = { backupOne.launch(s.name.replace(Regex("[\\\\/:*?\"<>|]"), "_") + ".zip") }) { Text(stringResource(R.string.backup_project), color = C.brass) } },
        dismissButton = {
            Row {
                if (isCurrent) TextButton(onClick = { vm.keepVersion() }) { Text(stringResource(R.string.version_save_now), color = C.text) }
                TextButton(onClick = onDismiss) { Text(stringResource(R.string.ok), color = C.text) }
            }
        },
    )
    confirm?.let { v ->
        AlertDialog(
            onDismissRequest = { confirm = null }, containerColor = C.surface2,
            text = { Text(stringResource(R.string.version_restore_confirm, date(v.time)), color = C.text) },
            confirmButton = { TextButton(onClick = { vm.restoreVersion(s.id, v.file); confirm = null; onDismiss() }) { Text(stringResource(R.string.version_restore), color = C.brass) } },
            dismissButton = { TextButton(onClick = { confirm = null }) { Text(stringResource(R.string.cancel), color = C.text) } },
        )
    }
}

private fun reasonLabel(r: studio.nigun.data.ProjectHistory.Reason): Int = when (r) {
    studio.nigun.data.ProjectHistory.Reason.OPENED -> R.string.version_reason_opened
    studio.nigun.data.ProjectHistory.Reason.SESSION -> R.string.version_reason_session
    studio.nigun.data.ProjectHistory.Reason.BEFORE_CHANGE -> R.string.version_reason_before_change
    studio.nigun.data.ProjectHistory.Reason.HOURLY -> R.string.version_reason_hourly
    studio.nigun.data.ProjectHistory.Reason.BEFORE_RESTORE -> R.string.version_reason_before_restore
    studio.nigun.data.ProjectHistory.Reason.IMPORTED -> R.string.version_reason_imported
    studio.nigun.data.ProjectHistory.Reason.MANUAL -> R.string.version_reason_manual
}
