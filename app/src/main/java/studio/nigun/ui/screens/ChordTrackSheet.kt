package studio.nigun.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import studio.nigun.R
import studio.nigun.StudioViewModel
import studio.nigun.arranger.Chord
import studio.nigun.arranger.ChordPadModel
import studio.nigun.arranger.ChordType
import studio.nigun.arranger.TakhtMaqam
import studio.nigun.model.ChordMark
import studio.nigun.model.ScaleType
import studio.nigun.ui.components.Glyph
import studio.nigun.ui.components.StudioButton
import studio.nigun.ui.theme.C

/** Name of a chord-track mark for the timeline and the editor ("Dm", "G7", "E½♭" maqam centre, "—"). */
fun chordMarkName(m: ChordMark, keyRoot: Int, scale: ScaleType): String {
    if (m.root < 0 || m.type == "NONE") return "—"
    val t = runCatching { ChordType.valueOf(m.type) }.getOrDefault(ChordType.MAJ)
    val name = ChordPadModel.chordName(Chord(m.root, t, if (m.bass >= 0) m.bass else m.root), ChordPadModel.speller(keyRoot, ChordPadModel.heptatonic(scale)))
    return if (m.maqam != null) name + " ▸" + (TakhtMaqam.byId(m.maqam)?.nameEn ?: m.maqam) else name
}

/** The chord kinds the editor cycles through (ROOT = a maqam centre: no third). */
private val KINDS = listOf(ChordType.MAJ, ChordType.MIN, ChordType.DOM7, ChordType.MAJ7, ChordType.MIN7, ChordType.DIM, ChordType.DIM7,
    ChordType.M7B5, ChordType.SUS4, ChordType.AUG, ChordType.ROOT)

/**
 * The chord track editor: the chords recorded from the chord buttons (or the left hand), one row each with
 * its bar.beat; move a chord by a beat, change its root or kind, delete it, add one at the playhead, and
 * play the band again from the edited chords (re-arranges the recorded band tracks).
 * Tags: "chords.sheet", "chords.row.<i>", "chords.rearrange".
 */
@Composable
fun ChordTrackSheet(vm: StudioViewModel, onDismiss: () -> Unit) {
    val project by vm.project.collectAsState()
    val p = project ?: return
    val marks = p.chordTrack.marks
    fun set(i: Int, f: (ChordMark) -> ChordMark?) {
        val next = marks.mapIndexedNotNull { k, m -> if (k == i) f(m) else m }
        vm.setChordMarks(next)
    }
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Column(
            Modifier.fillMaxWidth(0.94f).heightIn(max = 620.dp).clip(studio.nigun.ui.theme.Shapes.large).background(C.surface).padding(12.dp).testTag("chords.sheet"),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.chords_title), Modifier.weight(1f), color = C.text, style = MaterialTheme.typography.titleLarge)
                StudioButton(glyph = Glyph.CLOSE, description = stringResource(R.string.close)) { onDismiss() }
            }
            if (marks.isEmpty()) Text(stringResource(R.string.chords_empty), color = C.text2, style = MaterialTheme.typography.bodyMedium)
            Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                marks.forEachIndexed { i, m ->
                    val bar = m.tick / p.barTicks
                    val beat = (m.tick % p.barTicks) / p.beatTicks
                    val sub = ((m.tick % p.beatTicks) * 100 / p.beatTicks)
                    Row(Modifier.fillMaxWidth().testTag("chords.row.$i"), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(if (sub == 0L) "${bar + 1}.${beat + 1}" else "${bar + 1}.${beat + 1}+", Modifier.width(54.dp), color = C.text2, fontSize = 13.sp)
                        StudioButton(Modifier.weight(1f), label = chordMarkName(m, p.keyRoot, p.scale), active = m.tick <= vm.audio.position.toLong() && (marks.getOrNull(i + 1)?.tick ?: Long.MAX_VALUE) > vm.audio.position.toLong()) { vm.seek(m.tick) }
                        StudioButton(glyph = Glyph.BACK, description = stringResource(R.string.chords_earlier), mirrorInRtl = true) { set(i) { it.copy(tick = maxOf(0L, it.tick - p.beatTicks)) } }
                        StudioButton(label = "♭", description = stringResource(R.string.chords_root_down)) { set(i) { if (it.root < 0) it.copy(root = p.keyRoot, type = "MAJ") else it.copy(root = Math.floorMod(it.root - 1, 12), bass = -1) } }
                        StudioButton(label = "♯", description = stringResource(R.string.chords_root_up)) { set(i) { if (it.root < 0) it.copy(root = p.keyRoot, type = "MAJ") else it.copy(root = Math.floorMod(it.root + 1, 12), bass = -1) } }
                        StudioButton(Modifier.testTag("chords.kind.$i"), label = runCatching { ChordType.valueOf(m.type).symbol.ifEmpty { if (m.type == "ROOT") "•" else "M" } }.getOrDefault("—"), description = stringResource(R.string.chords_type)) {
                            set(i) { val k = KINDS.indexOfFirst { t -> t.name == it.type }; it.copy(type = KINDS[(k + 1) % KINDS.size].name, root = if (it.root < 0) p.keyRoot else it.root) }
                        }
                        StudioButton(glyph = Glyph.TRASH, description = stringResource(R.string.delete)) { set(i) { null } }
                    }
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                StudioButton(Modifier.weight(1f).testTag("chords.add"), glyph = Glyph.PLUS, label = stringResource(R.string.chords_add)) {
                    val at = vm.audio.position.toLong().let { t -> (t + p.beatTicks / 2) / p.beatTicks * p.beatTicks }
                    val cur = p.chordTrack.at(at)
                    vm.setChordMarks(marks.filter { it.tick != at } + ChordMark(at, cur?.root?.takeIf { it >= 0 } ?: p.keyRoot, cur?.type?.takeIf { it != "NONE" } ?: "MAJ"))
                }
                if (p.chordTrack.takes.isNotEmpty()) StudioButton(Modifier.weight(1f).testTag("chords.rearrange"), glyph = Glyph.SPARK, label = stringResource(R.string.chords_rearrange)) {
                    if (vm.rearrangeBandFromChords() > 0) vm.toast(R.string.chords_rearranged)
                }
            }
        }
    }
}

