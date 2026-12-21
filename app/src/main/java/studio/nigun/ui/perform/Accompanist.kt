package studio.nigun.ui.perform

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import studio.nigun.StudioViewModel
import studio.nigun.arranger.ArrangerApi
import studio.nigun.arranger.BandMix
import studio.nigun.arranger.Chord
import studio.nigun.arranger.ChordType
import studio.nigun.arranger.Listener
import studio.nigun.arranger.PartRole
import studio.nigun.arranger.StyleLibrary
import studio.nigun.arranger.TakhtMaqam
import studio.nigun.arranger.TaqsimAnswer
import studio.nigun.audio.NativeEngine
import studio.nigun.audio.TrackParam
import studio.nigun.audio.hum.HumFlavor
import studio.nigun.audio.hum.HumSong
import studio.nigun.instruments.Presets
import studio.nigun.model.ScaleType
import studio.nigun.model.scaleMask

/**
 * Round 6, "an accompanist that listens to me" (Play screen, *Listen*). While no band plays, the
 * [Listener] hears the melody (pitch with its cents, timing) and estimates the maqam or scale with its
 * tonic, the tempo with its beat and the bar's "one", and the phrases. When it is sure:
 *
 * - **a pulse**: it suggests the band that fits (a card: "Sounds like Bayati on D, 96 BPM - start the
 *   takht?"; with *Start by itself* on it does not ask): the style by tradition (quarter-tone maqam ->
 *   the takht family, Western scale or shtayger -> the Hasidic family; the same notes under two names,
 *   Hijaz / Ahava Rabbah, go by the instrument in your hands) and tempo ([HumSong.defaultStyle]). The
 *   band starts on your next bar line at your tempo; the project's key and maqam follow (so the
 *   keyboard plays the maqam's quarter tones) at that bar line, or a bar later while a held note
 *   would be retuned. Then it keeps following: your tempo drift, a new maqam (a modulation with its
 *   bridge, at a phrase end), chords under your melody for the bands that need them, and when you stop
 *   on the tonic the band ends with you;
 * - **free time** (a taqsim): it suggests the free taqsim on the detected maqam and tonic: the drone
 *   (which follows the upper jins and the qafla, [studio.nigun.arranger.TaqsimFollower]) and, at the
 *   end of every phrase, a qanun (an oud if you play the qanun) that answers ([TaqsimAnswer]) after a
 *   rest of 450 ms and stops the moment you play again.
 *
 * The answers play in any free taqsim (also one started from a scene) unless turned off in More.
 * The screen calls [tick] every frame; the keyboards' notes arrive through PerformController.
 */
class Accompanist(private val perform: PerformController, private val vm: StudioViewModel) {
    enum class Kind { BAND, TAQSIM }
    data class Suggestion(val kind: Kind, val scale: ScaleType, val root: Int, val bpm: Int, val styleId: String?, val confidence: Float)

    private var enabledState by mutableStateOf(vm.prefs.listen)
    /** listening on the Play screen (More drawer and the chip; saved) */
    var enabled: Boolean
        get() = enabledState
        set(v) { enabledState = v; vm.prefs.listen = v; if (!v) { suggestion = null; pending = null; listener.reset() } }
    private var autoState by mutableStateOf(vm.prefs.listenAuto)
    /** start the band (or the taqsim) without asking (saved, off by default) */
    var auto: Boolean
        get() = autoState
        set(v) { autoState = v; vm.prefs.listenAuto = v }
    private var answersState by mutableStateOf(vm.prefs.taqsimAnswers)
    /** a qanun answers the phrases of a free taqsim (saved, on by default) */
    var answers: Boolean
        get() = answersState
        set(v) { answersState = v; vm.prefs.taqsimAnswers = v; if (!v) cutAnswer() }

