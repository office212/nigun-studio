package studio.nigun.ui.live

import android.content.res.Configuration
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.systemGestureExclusion
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import studio.nigun.R
import studio.nigun.StudioViewModel
import studio.nigun.arranger.ChordMode
import studio.nigun.arranger.SectionKind
import studio.nigun.data.Registration
import studio.nigun.data.SongTransition
import studio.nigun.instruments.Presets
import studio.nigun.ui.components.*
import studio.nigun.ui.instruments.Player
import studio.nigun.ui.perform.ChordPad
import studio.nigun.ui.perform.KeyRail
import studio.nigun.ui.perform.KeySize
import studio.nigun.ui.perform.KeyboardLayout
import studio.nigun.ui.perform.KeyboardLayoutSwitch
import studio.nigun.ui.perform.MaqamKeyboard
import studio.nigun.ui.perform.PerformSink
import studio.nigun.ui.perform.QuarterToneRow
import studio.nigun.ui.perform.ScrollKeyboard
import studio.nigun.ui.theme.C
import studio.nigun.ui.theme.LiveUi
import studio.nigun.ui.theme.NumberStyle

/** Landscape: chord buttons column beside the keyboard (as on the Play screen). */
private const val LIVE_PAD_DP = 184

/**
 * The live (wedding) mode: one stage screen for a whole evening. On top the setlist strip (the song
 * now, the next one, a big Next, Start/Stop), then the song's eight registration memories and the
 * band's sections, the quarter-tone buttons, and the playing surface (chord buttons and keyboard).
 * Full screen, the screen stays on (MainActivity), Back asks before leaving, and a page turner or the
 * volume keys turn songs. Rotating changes only the layout: the controller and the band live in the
 * view model, so nothing stops.
 */
@Composable
fun LiveScreen(vm: StudioViewModel) {
    val project by vm.project.collectAsState()
    val ui by vm.ui.collectAsState()
    val arr by vm.arranger.ui.collectAsState()
    val p = project ?: return
    val live = vm.live
    val landscape = LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE
    val haptics = rememberHaptics()
    val pc = remember { Player(vm, PerformSink(vm), haptics) }
    pc.project = p
    pc.track = null
    pc.slideOn = vm.perform.glideActive
    var confirmExit by remember { mutableStateOf(false) }
    var sheet by remember { mutableStateOf(false) }
    var memoryMenu by remember { mutableStateOf<Int?>(null) }

    LaunchedEffect(Unit) {
        live.ensureSetlist(ui.hebrew)
        vm.perform.ensureReady()
        live.preloadAround()
    }
    // the band's bar line drives the transitions: every frame while the band plays or a song change waits
    // (nothing to follow while it is stopped: no frame loop then)
    val following = arr.running != 0 || live.goingTo != null
    LaunchedEffect(following) { while (following && LiveUi.enabled) { withFrameNanos { }; live.tick() } }
    // a rotation swaps the keys under the fingers: let go of what they held (the band plays on)
    var lastOrientation by remember { mutableStateOf(landscape) }
    LaunchedEffect(landscape) { if (lastOrientation != landscape) { pc.releaseAll(); lastOrientation = landscape } }
    androidx.activity.compose.BackHandler(enabled = !sheet) { confirmExit = true }

    Box(Modifier.fillMaxSize().background(C.bg).testTag("live.screen")) {
        if (landscape) LiveLandscape(vm, pc, arr, ui.hebrew, { confirmExit = true }, { sheet = true }) { memoryMenu = it }
        else LivePortrait(vm, pc, arr, ui.hebrew, { confirmExit = true }, { sheet = true }) { memoryMenu = it }
    }

    if (sheet) SetlistSheet(vm, ui.hebrew, landscape) { sheet = false }
    memoryMenu?.let { slot -> MemoryMenu(vm, slot) { memoryMenu = null } }
    // the question is drawn on the stage itself (no separate dialog window): Back again, or Stay, keeps playing
    if (confirmExit) ExitQuestion(onStay = { confirmExit = false }, onLeave = { confirmExit = false; leave(vm) })
    DisposableEffect(Unit) { onDispose { pc.releaseAll(); vm.arranger.panic() } }
}

