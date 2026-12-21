package studio.nigun.ui.perform

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import studio.nigun.R
import studio.nigun.RecState
import studio.nigun.Screen
import studio.nigun.StudioViewModel
import studio.nigun.ui.components.StudioButton
import studio.nigun.ui.theme.C

/**
 * First run: a guide that finishes with you playing over a rhythm and recording a take, not with
 * reading. Each step moves on when you have done it.
 */
enum class GuideStep { START, CHORD, MELODY, RECORD, STOP, DONE }

@Composable
fun FirstRunGuide(vm: StudioViewModel, modifier: Modifier = Modifier) {
    var visible by remember { mutableStateOf(!vm.prefs.onboardingDone) }
    if (!visible) return
    val arr by vm.arranger.ui.collectAsState()
    val ui by vm.ui.collectAsState()
    val perf = vm.perform
    var step by remember { mutableStateOf(GuideStep.START) }
    val melodyAtStart = remember { mutableIntStateOf(perf.melodyNotes) }
    val takesAtStart = remember { perf.takesDone }
    // advance when the player has done the step
    LaunchedEffect(arr.running, arr.chord, arr.chordMode, perf.melodyNotes, ui.rec, perf.takesDone) {
        // no chord zone (maqam scenes: the band holds the tonic by itself): no chord step
        // no chord step only when nothing steers chords: left-hand chords off AND the chord buttons hidden (or a maqam band)
        val noChords = arr.chordMode == studio.nigun.arranger.ChordMode.OFF && (!perf.chordPadShown || perf.currentMaqam() != null)
        step = when (step) {
            GuideStep.START -> if (arr.running != 0) { if (noChords) { melodyAtStart.intValue = perf.melodyNotes; GuideStep.MELODY } else GuideStep.CHORD } else step
            GuideStep.CHORD -> if (arr.chord != null || noChords) { melodyAtStart.intValue = perf.melodyNotes; GuideStep.MELODY } else step
            GuideStep.MELODY -> if (perf.melodyNotes - melodyAtStart.intValue >= 4) GuideStep.RECORD else step
            GuideStep.RECORD -> if (ui.rec != RecState.IDLE) GuideStep.STOP else step
            GuideStep.STOP -> if (perf.takesDone > takesAtStart) GuideStep.DONE else step
            GuideStep.DONE -> step
        }
    }
    fun finish() { vm.prefs.onboardingDone = true; visible = false }
    val n = step.ordinal + 1
    val text = stringResource(when (step) {
        GuideStep.START -> R.string.guide_start; GuideStep.CHORD -> if (arr.chordMode == studio.nigun.arranger.ChordMode.OFF) R.string.guide_chord_pad else R.string.guide_chord; GuideStep.MELODY -> if (arr.chordMode == studio.nigun.arranger.ChordMode.OFF) R.string.guide_melody_all else R.string.guide_melody
        GuideStep.RECORD -> R.string.guide_record; GuideStep.STOP -> R.string.guide_stop; GuideStep.DONE -> R.string.guide_done
    })
    Row(
        modifier.fillMaxWidth().background(C.surface, studio.nigun.ui.theme.Shapes.large).border(2.dp, C.brass, studio.nigun.ui.theme.Shapes.large)
            .padding(horizontal = 12.dp, vertical = 8.dp).testTag("guide").semantics { liveRegion = LiveRegionMode.Polite },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(if (step == GuideStep.DONE) "✓" else "$n/5", color = C.brass, style = MaterialTheme.typography.titleMedium)
        Spacer(Modifier.width(10.dp))
        Text(text, Modifier.weight(1f).testTag("guide.text"), color = C.text, style = MaterialTheme.typography.bodyMedium, maxLines = 3)
        Spacer(Modifier.width(8.dp))
        if (step == GuideStep.DONE) {
            StudioButton(label = stringResource(R.string.guide_open_studio), active = true) { finish(); vm.tab(Screen.ARRANGE) }
            Spacer(Modifier.width(6.dp))
            StudioButton(label = stringResource(R.string.guide_keep_playing)) { finish() }
        } else StudioButton(label = stringResource(R.string.guide_skip)) { finish() }
    }
}
