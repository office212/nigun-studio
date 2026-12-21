package studio.nigun.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import studio.nigun.R
import studio.nigun.StudioViewModel
import studio.nigun.arranger.TakhtMaqam
import studio.nigun.buildTradition
import studio.nigun.composer.ComposerForm
import studio.nigun.composer.FormPiece
import studio.nigun.composer.FormSection
import studio.nigun.composer.Tradition
import studio.nigun.composer.TraditionSpec
import studio.nigun.model.NOTE_NAMES_SHARP
import studio.nigun.model.PPQ
import studio.nigun.ui.components.*
import studio.nigun.ui.perform.maqamLabel
import studio.nigun.ui.theme.C

/**
 * The Compose screen's "traditional form" panel (round 6): the form, the maqam (or the shtayger), the
 * tonic, tempo, length, the taqsim's modulations, the band, and the seed with "another one". What will
 * be written is shown before it is written (sections, meters, bars, maqamat, length in seconds),
 * computed from the same seed, so the plan is the piece. Tags: "trad.form.<FORM>", "trad.maqam.<id>",
 * "trad.scale.<NAME>", "trad.another", "trad.seed", "trad.plan", "trad.build".
 */
@Composable
fun TraditionPanel(vm: StudioViewModel) {
    val ui by vm.ui.collectAsState()
    val h = ui.hebrew
    var spec by rememberSaveableSpec()
    val f = spec.form
    Text(stringResource(R.string.trad_desc), color = C.text2, style = MaterialTheme.typography.bodyMedium)

    SectionTitle(stringResource(R.string.trad_form))
    ComposerForm.entries.chunked(4).forEach { row ->
        Row(Modifier.padding(vertical = 3.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            row.forEach { cf ->
                StudioButton(Modifier.weight(1f).testTag("trad.form." + cf.name), label = if (h) cf.he else cf.en, active = cf == f) {
                    spec = spec.copy(form = cf, tempo = 0)
                }
            }
            repeat(4 - row.size) { Spacer(Modifier.weight(1f)) }
        }
    }
    Column(Modifier.fillMaxWidth().padding(top = 6.dp).clip(studio.nigun.ui.theme.Shapes.medium).background(C.surface).padding(10.dp)) {
        Text(stringResource(explainRes(f)), color = C.text, style = MaterialTheme.typography.bodyMedium)
        Spacer(Modifier.height(4.dp))
        Text(stringResource(R.string.trad_source, stringResource(certRes(f))), color = C.text3, style = MaterialTheme.typography.bodySmall)
    }

    if (f.jewish) {
        SectionTitle(stringResource(R.string.trad_scale))
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            Tradition.jewishScales().forEach { s ->
                StudioButton(Modifier.testTag("trad.scale." + s.name), label = studio.nigun.ui.scaleName(s), active = spec.scale == s) { spec = spec.copy(scale = s, root = -1) }
            }
        }
    } else {
        SectionTitle(stringResource(R.string.trad_maqam))
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            Tradition.maqamat().forEach { m ->
                StudioButton(Modifier.testTag("trad.maqam." + m.id), label = maqamLabel(m, h), active = spec.maqamId == m.id) { spec = spec.copy(maqamId = m.id, root = -1) }
            }
        }
    }
    SectionTitle(stringResource(R.string.trad_tonic))
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        StudioButton(label = stringResource(R.string.trad_tonic_auto) + " · " + NOTE_NAMES_SHARP[Tradition.rootOf(spec.copy(root = -1))], active = spec.root < 0) { spec = spec.copy(root = -1) }
        NOTE_NAMES_SHARP.forEachIndexed { i, n -> StudioButton(label = n, active = spec.root == i) { spec = spec.copy(root = i) } }
    }
    if (f == ComposerForm.TAQSIM) {
        Text(stringResource(R.string.trad_free_rhythm), Modifier.padding(top = 10.dp), color = C.text2, style = MaterialTheme.typography.bodyMedium)
        SectionTitle(stringResource(R.string.trad_mods))
        Segmented(listOf(1 to stringResource(R.string.trad_mods_n, 1), 2 to stringResource(R.string.trad_mods_n, 2)), spec.modulations, Modifier.width(200.dp)) { spec = spec.copy(modulations = it) }
    } else {
        SectionTitle(stringResource(R.string.tempo))
        val tempo = if (spec.tempo > 0) spec.tempo else Tradition.defaultTempo(f)
        ValueSlider(stringResource(R.string.tempo), tempo.toFloat(), 50f, 200f, format = { "${it.toInt()} BPM" }) { spec = spec.copy(tempo = Math.round(it)) }
        SectionTitle(stringResource(R.string.trad_band))
        Segmented(listOf(true to stringResource(R.string.trad_band_on), false to stringResource(R.string.trad_band_off)), spec.band, Modifier.fillMaxWidth()) { spec = spec.copy(band = it) }
    }
    SectionTitle(stringResource(R.string.trad_length))
    Segmented(listOf(0 to stringResource(R.string.trad_len_short), 1 to stringResource(R.string.trad_len_normal), 2 to stringResource(R.string.trad_len_long)),
        spec.length, Modifier.fillMaxWidth()) { spec = spec.copy(length = it) }

    // what will be written: the piece itself, from this seed
    val piece = remember(spec) { Tradition.piece(spec) }
    SectionTitle(stringResource(R.string.trad_plan))
    Column(Modifier.fillMaxWidth().clip(studio.nigun.ui.theme.Shapes.medium).background(C.surface).padding(10.dp).testTag("trad.plan"), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        planLines(piece, h).forEach { Text(it, color = C.text, style = MaterialTheme.typography.bodySmall) }
    }
    Spacer(Modifier.height(8.dp))
    Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(stringResource(R.string.trad_seed, spec.seed.toString()), Modifier.testTag("trad.seed"), color = C.text, style = MaterialTheme.typography.titleMedium)
        StudioButton(Modifier.testTag("trad.another"), glyph = Glyph.DICE, label = stringResource(R.string.trad_another)) { spec = spec.copy(seed = spec.seed + 1) }
    }
    Spacer(Modifier.height(8.dp))
    StudioButton(Modifier.fillMaxWidth().testTag("trad.build"), glyph = Glyph.SPARK, label = stringResource(R.string.trad_build), active = true) { vm.buildTradition(spec) }
}