@Composable
private fun ExitQuestion(onStay: () -> Unit, onLeave: () -> Unit) {
    androidx.activity.compose.BackHandler(onBack = onStay)
    Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.55f)).clickable(onClick = onStay).testTag("live.exit.question"), contentAlignment = Alignment.Center) {
        Column(Modifier.widthIn(max = 420.dp).clip(studio.nigun.ui.theme.Shapes.large).background(C.surface).clickable(enabled = false) {}.padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(stringResource(R.string.live_exit_title), color = C.text, style = MaterialTheme.typography.titleLarge)
            Text(stringResource(R.string.live_exit_text), color = C.text2, style = MaterialTheme.typography.bodyMedium)
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                StudioButton(Modifier.weight(1f).heightIn(min = 56.dp).testTag("live.exit.stay"), label = stringResource(R.string.live_stay), active = true) { onStay() }
                StudioButton(Modifier.weight(1f).heightIn(min = 56.dp).testTag("live.exit.confirm"), label = stringResource(R.string.live_leave)) { onLeave() }
            }
        }
    }
}

private fun leave(vm: StudioViewModel) { if (!vm.back()) vm.tab(studio.nigun.Screen.PERFORM) }

@Composable
private fun LiveLandscape(vm: StudioViewModel, pc: Player, arr: studio.nigun.arranger.ArrangerUi, hebrew: Boolean, onExit: () -> Unit, onSetlist: () -> Unit, onMemoryMenu: (Int) -> Unit) {
    Column(Modifier.fillMaxSize().padding(4.dp).testTag("live.layout.land"), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(Modifier.fillMaxWidth().height(64.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            ExitButton(Modifier.width(60.dp), onExit)
            SongStrip(vm, hebrew, Modifier.weight(1f))
            NextButton(vm, Modifier.width(132.dp))
            StartStop(vm, arr, Modifier.width(120.dp))
            SetlistButton(Modifier.width(64.dp), onSetlist)
        }
        Row(Modifier.fillMaxWidth().height(60.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            MemoryButtons(vm, hebrew, Modifier.weight(8f), onMemoryMenu)
            Spacer(Modifier.width(4.dp))
            Sections(vm, arr, Modifier.weight(6f))
        }
        Row(Modifier.fillMaxWidth().heightIn(min = 48.dp), horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
            TempoBox(vm, arr, Modifier.width(150.dp).height(52.dp))
            KeyboardLayoutSwitch(vm, Modifier.width(216.dp))
            QuarterToneRow(vm, Modifier.weight(1f))
            StatusChip(Modifier.width(120.dp))
        }
        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
            Row(Modifier.fillMaxWidth().weight(1f).systemGestureExclusion(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                if (vm.perform.chordPadShown) ChordPad(vm, vertical = true, Modifier.width(LIVE_PAD_DP.dp).fillMaxHeight().testTag("live.chordPad"))
                LiveKeys(vm, pc, arr, landscape = true, Modifier.weight(1f).fillMaxHeight())
            }
        }
    }
}

@Composable
private fun LivePortrait(vm: StudioViewModel, pc: Player, arr: studio.nigun.arranger.ArrangerUi, hebrew: Boolean, onExit: () -> Unit, onSetlist: () -> Unit, onMemoryMenu: (Int) -> Unit) {
    Column(Modifier.fillMaxSize().padding(6.dp).testTag("live.layout.port"), verticalArrangement = Arrangement.spacedBy(5.dp)) {
        Row(Modifier.fillMaxWidth().height(60.dp), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
            ExitButton(Modifier.width(60.dp), onExit)
            SongStrip(vm, hebrew, Modifier.weight(1f), compact = true)
            SetlistButton(Modifier.width(60.dp), onSetlist)
        }
        Row(Modifier.fillMaxWidth().height(64.dp), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
            StartStop(vm, arr, Modifier.weight(1f))
            NextButton(vm, Modifier.weight(1.2f))
        }
        MemoryButtons(vm, hebrew, Modifier.fillMaxWidth().height(120.dp), onMemoryMenu, rows = 2)
        Sections(vm, arr, Modifier.fillMaxWidth().height(54.dp))
        Row(Modifier.fillMaxWidth().height(52.dp), horizontalArrangement = Arrangement.spacedBy(5.dp), verticalAlignment = Alignment.CenterVertically) {
            TempoBox(vm, arr, Modifier.weight(1f).fillMaxHeight())
            KeyboardLayoutSwitch(vm, Modifier.weight(1.4f))
        }
        QuarterToneRow(vm, Modifier.fillMaxWidth())
        if (vm.perform.chordPadShown) ChordPad(vm, vertical = false, Modifier.fillMaxWidth().heightIn(max = 150.dp).testTag("live.chordPad"))
        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
            LiveKeys(vm, pc, arr, landscape = false, Modifier.fillMaxWidth().weight(1f))
        }
    }
}

/** The Play screen's keyboard (same window, same follow-scrolling, same quarter-tone marks). */
@Composable
private fun LiveKeys(vm: StudioViewModel, pc: Player, arr: studio.nigun.arranger.ArrangerUi, landscape: Boolean, modifier: Modifier) {
    val chordZone = arr.chordMode != ChordMode.OFF
    val layout = vm.perform.keyboardLayout
    BoxWithConstraints(modifier.clip(studio.nigun.ui.theme.Shapes.medium)) {
        if (layout == KeyboardLayout.PIANO) {
            val kbWidth = maxWidth
            val whites = KeySize.whites(vm.perform.keySize, kbWidth.value, landscape)
            Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                KeyRail(vm.perform.window, Modifier.height(26.dp), vm.ui.collectAsState().value.hebrew, stringResource(R.string.pf_rail))
                ScrollKeyboard(pc, vm.perform.window, Modifier.fillMaxWidth().weight(1f), split = if (chordZone) arr.split else null,
                    targetWhiteWidth = kbWidth / whites, whites = whites, follow = !chordZone, tag = "live.keys")
            }
        } else MaqamKeyboard(vm, pc, layout, Modifier.fillMaxSize())
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ExitButton(modifier: Modifier, onExit: () -> Unit) {
    val hint = stringResource(R.string.live_exit_hint)
    // a long press: a stray touch at the edge of the screen never leaves the stage
    Column(
        modifier.fillMaxHeight().clip(studio.nigun.ui.theme.Shapes.medium).panel(studio.nigun.ui.theme.Dim.rMedium)
            .combinedClickable(role = Role.Button, onClick = {}, onLongClick = onExit)
            .semantics { contentDescription = hint }.testTag("live.exit"),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center,
    ) {
        GlyphIcon(Glyph.CLOSE, C.text2, size = 20.dp)
        Text(stringResource(R.string.live_exit), color = C.text2, style = MaterialTheme.typography.labelSmall, maxLines = 1)
    }
}

@Composable
private fun SetlistButton(modifier: Modifier, onClick: () -> Unit) {
    val label = stringResource(R.string.live_setlist)
    Column(
        modifier.fillMaxHeight().clip(studio.nigun.ui.theme.Shapes.medium).panel(studio.nigun.ui.theme.Dim.rMedium).clickable(role = Role.Button) { onClick() }
            .semantics { contentDescription = label }.testTag("live.setlist"),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center,
    ) {
        GlyphIcon(Glyph.SONG, C.brass, size = 22.dp)
        FitText(label, color = C.text2, style = MaterialTheme.typography.labelSmall, minScale = 0.6f)
    }
}

/** The song now (name, notes, n of N) and the next one, with what the band is doing between them. */
@Composable
private fun SongStrip(vm: StudioViewModel, hebrew: Boolean, modifier: Modifier, compact: Boolean = false) {
    val live = vm.live
    val song = live.song
    val next = live.nextSong
    val going = live.goingTo?.let { live.songs.getOrNull(it) }
    // "previous" points back in the reading direction (right in Hebrew)
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    Row(modifier.fillMaxHeight().clip(studio.nigun.ui.theme.Shapes.medium).background(C.surface).border(1.dp, C.rim, studio.nigun.ui.theme.Shapes.medium).padding(horizontal = 10.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        StudioButton(Modifier.size(48.dp, 52.dp).graphicsLayer { if (rtl) scaleX = -1f }.testTag("live.prev"), glyph = Glyph.BACK, description = stringResource(R.string.live_prev_song), enabled = live.songIndex > 0) { live.previous() }
        Column(Modifier.weight(1.4f)) {
            Text(if (live.songs.isEmpty()) stringResource(R.string.live_no_songs) else stringResource(R.string.live_song_n, live.songIndex + 1, live.songs.size),
                color = C.text2, style = MaterialTheme.typography.labelSmall, maxLines = 1)
            Text(song?.name ?: "—", color = C.text, style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold, fontSize = if (compact) 18.sp else 22.sp),
                maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.testTag("live.song"))
            if (song != null && song.notes.isNotBlank() && !compact) Text(song.notes, color = C.brass, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        if (!compact || going != null) Column(Modifier.weight(1f)) {
            if (going != null) {
                val how = when (live.goingHow) { SongTransition.ENDING_INTRO -> R.string.live_going_ending; SongTransition.FILL -> R.string.live_going_fill; else -> R.string.live_going_bridge }
                Text(stringResource(how, going.name), color = C.sage, style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold), maxLines = 2, modifier = Modifier.testTag("live.going"))
            } else {
                Text(stringResource(R.string.live_next_label), color = C.text2, style = MaterialTheme.typography.labelSmall, maxLines = 1)
                Text(next?.name ?: stringResource(R.string.live_end_of_list), color = if (next != null) C.text else C.text3, style = MaterialTheme.typography.titleMedium,
                    maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.testTag("live.nextName"))
            }
        }
    }
}

@Composable
private fun NextButton(vm: StudioViewModel, modifier: Modifier) {
    val live = vm.live
    val enabled = live.nextSong != null
    val label = stringResource(R.string.live_next_song)
    Box(
        modifier.fillMaxHeight().clip(studio.nigun.ui.theme.Shapes.large)
            .background(if (enabled) Brush.verticalGradient(listOf(C.brass, C.copper)) else Brush.verticalGradient(listOf(C.surface2, C.surface2)))
            .clickable(enabled = enabled, role = Role.Button) { live.next() }
            .semantics { contentDescription = label }.testTag("live.next"),
        contentAlignment = Alignment.Center,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            FitText(label, color = if (enabled) C.onBrass else C.text3, style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold), minScale = 0.6f)
            Spacer(Modifier.width(4.dp))
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) { GlyphIcon(Glyph.PLAY, if (enabled) C.onBrass else C.text3, size = 20.dp) }
        }
    }
}

