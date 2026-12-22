package studio.nigun.ui.perform

import android.content.res.Configuration
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.foundation.systemGestureExclusion
import studio.nigun.R
import studio.nigun.RecState
import studio.nigun.Screen
import studio.nigun.StudioViewModel
import studio.nigun.arranger.ChordMode
import studio.nigun.arranger.SectionKind
import studio.nigun.arranger.StyleLibrary
import studio.nigun.instruments.Presets
import studio.nigun.ui.components.*
import studio.nigun.ui.instruments.LiveSink
import studio.nigun.ui.instruments.Player
import studio.nigun.ui.screens.scaleLabel
import studio.nigun.ui.theme.C
import studio.nigun.ui.theme.LcdStyle
import studio.nigun.ui.theme.NumberStyle

/** Sends the keyboard to the band: left of the split = chords, right = the melody instrument. */
open class PerformSink(vm: StudioViewModel) : LiveSink(vm) {
    override fun noteOn(note: Int, velocity: Float) = vm.perform.keyDown(note, velocity)
    override fun noteOff(note: Int) = vm.perform.keyUp(note)
    override fun vibrato(depth: Float) = vm.audio.vibrato(PerformSlots.LIVE_SLOT, depth)
    override fun sustain(on: Boolean) = vm.audio.sustain(PerformSlots.LIVE_SLOT, on)
    override fun bend(semis: Float) = vm.audio.bend(PerformSlots.LIVE_SLOT, semis)
    /** the glide of a finger sliding along the keys: the melody instrument's slot, not the selected track's */
    override fun slide(seconds: Float) = vm.audio.slide(PerformSlots.LIVE_SLOT, seconds)
    override fun allOff() { vm.arranger.panic(); vm.audio.allNotesOff() }
}

/**
 * Set by the app around the Play screen when the screen hides the app's tab rail (landscape, full
 * screen): opens the tabs. Null when the tabs are on screen anyway.
 */
val LocalOpenTabs = staticCompositionLocalOf<(() -> Unit)?> { null }

/** The Play screen's own state, kept across rotation (the layouts change, this does not). */
private class PlayCtx(val vm: StudioViewModel, val pc: Player) {
    var picker by mutableStateOf<Picker?>(null)
    var settingSplit by mutableStateOf(false)
    var drawer by mutableStateOf(false)
    var searching by mutableStateOf(false)
    var modulating by mutableStateOf(false)
}

/**
 * Landscape keyboard: at least three octaves (21 white keys) across whatever width is left, keys never
 * narrower than that; with room to spare (chord buttons hidden) more keys of [LAND_KEY_DP] or more.
 */
internal const val LAND_MIN_WHITES = KeySize.LAND_MIN_WHITES
internal const val LAND_KEY_DP = KeySize.LAND_KEY_DP
/** Landscape chord-button column: two 86 dp buttons per row ("Bbdim7" needs 82) (one per row in a maqam) beside the keyboard. */
internal const val LAND_PAD_DP = 184

/**
 * The home of the app: an instrument ready to play with a band behind it. Everything a player
 * needs is on this one screen: instrument, style, Start/Stop, tempo, Intro/A-D/Fill/Break/Ending,
 * record, the balance of band, drums and melody, chord buttons, quarter-tone buttons and a big keyboard.
 *
 * Landscape is the main playing mode and has its own layout (two thin control rows, chord buttons
 * on the left, the keyboard filling the rest); portrait stacks the same pieces. Rotating only swaps
 * the layout: this composable, its player and the band stay as they are (see [PlayCtx]).
 */
@Composable
fun PerformScreen(vm: StudioViewModel, sink: LiveSink? = null) {
    val project by vm.project.collectAsState()
    val ui by vm.ui.collectAsState()
    val arr by vm.arranger.ui.collectAsState()
    val p = project ?: return
    val landscape = LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE
    val haptics = rememberHaptics()
    val pc = remember { Player(vm, sink ?: PerformSink(vm), haptics) }
    pc.project = p
    pc.track = null
    // a finger sliding along the keys glides on an instrument that plays one note at a time (Glide, beside the bend wheel)
    pc.slideOn = vm.perform.glideActive
    val ctx = remember { PlayCtx(vm, pc) }
    val window = vm.perform.window
    // portrait: the upper keyboard is the right hand's, so it starts at the split (the chord zone has its own keyboard)
    LaunchedEffect(landscape, arr.split, arr.chordMode) {
        if (!landscape && arr.chordMode != ChordMode.OFF && window.first < Piano88.whiteIndex(arr.split)) window.first = Piano88.whiteIndex(arr.split).toFloat().coerceAtMost(window.maxFirst)
    }
    // a rotation swaps the keyboards under the fingers: let go of what they held (the band plays on)
    var lastOrientation by remember { mutableStateOf(landscape) }
    LaunchedEffect(landscape) { if (lastOrientation != landscape) { pc.releaseAll(); lastOrientation = landscape } }
    val songMode = vm.perform.songMode
    var songPlaying by remember { mutableStateOf(false) }
    LaunchedEffect(songMode) { while (songMode && studio.nigun.ui.theme.LiveUi.enabled) { androidx.compose.runtime.withFrameNanos { }; songPlaying = vm.playing } }
    LaunchedEffect(Unit) { studio.nigun.StartupTrace.section("perform.ensureReady") { vm.perform.ensureReady() } }
    // round 6: the accompanist listens every frame (while on, or while a free taqsim answers)
    val listening = vm.perform.listen.enabled || vm.perform.taqsim != null
    LaunchedEffect(listening) { while (listening && studio.nigun.ui.theme.LiveUi.enabled) { androidx.compose.runtime.withFrameNanos { }; vm.perform.listenTick() } }
    val shownArr = if (songMode) arr.copy(running = if (songPlaying) 1 else 0) else arr

    Box(Modifier.fillMaxSize()) {
        if (landscape) PerformLandscape(ctx, p, arr, shownArr, ui.hebrew, ui.rec != RecState.IDLE)
        else PerformPortrait(ctx, p, arr, shownArr, ui.hebrew, ui.rec != RecState.IDLE)
        ListenCard(vm, Modifier.align(Alignment.TopCenter).padding(top = if (landscape) 104.dp else 150.dp, start = 12.dp, end = 12.dp))
    }

    if (ctx.searching) studio.nigun.ui.search.SearchSheet(vm) { ctx.searching = false }
    if (ctx.modulating) ModulationSheet(vm, ui.hebrew) { ctx.modulating = false }
    if (ctx.drawer) MoreDrawer(vm, arr, landscape, onClose = { ctx.drawer = false }, onSplit = { ctx.drawer = false; ctx.settingSplit = true }, onModulate = { ctx.drawer = false; ctx.modulating = true })
    when (ctx.picker) {
        Picker.INSTRUMENT -> InstrumentPicker(vm, ui.hebrew, onDismiss = { ctx.picker = null })
        Picker.STYLE -> StylePicker(vm, ui.hebrew, onDismiss = { ctx.picker = null })
        null -> {}
    }
    DisposableEffect(Unit) { onDispose { pc.releaseAll(); vm.arranger.panic() } }
}

