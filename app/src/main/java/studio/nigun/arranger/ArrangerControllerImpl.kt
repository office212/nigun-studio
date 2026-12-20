package studio.nigun.arranger

import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import studio.nigun.StudioViewModel
import studio.nigun.audio.NativeEngine
import studio.nigun.model.scaleMask
import studio.nigun.audio.TrackParam
import studio.nigun.instruments.Family
import studio.nigun.instruments.Preset
import studio.nigun.instruments.Presets

/**
 * The real arranger: sends the style to the native band (engine/Arranger.*), applies the parts'
 * sounds to the band slots 56.., reads the left hand as chords and plays the right hand on the Play
 * screen's own slot 55. Engine state is polled about 30 times a second while the band runs.
 */
class ArrangerControllerImpl(private val vm: StudioViewModel) : Arranger {
    private val s = MutableStateFlow(ArrangerUi(styleId = StyleLibrary.defaultId))
    override val ui: StateFlow<ArrangerUi> = s

    /** The style now in the engine (also set directly by tests via [selectStyle] with a [BandStyle]). */
    var style: BandStyle? = null
        private set

    private val lock = Any()
    private val left = LinkedHashSet<Int>()    // keys held below the split (chord keys)
    private val right = HashSet<Int>()         // keys sounding on the live slot
    private var lastChord = Int.MIN_VALUE
    private var engineReady = false
    private var pollJob: Job? = null
    private var pollUntil = 0L
    private val st = IntArray(16)

    init {
        vm.viewModelScope.launch {
            vm.project.map { p -> p?.let { listOf(it.keyRoot, it.scale, it.tempo, it.descent) } }.distinctUntilChanged().collect { k ->
                if (k == null) return@collect
                s.update { it.copy(tempo = (k[2] as Float).toInt()) }
                if (engineReady) sendScale()
            }
        }
    }

    private fun ensureEngine() {
        if (engineReady) return
        NativeEngine.nativeCreate()
        NativeEngine.nativeEnsureSlot(ArrangerApi.LIVE_SLOT)
        engineReady = true
        if (s.value.melodyPresetId.isEmpty()) setMelodyPreset(Presets.defaultInstrument.id)
        sendScale()
    }

    private fun sendScale() {
        val p = vm.project.value ?: return
        NativeEngine.nativeArrCommand(ArrangerApi.CMD_SCALE, p.keyRoot, p.scaleMask())   // both forms when the maqam descends differently
    }

    private fun cmd(c: Int, a: Int = 0, b: Int = 0) {
        ensureEngine()
        NativeEngine.nativeArrCommand(c, a, b)
        pollUntil = System.currentTimeMillis() + 1000
        startPolling()
    }

    // ------------------------------------------------------------------ style and sounds
    override fun selectStyle(id: String) {
        val st = StyleLibrary.byId(id) ?: return
        selectStyle(st)
    }

    /** Loads a style (from the library or built by the caller) into the band. */
    fun selectStyle(style: BandStyle) {
        ensureEngine()
        val err = NativeEngine.nativeSetStyle(StyleEncoder.encode(style))
        if (err != null) { android.util.Log.e("Nigun", "style rejected: $err"); return }
        this.style = style
        applyPartSounds()
        sendScale()
        // a new style brings its tempo when the band is not playing (as on an arranger keyboard)
        val p = vm.project.value
        if (s.value.running == 0 && p != null && p.tempo.toInt() != style.tempo && style.tempo in 30..300) vm.setTempo(style.tempo.toFloat())
        s.update { it.copy(styleId = style.id) }
    }

    private fun presetFor(part: StylePart): Preset = Presets.byId(part.presetId) ?: when (part.role) {
        PartRole.DRUMS -> Presets.all.firstOrNull { it.family == Family.DRUMS }
        PartRole.BASS -> Presets.all.firstOrNull { it.family == Family.BASS }
        PartRole.PAD -> Presets.all.firstOrNull { it.family == Family.PAD }
        else -> null
    } ?: Presets.defaultInstrument

    private fun partVolume(part: StylePart): Float =
        part.volumeDb + BandMix.styleGainDb(style?.id) + if (part.role == PartRole.DRUMS) s.value.drumsVolumeDb else s.value.bandVolumeDb

