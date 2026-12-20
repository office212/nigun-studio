package studio.nigun.ui.perform

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import studio.nigun.R
import studio.nigun.model.MaqamInfo
import studio.nigun.ui.components.Glyph
import studio.nigun.ui.components.StudioButton
import studio.nigun.ui.theme.C

/** Name of a maqam as the sheet shows it: the app language first, the Arabic name after. */
fun maqamLabel(m: MaqamInfo, hebrew: Boolean): String = (if (hebrew) m.nameHe else m.nameEn) + "  " + m.nameAr

/**
 * Modulation while playing: the usual modulations from the current maqam (and the return home once
 * you have moved), one tap each. The band does not stop; it moves on its next bar line (at once in
 * a free taqsim). Opened by a button on the Play screen; tags: "mod.sheet", "mod.to.<maqam id>".
 */
@Composable
fun ModulationSheet(perform: PerformController, hebrew: Boolean, onDismiss: () -> Unit) {
    val cur = perform.currentMaqam()
    val home = perform.homeMaqamId()
    val list = perform.modulationSuggestions()
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Column(
            Modifier.fillMaxWidth(0.94f).heightIn(max = 560.dp).clip(RoundedCornerShape(18.dp)).background(C.surface).padding(12.dp).testTag("mod.sheet"),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.mod_title), Modifier.weight(1f), color = C.text, style = MaterialTheme.typography.titleLarge)
                StudioButton(glyph = Glyph.CLOSE, description = stringResource(R.string.close)) { onDismiss() }
            }
            cur?.let { Text(stringResource(R.string.mod_now, maqamLabel(it, hebrew)), color = C.text, style = MaterialTheme.typography.bodyLarge) }
            Text(stringResource(if (perform.taqsim != null) R.string.mod_taqsim_hint else R.string.mod_hint), color = C.text2, style = MaterialTheme.typography.bodySmall)
            perform.modulatingTo?.let { id ->
                studio.nigun.arranger.TakhtMaqam.byId(id)?.let { Text(stringResource(R.string.mod_waiting, maqamLabel(it, hebrew)), color = C.brass, style = MaterialTheme.typography.bodyMedium) }
            }
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                for (m in list) {
                    val label = if (m.id == home) stringResource(R.string.mod_return, maqamLabel(m, hebrew)) else maqamLabel(m, hebrew)
                    StudioButton(Modifier.fillMaxWidth().testTag("mod.to." + m.id), label = label, active = m.id == perform.modulatingTo) {
                        perform.modulate(m.id)
                        onDismiss()
                    }
                }
            }
        }
    }
}