/** Portrait: the pieces stacked, the keyboard (or chord keyboard) taking what is left. */
@Composable
private fun PerformPortrait(ctx: PlayCtx, p: studio.nigun.model.Project, arr: studio.nigun.arranger.ArrangerUi, shownArr: studio.nigun.arranger.ArrangerUi, hebrew: Boolean, recording: Boolean) {
    val vm = ctx.vm
    val chordZone = arr.chordMode != ChordMode.OFF
    val padShown = vm.perform.chordPadShown
    // Six rows at most above the keys (docs/PLAYING_EASE.md): scenes; instrument, style, maqam, More; A-D, Fill, Ending;
    // Start, Record and the octave buttons; the quarter tones; the chord (or maqam) buttons in one row. The layout
    // switch joins them only when a layout other than the piano is on (always in More); Listen is in More; the
    // chord buttons' switch sits on top of the bend wheel, as in landscape; the hint lies over the keys.
    Column(Modifier.fillMaxSize().background(C.bg).padding(horizontal = 6.dp, vertical = 3.dp).testTag("pf.layout.port"), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        if (!vm.prefs.onboardingDone) FirstRunGuide(vm)
        // ---- one tap: a whole setup (instrument, band, tempo, maqam, balance, hall)
        SceneRow(vm, Modifier.fillMaxWidth()) { ctx.searching = true }
        // ---- what you use while playing: instrument, style, maqam (or chord), and "more"; names on up to two lines
        Row(Modifier.fillMaxWidth().height(56.dp), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
            InstrumentChip(ctx, hebrew, Modifier.weight(1.05f), compact = true, twoLines = true)
            StyleChip(ctx, p, arr, hebrew, Modifier.weight(1.15f), compact = true, twoLines = true)
            ChordOrMaqam(ctx, arr, hebrew, Modifier.weight(if (arr.running != 0) 1.35f else 1f), compact = true, twoLines = true)
            MoreButton(Modifier.width(52.dp)) { ctx.drawer = true }
        }
        // ---- A-D, Fill, Ending (Intro, Break and Sync are in "more")
        SectionPanel(vm, shownArr, landscape = false, record = null)
        // ---- the big Start/Stop, Record, and where the keyboard is on the 88 keys
        Row(Modifier.fillMaxWidth().height(56.dp), horizontalArrangement = Arrangement.spacedBy(5.dp), verticalAlignment = Alignment.CenterVertically) {
            StartStop(shownArr.running, Modifier.weight(1.45f)) { if (shownArr.running == 0) vm.perform.start(intro = false) else vm.perform.stop(ending = false) }
            RecordButton(recording, Modifier.weight(1f)) { vm.perform.toggleRecord() }
            OctaveNav(ctx, arr, Modifier.weight(2.1f).fillMaxHeight())
        }
        // ---- what the keyboard shows, when it is not the piano (always in More)
        if (vm.perform.keyboardLayout != KeyboardLayout.PIANO) KeyboardLayoutSwitch(vm, Modifier.fillMaxWidth())
        // ---- quarter tones, one button per degree
        QuarterToneRow(vm, Modifier.fillMaxWidth().height(60.dp))
        // ---- the chord buttons: one row in a maqam (centres, then moves), two for western chords
        if (padShown) ChordPad(vm, vertical = false, Modifier.fillMaxWidth().heightIn(max = 180.dp).testTag("pf.chordPad"))
        // ---- the keyboard (keys always left-to-right, also in Hebrew)
        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
            Row(Modifier.fillMaxWidth().weight(1f), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                BendColumn(ctx, Modifier.width(52.dp).fillMaxHeight(), padToggle = true)
                Column(Modifier.weight(1f).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    KeyboardArea(ctx, arr, landscape = false, Modifier.fillMaxWidth().weight(1f))
                    // a second keyboard for the left hand, ending at the split (when the chord buttons are put away)
                    if (chordZone && !padShown && vm.perform.keyboardLayout == KeyboardLayout.PIANO) {
                        val left = remember { KeyWindow() }
                        LaunchedEffect(arr.split, left.visible) { left.first = (Piano88.whiteIndex(arr.split - 1) + 1 - left.visible).coerceIn(0f, left.maxFirst) }
                        Box(Modifier.fillMaxWidth().weight(0.8f).clip(studio.nigun.ui.theme.Shapes.medium)) {
                            ScrollKeyboard(ctx.pc, left, split = arr.split, targetWhiteWidth = 38.dp, setSplit = splitSetter(ctx), tag = "perform.leftKeys")
                            ZoneTag(stringResource(R.string.pf_chord_zone), Modifier.align(Alignment.TopStart))
                        }
                    }
                }
            }
        }
    }
}

/**
 * Landscape, the main playing mode, full screen. Two thin rows on top (scenes, record, more; then instrument,
 * style, maqam/chord, tempo, A–D, Fill, Ending, Start/Stop), the keyboard row (octave,
 * layout, quarter-tone buttons), then the playing surface: chord buttons under the left hand, bend
 * and sustain, and the keyboard across the rest.
 */
@Composable
private fun PerformLandscape(ctx: PlayCtx, p: studio.nigun.model.Project, arr: studio.nigun.arranger.ArrangerUi, shownArr: studio.nigun.arranger.ArrangerUi, hebrew: Boolean, recording: Boolean) {
    val vm = ctx.vm
    val padShown = vm.perform.chordPadShown
    val openTabs = LocalOpenTabs.current
    Column(Modifier.fillMaxSize().background(C.bg).padding(horizontal = 4.dp, vertical = 2.dp).testTag("pf.layout.land"), verticalArrangement = Arrangement.spacedBy(3.dp)) {
        // ---- row 1: the app's other screens, search, scenes, record, more
        Row(Modifier.fillMaxWidth().height(48.dp), horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
            if (openTabs != null) TabsButton(Modifier.width(60.dp)) { openTabs() }
            SceneRow(vm, Modifier.weight(1f)) { ctx.searching = true }
            ListenChip(vm, Modifier.width(104.dp))
            RecordButton(recording, Modifier.width(104.dp)) { vm.perform.toggleRecord() }
            MoreButton(Modifier.width(56.dp)) { ctx.drawer = true }
        }
        // ---- row 2: everything pressed while playing
        Row(Modifier.fillMaxWidth().height(48.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            // weights: A-D get at least 48 dp each at 891 dp
            InstrumentChip(ctx, hebrew, Modifier.weight(1.25f), compact = true)
            StyleChip(ctx, p, arr, hebrew, Modifier.weight(1.15f), compact = true)
            ChordOrMaqam(ctx, arr, hebrew, Modifier.weight(1.4f), compact = true)
            TempoChip(vm, p, arr, Modifier.weight(0.7f))
            SectionPanel(vm, shownArr, landscape = true, record = null, modifier = Modifier.weight(5.0f))
        }
        if (!vm.prefs.onboardingDone) FirstRunGuide(vm)
        // ---- row 3: what the keyboard shows and where; the quarter-tone buttons. Left to right also in Hebrew,
        // like the keys under it: the octave-down button sits on the low side of the keys, octave-up on the high side
        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
            Row(Modifier.fillMaxWidth().heightIn(min = 48.dp), horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                CompositionLocalProvider(LocalLayoutDirection provides if (hebrew) LayoutDirection.Rtl else LayoutDirection.Ltr) { KeyboardLayoutSwitch(vm, Modifier.width(216.dp)) }
                OctaveNav(ctx, arr, Modifier.width(250.dp).height(48.dp))
                QuarterToneRow(vm, Modifier.weight(1f))
            }
        }
        // ---- the playing surface (left to right also in Hebrew, like the keys)
        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
            Row(Modifier.fillMaxWidth().weight(1f).systemGestureExclusion(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                if (padShown) ChordPad(vm, vertical = true, Modifier.width(LAND_PAD_DP.dp).fillMaxHeight().testTag("pf.chordPad"))
                BendColumn(ctx, Modifier.width(52.dp).fillMaxHeight(), padToggle = true)
                KeyboardArea(ctx, arr, landscape = true, Modifier.weight(1f).fillMaxHeight())
            }
        }
    }
}

