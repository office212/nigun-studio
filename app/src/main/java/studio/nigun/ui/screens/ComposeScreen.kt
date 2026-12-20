package studio.nigun.ui.screens

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import studio.nigun.R
import studio.nigun.StudioViewModel
import studio.nigun.composer.*
import studio.nigun.genreLabel
import studio.nigun.model.NOTE_NAMES_SHARP
import studio.nigun.ui.components.*
import studio.nigun.ui.theme.C

@Composable
fun ComposeScreen(vm: StudioViewModel) {
    val project by vm.project.collectAsState()
    var genre by remember { mutableStateOf(Genre.POP) }
    var mood by remember { mutableStateOf(Mood.HAPPY) }
    var tempo by remember { mutableFloatStateOf(Genre.POP.tempo.toFloat()) }
    var structure by remember { mutableStateOf(Structure.SHORT) }
    var key by remember { mutableIntStateOf(-1) }
    var scale by remember { mutableStateOf<studio.nigun.model.ScaleType?>(null) }
    Column(Modifier.fillMaxSize()) {
        ScreenHeader(vm, stringResource(R.string.compose_title))
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 14.dp, vertical = 4.dp)) {
            var tradition by TraditionState.mode
            Segmented(listOf(false to stringResource(R.string.compose_mode_genre), true to stringResource(R.string.compose_mode_tradition)), tradition,
                Modifier.fillMaxWidth().padding(vertical = 6.dp).testTag("compose.mode")) { tradition = it }
            if (tradition) TraditionPanel(vm) else {
                Text(stringResource(R.string.compose_desc), color = C.text2, style = MaterialTheme.typography.bodyMedium)
                SectionTitle(stringResource(R.string.genre))
                ChoiceGrid(Genre.entries.map { it to stringResource(genreLabel(it)) }, genre) { genre = it; tempo = it.tempo.toFloat() }
                SectionTitle(stringResource(R.string.mood))
                ChoiceGrid(Mood.entries.map { it to stringResource(moodLabel(it)) }, mood) { mood = it }
                SectionTitle(stringResource(R.string.structure))
                ChoiceGrid(Structure.entries.map { it to stringResource(structureLabel(it)) }, structure) { structure = it }
                SectionTitle(stringResource(R.string.tempo))
                ValueSlider(stringResource(R.string.tempo), tempo, 60f, 180f, format = { "${it.toInt()} BPM" }) { tempo = Math.round(it).toFloat() }
                if (genre == Genre.ARABIC || genre == Genre.MIZRAHI || genre == Genre.HASIDIC) {
                    SectionTitle(stringResource(R.string.compose_maqam))
                    val fam = if (genre == Genre.HASIDIC) studio.nigun.model.ScaleFamily.JEWISH else studio.nigun.model.ScaleFamily.MAQAM
                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        StudioButton(label = stringResource(R.string.compose_maqam_auto), active = scale == null) { scale = null }
                        studio.nigun.model.ScaleType.entries.filter { it.family == fam }.forEach { s ->
                            StudioButton(label = studio.nigun.ui.scaleName(s), active = scale == s) { scale = s }
                        }
                    }
                } else if (scale != null) scale = null
                SectionTitle(stringResource(R.string.key))
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    StudioButton(label = stringResource(R.string.key_auto), active = key < 0) { key = -1 }
                    NOTE_NAMES_SHARP.forEachIndexed { i, n -> StudioButton(label = n, active = key == i) { key = i } }
                }
                Spacer(Modifier.height(16.dp))
                val settings = ComposeSettings(genre, mood, tempo.toInt(), structure, key, scale).copy(descent = project?.descent ?: studio.nigun.model.Descent.AUTO)
                StudioButton(Modifier.fillMaxWidth(), glyph = Glyph.SPARK, label = stringResource(R.string.generate_new), active = true) { vm.compose(settings, true) }
                Spacer(Modifier.height(8.dp))
                if (project != null) StudioButton(Modifier.fillMaxWidth(), glyph = Glyph.PLUS, label = stringResource(R.string.generate_add)) { vm.compose(settings, false) }

                SectionTitle(stringResource(R.string.variations))
                if (project?.composer == null) {
                    Text(stringResource(R.string.no_composition), color = C.text2, style = MaterialTheme.typography.bodyMedium)
                } else {
                    Text(stringResource(R.string.variations_hint), color = C.text2, style = MaterialTheme.typography.bodyMedium)
                    Spacer(Modifier.height(6.dp))
                    val roles = Role.entries.filter { r -> project!!.tracks.any { t -> t.clips.any { it.role == r.key } } }
                    roles.chunked(2).forEach { row ->
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(vertical = 4.dp)) {
                            row.forEach { r -> StudioButton(Modifier.weight(1f), glyph = Glyph.DICE, label = stringResource(R.string.vary, stringResource(roleLabel(r)))) { vm.vary(r) } }
                            if (row.size == 1) Spacer(Modifier.weight(1f))
                        }
                    }
                }
            }
            Spacer(Modifier.height(24.dp))
        }
    }
}

@Composable
fun <T> ChoiceGrid(options: List<Pair<T, String>>, selected: T, onSelect: (T) -> Unit) {
    options.chunked(3).forEach { row ->
        Row(Modifier.padding(vertical = 3.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            row.forEach { (v, label) -> StudioButton(Modifier.weight(1f), label = label, active = v == selected) { onSelect(v) } }
            repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
        }
    }
}

fun moodLabel(m: Mood) = when (m) {
    Mood.HAPPY -> R.string.mood_happy; Mood.SAD -> R.string.mood_sad; Mood.DARK -> R.string.mood_dark
    Mood.EPIC -> R.string.mood_epic; Mood.CALM -> R.string.mood_calm; Mood.ROMANTIC -> R.string.mood_romantic
}
fun structureLabel(s: Structure) = when (s) {
    Structure.LOOP -> R.string.structure_loop; Structure.SHORT -> R.string.structure_short
    Structure.SONG -> R.string.structure_song; Structure.AABA -> R.string.structure_aaba
}
fun roleLabel(r: Role) = when (r) {
    Role.CHORDS -> R.string.role_chords; Role.BASS -> R.string.role_bass; Role.DRUMS -> R.string.role_drums
    Role.MELODY -> R.string.role_melody; Role.PAD -> R.string.role_pad
}
