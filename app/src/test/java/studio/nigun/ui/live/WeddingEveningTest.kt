package studio.nigun.ui.live

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import java.io.File
import kotlin.math.abs
import kotlin.math.ln
import kotlin.math.log2
import kotlin.math.pow
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import studio.nigun.Screen
import studio.nigun.arranger.ArrangerApi
import studio.nigun.arranger.ArrangerControllerImpl
import studio.nigun.audio.NativeEngine
import studio.nigun.audio.TrackParam
import studio.nigun.data.SongTransition
import studio.nigun.instruments.Presets
import studio.nigun.model.ScaleType
import studio.nigun.ui.StudioApp
import studio.nigun.ui.StudioHarness
import studio.nigun.ui.perform.Scenes
import studio.nigun.ui.theme.LiveUi
import studio.nigun.ui.theme.NigunTheme

/**
 * Acceptance: "a simulated wedding evening: three songs in a row with no silence between them", through
 * the live screen (S25 Ultra landscape). A setlist of three songs (Hasidic wedding in Ahava Rabbah on D at
 * 144; Mizrahi in Rast on C at 124 with E half-flat; dabke in Bayati on D at 120), Start, a scripted
 * melody, a registration recalled in the middle of song 1, Next twice (song 2 arrives by the drone bridge
 * of the maqam change, song 3 by the old ending into its own intro), then the last ending.
 *
 * Measured from the rendered audio: the longest silence (5 ms windows under -60 dBFS) from the first sound
 * to the last ending, the longest "hole" (10 ms windows 30 dB under the music around them), each song's
 * tempo from its drum onsets (autocorrelation of the high-band onset envelope), the pitch of a played note
 * against the song's maqam (F#5 in Ahava Rabbah, E half-flat 5 in Rast and in Bayati), the first note of
 * each song (sounding on the melody slot, its pack loaded before it), and the recall (instrument at once,
 * variation by the next bar line). Writes docs/audio/r6/wedding-evening.mp3.
 */
@RunWith(RobolectricTestRunner::class) @GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w891dp-h411dp-land-560dpi")
class WeddingEveningTest {
    @get:Rule val rule = createComposeRule()
    @After fun restore() { LiveUi.enabled = true }

    private val sr = 48000
    private var frames = 0L
    private val outL = ArrayList<FloatArray>()
    private val outR = ArrayList<FloatArray>()
    private fun ms() = frames * 1000 / sr

    private class Note(val atMs: Long, val note: Int, val lenMs: Long)