/** The one-line hint is for someone who has not played yet: it goes once a key has been played. */
private fun showHint(vm: StudioViewModel) = vm.perform.melodyNotes == 0

/** The keyboard-layout switch on the portrait Play screen: in a maqam, or when a layout other than the piano is on (always in More). */
private fun layoutSwitchOnScreen(vm: StudioViewModel) = vm.perform.currentMaqam() != null || vm.perform.keyboardLayout != KeyboardLayout.PIANO

private fun splitSetter(ctx: PlayCtx): ((Int) -> Unit)? =
    if (ctx.settingSplit) { n -> ctx.vm.arranger.setSplit(n); ctx.settingSplit = false } else null

/** The melody keyboard (piano, or the maqam / 24-tone layouts), with its overlays. */
@Composable
private fun KeyboardArea(ctx: PlayCtx, arr: studio.nigun.arranger.ArrangerUi, landscape: Boolean, modifier: Modifier) {
    val vm = ctx.vm
    val chordZone = arr.chordMode != ChordMode.OFF
    val layout = vm.perform.keyboardLayout
    BoxWithConstraints(modifier.clip(studio.nigun.ui.theme.Shapes.medium)) {
        if (layout == KeyboardLayout.PIANO) {
            // round 6: wide keys by default (about 9.5 mm on the S25 Ultra), three octaves on request (More, "Keys");
            // the strip on top moves the keys (drag; a quick swipe = an octave), and the keys follow the hand
            val kbWidth = maxWidth
            val whites = KeySize.whites(vm.perform.keySize, kbWidth.value, landscape)
            // left-hand chords on big keys (landscape): the split sits a third in from the left, like on an arranger
            // keyboard (chord zone under the left hand, melody under the right); the keys then stay put
            val anchor = landscape && chordZone && vm.perform.keySize == KeySize.COMFORT
            LaunchedEffect(anchor, arr.split, whites) {
                if (anchor) vm.perform.window.first = (Piano88.whiteIndex(arr.split) - Math.round(whites * 0.35f)).toFloat().coerceIn(0f, (Piano88.whiteCount - whites).coerceAtLeast(0f))
            }
            Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                KeyRail(vm.perform.window, Modifier.height(RAIL_DP.dp), vm.ui.collectAsState().value.hebrew, stringResource(R.string.pf_rail))
                Box(Modifier.fillMaxWidth().weight(1f)) {
                    ScrollKeyboard(ctx.pc, vm.perform.window, split = if (chordZone) arr.split else null, targetWhiteWidth = kbWidth / whites,
                        setSplit = splitSetter(ctx), whites = whites, follow = !chordZone)
                    if (chordZone && landscape) ZoneTag(stringResource(R.string.pf_chord_zone), Modifier.align(Alignment.TopStart))
                }
            }
        } else MaqamKeyboard(vm, ctx.pc, layout, Modifier.fillMaxSize())
        // landscape has no room for the one-line hint above: say it over the keys until the band starts
        if (layout == KeyboardLayout.PIANO && vm.prefs.onboardingDone && (arr.running == 0 || !landscape) && showHint(vm))
            Text(stringResource(if (arr.chordMode == ChordMode.OFF) (if (arr.running == 0) R.string.pf_hint_stopped_pad else R.string.pf_hint_running_pad) else if (arr.running == 0) R.string.pf_hint_stopped else R.string.pf_hint_running), Modifier.align(Alignment.TopCenter).padding(top = (RAIL_DP + 8).dp).widthIn(max = 520.dp)
                .background(C.surface.copy(alpha = 0.85f), studio.nigun.ui.theme.Shapes.small).padding(horizontal = 10.dp, vertical = 4.dp).testTag("pf.hint"),
                color = C.text2, style = MaterialTheme.typography.bodySmall.copy(textDirection = androidx.compose.ui.text.style.TextDirection.Content), maxLines = 3, textAlign = TextAlign.Center)
        if (ctx.settingSplit) SplitPrompt(Modifier.align(Alignment.Center))
        LoadingPill(vm, Modifier.align(Alignment.TopEnd).padding(6.dp))
    }
}

/** Bend wheel and sustain; in landscape also the switch that shows or hides the chord buttons; Glide for one-note-at-a-time instruments. */
@Composable
private fun BendColumn(ctx: PlayCtx, modifier: Modifier, padToggle: Boolean) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        if (padToggle) ChordPadToggle(ctx.vm, Modifier.fillMaxWidth().height(48.dp))
        BendWheel(Modifier.fillMaxWidth().weight(1f), stringResource(R.string.pf_bend), { ctx.vm.perform.bendSemis(it) }) { ctx.pc.sink.bend(it) }
        // only where it changes the sound: an instrument that plays one note at a time (violin, ney, clarinet, voice, leads)
        if (ctx.vm.perform.melodyGlides && ctx.vm.perform.keyboardLayout != KeyboardLayout.QUARTER24) GlideToggle(ctx.vm, Modifier.fillMaxWidth().height(48.dp))
        SustainButton(Modifier.fillMaxWidth().height(56.dp), stringResource(R.string.pf_sustain)) { ctx.pc.sink.sustain(it) }
    }
}

/** Height of the strip over the piano keys that moves them (KeyRail). */
internal const val RAIL_DP = 22

/** Glide on: a finger sliding along the keys glides from note to note (legato); off: every key is struck anew. */
@Composable
private fun GlideToggle(vm: StudioViewModel, modifier: Modifier) {
    val on = vm.perform.glide
    val desc = stringResource(R.string.pf_glide_desc)
    Box(
        modifier.clip(studio.nigun.ui.theme.Shapes.medium).background(if (on) C.sage else C.surface2)
            .clickable(role = Role.Switch) { vm.perform.glide = !on }
            .semantics { contentDescription = desc; stateDescription = if (on) "on" else "off" }.testTag("pf.glide"),
        contentAlignment = Alignment.Center,
    ) { FitText(stringResource(R.string.pf_glide), color = if (on) C.onSage else C.text, style = MaterialTheme.typography.labelSmall, minScale = 0.6f) }
}

