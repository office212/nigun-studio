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
class PerformSink(vm: StudioViewModel) : LiveSink(vm) {
    override fun noteOn(note: Int, velocity: Float) = vm.perform.keyDown(note, velocity)
    override fun noteOff(note: Int) = vm.perform.keyUp(note)
    override fun vibrato(depth: Float) = vm.audio.vibrato(PerformSlots.LIVE_SLOT, depth)
    override fun sustain(on: Boolean) = vm.audio.sustain(PerformSlots.LIVE_SLOT, on)
    override fun bend(semis: Float) = vm.audio.bend(PerformSlots.LIVE_SLOT, semis)
    override fun allOff() { vm.arranger.panic(); vm.audio.allNotesOff() }
}

/**
 * The home of the app: an instrument ready to play with a band behind it. Everything a player
 * needs is on this one screen: instrument, style, Start/Stop, tempo, Intro/A-D/Fill/Break/Ending,
 * record, the balance of band, drums and melody, and a big keyboard whose left part reads chords.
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
    val window = vm.perform.window
    // portrait: the upper keyboard is the right hand's, so it starts at the split (the chord zone has its own keyboard)
    LaunchedEffect(landscape, arr.split, arr.chordMode) {
        if (!landscape && arr.chordMode != ChordMode.OFF && window.first < Piano88.whiteIndex(arr.split)) window.first = Piano88.whiteIndex(arr.split).toFloat().coerceAtMost(window.maxFirst)
    }
    var picker by remember { mutableStateOf<Picker?>(null) }
    var settingSplit by remember { mutableStateOf(false) }
    val style = StyleLibrary.byId(arr.styleId)
    val songMode = vm.perform.songMode
    var songPlaying by remember { mutableStateOf(false) }
    LaunchedEffect(songMode) { while (songMode && studio.nigun.ui.theme.LiveUi.enabled) { androidx.compose.runtime.withFrameNanos { }; songPlaying = vm.playing } }
    val chordZone = arr.chordMode != ChordMode.OFF
    LaunchedEffect(Unit) { vm.perform.ensureReady() }

    CompositionLocalProvider(LocalLayoutDirection provides LocalLayoutDirection.current) {
        Column(Modifier.fillMaxSize().background(C.bg).padding(horizontal = 6.dp, vertical = 4.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
            // ---- one sentence: what this screen does
            if (vm.prefs.onboardingDone) Text(stringResource(if (arr.running == 0) R.string.pf_hint_stopped else R.string.pf_hint_running), color = C.text2,
                style = MaterialTheme.typography.bodySmall, maxLines = 2, modifier = Modifier.padding(horizontal = 4.dp).testTag("pf.hint"))
            else FirstRunGuide(vm)
            // ---- instrument, style, chord, beat, tempo, record
            val top: @Composable RowScope.() -> Unit = {
                ChipButton(stringResource(R.string.pf_instrument), Presets.byId(vm.perform.melodyPresetId)?.name(ui.hebrew) ?: "—", Glyph.KEYS,
                    Modifier.weight(1.25f).testTag("pf.instrument")) { picker = Picker.INSTRUMENT }
                ChipButton(stringResource(R.string.pf_style), if (songMode) stringResource(R.string.pf_song, p.name) else style?.let { if (ui.hebrew) it.nameHe else it.nameEn } ?: "—", Glyph.DRUMS,
                    Modifier.weight(1.25f).testTag("pf.style")) { picker = Picker.STYLE }
                ChordDisplay(arr.chord?.name(), arr.running, arr.beat, style?.beatsPerBar ?: 4, Modifier.weight(1f))
            }
            val top2: @Composable RowScope.() -> Unit = {
                TempoControl(arr.tempo.takeIf { it > 0 } ?: p.tempo.toInt(), Modifier.weight(1f)) { vm.perform.setTempo(it) }
                RecordButton(ui.rec != RecState.IDLE, Modifier.weight(0.7f)) { vm.perform.toggleRecord() }
            }
            if (landscape) Row(Modifier.fillMaxWidth().height(58.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) { top(); top2() }
            else {
                Row(Modifier.fillMaxWidth().height(58.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) { top() }
                Row(Modifier.fillMaxWidth().height(52.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) { top2() }
            }
            // ---- sections and start/stop
            SectionPanel(vm, if (songMode) arr.copy(running = if (songPlaying) 1 else 0) else arr, landscape)
            // ---- keyboard tools: octave, map, split, chord mode, balance
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                StudioButton(Modifier.size(48.dp).testTag("pf.octDown"), label = "◀", description = stringResource(R.string.pf_octave_down)) { window.octave(-1) }
                KeyMiniMap(window, pc, Modifier.weight(1f), split = if (chordZone) arr.split else null, description = stringResource(R.string.pf_keymap))
                StudioButton(Modifier.size(48.dp).testTag("pf.octUp"), label = "▶", description = stringResource(R.string.pf_octave_up)) { window.octave(1) }
                if (landscape) KeyboardTools(vm, arr, settingSplit) { settingSplit = it }
            }
            if (!landscape) Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) { KeyboardTools(vm, arr, settingSplit) { settingSplit = it } }
            BalanceRow(vm, arr)
            // ---- the keyboard (keys always left-to-right, also in Hebrew)
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                val setSplit: ((Int) -> Unit)? = if (settingSplit) { n -> vm.arranger.setSplit(n); settingSplit = false } else null
                Row(Modifier.fillMaxWidth().weight(1f), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                Column(Modifier.width(52.dp).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    BendWheel(Modifier.fillMaxWidth().weight(1f), stringResource(R.string.pf_bend)) { pc.sink.bend(it) }
                    SustainButton(Modifier.fillMaxWidth().height(52.dp), stringResource(R.string.pf_sustain)) { pc.sink.sustain(it) }
                }
                Column(Modifier.weight(1f).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Box(Modifier.fillMaxWidth().weight(1f).clip(RoundedCornerShape(10.dp))) {
                        ScrollKeyboard(pc, window, split = if (chordZone) arr.split else null,
                            targetWhiteWidth = if (landscape) 34.dp else 38.dp, setSplit = setSplit)
                        if (chordZone && landscape) ZoneTag(stringResource(R.string.pf_chord_zone), Modifier.align(Alignment.TopStart))
                        if (settingSplit) SplitPrompt(Modifier.align(Alignment.Center))
                    }
                    // portrait: a second keyboard for the left hand, ending at the split
                    if (!landscape && chordZone) {
                        val left = remember { KeyWindow() }
                        LaunchedEffect(arr.split, left.visible) { left.first = (Piano88.whiteIndex(arr.split - 1) + 1 - left.visible).coerceIn(0f, left.maxFirst) }
                        Box(Modifier.fillMaxWidth().weight(0.8f).clip(RoundedCornerShape(10.dp))) {
                            ScrollKeyboard(pc, left, split = arr.split, targetWhiteWidth = 38.dp, setSplit = setSplit, tag = "perform.leftKeys")
                            ZoneTag(stringResource(R.string.pf_chord_zone), Modifier.align(Alignment.TopStart))
                        }
                    }
                }
                }
            }
        }
    }
    when (picker) {
        Picker.INSTRUMENT -> InstrumentPicker(vm, ui.hebrew, onDismiss = { picker = null })
        Picker.STYLE -> StylePicker(vm, ui.hebrew, onDismiss = { picker = null })
        null -> {}
    }
    DisposableEffect(Unit) { onDispose { pc.releaseAll(); vm.arranger.panic() } }
}

private enum class Picker { INSTRUMENT, STYLE }

@Composable
private fun ChipButton(caption: String, value: String, glyph: Glyph, modifier: Modifier, onClick: () -> Unit) {
    Row(
        modifier.fillMaxHeight().clip(RoundedCornerShape(12.dp)).panel(12.dp).clickable(role = Role.Button) { onClick() }
            .semantics { contentDescription = "$caption: $value" }.padding(horizontal = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        GlyphIcon(glyph, C.brass, size = 22.dp)
        Spacer(Modifier.width(8.dp))
        Column(Modifier.weight(1f)) {
            Text(caption, color = C.text2, style = MaterialTheme.typography.labelSmall, maxLines = 1)
            FitText(value, color = C.text, style = MaterialTheme.typography.titleSmall, minScale = 0.6f)
        }
        Text("▾", color = C.text2)
    }
}

/** The chord the left hand holds, large, with the beat lights under it. */
@Composable
private fun ChordDisplay(name: String?, running: Int, beat: Int, beats: Int, modifier: Modifier) {
    Column(
        modifier.fillMaxHeight().clip(RoundedCornerShape(12.dp)).background(C.wellColor).padding(horizontal = 8.dp, vertical = 4.dp)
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
    Row(modifier.fillMaxHeight().clip(RoundedCornerShape(12.dp)).panel(12.dp).padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        StudioButton(Modifier.size(44.dp), label = "−", description = stringResource(R.string.pf_tempo_down)) { onSet(bpm - 2) }
        Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(stringResource(R.string.pf_tempo), color = C.text2, style = MaterialTheme.typography.labelSmall, maxLines = 1)
            Text("$bpm", color = C.text, style = NumberStyle.copy(fontSize = 20.sp), modifier = Modifier.testTag("pf.tempo"))
        }
        StudioButton(Modifier.size(44.dp), label = "+", description = stringResource(R.string.pf_tempo_up)) { onSet(bpm + 2) }
    }
}

