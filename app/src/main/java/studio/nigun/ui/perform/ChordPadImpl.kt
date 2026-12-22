package studio.nigun.ui.perform

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalLayoutDirection
import studio.nigun.R
import studio.nigun.StudioViewModel
import studio.nigun.arranger.ArrangerControllerImpl
import studio.nigun.arranger.Chord
import studio.nigun.arranger.ChordDetector
import studio.nigun.arranger.ChordPadModel
import studio.nigun.arranger.ChordPadModel.Kind
import studio.nigun.arranger.ChordPadModel.PadButton
import studio.nigun.arranger.StyleLibrary
import studio.nigun.ui.components.panel
import studio.nigun.ui.theme.C

/**
 * The chord buttons (round 5): the default way to steer the band.
 *
 * Behaviour (as the chord pads and the chord memory of arranger keyboards work):
 *  - TAP = latch: the band takes the chord the moment the finger lands (not on release, so a tap on the
 *    beat is on the beat) and keeps it until the next chord. It goes by the same path as the left hand
 *    (CMD_CHORD): the engine re-strikes the sounding notes on the new chord, so there is no gap.
 *  - HOLD (longer than [HOLD_MS]) = momentary: the band plays the chord while held and goes back to the
 *    chord before it on release (a passing chord), unless Prefs.padMomentary is off (then holding latches too).
 *  - With the arranger's chord Memory off, every button is momentary and letting go silences the
 *    pitched parts, exactly as lifting the left hand does.
 *  - Maqam: the buttons are the tonic, the ghammaz and the centres the maqam rests on (the band's drone and
 *    bass move there), then the usual modulations (→ maqam: the band moves on its next bar line,
 *    PerformController.modulate) and the return home.
 *  - The chords likely to come next are lightly outlined (never forced).
 */
object ChordPadLogic {
    const val HOLD_MS = 450L
    /** the player's choice of pad in a maqam: null = automatic (maqam buttons for maqam bands), true = maqam, false = chords */
    var maqamView by mutableStateOf<Boolean?>(null)

    /** The pad shows maqam degrees: the project is in a maqam and the band does not follow chords (or the player chose it). */
    fun isMaqam(vm: StudioViewModel): Boolean {
        val p = vm.project.value ?: return false
        if (!ChordPadModel.isMaqamScale(p.scale) || vm.perform.currentMaqam() == null) return false
        maqamView?.let { return it }
        val id = vm.arranger.ui.value.styleId
        val style = (vm.arranger as? ArrangerControllerImpl)?.style?.takeIf { it.id == id } ?: StyleLibrary.byId(id)
        return style == null || !style.chordFollow
    }

    /** The buttons for the project's key and scale now (re-ordered when the key or scale changes). */
    fun buttons(vm: StudioViewModel): List<PadButton> {
        val p = vm.project.value ?: return emptyList()
        val hebrew = vm.ui.value.hebrew
        if (isMaqam(vm)) {
            val m = vm.perform.currentMaqam()!!
            return ChordPadModel.maqam(m, p.keyRoot, p.tuning(), hebrew, vm.perform.modulationSuggestions(), vm.perform.homeMaqamId())
        }
        return ChordPadModel.western(p.keyRoot, p.scale)
    }

    fun suggestions(vm: StudioViewModel, pad: List<PadButton>, current: Chord?): Set<String> {
        val p = vm.project.value ?: return emptySet()
        return if (pad.any { it.kind == Kind.TONIC }) ChordPadModel.maqamSuggestions(current, pad)
        else ChordPadModel.suggestions(current, p.keyRoot, p.scale, pad)
    }

    /** Finger down on [b]: the band takes it now. Returns the chord the band had before (for a momentary hold). */
    fun press(vm: StudioViewModel, b: PadButton): Chord? {
        val before = vm.arranger.ui.value.chord
        if (!vm.audio.isRunning || vm.arranger.ui.value.styleId.isEmpty()) vm.perform.ensureReady()
        if (b.modulateTo != null) { vm.perform.modulate(b.modulateTo); return before }
        val c = b.chord ?: return before
        vm.arranger.padChord(c)
        return before
    }

