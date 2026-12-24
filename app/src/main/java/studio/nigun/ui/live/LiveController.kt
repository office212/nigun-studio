package studio.nigun.ui.live

import android.view.KeyEvent
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import studio.nigun.StudioViewModel
import studio.nigun.arranger.ArrangerControllerImpl
import studio.nigun.arranger.Chord
import studio.nigun.arranger.ChordDetector
import studio.nigun.arranger.ChordMode
import studio.nigun.arranger.ChordType
import studio.nigun.arranger.StyleLibrary
import studio.nigun.arranger.TakhtMaqam
import studio.nigun.audio.TrackParam
import studio.nigun.data.LiveSong
import studio.nigun.data.Registration
import studio.nigun.data.Setlist
import studio.nigun.data.SetlistFile
import studio.nigun.data.SongTransition
import studio.nigun.data.Setlists
import studio.nigun.instruments.Presets
import studio.nigun.model.ScaleType
import studio.nigun.model.quarterToneOffsets
import studio.nigun.model.withQuarterToneOffsets
import studio.nigun.ui.perform.KeyboardLayout
import studio.nigun.ui.perform.Scene
import studio.nigun.ui.perform.Scenes

/**
 * The live (wedding) mode: the evening's setlist, eight registration memories per song, and the move
 * from one song to the next without the band ever stopping. Built on the Play screen's controller
 * (PerformController) and the band's own API (Arranger): nothing here plays a note itself.
 *
 * Timing: the band reports its bar and beat (ArrangerUi, polled); [tick] runs every frame on the
 * screen (tests call it between rendered blocks). A style or tempo change that must "land on the next
 * bar" is sent a little before that bar line ([LEAD_MS]): the engine then continues in the new style
 * from the same place in the bar, so the new style's downbeat sounds on time (sent after the bar line,
 * the downbeat would already be gone). Variation changes go to the engine, which switches on the bar
 * line itself.
 */
class LiveController(private val vm: StudioViewModel) {
    private val dir = vm.getApplication<android.app.Application>().filesDir
    private val perform get() = vm.perform
    private fun impl() = vm.arranger as? ArrangerControllerImpl

    var data by mutableStateOf(Setlists.load(dir))
        private set

    val setlist: Setlist? get() = data.setlists.firstOrNull { it.id == data.currentId } ?: data.setlists.firstOrNull()
    val songs: List<LiveSong> get() = setlist?.songs ?: emptyList()
    val songIndex: Int get() = data.songIndex.coerceIn(0, (songs.size - 1).coerceAtLeast(0))
    val song: LiveSong? get() = songs.getOrNull(songIndex)
    val nextSong: LiveSong? get() = songs.getOrNull(songIndex + 1)

    /** the memory of the current song last recalled (or stored) */
    var memory by mutableStateOf<Int?>(null)
        private set

    /** the song the band is on its way to (shown on the strip), null when none */
    var goingTo by mutableStateOf<Int?>(null)
        private set
    /** how it goes there (for the strip and the tests) */
    var goingHow by mutableStateOf<SongTransition?>(null)
        private set

    /** what the volume keys do on this screen: turn songs (true) or the phone's volume (false). Kept across restarts. */
    private var volumeKeysState by mutableStateOf(vm.prefs.liveVolumeKeys)
    var volumeKeysTurn: Boolean
        get() = volumeKeysState
        set(on) { volumeKeysState = on; vm.prefs.liveVolumeKeys = on }

    /** ms clock for the bar-line timing (tests set their own: rendered frames) */
    var clock: () -> Long = { System.nanoTime() / 1_000_000 }

    /** transitions done since launch, and the kinds (the tests and the report read them) */
    val log = ArrayList<String>()

    // ------------------------------------------------------------------ setlists (saved at once, atomically)
    private fun update(f: (SetlistFile) -> SetlistFile) {
        data = f(data)
        val snapshot = data
        runCatching { Setlists.save(dir, snapshot) }
    }