@Composable
private fun StartStop(vm: StudioViewModel, arr: studio.nigun.arranger.ArrangerUi, modifier: Modifier) {
    val on = arr.running != 0
    val label = stringResource(if (on) R.string.pf_stop else R.string.pf_start)
    Box(
        modifier.fillMaxHeight().clip(studio.nigun.ui.theme.Shapes.large)
            .background(Brush.verticalGradient(if (on) listOf(C.record, C.record.copy(alpha = 0.8f)) else listOf(C.sage, C.sage.copy(alpha = 0.8f))))
            .clickable(role = Role.Button) { if (on) vm.perform.stop(ending = false) else vm.perform.start(intro = true) }
            .semantics { contentDescription = label }.testTag("live.start"),
        contentAlignment = Alignment.Center,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            val ink = if (on) C.onRecord else C.onSage
            GlyphIcon(if (on) Glyph.STOP else Glyph.PLAY, ink, size = 26.dp)
            Spacer(Modifier.width(6.dp))
            FitText(label, color = ink, style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold))
        }
    }
}

/** The song's eight memories: tap recalls (the band does not stop), hold for store / rename / clear; an empty one stores. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun MemoryButtons(vm: StudioViewModel, hebrew: Boolean, modifier: Modifier, onMenu: (Int) -> Unit, rows: Int = 1) {
    val live = vm.live
    val mems = live.song?.memories ?: emptyList()
    val perRow = studio.nigun.data.Setlists.MEMORIES / rows
    Column(modifier, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        for (row in 0 until rows) Row(Modifier.fillMaxWidth().weight(1f), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
            for (k in 0 until perRow) {
                val i = row * perRow + k
                val r: Registration? = mems.getOrNull(i)
                val on = live.memory == i && r != null
                val desc = if (r == null) stringResource(R.string.live_memory_empty) else stringResource(R.string.live_memory, i + 1) + ": " + r.name
                Column(
                    Modifier.weight(1f).fillMaxHeight().clip(studio.nigun.ui.theme.Shapes.medium)
                        .background(when { on -> C.brass; r != null -> C.surface2; else -> C.surface })
                        .border(1.dp, if (on) C.brass else C.outline.copy(alpha = if (r != null) 0.5f else 0.25f), studio.nigun.ui.theme.Shapes.medium)
                        .combinedClickable(role = Role.Button, enabled = live.song != null, onClick = { if (r != null) live.recall(i) else live.store(i) }, onLongClick = { onMenu(i) })
                        .semantics { contentDescription = desc; stateDescription = if (on) "on" else "" }.testTag("live.mem$i").padding(horizontal = 3.dp),
                    horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center,
                ) {
                    Text("${i + 1}", color = if (on) C.onBrass else C.text2, style = NumberStyle.copy(fontSize = 13.sp))
                    if (r != null) FitText(r.name.ifBlank { Presets.byId(r.presetId)?.name(hebrew) ?: "" }, color = if (on) C.onBrass else C.text,
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold), minScale = 0.55f)
                    else GlyphIcon(Glyph.PLUS, C.text3, size = 16.dp)
                }
            }
        }
    }
}

/** A B C D, Fill, Ending (Intro and Break when there is room): the band's sections, big. */
@Composable
private fun Sections(vm: StudioViewModel, arr: studio.nigun.arranger.ArrangerUi, modifier: Modifier) {
    val running = arr.running != 0
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(3.dp)) {
        listOf("A", "B", "C", "D").forEachIndexed { i, l ->
            val now = running && arr.section == SectionKind.MAIN && arr.variation == i || !running && arr.variation == i
            val queued = arr.queuedKind == SectionKind.MAIN && arr.queuedIndex == i
            SecButton(l, now, queued, Modifier.weight(1f).testTag("live.var$l"), stringResource(R.string.pf_variation, l)) { vm.arranger.variation(i) }
        }
        SecButton(stringResource(R.string.pf_fill), running && arr.section == SectionKind.FILL, arr.queuedKind == SectionKind.FILL, Modifier.weight(1.3f).testTag("live.fill")) { vm.arranger.fill() }
        SecButton(stringResource(R.string.pf_ending), running && arr.section == SectionKind.ENDING, arr.queuedKind == SectionKind.ENDING, Modifier.weight(1.3f).testTag("live.ending")) {
            if (running) vm.perform.stop(ending = true)
        }
    }
}

