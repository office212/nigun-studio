package studio.nigun.ui.screens

import android.Manifest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import studio.nigun.R
import studio.nigun.RecState
import studio.nigun.Screen
import studio.nigun.StudioViewModel
import studio.nigun.audio.MasterParam
import studio.nigun.audio.NativeEngine
import studio.nigun.model.ClipKind
import studio.nigun.model.TrackType
import studio.nigun.ui.components.*
import studio.nigun.ui.theme.C
import studio.nigun.ui.theme.LiveUi

/**
 * Everything about recording in one place: the band take (on the Play screen), microphone or
 * instrument onto an audio track over the song, note overdubs, count-in, monitoring and latency.
 */
@Composable
fun RecordScreen(vm: StudioViewModel) {
    val project by vm.project.collectAsState()
    val ui by vm.ui.collectAsState()
    val p = project ?: return
    val ctx = LocalContext.current
    val recording = ui.rec != RecState.IDLE
    var pendingAudio by remember { mutableStateOf(false) }
    val micPerm = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        vm.prefs.micAsked = true
        if (ok && pendingAudio) vm.startRecording() else if (!ok) vm.toast(R.string.rec_mic_needed)
        pendingAudio = false
    }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        ScreenHeader(vm, stringResource(R.string.rec_title), showBack = false)
        Text(stringResource(R.string.rec_hint), color = C.text2, style = MaterialTheme.typography.bodyMedium)

        MxCard(stringResource(R.string.rec_with_band)) {
            Text(stringResource(R.string.rec_with_band_sub), color = C.text2, style = MaterialTheme.typography.bodySmall)
            Spacer(Modifier.height(8.dp))
            StudioButton(Modifier.fillMaxWidth().testTag("rec.goPlay"), glyph = Glyph.KEYS, label = stringResource(R.string.rec_go_play), active = true) { vm.tab(Screen.PERFORM) }
        }

        // ---- audio: microphone or instrument
        MxCard(stringResource(R.string.rec_mic)) {
            Text(stringResource(R.string.rec_mic_sub), color = C.text2, style = MaterialTheme.typography.bodySmall)
            val audioTracks = p.tracks.filter { it.type == TrackType.AUDIO }
            val target = vm.recordTarget()
            SectionTitle(stringResource(R.string.rec_target))
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                audioTracks.forEach { t ->
                    StudioButton(label = t.name, active = target?.id == t.id) { vm.selectTrack(t.id); if (!t.armed) vm.toggleArm(t.id) }
                }
                StudioButton(glyph = Glyph.PLUS, label = stringResource(R.string.rec_new_audio)) { vm.addAudioTrack() }
            }
            InputLevel(vm)
            Spacer(Modifier.height(8.dp))
            val canAudio = target?.type == TrackType.AUDIO
            StudioButton(Modifier.fillMaxWidth().height(56.dp).testTag("rec.audio"), glyph = if (recording) Glyph.STOP else Glyph.RECORD,
                label = stringResource(if (recording) R.string.rec_stop else R.string.rec_start), active = recording, activeColor = C.record) {
                if (recording) vm.stopRecording()
                else if (!canAudio) vm.addAudioTrack()
                else if (ctx.granted(Manifest.permission.RECORD_AUDIO)) vm.startRecording()
                else { pendingAudio = true; micPerm.launch(Manifest.permission.RECORD_AUDIO) }
            }
        }

        // ---- notes onto an instrument track
        MxCard(stringResource(R.string.rec_midi)) {
            Text(stringResource(R.string.rec_midi_sub), color = C.text2, style = MaterialTheme.typography.bodySmall)
            val target = vm.recordTarget()
            Row(Modifier.horizontalScroll(rememberScrollState()).padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                p.tracks.filter { it.type != TrackType.AUDIO }.forEach { t ->
                    StudioButton(label = t.name, active = target?.id == t.id) { vm.selectTrack(t.id); if (!t.armed) vm.toggleArm(t.id) }
                }
            }
            Spacer(Modifier.height(6.dp))
            StudioButton(Modifier.fillMaxWidth(), glyph = Glyph.HAND, label = stringResource(R.string.nav_instruments)) { vm.tab(Screen.PLAY) }
        }

        // ---- options
        MxCard(stringResource(R.string.rec_options)) {
            var mode by remember { mutableStateOf(vm.prefs.recordMode) }
            var q by remember { mutableFloatStateOf(vm.prefs.recQuantize) }
            var punch by remember { mutableStateOf(vm.prefs.punch) }
            Text(stringResource(R.string.rec_mode), color = C.text2, style = MaterialTheme.typography.labelMedium)
            Segmented(listOf("REPLACE" to stringResource(R.string.rec_mode_replace), "OVERDUB" to stringResource(R.string.rec_mode_overdub)), mode, Modifier.fillMaxWidth()) {
                mode = it; vm.prefs.recordMode = it
            }
            Spacer(Modifier.height(8.dp))
            Text(stringResource(R.string.rec_quantize), color = C.text2, style = MaterialTheme.typography.labelMedium)
            Segmented(listOf(0f to stringResource(R.string.rec_q_off), 0.5f to stringResource(R.string.rec_q_gentle), 1f to stringResource(R.string.rec_q_tight)), q, Modifier.fillMaxWidth()) {
                q = it; vm.prefs.recQuantize = it
            }
            ToggleRow(stringResource(R.string.rec_punch), punch, sub = stringResource(R.string.rec_punch_sub)) {
                punch = it; vm.prefs.punch = it
                if (it && !p.loopEnabled) vm.toggleLoop()
            }
            Spacer(Modifier.height(8.dp))
            Text(stringResource(R.string.rec_count_in), color = C.text2, style = MaterialTheme.typography.labelMedium)
            Segmented(listOf(0 to stringResource(R.string.rec_count_none), 1 to "1", 2 to "2"), p.countInBars, Modifier.fillMaxWidth()) { vm.setCountIn(it) }
            Spacer(Modifier.height(8.dp))
            ToggleRow(stringResource(R.string.st_keep_recording), vm.prefs.keepRecordingScreenOff, sub = stringResource(R.string.st_keep_recording_sub)) { vm.prefs.keepRecordingScreenOff = it }
            ValueSlider(stringResource(R.string.st_input_gain), p.master(MasterParam.INPUT_GAIN_DB), -24f, 24f, format = { fmtDb(it) },
                onStart = vm::beginGesture, onEnd = vm::endGesture) { vm.setMaster(MasterParam.INPUT_GAIN_DB, if (kotlin.math.abs(it) < 0.4f) 0f else it) }
            StudioButton(Modifier.fillMaxWidth(), glyph = Glyph.HEADPHONES, label = stringResource(R.string.rec_calibrate)) { vm.navigate(Screen.CALIBRATION) }
        }

        // ---- earlier takes, per track: choose the best one (comping)
        val withTakes = p.tracks.filter { it.takes.isNotEmpty() }
        if (withTakes.isNotEmpty()) MxCard(stringResource(R.string.rec_alt_takes)) {
            withTakes.forEach { t ->
                t.takes.forEachIndexed { i, c ->
                    Row(Modifier.fillMaxWidth().padding(vertical = 3.dp).testTag("take.${t.id}.$i"), verticalAlignment = Alignment.CenterVertically) {
                        GlyphIcon(if (c.kind == ClipKind.AUDIO) Glyph.WAVE else Glyph.KEYS, C.trackColor(t.color), size = 20.dp)
                        Spacer(Modifier.width(8.dp))
                        Text("${t.name} · ${c.name} ${i + 2}", Modifier.weight(1f), color = C.text, maxLines = 1)
                        Text(String.format("%.1f s", p.ticksToSeconds(c.length)), color = C.text2, style = studio.nigun.ui.theme.NumberStyle)
                        Spacer(Modifier.width(6.dp))
                        StudioButton(label = stringResource(R.string.rec_use_take)) { vm.useTake(t.id, c.id) }
                        StudioButton(glyph = Glyph.TRASH, description = stringResource(R.string.rec_delete_take)) { vm.deleteTake(t.id, c.id) }
                    }
                }
            }
        }

        // ---- takes
        MxCard(stringResource(R.string.rec_takes)) {
            val takes = p.tracks.flatMap { t -> t.clips.map { t to it } }.sortedByDescending { it.second.start }.take(8)
            if (takes.isEmpty()) Text(stringResource(R.string.rec_no_takes), color = C.text2)
            takes.forEach { (t, c) ->
                Row(Modifier.fillMaxWidth().clip(studio.nigun.ui.theme.Shapes.medium).clickable { vm.selectClip(t.id, c.id); vm.tab(Screen.EDIT) }.padding(8.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    GlyphIcon(if (c.kind == ClipKind.AUDIO) Glyph.WAVE else Glyph.KEYS, C.trackColor(t.color), size = 20.dp)
                    Spacer(Modifier.width(8.dp))
                    Text("${t.name} · ${c.name}", Modifier.weight(1f), color = C.text, maxLines = 1)
                    Text(String.format("%.1f s", p.ticksToSeconds(c.length)), color = C.text2, style = studio.nigun.ui.theme.NumberStyle)
                }
            }
        }
    }
}

@Composable
private fun InputLevel(vm: StudioViewModel) {
    var level by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(Unit) { while (LiveUi.enabled) { level = (level * 0.7f).coerceAtLeast(NativeEngine.nativeInputPeak()); delay(60) } }
    Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(stringResource(R.string.rec_level), color = C.text2, style = MaterialTheme.typography.labelMedium)
        Spacer(Modifier.width(8.dp))
        Box(Modifier.weight(1f).height(10.dp).clip(RoundedCornerShape(5.dp)).background(C.surface3)) {
            Box(Modifier.fillMaxWidth(level.coerceIn(0f, 1f)).fillMaxHeight().background(if (level > 0.9f) C.record else C.sage))
        }
    }
}
