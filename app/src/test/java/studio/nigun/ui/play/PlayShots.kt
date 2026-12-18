package studio.nigun.ui.play

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.junit4.ComposeContentTestRule
import androidx.compose.ui.test.onRoot
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.fillMaxSize
import com.github.takahirom.roborazzi.RoborazziOptions
import com.github.takahirom.roborazzi.RoborazziTaskType
import com.github.takahirom.roborazzi.captureRoboImage
import studio.nigun.model.ScaleType
import studio.nigun.model.TrackType
import studio.nigun.ui.StudioHarness
import studio.nigun.ui.instruments.Stage
import studio.nigun.ui.screens.PlayScreenContent
import studio.nigun.ui.theme.NigunTheme

/** Renders the Play screen for every drawn instrument, in both themes, and saves PNGs. */
object PlayShots {
    val record = RoborazziOptions(taskType = RoborazziTaskType.Record)

    fun shoot(rule: ComposeContentTestRule, tag: String, ids: List<String> = Stage.drawn, themes: List<Boolean> = listOf(true, false), pads: Boolean = false) {
        val h = StudioHarness()
        h.vm.setKey(0, ScaleType.MAQAM_RAST)
        ids.forEach { h.vm.prefs.setInstrumentView(it, if (pads) "pads" else "instrument") }
        var id by mutableStateOf(ids.first())
        var dark by mutableStateOf(true)
        rule.setContent { NigunTheme(dark) { androidx.compose.foundation.layout.Box(androidx.compose.ui.Modifier.fillMaxSizeBg()) { PlayScreenContent(h.vm, id) } } }
        for (d in themes) for (i in ids) {
            val drums = Stage.isPercussion(i)
            val t = h.project.tracks.first { if (drums) it.type == TrackType.DRUMS else it.type == TrackType.INSTRUMENT }
            h.vm.selectTrack(t.id)
            id = i; dark = d
            rule.waitForIdle()
            rule.onRoot().captureRoboImage("build/outputs/roborazzi/play/$tag-${if (d) "dark" else "light"}-${if (pads) "pads-" else ""}$i.png", roborazziOptions = record)
        }
    }
}

fun androidx.compose.ui.Modifier.fillMaxSizeBg() = this.fillMaxSize().background(studio.nigun.ui.theme.C.bg)
