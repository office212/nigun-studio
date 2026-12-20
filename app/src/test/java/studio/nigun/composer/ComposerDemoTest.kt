package studio.nigun.composer

import java.io.File
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import studio.nigun.audio.NativeEngine
import studio.nigun.buildTradition
import studio.nigun.insertContinuation
import studio.nigun.instruments.Presets
import studio.nigun.model.Clip
import studio.nigun.model.ClipKind
import studio.nigun.model.Note
import studio.nigun.model.PPQ
import studio.nigun.model.Project
import studio.nigun.model.ProjectFactory
import studio.nigun.model.ScaleType
import studio.nigun.model.SnapshotEncoder
import studio.nigun.model.newId
import studio.nigun.ui.StudioHarness

/**
 * Round 6 composer demos, rendered by the app's own engine from projects the app builds (the same
 * path as "write it as a new song" on the Compose screen, and "continue my phrase" in the piano roll):
 * docs/audio/r6/composer-*.mp3. Same code and seed, same file.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ComposerDemoTest {
    @After fun restoreLiveUi() { studio.nigun.ui.theme.LiveUi.enabled = true }
    private val out = File("../docs/audio/r6").apply { mkdirs() }

    /** renders [p], which must be the open project (its tempo and tuning are in the engine, as for Export) */
    private fun render(h: StudioHarness, p: Project, name: String): Pair<Double, FloatArray> {
        h.idle(); h.vm.audio.flush()
        assertEquals("the open project", h.project.id, p.id)
        val wav = File(h.app.cacheDir, "$name.wav")
        val frames = NativeEngine.nativeRenderWav(SnapshotEncoder.encode(p), wav.path, 0, p.contentEnd(), -1, true, 2.0f, 16)
        assertTrue("$name rendered", frames > 0)
        val bytes = wav.readBytes()
        var data = 44
        for (i in 12 until bytes.size - 8) if (bytes[i] == 'd'.code.toByte() && bytes[i + 1] == 'a'.code.toByte() && bytes[i + 2] == 't'.code.toByte() && bytes[i + 3] == 'a'.code.toByte()) { data = i + 8; break }
        val n = (bytes.size - data) / 4
        val left = FloatArray(n) { i -> ((bytes[data + i * 4].toInt() and 0xFF) or (bytes[data + i * 4 + 1].toInt() shl 8)).toShort() / 32768f }
        val mp3 = File(out, "$name.mp3")
        val ok = runCatching {
            ProcessBuilder("ffmpeg", "-v", "error", "-y", "-i", wav.path, "-c:a", "libmp3lame", "-b:a", "128k", "-map_metadata", "-1", mp3.path)
                .redirectErrorStream(true).start().waitFor()
        }.getOrDefault(-1)
        if (ok != 0) wav.copyTo(File(out, "$name.wav"), overwrite = true)
        println("  $name: %.1f s -> %s".format(frames / 48000.0, if (ok == 0) mp3.path else "WAV (no ffmpeg)"))
        return frames / 48000.0 to left
    }

    private fun rms(x: FloatArray, a: Int = 0, b: Int = x.size): Double { var s = 0.0; for (i in a until minOf(b, x.size)) s += x[i] * x[i].toDouble(); return kotlin.math.sqrt(s / maxOf(1, minOf(b, x.size) - a)) }

    @Test fun formsAsSongs() {
        studio.nigun.ui.theme.LiveUi.enabled = false
        val h = StudioHarness()
        val demos = listOf(
            "composer-taqsim-bayati" to TraditionSpec(ComposerForm.TAQSIM, "bayati", seed = 1, modulations = 2),
            "composer-longa" to TraditionSpec(ComposerForm.LONGA, "nahawand", seed = 2),
            "composer-samai" to TraditionSpec(ComposerForm.SAMAI, "bayati", seed = 3),
            "composer-freylekhs" to TraditionSpec(ComposerForm.FREYLEKHS, scale = ScaleType.SHTAYGER_AHAVA_RABBAH, seed = 1),
            "composer-slow-nigun" to TraditionSpec(ComposerForm.SLOW_NIGUN, scale = ScaleType.SHTAYGER_AHAVA_RABBAH, seed = 2),
        )
        for ((name, spec) in demos) {
            val pc = Tradition.piece(spec)
            // the Compose screen's "write it as a new song": a new project, opened in the studio
            h.vm.setHebrew(false)
            assertTrue(h.vm.buildTradition(spec) != null); h.idle()
            val p = h.project
            assertEquals(pc.tempo.toFloat(), p.tempo)
            // the melody in the project is the piece, note for note; the band (or the drone) is there too
            val melody = p.tracks.last()
            assertEquals("$name: the melody is the piece", pc.notes, melody.clips.single().notes)
            assertTrue("$name: band/drone tracks", p.tracks.size >= 2 && p.tracks.dropLast(1).all { t -> t.clips.any { it.notes.isNotEmpty() } })
            if (!spec.form.jewish) assertTrue("$name: tuned in the maqam", p.tuning().any { kotlin.math.abs(it) > 40f } || spec.maqamId == "nahawand")
            val (sec, audio) = render(h, p, name)
            val expect = p.ticksToSeconds(p.contentEnd()) + 2.0
            assertEquals("$name: rendered at the song's tempo", expect, sec, 0.6)
            val r = rms(audio)
            println("    ${p.tracks.joinToString { "${it.name}:${it.clips.sumOf { c -> c.notes.size }}" }}; ${p.timeSigNum}/${p.timeSigDen} @ ${p.tempo} BPM; rms %.3f".format(r))
            assertTrue("$name sounds", r > 0.01 && sec > 20)
        }
    }

    @Test fun continueMyPhrase() {
        studio.nigun.ui.theme.LiveUi.enabled = false
        val h = StudioHarness()
        val e = PPQ / 2L
        val bar = PPQ * 4L
        // the player's phrase in Bayati on D (a common opening), twice: once per continuation
        val phrase = listOf(62 to 1, 64 to 1, 65 to 2, 67 to 1, 65 to 1, 64 to 1, 65 to 1, 67 to 2, 69 to 2, 67 to 4)
        var t = 0L
        val notes = phrase.map { (p, d) -> Note(p, t, d * e - 30, 0.72f).also { t += d * e } }
        h.vm.edit { cur ->
            var p = cur.copy(tracks = emptyList(), scale = ScaleType.MAQAM_BAYATI, keyRoot = 2, tempo = 92f, timeSigNum = 4, timeSigDen = 4, customCents = null, chordTrack = studio.nigun.model.ChordTrack())
            val (withT, tr) = ProjectFactory.addTrack(p, Presets.byId("violin.arabic.tarab")!!, false)
            p = withT.updateTrack(tr!!.id) { it.copy(name = "My phrase", clips = listOf(
                Clip(newId(), ClipKind.MIDI, 0, 2 * bar, name = "phrase", notes = notes),
                Clip(newId(), ClipKind.MIDI, 5 * bar, 2 * bar, name = "phrase again", notes = notes))) }
            p
        }
        h.idle()
        val src = h.project.tracks.single()
        for ((k, clip) in src.clips.withIndex()) {
            val s = Continuation.suggestions(clip.notes, h.project.scale, h.project.keyRoot, h.project.barTicks, bars = 2, seed = 1L + 2 * k, count = 3)[0]
            println("  continuation seed ${s.seed} (${s.ending}): " + s.notes.joinToString(" ") { studio.nigun.model.tunedNoteName(it.pitch, h.project.tuning()) })
            assertTrue(h.vm.insertContinuation(src.id, clip.id, s) != null)
        }
        val p = h.project
        assertEquals("two new tracks, one per continuation", 3, p.tracks.size)
        // each continuation clip starts right where its phrase ends, on that bar
        val conts = p.tracks.drop(1).map { it.clips.single() }
        assertEquals(listOf(2 * bar, 7 * bar), conts.map { it.start })
        assertTrue("the first new note at the clip start", conts.all { it.notes.first().start == 0L })
        assertTrue("E half-flat in the tuning", p.tuning()[4] < -40f)
        h.vm.undo(); h.idle()
        assertEquals("one undo takes the last continuation away", 2, h.project.tracks.size)
        h.vm.redo(); h.idle()
        val (sec, audio) = render(h, h.project, "composer-continue")
        assertEquals("at the song's tempo", h.project.ticksToSeconds(h.project.contentEnd()) + 2.0, sec, 0.6)
        assertTrue("sounds: %.1f s".format(sec), rms(audio) > 0.005 && sec > 10)
    }
}