    /** Finger up after [heldMs]: latch (nothing to do), or go back / let go for a momentary press. */
    fun release(vm: StudioViewModel, b: PadButton, before: Chord?, heldMs: Long) {
        if (b.chord == null) return
        val a = vm.arranger.ui.value
        when {
            !a.memory -> vm.arranger.padChord(null)
            heldMs >= HOLD_MS && vm.prefs.padMomentary && before != null && a.chord == b.chord -> vm.arranger.padChord(before)
        }
    }
}

@Composable
fun ChordPadContent(vm: StudioViewModel, vertical: Boolean, modifier: Modifier = Modifier) {
    val arr by vm.arranger.ui.collectAsState()
    val project by vm.project.collectAsState()
    val ui by vm.ui.collectAsState()
    val perf = vm.perform
    val maqam = remember(arr.styleId, project?.scale, project?.keyRoot, ChordPadLogic.maqamView, perf.modulatingTo, ui.hebrew) { ChordPadLogic.isMaqam(vm) }
    val pad = remember(arr.styleId, project?.keyRoot, project?.scale, project?.customCents, project?.school, ChordPadLogic.maqamView, perf.modulatingTo, ui.hebrew) { ChordPadLogic.buttons(vm) }
    val cur = arr.chord
    val hints = remember(pad, cur) { ChordPadLogic.suggestions(vm, pad, cur) }
    val curPacked = cur?.let { ChordDetector.pack(it) }
    val canChoose = project?.scale?.let { ChordPadModel.isMaqamScale(it) } == true && perf.currentMaqam() != null

    @Composable
    fun button(b: PadButton, m: Modifier) = PadKey(vm, b, active = b.chord != null && b.chord.let { ChordDetector.pack(it) } == curPacked,
        waiting = b.modulateTo != null && b.modulateTo == perf.modulatingTo, hinted = b.id in hints, modifier = m)

    // chord names are Latin letters: the buttons read left to right in Hebrew too (the group titles keep the app's side)
    val outer = LocalLayoutDirection.current
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        Column(modifier.testTag("chordpad").background(C.bg).padding(4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            // the maqam / chords choice: its own row in landscape; in portrait at the end of the buttons' row (rarely changed)
            if (canChoose && vertical) Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                ViewChip(stringResource(R.string.pad_view_maqam), maqam, "pad.view.maqam", Modifier.weight(1f)) { ChordPadLogic.maqamView = true }
                ViewChip(stringResource(R.string.pad_view_chords), !maqam, "pad.view.chords", Modifier.weight(1f)) { ChordPadLogic.maqamView = false }
            }
            val groups: List<Pair<Int, List<PadButton>>> = if (maqam) listOf(
                R.string.pad_group_centres to pad.filter { it.chord != null },
                R.string.pad_group_moves to pad.filter { it.modulateTo != null },
            ) else listOf(
                R.string.pad_group_scale to pad.filter { it.kind == Kind.DEGREE },
                R.string.pad_group_major to pad.filter { it.kind == Kind.MAJOR },
                R.string.pad_group_minor to pad.filter { it.kind == Kind.MINOR },
                R.string.pad_group_seventh to pad.filter { it.kind == Kind.SEVENTH },
                R.string.pad_group_dim to pad.filter { it.kind == Kind.DIMINISHED },
            )
            if (vertical) {
                // landscape, beside the keyboard: a column of two buttons per row, the key's own chords on top
                Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    for ((title, list) in groups) {
                        if (list.isEmpty()) continue
                        GroupTitle(stringResource(title), Modifier.fillMaxWidth(), end = outer == LayoutDirection.Rtl)
                        for (row in list.chunked(if (maqam) 1 else 2)) Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            for (b in row) button(b, Modifier.weight(1f).height(54.dp))
                            if (row.size == 1 && !maqam) Box(Modifier.weight(1f))
                        }
                    }
                }
            } else {
                // portrait, above the keyboard. A maqam: one row that scrolls sideways (the centres, then the moves, then the
                // maqam / chords choice). Western chords: the first group fills a row; the others scroll in a second row.
                val (first, rest) = groups.first() to groups.drop(1)
                @Composable
                fun viewChips() {
                    if (!canChoose) return
                    ViewChip(stringResource(R.string.pad_view_maqam), maqam, "pad.view.maqam", Modifier.width(76.dp).height(if (maqam) 58.dp else 50.dp)) { ChordPadLogic.maqamView = true }
                    ViewChip(stringResource(R.string.pad_view_chords), !maqam, "pad.view.chords", Modifier.width(76.dp).height(if (maqam) 58.dp else 50.dp)) { ChordPadLogic.maqamView = false }
                }
                if (maqam) Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                    for (b in first.second) button(b, Modifier.widthIn(min = 92.dp).height(58.dp))
                    for ((title, list) in rest) {
                        if (list.isEmpty()) continue
                        GroupTitle(stringResource(title), Modifier.width(64.dp))
                        for (b in list) button(b, Modifier.widthIn(min = 92.dp).height(58.dp))
                    }
                    viewChips()
                } else {
                    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        for (b in first.second) button(b, Modifier.widthIn(min = 52.dp).height(58.dp))
                    }
                    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                        for ((title, list) in rest) {
                            if (list.isEmpty()) continue
                            GroupTitle(stringResource(title), Modifier.width(56.dp))
                            for (b in list) button(b, Modifier.widthIn(min = 52.dp).height(50.dp))
                        }
                        viewChips()
                    }
                }
            }
        }
    }
}

