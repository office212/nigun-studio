package studio.nigun.rhythm

import java.util.WeakHashMap
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import studio.nigun.StudioViewModel

/**
 * One-tap audition over the running song. The preview never touches the saved project: it sets
 * the audio controller's overlay (what the engine plays) and resyncs, so the engine swaps songs on
 * the fly and the transport keeps going. When nothing was playing, the preview starts the
 * transport at the current bar and stops it again when the preview ends.
 */
class RhythmPreview private constructor(private val vm: StudioViewModel) {
    data class State(val rhythmId: String, val mainLabel: String, val extra: PartKind?, val startedTransport: Boolean, val anchor: Long = 0, val cycle: Long = 1)

    private val _state = MutableStateFlow<State?>(null)
    val state: StateFlow<State?> = _state

    /** Browser filters live here so they survive leaving and re-entering the screen. */
    val filter = MutableStateFlow(RhythmLibrary.Filter())
    val options = MutableStateFlow(RhythmOps.Options())
    val expandedId = MutableStateFlow<String?>(null)
    val variation = MutableStateFlow<Map<String, String>>(emptyMap())

    /** The chosen variation as it plays with the player's ornament-layer switches (RhythmLayers). */
    fun mainOf(r: Rhythm): RhythmPart = RhythmLayers.resolve(r, r.mains.firstOrNull { it.label == variation.value[r.id] } ?: r.main)

    fun isPreviewing(id: String) = _state.value?.rhythmId == id

    fun start(r: Rhythm, main: RhythmPart = mainOf(r), extra: PartKind? = null) {
        val p = vm.project.value ?: return
        val playing = vm.audio.playing
        val pos = if (playing) vm.audio.position.toLong().coerceAtLeast(0) else p.playhead
        val anchor = pos / p.barTicks * p.barTicks
        val target = RhythmOps.targetTrack(p, vm.ui.value.selectedTrackId)
        val (notes, cycle) = RhythmOps.previewSequence(r, main, extra)
        vm.audio.overlay = RhythmOps.previewOverlay(p, target?.id, r, notes, cycle, anchor, vm.ui.value.hebrew)
        vm.audio.resync()
        val started = (_state.value?.startedTransport == true) || !playing
        if (!playing) {
            if (!vm.audio.isRunning) vm.audio.start()
            vm.audio.flush()
            vm.audio.play(anchor, 0)
        }
        _state.value = State(r.id, main.label, extra, started, anchor, cycle)
    }

    fun toggle(r: Rhythm, main: RhythmPart = mainOf(r), extra: PartKind? = null) {
        val s = _state.value
        if (s != null && s.rhythmId == r.id && s.mainLabel == main.label && s.extra == extra) stop() else start(r, main, extra)
    }

    /** Ends the preview. Restores what the engine plays; stops the transport only if the preview started it. */
    fun stop(keepPlaying: Boolean = false) {
        val s = _state.value ?: return
        vm.audio.overlay = null
        vm.audio.resync()
        if (s.startedTransport && !keepPlaying && vm.audio.playing) vm.audio.stopTransport()
        _state.value = null
    }

    /** Writes the rhythm into the project (one undo step) without stopping playback. */
    fun apply(r: Rhythm, main: RhythmPart = mainOf(r), opts: RhythmOps.Options = options.value): RhythmOps.Result? {
        val p = vm.project.value ?: return null
        val playhead = if (vm.audio.playing) vm.audio.position.toLong().coerceAtLeast(0) else p.playhead
        val res = RhythmOps.apply(p, r, main, opts, vm.ui.value.selectedTrackId, vm.ui.value.selectedClipId, playhead, vm.ui.value.hebrew)
            ?: return null
        // the preview ends but the music goes on: the applied clip takes over seamlessly
        stop(keepPlaying = true)
        vm.edit { res.project }
        vm.selectClip(res.trackId, res.clipId)
        return res
    }

    companion object {
        /**
         * The moving step marker on the previewed rhythm redraws every display frame. UI tests switch
         * it off, because a never-ending frame loop keeps Compose from ever being idle.
         */
        @Volatile var livePlayhead = true
        private val map = WeakHashMap<StudioViewModel, RhythmPreview>()
        fun of(vm: StudioViewModel): RhythmPreview = synchronized(map) { map.getOrPut(vm) { RhythmPreview(vm) } }
    }
}
