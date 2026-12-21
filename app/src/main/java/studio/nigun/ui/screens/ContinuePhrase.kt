package studio.nigun.ui.screens

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import studio.nigun.R
import studio.nigun.StudioViewModel
import studio.nigun.composer.Continuation
import studio.nigun.insertContinuation
import studio.nigun.model.Note
import studio.nigun.ui.components.*
import studio.nigun.ui.theme.C

/**
 * "Continue my phrase" from the piano roll (round 6). The roll's functions menu opens it on the
 * selected notes (or the whole clip); the sheet shows three continuations (seed shown), each to hear
 * and to insert as a new track; "three more" writes the next three seeds. Tags: "cont.sheet",
 * "cont.bars.<n>", "cont.end.<ENDING>", "cont.opt.<i>", "cont.listen.<i>", "cont.insert.<i>", "cont.more".
 */
object ContinuePhrase {
    data class Request(val trackId: String, val clipId: String, val selection: Set<Int>)
    val request = mutableStateOf<Request?>(null)
    fun open(trackId: String, clipId: String, selection: Set<Int>) { request.value = Request(trackId, clipId, selection) }
}

@Composable
fun ContinuePhraseSheet(vm: StudioViewModel) {
    val req = ContinuePhrase.request.value ?: return
    val project by vm.project.collectAsState()
    val p = project ?: return
    val clip = p.track(req.trackId)?.clips?.firstOrNull { it.id == req.clipId } ?: run { ContinuePhrase.request.value = null; return }
    val phrase = if (req.selection.isEmpty()) clip.notes else clip.notes.filterIndexed { i, _ -> i in req.selection }
    var bars by remember { mutableIntStateOf(2) }
    var ending by remember { mutableStateOf(Continuation.Ending.AUTO) }
    var seed by remember { mutableLongStateOf(1L) }
    val options = remember(phrase, bars, ending, seed, p.scale, p.keyRoot) {
        if (phrase.isEmpty()) emptyList() else Continuation.suggestions(phrase, p.scale, p.keyRoot, p.barTicks, bars, seed, 3, ending)
    }
    val scope = rememberCoroutineScope()
    fun dismiss() { ContinuePhrase.request.value = null }
    Dialog(onDismissRequest = ::dismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Column(Modifier.fillMaxWidth(0.94f).heightIn(max = 640.dp).clip(studio.nigun.ui.theme.Shapes.large).background(C.surface).padding(12.dp).testTag("cont.sheet"),
            verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.cont_title), Modifier.weight(1f), color = C.text, style = MaterialTheme.typography.titleLarge)
                StudioButton(glyph = Glyph.CLOSE, description = stringResource(R.string.close)) { dismiss() }
            }
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(R.string.cont_desc), color = C.text2, style = MaterialTheme.typography.bodySmall)
                if (phrase.isEmpty()) { Text(stringResource(R.string.cont_empty), color = C.text, style = MaterialTheme.typography.bodyMedium); return@Column }
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(stringResource(R.string.cont_bars), color = C.text2, style = MaterialTheme.typography.labelLarge)
                    listOf(1, 2, 4).forEach { b -> StudioButton(Modifier.testTag("cont.bars.$b"), label = "$b", active = bars == b) { bars = b } }
                }
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(stringResource(R.string.cont_end), color = C.text2, style = MaterialTheme.typography.labelLarge)
                    listOf(Continuation.Ending.AUTO to R.string.cont_end_auto, Continuation.Ending.TONIC to R.string.cont_end_tonic, Continuation.Ending.GHAMMAZ to R.string.cont_end_ghammaz)
                        .forEach { (e, l) -> StudioButton(Modifier.testTag("cont.end.${e.name}"), label = stringResource(l), active = ending == e) { ending = e } }
                }
                options.forEachIndexed { i, s ->
                    Column(Modifier.fillMaxWidth().clip(studio.nigun.ui.theme.Shapes.medium).background(C.surface2).padding(8.dp).testTag("cont.opt.$i")) {
                        val endLabel = stringResource(if (s.ending == Continuation.Ending.TONIC) R.string.cont_end_tonic else R.string.cont_end_ghammaz)
                        Text(stringResource(R.string.cont_option, i + 1, s.seed.toString(), endLabel), color = C.text, style = MaterialTheme.typography.labelLarge)
                        Contour(phrase, s.notes, Modifier.fillMaxWidth().height(56.dp).padding(vertical = 4.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            StudioButton(Modifier.weight(1f).testTag("cont.listen.$i"), glyph = Glyph.PLAY, label = stringResource(R.string.cont_listen)) {
                                scope.launch { scope.audition(vm, phrase.sortedBy { it.start }.takeLast(4) + s.notes, p.tempo) }
                            }
                            StudioButton(Modifier.weight(1f).testTag("cont.insert.$i"), glyph = Glyph.PLUS, label = stringResource(R.string.cont_insert), active = true) {
                                vm.insertContinuation(req.trackId, req.clipId, s)?.let { vm.selectTrack(it) }
                                dismiss()
                            }
                        }
                    }
                }
                StudioButton(Modifier.fillMaxWidth().testTag("cont.more"), glyph = Glyph.DICE, label = stringResource(R.string.cont_more)) { seed += 3 }
            }
        }
    }
}

/** plays the notes on the selected track at the song's tempo (the tail of the phrase, then the continuation) */
private suspend fun kotlinx.coroutines.CoroutineScope.audition(vm: StudioViewModel, notes: List<Note>, tempo: Float) {
    if (notes.isEmpty()) return
    val msPerTick = 60_000.0 / (tempo * studio.nigun.model.PPQ)
    val t0 = notes.minOf { it.start }
    var now = 0L
    for (n in notes.sortedBy { it.start }) {
        val at = ((n.start - t0) * msPerTick).toLong()
        if (at > now) { delay(at - now); now = at }
        vm.noteOn(n.pitch, n.velocity)
        val off = (n.length * msPerTick).toLong().coerceAtLeast(40)
        launch { delay(off); vm.noteOff(n.pitch) }
    }
}

/** the phrase (dim) and the continuation (bright) as a pitch contour */
@Composable
private fun Contour(phrase: List<Note>, cont: List<Note>, modifier: Modifier) {
    val all = phrase + cont
    if (all.isEmpty()) return
    val lo = all.minOf { it.pitch } - 1; val hi = all.maxOf { it.pitch } + 1
    val t0 = all.minOf { it.start }; val t1 = all.maxOf { it.end }
    val dim = C.text3; val bright = C.brass
    Canvas(modifier) {
        fun x(t: Long) = (t - t0).toFloat() / maxOf(1L, t1 - t0) * size.width
        fun y(p: Int) = size.height - (p - lo).toFloat() / maxOf(1, hi - lo) * size.height
        for (n in phrase) drawRect(dim, Offset(x(n.start), y(n.pitch) - 3f), Size(maxOf(3f, x(n.end) - x(n.start)), 6f))
        for (n in cont) drawRect(bright, Offset(x(n.start), y(n.pitch) - 3f), Size(maxOf(3f, x(n.end) - x(n.start)), 6f))
    }
}