/** Shows or hides the chord buttons (hidden: the whole width is keyboard). */
@Composable
private fun ChordPadToggle(vm: StudioViewModel, modifier: Modifier) {
    val on = vm.perform.chordPadShown
    val desc = stringResource(if (on) R.string.pf_pad_hide else R.string.pf_pad_show)
    Box(
        modifier.clip(studio.nigun.ui.theme.Shapes.medium).background(if (on) C.sage else C.surface2)
            .clickable(role = Role.Switch) { vm.perform.chordPadShown = !on }
            .semantics { contentDescription = desc; stateDescription = if (on) "on" else "off" }.testTag("pf.padToggle"),
        contentAlignment = Alignment.Center,
    ) { FitText(stringResource(R.string.pf_pad), color = if (on) C.onSage else C.text, style = MaterialTheme.typography.labelSmall, minScale = 0.6f) }
}

/** ◀ the 88 keys in miniature ▶ */
@Composable
private fun OctaveNav(ctx: PlayCtx, arr: studio.nigun.arranger.ArrangerUi, modifier: Modifier) {
    val window = ctx.vm.perform.window
    // left to right in every language, like the keys and the map of the 88 keys between the buttons
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        Row(modifier, horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
            StudioButton(Modifier.size(48.dp).testTag("pf.octDown"), label = "◀", description = stringResource(R.string.pf_octave_down)) { window.octave(-1) }
            KeyMiniMap(window, ctx.pc, Modifier.weight(1f), split = if (arr.chordMode != ChordMode.OFF) arr.split else null, description = stringResource(R.string.pf_keymap))
            StudioButton(Modifier.size(48.dp).testTag("pf.octUp"), label = "▶", description = stringResource(R.string.pf_octave_up)) { window.octave(1) }
        }
    }
}

@Composable
private fun InstrumentChip(ctx: PlayCtx, hebrew: Boolean, modifier: Modifier, compact: Boolean = false, twoLines: Boolean = false) =
    ChipButton(stringResource(R.string.pf_instrument), Presets.byId(ctx.vm.perform.melodyPresetId)?.name(hebrew) ?: "—", if (compact) null else Glyph.KEYS,
        modifier.testTag("pf.instrument"), twoLines) { ctx.picker = Picker.INSTRUMENT }

@Composable
private fun StyleChip(ctx: PlayCtx, p: studio.nigun.model.Project, arr: studio.nigun.arranger.ArrangerUi, hebrew: Boolean, modifier: Modifier, compact: Boolean = false, twoLines: Boolean = false) {
    val style = StyleLibrary.byId(arr.styleId)
    ChipButton(stringResource(R.string.pf_style), if (ctx.vm.perform.songMode) stringResource(R.string.pf_song, p.name) else style?.let { if (hebrew) it.nameHe else it.nameEn } ?: "—", if (compact) null else Glyph.DRUMS,
        modifier.testTag("pf.style"), twoLines) { ctx.picker = Picker.STYLE }
}

/**
 * The maqam button, in every style: the maqam (or the plain scale) now; a tap opens the maqam sheet (any maqam,
 * the tonic, the tuning school, back to a plain scale). While a band that follows chords plays, the chord it
 * holds and the beat lights stand beside it.
 */
@Composable
private fun ChordOrMaqam(ctx: PlayCtx, arr: studio.nigun.arranger.ArrangerUi, hebrew: Boolean, modifier: Modifier, compact: Boolean = false, twoLines: Boolean = false) {
    val maqam = ctx.vm.perform.currentMaqam()
    val p = ctx.vm.project.collectAsState().value
    // two-line chips (portrait) name the maqam in the app's language (the Arabic name is in the maqam sheet)
    val value = maqam?.let { if (twoLines) studio.nigun.ui.theme.Names.local(it, hebrew) else maqamLabel(it, hebrew) }
        ?: p?.let { plainScaleName(ctx.vm, it.scale) } ?: "—"
    val chordShown = arr.running != 0 && !(maqam != null && arr.chordMode == ChordMode.OFF)
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        ChipButton(stringResource(R.string.pf_maqam), value, if (compact) null else Glyph.KEYS, Modifier.weight(1f).testTag("pf.modulate"), twoLines) { ctx.modulating = true }
        if (chordShown) ChordDisplay(arr.chord?.name(), arr.running, arr.beat, StyleLibrary.byId(arr.styleId)?.beatsPerBar ?: 4, Modifier.width(60.dp))
    }
}