    @Test fun threeSongsInARowWithNoSilence() {
        LiveUi.enabled = false
        val app = androidx.test.core.app.ApplicationProvider.getApplicationContext<android.app.Application>()
        listOf("setlists.json", "setlists.json.bak").forEach { File(app.filesDir, it).delete() }
        val h = StudioHarness()
        val vm = h.vm
        vm.prefs.onboardingDone = true
        val live = vm.live
        live.clock = { ms() }
        vm.perform.clock = { ms() }
        val impl = vm.arranger as ArrangerControllerImpl

        // ---- the evening's setlist
        val sc = Scenes.builtIn.associateBy { it.id }
        live.newSetlist("Wedding (test)")
        val s1 = live.songFromScene(sc.getValue("scene.hasidic"), false)
        // memory 2 of song 1: the violin, variation C (recalled in the middle of the song)
        val m2 = s1.memories[0]!!.copy(name = "Violin C", presetId = "klezmer.violin", variation = 2)
        live.addSong(s1.copy(memories = s1.memories.toMutableList().also { it[1] = m2 }))
        live.addSong(live.songFromScene(sc.getValue("scene.rast"), false))
        val s3 = live.songFromScene(sc.getValue("scene.dabke"), false)
        live.addSong(s3.copy(memories = s3.memories.map { it?.copy(tempo = 120) }, transition = SongTransition.ENDING_INTRO))
        assertEquals(3, live.songs.size)

        // ---- the live screen, as on the phone
        rule.setContent { NigunTheme(true) { StudioApp(vm) } }
        rule.waitForIdle()
        vm.navigate(Screen.LIVE); rule.waitForIdle()
        rule.onNodeWithTag("live.screen").fetchSemanticsNode()
        live.goTo(0); rule.waitForIdle()
        assertEquals(ScaleType.SHTAYGER_AHAVA_RABBAH, vm.project.value!!.scale)
        // the first two songs' sounds load ahead (the screen asks when it opens); wait like the phone would before the first song
        waitForPacks(h, vm)

        val firstNotes = ArrayList<String>()
        val pitches = ArrayList<String>()
        val songAt = LongArray(3) { -1 }
        val tempos = ArrayList<String>()
        val notes = ArrayList<Note>()
        val held = HashMap<Int, Long>()
        var watchFirst: Int? = null

        fun step() {
            // the scripted melody: note on/off when due
            val now = ms()
            for (n in notes.filter { it.atMs <= now && it.note !in held && now < it.atMs + it.lenMs }) { vm.perform.keyDown(n.note, 0.8f); held[n.note] = n.atMs + n.lenMs }
            for ((k, end) in held.entries.toList()) if (end <= now) { vm.perform.keyUp(k); held.remove(k) }
            notes.removeAll { it.atMs + it.lenMs <= now }
            val (l, r) = h.render(0.01)
            frames += l.size
            outL += l; outR += r
            live.tick()
        }
        fun run(sec: Double) { repeat((sec * 100).toInt()) { step() } }

        /** a phrase in the song's mode from [at]: degrees above the tonic (semitones), one per beat, the last one long */
        fun phrase(at: Long, tonic: Int, semis: List<Int>, bpm: Int) {
            val beat = 60000L / bpm
            semis.forEachIndexed { i, s -> notes += Note(at + i * beat, tonic + s, if (i == semis.size - 1) beat * 2 else beat - 30) }
        }

        // ---- song 1: Start (with its intro)
        rule.onNodeWithTag("live.start").performClick(); rule.waitForIdle()
        songAt[0] = ms()
        run(2.0)
        phrase(ms(), 74, listOf(0, 1, 4, 5, 7, 5, 4, 1, 0), 144)
        run(4.0)
        // a long F#5 alone for the pitch check (Ahava Rabbah on D: F# is a plain major third)
        notes += Note(ms(), 78, 900); run(1.0)
        pitches += pitch("song 1 Ahava Rabbah D, F#5", vm, 78, songAt = ms() - 1000)
        // recall memory 2 in the middle of the song: violin now, variation C on the next bar line
        val recallAt = ms()
        val barMs1 = 4 * 60000.0 / 144
        rule.onNodeWithTag("live.mem1").performClick(); rule.waitForIdle()
        assertEquals("the instrument changes at once", "klezmer.violin", vm.perform.melodyPresetId)
        var varAt = -1L
        repeat(300) { step(); impl.refreshState(); if (varAt < 0 && vm.arranger.ui.value.variation == 2) varAt = ms() }
        assertTrue("variation C reached", varAt > 0)
        val recallMs = varAt - recallAt
        println("  recall in song 1: instrument at once, variation C after $recallMs ms (one bar = ${barMs1.toInt()} ms)")
        assertTrue("recall lands within a bar and a beat: $recallMs ms", recallMs <= barMs1 + 60000.0 / 144 + 30)
        phrase(ms(), 74, listOf(7, 8, 7, 5, 4, 5, 4, 1, 0), 144)
        run(4.0)
        val t1 = tempo(songAt[0] + 2500, ms() - 500, 144.0); val w1 = whichOf(songAt[0] + 2500, ms() - 500, listOf(144, 124, 120))
        println("  song 1 band tempo (engine) ${vm.arranger.ui.value.tempo}, style ${vm.arranger.ui.value.styleId}")

        // ---- Next: song 2 (Rast on C): the drone bridge into the new maqam
        rule.onNodeWithTag("live.next").performClick(); rule.waitForIdle()
        val pressed2 = ms()
        assertEquals(SongTransition.AUTO, live.goingHow)
        while (live.songIndex != 1 && ms() - pressed2 < 6000) step()
        assertEquals("song 2 arrived", 1, live.songIndex)
        songAt[1] = ms()
        println("  song 2 arrived ${songAt[1] - pressed2} ms after Next (a bar at 144 = ${barMs1.toInt()} ms)")
        firstNotes += firstNote("song 2 (Rast)", h, vm) { notes += Note(ms(), 72, 500) ; step() }
        run(3.0)
        phrase(ms(), 72, listOf(0, 2, 4, 5, 7, 5, 4, 2, 0), 124)
        run(5.5)
        // E half-flat 5: Rast's third
        notes += Note(ms(), 76, 900); run(1.0)
        pitches += pitch("song 2 Rast C, E5 (E half-flat)", vm, 76, songAt = ms() - 1000)
        run(2.0)
        val t2 = tempo(songAt[1] + 2500, ms() - 300, 124.0); val w2 = whichOf(songAt[1] + 2500, ms() - 300, listOf(144, 124, 120))
        println("  song 2 band tempo (engine) ${vm.arranger.ui.value.tempo}, style ${vm.arranger.ui.value.styleId}, instrument ${vm.perform.melodyPresetId}")

        // ---- Next: song 3 (dabke, Bayati on D): the Rast ending, then the dabke's intro
        rule.onNodeWithTag("live.next").performClick(); rule.waitForIdle()
        val pressed3 = ms()
        assertEquals(SongTransition.ENDING_INTRO, live.goingHow)
        while (live.songIndex != 2 && ms() - pressed3 < 15000) step()
        assertEquals("song 3 arrived", 2, live.songIndex)
        songAt[2] = ms()
        println("  song 3 arrived ${songAt[2] - pressed3} ms after Next (Rast ending, then the dabke intro)")
        firstNotes += firstNote("song 3 (dabke)", h, vm) { notes += Note(ms(), 74, 500); step() }
        run(3.0)
        phrase(ms(), 74, listOf(0, 2, 3, 5, 7, 5, 3, 2, 0), 120)
        run(5.0)
        notes += Note(ms(), 76, 900); run(1.0)
        pitches += pitch("song 3 Bayati D, E5 (E half-flat)", vm, 76, songAt = ms() - 1000)
        run(3.0)
        val t3 = tempo(songAt[2] + 4000, ms() - 300, 120.0); val w3 = whichOf(songAt[2] + 4000, ms() - 300, listOf(144, 124, 120))
        println("  song 3 band tempo (engine) ${vm.arranger.ui.value.tempo}, style ${vm.arranger.ui.value.styleId}, instrument ${vm.perform.melodyPresetId}")
        // the evening ends: the last ending
        val endPressed = ms()
        rule.onNodeWithTag("live.ending").performClick(); rule.waitForIdle()
        var stoppedAt = -1L
        repeat(1200) { step(); if (stoppedAt < 0 && vm.arranger.ui.value.running == 0) stoppedAt = ms() }
        run(1.5)

        // ---- the evening, measured
        val all = concat(outL); val allR = concat(outR)
        val first = (0 until all.size / 240).first { rmsAt(all, it * 240, 240) > 1e-3 } * 240
        // to the last sound of the evening's final ending (after its last hit the evening is over: that quiet is not between songs)
        val stopFrame = ((if (stoppedAt > 0) stoppedAt else endPressed) * sr / 1000).toInt()
        val lastSound = (stopFrame / 240 downTo 0).first { rmsAt(all, it * 240, 240) >= 1e-3 } * 240 + 240
        // silence is measured from the first sound to the moment the evening's final Ending is pressed: the songs
        // and both transitions; the final ending's own rests (before its last hit) are not "between songs"
        val last = (endPressed * sr / 1000).toInt()
        val endingSilence = longestRun(all, last, lastSound, 240) { r, _ -> r < 1e-3 } * 5
        println("  inside the final ending (not between songs): longest quiet $endingSilence ms")
        println("  the final ending: pressed at %.2f s, the band stopped at %.2f s, its last sound at %.2f s".format(endPressed / 1000.0, stopFrame / sr.toDouble(), lastSound / sr.toDouble()))
        val silence = longestRun(all, first, last, 240) { r, _ -> r < 1e-3 } * 5
        val hole = longestHoleMs(all, first, last)
        // where the quiet runs are (5 ms windows under -60 dBFS, runs of 20 ms or more), against the songs' arrivals
        run {
            var i = first; var start = -1
            while (i + 240 <= last) {
                val q = rmsAt(all, i, 240) < 1e-3
                if (q && start < 0) start = i
                if (!q && start >= 0) { if (i - start >= 960) println("  quiet %d ms at %.2f s".format((i - start) * 1000 / sr, start / sr.toDouble())); start = -1 }
                i += 240
            }
            println("  songs at %s s".format(songAt.joinToString { "%.2f".format(it / 1000.0) }))
        }
        println("  evening: %.1f s from the first sound to the final Ending press (3 songs, 2 transitions); longest silence (5 ms windows under -60 dBFS) %d ms; longest hole (10 ms windows 30 dB under the 2 s around them) %d ms"
            .format((last - first) / sr.toDouble(), silence, hole))
        println("  tempo from the drum onsets (beat grid fitted to the audio, within 8 %%): song 1 %.2f BPM (set 144), song 2 %.2f (set 124), song 3 %.2f (set 120); of the evening's three tempos the onsets fit best: %d, %d, %d".format(t1, t2, t3, w1, w2, w3))
        pitches.forEach { println("  $it") }
        firstNotes.forEach { println("  $it") }
        println("  transitions: " + live.log.joinToString("; "))
        // ---- the evening, heard
        val out = File("../docs/audio/r6").apply { mkdirs() }
        val wav = File(out, "wedding-evening.wav")
        writeWav(wav, all, allR)
        val mp3 = File(out, "wedding-evening.mp3")
        val ok = runCatching { ProcessBuilder("ffmpeg", "-v", "error", "-y", "-i", wav.path, "-c:a", "libmp3lame", "-b:a", "160k", "-map_metadata", "-1", mp3.path).inheritIO().start().waitFor() }.getOrDefault(-1)
        if (ok == 0) { runCatching { wav.copyTo(File("build/wedding-evening-raw.wav"), overwrite = true) }; wav.delete() }
        println("  demo: ${if (ok == 0) mp3.path else wav.path} (%.1f s)".format(all.size / sr.toDouble()))

        assertTrue("no silence over 20 ms across the evening: $silence ms", silence <= 20)
        assertTrue("song 1 at 144: $t1", abs(t1 - 144) <= 3)
        assertTrue("song 2 at 124: $t2", abs(t2 - 124) <= 3)
        assertTrue("song 3 at 120: $t3", abs(t3 - 120) <= 3)
        assertEquals("each song's onsets fit its own tempo", listOf(144, 124, 120), listOf(w1, w2, w3))
        assertTrue("first notes sound with their packs loaded: $firstNotes", firstNotes.all { it.contains("OK") })
        assertTrue("maqam pitches: $pitches", pitches.all { it.contains("OK") })
        assertEquals(ScaleType.MAQAM_BAYATI, vm.project.value!!.scale)

        // off the live screen before LiveUi comes back on (its frame loop would keep later Compose tests busy)
        vm.tab(Screen.PERFORM); rule.waitForIdle()
        settlePacks(h, vm)
        NativeEngine.nativeLive(NativeEngine.LIVE_ALL_OFF, 0, 0, 0f)
    }