@Composable
private fun SecButton(label: String, now: Boolean, queued: Boolean, modifier: Modifier, description: String = label, onClick: () -> Unit) {
    val bg = when { now -> C.brass; queued -> C.brass.copy(alpha = 0.35f); else -> C.surface2 }
    Box(
        modifier.fillMaxHeight().clip(studio.nigun.ui.theme.Shapes.medium).background(bg).border(1.dp, if (queued) C.brass else C.outline.copy(alpha = 0.4f), studio.nigun.ui.theme.Shapes.medium)
            .clickable(role = Role.Button) { onClick() }.semantics { contentDescription = description; stateDescription = if (now) "playing" else if (queued) "next" else "" },
        contentAlignment = Alignment.Center,
    ) { FitText(label, color = if (now) C.onBrass else C.text, style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold), minScale = 0.6f) }
}

@Composable
private fun TempoBox(vm: StudioViewModel, arr: studio.nigun.arranger.ArrangerUi, modifier: Modifier) {
    val bpm = arr.tempo
    Row(modifier.clip(studio.nigun.ui.theme.Shapes.medium).panel(studio.nigun.ui.theme.Dim.rMedium).padding(horizontal = 2.dp), verticalAlignment = Alignment.CenterVertically) {
        StudioButton(Modifier.size(48.dp), label = "−", description = stringResource(R.string.pf_tempo_down)) { vm.perform.setTempo(bpm - 2) }
        Text("$bpm", Modifier.weight(1f).testTag("live.tempo"), color = C.text, style = NumberStyle.copy(fontSize = 20.sp), textAlign = androidx.compose.ui.text.style.TextAlign.Center)
        StudioButton(Modifier.size(48.dp), label = "+", description = stringResource(R.string.pf_tempo_up)) { vm.perform.setTempo(bpm + 2) }
    }
}