    val listener = Listener()
    /** what is heard now, for the chip: the stable key (or the leading candidate), the tempo */
    var heard by mutableStateOf<Listener.Key?>(null)
        private set
    var heardBpm by mutableStateOf(0)
        private set
    var heardFree by mutableStateOf(false)
        private set
    /** the card on the screen (null: none) */
    var suggestion by mutableStateOf<Suggestion?>(null)
        private set
    /** the start waiting for its bar line (the card says so) */
    var pending by mutableStateOf<Suggestion?>(null)
        private set
    /** the band playing now was started by the listener (it follows it and may end it) */
    var leading by mutableStateOf(false)
        private set
    private var dismissed: Suggestion? = null
    private var target = 0.0
    private var delays = 0

    /** Runs the heavy estimate (the screen: a background thread; tests: at once). */
    var runner: (() -> Unit) -> Unit = { job -> worker.execute(job) }
    private val worker by lazy { java.util.concurrent.Executors.newSingleThreadExecutor { r -> Thread(r, "nigun-listen").apply { isDaemon = true; priority = Thread.NORM_PRIORITY - 1 } } }
    @Volatile private var result: Listener.Analysis? = null
    @Volatile private var busy = false

    // ------------------------------------------------------------------ measurements (tests and the report)
    data class StartLog(val targetMs: Double, val atMs: Long, val styleId: String, val bpm: Int, val scale: ScaleType, val root: Int, val retuneDelayedBars: Int, val workMs: Double, val prepareMs: Double)
    data class AnswerLog(val phraseEndMs: Long, val startMs: Long, var endMs: Long, val kind: TaqsimAnswer.Kind, val notes: List<Int>, var cut: Boolean = false)
    var lastStart: StartLog? = null
        private set
    val answerLog = ArrayList<AnswerLog>()
    val modulations = ArrayList<Pair<Long, String>>()
    val tempoChanges = ArrayList<Pair<Long, Int>>()

    // ------------------------------------------------------------------ notes from the keyboards
    private fun active() = enabled || (perform.taqsim != null && answers)

    fun noteOn(note: Int, velocity: Float) {
        // the player plays: the answer (and its ringing strings) stops at once
        if (answering != null || companionOpen) cutAnswer(silence = true)
        if (!active()) return
        val p = vm.project.value ?: return
        listener.noteOn(note, p.tuning()[Math.floorMod(note, 12)], velocity, perform.clock())
        chordWindow?.let { w -> if (perform.clock() <= w + CHORD_WAIT_MS) { harmonize(note); chordWindow = null } }
    }

    fun noteOff(note: Int) { if (active()) listener.noteOff(note, perform.clock()) }

    // ------------------------------------------------------------------ every frame
    private val st = IntArray(16)

    fun tick(now: Long = perform.clock()) {
        if (perform.taqsim == null && answering != null) cutAnswer()
        playAnswer(now)
        if (!active()) return
        listener.flavorHint = flavorOfInstrument()
        val ev = HashSet(listener.update(now))
        // the estimate: off the UI thread, its result taken at the next frame
        result?.let { r -> result = null; ev += listener.accept(r) }
        if (!busy && listener.needsEstimate()) {
            val snap = listener.snapshot(now)
            busy = true
            runner { try { result = Listener.analyse(snap) } finally { busy = false } }
            result?.let { r -> result = null; ev += listener.accept(r) }
        }
        heard = listener.key ?: listener.candidate
        heardBpm = listener.pulse?.takeIf { it.clocked }?.bpm?.let { Math.round(it) } ?: 0
        heardFree = listener.isFree(now)

        NativeEngine.nativeArrState(st)
        val running = st[ArrangerApi.ST_RUNNING]
        when {
            perform.taqsim != null -> taqsimTick(now, ev)
            running == 1 && leading -> followTick(now, ev)
            running != 0 -> { suggestion = null; pending = null }      // a band the player started: listening rests
            perform.songMode -> {}
            else -> {
                if (leading) { leading = false; listener.reset(); dismissed = null }   // the band stopped
                idleTick(now)
            }
        }
    }

    private fun flavorOfInstrument(): HumFlavor? {
        val id = perform.melodyPresetId
        return when {
            listOf("oud", "qanun", "ney", "arabic", "mizrahi", "mizmar", "kawala", "buzuq", "saz", "darbuka").any { id.contains(it) } -> HumFlavor.MIZRAHI
            listOf("klezmer").any { id.contains(it) } -> HumFlavor.HASIDIC
            else -> null
        }
    }