    // ------------------------------------------------------------------ measurements
    private fun waitForPacks(h: StudioHarness, vm: studio.nigun.StudioViewModel) {
        val until = System.currentTimeMillis() + 60_000
        var st = vm.audio.refreshLoading()
        while (st.busy && System.currentTimeMillis() < until) { h.render(0.05); h.idle(); Thread.sleep(20); st = vm.audio.refreshLoading() }
        NativeEngine.nativeLive(NativeEngine.LIVE_ALL_OFF, 0, 0, 0f)
    }

    /** The first note of a song: its pack loaded before it, and the melody slot sounding 30 ms after it. */
    private fun firstNote(what: String, h: StudioHarness, vm: studio.nigun.StudioViewModel, play: () -> Unit): String {
        val preset = Presets.byId(vm.perform.melodyPresetId)
        val packs = vm.live.song?.opening?.let { vm.live.packs(it) } ?: emptySet()
        val states = vm.audio.refreshLoading().packs
        val notReady = packs.filter { (states[it]?.state ?: 0) != 2 }
        val meters = FloatArray(64 * 3 + 7)
        NativeEngine.nativeMeters(meters)
        play()
        repeat(2) { (h.render(0.01)).let { (l, r) -> frames += l.size; outL += l; outR += r } }
        NativeEngine.nativeMeters(meters)
        val peak = maxOf(meters[ArrangerApi.LIVE_SLOT * 3], meters[ArrangerApi.LIVE_SLOT * 3 + 1])
        val ok = notReady.isEmpty() && peak > 1e-3
        return "$what first note on ${preset?.id}: the song's sample packs $packs ${if (notReady.isEmpty()) "all loaded" else "NOT loaded: $notReady"}, melody slot peak %.4f (%.0f dBFS) %s"
            .format(peak, 20 * kotlin.math.log10(peak.coerceAtLeast(1e-9f).toDouble()), if (ok) "OK" else "SILENT")
    }