@Composable
private fun RecordButton(on: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val desc = stringResource(if (on) R.string.pf_record_stop else R.string.pf_record)
    Box(
        modifier.fillMaxHeight().clip(RoundedCornerShape(12.dp)).background(if (on) C.record else C.surface2)
            .border(2.dp, C.record, RoundedCornerShape(12.dp)).clickable(role = Role.Button) { onClick() }
            .semantics { contentDescription = desc; stateDescription = if (on) "on" else "off" }.testTag("pf.record"),
        contentAlignment = Alignment.Center,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(14.dp).clip(if (on) RoundedCornerShape(3.dp) else CircleShape).background(if (on) Color.White else C.record))
            Spacer(Modifier.width(6.dp))
            FitText(stringResource(if (on) R.string.pf_rec_on else R.string.pf_rec), color = if (on) Color.White else C.text, style = MaterialTheme.typography.labelLarge)
        }
    }
}

/** Intro, A B C D, Fill, Break, Ending, sync start, and the big Start/Stop. */
@Composable
private fun SectionPanel(vm: StudioViewModel, arr: studio.nigun.arranger.ArrangerUi, landscape: Boolean) {
    val running = arr.running != 0
    val letters = listOf("A", "B", "C", "D")
    val variations: @Composable RowScope.() -> Unit = {
        letters.forEachIndexed { i, l ->
            val now = running && arr.section == SectionKind.MAIN && arr.variation == i || !running && arr.variation == i
            val queued = arr.queuedKind == SectionKind.MAIN && arr.queuedIndex == i
            SectionButton(l, now, queued, Modifier.weight(1f).testTag("pf.var$l"), stringResource(R.string.pf_variation, l)) { vm.arranger.variation(i) }
        }
    }
    val extras: @Composable RowScope.() -> Unit = {
        SectionButton(stringResource(R.string.pf_intro), running && arr.section == SectionKind.INTRO, false, Modifier.weight(1f).testTag("pf.intro")) {
            if (!running) vm.perform.start(intro = true)
        }
        SectionButton(stringResource(R.string.pf_fill), running && arr.section == SectionKind.FILL, arr.queuedKind == SectionKind.FILL, Modifier.weight(1f).testTag("pf.fill")) { vm.arranger.fill() }
        SectionButton(stringResource(R.string.pf_break), running && arr.section == SectionKind.BREAK, arr.queuedKind == SectionKind.BREAK, Modifier.weight(1f).testTag("pf.break")) { vm.arranger.breakBar() }
        SectionButton(stringResource(R.string.pf_ending), running && arr.section == SectionKind.ENDING, arr.queuedKind == SectionKind.ENDING, Modifier.weight(1f).testTag("pf.ending")) {
            if (running) vm.perform.stop(ending = true)
        }
        SectionButton(stringResource(R.string.pf_sync), arr.syncStart || arr.running == 2, false, Modifier.weight(1f).testTag("pf.sync"), stringResource(R.string.pf_sync_long)) {
            vm.arranger.setSyncStart(!arr.syncStart)
        }
    }
    val start: @Composable (Modifier) -> Unit = { m -> StartStop(arr.running, m) { if (arr.running == 0) vm.perform.start(intro = false) else vm.perform.stop(ending = false) } }
    if (landscape) Row(Modifier.fillMaxWidth().height(56.dp), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
        extras(); Spacer(Modifier.width(4.dp)); variations(); Spacer(Modifier.width(4.dp)); start(Modifier.weight(2.2f))
    } else Row(Modifier.fillMaxWidth().height(112.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
            Row(Modifier.fillMaxWidth().weight(1f), horizontalArrangement = Arrangement.spacedBy(5.dp)) { variations() }
            Row(Modifier.fillMaxWidth().weight(1f), horizontalArrangement = Arrangement.spacedBy(5.dp)) { extras() }
        }
        start(Modifier.width(112.dp).fillMaxHeight())
    }
}

