package studio.nigun.ui.wizard

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import studio.nigun.R
import studio.nigun.Screen
import studio.nigun.StudioViewModel
import studio.nigun.arranger.Chord
import studio.nigun.arranger.ChordType
import studio.nigun.arranger.StyleGroup
import studio.nigun.arranger.StyleLibrary
import studio.nigun.instruments.Presets
import studio.nigun.model.NOTE_NAMES_SHARP
import studio.nigun.model.ScaleType
import studio.nigun.ui.components.*
import studio.nigun.ui.screens.ScreenHeader
import studio.nigun.ui.theme.C

private enum class Step { STYLE, CHORDS, FORM, MELODY, DONE }

/**
 * A song without the studio: choose a style, a chord progression (or two: verse and chorus), the
 * order of the parts, and how the melody comes in; the band is arranged into tracks, you listen,
 * play over it, and export. The full studio stays available for everything after that.
 */
@Composable
fun SongWizardScreen(vm: StudioViewModel) {
    val ui by vm.ui.collectAsState()
    val he = ui.hebrew
    var step by remember { mutableStateOf(Step.STYLE) }
    val start = remember { StyleLibrary.byId(vm.arranger.ui.value.styleId) ?: StyleLibrary.byId(StyleLibrary.defaultId)!! }
    var plan by remember {
        val sc = start.scale ?: ScaleType.MAJOR
        val root = start.scale?.defaultRoot ?: 0
        val pr = Progressions.forStyle(start, root)
        mutableStateOf(SongPlan(start.id, start.tempo, root, sc, pr[0].chords, pr.getOrElse(1) { pr[0] }.chords))
    }
    var suggest by remember { mutableStateOf(true) }
    var melodyPreset by remember { mutableStateOf(vm.perform.melodyPresetId) }
    var built by remember { mutableStateOf<String?>(null) }
    val style = StyleLibrary.byId(plan.styleId)

    Column(Modifier.fillMaxSize()) {
        ScreenHeader(vm, stringResource(R.string.wiz_title))
        StepDots(step)
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            when (step) {
                Step.STYLE -> {
                    Hint(stringResource(R.string.wiz_style_hint))
                    var group by remember { mutableStateOf(style?.group) }
                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        StyleGroup.entries.filter { g -> StyleLibrary.all.any { it.group == g } }.forEach { g ->
                            StudioButton(Modifier.heightIn(min = 48.dp).testTag("wiz.group.${g.name}"), label = if (he) g.he else g.en, active = group == g) { group = g }
                        }
                    }
                    if (group == StyleGroup.ORIENTAL) FormChoice(plan, he) { plan = it }
                    StyleLibrary.all.filter { group == null || it.group == group }.chunked(2).forEach { row ->
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            row.forEach { st ->
                                Choice(if (he) st.nameHe else st.nameEn, (if (he) st.descriptionHe else st.descriptionEn).ifBlank { "${st.beatsPerBar}/${st.beatUnit} · ${st.tempo}" },
                                    st.id == plan.styleId, Modifier.weight(1f).testTag("wiz.style.${st.id}")) {
                                    val sc = st.scale ?: plan.scale.takeIf { it.family == studio.nigun.model.ScaleFamily.WESTERN } ?: ScaleType.MAJOR
                                    val root = st.scale?.defaultRoot ?: plan.root
                                    val pr = Progressions.forStyle(st, root)
                                    plan = plan.copy(styleId = st.id, tempo = st.tempo, scale = sc, root = root, verse = pr[0].chords, chorus = pr.getOrElse(1) { pr[0] }.chords)
                                }
                            }
                            if (row.size == 1) Spacer(Modifier.weight(1f))
                        }
                    }
                    Labeled(stringResource(R.string.pf_tempo)) {
                        StudioButton(Modifier.size(56.dp), label = "−") { plan = plan.copy(tempo = (plan.tempo - 4).coerceAtLeast(40)) }
                        Text("${plan.tempo}", Modifier.padding(horizontal = 16.dp), color = C.text, style = MaterialTheme.typography.headlineSmall)
                        StudioButton(Modifier.size(56.dp), label = "+") { plan = plan.copy(tempo = (plan.tempo + 4).coerceAtMost(240)) }
                    }
                    Labeled(stringResource(R.string.wiz_key)) {
                        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            NOTE_NAMES_SHARP.forEachIndexed { k, n ->
                                StudioButton(Modifier.heightIn(min = 48.dp), label = n, active = plan.root == k) {
                                    val pr = Progressions.forStyle(style, k)
                                    plan = plan.copy(root = k, verse = pr[0].chords, chorus = pr.getOrElse(1) { pr[0] }.chords)
                                }
                            }
                        }
                    }
                }
                Step.CHORDS -> {
                    Hint(stringResource(R.string.wiz_chords_hint))
                    val suggestions = Progressions.forStyle(style, plan.root)
                    for ((label, isChorus) in listOf(stringResource(R.string.wiz_verse) to false, stringResource(R.string.wiz_chorus) to true)) {
                        Text(label, color = C.text, style = MaterialTheme.typography.titleMedium)
                        val cur = if (isChorus) plan.chorus else plan.verse
                        ChordRow(cur, Modifier.testTag(if (isChorus) "wiz.chorus" else "wiz.verse")) { idx, ch ->
                            val l = cur.toMutableList().also { if (idx < it.size) it[idx] = ch else it += ch }
                            plan = if (isChorus) plan.copy(chorus = l) else plan.copy(verse = l)
                        }
                        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            suggestions.forEach { pr ->
                                StudioButton(Modifier.heightIn(min = 48.dp), label = (if (he) pr.he else pr.en) + " · " + pr.chords.joinToString(" ") { it.name() },
                                    active = pr.chords == cur) { plan = if (isChorus) plan.copy(chorus = pr.chords) else plan.copy(verse = pr.chords) }
                            }
                        }
                    }
                    Labeled(stringResource(R.string.wiz_bars_per_chord)) {
                        listOf(1, 2).forEach { b -> StudioButton(Modifier.heightIn(min = 48.dp), label = "$b", active = plan.barsPerChord == b) { plan = plan.copy(barsPerChord = b) } }
                    }
                }
                Step.FORM -> {
                    Hint(stringResource(R.string.wiz_form_hint))
                    ToggleRow(stringResource(R.string.pf_intro), plan.intro) { plan = plan.copy(intro = it) }
                    plan.blocks.forEachIndexed { bi, b ->
                        Row(Modifier.fillMaxWidth().clip(studio.nigun.ui.theme.Shapes.medium).background(C.surface2).padding(8.dp), verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text("${bi + 1}. " + (if (he) b.part.he else b.part.en), Modifier.weight(1f), color = C.text, style = MaterialTheme.typography.titleSmall)
                            StudioButton(Modifier.size(48.dp), label = "−") { plan = plan.copy(blocks = plan.blocks.toMutableList().also { it[bi] = b.copy(bars = (b.bars - 4).coerceAtLeast(4)) }) }
                            Text(stringResource(R.string.wiz_bars, b.bars), color = C.text2)
                            StudioButton(Modifier.size(48.dp), label = "+") { plan = plan.copy(blocks = plan.blocks.toMutableList().also { it[bi] = b.copy(bars = (b.bars + 4).coerceAtMost(32)) }) }
                            listOf("A", "B", "C", "D").forEachIndexed { v, l -> StudioButton(Modifier.size(44.dp), label = l, active = b.variation == v) {
                                plan = plan.copy(blocks = plan.blocks.toMutableList().also { it[bi] = b.copy(variation = v) }) } }
                            StudioButton(Modifier.size(48.dp), glyph = Glyph.TRASH, description = stringResource(R.string.delete)) {
                                if (plan.blocks.size > 1) plan = plan.copy(blocks = plan.blocks.filterIndexed { k, _ -> k != bi })
                            }
                        }
                    }
                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        SongPart.entries.forEach { part ->
                            StudioButton(Modifier.heightIn(min = 48.dp), glyph = Glyph.PLUS, label = if (he) part.he else part.en) {
                                plan = plan.copy(blocks = plan.blocks + SongBlock(part, 8, if (part == SongPart.CHORUS) 2 else if (part == SongPart.SOLO) 3 else 1))
                            }
                        }
                    }
                    ToggleRow(stringResource(R.string.pf_ending), plan.ending) { plan = plan.copy(ending = it) }
                    val bars = plan.blocks.sumOf { it.bars }
                    Text(stringResource(R.string.wiz_length, bars, (bars * (style?.beatsPerBar ?: 4) * 60.0 / plan.tempo).toInt()), color = C.text2)
                }
                Step.MELODY -> {
                    Hint(stringResource(R.string.wiz_melody_hint))
                    Choice(stringResource(R.string.wiz_melody_suggest), stringResource(R.string.wiz_melody_suggest_sub), suggest, Modifier.fillMaxWidth().testTag("wiz.suggest")) { suggest = true }
                    Choice(stringResource(R.string.wiz_melody_play), stringResource(R.string.wiz_melody_play_sub), !suggest, Modifier.fillMaxWidth().testTag("wiz.playMelody")) { suggest = false }
                    Text(stringResource(R.string.wiz_melody_instrument), color = C.text, style = MaterialTheme.typography.titleSmall)
                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf("piano.grand", "keys.tine", "violin.arabic.tarab", "klezmer.clarinet", "wind.ney", "world.oud", "world.qanun", "klezmer.violin", "wind.altosax", "lead.mizrahi")
                            .mapNotNull { Presets.byId(it) }.forEach { pr ->
                                StudioButton(Modifier.heightIn(min = 48.dp), label = pr.name(he), active = melodyPreset == pr.id) { melodyPreset = pr.id }
                            }
                    }
                }
                Step.DONE -> {
                    if (built == null) {
                        Hint(stringResource(R.string.wiz_build_hint))
                        StudioButton(Modifier.fillMaxWidth().height(64.dp).testTag("wiz.build"), glyph = Glyph.SPARK, label = stringResource(R.string.wiz_build), active = true) {
                            built = vm.buildGuidedSong(plan, suggest, melodyPreset)
                        }
                    } else {
                        Hint(stringResource(R.string.wiz_built))
                        StudioButton(Modifier.fillMaxWidth().height(60.dp).testTag("wiz.listen"), glyph = Glyph.PLAY, label = stringResource(R.string.wiz_listen), active = true) { vm.seek(0); vm.play() }
                        StudioButton(Modifier.fillMaxWidth().height(60.dp).testTag("wiz.playOver"), glyph = Glyph.KEYS, label = stringResource(R.string.wiz_play_over)) {
                            vm.stop(); vm.perform.useSong(); vm.tab(Screen.PERFORM)
                        }
                        StudioButton(Modifier.fillMaxWidth().height(60.dp).testTag("wiz.export"), glyph = Glyph.SHARE, label = stringResource(R.string.wiz_export)) { vm.stop(); vm.navigate(Screen.EXPORT) }
                        StudioButton(Modifier.fillMaxWidth().height(60.dp).testTag("wiz.studio"), glyph = Glyph.SONG, label = stringResource(R.string.wiz_open_studio)) { vm.stop(); vm.tab(Screen.ARRANGE) }
                    }
                }
            }
        }
        // back / next
        Row(Modifier.fillMaxWidth().padding(10.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            if (step != Step.STYLE && built == null) StudioButton(Modifier.weight(1f).height(56.dp).testTag("wiz.back"), label = stringResource(R.string.wiz_back)) { step = Step.entries[step.ordinal - 1] }
            if (step != Step.DONE) StudioButton(Modifier.weight(2f).height(56.dp).testTag("wiz.next"), label = stringResource(R.string.wiz_next), active = true) { step = Step.entries[step.ordinal + 1] }
        }
    }
}

