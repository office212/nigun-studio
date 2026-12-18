package studio.nigun.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import studio.nigun.BuildConfig
import studio.nigun.R
import studio.nigun.StudioViewModel
import studio.nigun.ui.theme.C
import studio.nigun.ui.theme.NumberStyle

private data class Component(val name: String, val use: Int, val license: String)

private val components = listOf(
    Component("Oboe", R.string.ab_use_oboe, "Apache-2.0"),
    Component("Kotlin", R.string.ab_use_kotlin, "Apache-2.0"),
    Component("kotlinx.coroutines", R.string.ab_use_coroutines, "Apache-2.0"),
    Component("kotlinx.serialization", R.string.ab_use_serialization, "Apache-2.0"),
    Component("Jetpack Compose / AndroidX", R.string.ab_use_compose, "Apache-2.0"),
    Component("CameraX", R.string.ab_use_camerax, "Apache-2.0"),
    Component("MediaPipe Tasks Vision", R.string.ab_use_mediapipe, "Apache-2.0"),
    Component("MediaPipe Hand Landmarker model", R.string.ab_use_handmodel, "Apache-2.0"),
)

@Composable
fun AboutScreen(vm: StudioViewModel) {
    Column(Modifier.fillMaxSize()) {
        MxHeader(vm, stringResource(R.string.more_about))
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            MxCard(stringResource(R.string.app_name)) {
                MxReadout(stringResource(R.string.ab_version), BuildConfig.VERSION_NAME + " (" + BuildConfig.VERSION_CODE + ")")
                Text(stringResource(R.string.ab_tagline), color = C.text2, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(top = 4.dp))
            }
            MxCard(stringResource(R.string.ab_privacy)) {
                listOf(R.string.ab_priv_account, R.string.ab_priv_internet, R.string.ab_priv_ads, R.string.ab_priv_camera, R.string.ab_priv_mic, R.string.ab_priv_files)
                    .forEach { Text("•  " + stringResource(it), color = C.text, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(vertical = 3.dp)) }
            }
            MxCard(stringResource(R.string.ab_license)) {
                Text(stringResource(R.string.ab_mit_summary), color = C.text, style = MaterialTheme.typography.bodyMedium)
                Text("MIT License · Copyright (c) 2026 NOETUC", color = C.text2, style = NumberStyle, modifier = Modifier.padding(top = 6.dp))
            }
            MxCard(stringResource(R.string.ab_sounds)) {
                Text(stringResource(R.string.ab_sounds_desc), color = C.text, style = MaterialTheme.typography.bodyMedium)
            }
            MxCard(stringResource(R.string.ab_third_party)) {
                components.forEach { c ->
                    Row(Modifier.fillMaxWidth().padding(vertical = 5.dp)) {
                        Column(Modifier.weight(1f)) {
                            Text(c.name, color = C.text, style = MaterialTheme.typography.bodyLarge)
                            Text(stringResource(c.use), color = C.text2, style = MaterialTheme.typography.bodySmall)
                        }
                        Text(c.license, color = C.brass, style = NumberStyle, modifier = Modifier.padding(start = 8.dp))
                    }
                }
                Text(stringResource(R.string.ab_apache_note), color = C.text2, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 6.dp))
            }
        }
    }
}
