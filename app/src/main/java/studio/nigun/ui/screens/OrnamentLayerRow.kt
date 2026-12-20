package studio.nigun.ui.screens

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import studio.nigun.R
import studio.nigun.rhythm.Rhythm
import studio.nigun.rhythm.RhythmLayers
import studio.nigun.rhythm.RhythmPart
import studio.nigun.ui.components.StudioButton
import studio.nigun.ui.theme.C

/**
 * The rhythm's ornament layers (ka fills, tek-ka 16ths, rolls, riq shakes, sagat, claps), one switch
 * each, lit when the layer plays in [part]. Tags: "layer.<rhythm id>.<layer id>".
 */
@Composable
fun OrnamentLayerRow(r: Rhythm, part: RhythmPart, hebrew: Boolean, onChanged: () -> Unit) {
    if (r.layers.isEmpty()) return
    val state by RhythmLayers.state.collectAsState()
    Row(Modifier.horizontalScroll(rememberScrollState()), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(stringResource(R.string.layers_title), color = C.text2, style = MaterialTheme.typography.labelMedium, modifier = Modifier.padding(end = 6.dp))
        for (ly in r.layers) {
            val on = state[r.id]?.get(ly.id) ?: (ly.id in part.layerIds)
            StudioButton(Modifier.testTag("layer.${r.id}.${ly.id}"), label = if (hebrew) ly.he else ly.en, active = on) {
                RhythmLayers.set(r.id, ly.id, !on)
                onChanged()
            }
        }
    }
}