/** The tempo, in the landscape strip: tap for − / + and tap-tempo (also in More). */
@Composable
private fun TempoChip(vm: StudioViewModel, p: studio.nigun.model.Project, arr: studio.nigun.arranger.ArrangerUi, modifier: Modifier) {
    var open by remember { mutableStateOf(false) }
    val bpm = arr.tempo.takeIf { it > 0 } ?: p.tempo.toInt()
    val caption = stringResource(R.string.pf_tempo)
    Box(modifier.fillMaxHeight()) {
        Column(
            Modifier.fillMaxSize().clip(studio.nigun.ui.theme.Shapes.medium).panel(studio.nigun.ui.theme.Dim.rMedium).clickable(role = Role.Button) { open = true }
                .semantics { contentDescription = "$caption: $bpm" }.testTag("pf.tempoChip"),
            horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center,
        ) {
            FitText(caption, color = C.text2, style = MaterialTheme.typography.labelSmall, minScale = 0.6f)
            Text("$bpm", color = C.text, style = NumberStyle.copy(fontSize = 18.sp), maxLines = 1)
        }
        androidx.compose.material3.DropdownMenu(open, onDismissRequest = { open = false }, containerColor = C.surface) {
            Column(Modifier.width(260.dp).padding(horizontal = 10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                TempoControl(bpm, Modifier.fillMaxWidth().height(56.dp)) { vm.perform.setTempo(it) }
                TapTempo { vm.perform.setTempo(it) }
            }
        }
    }
}

/** The way back to the app's other screens when the Play screen has the whole display. */
@Composable
private fun TabsButton(modifier: Modifier, onClick: () -> Unit) {
    val label = stringResource(R.string.pf_screens)
    Column(
        modifier.fillMaxHeight().clip(studio.nigun.ui.theme.Shapes.medium).panel(studio.nigun.ui.theme.Dim.rMedium).clickable(role = Role.Button) { onClick() }
            .semantics { contentDescription = label }.testTag("pf.tabs"),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center,
    ) {
        GlyphIcon(Glyph.HOME, C.text, size = 20.dp)
        FitText(label, color = C.text2, style = MaterialTheme.typography.labelSmall, minScale = 0.6f)
    }
}

private enum class Picker { INSTRUMENT, STYLE }

@Composable
private fun ChipButton(caption: String, value: String, glyph: Glyph?, modifier: Modifier, twoLines: Boolean = false, onClick: () -> Unit) {
    Row(
        modifier.fillMaxHeight().clip(studio.nigun.ui.theme.Shapes.medium).panel(studio.nigun.ui.theme.Dim.rMedium).clickable(role = Role.Button) { onClick() }
            .semantics { contentDescription = "$caption: $value" }.padding(horizontal = if (glyph == null) 8.dp else 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (glyph != null) { GlyphIcon(glyph, C.brass, size = 22.dp); Spacer(Modifier.width(8.dp)) }
        Column(Modifier.weight(1f)) {
            Text(caption, color = C.text2, style = MaterialTheme.typography.labelSmall, maxLines = 1)
            if (twoLines) FitText2(value, color = C.text, style = MaterialTheme.typography.labelLarge.copy(lineHeight = 15.sp))
            else FitText(value, color = C.text, style = MaterialTheme.typography.titleSmall, minScale = 0.6f)
        }
        Text("▾", color = C.text2)
    }
}

/** Up to two lines, made smaller (to 70 %) only if it would not fit; for names in the narrow portrait chips. */
@Composable
private fun FitText2(text: String, color: Color, style: androidx.compose.ui.text.TextStyle) {
    var scale by remember(text) { mutableFloatStateOf(1f) }
    Text(text, color = color, maxLines = 2, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
        style = style.copy(fontSize = style.fontSize * scale, lineHeight = style.lineHeight * scale),
        onTextLayout = { r -> if ((r.didOverflowHeight || r.hasVisualOverflow || r.lineCount > 2) && scale > 0.7f) scale = maxOf(0.7f, scale * 0.92f) })
}

/** The chord the left hand holds, large, with the beat lights under it. */
@Composable
private fun ChordDisplay(name: String?, running: Int, beat: Int, beats: Int, modifier: Modifier) {
    Column(
        modifier.fillMaxHeight().clip(studio.nigun.ui.theme.Shapes.medium).background(C.wellColor).padding(horizontal = 8.dp, vertical = 4.dp)
            .semantics { contentDescription = name ?: "—" }.testTag("pf.chord"),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center,
    ) {
        Text(name ?: "—", color = C.lcdText, style = LcdStyle.copy(fontSize = 22.sp), maxLines = 1)
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            for (i in 0 until beats.coerceIn(1, 12)) {
                val on = running == 1 && i == beat
                Box(Modifier.size(7.dp).clip(CircleShape).background(if (on) (if (i == 0) C.record else C.lcdText) else Color(0xFF3A342C)))
            }
        }
    }
}

@Composable
private fun TempoControl(bpm: Int, modifier: Modifier, onSet: (Int) -> Unit) {
    Row(modifier.fillMaxHeight().clip(studio.nigun.ui.theme.Shapes.medium).panel(studio.nigun.ui.theme.Dim.rMedium).padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        StudioButton(Modifier.size(48.dp), label = "−", description = stringResource(R.string.pf_tempo_down)) { onSet(bpm - 2) }
        Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(stringResource(R.string.pf_tempo), color = C.text2, style = MaterialTheme.typography.labelSmall, maxLines = 1)
            Text("$bpm", color = C.text, style = NumberStyle.copy(fontSize = 20.sp), modifier = Modifier.testTag("pf.tempo"))
        }
        StudioButton(Modifier.size(48.dp), label = "+", description = stringResource(R.string.pf_tempo_up)) { onSet(bpm + 2) }
    }
}

@Composable
private fun RecordButton(on: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val desc = stringResource(if (on) R.string.pf_record_stop else R.string.pf_record)
    Box(
        modifier.fillMaxHeight().clip(studio.nigun.ui.theme.Shapes.medium).background(if (on) C.record else C.surface2)
            .border(2.dp, C.record, studio.nigun.ui.theme.Shapes.medium).clickable(role = Role.Button) { onClick() }
            .semantics { contentDescription = desc; stateDescription = if (on) "on" else "off" }.testTag("pf.record"),
        contentAlignment = Alignment.Center,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(14.dp).clip(if (on) RoundedCornerShape(3.dp) else CircleShape).background(if (on) C.onRecord else C.record))
            Spacer(Modifier.width(6.dp))
            FitText(stringResource(if (on) R.string.pf_rec_on else R.string.pf_rec), color = if (on) C.onRecord else C.text, style = MaterialTheme.typography.labelLarge)
        }
    }
}

/** A B C D, Fill, Ending and the big Start/Stop (and Record): what you press while playing. */
@Composable
private fun SectionPanel(vm: StudioViewModel, arr: studio.nigun.arranger.ArrangerUi, landscape: Boolean, record: (@Composable (Modifier) -> Unit)?, modifier: Modifier = Modifier,
                         listen: (@Composable (Modifier) -> Unit)? = null) {
    val running = arr.running != 0
    val letters = listOf("A", "B", "C", "D")
    val variations: @Composable RowScope.() -> Unit = {
        letters.forEachIndexed { i, l ->
            val now = running && arr.section == SectionKind.MAIN && arr.variation == i || !running && arr.variation == i
            val queued = arr.queuedKind == SectionKind.MAIN && arr.queuedIndex == i
            SectionButton(l, now, queued, Modifier.weight(1f).testTag("pf.var$l"), stringResource(R.string.pf_variation, l)) { vm.arranger.variation(i) }
        }
    }
    val fillEnding: @Composable RowScope.(Float) -> Unit = { w ->
        SectionButton(stringResource(R.string.pf_fill), running && arr.section == SectionKind.FILL, arr.queuedKind == SectionKind.FILL, Modifier.weight(w).testTag("pf.fill")) { vm.arranger.fill() }
        SectionButton(stringResource(R.string.pf_ending), running && arr.section == SectionKind.ENDING, arr.queuedKind == SectionKind.ENDING, Modifier.weight(w).testTag("pf.ending")) {
            if (running) vm.perform.stop(ending = true)
        }
    }
    val start: @Composable (Modifier) -> Unit = { m -> StartStop(arr.running, m) { if (arr.running == 0) vm.perform.start(intro = false) else vm.perform.stop(ending = false) } }
    // landscape: one 48 dp row in the control strip; A-D at about 40 dp each, Fill/Ending/Record about 50, Start/Stop about 90
    if (landscape) Row(modifier.fillMaxHeight(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(Modifier.weight(4f).fillMaxHeight(), horizontalArrangement = Arrangement.spacedBy(3.dp)) { variations() }
        fillEnding(1.3f); start(Modifier.weight(2.2f)); record?.invoke(Modifier.weight(1.2f))
    } else Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        // portrait: what changes the music in one row (A-D about 52 dp each, Fill and Ending wider), then the big
        // Start/Stop with Record and Listen beside it
        Row(Modifier.fillMaxWidth().height(52.dp), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
            Row(Modifier.weight(4f).fillMaxHeight(), horizontalArrangement = Arrangement.spacedBy(4.dp)) { variations() }
            fillEnding(1.45f)
        }
        // (Start/Stop and Record: the row under it, placed by the portrait layout)
        if (record != null || listen != null) Row(Modifier.fillMaxWidth().height(58.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            start(Modifier.weight(1.8f)); record?.invoke(Modifier.weight(1.1f)); listen?.invoke(Modifier.weight(1f))
        }
    }
}

@Composable
private fun SectionButton(label: String, now: Boolean, queued: Boolean, modifier: Modifier, description: String = label, onClick: () -> Unit) {
    val bg = when { now -> C.brass; queued -> C.brass.copy(alpha = 0.35f); else -> C.surface2 }
    Box(
        modifier.fillMaxHeight().clip(studio.nigun.ui.theme.Shapes.medium).background(bg).border(1.dp, if (queued) C.brass else C.outline.copy(alpha = 0.4f), studio.nigun.ui.theme.Shapes.medium)
            .clickable(role = Role.Button) { onClick() }.semantics { contentDescription = description; stateDescription = if (now) "playing" else if (queued) "next" else "" },
        contentAlignment = Alignment.Center,
    ) { FitText(label, color = if (now) C.onBrass else C.text, style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold), minScale = 0.6f) }
}