/** Battery and heat: what a player needs to know before the next hour of the evening (read from the phone). */
@Composable
private fun StatusChip(modifier: Modifier) {
    val ctx = LocalContext.current
    var battery by remember { mutableIntStateOf(-1) }
    var charging by remember { mutableStateOf(false) }
    var hot by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        while (true) {
            val i = ctx.registerReceiver(null, android.content.IntentFilter(android.content.Intent.ACTION_BATTERY_CHANGED))
            val lvl = i?.getIntExtra(android.os.BatteryManager.EXTRA_LEVEL, -1) ?: -1
            val scale = i?.getIntExtra(android.os.BatteryManager.EXTRA_SCALE, 100) ?: 100
            battery = if (lvl >= 0 && scale > 0) lvl * 100 / scale else -1
            charging = (i?.getIntExtra(android.os.BatteryManager.EXTRA_PLUGGED, 0) ?: 0) != 0
            hot = android.os.Build.VERSION.SDK_INT >= 29 && runCatching {
                (ctx.getSystemService(android.content.Context.POWER_SERVICE) as android.os.PowerManager).currentThermalStatus >= android.os.PowerManager.THERMAL_STATUS_SEVERE
            }.getOrDefault(false)
            if (!LiveUi.enabled) break
            kotlinx.coroutines.delay(30_000)
        }
    }
    val low = battery in 0..19 && !charging
    val text = when {
        hot -> stringResource(R.string.live_hot)
        battery < 0 -> ""
        low -> stringResource(R.string.live_battery_low, battery)
        else -> stringResource(R.string.live_battery, battery)
    }
    if (text.isEmpty()) { Spacer(modifier); return }
    Box(modifier.height(44.dp).clip(studio.nigun.ui.theme.Shapes.medium).background(if (hot || low) C.warn.copy(alpha = 0.25f) else C.surface).padding(horizontal = 6.dp).testTag("live.status"),
        contentAlignment = Alignment.Center) {
        FitText(text, color = if (hot || low) C.warn else C.text2, style = MaterialTheme.typography.labelMedium, minScale = 0.6f)
    }
}