    // ------------------------------------------------------------------ no band yet: suggest, start
    private fun idleTick(now: Long) {
        val pd = pending
        if (pd != null) {
            if (pd.kind == Kind.TAQSIM) { if (!listener.playing) startTaqsim(pd) }
            else {
                // ready the band (key, style, tempo) as soon as no held note would be retuned; start it on the bar line
                if (!prepared) prepare(pd, force = delays >= 4)
                if (now >= target - HALF_FRAME_MS) {
                    if (prepared) startBand(pd, now)
                    else { delays++; target += listener.pulse?.barMs ?: 2000.0 }
                }
            }
            return
        }
        if (!enabled) return
        val k = listener.key ?: return
        val pulse = listener.pulse
        val s = when {
            // a pulse, four bars, two phrase ends and the same answer twice since (or eight bars): enough to know the tonic
            pulse != null && pulse.clocked && listener.beatsHeard(now) >= 16 && ((listener.cadences >= 2 && listener.stableRuns >= 1) || listener.beatsHeard(now) >= 32) -> {
                val bpm = Math.round(pulse.bpm)
                val flavor = listener.flavorHint ?: HumSong.flavorFor(k.scale)
                val scale = HumSong.scaleFor(k.scale, flavor)
                Suggestion(Kind.BAND, scale, k.root, bpm, HumSong.defaultStyle(flavor, scale, bpm.toFloat(), 4), k.confidence)
            }
            listener.isFree(now) && TakhtMaqam.forScale(HumSong.scaleFor(k.scale, HumFlavor.MIZRAHI)) != null ->
                Suggestion(Kind.TAQSIM, HumSong.scaleFor(k.scale, HumFlavor.MIZRAHI), k.root, 0, null, k.confidence)
            else -> null
        } ?: return
        val d = dismissed
        if (d != null && d.kind == s.kind && d.scale == s.scale && d.root == s.root) return
        if (suggestion != s && s.styleId != null) { val id = s.styleId; runner { StyleLibrary.byId(id) } }   // built off the UI thread, before the tap
        suggestion = s
        if (auto) accept()
    }

    /** The card's Start: the band on the next bar line (a taqsim as soon as no key is held). */
    fun accept() {
        val s = suggestion ?: return
        suggestion = null
        val now = perform.clock()
        if (s.kind == Kind.BAND) {
            val p = listener.pulse ?: return
            target = p.nextDownbeat(now + LEAD_MS.toDouble())
            delays = 0
            prepared = false
        }
        pending = s
    }

    /** The card's ✕: not this one again (until another maqam or tonic is heard). */
    fun dismiss() { dismissed = suggestion ?: pending; suggestion = null; pending = null }

    /** The project's key and maqam as heard (the keyboard's tuning follows): returns false if [held] notes would be retuned. */
    private fun applyKey(scale: ScaleType, root: Int, force: Boolean): Boolean {
        val p = vm.project.value ?: return false
        if (p.scale == scale && p.keyRoot == root) return true
        val next = p.copy(keyRoot = root, scale = scale, customCents = null)
        val was = p.tuning(); val t = next.tuning()
        if (!force && listener.heldNotes.any { kotlin.math.abs(t[Math.floorMod(it, 12)] - was[Math.floorMod(it, 12)]) > 1f }) return false
        for (k in 0 until 12) if (t[k] != was[k]) vm.audio.liveTune(k, t[k])
        vm.edit { next }
        return true
    }

    private var prepared = false
    private var prepareMs = 0.0

