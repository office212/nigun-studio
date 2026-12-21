package studio.nigun.ui.live

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import studio.nigun.R
import studio.nigun.StudioViewModel
import studio.nigun.data.SongTransition
import studio.nigun.ui.components.*
import studio.nigun.ui.screens.FlowRowCompat
import studio.nigun.ui.theme.C

/**
 * The evening's setlist: pick or make a setlist, the songs in order (drag the handle, or the arrows),
 * each song's name, notes and how the band goes into it, songs added from a scene or from what is set
 * now, and whether the volume keys turn songs. Every change is saved at once (data/Setlists).
 */
@Composable
fun SetlistSheet(vm: StudioViewModel, hebrew: Boolean, landscape: Boolean, onClose: () -> Unit) {
    val live = vm.live
    var naming by remember { mutableStateOf<String?>(null) }   // "new", "rename", "song"
    var editing by remember { mutableStateOf<Int?>(null) }
    var scenes by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf(false) }
    androidx.activity.compose.BackHandler(onBack = onClose)
    Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.5f)).clickable(onClick = onClose).testTag("live.sheet.scrim")) {
        Column(
            (if (landscape) Modifier.fillMaxHeight().width(520.dp).align(Alignment.CenterEnd) else Modifier.fillMaxWidth().fillMaxHeight(0.88f).align(Alignment.BottomCenter))
                .clip(studio.nigun.ui.theme.Shapes.large).background(C.surface).clickable(enabled = false) {}
                .verticalScroll(rememberScrollState()).padding(12.dp).testTag("live.sheet"),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.live_setlist), Modifier.weight(1f), color = C.text, style = MaterialTheme.typography.titleLarge)
                StudioButton(glyph = Glyph.CLOSE, description = stringResource(R.string.close)) { onClose() }
            }
            // ---- the setlists
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                live.data.setlists.forEach { sl ->
                    StudioButton(Modifier.heightIn(min = 48.dp), label = sl.name, active = sl.id == live.setlist?.id) { live.openSetlist(sl.id) }
                }
                StudioButton(Modifier.heightIn(min = 48.dp).testTag("live.newSetlist"), glyph = Glyph.PLUS, label = stringResource(R.string.live_new_setlist)) { naming = "new" }
            }
            if (live.setlist != null) Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                StudioButton(Modifier.weight(1f).heightIn(min = 48.dp), glyph = Glyph.EDIT, label = stringResource(R.string.live_rename_setlist)) { naming = "rename" }
                StudioButton(Modifier.weight(1f).heightIn(min = 48.dp), glyph = Glyph.TRASH, label = stringResource(R.string.live_delete_setlist)) { deleting = true }
            }
            // ---- the songs, in order
            if (live.songs.isEmpty()) Text(stringResource(R.string.live_no_songs), color = C.text2, style = MaterialTheme.typography.bodyMedium)
            SongList(vm, onEdit = { editing = it })
            // ---- adding songs
            StudioButton(Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("live.addCurrent"), glyph = Glyph.PLUS, label = stringResource(R.string.live_add_current)) { naming = "song" }
            StudioButton(Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("live.addScene"), glyph = Glyph.PLUS, label = stringResource(R.string.live_add_scene), active = scenes) { scenes = !scenes }
            if (scenes) FlowRowCompat(vm.perform.scenes.size, minCell = 150.dp) { i ->
                val sc = vm.perform.scenes[i]
                StudioButton(Modifier.fillMaxWidth().padding(2.dp).heightIn(min = 48.dp).testTag("live.scene.${sc.id}"), label = if (hebrew) sc.nameHe else sc.nameEn) {
                    live.addSongFromScene(sc, hebrew)
                }
            }
            // ---- hardware
            Column(Modifier.fillMaxWidth().clip(studio.nigun.ui.theme.Shapes.medium).background(C.surface2).padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                StudioButton(Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("live.volumeKeys"), label = stringResource(R.string.live_volume_keys),
                    active = live.volumeKeysTurn, activeColor = C.sage) { live.volumeKeysTurn = !live.volumeKeysTurn }
                Text(stringResource(R.string.live_volume_keys_hint), color = C.text2, style = MaterialTheme.typography.bodySmall)
            }
        }
    }
    naming?.let { what ->
        var name by remember(what) { mutableStateOf(if (what == "rename") live.setlist?.name ?: "" else "") }
        val title = stringResource(when (what) { "new" -> R.string.live_new_setlist; "rename" -> R.string.live_rename_setlist; else -> R.string.live_add_current })
        AlertDialog(onDismissRequest = { naming = null }, containerColor = C.surface,
            title = { Text(title, color = C.text) },
            text = { OutlinedTextField(name, { name = it }, singleLine = true, label = { Text(stringResource(R.string.live_name)) }, modifier = Modifier.testTag("live.nameField")) },
            confirmButton = {
                TextButton(onClick = {
                    val n = name.ifBlank { title }
                    when (what) { "new" -> live.newSetlist(n); "rename" -> live.renameSetlist(n); else -> live.addSongFromCurrent(n) }
                    naming = null
                }, modifier = Modifier.testTag("live.nameOk")) { Text(stringResource(R.string.ok), color = C.brass) }
            },
            dismissButton = { TextButton(onClick = { naming = null }) { Text(stringResource(R.string.cancel), color = C.text) } })
    }
    if (deleting) live.setlist?.let { sl ->
        AlertDialog(onDismissRequest = { deleting = false }, containerColor = C.surface,
            text = { Text(stringResource(R.string.live_delete_setlist_q, sl.name), color = C.text) },
            confirmButton = { TextButton(onClick = { live.deleteSetlist(sl.id); deleting = false }) { Text(stringResource(R.string.delete), color = C.record) } },
            dismissButton = { TextButton(onClick = { deleting = false }) { Text(stringResource(R.string.cancel), color = C.text) } })
    }
    editing?.let { i -> SongEditor(vm, i) { editing = null } }
}