@Composable
private fun StartStop(running: Int, modifier: Modifier, onClick: () -> Unit) {
    val on = running != 0
    val pulse by animateFloatAsState(if (running == 2) 0.55f else 1f, label = "sync")
    val label = stringResource(if (on) R.string.pf_stop else R.string.pf_start)
    Box(
        modifier.fillMaxHeight().clip(studio.nigun.ui.theme.Shapes.large)
            .background(Brush.verticalGradient(if (on) listOf(C.record, C.record.copy(alpha = 0.8f)) else listOf(C.sage, C.sage.copy(alpha = 0.8f))))
            .clickable(role = Role.Button) { onClick() }.semantics { contentDescription = label }.testTag("pf.start"),
        contentAlignment = Alignment.Center,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            val ink = if (on) C.onRecord else C.onSage
            GlyphIcon(if (on) Glyph.STOP else Glyph.PLAY, ink.copy(alpha = pulse), size = 26.dp)
            Spacer(Modifier.width(6.dp))
            FitText(label, color = ink, style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold))
        }
    }
}

@Composable
private fun MiniLevel(label: String, db: Float, modifier: Modifier, onChange: (Float) -> Unit) {
    Row(modifier.height(30.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, color = C.text2, style = MaterialTheme.typography.labelSmall, maxLines = 1)
        Spacer(Modifier.width(6.dp))
        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) { HSlider(db, -30f, 6f, 0f, Modifier.weight(1f), description = label, format = { String.format("%+.0f dB", it) }) { onChange(it) } }
    }
}

@Composable
private fun ZoneTag(text: String, modifier: Modifier) {
    Text(text, modifier.padding(6.dp).background(C.sage.copy(alpha = 0.85f), RoundedCornerShape(6.dp)).padding(horizontal = 6.dp, vertical = 2.dp),
        color = C.onSage, style = MaterialTheme.typography.labelSmall)
}

@Composable
private fun SplitPrompt(modifier: Modifier) {
    Text(stringResource(R.string.pf_tap_split), modifier.background(C.surface, studio.nigun.ui.theme.Shapes.small).padding(10.dp),
        color = C.text, style = MaterialTheme.typography.titleSmall)
}

/** Pitch-bend wheel: drag up or down (as far as the bend range in More: a quarter tone to an octave), it springs back when you let go. */
@Composable
private fun BendWheel(modifier: Modifier, label: String, toSemis: (Float) -> Float, onBend: (Float) -> Unit) {
    var h by remember { mutableFloatStateOf(1f) }
    var v by remember { mutableFloatStateOf(0f) }
    Box(
        modifier.clip(studio.nigun.ui.theme.Shapes.medium).background(C.wellColor)
            .onSizeChangedCompatPf { h = it }
            .semantics { contentDescription = label; stateDescription = String.format("%+.2f", toSemis(v)) }
            .testTag("pf.bend")
            .pointerInput(Unit) {
                awaitEachGesture {
                    val down = awaitFirstDown(); val y0 = down.position.y
                    do {
                        val ev = awaitPointerEvent()
                        val c = ev.changes.firstOrNull() ?: break
                        v = ((y0 - c.position.y) / (h * 0.45f)).coerceIn(-1f, 1f); onBend(toSemis(v)); c.consume()
                    } while (c.pressed)
                    v = 0f; onBend(0f)
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val y = size.height / 2 - v * size.height * 0.4f
            drawLine(Color(0xFF5A5148), Offset(size.width / 2, size.height * 0.1f), Offset(size.width / 2, size.height * 0.9f), 3f)
            drawRoundRect(C.brass, Offset(size.width * 0.15f, y - 14f), androidx.compose.ui.geometry.Size(size.width * 0.7f, 28f), androidx.compose.ui.geometry.CornerRadius(8f))
        }
    }
}

/**
 * Sustain: held down it sustains (as before); slide the finger off it (about 24 dp) and it stays on after you let
 * go ("held", brass), like a latched pedal; the next tap lets it go.
 */
@Composable
private fun SustainButton(modifier: Modifier, label: String, onSustain: (Boolean) -> Unit) {
    var on by remember { mutableStateOf(false) }
    var held by remember { mutableStateOf(false) }
    val desc = stringResource(R.string.pf_sustain_desc)
    val heldText = stringResource(R.string.pf_sustain_held)
    val latch = with(androidx.compose.ui.platform.LocalDensity.current) { 24.dp.toPx() }
    Box(
        modifier.clip(studio.nigun.ui.theme.Shapes.medium).background(when { held -> C.brass; on -> C.sage; else -> C.surface2 })
            .semantics { contentDescription = desc; stateDescription = when { held -> heldText; on -> "on"; else -> "off" } }.testTag("pf.sustain")
            .pointerInput(Unit) {
                awaitEachGesture {
                    val down = awaitFirstDown()
                    if (held) { held = false; on = false; onSustain(false); waitForUpOrCancellation(); return@awaitEachGesture }
                    on = true; onSustain(true)
                    var slid = false
                    while (true) {
                        val ev = awaitPointerEvent()
                        val c = ev.changes.firstOrNull { it.id == down.id } ?: break
                        if ((c.position - down.position).getDistance() > latch) slid = true
                        if (!c.pressed) break
                    }
                    if (slid) held = true else { on = false; onSustain(false) }
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            FitText(label, color = if (held) C.onBrass else if (on) C.onSage else C.text, style = MaterialTheme.typography.labelSmall, minScale = 0.6f)
            if (held) FitText(heldText, color = C.onBrass, style = MaterialTheme.typography.labelSmall, minScale = 0.6f)
        }
    }
}

private fun Modifier.onSizeChangedCompatPf(f: (Float) -> Unit) = this.onSizeChanged { f(it.height.toFloat()) }

// ============================================================================================
// Scenes: one tap loads a whole setup
// ============================================================================================

@Composable
private fun SceneRow(vm: StudioViewModel, modifier: Modifier, onSearch: () -> Unit) {
    val hebrew = vm.ui.collectAsState().value.hebrew
    val current = vm.perform.sceneId
    Row(modifier.horizontalScroll(rememberScrollState()).testTag("pf.scenes"), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
        StudioButton(Modifier.size(48.dp).testTag("pf.search"), glyph = Glyph.ZOOM_IN, description = stringResource(R.string.sr_search)) { onSearch() }
        vm.perform.scenes.forEach { sc ->
            val on = sc.id == current
            val name = if (hebrew) sc.nameHe else sc.nameEn
            Box(
                Modifier.heightIn(min = 48.dp).clip(RoundedCornerShape(24.dp))
                    .background(if (on) C.brass else C.surface2)
                    .border(1.dp, if (on) C.brass else C.outline.copy(alpha = 0.4f), RoundedCornerShape(24.dp))
                    .clickable(role = Role.Button) { vm.perform.applyScene(sc) }
                    .semantics { contentDescription = name; stateDescription = if (on) "on" else "" }
                    .testTag("scene.${sc.id}").padding(horizontal = 16.dp),
                contentAlignment = Alignment.Center,
            ) { Text(name, color = if (on) C.onBrass else C.text, style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold), maxLines = 1) }
        }
    }
}

@Composable
private fun MoreButton(modifier: Modifier, onClick: () -> Unit) {
    val label = stringResource(R.string.pf_more)
    Column(
        modifier.fillMaxHeight().clip(studio.nigun.ui.theme.Shapes.medium).panel(studio.nigun.ui.theme.Dim.rMedium).clickable(role = Role.Button) { onClick() }
            .semantics { contentDescription = label }.testTag("pf.more"),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center,
    ) {
        GlyphIcon(Glyph.DOTS, C.text, size = 22.dp)
        Text(label, color = C.text2, style = MaterialTheme.typography.labelSmall, maxLines = 1)
    }
}

/** A setting in the drawer: a title, one plain sentence that explains it, and the control. */
@Composable
internal fun DrawerItem(title: String, hint: String, content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.fillMaxWidth().clip(studio.nigun.ui.theme.Shapes.medium).background(C.surface2).padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(title, color = C.text, style = MaterialTheme.typography.titleSmall)
        Text(hint, color = C.text2, style = MaterialTheme.typography.bodySmall)
        content()
    }
}

