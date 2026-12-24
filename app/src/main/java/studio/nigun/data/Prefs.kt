package studio.nigun.data

import android.content.Context

/** Small persistent settings. */
class Prefs(context: Context) {
    private val sp = context.getSharedPreferences("nigun", Context.MODE_PRIVATE)

    /** 0 = automatic latency tuning; 1..8 = fixed number of hardware bursts. */
    var bufferBursts: Int get() = sp.getInt("bufferBursts", 0); set(v) = sp.edit().putInt("bufferBursts", v).apply()
    /** Measured round-trip latency in frames at 48 kHz, or -1 when never calibrated. */
    var roundTripFrames: Int get() = sp.getInt("roundTrip", -1); set(v) = sp.edit().putInt("roundTrip", v).apply()
    var keepRecordingScreenOff: Boolean get() = sp.getBoolean("keepRec", true); set(v) = sp.edit().putBoolean("keepRec", v).apply()
    var backgroundPlayback: Boolean get() = sp.getBoolean("bgPlay", false); set(v) = sp.edit().putBoolean("bgPlay", v).apply()
    var haptics: Boolean get() = sp.getBoolean("haptics", true); set(v) = sp.edit().putBoolean("haptics", v).apply()
    var hapticStrength: Float get() = sp.getFloat("hapticStrength", 0.6f); set(v) = sp.edit().putFloat("hapticStrength", v).apply()
    var lastProjectId: String? get() = sp.getString("lastProject", null); set(v) = sp.edit().putString("lastProject", v).apply()
    var cameraAsked: Boolean get() = sp.getBoolean("cameraAsked", false); set(v) = sp.edit().putBoolean("cameraAsked", v).apply()
    var micAsked: Boolean get() = sp.getBoolean("micAsked", false); set(v) = sp.edit().putBoolean("micAsked", v).apply()
    var demoCreated: Boolean get() = sp.getBoolean("demoCreated", false); set(v) = sp.edit().putBoolean("demoCreated", v).apply()
    var monitoring: Boolean get() = sp.getBoolean("monitoring", false); set(v) = sp.edit().putBoolean("monitoring", v).apply()
    /** "dark", "light" or "system" */
    var theme: String get() = sp.getString("theme", "dark") ?: "dark"; set(v) = sp.edit().putString("theme", v).apply()
    var performPreset: String? get() = sp.getString("perform.preset", null); set(v) = sp.edit().putString("perform.preset", v).apply()
    var performStyle: String? get() = sp.getString("perform.style", null); set(v) = sp.edit().putString("perform.style", v).apply()
    var hiddenHints: Set<String> get() = sp.getStringSet("hints.hidden", emptySet()) ?: emptySet(); set(v) = sp.edit().putStringSet("hints.hidden", v).apply()
    var recordMode: String get() = sp.getString("rec.mode", "REPLACE") ?: "REPLACE"; set(v) = sp.edit().putString("rec.mode", v).apply()
    /** 0 = off, 0.5 = gentle, 1 = tight (1/16 grid) */
    var recQuantize: Float get() = sp.getFloat("rec.quantize", 0f); set(v) = sp.edit().putFloat("rec.quantize", v).apply()
    /** record only inside the loop region (punch in at its start, out at its end) */
    var punch: Boolean get() = sp.getBoolean("rec.punch", false); set(v) = sp.edit().putBoolean("rec.punch", v).apply()
    /** Play screen keyboard layout (ui/perform/KeyboardLayout name): PIANO, MAQAM or QUARTER24 */
    var keyboardLayout: String get() = sp.getString("perform.kbLayout", "PIANO") ?: "PIANO"; set(v) = sp.edit().putString("perform.kbLayout", v).apply()
    /** Play screen bend wheel range in semitones at full throw (0.5 = a quarter tone) */
    var bendRange: Float get() = sp.getFloat("perform.bendRange", 2f); set(v) = sp.edit().putFloat("perform.bendRange", v).apply()
    /** Live mode: the volume keys turn songs (next / previous) instead of the volume */
    var liveVolumeKeys: Boolean get() = sp.getBoolean("live.volumeKeys", false); set(v) = sp.edit().putBoolean("live.volumeKeys", v).apply()
    var performScene: String? get() = sp.getString("perform.scene", null); set(v) = sp.edit().putString("perform.scene", v).apply()
    /** ornament-layer switches per rhythm (rhythm/RhythmLayers, JSON) */
    var rhythmLayers: String? get() = sp.getString("rhythm.layers", null); set(v) = sp.edit().putString("rhythm.layers", v).apply()
    var userScenes: String? get() = sp.getString("scenes.user", null); set(v) = sp.edit().putString("scenes.user", v).apply()
    /** The player's saved maqam tunings (JSON list of studio.nigun.MaqamTuningPreset). */
    var maqamPresets: String? get() = sp.getString("maqam.presets", null); set(v) = sp.edit().putString("maqam.presets", v).apply()
    var lastScreen: String? get() = sp.getString("ui.lastScreen", null); set(v) = sp.edit().putString("ui.lastScreen", v).apply()
    var recentPresets: List<String> get() = (sp.getString("presets.recent", "") ?: "").split(",").filter { it.isNotBlank() }; set(v) = sp.edit().putString("presets.recent", v.distinct().take(8).joinToString(",")).apply()
    /** the player's chord mode on the Play screen (arranger ChordMode name); null = never chosen */
    var chordMode: String? get() = sp.getString(CHORD_MODE, null); set(v) = sp.edit().putString(CHORD_MODE, v).apply()
    /** [chordMode] is what the app started with, not a choice of the player's (a backup's choice may take its place) */
    var chordModeAuto: Boolean get() = sp.getBoolean("perform.chordMode.auto", false); set(v) = sp.edit().putBoolean("perform.chordMode.auto", v).apply()
    /** chord buttons: a long press plays the chord only while held (true), or latches like a tap (false) */
    /** the Play screen's band follows the player's energy and answers their phrases (round 6; on by default) */
    var bandFollows: Boolean get() = sp.getBoolean("band.follows", true); set(v) = sp.edit().putBoolean("band.follows", v).apply()
    /** round 6, the accompanist that listens: hears the melody while no band plays (on by default), may start the band itself (off), answers a taqsim (on) */
    var listen: Boolean get() = sp.getBoolean("listen.on", true); set(v) = sp.edit().putBoolean("listen.on", v).apply()
    var listenAuto: Boolean get() = sp.getBoolean("listen.auto", false); set(v) = sp.edit().putBoolean("listen.auto", v).apply()
    var taqsimAnswers: Boolean get() = sp.getBoolean("listen.answers", true); set(v) = sp.edit().putBoolean("listen.answers", v).apply()
    var padMomentary: Boolean get() = sp.getBoolean("pad.momentary", true); set(v) = sp.edit().putBoolean("pad.momentary", v).apply()
    var onboardingDone: Boolean get() = sp.getBoolean("onboarding.done", false); set(v) = sp.edit().putBoolean("onboarding.done", v).apply()
    var favoriteStyles: Set<String> get() = sp.getStringSet("styles.fav", emptySet()) ?: emptySet(); set(v) = sp.edit().putStringSet("styles.fav", v).apply()
    var recentStyles: List<String> get() = (sp.getString("styles.recent", "") ?: "").split(",").filter { it.isNotBlank() }; set(v) = sp.edit().putString("styles.recent", v.take(12).joinToString(",")).apply()
    /** per-instrument view choice: key = preset family or instrument id, value = "instrument" or "pads" */
    fun instrumentView(key: String): String? = sp.getString("view.$key", null)
    fun setInstrumentView(key: String, v: String) = sp.edit().putString("view.$key", v).apply()
    var midiFollowsSelection: Boolean get() = sp.getBoolean("midiFollow", true); set(v) = sp.edit().putBoolean("midiFollow", v).apply()
    /** Output profile choice (audio/OutputProfile): "AUTO", "SPEAKER" or "HEADPHONES". */
    /** Touch curve for finger velocity (ui/instruments/TouchCurve): 0 soft, 1 normal, 2 hard. */
    var touchCurve: Int get() = sp.getInt("touch.curve", 1); set(v) = sp.edit().putInt("touch.curve", v).apply()
    /** Play screen piano key size (ui/perform/KeySize name): COMFORT (wide keys, the default) or THREE_OCTAVES */
    var keySize: String get() = sp.getString("perform.keySize", "COMFORT") ?: "COMFORT"; set(v) = sp.edit().putString("perform.keySize", v).apply()
    /** the Play screen keyboard follows the hand (moves when an edge key is played) */
    var keysFollow: Boolean get() = sp.getBoolean("perform.keysFollow", true); set(v) = sp.edit().putBoolean("perform.keysFollow", v).apply()
    /** sliding a finger along the keys glides on instruments that play one note at a time */
    /** the Play screen's chord buttons shown (the default) or put away for a full-width keyboard */
    var chordPadShown: Boolean get() = sp.getBoolean("perform.chordPad", true); set(v) = sp.edit().putBoolean("perform.chordPad", v).apply()
    var glide: Boolean get() = sp.getBoolean("perform.glide", true); set(v) = sp.edit().putBoolean("perform.glide", v).apply()
    var outputProfile: String get() = sp.getString("output.profile", "AUTO") ?: "AUTO"; set(v) = sp.edit().putString("output.profile", v).apply()

    // ------------------------------------------------------------------ settings in a backup (BackupActions.kt)
    /** every value ever set on this phone, by its key */
    fun stored(): Map<String, *> = sp.all
    /** Sets [key] as the type [v] has: the getters above read it back as that type, another one would throw. */
    fun put(key: String, v: Any) = sp.edit().apply {
        when (v) { is Boolean -> putBoolean(key, v); is Int -> putInt(key, v); is Float -> putFloat(key, v); is String -> putString(key, v); else -> error(key) }
    }.apply()

    companion object { const val CHORD_MODE = "perform.chordMode" }
}