@Composable
private fun StepDots(step: Step) {
    val names = listOf(R.string.wiz_step_style, R.string.wiz_step_chords, R.string.wiz_step_form, R.string.wiz_step_melody, R.string.wiz_step_done)
    Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        names.forEachIndexed { i, n ->
            val on = i <= step.ordinal
            Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                Box(Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp)).background(if (on) C.brass else C.surface3))
                FitText(stringResource(n), color = if (i == step.ordinal) C.text else C.text2, style = MaterialTheme.typography.labelSmall)
            }
        }
    }
}

@Composable
private fun Hint(text: String) { Text(text, color = C.text2, style = MaterialTheme.typography.bodyMedium) }

@Composable
private fun Labeled(label: String, content: @Composable RowScope.() -> Unit) {
    Column {
        Text(label, color = C.text, style = MaterialTheme.typography.titleSmall)
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp), content = content)
    }
}

@Composable
private fun Choice(title: String, sub: String, on: Boolean, modifier: Modifier, onClick: () -> Unit) {
    Column(
        modifier.clip(studio.nigun.ui.theme.Shapes.large).background(if (on) C.surface3 else C.surface2)
            .border(2.dp, if (on) C.brass else C.outline.copy(alpha = 0.3f), studio.nigun.ui.theme.Shapes.large)
            .clickable(role = Role.Button) { onClick() }.semantics { contentDescription = title }.padding(12.dp),
    ) {
        Text(title, color = C.text, style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold), maxLines = 2)
        Text(sub, color = C.text2, style = MaterialTheme.typography.bodySmall, maxLines = 3)
    }
}