@Composable
private fun GroupTitle(text: String, modifier: Modifier = Modifier, end: Boolean = false) =
    Text(text, modifier.padding(horizontal = 2.dp), color = C.text3, fontSize = 11.sp, maxLines = 2, overflow = TextOverflow.Ellipsis,
        textAlign = if (end) TextAlign.End else TextAlign.Start)

@Composable
private fun ViewChip(label: String, on: Boolean, tag: String, modifier: Modifier, onClick: () -> Unit) {
    Box(modifier.heightIn(min = 48.dp).clip(studio.nigun.ui.theme.Shapes.small)
        .then(if (on) Modifier.background(C.sage) else Modifier.panel(8.dp))
        .pointerInput(tag) { detectTapGestures { onClick() } }
        .semantics { role = Role.Button; contentDescription = label; if (on) stateDescription = "on"; onClick { onClick(); true } }
        .testTag(tag), contentAlignment = Alignment.Center) {
        Text(label, color = if (on) C.bg else C.text, fontSize = 13.sp)
    }
}

/** One big button: the chord (or note) name large, its degree or role small under it. */
@Composable
private fun PadKey(vm: StudioViewModel, b: PadButton, active: Boolean, waiting: Boolean, hinted: Boolean, modifier: Modifier) {
    var pressed by remember { mutableStateOf(false) }
    val bg: Color? = when { active -> C.brass; waiting -> C.copper; pressed -> null; else -> null }
    val fg = if (active || waiting) C.onBrass else C.text
    val radius: Dp = 10.dp
    Column(
        modifier
            .clip(RoundedCornerShape(radius))
            .then(if (bg != null) Modifier.background(bg) else Modifier.panel(radius, pressed))
            .then(if (hinted && !active) Modifier.border(2.dp, C.sage.copy(alpha = 0.75f), RoundedCornerShape(radius)) else Modifier)
            .pointerInput(b) {
                detectTapGestures(onPress = {
                    pressed = true
                    val t0 = System.currentTimeMillis()
                    val before = ChordPadLogic.press(vm, b)
                    tryAwaitRelease()
                    pressed = false
                    ChordPadLogic.release(vm, b, before, System.currentTimeMillis() - t0)
                })
            }
            .semantics {
                role = Role.Button
                contentDescription = b.label + (if (b.sub.isNotEmpty()) ", " + b.sub else "")
                if (active) stateDescription = "on" else if (hinted) stateDescription = "suggested"
                onClick { val before = ChordPadLogic.press(vm, b); ChordPadLogic.release(vm, b, before, 0); true }
            }
            .testTag("pad." + b.id)
            .padding(horizontal = 6.dp, vertical = 3.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Text(b.label, color = fg, fontSize = if (b.label.length > 6 || b.modulateTo != null) 16.sp else 20.sp, fontWeight = FontWeight.Bold, maxLines = 1,
            overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center, style = MaterialTheme.typography.titleMedium)
        if (b.sub.isNotEmpty()) Text(b.sub, color = if (active || waiting) fg.copy(alpha = 0.8f) else C.text2, fontSize = 10.sp, maxLines = 1,
            overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center)
    }
}