    private fun touch(sl: Setlist) = sl.copy(modifiedAt = System.currentTimeMillis())
    private fun newId() = java.lang.Long.toString(System.nanoTime() and 0xFFFFFFFFFFL, 36) + java.lang.Long.toString((Math.random() * 1e6).toLong(), 36)

    private fun editSetlist(f: (Setlist) -> Setlist) {
        val cur = setlist ?: return
        update { d -> d.copy(setlists = d.setlists.map { if (it.id == cur.id) touch(f(it)) else it }) }
    }

    /** A first evening to start from when there is none: the three wedding scenes as songs (each one memory). */
    fun ensureSetlist(hebrew: Boolean) {
        if (data.setlists.isNotEmpty()) return
        val ids = listOf("scene.hasidic", "scene.rast", "scene.dabke")
        val songs = ids.mapNotNull { id -> Scenes.builtIn.firstOrNull { it.id == id } }.map { sc -> songFromScene(sc, hebrew) }
        val sl = Setlist(newId(), if (hebrew) "הערב שלי" else "My evening", songs, System.currentTimeMillis())
        update { it.copy(setlists = listOf(sl), currentId = sl.id, songIndex = 0) }
    }

    fun newSetlist(name: String) {
        val sl = Setlist(newId(), name, emptyList(), System.currentTimeMillis())
        update { it.copy(setlists = it.setlists + sl, currentId = sl.id, songIndex = 0) }
        memory = null
    }
    /** Adds the setlists of a backup beside the ones here ([Setlists.toAdd]). Returns how many; throws when they can't be written. */
    fun addSetlists(incoming: List<Setlist>, copySuffix: String): Int {
        val new = Setlists.toAdd(data.setlists, incoming, copySuffix)
        if (new.isEmpty()) return 0
        val next = data.copy(setlists = data.setlists + new)
        Setlists.save(dir, next)
        data = next
        return new.size
    }
    fun renameSetlist(name: String) = editSetlist { it.copy(name = name) }
    fun deleteSetlist(id: String) {
        update { d -> val rest = d.setlists.filter { it.id != id }; d.copy(setlists = rest, currentId = if (d.currentId == id) rest.firstOrNull()?.id else d.currentId, songIndex = 0) }
        memory = null
    }
    fun openSetlist(id: String) { update { it.copy(currentId = id, songIndex = 0) }; memory = null; preloadAround() }

    fun songFromScene(sc: Scene, hebrew: Boolean): LiveSong {
        val r = fromScene(sc, if (hebrew) sc.nameHe else sc.nameEn)
        val scale = runCatching { ScaleType.valueOf(sc.scale) }.getOrDefault(ScaleType.MAJOR)
        val notes = keyNotes(sc.root, scale, sc.tempo)
        return LiveSong(newId(), if (hebrew) sc.nameHe else sc.nameEn, List(Setlists.MEMORIES) { if (it == 0) r else null }, notes)
    }

    /** "Ahava Rabbah · D · 144 BPM": the song's key and tempo, as a note on the strip (the player can edit it). */
    private fun keyNotes(root: Int, scale: ScaleType, tempo: Int): String {
        val ctx = vm.getApplication<android.app.Application>()
        val res = ctx.resources.getIdentifier("scale_${scale.name}", "string", ctx.packageName)
        val name = if (res != 0) ctx.getString(res) else scale.name.substringAfter("MAQAM_").substringAfter("SHTAYGER_").lowercase().split('_').joinToString(" ") { it.replaceFirstChar(Char::uppercase) }
        return studio.nigun.ui.theme.Names.withArabic(name, studio.nigun.model.Maqamat.forScale(scale)?.nameAr) + " · ${studio.nigun.model.NOTE_NAMES_SHARP[Math.floorMod(root, 12)]} · $tempo BPM"
    }

