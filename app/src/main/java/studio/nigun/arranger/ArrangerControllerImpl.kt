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
    private val s = MutableStateFlow(ArrangerUi(styleId = StyleLibrary.defaultId, chordMode = initialChordMode(vm.prefs), followEnergy = vm.prefs.bandFollows))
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
            vm.project.map { p -> p?.let { listOf(it.keyRoot, it.scale, it.tempo, it.descent, it.tuning().toList()) } }.distinctUntilChanged().collect { k ->
                if (k == null) return@collect
                s.update { it.copy(tempo = (k[2] as Float).toInt()) }
                if (engineReady) {
                    sendScale()
                    // the tuning changed: the project catching up with a modulation keeps the band's tuning;
                    // anything else (a tuning chosen by hand) ends a modulation's tuning
                    @Suppress("UNCHECKED_CAST") val t = (k[4] as List<Float>).toFloatArray()
                    val exp = expectTuning
                    if (exp != null && exp.indices.all { kotlin.math.abs(exp[it] - t[it]) < 0.01f }) expectTuning = null
                    else if (lastTuning != null && !lastTuning!!.contentEquals(t)) NativeEngine.nativeArrCommand(ArrangerApi.CMD_TUNE_CLEAR, 0, 0)
                    lastTuning = t
                }
            }
        }
    }

    private fun ensureEngine() {
        if (engineReady) return
        NativeEngine.nativeCreate()
        NativeEngine.nativeEnsureSlot(ArrangerApi.LIVE_SLOT)
        engineReady = true
        // a new controller never inherits the tuning of a modulation it did not ask for
        NativeEngine.nativeArrCommand(ArrangerApi.CMD_TUNE_CLEAR, 0, 0)
        // nor the main variation the band was left in (the engine keeps it between starts, and outlives a
        // controller): a stopped band starts in the variation this controller shows (round 6: a new
        // controller showed Main A while the engine still played Main D, whose bass walks)
        val now = IntArray(16).also { NativeEngine.nativeArrState(it) }
        if (now[ArrangerApi.ST_RUNNING] == 0 && now[ArrangerApi.ST_VARIATION] != s.value.variation)
            NativeEngine.nativeArrCommand(ArrangerApi.CMD_VARIATION, s.value.variation, 0)
        if (s.value.melodyPresetId.isEmpty()) setMelodyPreset(Presets.defaultInstrument.id)
        sendScale()
        NativeEngine.nativeArrCommand(ArrangerApi.CMD_FOLLOW, if (s.value.followEnergy) 3 else 0, 0)
    }

    private var expectTuning: FloatArray? = null
    /** the bridge the last modulation staged (for the tests and the screen) */
    var lastBridge: ModulationBridge.Plan? = null
        private set
    private var lastTuning: FloatArray? = null
    /** called (on the polling thread) when the band has landed a modulation: the new counter */
    var onModulated: ((Int) -> Unit)? = null
    private var seenModulations = -1

    /**
     * Modulates the band to [root] / [mask] at its next bar line (at once when it is not running, or
     * in free time), with the maqam's tuning [cents] (12 pitch classes) and, for maqam bands, the
     * chord the band takes with it ([chord], e.g. the new tonic). The band does not stop. The caller
     * updates the project when [onModulated] reports that it landed.
     */
    fun modulate(root: Int, mask: Int, cents: FloatArray, chord: Chord?, to: studio.nigun.model.MaqamInfo? = null) {
        ensureEngine()
        NativeEngine.nativeArrState(st)
        seenModulations = st[ArrangerApi.ST_MODULATIONS]
        // the transition (round 6): pivot notes shared by both maqamat before the bar line, the new jins after it
        val p = vm.project.value
        lastBridge = if (p != null) ModulationBridge.plan(p.keyRoot, p.scaleMask(), p.tuning(), root, mask, cents, to) else null
        lastBridge?.notes?.forEach { NativeEngine.nativeArrCommand(ArrangerApi.CMD_STAGE, ArrangerApi.STAGE_BRIDGE, it.pack()) }
        expectTuning = cents.copyOf()
        for (pc in 0 until 12) NativeEngine.nativeArrCommand(ArrangerApi.CMD_STAGE, pc, Math.round(cents[pc] * 100f))
        if (chord != null) { NativeEngine.nativeArrCommand(ArrangerApi.CMD_STAGE, 12, ChordDetector.pack(chord)); lastChord = ChordDetector.pack(chord); s.update { it.copy(chord = chord) } }
        cmd(ArrangerApi.CMD_MODULATE, root, mask)
        pollUntil = System.currentTimeMillis() + 15000
    }

    /** The band's chord set by the app itself (the taqsim follower's drone root), as if the left hand played it. */
    fun setBandChord(c: Chord) = sendChord(c)

    /**
     * A chord button: the band takes [c] at once, by the same path as the left hand (CMD_CHORD; the engine
     * re-strikes the sounding notes mapped to the new chord, so there is no gap). null lets the chord go
     * (as lifting the left hand with memory off: the pitched parts rest until the next chord).
     */
    override fun padChord(c: Chord?) = sendChord(c)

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
        val st = StyleLibrary.current(id) ?: return
        selectStyle(st)
    }

    /**
     * Switches an ornament layer of the style's rhythm on or off (null = its default per variation);
     * the band takes it at once without stopping (rhythm/RhythmLayers, the step sequencer shares it).
     */
    fun setLayer(layerId: String, on: Boolean?) {
        val rid = style?.rhythmId ?: return
        studio.nigun.rhythm.RhythmLayers.set(rid, layerId, on)
        StyleLibrary.current(style!!.id)?.let { selectStyle(it) }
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
        part.volumeDb + BandMix.styleGainDb(style?.id) + BandMix.roleOffsetDb(part.role) +
            if (part.role == PartRole.DRUMS) s.value.drumsVolumeDb else s.value.bandVolumeDb

    private fun applyPartSounds() {
        val st = style ?: return
        st.parts.take(ArrangerApi.MAX_PARTS).forEachIndexed { i, part ->
            val preset = presetFor(part)
            val values = preset.toParamMap().toMutableMap()
            BandMix.partEq(part.role, preset.params, st.parts.any { it.role == PartRole.BASS }).forEach { (k, v) -> values[k.name] = v }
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
        val g = preset.params[TrackParam.GAIN] ?: TrackParam.GAIN.def
        values[TrackParam.GAIN.name] = BandMix.melodyGainDb(g)
        values[TrackParam.VOLUME_DB.name] = BandMix.melodyVolumeDb(s.value.melodyVolumeDb, g)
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
        val g = Presets.byId(s.value.melodyPresetId)?.params?.get(TrackParam.GAIN) ?: TrackParam.GAIN.def
        NativeEngine.nativeSetTrackParam(ArrangerApi.LIVE_SLOT, TrackParam.VOLUME_DB.id, BandMix.melodyVolumeDb(s.value.melodyVolumeDb, g))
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

    /** "The band follows me" (saved): the engine's energy following and answers (engine/Arranger.h) */
    override fun setFollowEnergy(on: Boolean) {
        vm.prefs.bandFollows = on
        s.update { it.copy(followEnergy = on) }
        cmd(ArrangerApi.CMD_FOLLOW, if (on) 3 else 0)
    }
    override fun setChordMode(m: ChordMode) = setChordMode(m, remember = true)

    /** [remember]: the player chose it (kept for the next launch); scenes and the taqsim set it for the moment only. */
    override fun setChordMode(m: ChordMode, remember: Boolean) {
        if (remember) { vm.prefs.chordMode = m.name; vm.prefs.chordModeAuto = false }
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
        vm.recordBandChord(c)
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
                modulations = st[ArrangerApi.ST_MODULATIONS],
                energy = st[ArrangerApi.ST_ENERGY] / 1000f,
                lift = st[ArrangerApi.ST_LIFT] - 4,
                answers = st[ArrangerApi.ST_ANSWERS],
                transition = st[ArrangerApi.ST_TRANSITION] == 1,
                syncStart = if (st[ArrangerApi.ST_RUNNING] == 1 || st[ArrangerApi.ST_RUNNING] == 3) false else it.syncStart,
            )
        }
        val mods = st[ArrangerApi.ST_MODULATIONS]
        if (seenModulations >= 0 && mods > seenModulations) onModulated?.invoke(mods)
        seenModulations = mods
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

    companion object {
        /**
         * The chord mode at launch: the player's own choice if they made one; else an install that has been
         * used before (a style, a scene or the first-run guide done) keeps the left-hand chords it had
         * (FINGERED); a new install starts with the chord buttons steering the band and the whole keyboard
         * as melody (OFF).
         */
        fun initialChordMode(p: studio.nigun.data.Prefs): ChordMode {
            p.chordMode?.let { n -> runCatching { ChordMode.valueOf(n) }.getOrNull()?.let { return it } }
            val used = p.onboardingDone || p.performStyle != null || p.performScene != null
            return (if (used) ChordMode.FINGERED else ChordMode.OFF).also { p.chordMode = it.name; p.chordModeAuto = true }
        }
    }
}
