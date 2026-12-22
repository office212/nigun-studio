package studio.nigun.ui.perform

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import studio.nigun.R
import studio.nigun.StudioViewModel
import studio.nigun.arranger.TakhtMaqam
import studio.nigun.model.MaqamInfo
import studio.nigun.model.QuarterTones
import studio.nigun.model.ScaleType
import studio.nigun.model.TuningSchool
import studio.nigun.setSchool
import studio.nigun.ui.components.Glyph
import studio.nigun.ui.components.StudioButton
import studio.nigun.ui.theme.C

/** Name of a maqam as the sheet shows it: the app language first, the Arabic name after. */
fun maqamLabel(m: MaqamInfo, hebrew: Boolean): String = studio.nigun.ui.theme.Names.maqam(m, hebrew)

/**
 * The maqam sheet, opened by the maqam button of the Play screen (in every style): one tap on a maqam
 * plays in it with your instrument. With the band stopped the keys are retuned and marked at once; with
 * the band playing it moves on its next bar line through the usual modulation (no silence; at once in a
 * free taqsim). In it, from the top: the usual moves from the current maqam (and the way back home), the
 * common maqamat, all the others, the plain scales (leaving the maqam), the tonic and the tuning school.
 * Tags: "mod.sheet", "mod.to.<maqam id>", "mod.scale.<SCALE>", "mod.tonic.<0-11>", "mod.school.<SCHOOL>".
 */