    private fun applyPartSounds() {
        val st = style ?: return
        st.parts.take(ArrangerApi.MAX_PARTS).forEachIndexed { i, part ->
            val values = presetFor(part).toParamMap().toMutableMap()
            values[TrackParam.VOLUME_DB.name] = partVolume(part)
            values[TrackParam.PAN.name] = part.pan.coerceIn(-1f, 1f)
            values[TrackParam.SEND_A.name] = BandMix.sendA(part.role)
            values[TrackParam.MUTE.name] = 0f
            values[TrackParam.SOLO.name] = 0f
            values[TrackParam.TUNED.name] = 1f
            NativeEngine.nativeSetTrackParams(ArrangerApi.FIRST_SLOT + i, FloatArray(TrackParam.entries.size) { k ->
                val tp = TrackParam.entries[k]; tp.clamp(values[tp.name] ?: tp.def)
            })
        }
    }

    override fun setMelodyPreset(presetId: String) {
        val preset = Presets.byId(presetId) ?: return
        s.update { it.copy(melodyPresetId = preset.id) }
        ensureEngine()
        val values = preset.toParamMap().toMutableMap()
        values[TrackParam.VOLUME_DB.name] = s.value.melodyVolumeDb
        values[TrackParam.SEND_A.name] = BandMix.MELODY_SEND_A
        values[TrackParam.TUNED.name] = 1f
        NativeEngine.nativeSetTrackParams(ArrangerApi.LIVE_SLOT, FloatArray(TrackParam.entries.size) { k ->
            val tp = TrackParam.entries[k]; tp.clamp(values[tp.name] ?: tp.def)
        })
    }

    override fun setVolumes(bandDb: Float?, drumsDb: Float?, melodyDb: Float?) {
        s.update { it.copy(bandVolumeDb = bandDb ?: it.bandVolumeDb, drumsVolumeDb = drumsDb ?: it.drumsVolumeDb, melodyVolumeDb = melodyDb ?: it.melodyVolumeDb) }
        ensureEngine()
        style?.parts?.take(ArrangerApi.MAX_PARTS)?.forEachIndexed { i, part ->
            NativeEngine.nativeSetTrackParam(ArrangerApi.FIRST_SLOT + i, TrackParam.VOLUME_DB.id, TrackParam.VOLUME_DB.clamp(partVolume(part)))
        }
        NativeEngine.nativeSetTrackParam(ArrangerApi.LIVE_SLOT, TrackParam.VOLUME_DB.id, TrackParam.VOLUME_DB.clamp(s.value.melodyVolumeDb))
    }

    // ------------------------------------------------------------------ band control
    override fun start(intro: Boolean) {
        if (style == null) selectStyle(s.value.styleId.ifEmpty { StyleLibrary.defaultId })
        if (style == null) return
        if (!vm.audio.isRunning) vm.audio.start()
        vm.audio.requestFocus()
        cmd(ArrangerApi.CMD_START, if (intro) 1 else 0, 1)
    }

    override fun stop(ending: Boolean) = cmd(ArrangerApi.CMD_STOP, if (ending) 1 else 0, 1)

    override fun variation(v: Int) {
        val nv = v.coerceIn(0, 3)
        if (s.value.running != 1) s.update { it.copy(variation = nv) }
        cmd(ArrangerApi.CMD_VARIATION, nv, if (s.value.autoFill) 1 else 0)
    }
    override fun fill() = cmd(ArrangerApi.CMD_FILL, -1)
    override fun breakBar() = cmd(ArrangerApi.CMD_BREAK)

    override fun setSyncStart(on: Boolean) {
        s.update { it.copy(syncStart = on) }
        if (on && style == null) selectStyle(s.value.styleId.ifEmpty { StyleLibrary.defaultId })
        if (on && !vm.audio.isRunning) vm.audio.start()
        cmd(ArrangerApi.CMD_SYNC_START, if (on) 1 else 0, 2)   // intro 1 (normal) when it starts
    }
    override fun setAutoFill(on: Boolean) = s.update { it.copy(autoFill = on) }
    override fun setChordMode(m: ChordMode) {
        s.update { it.copy(chordMode = m) }
        if (m == ChordMode.OFF) synchronized(lock) { left.clear() }
    }
    override fun setSplit(note: Int) = s.update { it.copy(split = note.coerceIn(24, 96)) }
    override fun setMemory(on: Boolean) {
        s.update { it.copy(memory = on) }
        if (!on && synchronized(lock) { left.isEmpty() }) sendChord(null)
    }
    override fun setLeftVoice(on: Boolean) = s.update { it.copy(leftVoice = on) }
    override fun setTempo(bpm: Int) {
        val b = bpm.coerceIn(30, 300)
        vm.setTempo(b.toFloat())
        s.update { it.copy(tempo = b) }
    }