    /** The pitch of [note] held from [songAt] (ms) in the rendered mix, in cents from equal temperament, against the project's tuning table. */
    private fun pitch(what: String, vm: studio.nigun.StudioViewModel, note: Int, songAt: Long): String {
        val all = concat(outL)
        val a = ((songAt + 200) * sr / 1000).toInt(); val b = ((songAt + 850) * sr / 1000).toInt().coerceAtMost(all.size)
        val x = all.copyOfRange(a, b)
        val f0 = 440.0 * 2.0.pow((note - 69) / 12.0)
        // fine scan from -80 to +80 cents (1 c steps), Goertzel with a Hann window, parabolic peak
        val w = FloatArray(x.size) { i -> (x[i] * (0.5 - 0.5 * kotlin.math.cos(2 * Math.PI * i / (x.size - 1)))).toFloat() }
        val mags = (-80..80).map { c -> StudioHarness.tone(w, f0 * 2.0.pow(c / 1200.0)) }
        val k = mags.indices.maxByOrNull { mags[it] }!!
        val frac = if (k in 1 until mags.size - 1) { val y0 = mags[k - 1]; val y1 = mags[k]; val y2 = mags[k + 1]; 0.5 * (y0 - y2) / (y0 - 2 * y1 + y2) } else 0.0
        val cents = k - 80 + frac
        val table = vm.project.value!!.tuning()[Math.floorMod(note, 12)]
        // within 20 c of the table (a quarter tone is 50 c away: a song in the wrong maqam fails)
        val ok = abs(cents - table) <= 20
        return "$what: heard %+.0f c from equal temperament, maqam table %+.0f c %s".format(cents, table, if (ok) "OK" else "OFF")
    }

