package studio.nigun.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import studio.nigun.R
import studio.nigun.Screen
import studio.nigun.StudioViewModel
import studio.nigun.ui.components.*
import studio.nigun.ui.theme.C

@Composable
fun MoreScreen(vm: StudioViewModel) {
    val items = listOf(
        Triple(Glyph.FOLDER, R.string.more_projects, Screen.PROJECTS),
        Triple(Glyph.SPARK, R.string.more_compose, Screen.COMPOSE),
        Triple(Glyph.SHARE, R.string.more_export, Screen.EXPORT),
        Triple(Glyph.CAMERA, R.string.more_air, Screen.AIR),
        Triple(Glyph.HEADPHONES, R.string.more_calibration, Screen.CALIBRATION),
        Triple(Glyph.GEAR, R.string.more_settings, Screen.SETTINGS),
        Triple(Glyph.INFO, R.string.more_about, Screen.ABOUT),
    )
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        items.forEach { (g, label, screen) ->
            Row(
                Modifier.fillMaxWidth().heightIn(min = 60.dp).panel().clickable(role = Role.Button) { vm.navigate(screen) }.padding(horizontal = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                GlyphIcon(g, C.brass)
                Spacer(Modifier.width(14.dp))
                Text(stringResource(label), color = C.text, style = MaterialTheme.typography.titleMedium)
            }
        }
    }
}