    /** The key (when no held note would be retuned), the style and the tempo, while the band is still silent. */
    private fun prepare(s: Suggestion, force: Boolean) {
        val t0 = System.nanoTime()
        if (!applyKey(s.scale, s.root, force)) return
        val id = s.styleId?.takeIf { StyleLibrary.byId(it) != null } ?: run { pending = null; return }
        perform.selectStyle(id)
        perform.setTempo(s.bpm)
        val style = (vm.arranger as? studio.nigun.arranger.ArrangerControllerImpl)?.style
        harmonizing = style?.chordFollow == true && vm.arranger.ui.value.chordMode == studio.nigun.arranger.ChordMode.OFF
        if (harmonizing) { lastChordSent = null; sendChord(tonicChord(s.scale, s.root)) }
        prepared = true
        prepareMs = (System.nanoTime() - t0) / 1e6
    }

    private fun startBand(s: Suggestion, now: Long) {
        val t0 = System.nanoTime()
        pending = null
        val id = vm.arranger.ui.value.styleId
        vm.arranger.start(intro = false)
        leading = true
        bandScale = s.scale; bandRoot = s.root
        bandBpm = s.bpm
        lastBeat = -1; lastTempoCheckBar = -1; tempoVotes = 0
        lastStart = StartLog(target, now, id, s.bpm, s.scale, s.root, delays, (System.nanoTime() - t0) / 1e6, prepareMs)
    }

    private fun startTaqsim(s: Suggestion) {
        applyKey(s.scale, s.root, force = true)
        pending = null
        perform.startTaqsim()
        listener.reset()
    }

    // ------------------------------------------------------------------ the band plays: follow
    private var bandScale = ScaleType.MAJOR
    private var bandRoot = 0
    private var bandBpm = 0
    private var lastBeat = -1
    private var lastBar = -1
    private var lastTempoCheckBar = -1
    private var tempoVotes = 0
    private var harmonizing = false
    private var lastChordSent: Chord? = null
    private var chordWindow: Long? = null

    private fun followTick(now: Long, ev: Set<Listener.Event>) {
        val beat = st[ArrangerApi.ST_BEAT]; val bar = st[ArrangerApi.ST_BAR]
        val beats = StyleLibrary.byId(vm.arranger.ui.value.styleId)?.beatsPerBar ?: 4
        // the player took the chords (a chord button, the left hand): stop choosing them
        if (harmonizing && vm.arranger.ui.value.chord != lastChordSent) harmonizing = false
        if (beat != lastBeat || bar != lastBar) {
            lastBeat = beat; lastBar = bar
            if (harmonizing && (beat == 0 || (beats == 4 && beat == 2))) {
                // the chord under the note that lands on this beat (or the one held)
                val onBeat = listener.heard.lastOrNull()?.takeIf { now - it.on < 60 }
                if (onBeat != null) harmonize(onBeat.note) else chordWindow = now
            }
            if (beat == 0 && bar != lastTempoCheckBar) { lastTempoCheckBar = bar; followTempo(now) }
        }
        chordWindow?.let { w -> if (now > w + CHORD_WAIT_MS) { chordWindow = null; listener.heard.lastOrNull()?.let { harmonize(it.note) } } }
        // a new maqam heard, stable, at a phrase end: modulate (maqam bands) or follow the key (chords)
        if (Listener.Event.KEY in ev) {
            val k = listener.key
            if (k != null && !(k.scale == bandScale && k.root == bandRoot)) {
                val m = TakhtMaqam.forScale(HumSong.scaleFor(k.scale, HumFlavor.MIZRAHI))
                val maqamBand = (vm.arranger as? studio.nigun.arranger.ArrangerControllerImpl)?.style?.chordFollow == false
                if (maqamBand && m != null && !listener.playing) {
                    if (perform.modulate(m.id, k.root)) { modulations += now to m.id; bandScale = m.scale; bandRoot = k.root }
                } else if (!maqamBand) { bandScale = k.scale; bandRoot = k.root }
            }
        }
        // the player stopped on the tonic for two bars: the band ends with them
        val rest = listener.restMs(now)
        val barMs = 60000.0 / maxOf(30, bandBpm) * beats
        if (rest > 2 * barMs && listener.lastPhrase.isNotEmpty() && Math.floorMod(listener.lastPhrase.last().note - bandRoot, 12) == 0) {
            vm.arranger.stop(ending = true)
            leading = false
            listener.reset()
        }
    }

