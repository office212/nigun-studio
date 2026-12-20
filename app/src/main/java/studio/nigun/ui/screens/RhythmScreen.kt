package studio.nigun.ui.screens

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import studio.nigun.R
import studio.nigun.Screen
import studio.nigun.StudioViewModel
import studio.nigun.instruments.Presets
import studio.nigun.rhythm.DrumRole
import studio.nigun.rhythm.PartKind
import studio.nigun.rhythm.Rhythm
import studio.nigun.rhythm.RhythmAnalysis
import studio.nigun.rhythm.RhythmLibrary
import studio.nigun.rhythm.RhythmOps
import studio.nigun.rhythm.RhythmPart
import studio.nigun.rhythm.RhythmPreview
import studio.nigun.ui.components.*
import studio.nigun.ui.rememberPlayhead
import studio.nigun.ui.theme.C

/** A button other screens can place to open the rhythm library. */
@Composable
fun RhythmBrowserButton(vm: StudioViewModel, modifier: Modifier = Modifier) {
    StudioButton(modifier.testTag("rhythm_browser_button"), glyph = Glyph.DRUMS, label = stringResource(R.string.rhythm_browser)) {
        vm.navigate(Screen.RHYTHMS)
    }
}

/**
 * The rhythm library: search (Hebrew / English / Arabic / transliteration), style, meter and tempo
 * filters, one-tap preview over the running song, and Apply into the drum track as normal notes.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RhythmScreen(vm: StudioViewModel) {
    val ctl = remember(vm) { RhythmPreview.of(vm) }
    val ui by vm.ui.collectAsState()
    val project by vm.project.collectAsState()
    val filter by ctl.filter.collectAsState()
    val preview by ctl.state.collectAsState()
    val expanded by ctl.expandedId.collectAsState()
    val hebrew = ui.hebrew
    val results = remember(filter) { RhythmLibrary.search(filter) }
    val p = project ?: return
    val target = RhythmOps.targetTrack(p, ui.selectedTrackId)
    val listState = rememberLazyListState()
    // leaving the screen ends an audition (an applied rhythm stays)
    DisposableEffect(ctl) { onDispose { ctl.stop() } }

    BoxWithConstraints(Modifier.fillMaxSize().background(C.bg)) {
        val wide = maxWidth >= 700.dp
        val sideWidth = maxOf(300.dp, maxWidth * 0.36f)
        Column(Modifier.fillMaxSize()) {
            ScreenHeader(vm, stringResource(R.string.rhythm_title)) {
                if (preview != null) StudioButton(Modifier.testTag("rhythm_stop_preview"), glyph = Glyph.STOP, label = stringResource(R.string.rhythm_stop_preview), active = true) { ctl.stop() }
            }
            if (wide) {
                // landscape / large screen: filters in a side column, results beside them
                Row(Modifier.weight(1f).fillMaxWidth()) {
                    Column(Modifier.width(sideWidth).fillMaxHeight().verticalScroll(rememberScrollState())) {
                        RhythmFilters(ctl, filter, hebrew, results.size, wide = true)
                    }
                    RhythmResults(vm, ctl, results, hebrew, preview?.rhythmId, expanded, target?.name, listState, Modifier.weight(1f))
                }
            } else {
                RhythmFilters(ctl, filter, hebrew, results.size, wide = false)
                RhythmResults(vm, ctl, results, hebrew, preview?.rhythmId, expanded, target?.name, listState, Modifier.weight(1f))
            }
            // now playing
            preview?.let { s ->
                val r = RhythmLibrary.byId(s.rhythmId) ?: return@let
                Row(Modifier.fillMaxWidth().background(C.surface2).padding(horizontal = 10.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(10.dp).clip(RoundedCornerShape(50)).background(C.brass))
                    Spacer(Modifier.width(8.dp))
                    Text("${stringResource(R.string.rhythm_previewing)}: ${r.name(hebrew)} ${s.mainLabel}" + (s.extra?.let { " + " + partLabel(it) } ?: ""),
                        Modifier.weight(1f), color = C.text, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    StudioButton(glyph = Glyph.STOP, description = stringResource(R.string.rhythm_stop_preview)) { ctl.stop() }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun RhythmFilters(ctl: RhythmPreview, filter: RhythmLibrary.Filter, hebrew: Boolean, count: Int, wide: Boolean) {
    OutlinedTextField(
        value = filter.query,
        onValueChange = { q -> ctl.filter.value = filter.copy(query = q) },
        modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp).testTag("rhythm_search"),
        singleLine = true,
        placeholder = { Text(stringResource(R.string.rhythm_search_hint), color = C.text3, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        trailingIcon = if (filter.query.isNotEmpty()) {
            { StudioButton(glyph = Glyph.CLOSE, description = stringResource(R.string.clear)) { ctl.filter.value = filter.copy(query = "") } }
        } else null,
        colors = OutlinedTextFieldDefaults.colors(
            focusedTextColor = C.text, unfocusedTextColor = C.text, focusedBorderColor = C.brass, unfocusedBorderColor = C.outline,
            cursorColor = C.brass, focusedContainerColor = C.surface, unfocusedContainerColor = C.surface,
        ),
    )
    @Composable
    fun chips(content: @Composable () -> Unit) {
        if (wide) FlowRow(Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) { content() }
        else Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 10.dp, vertical = 2.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) { content() }
    }
    chips {
        Chip(stringResource(R.string.rhythm_all), filter.styles.isEmpty() && !filter.mineOnly) { ctl.filter.value = filter.copy(styles = emptySet(), mineOnly = false) }
        if (RhythmLibrary.mine.isNotEmpty())
            Chip(stringResource(R.string.my_rhythms) + " · " + RhythmLibrary.mine.size, filter.mineOnly, Modifier.testTag("rhythm_mine")) { ctl.filter.value = filter.copy(mineOnly = !filter.mineOnly) }
        RhythmLibrary.styles.forEach { s ->
            val n = RhythmLibrary.all.count { it.style == s }
            Chip("${s.label(hebrew)} · $n", s in filter.styles, Modifier.testTag("rhythm_style_${s.name}")) {
                ctl.filter.value = filter.copy(styles = if (s in filter.styles) filter.styles - s else filter.styles + s)
            }
        }
    }
    if (wide) Text(stringResource(R.string.rhythm_meter), Modifier.padding(horizontal = 12.dp), color = C.text2, style = MaterialTheme.typography.labelMedium)
    chips {
        if (!wide) Text(stringResource(R.string.rhythm_meter), color = C.text2, style = MaterialTheme.typography.labelMedium)
        Chip(stringResource(R.string.rhythm_all), filter.meters.isEmpty()) { ctl.filter.value = filter.copy(meters = emptySet()) }
        RhythmLibrary.meters.forEach { m ->
            Chip(m, m in filter.meters, Modifier.testTag("rhythm_meter_$m"), ltr = true) {
                ctl.filter.value = filter.copy(meters = if (m in filter.meters) filter.meters - m else filter.meters + m)
            }
        }
    }
    val full = RhythmLibrary.tempoRange
    val lo = filter.tempoLo.coerceIn(full.first, full.last)
    val hi = filter.tempoHi.coerceIn(full.first, full.last)
    Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(stringResource(R.string.rhythm_tempo), color = C.text2, style = MaterialTheme.typography.labelMedium, modifier = Modifier.width(64.dp))
        RangeSlider(
            value = lo.toFloat()..hi.toFloat(),
            onValueChange = { v -> ctl.filter.value = filter.copy(tempoLo = v.start.toInt(), tempoHi = v.endInclusive.toInt()) },
            valueRange = full.first.toFloat()..full.last.toFloat(),
            modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("rhythm_tempo"),
            colors = SliderDefaults.colors(thumbColor = C.brass, activeTrackColor = C.brass, inactiveTrackColor = C.surface3),
        )
        Text(stringResource(R.string.rhythm_bpm_range, lo, hi), color = C.text, style = MaterialTheme.typography.labelMedium,
            modifier = Modifier.padding(start = 6.dp).widthIn(min = 92.dp), maxLines = 1)
    }
    Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(stringResource(R.string.rhythm_count, count, RhythmLibrary.all.size), color = C.text2,
            style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
        if (filter != RhythmLibrary.Filter()) TextButton({ ctl.filter.value = RhythmLibrary.Filter() }, Modifier.heightIn(min = 48.dp)) {
            Text(stringResource(R.string.rhythm_clear_filters), color = C.brass)
        }
    }
}

@Composable
private fun RhythmResults(
    vm: StudioViewModel, ctl: RhythmPreview, results: List<Rhythm>, hebrew: Boolean, previewId: String?, expanded: String?,
    targetName: String?, listState: androidx.compose.foundation.lazy.LazyListState, modifier: Modifier,
) {
    LazyColumn(modifier.fillMaxWidth().testTag("rhythm_list"), state = listState,
        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        item(key = "hint") {
            Text(stringResource(if (results.isEmpty()) R.string.rhythm_empty else R.string.rhythm_while_playing),
                color = if (results.isEmpty()) C.text2 else C.text3, style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp))
        }
        items(results, key = { it.id }) { r ->
            RhythmRow(vm, ctl, r, hebrew, previewId == r.id, expanded == r.id, targetName)
        }
    }
}

@Composable
private fun partLabel(k: PartKind): String = stringResource(when (k) {
    PartKind.MAIN -> R.string.rhythm_part_main; PartKind.FILL -> R.string.rhythm_part_fill
    PartKind.INTRO -> R.string.rhythm_part_intro; PartKind.ENDING -> R.string.rhythm_part_ending
})

@Composable
private fun Chip(label: String, selected: Boolean, modifier: Modifier = Modifier, ltr: Boolean = false, inPanel: Boolean = false, onClick: () -> Unit) {
    Box(
        modifier.heightIn(min = 48.dp).padding(vertical = 4.dp).clip(RoundedCornerShape(50))
            .background(if (selected) C.brass else if (inPanel) C.surface3 else C.surface2)
            .clickable(role = Role.Checkbox, onClick = onClick)
            .semantics { this.selected = selected }
            .padding(horizontal = 14.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(label, color = if (selected) C.onBrass else C.text, style = MaterialTheme.typography.labelLarge.let {
            if (ltr) it.copy(textDirection = TextDirection.Ltr) else it }, maxLines = 1)
    }
}

@Composable
private fun RhythmRow(vm: StudioViewModel, ctl: RhythmPreview, r: Rhythm, hebrew: Boolean, previewing: Boolean, expanded: Boolean, targetName: String?) {
    val variations by ctl.variation.collectAsState()
    // the variation as it plays with the player's ornament-layer switches (as the step sequencer and the band hear it)
    val switches by studio.nigun.rhythm.RhythmLayers.state.collectAsState()
    val main = remember(r, variations[r.id], switches[r.id]) {
        studio.nigun.rhythm.RhythmLayers.resolve(r, r.mains.firstOrNull { it.label == variations[r.id] } ?: r.main) }
    Column(
        Modifier.fillMaxWidth().panel(12.dp)
            .then(if (previewing) Modifier.border(2.dp, C.brass, RoundedCornerShape(12.dp)) else Modifier)
    ) {
        Row(Modifier.fillMaxWidth().heightIn(min = 64.dp).clickable { ctl.expandedId.value = if (expanded) null else r.id }.padding(6.dp),
            verticalAlignment = Alignment.CenterVertically) {
            StudioButton(
                Modifier.testTag("rhythm_preview_${r.id}"), glyph = if (previewing) Glyph.STOP else Glyph.PLAY, active = previewing,
                description = if (previewing) stringResource(R.string.rhythm_stop_preview) else stringResource(R.string.rhythm_preview, r.name(hebrew)),
            ) { ctl.toggle(r, main) }
            Spacer(Modifier.width(8.dp))
            Column(Modifier.weight(1f)) {
                Text(r.name(hebrew), color = C.text, style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(if (hebrew) r.en else r.he, Modifier.weight(1f, fill = false), color = C.text2, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    r.arabic?.let { Text(it, color = C.text2, style = MaterialTheme.typography.bodySmall, maxLines = 1) }
                }
                Row(Modifier.padding(top = 3.dp).horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    Pill(r.style.label(hebrew), C.text2)
                    Pill(r.meter, C.brass)
                    Pill(stringResource(R.string.rhythm_bpm, r.tempo), C.text2)
                }
            }
            Spacer(Modifier.width(6.dp))
            val pstate by ctl.state.collectAsState()
            val playStep = if (previewing && pstate?.extra == null && RhythmPreview.livePlayhead) {
                val pos by rememberPlayhead(vm)
                val st = pstate!!
                val local = Math.floorMod(pos.toLong() - st.anchor, st.cycle)
                (local * main.steps / st.cycle).toInt()
            } else -1
            PatternThumb(r, main, Modifier.width(if (androidx.compose.ui.platform.LocalConfiguration.current.screenWidthDp < 600) 80.dp else 112.dp).height(44.dp), playStep = playStep)
            // the main action: play this rhythm with a whole band on the Play screen
            StudioButton(Modifier.testTag("rhythm_band_${r.id}"), glyph = Glyph.KEYS, active = true, description = stringResource(R.string.rhythm_play_with_band, r.name(hebrew))) {
                ctl.stop()
                val st = studio.nigun.arranger.StyleLibrary.forRhythm(r)
                vm.perform.selectStyle(st.id)
                vm.tab(studio.nigun.Screen.PERFORM)
            }
            StudioButton(glyph = if (expanded) Glyph.CHEVRON_UP else Glyph.CHEVRON_DOWN, description = stringResource(R.string.rhythm_details)) {
                ctl.expandedId.value = if (expanded) null else r.id
            }
        }
        if (expanded) RhythmDetails(vm, ctl, r, main, hebrew, previewing, targetName)
    }
}

@Composable
private fun RhythmDetails(vm: StudioViewModel, ctl: RhythmPreview, r: Rhythm, main: RhythmPart, hebrew: Boolean, previewing: Boolean, targetName: String?) {
    val opts by ctl.options.collectAsState()
    val preview by ctl.state.collectAsState()
    val project by vm.project.collectAsState()
    val p = project ?: return
    Column(Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        r.structure?.let { s ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.rhythm_structure) + ": ", color = C.text2, style = MaterialTheme.typography.bodySmall)
                Text(s, color = C.brass, style = MaterialTheme.typography.bodyMedium.copy(textDirection = TextDirection.Ltr,
                    fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace))
            }
        }
        if (r.aliases.isNotEmpty()) Text(stringResource(R.string.rhythm_also_known, r.aliases.joinToString(", ")), color = C.text3,
            style = MaterialTheme.typography.bodySmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
        // large pattern view of the chosen variation
        PatternThumb(r, main, Modifier.fillMaxWidth().height(72.dp), detailed = true)
        // variations
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.horizontalScroll(rememberScrollState())) {
            Text(stringResource(R.string.rhythm_variation), color = C.text2, style = MaterialTheme.typography.labelMedium, modifier = Modifier.padding(end = 6.dp))
            r.mains.forEach { v ->
                Chip(v.label, v.label == main.label, Modifier.padding(end = 4.dp).widthIn(min = 48.dp).testTag("rhythm_var_${r.id}_${v.label}"), inPanel = true) {
                    ctl.variation.value = ctl.variation.value + (r.id to v.label)
                    // switching variation while it plays swaps it on the fly
                    if (previewing) ctl.start(r, v, preview?.extra)
                }
            }
        }
        // ornament layers over the skeleton (the band and the step sequencer play what is switched on)
        OrnamentLayerRow(r, r.mains.firstOrNull { it.label == main.label } ?: main, hebrew) { if (previewing) ctl.start(r, ctl.mainOf(r), preview?.extra) }
        // parts in context
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.horizontalScroll(rememberScrollState())) {
            Text(stringResource(R.string.rhythm_audition), color = C.text2, style = MaterialTheme.typography.labelMedium, modifier = Modifier.padding(end = 6.dp))
            listOf(PartKind.INTRO, PartKind.FILL, PartKind.ENDING).forEach { k ->
                if (r.parts(k).isNotEmpty()) {
                    val on = previewing && preview?.extra == k
                    StudioButton(Modifier.padding(end = 4.dp).testTag("rhythm_part_${r.id}_${k.name}"), glyph = if (on) Glyph.STOP else Glyph.PLAY,
                        label = partLabel(k), active = on) { ctl.toggle(r, main, k) }
                }
            }
        }
        // apply options
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
            Chip(stringResource(R.string.rhythm_mode_replace), opts.mode == RhythmOps.Mode.REPLACE, inPanel = true) { ctl.options.value = opts.copy(mode = RhythmOps.Mode.REPLACE) }
            Chip(stringResource(R.string.rhythm_mode_add), opts.mode == RhythmOps.Mode.ADD_AT_PLAYHEAD, Modifier.testTag("rhythm_mode_add"), inPanel = true) {
                ctl.options.value = opts.copy(mode = RhythmOps.Mode.ADD_AT_PLAYHEAD)
            }
        }
        ToggleRow(stringResource(R.string.rhythm_opt_intro), opts.intro) { ctl.options.value = opts.copy(intro = it) }
        ToggleRow(stringResource(R.string.rhythm_opt_fill), opts.fill) { ctl.options.value = opts.copy(fill = it) }
        ToggleRow(stringResource(R.string.rhythm_opt_tempo, r.tempo), opts.tempo) { ctl.options.value = opts.copy(tempo = it) }
        if (r.num != p.timeSigNum || r.den != p.timeSigDen)
            ToggleRow(stringResource(R.string.rhythm_opt_meter, r.meter), opts.meter) { ctl.options.value = opts.copy(meter = it) }
        Presets.byId(r.kit)?.let { kit ->
            ToggleRow(stringResource(R.string.rhythm_opt_kit), opts.kit, sub = kit.name(hebrew)) { ctl.options.value = opts.copy(kit = it) }
        }
        if (opts.mode == RhythmOps.Mode.ADD_AT_PLAYHEAD)
            ValueSlider(stringResource(R.string.rhythm_bars), opts.bars.toFloat(), 1f, 16f, format = { it.toInt().toString() }) {
                ctl.options.value = opts.copy(bars = it.toInt().coerceIn(1, 16))
            }
        Text(targetName?.let { stringResource(R.string.rhythm_target, it) } ?: stringResource(R.string.rhythm_target_new),
            color = C.text2, style = MaterialTheme.typography.bodySmall)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            StudioButton(Modifier.weight(1f).testTag("rhythm_apply_${r.id}"), glyph = Glyph.CHECK, label = stringResource(R.string.rhythm_apply), active = true) {
                if (ctl.apply(r, main) != null) vm.toast(R.string.rhythm_applied, r.name(hebrew))
            }
            StudioButton(Modifier.weight(1f), glyph = Glyph.EDIT, label = stringResource(R.string.rhythm_apply_edit)) {
                if (ctl.apply(r, main) != null) { vm.toast(R.string.rhythm_applied, r.name(hebrew)); vm.navigate(Screen.EDIT) }
            }
        }
    }
}

/**
 * The groove at a glance: one lane per role (low, back, time, colour), one cell per step, beats
 * marked. Always drawn left to right, also in Hebrew, like a score.
 */