/**
 * Everything that is not pressed while playing: tempo, how the left hand works, the balance of band,
 * drums and melody, intro/break/sync start, the hall, saving your setup as a scene.
 */
@Composable
private fun MoreDrawer(vm: StudioViewModel, arr: studio.nigun.arranger.ArrangerUi, landscape: Boolean, onClose: () -> Unit, onSplit: () -> Unit, onModulate: () -> Unit = {}) {
    val p = vm.project.collectAsState().value ?: return
    var naming by remember { mutableStateOf(false) }
    androidx.activity.compose.BackHandler(onBack = onClose)
    Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.45f)).clickable(onClick = onClose).testTag("pf.drawer.scrim")) {
        Column(
            (if (landscape) Modifier.fillMaxHeight().width(420.dp).align(Alignment.CenterEnd) else Modifier.fillMaxWidth().fillMaxHeight(0.82f).align(Alignment.BottomCenter))
                .clip(studio.nigun.ui.theme.Shapes.large).background(C.surface).clickable(enabled = false) {}
                .verticalScroll(rememberScrollState()).padding(12.dp).testTag("pf.drawer"),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.pf_more_title), Modifier.weight(1f), color = C.text, style = MaterialTheme.typography.titleLarge)
                StudioButton(glyph = Glyph.CLOSE, description = stringResource(R.string.close)) { onClose() }
            }
            DrawerItem(stringResource(R.string.pf_live), stringResource(R.string.pf_live_hint)) {
                StudioButton(Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("pf.drawer.live"), glyph = Glyph.SONG, label = stringResource(R.string.pf_live)) { onClose(); vm.navigate(Screen.LIVE) }
            }
            DrawerItem(stringResource(R.string.pf_tempo), stringResource(R.string.pf_tempo_hint)) {
                TempoControl(arr.tempo.takeIf { it > 0 } ?: p.tempo.toInt(), Modifier.fillMaxWidth().height(56.dp)) { vm.perform.setTempo(it) }
                TapTempo { vm.perform.setTempo(it) }
            }
            DrawerItem(stringResource(R.string.pf_left_hand), stringResource(R.string.pf_left_hand_hint)) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    ChordMode.entries.forEach { m ->
                        val l = stringResource(when (m) { ChordMode.FINGERED -> R.string.pf_mode_fingered; ChordMode.SINGLE_FINGER -> R.string.pf_mode_single; ChordMode.OFF -> R.string.pf_mode_off })
                        StudioButton(Modifier.weight(1f).heightIn(min = 48.dp), label = l, active = arr.chordMode == m, activeColor = C.sage) { vm.arranger.setChordMode(m) }
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    StudioButton(Modifier.weight(1f).heightIn(min = 48.dp).testTag("pf.split"), label = stringResource(R.string.pf_split, studio.nigun.model.noteName(arr.split))) { onSplit() }
                    StudioButton(Modifier.weight(1f).heightIn(min = 48.dp).testTag("pf.memory"), label = stringResource(R.string.pf_memory), active = arr.memory, activeColor = C.sage) { vm.arranger.setMemory(!arr.memory) }
                }
            }
            DrawerItem(stringResource(R.string.pf_pad_title), stringResource(R.string.pf_pad_hint)) {
                StudioButton(Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("pf.drawer.pad"), label = stringResource(R.string.pf_pad_title),
                    active = vm.perform.chordPadShown, activeColor = C.sage) { vm.perform.chordPadShown = !vm.perform.chordPadShown }
            }
            DrawerItem(stringResource(R.string.pf_keys_title), stringResource(R.string.pf_keys_hint)) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    StudioButton(Modifier.weight(1f).heightIn(min = 48.dp).testTag("pf.keys.comfort"), label = stringResource(R.string.pf_keys_comfort),
                        active = vm.perform.keySize == KeySize.COMFORT) { vm.perform.keySize = KeySize.COMFORT }
                    StudioButton(Modifier.weight(1f).heightIn(min = 48.dp).testTag("pf.keys.three"), label = stringResource(R.string.pf_keys_three),
                        active = vm.perform.keySize == KeySize.THREE_OCTAVES) { vm.perform.keySize = KeySize.THREE_OCTAVES }
                }
                StudioButton(Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("pf.keys.follow"), label = stringResource(R.string.pf_keys_follow),
                    active = vm.perform.keysFollow, activeColor = C.sage) { vm.perform.keysFollow = !vm.perform.keysFollow }
            }
            DrawerItem(stringResource(R.string.kb_layout), stringResource(R.string.pf_layout_hint)) {
                // the same switch as on the Play screen (tags kb.*), here in every orientation
                if (!(landscape || layoutSwitchOnScreen(vm))) KeyboardLayoutSwitch(vm, Modifier.fillMaxWidth().testTag("pf.drawer.layout"))
                else Text(stringResource(R.string.kb_layout) + ": " + stringResource(when (vm.perform.keyboardLayout) { KeyboardLayout.PIANO -> R.string.kb_piano; KeyboardLayout.MAQAM -> R.string.kb_maqam; KeyboardLayout.QUARTER24 -> R.string.kb_q24 }),
                    color = C.text2, style = MaterialTheme.typography.bodyMedium)
            }
            BendRangeSetting(vm, Modifier.fillMaxWidth())
            DrawerItem(stringResource(R.string.pf_balance), stringResource(R.string.pf_balance_hint)) { BalanceRowColumn(vm, arr) }
            DrawerItem(stringResource(R.string.pf_sections), stringResource(R.string.pf_sections_hint)) {
                val running = arr.running != 0
                Row(Modifier.fillMaxWidth().height(52.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    SectionButton(stringResource(R.string.pf_intro), running && arr.section == SectionKind.INTRO, false, Modifier.weight(1f).testTag("pf.intro")) { if (!running) { vm.perform.start(intro = true); onClose() } }
                    SectionButton(stringResource(R.string.pf_break), running && arr.section == SectionKind.BREAK, arr.queuedKind == SectionKind.BREAK, Modifier.weight(1f).testTag("pf.break")) { vm.arranger.breakBar() }
                    SectionButton(stringResource(R.string.pf_sync), arr.syncStart || arr.running == 2, false, Modifier.weight(1.4f).testTag("pf.sync"), stringResource(R.string.pf_sync_long)) { vm.arranger.setSyncStart(!arr.syncStart) }
                }
            }
            DrawerItem(stringResource(R.string.pf_follow), stringResource(R.string.pf_follow_hint)) {
                StudioButton(Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("pf.follow"), label = stringResource(R.string.pf_follow),
                    active = arr.followEnergy, activeColor = C.sage) { vm.arranger.setFollowEnergy(!arr.followEnergy) }
            }
            ListenDrawerItem(vm)
            if (vm.perform.spaces.isNotEmpty()) DrawerItem(stringResource(R.string.pf_space), stringResource(R.string.pf_space_hint)) {
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    vm.perform.spaces.forEach { (key, label) ->
                        StudioButton(Modifier.heightIn(min = 48.dp), label = stringResource(label), active = vm.perform.space == key) { vm.perform.chooseSpace(key) }
                    }
                }
            }
            DrawerItem(stringResource(R.string.mod_title), stringResource(R.string.mod_pick_hint)) {
                StudioButton(Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("pf.drawer.modulate"), label = stringResource(R.string.mod_title)) { onModulate() }
            }
            DrawerItem(stringResource(R.string.pf_save_scene), stringResource(R.string.pf_save_scene_hint)) {
                StudioButton(Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("pf.saveScene"), glyph = Glyph.PLUS, label = stringResource(R.string.pf_save_scene)) { naming = true }
                vm.perform.userScenes.forEach { sc ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(sc.nameHe, Modifier.weight(1f), color = C.text, maxLines = 1)
                        StudioButton(glyph = Glyph.TRASH, description = stringResource(R.string.delete)) { vm.perform.deleteScene(sc.id) }
                    }
                }
            }
        }
    }
    if (naming) {
        var name by remember { mutableStateOf("") }
        androidx.compose.material3.AlertDialog(onDismissRequest = { naming = false }, containerColor = C.surface,
            title = { Text(stringResource(R.string.pf_save_scene), color = C.text) },
            text = { androidx.compose.material3.OutlinedTextField(name, { name = it }, singleLine = true, label = { Text(stringResource(R.string.my_rhythm_name)) }) },
            confirmButton = { androidx.compose.material3.TextButton(onClick = { vm.perform.saveScene(name.ifBlank { "Scene" }); naming = false }) { Text(stringResource(R.string.ok), color = C.brass) } },
            dismissButton = { androidx.compose.material3.TextButton(onClick = { naming = false }) { Text(stringResource(R.string.cancel), color = C.text) } })
    }
}