    private fun followTempo(now: Long) {
        val ons = listener.heard.filter { it.on >= now - 8000 }.map { it.on }
        if (ons.size < 8 || bandBpm <= 0) return
        val est = Listener.localTempo(ons, bandBpm.toFloat())
        val d = est - bandBpm
        tempoVotes = if (kotlin.math.abs(d) >= 1.5f) tempoVotes + 1 else 0
        if (tempoVotes >= 2) {
            bandBpm = Math.round(est); tempoVotes = 0
            perform.setTempo(bandBpm)
            tempoChanges += now to bandBpm
        }
    }

    private fun tonicChord(scale: ScaleType, root: Int): Chord {
        val m = scale.intervals
        return Chord(root, if (3 in m && 4 !in m) ChordType.MIN else ChordType.MAJ)
    }

    /** The scale's triads (by its own steps), the one that holds [note] and the recent notes, I-V-IV first. */
    private fun harmonize(note: Int) {
        val iv = bandScale.intervals
        val pcs = iv.map { Math.floorMod(bandRoot + it, 12) }
        val recent = listener.heard.takeLast(6).map { Math.floorMod(it.note, 12) }
        val npc = Math.floorMod(note, 12)
        var best: Chord? = null; var bestS = -1e9
        for (d in pcs.indices) {
            if (pcs.size < 7) break
            val r = pcs[d]; val third = pcs[(d + 2) % pcs.size]; val fifth = pcs[(d + 4) % pcs.size]
            val i3 = Math.floorMod(third - r, 12); val i5 = Math.floorMod(fifth - r, 12)
            val type = when { i3 == 4 && i5 == 7 -> ChordType.MAJ; i3 == 3 && i5 == 7 -> ChordType.MIN; else -> null } ?: continue
            val tones = setOf(r, third, fifth)
            var s = if (npc in tones) 3.0 else -2.0
            s += 0.5 * recent.count { it in tones }
            s += when (d) { 0 -> 1.0; 4 -> 0.7; 3 -> 0.6; 5 -> 0.3; 6 -> 0.35; else -> 0.15 }
            val c = Chord(r, type)
            if (c == lastChordSent) s += 0.4
            if (s > bestS) { bestS = s; best = c }
        }
        best?.let { sendChord(it) }
    }

    private fun sendChord(c: Chord) {
        if (c == lastChordSent) return
        lastChordSent = c
        (vm.arranger as? studio.nigun.arranger.ArrangerControllerImpl)?.setBandChord(c)
    }

    // ------------------------------------------------------------------ free taqsim: the qanun answers
    private class Answering(val notes: List<TaqsimAnswer.Note>, val startMs: Long, val log: AnswerLog) {
        var next = 0
        val sounding = HashMap<Int, Long>()   // note -> off time
    }
    private var answering: Answering? = null
    /** the companion's slot is open (unmuted): its strings and its hall may still ring */
    private var companionOpen = false
    private var answered = 0
    private var answeredPhrase = -1

    private fun taqsimTick(now: Long, ev: Set<Listener.Event>) {
        suggestion = null
        val k = listener.key
        val p = vm.project.value ?: return
        // a new maqam heard in the taqsim (and stable): the drone moves with it, at the phrase's end
        if (enabled && Listener.Event.KEY in ev && k != null && !listener.playing) {
            val m = TakhtMaqam.forScale(HumSong.scaleFor(k.scale, HumFlavor.MIZRAHI))
            if (m != null && (m.scale != p.scale || k.root != p.keyRoot) && perform.modulate(m.id, k.root)) modulations += now to m.id
        }
        if (!answers || Listener.Event.PHRASE_END !in ev || answering != null) return
        val ph = listener.lastPhrase
        if (ph.size < 3 || answeredPhrase == listener.phrases) return
        answeredPhrase = listener.phrases
        val cur = vm.project.value ?: return
        val (kind, notes) = TaqsimAnswer.answer(ph.map { it.note to it.vel }, cur.keyRoot, cur.scaleMask(), answered++)
        if (notes.isEmpty()) return
        configureCompanion()
        // the answer begins after the rest that ended the phrase (the listener waited for it)
        val start = maxOf(now, listener.lastPhraseEndMs + Listener.FREE_GAP_MS)
        val log = AnswerLog(listener.lastPhraseEndMs, start, start + notes.maxOf { it.atMs + it.durMs }, kind, notes.map { it.note })
        answerLog += log
        answering = Answering(notes, start, log)
        playAnswer(now)
    }