/** The songs: the one playing marked; drag the handle (or the arrows) to reorder; tap to edit; the play button goes there. */
@Composable
private fun SongList(vm: StudioViewModel, onEdit: (Int) -> Unit) {
    val live = vm.live
    var dragging by remember { mutableStateOf<Int?>(null) }
    var offset by remember { mutableFloatStateOf(0f) }
    var rowPx by remember { mutableFloatStateOf(1f) }
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        live.songs.forEachIndexed { i, s ->
            val now = i == live.songIndex
            val dragDesc = stringResource(R.string.live_drag)
            Row(
                Modifier.fillMaxWidth().zIndex(if (dragging == i) 1f else 0f).graphicsLayer { translationY = if (dragging == i) offset else 0f }
                    .onSizeChanged { rowPx = it.height.toFloat() + 4f }
                    .clip(studio.nigun.ui.theme.Shapes.medium).background(if (now) C.brass.copy(alpha = 0.22f) else C.surface2)
                    .border(1.dp, if (now) C.brass else C.outline.copy(alpha = 0.3f), studio.nigun.ui.theme.Shapes.medium)
                    .clickable { onEdit(i) }.padding(4.dp).testTag("live.songRow$i"),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Box(Modifier.size(44.dp).semantics { contentDescription = dragDesc }.testTag("live.drag$i").pointerInput(i, live.songs.size) {
                    detectDragGestures(
                        onDragStart = { dragging = i; offset = 0f },
                        onDragEnd = { val to = i + Math.round(offset / rowPx); dragging = null; offset = 0f; live.moveSong(i, to) },
                        onDragCancel = { dragging = null; offset = 0f },
                    ) { ch, d -> ch.consume(); offset += d.y }
                }, contentAlignment = Alignment.Center) { GlyphIcon(Glyph.DOTS, C.text2, size = 22.dp) }
                Text("${i + 1}", color = C.text2, style = MaterialTheme.typography.titleMedium, modifier = Modifier.width(26.dp))
                Column(Modifier.weight(1f)) {
                    Text(s.name, color = C.text, style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    val tr = when (s.transition) { SongTransition.AUTO -> R.string.live_tr_auto_short; SongTransition.FILL -> R.string.live_tr_fill; SongTransition.ENDING_INTRO -> R.string.live_tr_ending }
                    Text(listOf(s.notes, stringResource(tr)).filter { it.isNotBlank() }.joinToString("  ·  "), color = C.text2, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                StudioButton(Modifier.size(44.dp), glyph = Glyph.CHEVRON_UP, description = stringResource(R.string.live_move_up), enabled = i > 0) { live.moveSong(i, i - 1) }
                StudioButton(Modifier.size(44.dp), glyph = Glyph.CHEVRON_DOWN, description = stringResource(R.string.live_move_down), enabled = i < live.songs.size - 1) { live.moveSong(i, i + 1) }
                StudioButton(Modifier.size(44.dp).testTag("live.goto$i"), glyph = Glyph.PLAY, description = stringResource(R.string.live_play_this), enabled = !now) { live.goTo(i) }
            }
        }
    }
}

/** One song: its name, notes, how the band goes into it; delete. */
@Composable
private fun SongEditor(vm: StudioViewModel, i: Int, onDismiss: () -> Unit) {
    val live = vm.live
    val s = live.songs.getOrNull(i) ?: run { onDismiss(); return }
    var name by remember { mutableStateOf(s.name) }
    var notes by remember { mutableStateOf(s.notes) }
    var tr by remember { mutableStateOf(s.transition) }
    AlertDialog(onDismissRequest = onDismiss, containerColor = C.surface,
        title = { Text(stringResource(R.string.live_edit_song), color = C.text) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(name, { name = it }, singleLine = true, label = { Text(stringResource(R.string.live_name)) })
                OutlinedTextField(notes, { notes = it }, label = { Text(stringResource(R.string.live_notes)) })
                Text(stringResource(R.string.live_transition), color = C.text2, style = MaterialTheme.typography.labelLarge)
                listOf(SongTransition.AUTO to R.string.live_tr_auto, SongTransition.FILL to R.string.live_tr_fill, SongTransition.ENDING_INTRO to R.string.live_tr_ending).forEach { (t, l) ->
                    StudioButton(Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("live.tr.${t.name}"), label = stringResource(l), active = tr == t) { tr = t }
                }
                StudioButton(Modifier.fillMaxWidth().heightIn(min = 48.dp), glyph = Glyph.TRASH, label = stringResource(R.string.delete)) { live.deleteSong(i); onDismiss() }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                if (name != s.name) live.renameSong(i, name.ifBlank { s.name })
                if (notes != s.notes) live.setNotes(i, notes)
                if (tr != s.transition) live.setTransition(i, tr)
                onDismiss()
            }, modifier = Modifier.testTag("live.song.ok")) { Text(stringResource(R.string.ok), color = C.brass) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel), color = C.text) } })
}