    fun addSong(song: LiveSong) = editSetlist { it.copy(songs = it.songs + song) }
    fun addSongFromScene(sc: Scene, hebrew: Boolean) = addSong(songFromScene(sc, hebrew))
    /** A song whose first memory is what is set on the Play screen now. */
    fun addSongFromCurrent(name: String) {
        val r = capture(name)
        val p = vm.project.value
        val notes = if (p != null) keyNotes(p.keyRoot, p.scale, r.tempo) else ""
        editSetlist { it.copy(songs = it.songs + LiveSong(newId(), name, List(Setlists.MEMORIES) { i -> if (i == 0) r else null }, notes)) }
    }
    fun renameSong(i: Int, name: String) = editSong(i) { it.copy(name = name) }
    fun setNotes(i: Int, notes: String) = editSong(i) { it.copy(notes = notes) }
    fun setTransition(i: Int, t: SongTransition) = editSong(i) { it.copy(transition = t) }
    fun deleteSong(i: Int) {
        editSetlist { it.copy(songs = it.songs.filterIndexed { k, _ -> k != i }) }
        if (i < data.songIndex) update { it.copy(songIndex = it.songIndex - 1) }
        update { it.copy(songIndex = it.songIndex.coerceIn(0, (songs.size - 1).coerceAtLeast(0))) }
    }
    /** Moves song [from] to [to] (drag); the song playing stays the one playing. */
    fun moveSong(from: Int, to: Int) {
        val list = songs.toMutableList()
        if (from !in list.indices) return
        val t = to.coerceIn(0, list.size - 1)
        if (t == from) return
        val playing = song?.id
        val s = list.removeAt(from); list.add(t, s)
        editSetlist { it.copy(songs = list) }
        val ni = list.indexOfFirst { it.id == playing }
        if (ni >= 0) update { it.copy(songIndex = ni) }
        preloadAround()
    }
    private fun editSong(i: Int, f: (LiveSong) -> LiveSong) = editSetlist { sl -> sl.copy(songs = sl.songs.mapIndexed { k, s -> if (k == i) f(s) else s }) }

    // ------------------------------------------------------------------ registrations
    fun fromScene(sc: Scene, name: String): Registration {
        val scale = runCatching { ScaleType.valueOf(sc.scale) }.getOrDefault(ScaleType.MAJOR)
        val st = StyleLibrary.byId(sc.styleId)
        // the band needs a chord to play over: a chord-following band takes the key's tonic chord (its third from the scale)
        val chord = if (st != null && st.chordFollow) ChordDetector.pack(tonicChord(sc.root, scale)) else null
        return Registration(name, sc.presetId, sc.styleId, 0, sc.tempo, sc.scale, sc.root, sc.quarterTones, sc.chordMode, chord,
            sc.bandDb, sc.drumsDb, sc.melodyDb, sc.space, null)
    }

    private fun tonicChord(root: Int, scale: ScaleType): Chord {
        val iv = scale.intervals
        val type = when { 4 in iv -> ChordType.MAJ; 3 in iv -> ChordType.MIN; else -> ChordType.ROOT }
        return Chord(Math.floorMod(root, 12), type)
    }

    /** What is set now, as a memory. */
    fun capture(name: String): Registration {
        val a = vm.arranger.ui.value
        val p = vm.project.value
        return Registration(name, perform.melodyPresetId, a.styleId.ifEmpty { null }, a.variation, a.tempo.takeIf { it > 0 } ?: (p?.tempo?.toInt() ?: 100),
            (p?.scale ?: ScaleType.MAJOR).name, p?.keyRoot ?: 0, p?.quarterToneOffsets(), a.chordMode.name, a.chord?.let { ChordDetector.pack(it) },
            a.bandVolumeDb, a.drumsVolumeDb, a.melodyVolumeDb, perform.space, perform.keyboardLayout.name)
    }