@Composable
private fun BalanceRowColumn(vm: StudioViewModel, arr: studio.nigun.arranger.ArrangerUi) {
    MiniLevel(stringResource(R.string.pf_vol_band), arr.bandVolumeDb, Modifier.fillMaxWidth().testTag("pf.volBand")) { vm.arranger.setVolumes(bandDb = it) }
    MiniLevel(stringResource(R.string.pf_vol_drums), arr.drumsVolumeDb, Modifier.fillMaxWidth().testTag("pf.volDrums")) { vm.arranger.setVolumes(drumsDb = it) }
    MiniLevel(stringResource(R.string.pf_vol_melody), arr.melodyVolumeDb, Modifier.fillMaxWidth().testTag("pf.volMelody")) { vm.arranger.setVolumes(melodyDb = it) }
}

/** Tap four times in time: the tempo follows. */
@Composable
private fun TapTempo(onTempo: (Int) -> Unit) {
    val taps = remember { ArrayList<Long>() }
    StudioButton(Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("pf.tapTempo"), label = stringResource(R.string.pf_tap_tempo)) {
        val now = System.currentTimeMillis()
        if (taps.isNotEmpty() && now - taps.last() > 2000) taps.clear()
        taps += now
        if (taps.size > 5) taps.removeAt(0)
        if (taps.size >= 3) {
            val avg = (taps.last() - taps.first()).toDouble() / (taps.size - 1)
            onTempo((60000.0 / avg).toInt())
        }
    }
}

/**
 * "Loading piano… 40%" while the recordings of the instrument on the keyboard are still loading. Notes
 * played meanwhile are not silent: a light stand-in plays them and hands over when the pack is ready.
 */
@Composable
private fun LoadingPill(vm: StudioViewModel, modifier: Modifier) {
    val ld = vm.audio.sampleLoading.collectAsState().value
    val preset = Presets.byId(vm.perform.melodyPresetId) ?: return
    val pack = preset.params[studio.nigun.audio.TrackParam.SMP_SET]?.toInt() ?: 0
    if (pack <= 0 || pack !in ld.loading) return
    val name = preset.name(vm.ui.collectAsState().value.hebrew)
    Column(modifier.clip(studio.nigun.ui.theme.Shapes.medium).background(C.surface.copy(alpha = 0.92f)).padding(horizontal = 10.dp, vertical = 6.dp).testTag("pf.loading")) {
        Text(stringResource(R.string.pf_loading, name, (ld.progress * 100).toInt()), color = C.text, style = MaterialTheme.typography.labelMedium)
        Text(stringResource(if (ld.firstDecode) R.string.pf_loading_first else R.string.pf_loading_standin), color = C.text2, style = MaterialTheme.typography.bodySmall)
    }
}