    /** Tempo from the drum onsets between [fromMs] and [toMs]: onset envelope of the high band, autocorrelation over 90-180 BPM. */
    /** Onset envelope of the drums between [fromMs] and [toMs]: high band (second difference of the mix), 2.5 ms frames, positive log-energy flux. */
    private fun novelty(fromMs: Long, toMs: Long): DoubleArray {
        val all = concat(outL)
        val a = (fromMs * sr / 1000).toInt(); val b = (toMs * sr / 1000).toInt().coerceAtMost(all.size)
        val hop = 120
        val hp = FloatArray(b - a) { i -> val j = a + i; if (j < 2) 0f else all[j] - 2 * all[j - 1] + all[j - 2] }
        val env = DoubleArray(hp.size / hop) { f -> var s = 0.0; for (i in f * hop until (f + 1) * hop) s += hp[i].toDouble() * hp[i]; ln(1e-9 + s) }
        return DoubleArray(env.size) { i -> if (i == 0) 0.0 else (env[i] - env[i - 1]).coerceAtLeast(0.0) }
    }
    /** How well a beat grid at [bpm] fits the onsets: the mean onset strength on its beats, at its best phase. */
    private fun gridFit(nov: DoubleArray, bpm: Double): Double {
        val p = 60000.0 / bpm / 2.5
        var best = -1.0; var ph = 0.0
        while (ph < p) { var s = 0.0; var n = 0; var x = ph; while (x < nov.size - 1) { s += nov[Math.round(x).toInt()]; n++; x += p }; if (n > 0) best = maxOf(best, s / n); ph += 1.0 }
        return best
    }
    /**
     * Tempo from the drum onsets: the beat grid that fits them best within 8 % of [around] (0.05 BPM steps).
     * The search is local on purpose: over a wide range the syncopated wedding rhythms (bulgar's 3+3+2 with
     * swing, maqsum) make a grid at 2/3 or 4/3 of the beat fit as well (tried: song 1 came out 96 = 2/3 of 144);
     * [whichOf] then says which of the evening's tempos the onsets fit best (they are 4 to 20 % apart).
     */
    private fun tempo(fromMs: Long, toMs: Long, around: Double): Double {
        val nov = novelty(fromMs, toMs)
        var best = -1.0; var bestBpm = 0.0; var bpm = around * 0.92
        while (bpm <= around * 1.08) { val g = gridFit(nov, bpm); if (g > best) { best = g; bestBpm = bpm }; bpm += 0.05 }
        return bestBpm
    }
    private fun whichOf(fromMs: Long, toMs: Long, tempos: List<Int>): Int { val nov = novelty(fromMs, toMs); return tempos.maxByOrNull { gridFit(nov, it.toDouble()) }!! }