    /** Stores what is set now into memory [slot] of the current song. */
    fun store(slot: Int, name: String? = null) {
        val i = songIndex
        val s = song ?: return
        val label = name ?: s.memories.getOrNull(slot)?.name?.takeIf { it.isNotBlank() } ?: (Presets.byId(perform.melodyPresetId)?.name(vm.ui.value.hebrew) ?: "${slot + 1}")
        val r = capture(label)
        editSong(i) { it.copy(memories = it.memories.toMutableList().also { m -> while (m.size < Setlists.MEMORIES) m.add(null); m[slot] = r }) }
        memory = slot
    }
    fun renameMemory(slot: Int, name: String) =
        editSong(songIndex) { it.copy(memories = it.memories.mapIndexed { k, m -> if (k == slot && m != null) m.copy(name = name) else m }) }
    fun clearMemory(slot: Int) {
        editSong(songIndex) { it.copy(memories = it.memories.toMutableList().also { m -> if (slot in m.indices) m[slot] = null }) }
        if (memory == slot) memory = null
    }

    /** One tap: memory [slot] of the current song, without stopping the band. */
    fun recall(slot: Int) {
        val r = song?.memories?.getOrNull(slot) ?: return
        memory = slot
        recall(r)
    }

    private fun running() = vm.arranger.ui.value.running == 1

    /**
     * Recalls [r]: at once what changes no rhythm (instrument, balance, hall, chord mode, keyboard), the
     * variation by the band on its next bar line, style, tempo and key just before that bar line (see the
     * class comment). Stopped: everything at once.
     */
    fun recall(r: Registration) {
        perform.ensureReady()
        perform.endTaqsim()
        applyImmediate(r)
        if (!running()) { applyTimed(r, keyNow = true); return }
        val a = vm.arranger.ui.value
        val sameStyle = (r.styleId ?: a.styleId) == a.styleId
        if (sameStyle && r.variation != a.variation) vm.arranger.variation(r.variation)
        arm(Pending(r, targetBar = nextBar(), song = null, how = null, ramp = false, keyNow = !keyDiffers(r)))
    }

    /** What changes no rhythm: sent at once. */
    private fun applyImmediate(r: Registration) {
        if (r.presetId != perform.melodyPresetId) perform.setMelodyPreset(r.presetId)
        vm.arranger.setVolumes(r.bandDb, r.drumsDb, r.melodyDb)
        r.space?.let { perform.chooseSpace(it) }
        r.keyboardLayout?.let { n -> runCatching { KeyboardLayout.valueOf(n) }.getOrNull()?.let { perform.keyboardLayout = it } }
        (runCatching { ChordMode.valueOf(r.chordMode) }.getOrNull() ?: ArrangerControllerImpl.initialChordMode(vm.prefs)).let { vm.arranger.setChordMode(it, remember = false) }
    }

    private fun keyDiffers(r: Registration): Boolean {
        val p = vm.project.value ?: return false
        val scale = runCatching { ScaleType.valueOf(r.scale) }.getOrDefault(ScaleType.MAJOR)
        return p.keyRoot != Math.floorMod(r.root, 12) || p.scale != scale || (r.quarterTones != null && r.quarterTones != p.quarterToneOffsets())
    }

    /** Style, variation, tempo, key and the band's chord (on the bar line, or at once when stopped). */
    private fun applyTimed(r: Registration, keyNow: Boolean) {
        val a = vm.arranger
        val style = r.styleId?.let { StyleLibrary.byId(it) }
        if (style != null && style.id != a.ui.value.styleId) { vm.prefs.performStyle = style.id; a.selectStyle(style.id) }
        if (a.ui.value.variation != r.variation) a.variation(r.variation)
        perform.setTempo(r.tempo)
        val scale = runCatching { ScaleType.valueOf(r.scale) }.getOrDefault(ScaleType.MAJOR)
        val p = vm.project.value
        if (keyNow && p != null && (p.keyRoot != Math.floorMod(r.root, 12) || p.scale != scale)) vm.setKey(r.root, scale)
        r.quarterTones?.let { o -> vm.edit { it.withQuarterToneOffsets(o) } }
        val st = impl()?.style
        if (st != null && !st.chordFollow && a.ui.value.chordMode == ChordMode.OFF) impl()?.setBandChord(Chord(Math.floorMod(r.root, 12), ChordType.ROOT))
        else r.chord?.let { ChordDetector.unpack(it) }?.let { a.padChord(it) }
    }

