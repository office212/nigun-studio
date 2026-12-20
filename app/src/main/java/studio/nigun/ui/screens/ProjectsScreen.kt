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
                Row(
                    Modifier.fillMaxWidth().panel().clickable { vm.openProject(s.id) }.padding(start = 14.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(s.name, color = C.text, style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, false))
                            if (isCurrent) { Spacer(Modifier.width(8.dp)); Pill(stringResource(R.string.current), C.brass) }
                        }
                        Text(stringResource(R.string.project_meta, s.tracks, s.tempo, s.bars), color = C.text2, style = NumberStyle.copy(textDirection = androidx.compose.ui.text.style.TextDirection.Content))
                        Text(stringResource(R.string.edited_at, DateUtils.getRelativeTimeSpanString(s.modifiedAt).toString()), color = C.text2, style = MaterialTheme.typography.bodySmall)
                    }
                    if (isCurrent) StudioButton(glyph = Glyph.PEN, description = stringResource(R.string.rename)) { renaming = true }
                    StudioButton(glyph = Glyph.COPY, description = stringResource(R.string.duplicate)) { vm.duplicateProject(s.id) }
                    Spacer(Modifier.width(4.dp))
                    StudioButton(glyph = Glyph.TRASH, description = stringResource(R.string.delete)) { confirmDelete = s }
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