    override fun linkTransport(tick: Long) {
        if (tick < 0) { cmd(ArrangerApi.CMD_LINK_TRANSPORT, -1); s.update { it.copy(transportLinked = false) }; return }
        cmd(ArrangerApi.CMD_LINK_TRANSPORT, (tick and 0x7FFFFFFF).toInt(), (tick shr 31).toInt())
        s.update { it.copy(transportLinked = true) }
    }

    private fun sendChord(c: Chord?) {
        val packed = c?.let { ChordDetector.pack(it) } ?: ArrangerApi.CHORD_RELEASED
        if (packed == lastChord) return
        lastChord = packed
        s.update { it.copy(chord = c) }
        cmd(ArrangerApi.CMD_CHORD, packed)
    }

    // ------------------------------------------------------------------ keys
    override fun keyDown(note: Int, velocity: Float) {
        ensureEngine()
        val u = s.value
        val chordKey = u.chordMode != ChordMode.OFF && note < u.split
        if (chordKey) {
            val chord = synchronized(lock) { left.add(note); ChordDetector.detect(u.chordMode, left.toList()) }
            if (chord != null) sendChord(chord)
            if (u.leftVoice) synchronized(lock) { right.add(note) }.also { vm.noteOnSlot(ArrangerApi.LIVE_SLOT, note, velocity) }
        } else {
            synchronized(lock) { right.add(note) }
            vm.noteOnSlot(ArrangerApi.LIVE_SLOT, note, velocity)
        }
    }

    override fun keyUp(note: Int) {
        val (wasLeft, wasSounding, empty) = synchronized(lock) { Triple(left.remove(note), right.remove(note), left.isEmpty()) }
        if (wasSounding) vm.noteOffSlot(ArrangerApi.LIVE_SLOT, note)
        // fingers lifting one by one keep the chord; with memory off, letting go of all of them silences the band's chords
        if (wasLeft && empty && !s.value.memory) sendChord(null)
    }

    override fun panic() {
        val held = synchronized(lock) { val r = right.toList(); right.clear(); left.clear(); r }
        held.forEach { vm.noteOffSlot(ArrangerApi.LIVE_SLOT, it) }
        if (engineReady) {
            NativeEngine.nativeLive(NativeEngine.LIVE_SUSTAIN, ArrangerApi.LIVE_SLOT, 0, 0f)
            if (s.value.running != 0) stop(false)
        }
    }

    // ------------------------------------------------------------------ engine state
    /** Reads the band's state from the engine into [ui] (the poll loop calls this; tests call it directly). */
    fun refreshState() {
        if (!engineReady) return
        NativeEngine.nativeArrState(st)
        val kinds = SectionKind.entries
        s.update {
            it.copy(
                running = st[ArrangerApi.ST_RUNNING],
                section = kinds.getOrElse(st[ArrangerApi.ST_SECTION_KIND]) { SectionKind.MAIN },
                sectionIndex = st[ArrangerApi.ST_SECTION_INDEX],
                queuedKind = st[ArrangerApi.ST_NEXT_KIND].takeIf { k -> k >= 0 }?.let { k -> kinds.getOrNull(k) },
                queuedIndex = st[ArrangerApi.ST_NEXT_INDEX],
                bar = st[ArrangerApi.ST_BAR],
                beat = st[ArrangerApi.ST_BEAT],
                variation = st[ArrangerApi.ST_VARIATION],
                transportLinked = st[ArrangerApi.ST_TRANSPORT_LINKED] == 1,
                syncStart = if (st[ArrangerApi.ST_RUNNING] == 1 || st[ArrangerApi.ST_RUNNING] == 3) false else it.syncStart,
            )
        }
    }

    private fun startPolling() {
        if (!studio.nigun.ui.theme.LiveUi.enabled) return
        if (pollJob?.isActive == true) return
        pollJob = vm.viewModelScope.launch {
            while (isActive) {
                refreshState()
                val u = s.value
                if (u.running == 0 && !u.transportLinked && System.currentTimeMillis() > pollUntil) break
                delay(33)
            }
        }
    }
}