/** Hold on a memory: store the sound you have now there, rename it, or clear it. */
@Composable
private fun MemoryMenu(vm: StudioViewModel, slot: Int, onDismiss: () -> Unit) {
    val live = vm.live
    val r = live.song?.memories?.getOrNull(slot)
    var name by remember { mutableStateOf(r?.name ?: "") }
    AlertDialog(onDismissRequest = onDismiss, containerColor = C.surface,
        title = { Text(stringResource(R.string.live_memory, slot + 1), color = C.text) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(R.string.live_memory_hint), color = C.text2, style = MaterialTheme.typography.bodySmall)
                OutlinedTextField(name, { name = it }, singleLine = true, label = { Text(stringResource(R.string.live_name)) }, modifier = Modifier.testTag("live.mem.name"))
                StudioButton(Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("live.mem.store"), glyph = Glyph.PLUS, label = stringResource(R.string.live_store)) {
                    live.store(slot, name.ifBlank { null }); onDismiss()
                }
                if (r != null) StudioButton(Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("live.mem.clear"), glyph = Glyph.TRASH, label = stringResource(R.string.live_clear)) {
                    live.clearMemory(slot); onDismiss()
                }
            }
        },
        confirmButton = {
            if (r != null) TextButton(onClick = { live.renameMemory(slot, name); onDismiss() }) { Text(stringResource(R.string.live_rename), color = C.brass) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel), color = C.text) } })
}