    private fun playAnswer(now: Long) {
        val a = answering ?: return
        val it = a.sounding.entries.iterator()
        while (it.hasNext()) { val (n, off) = it.next(); if (now >= off) { vm.noteOffSlot(COMPANION_SLOT, n); it.remove() } }
        while (a.next < a.notes.size && now >= a.startMs + a.notes[a.next].atMs) {
            val n = a.notes[a.next++]
            a.sounding.remove(n.note)?.let { vm.noteOffSlot(COMPANION_SLOT, n.note) }
            vm.noteOnSlot(COMPANION_SLOT, n.note, n.vel)
            a.sounding[n.note] = a.startMs + n.atMs + n.durMs
        }
        if (a.next >= a.notes.size && a.sounding.isEmpty()) answering = null
    }

    /** The answer stops now (the player plays again, or the taqsim ends). */
    fun cutAnswer(silence: Boolean = false) {
        // the qanun's strings ring and its hall rings in the slot: a quick fade of the slot (the next answer opens it again)
        if (silence && companionOpen) { NativeEngine.nativeSetTrackParam(COMPANION_SLOT, TrackParam.MUTE.id, 1f); companionOpen = false }
        val a = answering ?: return
        a.sounding.keys.forEach { vm.noteOffSlot(COMPANION_SLOT, it) }
        a.sounding.clear()
        if (a.next < a.notes.size) a.log.cut = true
        a.log.endMs = perform.clock()
        answering = null
    }

    /** the instrument that answers: a qanun, an oud when the player's own instrument is a qanun */
    val companionPresetId: String get() = if (perform.melodyPresetId.contains("qanun")) "world.oud" else "world.qanun"

    private fun configureCompanion() {
        val preset = Presets.byId(companionPresetId) ?: return
        NativeEngine.nativeEnsureSlot(COMPANION_SLOT)
        val values = preset.toParamMap().toMutableMap()
        BandMix.partEq(PartRole.PHRASE, preset.params, true).forEach { (k, v) -> values[k.name] = v }
        values[TrackParam.VOLUME_DB.name] = COMPANION_DB + vm.arranger.ui.value.bandVolumeDb
        values[TrackParam.PAN.name] = 0.3f
        values[TrackParam.SEND_A.name] = BandMix.sendA(PartRole.PHRASE)
        values[TrackParam.MUTE.name] = 0f
        values[TrackParam.SOLO.name] = 0f
        values[TrackParam.TUNED.name] = 1f
        // a short release: when the player plays again the answer is gone at once (the hall keeps its tail)
        values[TrackParam.AMP_R.name] = 0.08f
        NativeEngine.nativeSetTrackParams(COMPANION_SLOT, FloatArray(TrackParam.entries.size) { k ->
            val tp = TrackParam.entries[k]; tp.clamp(values[tp.name] ?: tp.def)
        })
        companionOpen = true
    }

    companion object {
        /** the band slot the answers play on (a free taqsim's band uses the first two) */
        const val COMPANION_SLOT = ArrangerApi.FIRST_SLOT + ArrangerApi.MAX_PARTS - 1
        const val COMPANION_DB = -5f
        /** the band starts on the first bar line at least this far ahead (room to prepare it) */
        const val LEAD_MS = 250L
        /** a frame is ~16 ms: start when the bar line is nearer than half of one */
        const val HALF_FRAME_MS = 8L
        /** after a chord beat: the chord waits this long for the note that lands on it */
        const val CHORD_WAIT_MS = 140L
    }
}
