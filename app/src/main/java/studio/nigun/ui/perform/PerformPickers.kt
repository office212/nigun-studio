package studio.nigun.ui.perform

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import studio.nigun.R
import studio.nigun.Screen
import studio.nigun.StudioViewModel
import studio.nigun.arranger.BandStyle
import studio.nigun.arranger.StyleGroup
import studio.nigun.arranger.StyleLibrary
import studio.nigun.instruments.Family
import studio.nigun.instruments.Preset
import studio.nigun.instruments.Presets
import studio.nigun.ui.components.*
import studio.nigun.ui.theme.C

/** Horizontal level slider (dB), with TalkBack adjust; double-tap resets to [default]. */
@Composable
fun HSlider(value: Float, min: Float, max: Float, default: Float, modifier: Modifier = Modifier, description: String, format: (Float) -> String, onChange: (Float) -> Unit) {
    var w by remember { mutableFloatStateOf(1f) }
    val cur by rememberUpdatedState(value)
    val frac = ((value - min) / (max - min)).coerceIn(0f, 1f)
    Box(
        modifier.height(32.dp).onSizeChanged { w = it.width.toFloat() }
            .semantics {
                contentDescription = description; stateDescription = format(value)
                progressBarRangeInfo = ProgressBarRangeInfo(frac, 0f..1f)
                setProgress { t -> onChange(min + t.coerceIn(0f, 1f) * (max - min)); true }
            }
            .pointerInput(min, max) { detectTapGestures(onDoubleTap = { onChange(default) }) }
            .pointerInput(min, max) {
                detectDragGestures { ch, d -> ch.consume(); onChange((cur + d.x / w * (max - min)).coerceIn(min, max)) }
            },
        contentAlignment = Alignment.CenterStart,
    ) {
        Box(Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp)).background(C.surface3))
        Box(Modifier.fillMaxWidth(frac).height(6.dp).clip(RoundedCornerShape(3.dp)).background(C.brass))
        Box(Modifier.fillMaxWidth(frac.coerceAtLeast(0.02f)), contentAlignment = Alignment.CenterEnd) {
            Box(Modifier.size(18.dp).clip(RoundedCornerShape(50)).background(C.text))
        }
    }
}

@Composable
private fun PickerFrame(title: String, onDismiss: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Column(
            Modifier.fillMaxWidth(0.96f).fillMaxHeight(0.94f).clip(studio.nigun.ui.theme.Shapes.large).background(C.surface).padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(title, Modifier.weight(1f), color = C.text, style = MaterialTheme.typography.titleLarge)
                StudioButton(glyph = Glyph.CLOSE, description = stringResource(R.string.close)) { onDismiss() }
            }
            content()
        }
    }
}

/** Instruments you played last and the ones you reach for most, one tap each, then every preset by family. */
@Composable
fun InstrumentPicker(vm: StudioViewModel, hebrew: Boolean, onDismiss: () -> Unit) {
    // the last instruments played (kept by setMelodyPreset, up to 8) come first, then the usual ones
    val recent = remember { vm.prefs.recentPresets.mapNotNull { Presets.byId(it) }.filter { it.family != Family.DRUMS } }
    val quick = recent + listOf("piano.grand", "keys.tine", "organ.mizrahi", "organ.jazz", "world.oud", "world.qanun", "str.ensemble", "klezmer.accordion",
        "klezmer.clarinet", "wind.ney", "violin.arabic.tarab", "lead.saw").mapNotNull { Presets.byId(it) }.filter { q -> recent.none { it.id == q.id } }
    var family by remember { mutableStateOf<Family?>(null) }
    val ctx = LocalContext.current
    PickerFrame(stringResource(R.string.pf_pick_instrument), onDismiss) {
        Text(stringResource(R.string.pf_pick_instrument_hint), color = C.text2, style = MaterialTheme.typography.bodySmall)
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            StudioButton(label = stringResource(if (recent.isEmpty()) R.string.pf_quick else R.string.pf_quick_recent), active = family == null) { family = null }
            Family.entries.filter { f -> Presets.family(f).any { f != Family.DRUMS && f != Family.SAMPLER } }.forEach { f ->
                val res = ctx.resources.getIdentifier("fam_${f.name}", "string", ctx.packageName)
                StudioButton(label = if (res != 0) ctx.getString(res) else f.name, active = family == f) { family = f }
            }
        }
        val list = if (family == null) quick else Presets.family(family!!)
        LazyVerticalGrid(GridCells.Adaptive(150.dp), Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(list, key = { it.id }) { pr -> PresetTile(pr, hebrew, pr.id == vm.perform.melodyPresetId) { vm.perform.setMelodyPreset(pr.id); onDismiss() } }
        }
        StudioButton(Modifier.fillMaxWidth(), glyph = Glyph.KEYS, label = stringResource(R.string.pf_all_instruments)) { onDismiss(); vm.tab(Screen.PLAY) }
    }
}

