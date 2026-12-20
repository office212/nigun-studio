package studio.nigun.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import studio.nigun.R
import studio.nigun.StudioViewModel
import studio.nigun.ui.components.Glyph
import studio.nigun.ui.components.StudioButton
import studio.nigun.ui.theme.C

/** Title row for sub-screens with a back button. */
@Composable
fun ScreenHeader(vm: StudioViewModel, title: String, showBack: Boolean = true, actions: @Composable RowScope.() -> Unit = {}) {
    Row(Modifier.fillMaxWidth().background(C.bg).padding(horizontal = 8.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        if (showBack) StudioButton(glyph = Glyph.BACK, description = stringResource(R.string.back), mirrorInRtl = true) { if (!vm.back()) vm.tab(studio.nigun.ui.tabOf(vm.ui.value.screen).let { if (it == vm.ui.value.screen) studio.nigun.Screen.PERFORM else it }) }
        Text(title, Modifier.weight(1f).padding(horizontal = 10.dp), style = MaterialTheme.typography.titleLarge, color = C.text, maxLines = 1)
        actions()
    }
}
