package studio.nigun.ui.perform

import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import studio.nigun.StudioViewModel
import studio.nigun.ui.instruments.Player

/*
 * Round 5 contract between the Play-screen pieces. The Play screen layout (portrait and the dedicated
 * landscape layout) places these; each is owned and filled in by one piece of work:
 *
 *  - KeyboardLayout, QuarterToneRow, MaqamKeyboard: quarter tones in the hands (owner: keyboards/tuning)
 *  - ChordPad: the chord buttons (owner: chord pad)
 *
 * Until filled in they draw nothing, so every caller compiles and the screen still works.
 */

/** What the melody keyboard shows. */
enum class KeyboardLayout {
    /** the 88-key piano, tuned to the maqam, its quarter-tone keys marked */
    PIANO,
    /** only the maqam's notes, big and evenly spaced, tonic and ghammaz marked */
    MAQAM,
    /** all 24 quarter tones per octave, in a readable layout */
    QUARTER24,
}

/**
 * The row of quarter-tone buttons (as on oriental arranger keyboards): one per degree, each lowers
 * or raises its degree by a quarter tone while playing. Height: about 48 dp; draws nothing when empty.
 */
@Composable
fun QuarterToneRow(vm: StudioViewModel, modifier: Modifier = Modifier) = QuarterToneButtons(vm, modifier)

/**
 * The melody keyboard in [KeyboardLayout.MAQAM] or [KeyboardLayout.QUARTER24] (the PIANO layout is
 * [ScrollKeyboard]). Plays through [pc] like the piano keyboard does.
 */
@Composable
fun MaqamKeyboard(vm: StudioViewModel, pc: Player, layout: KeyboardLayout, modifier: Modifier = Modifier) {
    if (layout == KeyboardLayout.PIANO) Box(modifier) else LayoutKeyboard(vm, pc, layout, modifier)
}

/**
 * The choice of melody keyboard (piano / the maqam's notes / 24 quarter tones), about 40 dp high; the
 * Play screen shows [MaqamKeyboard] for the last two and [ScrollKeyboard] for the piano. Kept in Prefs.
 */
@Composable
fun KeyboardLayoutSwitch(vm: StudioViewModel, modifier: Modifier = Modifier) = LayoutSwitch(vm, modifier)

/**
 * The bend wheel's range (a quarter tone, a semitone, a whole tone, an octave), for the More drawer or the
 * settings; kept in Prefs. The wheel sends `vm.perform.bendSemis(throw)` (throw -1..1).
 */
@Composable
fun BendRangeSetting(vm: StudioViewModel, modifier: Modifier = Modifier) = BendRange(vm, modifier)

/**
 * The chord buttons: the default way to steer the band. [vertical] = a column (landscape, beside the
 * keyboard), else a grid of rows above the keyboard. Western: degrees of the current scale first, then
 * major, minor, sevenths, diminished. Maqam: tonic, ghammaz, jins centres and the usual moves.
 */
@Composable
fun ChordPad(vm: StudioViewModel, vertical: Boolean, modifier: Modifier = Modifier) = ChordPadContent(vm, vertical, modifier)