/** The chords of a progression as big chips; tap one to change it, + to add. */
@Composable
private fun ChordRow(chords: List<Chord>, modifier: Modifier, onSet: (Int, Chord) -> Unit) {
    var editing by remember { mutableStateOf<Int?>(null) }
    Row(modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        chords.forEachIndexed { i, ch ->
            Box(Modifier.size(width = 72.dp, height = 56.dp).clip(studio.nigun.ui.theme.Shapes.medium).background(C.wellColor).clickable { editing = i }
                .semantics { contentDescription = ch.name() }, contentAlignment = Alignment.Center) {
                Text(ch.name(), color = C.lcdText, style = MaterialTheme.typography.titleMedium)
            }
        }
        if (chords.size < 8) StudioButton(Modifier.size(56.dp), glyph = Glyph.PLUS, description = stringResource(R.string.wiz_add_chord)) { editing = chords.size }
    }
    editing?.let { idx ->
        val cur = chords.getOrNull(idx) ?: chords.lastOrNull() ?: Chord(0, ChordType.MAJ)
        var root by remember(idx) { mutableIntStateOf(cur.root) }
        var type by remember(idx) { mutableStateOf(cur.type) }
        Dialog(onDismissRequest = { editing = null }) {
            Column(Modifier.clip(studio.nigun.ui.theme.Shapes.large).background(C.surface).padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(Chord(root, type).name(), color = C.text, style = MaterialTheme.typography.headlineSmall)
                NOTE_NAMES_SHARP.toList().chunked(6).forEachIndexed { r, row ->
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) { row.forEachIndexed { c, n -> StudioButton(Modifier.weight(1f).heightIn(min = 48.dp), label = n, active = root == r * 6 + c) { root = r * 6 + c } } }
                }
                listOf(ChordType.MAJ, ChordType.MIN, ChordType.DOM7, ChordType.MAJ7, ChordType.MIN7, ChordType.SUS4, ChordType.DIM, ChordType.ROOT).chunked(4).forEach { row ->
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        row.forEach { t -> StudioButton(Modifier.weight(1f).heightIn(min = 48.dp), label = if (t == ChordType.ROOT) "1" else t.symbol.ifEmpty { "maj" }, active = type == t) { type = t } }
                    }
                }
                StudioButton(Modifier.fillMaxWidth().heightIn(min = 52.dp), label = stringResource(R.string.ok), active = true) { onSet(idx, Chord(root, type)); editing = null }
            }
        }
    }
}