    // ------------------------------------------------------------------ songs and transitions
    private data class Pending(
        val r: Registration,
        /** the bar line it lands on */
        val targetBar: Int,
        /** the song it opens (null: a memory recall) */
        val song: Int?,
        val how: SongTransition?,
        /** ramp the tempo beat by beat up to the bar line */
        val ramp: Boolean,
        /** the key goes with the style (a recall, or a transition that does not modulate) */
        val keyNow: Boolean,
    )
    private var pending: Pending? = null
    /** the next song waits for the old one's ending to finish (Ending -> Intro) */
    private var afterEnding: Pending? = null
    private var lastBeatKey = -1
    private var beatSeenAt = 0L

    private fun beatsPerBar() = impl()?.style?.beatsPerBar?.takeIf { it > 0 } ?: 4

    /** the bar line the band can still reach with room (a beat or more ahead) */
    private fun nextBar(): Int {
        impl()?.refreshState()
        val a = vm.arranger.ui.value
        return a.bar + if (a.beat >= beatsPerBar() - 1) 2 else 1
    }

    private fun arm(p: Pending) {
        pending = p
        lastBeatKey = -1
    }

    fun next() = goTo(songIndex + 1)
    fun previous() = goTo(songIndex - 1)

    /**
     * To song [i] of the setlist. With the band playing, it never stops: a drone bridge into the new
     * maqam (ModulationBridge, PerformController.modulate) when the key or maqam changes, else a fill
     * with the tempo ramping to the new song's; or, if the song asks for it, the old ending and the new
     * intro the moment it ends. The new song's sounds are loaded already (preloaded one song ahead).
     * A second press while a transition waits takes it at once.
     */
    fun goTo(i: Int) {
        val target = songs.getOrNull(i) ?: return
        if (goingTo == i) { pending?.let { applyPending(it) }; return }
        val r = target.opening
        if (r == null || !running()) {
            cancelPending()
            update { it.copy(songIndex = i) }
            memory = target.memories.indexOfFirst { it != null }.takeIf { it >= 0 }
            if (r != null) { perform.ensureReady(); perform.endTaqsim(); applyImmediate(r); applyTimed(r, keyNow = true) }
            log += "song ${i + 1} (stopped)"
            preloadAround()
            return
        }
        preload(r)
        cancelPending()
        goingTo = i
        val how = when (target.transition) {
            SongTransition.AUTO -> SongTransition.AUTO
            else -> target.transition
        }
        goingHow = how
        if (how == SongTransition.ENDING_INTRO) {
            afterEnding = Pending(r, 0, i, how, ramp = false, keyNow = true)
            perform.stop(ending = true)
            return
        }
        val bar = nextBar()
        // AUTO: the key or maqam changes -> the drone bridge into it (the band keeps playing over it)
        val scale = runCatching { ScaleType.valueOf(r.scale) }.getOrDefault(ScaleType.MAJOR)
        val modulates = how == SongTransition.AUTO && keyDiffers(r) && TakhtMaqam.forScale(scale) != null
        if (modulates) {
            TakhtMaqam.forScale(scale)?.let { m -> perform.modulate(m.id, r.root) }
            vm.arranger.fill()
        } else vm.arranger.fill()
        arm(Pending(r, bar, i, if (modulates) SongTransition.AUTO else SongTransition.FILL, ramp = true, keyNow = !modulates))
        log += "song ${i + 1}: ${if (modulates) "bridge" else "fill"} to bar $bar"
    }

    private fun cancelPending() { pending = null; afterEnding = null; goingTo = null; goingHow = null }

    private fun applyPending(p: Pending) {
        pending = null
        // a new song: its instrument, balance and hall with its style, on the same bar line
        if (p.song != null) applyImmediate(p.r)
        applyTimed(p.r, p.keyNow)
        if (p.song != null) arrive(p.song)
    }

