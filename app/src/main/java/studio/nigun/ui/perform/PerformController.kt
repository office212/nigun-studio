package studio.nigun.ui.perform

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import studio.nigun.StudioViewModel
import studio.nigun.arranger.StyleLibrary
import studio.nigun.instruments.Presets

object PerformSlots {
    /** engine slot the Play screen's melody instrument plays on (not a project track) */
    const val LIVE_SLOT = studio.nigun.arranger.ArrangerApi.LIVE_SLOT
}

/**
 * Glue between the Play screen and the band: remembers the melody instrument and the style,
 * starts the audio, and turns a take on the Play screen into tracks of the project.
 */
class PerformController(private val vm: StudioViewModel) {
    var melodyPresetId by mutableStateOf(vm.prefs.performPreset ?: "piano.grand")
        private set

    /** where the Play screen's keyboard is on the 88 keys (kept while you visit other screens) */
    val window = KeyWindow(firstNote = 36)
    val windowForTests: KeyWindow? get() = window
    fun revealForTests(note: Int) = window.reveal(note)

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

    private fun applyMelody() { vm.arranger.setMelodyPreset(melodyPresetId) }

    /** Start plays the open song (a demo or your own) instead of a band; the whole keyboard is melody. */
    var songMode by mutableStateOf(false)
        private set
    private var modeBeforeSong: studio.nigun.arranger.ChordMode? = null

    fun useSong() {
        vm.arranger.stop(false)
        songMode = true
        modeBeforeSong = vm.arranger.ui.value.chordMode
        vm.arranger.setChordMode(studio.nigun.arranger.ChordMode.OFF)
    }

    fun selectStyle(id: String) {
        val s = StyleLibrary.byId(id) ?: return
        if (songMode) { if (vm.playing) vm.stop(); songMode = false; modeBeforeSong?.let { vm.arranger.setChordMode(it) } }
        vm.prefs.performStyle = id
        vm.arranger.selectStyle(id)
        setTempo(s.tempo)
    }

    /** right-hand notes played since launch (the first-run guide watches it) */
    var melodyNotes by androidx.compose.runtime.mutableIntStateOf(0)
        private set
    /** takes finished on the Play screen since launch */
    var takesDone by androidx.compose.runtime.mutableIntStateOf(0)
        private set

    fun keyDown(note: Int, velocity: Float) {
        val a = vm.arranger.ui.value
        if (note >= a.split || a.chordMode == studio.nigun.arranger.ChordMode.OFF) melodyNotes++
        vm.arranger.keyDown(note, velocity)
    }
    fun keyUp(note: Int) = vm.arranger.keyUp(note)

    fun setTempo(bpm: Int) {
        val b = bpm.coerceIn(30, 300)
        vm.setTempo(b.toFloat())
        vm.arranger.setTempo(b)
    }

    fun start(intro: Boolean) {
        ensureReady()
        if (songMode) { vm.seek(0); vm.play() } else vm.arranger.start(intro)
    }
    fun stop(ending: Boolean) { if (songMode) vm.stop() else vm.arranger.stop(ending) }

    fun toggleRecord() {
        val wasRecording = vm.ui.value.rec != studio.nigun.RecState.IDLE
        vm.toggleRecord(fromPlayScreen = true)
        if (wasRecording) takesDone++
    }
}

