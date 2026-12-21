package studio.nigun.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import studio.nigun.ui.theme.C
import studio.nigun.ui.theme.Dim
import studio.nigun.ui.theme.Shapes

/**
 * A work-screen panel: a thin header strip (brass tick, small-caps title, optional controls at the
 * end) over a dense body. The one container for mixer channels' FX, recording options, hum results,
 * sampler steps: the "pro" look instead of loose cards. Works in both themes and in RTL.
 */
@Composable
fun WorkPanel(
    title: String?,
    modifier: Modifier = Modifier,
    trailing: @Composable RowScope.() -> Unit = {},
    contentPadding: PaddingValues = PaddingValues(horizontal = Dim.l, vertical = Dim.m),
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(
        modifier.fillMaxWidth().clip(Shapes.medium).background(C.panel)
            .border(1.dp, Brush.verticalGradient(listOf(C.rim, C.rimLow)), Shapes.medium),
    ) {
        if (title != null) {
            Row(
                Modifier.fillMaxWidth().heightIn(min = 40.dp).background(C.surface2.copy(alpha = if (C.isDark) 0.55f else 0.7f))
                    .padding(start = Dim.l, end = Dim.xs),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(Modifier.size(3.dp, 14.dp).clip(Shapes.small).background(C.brass))
                Spacer(Modifier.width(Dim.m))
                Text(title, Modifier.weight(1f).padding(vertical = Dim.xs), color = C.text, style = MaterialTheme.typography.titleSmall.copy(letterSpacing = 0.3.sp), maxLines = 2)
                trailing()
            }
            Box(Modifier.fillMaxWidth().height(1.dp).background(C.outline.copy(alpha = 0.35f)))
        }
        Column(Modifier.fillMaxWidth().padding(contentPadding), content = content)
    }
}

/** A dense work toolbar: one row of 48 dp controls on the surface tier, scrolls sideways when it must. */
@Composable
fun WorkToolbar(modifier: Modifier = Modifier, content: @Composable RowScope.() -> Unit) {
    Column(modifier.fillMaxWidth().background(C.surface)) {
        Row(
            Modifier.fillMaxWidth().heightIn(min = Dim.toolbar).horizontalScroll(rememberScrollState()).padding(horizontal = Dim.m, vertical = Dim.xs),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Dim.s), content = content,
        )
        Box(Modifier.fillMaxWidth().height(1.dp).background(C.outline.copy(alpha = 0.35f)))
    }
}

/** A caption beside a group of toolbar controls (small caps, secondary colour). */
@Composable
fun ToolbarLabel(text: String, modifier: Modifier = Modifier) {
    Text(text, modifier.padding(horizontal = Dim.xs), color = C.text2, style = MaterialTheme.typography.labelMedium, maxLines = 1)
}