/**
 * Song or an Arabic form (taqsim, sama'i, longa, bashraf, muwashshah, dulab): the form brings its
 * takht and its maqam; the melody is written in the form (FormBuilder). Tags: "wiz.form.<FORM or SONG>".
 */
@Composable
private fun FormChoice(plan: SongPlan, he: Boolean, onPlan: (SongPlan) -> Unit) {
    Text(stringResource(R.string.wiz_form_title), color = C.text, style = MaterialTheme.typography.titleSmall)
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        StudioButton(Modifier.heightIn(min = 48.dp).testTag("wiz.form.SONG"), label = stringResource(R.string.wiz_form_song), active = plan.form == null) { onPlan(plan.copy(form = null)) }
        studio.nigun.composer.ArabicForm.entries.forEach { f ->
            StudioButton(Modifier.heightIn(min = 48.dp).testTag("wiz.form.${f.name}"), label = if (he) f.he else f.en, active = plan.form == f) {
                val info = studio.nigun.arranger.TakhtMaqam.forScale(plan.scale) ?: studio.nigun.arranger.TakhtMaqam.byId("bayati")!!
                val root = if (plan.scale == info.scale) plan.root else info.tonic
                val styleId = when (f) {
                    studio.nigun.composer.ArabicForm.TAQSIM -> "taqsim." + info.id
                    else -> f.styleId?.let { StyleLibrary.inMaqam(it, info.id) ?: it } ?: plan.styleId
                }
                val st = StyleLibrary.byId(styleId)
                onPlan(plan.copy(form = f, styleId = st?.id ?: plan.styleId, tempo = st?.tempo ?: plan.tempo, scale = info.scale, root = root))
            }
        }
    }
    plan.form?.let { Text(it.certainty, color = C.text3, style = MaterialTheme.typography.bodySmall) }
}
