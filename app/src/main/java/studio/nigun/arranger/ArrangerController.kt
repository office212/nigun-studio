package studio.nigun.arranger

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** What the Play screen shows about the band. */
data class ArrangerUi(
    val styleId: String = "",
    /** 0 stopped, 1 running, 2 waiting for the first chord (sync start), 3 rubato */
    val running: Int = 0,
    val section: SectionKind = SectionKind.MAIN,
    val sectionIndex: Int = 0,
    val variation: Int = 0,
    val queuedKind: SectionKind? = null,
    val queuedIndex: Int = 0,
    val bar: Int = 0,
    val beat: Int = 0,
    val chord: Chord? = null,
    val syncStart: Boolean = false,
    val autoFill: Boolean = true,
    /** how the keyboard's left part is read; OFF = the whole keyboard is melody and the chord buttons steer the band (new installs) */
    val chordMode: ChordMode = ChordMode.FINGERED,
    /** first key of the right hand; keys below it read chords */
    val split: Int = 54,
    /** keep the last chord when the left hand lets go */
    val memory: Boolean = true,
    /** left-hand notes also sound on the instrument */
    val leftVoice: Boolean = false,
    val bandVolumeDb: Float = 0f,
    val drumsVolumeDb: Float = 0f,
    val melodyVolumeDb: Float = 0f,
    val tempo: Int = 100,
    /** preset of the Play screen's own instrument (slot ArrangerApi.LIVE_SLOT) */
    val melodyPresetId: String = "",
    /** a recording waits for the band's next bar line to start the song transport */
    val transportLinked: Boolean = false,
    /** modulations the band has landed since the engine started (ArrangerApi.ST_MODULATIONS) */
    val modulations: Int = 0,
    /** the band follows the player's energy and answers their phrases (a setting, on by default) */
    val followEnergy: Boolean = true,
    /** the player's energy as the band hears it, 0..1 (0.5 = neutral: the band as written) */
    val energy: Float = 0.5f,
    /** variations the band moved by itself (+1 = one up from the player's choice) */
    val lift: Int = 0,
    /** phrases the band has answered */
    val answers: Int = 0,
    /** a modulation's transition is playing */
    val transition: Boolean = false,
)

/**
 * The Play screen's band: picks a style, starts/stops it, switches sections and turns the left hand
 * into chords. CONTRACT for the Play screen (UI) and the arranger work (implementation).
 * Keys below the split go to chord detection (and optionally sound), keys above it play the
 * selected track's instrument.
 */
interface Arranger {
    val ui: StateFlow<ArrangerUi>
    fun selectStyle(id: String)
    fun start(intro: Boolean = true)
    fun stop(ending: Boolean = true)
    fun toggle() { if (ui.value.running == 0) start() else stop() }
    fun variation(v: Int)
    fun fill()
    fun breakBar()
    fun setSyncStart(on: Boolean)
    fun setAutoFill(on: Boolean)
    /** "The band follows me": energy (dynamics, density, variation) and answers (fills, echoes) */
    fun setFollowEnergy(on: Boolean) {}
    fun setChordMode(m: ChordMode)
    /** [remember] = false: for the moment only (a scene, the taqsim), the player's own choice stays saved */
    fun setChordMode(m: ChordMode, remember: Boolean) = setChordMode(m)
    /** a chord button: the band takes [c] now (same path as the left hand); null lets the chord go */
    fun padChord(c: Chord?) {}
    fun setSplit(note: Int)
    fun setMemory(on: Boolean)
    fun setLeftVoice(on: Boolean)
    fun setTempo(bpm: Int)
    fun setVolumes(bandDb: Float? = null, drumsDb: Float? = null, melodyDb: Float? = null)
    /** The Play screen's instrument: preset params go to slot ArrangerApi.LIVE_SLOT. Bend, vibrato,
     *  sustain etc. for it are sent by callers as live events to that slot (vm.noteOnSlot / audio.bend(LIVE_SLOT, ..)). */
    fun setMelodyPreset(presetId: String)
    /** Starts the song transport at [tick] together with the band (now if it is starting, else on its next
     *  bar line), so a recording lines up with the band. Band and live-slot notes are then recorded. A negative tick cancels. */
    fun linkTransport(tick: Long) {}
    /** a key of the on-screen keyboard or a MIDI keyboard; routes by the split: below it (in a chord mode)
     *  to chord detection (and to the instrument when leftVoice), above it to slot ArrangerApi.LIVE_SLOT */
    fun keyDown(note: Int, velocity: Float)
    fun keyUp(note: Int)
    /** releases everything (screen left, app backgrounded) */
    fun panic()
}

/** Inert arranger used until the engine side exists, and in previews. */
class NoArranger : Arranger {
    private val s = MutableStateFlow(ArrangerUi())
    override val ui: StateFlow<ArrangerUi> = s
    override fun selectStyle(id: String) { s.value = s.value.copy(styleId = id) }
    override fun start(intro: Boolean) { s.value = s.value.copy(running = 1) }
    override fun stop(ending: Boolean) { s.value = s.value.copy(running = 0) }
    override fun variation(v: Int) { s.value = s.value.copy(variation = v) }
    override fun fill() {}
    override fun breakBar() {}
    override fun setSyncStart(on: Boolean) { s.value = s.value.copy(syncStart = on) }
    override fun setAutoFill(on: Boolean) { s.value = s.value.copy(autoFill = on) }
    override fun setFollowEnergy(on: Boolean) { s.value = s.value.copy(followEnergy = on) }
    override fun setChordMode(m: ChordMode) { s.value = s.value.copy(chordMode = m) }
    override fun padChord(c: Chord?) { s.value = s.value.copy(chord = c) }
    override fun setSplit(note: Int) { s.value = s.value.copy(split = note) }
    override fun setMemory(on: Boolean) { s.value = s.value.copy(memory = on) }
    override fun setLeftVoice(on: Boolean) { s.value = s.value.copy(leftVoice = on) }
    override fun setTempo(bpm: Int) { s.value = s.value.copy(tempo = bpm) }
    override fun setVolumes(bandDb: Float?, drumsDb: Float?, melodyDb: Float?) {
        s.value = s.value.copy(bandVolumeDb = bandDb ?: s.value.bandVolumeDb, drumsVolumeDb = drumsDb ?: s.value.drumsVolumeDb, melodyVolumeDb = melodyDb ?: s.value.melodyVolumeDb)
    }
    override fun setMelodyPreset(presetId: String) { s.value = s.value.copy(melodyPresetId = presetId) }
    override fun keyDown(note: Int, velocity: Float) {}
    override fun keyUp(note: Int) {}
    override fun panic() {}
}