    private fun arrive(i: Int) {
        update { it.copy(songIndex = i) }
        memory = songs.getOrNull(i)?.memories?.indexOfFirst { it != null }?.takeIf { it >= 0 }
        goingTo = null; goingHow = null
        preloadAround()
    }

    /** Every frame (and in tests after each rendered block): the band's position, the transitions due. */
    fun tick() {
        val im = impl() ?: return
        im.refreshState()
        val a = vm.arranger.ui.value
        afterEnding?.let { p ->
            // the ending finished: the next song's intro now (its sounds are loaded; the hall's tail still rings)
            if (a.running == 0) {
                afterEnding = null
                applyImmediate(p.r)
                applyTimed(p.r, keyNow = true)
                vm.arranger.start(intro = true)
                log += "song ${p.song!! + 1}: ending -> intro"
                arrive(p.song)
            }
            return
        }
        val p = pending ?: return
        if (a.running != 1) { applyPending(p); return }
        val now = clock()
        val beats = beatsPerBar()
        val key = a.bar * 64 + a.beat
        if (key != lastBeatKey) { lastBeatKey = key; beatSeenAt = now }
        // past the bar line already (a slow frame): now
        if (a.bar >= p.targetBar) { applyPending(p); return }
        val beatMs = 60000.0 / a.tempo.coerceAtLeast(30)
        // the tempo ramps beat by beat to the new song's over the beats left (each new beat one step)
        if (p.ramp && p.r.tempo != a.tempo && now == beatSeenAt) {
            val left = (p.targetBar * beats - (a.bar * beats + a.beat)).coerceAtLeast(1)
            val t = Math.round(a.tempo + (p.r.tempo - a.tempo).toFloat() / left)
            if (t != a.tempo) perform.setTempo(t)
        }
        if (a.bar == p.targetBar - 1 && a.beat == beats - 1 && now - beatSeenAt >= beatMs - LEAD_MS) applyPending(p)
    }

    // ------------------------------------------------------------------ preloading (nothing silent on its first note)
    fun packs(r: Registration): Set<Int> {
        val out = HashSet<Int>()
        Presets.byId(r.presetId)?.params?.get(TrackParam.SMP_SET)?.toInt()?.takeIf { it > 0 }?.let { out += it }
        StyleLibrary.byId(r.styleId)?.parts?.forEach { part -> Presets.byId(part.presetId)?.params?.get(TrackParam.SMP_SET)?.toInt()?.takeIf { it > 0 }?.let { out += it } }
        return out
    }
    private fun preload(r: Registration) { runCatching { vm.audio.preload(packs(r).toList()) } }
    /** The current song's sounds and the next song's, every memory. */
    fun preloadAround() {
        for (s in listOfNotNull(song, nextSong)) for (r in s.memories) if (r != null) preload(r)
    }

    // ------------------------------------------------------------------ hardware keys
    /** A page turner (Page Down / arrows / media next) or, if chosen, the volume keys: next / previous song. */
    fun handleKey(e: KeyEvent): Boolean {
        val next = when (e.keyCode) {
            KeyEvent.KEYCODE_PAGE_DOWN, KeyEvent.KEYCODE_DPAD_RIGHT, KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_MEDIA_NEXT, KeyEvent.KEYCODE_SPACE -> true
            KeyEvent.KEYCODE_PAGE_UP, KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_MEDIA_PREVIOUS -> false
            KeyEvent.KEYCODE_VOLUME_UP -> if (volumeKeysTurn) true else return false
            KeyEvent.KEYCODE_VOLUME_DOWN -> if (volumeKeysTurn) false else return false
            else -> return false
        }
        if (e.action == KeyEvent.ACTION_DOWN && e.repeatCount == 0) { if (next) next() else previous() }
        return true
    }

    companion object {
        /** how long before the bar line a style/tempo change is sent (one frame and one audio block, with room) */
        const val LEAD_MS = 45.0
    }
}

