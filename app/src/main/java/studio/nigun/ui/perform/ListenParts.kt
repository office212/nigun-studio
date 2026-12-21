package studio.nigun.ui.perform

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import studio.nigun.R
import studio.nigun.StudioViewModel
import studio.nigun.arranger.StyleLibrary
import studio.nigun.model.QuarterTones
import studio.nigun.model.ScaleType
import studio.nigun.ui.components.FitText
import studio.nigun.ui.components.StudioButton
import studio.nigun.ui.components.panel
import studio.nigun.ui.scaleName
import studio.nigun.ui.theme.C

/*
 * Round 6, the accompanist that listens (Accompanist.kt) on the Play screen: a chip in the control
 * strip (on/off, and what it hears now), the card that suggests the band, and its switches in More.
 * Tags: pf.listen, listen.card, listen.accept, listen.dismiss, pf.drawer.listen, pf.drawer.listenAuto,
 * pf.drawer.listenAnswers.
 */

/** the tonic as a player reads it, with its quarter tone (E½♭) */
@Composable
private fun tonicName(scale: ScaleType, root: Int, hebrew: Boolean): String =
    QuarterTones.name(root, studio.nigun.audio.hum.ScaleDetector.tuning(scale, root)[root], hebrew)

/** On/off; when on, what it hears ("Bayati D · 96"). */
@Composable
fun ListenChip(vm: StudioViewModel, modifier: Modifier) {
    val ls = vm.perform.listen
    val on = ls.enabled
    val hebrew = vm.ui.value.hebrew
    val k = ls.heard
    val value = when {
        !on -> stringResource(R.string.ls_off)
        k == null -> stringResource(R.string.ls_waiting)
        else -> scaleName(k.scale) + " " + tonicName(k.scale, k.root, hebrew) + if (ls.heardBpm > 0) " · ${ls.heardBpm}" else ""
    }
    val caption = stringResource(R.string.ls_chip)
    Column(
        modifier.fillMaxHeight().clip(studio.nigun.ui.theme.Shapes.medium).then(if (on) Modifier.background(C.sage.copy(alpha = 0.28f)) else Modifier).panel(studio.nigun.ui.theme.Dim.rMedium)
            .clickable(role = Role.Switch) { ls.enabled = !on }
            .semantics { contentDescription = "$caption: $value"; stateDescription = if (on) "on" else "off" }.testTag("pf.listen")
            .padding(horizontal = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center,
    ) {
        FitText(caption, color = if (on) C.text else C.text2, style = MaterialTheme.typography.labelSmall, minScale = 0.6f)
        FitText(value, color = if (on) C.text else C.text3, style = MaterialTheme.typography.labelMedium, minScale = 0.5f)
    }
}

/** The suggestion: what it heard and one tap to start (or "starting on your next bar line"). */
@Composable
fun ListenCard(vm: StudioViewModel, modifier: Modifier) {
    val ls = vm.perform.listen
    val s = ls.suggestion ?: ls.pending ?: return
    val hebrew = vm.ui.value.hebrew
    val waiting = ls.suggestion == null
    val tonic = tonicName(s.scale, s.root, hebrew)
    val scale = scaleName(s.scale)
    val styleName = s.styleId?.let { StyleLibrary.byId(it) }?.let { if (hebrew) it.nameHe else it.nameEn } ?: ""
    Column(
        modifier.widthIn(max = 460.dp).clip(studio.nigun.ui.theme.Shapes.large).background(C.surface.copy(alpha = 0.96f))
            .padding(horizontal = 12.dp, vertical = 8.dp).testTag("listen.card"),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text(if (s.kind == Accompanist.Kind.BAND) stringResource(R.string.ls_sounds_band, scale, tonic, s.bpm) else stringResource(R.string.ls_sounds_taqsim, scale, tonic),
            color = C.text, style = MaterialTheme.typography.titleSmall, modifier = Modifier.testTag("listen.heard"))
        if (waiting) Text(stringResource(R.string.ls_pending), color = C.text2, style = MaterialTheme.typography.bodySmall)
        else Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            StudioButton(Modifier.weight(1f).heightIn(min = 48.dp).testTag("listen.accept"),
                label = if (s.kind == Accompanist.Kind.BAND) stringResource(R.string.ls_start_band, styleName) else stringResource(R.string.ls_start_taqsim),
                active = true, activeColor = C.sage) { ls.accept() }
            StudioButton(Modifier.heightIn(min = 48.dp).testTag("listen.dismiss"), label = stringResource(R.string.ls_dismiss)) { ls.dismiss() }
        }
    }
}

/** More drawer: listening on/off, start by itself, the qanun's answers. */
@Composable
fun ListenDrawerItem(vm: StudioViewModel) {
    val ls = vm.perform.listen
    DrawerItem(stringResource(R.string.ls_title), stringResource(R.string.ls_hint)) {
        StudioButton(Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("pf.drawer.listen"), label = stringResource(R.string.ls_title),
            active = ls.enabled, activeColor = C.sage) { ls.enabled = !ls.enabled }
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            StudioButton(Modifier.weight(1f).heightIn(min = 48.dp).testTag("pf.drawer.listenAuto"), label = stringResource(R.string.ls_auto),
                active = ls.auto, activeColor = C.sage, enabled = ls.enabled) { ls.auto = !ls.auto }
            StudioButton(Modifier.weight(1f).heightIn(min = 48.dp).testTag("pf.drawer.listenAnswers"), label = stringResource(R.string.ls_answers),
                active = ls.answers, activeColor = C.sage) { ls.answers = !ls.answers }
        }
    }
}

