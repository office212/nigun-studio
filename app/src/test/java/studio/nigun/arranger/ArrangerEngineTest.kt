package studio.nigun.arranger

import kotlin.math.pow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import studio.nigun.RecState
import studio.nigun.audio.NativeEngine
import studio.nigun.audio.TrackParam
import studio.nigun.model.ClipKind
import studio.nigun.ui.StudioHarness
import studio.nigun.ui.StudioHarness.Companion.rms
import studio.nigun.ui.StudioHarness.Companion.tone

/**
 * The band through the whole app stack: StudioViewModel.arranger -> StyleEncoder -> JNI -> native
 * arranger -> instruments -> audio rendered by the engine callback (host build).
 * The styles are built here (the style library is filled by other work).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ArrangerEngineTest {
    /** LiveUi is a process-wide switch: put it back so later test classes keep their frame loops */
    @org.junit.After fun restoreLiveUi() { studio.nigun.ui.theme.LiveUi.enabled = true }
    private lateinit var h: StudioHarness
    private val arr get() = h.vm.arranger as ArrangerControllerImpl

    @Before fun setUp() {
        h = StudioHarness()
        // these tests play chords with the left hand: a fresh install starts with the chord buttons (ChordMode.OFF)
        h.vm.arranger.setChordMode(studio.nigun.arranger.ChordMode.FINGERED)
        studio.nigun.ui.theme.LiveUi.enabled = false
    }

    companion object {
        /** A small complete style: drums (kick/snare + 8th hats), bass on the root, a pad holding the chord. */
        fun testStyle(): BandStyle {
            fun drums(bars: Int, snare: Int) = (0 until bars * 8).map { k ->
                listOf(PatternNote(k * 480, 120, 42, 0.6f)) + when (k % 8) {
                    0, 4 -> listOf(PatternNote(k * 480, 200, 36, 0.9f))
                    2, 6 -> listOf(PatternNote(k * 480, 200, snare, 0.9f))
                    else -> emptyList()
                }
            }.flatten()
            fun bass(bars: Int) = (0 until bars * 2).map { PatternNote(it * 1920, 1800, 36, 0.9f) }
            fun pad(bars: Int) = (0 until bars).flatMap { b -> listOf(60, 64, 67).map { PatternNote(b * 3840, 3840, it, 0.5f) } }
            fun sec(kind: SectionKind, index: Int, bars: Int, snare: Int) = StyleSection(kind, index, bars, listOf(drums(bars, snare), bass(bars), pad(bars)))
            return BandStyle(
                id = "test.band", nameEn = "Test band", nameHe = "להקת בדיקה", group = StyleGroup.POP, rhythmId = null,
                tempo = 120, tempoMin = 60, tempoMax = 180, beatsPerBar = 4, beatUnit = 4,
                parts = listOf(
                    StylePart(PartRole.DRUMS, "drums.acoustic", nameEn = "Drums", nameHe = "תופים"),
                    StylePart(PartRole.BASS, "bass.finger", low = 28, high = 52, nameEn = "Bass", nameHe = "בס"),
                    StylePart(PartRole.PAD, "piano.grand", low = 52, high = 80, volumeDb = -6f, nameEn = "Pad", nameHe = "פד"),
                ),
                sections = listOf(sec(SectionKind.INTRO, 0, 1, 37)) +
                    (0..3).flatMap { v -> listOf(sec(SectionKind.MAIN, v, 2, 38), sec(SectionKind.FILL, v, 1, 40)) } +
                    listOf(sec(SectionKind.BREAK, 0, 1, 39), sec(SectionKind.ENDING, 0, 1, 38)),
            )
        }

        /** Strongest pitch class of a signal (sum of Goertzel energy over octaves 1..4 and two harmonics). */
        fun pitchClass(x: FloatArray, lowOct: Int = 1, highOct: Int = 3): Int = (0 until 12).maxBy { pc ->
            (lowOct..highOct).sumOf { o -> val f = 16.3516 * 2.0.pow(o + pc / 12.0); tone(x, f) + 0.5 * tone(x, 2 * f) }
        }
    }

    private fun slot(i: Int) = ArrangerApi.FIRST_SLOT + i
    private fun mute(i: Int, on: Boolean) = NativeEngine.nativeSetTrackParam(slot(i), TrackParam.MUTE.id, if (on) 1f else 0f)
    private fun chord(vararg notes: Int) { notes.forEach { arr.keyDown(it, 0.8f) } }
    private fun release(vararg notes: Int) { notes.forEach { arr.keyUp(it) } }

    @Test fun bandFollowsTheLeftHand() {
        arr.selectStyle(testStyle())
        h.idle()
        // Round 4: band parts send to the shared reverb (BandMix); the drums' reverb tail would ring on
        // after they are muted below and be measured as "bass". This test is about the parts themselves.
        for (i in 0 until 3) NativeEngine.nativeSetTrackParam(slot(i), TrackParam.SEND_A.id, 0f)
        assertEquals(120f, h.project.tempo, 0f)   // the style's tempo while the band is stopped
        arr.start(intro = false)
        h.render(1.0)
        arr.refreshState()
        assertEquals(1, arr.ui.value.running)
        // drums play before any chord; the bass waits
        mute(0, true); mute(2, true)
        val (silentBass, _) = h.render(1.0)
        // (the first 100 ms hold the 10 ms de-click fade of the parts just muted)
        assertTrue("no bass without a chord (rms ${rms(silentBass, 4800)})", rms(silentBass, 4800) < 1e-4)
        mute(0, false)
        val (drumsOnly, _) = h.render(1.0)
        assertTrue("drums audible (rms ${rms(drumsOnly)})", rms(drumsOnly) > 0.005)
        // F major in the left hand: the bass plays F
        mute(0, true)
        chord(41, 45, 48)
        assertEquals(Chord(5, ChordType.MAJ), arr.ui.value.chord)
        h.render(0.3)
        val (fBass, _) = h.render(1.5)
        assertTrue("bass audible (rms ${rms(fBass)})", rms(fBass) > 0.003)
        assertEquals("bass pitch class on F", 5, pitchClass(fBass))
        // G7 (G B D F): the bass moves to G; memory keeps it after the hand lets go
        release(41, 45, 48)
        chord(43, 47, 50, 53)
        assertEquals(Chord(7, ChordType.DOM7), arr.ui.value.chord)
        release(43, 47, 50, 53)
        h.render(0.3)
        val (gBass, _) = h.render(1.5)
        assertEquals("bass pitch class on G", 7, pitchClass(gBass))
        // the pad holds the chord's tones (G B D F) in its range
        mute(1, true); mute(2, false)
        h.render(0.6)
        val (pad, _) = h.render(1.5)
        val pcs = (0 until 12).sortedByDescending { pc -> (3..5).sumOf { o -> tone(pad, 16.3516 * 2.0.pow(o + pc / 12.0)) } }.take(3).toSet()
        assertTrue("pad's strongest pitch classes $pcs are tones of G7", pcs.all { it in setOf(7, 11, 2, 5) })
        // right hand (above the split) plays the Play screen's slot 55
        mute(2, true)
        arr.setMelodyPreset("piano.grand")
        val (before, _) = h.render(0.5)
        arr.keyDown(72, 0.9f)
        val (melody, _) = h.render(0.5)
        arr.keyUp(72)
        assertTrue("melody on slot 55 audible", tone(melody, 523.25) > 10 * tone(before, 523.25) + 1e-6)
        arr.stop(ending = false)
        h.render(0.5)
        arr.refreshState()
        assertEquals(0, arr.ui.value.running)
    }

    @Test fun sectionChangesKeepTheMusicGoing() {
        arr.selectStyle(testStyle())
        h.idle()
        chord(48, 52, 55)
        arr.start(intro = true)
        val parts = ArrayList<FloatArray>()
        parts += h.render(3.1, block = 192).first
        arr.variation(1)                                // auto fill, then main B
        parts += h.render(2.3, block = 333).first
        arr.fill()
        parts += h.render(2.2, block = 97).first
        arr.breakBar()
        parts += h.render(2.9, block = 256).first
        arr.refreshState()
        assertEquals(1, arr.ui.value.variation)
        arr.stop(ending = true)
        parts += h.render(4.0, block = 480).first
        arr.refreshState()
        assertEquals(0, arr.ui.value.running)
        val all = FloatArray(parts.sumOf { it.size }).also { var o = 0; for (p in parts) { p.copyInto(it, o); o += p.size } }
        // no 30 ms window without sound from the start of the band to the end of its ending (2 s ending bar)
        val endOfMusic = all.size - 48000 * 2 - 4800
        var longestGap = 0; var gap = 0
        val win = 240
        var i = 4800
        while (i + win < endOfMusic) {
            if (rms(all, i, i + win) < 1e-4) { gap += win; longestGap = maxOf(longestGap, gap) } else gap = 0
            i += win
        }
        assertTrue("longest silence ${longestGap / 48} ms", longestGap < 30 * 48)
    }

    @Test fun bandNotesAreRecordedWithTransportTicks() {
        arr.selectStyle(testStyle())
        h.idle()
        chord(48, 52, 55)
        arr.start(intro = false)
        h.render(0.7)                          // into beat 2 of bar 0
        NativeEngine.nativeSetMidiRecording(true)
        arr.linkTransport(3840)                // song starts at bar 2 of the song on the band's next bar line
        h.render(0.5)
        arr.refreshState()
        assertTrue(arr.ui.value.transportLinked)
        assertTrue(!NativeEngine.nativeIsPlaying())
        h.render(1.5)
        assertTrue(NativeEngine.nativeIsPlaying())
        val t = LongArray(512); val pk = IntArray(512); val v = FloatArray(512)
        val n = NativeEngine.nativePollRecorded(t, pk, v)
        NativeEngine.nativeSetMidiRecording(false)
        NativeEngine.nativeStopTransport()
        val ons = (0 until n).filter { (pk[it] shr 16) and 1 == 1 }
        val slots = ons.map { pk[it] and 0xFF }.toSet()
        assertTrue("drums, bass and pad recorded: $slots", slots.containsAll(listOf(56, 57, 58)))
        val kicks = ons.filter { (pk[it] and 0xFF) == 56 && (pk[it] shr 8) and 0x7F == 36 }.map { t[it] }
        assertEquals("first kick on the link tick", 3840L, kicks.first())
        assertTrue("kicks on the beat grid: $kicks", kicks.all { (it - 3840) % 960 == 0L })
        val bass = ons.filter { (pk[it] and 0xFF) == 57 }.map { (pk[it] shr 8) and 0x7F }
        assertTrue("recorded bass is on C: $bass", bass.isNotEmpty() && bass.all { it % 12 == 0 })
    }

    @Test fun recordingThroughTheViewModelMakesBandTracks() {
        arr.selectStyle(testStyle())
        h.idle()
        chord(48, 52, 55)
        arr.start(intro = false)
        h.render(0.6)
        arr.refreshState()
        val tracksBefore = h.project.tracks.size
        h.vm.seek(0)
        h.vm.startRecording()
        h.idle()
        assertEquals(RecState.MIDI, h.vm.ui.value.rec)
        h.render(1.6)
        arr.keyDown(72, 0.8f); h.render(0.3); arr.keyUp(72)   // a melody note on slot 55 goes to the take
        h.render(2.0)
        h.idle()
        h.vm.stopRecording()
        h.idle()
        val p = h.project
        assertEquals("one new track per band part, plus the melody", tracksBefore + 4, p.tracks.size)
        val melody = p.tracks.last()
        assertEquals("the right hand (slot 55) is a melody track of its own", listOf(72), melody.clips.single().notes.map { it.pitch })
        val added = p.tracks.dropLast(1).takeLast(3)
        assertTrue(added.map { it.name }.toString(), added.map { it.name }.containsAll(listOf("תופים", "בס", "פד")) || added.map { it.name }.containsAll(listOf("Drums", "Bass", "Pad")))
        assertTrue(added.all { t -> t.clips.size == 1 && t.clips[0].kind == ClipKind.MIDI && t.clips[0].notes.isNotEmpty() })
        assertTrue("band tracks use project slots", added.all { it.slot < ArrangerApi.LIVE_SLOT })
        val kickStarts = added.first { it.presetId == "drums.acoustic" }.let { t -> t.clips[0].notes.filter { it.pitch == 36 }.map { it.start + t.clips[0].start } }
        assertTrue("kicks on the song's beat grid: $kickStarts", kickStarts.isNotEmpty() && kickStarts.all { it % 960 == 0L })
    }

    @Test fun maqamStyleKeepsQuarterTones() {
        h.vm.setKey(0, studio.nigun.model.ScaleType.MAQAM_RAST)
        h.idle()
        val st = BandStyle(
            id = "test.maqam", nameEn = "Maqam", nameHe = "מקאם", group = StyleGroup.ORIENTAL, rhythmId = null, tempo = 100, tempoMin = 60,
            tempoMax = 140, beatsPerBar = 4, beatUnit = 4, chordFollow = false, scale = studio.nigun.model.ScaleType.MAQAM_RAST,
            parts = listOf(StylePart(PartRole.PHRASE, "piano.grand", low = 55, high = 80)),
            sections = listOf(StyleSection(SectionKind.MAIN, 0, 1, listOf(listOf(PatternNote(0, 3800, 64, 0.8f))))),
        )
        arr.selectStyle(st)
        h.idle()
        arr.keyDown(48, 0.8f); arr.keyUp(48)   // one key: C, root only
        arr.start(intro = false)
        h.render(0.2)
        val (x, _) = h.render(1.5)
        val e = tone(x, 320.24); val eTempered = tone(x, 329.63)
        assertTrue("E half-flat (320.24 Hz) $e dominates tempered E $eTempered", e > 3 * eTempered)
    }
}