@Composable
fun ModulationSheet(vm: StudioViewModel, hebrew: Boolean, onDismiss: () -> Unit) {
    val perform = vm.perform
    val p = vm.project.collectAsState().value ?: return
    val running = vm.arranger.ui.collectAsState().value.running != 0
    val cur = perform.currentMaqam()
    val home = perform.homeMaqamId()
    var showAll by remember { mutableStateOf(false) }
    var query by remember { mutableStateOf("") }
    // five maqamat a row on a wide screen (landscape: the common ones and the moves fit above the fold), three in portrait
    val cols = if (androidx.compose.ui.platform.LocalConfiguration.current.screenWidthDp > 600) 5 else 3
    // each maqam once: the usual moves first (in a maqam), then the common ones, then (on request) the rest
    val moves = if (cur != null) perform.modulationSuggestions() else emptyList()
    val common = perform.commonMaqamIds.mapNotNull { TakhtMaqam.byId(it) }.filter { m -> moves.none { it.id == m.id } }
    val rest = TakhtMaqam.all.filter { m -> moves.none { it.id == m.id } && common.none { it.id == m.id } }.distinctBy { it.scale }
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Column(
            Modifier.fillMaxWidth(0.94f).heightIn(max = 640.dp).clip(studio.nigun.ui.theme.Shapes.large).background(C.surface).padding(12.dp).testTag("mod.sheet"),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.mod_title), Modifier.weight(1f), color = C.text, style = MaterialTheme.typography.titleLarge)
                StudioButton(glyph = Glyph.CLOSE, description = stringResource(R.string.close)) { onDismiss() }
            }
            Text(stringResource(R.string.mod_now, cur?.let { maqamLabel(it, hebrew) } ?: plainScaleName(vm, p.scale)) + " · " + noteLabel(p.keyRoot, hebrew),
                color = C.text, style = MaterialTheme.typography.bodyLarge)
            Text(stringResource(when { perform.taqsim != null -> R.string.mod_taqsim_hint; running -> R.string.mod_hint; else -> R.string.mod_pick_hint }),
                color = C.text2, style = MaterialTheme.typography.bodySmall)
            // a maqam without neutral notes (Nahawand, Kurd, Farahfaza...): say so, so nothing seems broken
            if (cur != null && p.tuning().none { QuarterTones.isQuarter(it) })
                Text(stringResource(R.string.mod_no_quarters), color = C.text2, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.testTag("mod.noQuarters"))
            perform.modulatingTo?.let { id ->
                val name = TakhtMaqam.byId(id)?.let { maqamLabel(it, hebrew) } ?: runCatching { plainScaleName(vm, ScaleType.valueOf(id)) }.getOrNull()
                if (name != null) Text(stringResource(R.string.mod_waiting, name), color = C.brass, style = MaterialTheme.typography.bodyMedium)
            }
            Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                @Composable
                fun grid(list: List<MaqamInfo>) {
                    for (row in list.chunked(cols)) Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        for (m in row) {
                            val label = if (m.id == home) stringResource(R.string.mod_return, maqamLabel(m, hebrew)) else maqamLabel(m, hebrew)
                            StudioButton(Modifier.weight(1f).heightIn(min = 48.dp).testTag("mod.to." + m.id), label = label,
                                active = m.id == perform.modulatingTo || (m.id == cur?.id && perform.modulatingTo == null)) {
                                perform.chooseMaqam(m.id)
                                onDismiss()
                            }
                        }
                        repeat(cols - row.size) { Box(Modifier.weight(1f)) }
                    }
                }
                // search in Hebrew, English or Arabic (and the other names a maqam goes by)
                Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).clip(studio.nigun.ui.theme.Shapes.medium).background(C.surface2).padding(horizontal = 12.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    androidx.compose.foundation.text.BasicTextField(query, { query = it }, Modifier.weight(1f).testTag("mod.search"), singleLine = true,
                        textStyle = MaterialTheme.typography.bodyLarge.copy(color = C.text), cursorBrush = androidx.compose.ui.graphics.SolidColor(C.brass),
                        decorationBox = { inner -> if (query.isEmpty()) Text(stringResource(R.string.mq_search_hint), color = C.text2); inner() })
                }
                if (query.isNotBlank()) grid(studio.nigun.model.MaqamSearch.search(query).take(9).mapNotNull { TakhtMaqam.byId(it.id) })
                else {
                if (moves.isNotEmpty()) { Caption(stringResource(R.string.mod_moves)); grid(moves) }
                Caption(stringResource(R.string.mod_common)); grid(common)
                if (showAll) { Caption(stringResource(R.string.mod_all)); grid(rest) }
                else StudioButton(Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("mod.all"), label = stringResource(R.string.mod_all)) { showAll = true }
                }
                // leaving the maqam
                Caption(stringResource(R.string.mod_plain))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    for (sc in listOf(ScaleType.MAJOR, ScaleType.MINOR)) StudioButton(Modifier.weight(1f).heightIn(min = 48.dp).testTag("mod.scale." + sc.name),
                        label = plainScaleName(vm, sc), active = cur == null && p.scale == sc) { perform.chooseScale(sc); onDismiss() }
                }
                // the tonic of what is chosen now
                Caption(stringResource(R.string.mod_tonic))
                Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    for (pc in 0 until 12) StudioButton(Modifier.widthIn(min = 52.dp).heightIn(min = 48.dp).testTag("mod.tonic.$pc"), label = noteLabel(pc, hebrew),
                        active = p.keyRoot == pc) { perform.chooseTonic(pc) }
                }
                // where the quarter tones sit (kept with the song; the Maqam screen has the same choice)
                if (cur != null) {
                    Caption(stringResource(R.string.mq_school))
                    Text(stringResource(R.string.mod_school_hint), color = C.text2, style = MaterialTheme.typography.bodySmall)
                    for (row in TuningSchool.entries.chunked(2)) Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        for (s in row) StudioButton(Modifier.weight(1f).heightIn(min = 48.dp).testTag("mod.school." + s.name), label = if (hebrew) s.he else s.en,
                            active = p.school == s, activeColor = C.sage) { vm.setSchool(s) }
                    }
                }
            }
        }
    }
}

@Composable
private fun Caption(text: String) = Text(text, Modifier.padding(top = 4.dp), color = C.text2, style = MaterialTheme.typography.labelLarge)

private fun noteLabel(pc: Int, hebrew: Boolean) = (if (hebrew) QuarterTones.NAMES_HE else QuarterTones.NAMES_EN)[Math.floorMod(pc, 12)]

/** "Major", "Minor"... as the app names scales. */
fun plainScaleName(vm: StudioViewModel, s: ScaleType): String {
    val ctx = vm.getApplication<android.app.Application>()
    val res = ctx.resources.getIdentifier("scale_${s.name}", "string", ctx.packageName)
    return if (res != 0) ctx.getString(res) else s.name.lowercase().replaceFirstChar(Char::uppercase)
}
