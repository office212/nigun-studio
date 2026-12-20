package studio.nigun.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import studio.nigun.R
import studio.nigun.StudioViewModel
import studio.nigun.model.ClipKind
import studio.nigun.model.TrackType
import studio.nigun.ui.components.*
import studio.nigun.ui.theme.C

@Composable
fun EditScreen(vm: StudioViewModel) {
    val project by vm.project.collectAsState()
    val ui by vm.ui.collectAsState()
    val p = project ?: return
    val track = p.track(ui.selectedTrackId)
    val clip = track?.clips?.firstOrNull { it.id == ui.selectedClipId }
        ?: track?.clips?.firstOrNull { p.playhead >= it.start && p.playhead < it.end }
    var drumsAsRoll by remember { mutableStateOf(false) }
    if (track == null || clip == null) {
        Column(Modifier.fillMaxSize().padding(24.dp), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
            Text(stringResource(R.string.no_clip_selected), color = C.text2, style = MaterialTheme.typography.bodyLarge)
            Spacer(Modifier.height(16.dp))
            if (track != null && track.type != TrackType.AUDIO) StudioButton(glyph = Glyph.PLUS, label = stringResource(R.string.create_clip_here)) {
                val start = (p.playhead / p.barTicks) * p.barTicks
                vm.addMidiClip(track.id, start, p.barTicks * 2)
            }
        }
        return
    }
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().background(C.surface).padding(horizontal = 10.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(10.dp).background(C.trackColor(track.color)))
            Text("  ${track.name} · ${clip.name.ifBlank { "" }}", Modifier.weight(1f), color = C.text, style = MaterialTheme.typography.titleSmall, maxLines = 1)
            if (track.type == TrackType.DRUMS && clip.kind == ClipKind.MIDI) {
                Segmented(listOf(false to stringResource(R.string.steps), true to stringResource(R.string.piano_roll)), drumsAsRoll, Modifier.width(220.dp)) { drumsAsRoll = it }
            }
        }
        // the editors fill what is left under the header (fillMaxSize alone would reach past the screen's
        // bottom by the header's height, and the end of a scrolled editor could never be reached)
        Box(Modifier.weight(1f).fillMaxWidth()) {
            when {
                clip.kind == ClipKind.AUDIO -> AudioClipEditor(vm, track, clip)
                track.type == TrackType.DRUMS && !drumsAsRoll -> StepSequencer(vm, track, clip)
                else -> PianoRoll(vm, track, clip)
            }
        }
    }
}
