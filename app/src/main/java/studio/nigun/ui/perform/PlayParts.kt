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
fun QuarterToneRow(vm: StudioViewModel, modifier: Modifier = Modifier) { Box(modifier) }

/**
 * The melody keyboard in [KeyboardLayout.MAQAM] or [KeyboardLayout.QUARTER24] (the PIANO layout is
 * [ScrollKeyboard]). Plays through [pc] like the piano keyboard does.
 */
@Composable
fun MaqamKeyboard(vm: StudioViewModel, pc: Player, layout: KeyboardLayout, modifier: Modifier = Modifier) { Box(modifier) }

/**
 * The chord buttons: the default way to steer the band. [vertical] = a column (landscape, beside the
 * keyboard), else a grid of rows above the keyboard. Western: degrees of the current scale first, then
 * major, minor, sevenths, diminished. Maqam: tonic, ghammaz, jins centres and the usual moves.
 */
@Composable
fun ChordPad(vm: StudioViewModel, vertical: Boolean, modifier: Modifier = Modifier) = ChordPadContent(vm, vertical, modifier)

/**
 * Switches [studio.nigun.ui.perform.PerformController.keyboardLayout] (piano / maqam / 24 quarter
 * tones). Placed in the keyboard row above the keys, at the start of the quarter-tone row (landscape)
 * or after the octave buttons (portrait); height about 40–48 dp, width its own. Draws nothing until filled in.
 */
@Composable
fun KeyboardLayoutSwitch(vm: StudioViewModel, modifier: Modifier = Modifier) { Box(modifier) }

/**
 * How far the bend wheel and slides reach (so a quarter tone is reachable by finger). Placed in the
 * Play screen's More drawer as one full-width card: draw your own title and one-line hint (use
 * [DrawerItem] for the drawer's look). Draws nothing until filled in.
 */
@Composable
fun BendRangeSetting(vm: StudioViewModel, modifier: Modifier = Modifier) { Box(modifier) }
