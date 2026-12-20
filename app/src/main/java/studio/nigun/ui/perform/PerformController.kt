package studio.nigun.ui.perform

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import studio.nigun.StudioViewModel
import studio.nigun.arranger.StyleLibrary
import studio.nigun.instruments.Presets

object PerformSlots {
    /** engine slot the Play screen's melody instrument plays on (not a project track) */
    const val LIVE_SLOT = 55
}

/**
 * Glue between the Play screen and the band: remembers the melody instrument and the style,
 * starts the audio, and turns a take on the Play screen into tracks of the project.
 */
class PerformController(private val vm: StudioViewModel) {
    var melodyPresetId by mutableStateOf(vm.prefs.performPreset ?: "piano.grand")
        private set

    fun ensureReady() {
        if (!vm.audio.isRunning) vm.audio.start()
        val a = vm.arranger
        if (a.ui.value.styleId.isEmpty()) {
            val id = vm.prefs.performStyle ?: StyleLibrary.defaultId
            (StyleLibrary.byId(id) ?: StyleLibrary.all.firstOrNull())?.let { a.selectStyle(it.id) }
        }
        applyMelody()
    }

    fun setMelodyPreset(id: String) {
        if (Presets.byId(id) == null) return
        melodyPresetId = id
        vm.prefs.performPreset = id
        applyMelody()
    }

    private fun applyMelody() { vm.arranger.setMelodyPresetCompat(melodyPresetId) }

    fun selectStyle(id: String) {
        val s = StyleLibrary.byId(id) ?: return
        vm.prefs.performStyle = id
        vm.arranger.selectStyle(id)
        setTempo(s.tempo)
    }

    fun keyDown(note: Int, velocity: Float) = vm.arranger.keyDown(note, velocity)
    fun keyUp(note: Int) = vm.arranger.keyUp(note)

    fun setTempo(bpm: Int) {
        val b = bpm.coerceIn(30, 300)
        vm.setTempo(b.toFloat())
        vm.arranger.setTempo(b)
    }

    fun start(intro: Boolean) { ensureReady(); vm.arranger.start(intro) }
    fun stop(ending: Boolean) = vm.arranger.stop(ending)

    fun toggleRecord() = vm.toggleRecord()
}

/** Until the arranger exposes the melody slot, the melody plays on the selected track. */
internal fun studio.nigun.arranger.Arranger.setMelodyPresetCompat(id: String) {}