@Composable
private fun SectionButton(label: String, now: Boolean, queued: Boolean, modifier: Modifier, description: String = label, onClick: () -> Unit) {
    val bg = when { now -> C.brass; queued -> C.brass.copy(alpha = 0.35f); else -> C.surface2 }
    Box(
        modifier.fillMaxHeight().clip(RoundedCornerShape(10.dp)).background(bg).border(1.dp, if (queued) C.brass else C.outline.copy(alpha = 0.4f), RoundedCornerShape(10.dp))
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
        modifier.fillMaxHeight().clip(RoundedCornerShape(14.dp))
            .background(Brush.verticalGradient(if (on) listOf(C.record, C.record.copy(alpha = 0.8f)) else listOf(C.sage, C.sage.copy(alpha = 0.8f))))
            .clickable(role = Role.Button) { onClick() }.semantics { contentDescription = label }.testTag("pf.start"),
        contentAlignment = Alignment.Center,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            GlyphIcon(if (on) Glyph.STOP else Glyph.PLAY, Color.White.copy(alpha = pulse), size = 26.dp)
            Spacer(Modifier.width(6.dp))
            FitText(label, color = Color.White, style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold))
        }
    }
}

/** Chord mode (full chords / one finger / off), split point and chord memory. */
@Composable
private fun KeyboardTools(vm: StudioViewModel, arr: studio.nigun.arranger.ArrangerUi, settingSplit: Boolean, onSplit: (Boolean) -> Unit) {
    val modeLabel = stringResource(when (arr.chordMode) {
        ChordMode.FINGERED -> R.string.pf_mode_fingered; ChordMode.SINGLE_FINGER -> R.string.pf_mode_single; ChordMode.OFF -> R.string.pf_mode_off
    })
    StudioButton(Modifier.heightIn(min = 48.dp).testTag("pf.chordMode"), label = modeLabel, active = arr.chordMode != ChordMode.OFF, activeColor = C.sage,
        description = stringResource(R.string.pf_mode_desc, modeLabel)) {
        vm.arranger.setChordMode(ChordMode.entries[(arr.chordMode.ordinal + 1) % ChordMode.entries.size])
    }
    StudioButton(Modifier.heightIn(min = 48.dp).testTag("pf.split"), label = stringResource(R.string.pf_split, studio.nigun.model.noteName(arr.split)), active = settingSplit) { onSplit(!settingSplit) }
    StudioButton(Modifier.heightIn(min = 48.dp).testTag("pf.memory"), label = stringResource(R.string.pf_memory), active = arr.memory, activeColor = C.sage) { vm.arranger.setMemory(!arr.memory) }
}