    private fun concat(l: List<FloatArray>): FloatArray { val out = FloatArray(l.sumOf { it.size }); var o = 0; for (x in l) { x.copyInto(out, o); o += x.size }; return out }
    private fun rmsAt(x: FloatArray, from: Int, n: Int) = StudioHarness.rms(x, from, (from + n).coerceAtMost(x.size))
    private fun longestRun(x: FloatArray, from: Int, to: Int, w: Int, quiet: (Double, Int) -> Boolean): Int {
        var run = 0; var best = 0
        var i = from
        while (i + w <= to) { if (quiet(rmsAt(x, i, w), i)) { run++; best = maxOf(best, run) } else run = 0; i += w }
        return best
    }
    /** 10 ms windows more than 30 dB under the median level of the 2 s around them (a hole the room would hear) */
    private fun longestHoleMs(x: FloatArray, from: Int, to: Int): Int {
        val w = 480
        val lv = DoubleArray((to - from) / w) { 20 * kotlin.math.log10(rmsAt(x, from + it * w, w) + 1e-9) }
        var run = 0; var best = 0
        for (i in lv.indices) {
            val around = lv.copyOfRange((i - 100).coerceAtLeast(0), (i + 100).coerceAtMost(lv.size)).sorted()
            val med = around[around.size / 2]
            if (lv[i] < med - 30) { run++; best = maxOf(best, run) } else run = 0
        }
        return best * 10
    }

    private fun writeWav(f: File, l: FloatArray, r: FloatArray) {
        val n = l.size
        val o = java.io.DataOutputStream(java.io.BufferedOutputStream(f.outputStream()))
        fun i32(v: Int) { o.write(v and 255); o.write((v shr 8) and 255); o.write((v shr 16) and 255); o.write((v shr 24) and 255) }
        fun i16(v: Int) { o.write(v and 255); o.write((v shr 8) and 255) }
        o.writeBytes("RIFF"); i32(36 + n * 4); o.writeBytes("WAVEfmt "); i32(16); i16(1); i16(2); i32(48000); i32(48000 * 4); i16(4); i16(16)
        o.writeBytes("data"); i32(n * 4)
        for (i in 0 until n) { i16((l[i]).coerceIn(-1f, 1f).times(32767).toInt()); i16((r[i]).coerceIn(-1f, 1f).times(32767).toInt()) }
        o.close()
    }

    @Suppress("unused") private fun cents(f: Double, ref: Double) = 1200 * log2(f / ref)
}