/** the panel's choices survive leaving the screen (and rotation) */
@Composable
private fun rememberSaveableSpec(): MutableState<TraditionSpec> = remember { TraditionState.spec }

internal object TraditionState {
    val spec = mutableStateOf(TraditionSpec(ComposerForm.TAQSIM))
    /** the Compose screen shows the tradition panel */
    val mode = mutableStateOf(false)
}

private fun explainRes(f: ComposerForm) = when (f) {
    ComposerForm.TAQSIM -> R.string.trad_explain_taqsim; ComposerForm.SAMAI -> R.string.trad_explain_samai; ComposerForm.LONGA -> R.string.trad_explain_longa
    ComposerForm.BASHRAF -> R.string.trad_explain_bashraf; ComposerForm.MUWASHSHAH -> R.string.trad_explain_muwashshah; ComposerForm.DULAB -> R.string.trad_explain_dulab
    ComposerForm.FREYLEKHS -> R.string.trad_explain_freylekhs; ComposerForm.SLOW_NIGUN -> R.string.trad_explain_slow_nigun
}
private fun certRes(f: ComposerForm) = when (f) {
    ComposerForm.TAQSIM -> R.string.trad_cert_taqsim; ComposerForm.SAMAI -> R.string.trad_cert_samai; ComposerForm.LONGA -> R.string.trad_cert_longa
    ComposerForm.BASHRAF -> R.string.trad_cert_bashraf; ComposerForm.MUWASHSHAH -> R.string.trad_cert_muwashshah; ComposerForm.DULAB -> R.string.trad_cert_dulab
    ComposerForm.FREYLEKHS -> R.string.trad_cert_freylekhs; ComposerForm.SLOW_NIGUN -> R.string.trad_cert_slow_nigun
}

/** The plan in words: one line per section (name, maqam, meter, bars or seconds), then the total. */
internal fun planLines(pc: FormPiece, h: Boolean): List<String> {
    val secPerTick = 60.0 / (pc.tempo * PPQ)
    var khana = 0
    val lines = pc.sections.map { s ->
        if (s.kind == "khana") khana++
        val m = TakhtMaqam.byId(s.maqamId)
        val maqam = m?.let { studio.nigun.ui.theme.Names.maqam(it, h) }
        val name = sectionName(s, khana, h, maqam)
        val len = s.endTick - s.startTick
        val size = if (pc.form == ComposerForm.TAQSIM) "%.0f %s".format(len * secPerTick, if (h) "שנ'" else "s")
            else "${s.num}/${s.den} · ${len / (PPQ * 4L * s.num / s.den)} ${if (h) "תיבות" else "bars"}"
        listOfNotNull(name, maqam?.takeIf { s.maqamId != pc.maqamId || pc.form == ComposerForm.TAQSIM }, size).joinToString(" · ")
    }
    val total = "%d:%02d".format((pc.endTick * secPerTick).toInt() / 60, (pc.endTick * secPerTick).toInt() % 60)
    return lines + ((if (h) "סך הכול " else "Total ") + total + " · " + pc.notes.size + (if (h) " תווים" else " notes"))
}

private fun sectionName(s: FormSection, khana: Int, h: Boolean, maqam: String?): String = when (s.kind) {
    "opening" -> if (h) "פתיחה על הטוניקה" else "Opening on the tonic"
    "ghammaz" -> if (h) "הע'מז" else "The ghammaz"
    "upper" -> if (h) "הג'נס העליון" else "The upper jins"
    "modulation" -> if (h) "מעבר" else "Modulation"
    "return" -> if (h) "חזרה וקפלה" else "Return and qafla"
    "khana" -> (if (h) "ח'אנה " else "Khana ") + khana
    "taslim" -> if (h) "תסלים" else "Taslim"
    "dawr" -> if (h) "דאור" else "Dawr"
    "qafla" -> if (h) "קפלה" else "Qafla"
    "dulab" -> if (h) "דולאב" else "Dulab"
    else -> (if (h) "חלק " else "Part ") + s.name
}