/** Band, drums and melody volume, always on the main screen. */
@Composable
private fun BalanceRow(vm: StudioViewModel, arr: studio.nigun.arranger.ArrangerUi) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
        MiniLevel(stringResource(R.string.pf_vol_band), arr.bandVolumeDb, Modifier.weight(1f).testTag("pf.volBand")) { vm.arranger.setVolumes(bandDb = it) }
        MiniLevel(stringResource(R.string.pf_vol_drums), arr.drumsVolumeDb, Modifier.weight(1f).testTag("pf.volDrums")) { vm.arranger.setVolumes(drumsDb = it) }
        MiniLevel(stringResource(R.string.pf_vol_melody), arr.melodyVolumeDb, Modifier.weight(1f).testTag("pf.volMelody")) { vm.arranger.setVolumes(melodyDb = it) }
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
        color = Color.White, style = MaterialTheme.typography.labelSmall)
}

@Composable
private fun SplitPrompt(modifier: Modifier) {
    Text(stringResource(R.string.pf_tap_split), modifier.background(C.surface, RoundedCornerShape(8.dp)).padding(10.dp),
        color = C.text, style = MaterialTheme.typography.titleSmall)
}

/** Pitch-bend wheel: drag up or down (up to two semitones), it springs back when you let go. */
@Composable
private fun BendWheel(modifier: Modifier, label: String, onBend: (Float) -> Unit) {
    var h by remember { mutableFloatStateOf(1f) }
    var v by remember { mutableFloatStateOf(0f) }
    Box(
        modifier.clip(RoundedCornerShape(10.dp)).background(C.wellColor)
            .onSizeChangedCompatPf { h = it }
            .semantics { contentDescription = label; stateDescription = String.format("%+.1f", v * 2f) }
            .testTag("pf.bend")
            .pointerInput(Unit) {
                awaitEachGesture {
                    val down = awaitFirstDown(); val y0 = down.position.y
                    do {
                        val ev = awaitPointerEvent()
                        val c = ev.changes.firstOrNull() ?: break
                        v = ((y0 - c.position.y) / (h * 0.45f)).coerceIn(-1f, 1f); onBend(v * 2f); c.consume()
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

@Composable
private fun SustainButton(modifier: Modifier, label: String, onSustain: (Boolean) -> Unit) {
    var on by remember { mutableStateOf(false) }
    Box(
        modifier.clip(RoundedCornerShape(10.dp)).background(if (on) C.sage else C.surface2)
            .semantics { contentDescription = label; stateDescription = if (on) "on" else "off" }.testTag("pf.sustain")
            .pointerInput(Unit) { awaitEachGesture { awaitFirstDown(); on = true; onSustain(true); waitForUpOrCancellation(); on = false; onSustain(false) } },
        contentAlignment = Alignment.Center,
    ) { FitText(label, color = if (on) Color.White else C.text, style = MaterialTheme.typography.labelSmall, minScale = 0.6f) }
}

private fun Modifier.onSizeChangedCompatPf(f: (Float) -> Unit) = this.onSizeChanged { f(it.height.toFloat()) }