@Composable
fun PatternThumb(r: Rhythm, part: RhythmPart, modifier: Modifier = Modifier, detailed: Boolean = false, playStep: Int = -1) {
    val roles = remember(part) { RhythmAnalysis.roles(part) }
    val lanes = remember(roles) {
        listOf(
            roles[DrumRole.LOW.ordinal],
            roles[DrumRole.BACK.ordinal],
            BooleanArray(part.steps) { roles[DrumRole.TIME.ordinal][it] || roles[DrumRole.OPEN.ordinal][it] },
            BooleanArray(part.steps) { roles[DrumRole.HAND.ordinal][it] || roles[DrumRole.BELL.ordinal][it] },
        ).withIndex().filter { (_, lane) -> lane.any { it } }
    }
    val colors = listOf(C.brass, C.copper, C.sage, C.text2)
    val beat = (r.stepsPerBar / (if (r.den == 8 && r.num % 3 == 0) r.num / 3 else r.num).coerceAtLeast(1)).coerceAtLeast(1)
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        Canvas(modifier.clip(RoundedCornerShape(8.dp)).background(C.surface2).semantics { contentDescription = r.meter }) {
            val n = part.steps
            val cw = size.width / n
            val rows = maxOf(1, lanes.size)
            val rh = size.height / rows
            for (i in 0 until n step beat) if ((i / beat) % 2 == 0) drawRect(C.surface3,
                Offset(i * cw, 0f), Size(cw * minOf(beat, n - i) - 1f, size.height))
            if (playStep in 0 until n) drawRect(C.glow, Offset(playStep * cw, 0f), Size(cw, size.height))
            for (i in 0 until n step r.stepsPerBar) if (i > 0) drawLine(C.gridStrong, Offset(i * cw, 0f), Offset(i * cw, size.height), 2f)
            lanes.forEachIndexed { li, (role, lane) ->
                val col = colors[role]
                lane.forEachIndexed { i, on ->
                    if (on) {
                        val pad = if (detailed) 2f else 1f
                        drawRoundRect(col, Offset(i * cw + pad, li * rh + pad), Size(maxOf(1f, cw - 2 * pad), maxOf(1f, rh - 2 * pad)), CornerRadius(3f))
                    }
                }
            }
        }
    }
}