@Composable
fun PresetTile(pr: Preset, hebrew: Boolean, selected: Boolean, onClick: () -> Unit) {
    Column(
        Modifier.clip(studio.nigun.ui.theme.Shapes.large).panel(studio.nigun.ui.theme.Dim.rLarge)
            .then(if (selected) Modifier.border(2.dp, C.brass, studio.nigun.ui.theme.Shapes.large) else Modifier)
            .clickable(role = Role.Button) { onClick() }.semantics { contentDescription = pr.name(hebrew) }.padding(8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        InstrumentArt(pr.instrumentId, Modifier.fillMaxWidth().height(64.dp))
        Spacer(Modifier.height(4.dp))
        Text(pr.name(hebrew), color = C.text, style = MaterialTheme.typography.labelLarge, maxLines = 2, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
    }
}

/** Search the styles by name in Hebrew or English, filter by group and meter; favourites and recent first. */
@Composable
fun StylePicker(vm: StudioViewModel, hebrew: Boolean, onDismiss: () -> Unit) {
    var query by remember { mutableStateOf("") }
    var group by remember { mutableStateOf<StyleGroup?>(null) }
    var scale by remember { mutableStateOf<studio.nigun.model.ScaleType?>(null) }
    var meter by remember { mutableStateOf<String?>(null) }
    val ctx = LocalContext.current
    var favs by remember { mutableStateOf(vm.prefs.favoriteStyles) }
    val recent = vm.prefs.recentStyles
    val current = vm.arranger.ui.collectAsState().value.styleId
    PickerFrame(stringResource(R.string.pf_pick_style), onDismiss) {
        Row(Modifier.fillMaxWidth().height(48.dp).clip(studio.nigun.ui.theme.Shapes.medium).background(C.surface2).padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            BasicTextField(query, { query = it }, Modifier.weight(1f).testTag("pf.styleSearch"), singleLine = true,
                textStyle = MaterialTheme.typography.bodyLarge.copy(color = C.text), cursorBrush = SolidColor(C.brass),
                decorationBox = { inner -> if (query.isEmpty()) Text(stringResource(R.string.pf_style_search), color = C.text2); inner() })
        }
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            StudioButton(label = stringResource(R.string.pf_all), active = group == null) { group = null }
            StyleGroup.entries.filter { g -> StyleLibrary.all.any { it.group == g } }.forEach { g ->
                StudioButton(label = if (hebrew) g.he else g.en, active = group == g) { group = g }
            }
        }
        vm.project.collectAsState().value?.let { song ->
            Row(Modifier.fillMaxWidth().clip(studio.nigun.ui.theme.Shapes.medium).background(C.surface2).clickable(role = Role.Button) { vm.perform.useSong(); onDismiss() }
                .padding(horizontal = 12.dp, vertical = 8.dp).testTag("pf.songMode"), verticalAlignment = Alignment.CenterVertically) {
                GlyphIcon(Glyph.SONG, C.brass, size = 22.dp)
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text(stringResource(R.string.pf_song_mode), color = C.text, style = MaterialTheme.typography.titleSmall)
                    Text(stringResource(R.string.pf_song_mode_sub, song.name), color = C.text2, style = MaterialTheme.typography.bodySmall, maxLines = 2)
                }
            }
        }
        // maqam and meter
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            StyleLibrary.all.mapNotNull { it.scale }.distinct().forEach { sc ->
                val res = ctx.resources.getIdentifier("scale_${sc.name}", "string", ctx.packageName)
                StudioButton(label = studio.nigun.ui.theme.Names.withArabic(if (res != 0) ctx.getString(res) else sc.name, studio.nigun.model.Maqamat.forScale(sc)?.nameAr), active = scale == sc, activeColor = C.sage) { scale = if (scale == sc) null else sc }
            }
            StyleLibrary.all.map { "${it.beatsPerBar}/${it.beatUnit}" }.distinct().sorted().forEach { m ->
                StudioButton(label = m, active = meter == m, activeColor = C.sage) { meter = if (meter == m) null else m }
            }
        }
        val q = query.trim().lowercase()
        val list = StyleLibrary.all.filter { s ->
            (scale == null || s.scale == scale) && (meter == null || "${s.beatsPerBar}/${s.beatUnit}" == meter) &&
            (group == null || s.group == group) && (q.isEmpty() || s.nameEn.lowercase().contains(q) || s.nameHe.contains(q) ||
                s.tags.any { it.lowercase().contains(q) } || "${s.beatsPerBar}/${s.beatUnit}" == q)
        }.sortedWith(compareBy({ it.id !in favs }, { recent.indexOf(it.id).let { i -> if (i < 0) 99 else i } }))
        LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            items(list, key = { it.id }) { s ->
                StyleRow(s, hebrew, s.id == current, s.id in favs,
                    // from the saved ones: an import may have added some while this list was open
                    onFav = { val on = s.id !in favs; favs = vm.prefs.favoriteStyles.let { if (on) it + s.id else it - s.id }; vm.prefs.favoriteStyles = favs }) {
                    vm.prefs.recentStyles = listOf(s.id) + recent.filter { it != s.id }
                    vm.perform.selectStyle(s.id); onDismiss()
                }
            }
        }
        StudioButton(Modifier.fillMaxWidth(), glyph = Glyph.DRUMS, label = stringResource(R.string.pf_all_rhythms)) { onDismiss(); vm.tab(Screen.RHYTHMS) }
    }
}

@Composable
private fun StyleRow(s: BandStyle, hebrew: Boolean, selected: Boolean, fav: Boolean, onFav: () -> Unit, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clip(studio.nigun.ui.theme.Shapes.medium).panel(studio.nigun.ui.theme.Dim.rMedium)
            .then(if (selected) Modifier.border(2.dp, C.brass, studio.nigun.ui.theme.Shapes.medium) else Modifier)
            .clickable(role = Role.Button) { onClick() }.padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(if (hebrew) s.nameHe else s.nameEn, color = C.text, style = MaterialTheme.typography.titleSmall, maxLines = 2)
            Text((if (hebrew) s.descriptionHe else s.descriptionEn).ifBlank { if (hebrew) s.group.he else s.group.en }, color = C.text2,
                style = MaterialTheme.typography.bodySmall, maxLines = 2)
        }
        Pill("${s.beatsPerBar}/${s.beatUnit}", C.brass)
        Spacer(Modifier.width(4.dp))
        Pill("${s.tempo}", C.text2)
        StudioButton(label = if (fav) "★" else "☆", description = stringResource(R.string.pf_favorite), active = fav) { onFav() }
    }
}
