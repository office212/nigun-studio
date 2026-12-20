package studio.nigun.model

import studio.nigun.audio.MasterParam
import studio.nigun.audio.TrackParam
import studio.nigun.instruments.Presets

/**
 * The built-in demo: an eight-bar loop in A minor at 92 BPM (Am7 - Fmaj7 - Cadd9 - G), with
 * electric piano, bass, drums, a pad, a vibraphone melody and a light shaker. Written by hand
 * so the first press of Play sounds like music.
 */
object DemoProject {
    private const val B = PPQ.toLong()           // one beat
    private const val BAR = PPQ * 4L

    private fun n(p: Int, beat: Double, len: Double, v: Float) = Note(p, (beat * B).toLong(), (len * B).toLong(), v)

    fun build(hebrew: Boolean): Project {
        val now = System.currentTimeMillis()
        var p = Project(
            id = newId(), name = if (hebrew) "דמו · אור של ערב" else "Demo · Evening Light", createdAt = now, modifiedAt = now,
            tempo = 92f, keyRoot = 9, scale = ScaleType.MINOR, loopEnabled = true, loopStart = 0, loopEnd = 8 * BAR,
        )
        p = p.withMaster(MasterParam.MST_COMP_THRESH, -16f).withMaster(MasterParam.MST_COMP_RATIO, 1.8f)
            .withMaster(MasterParam.LIMITER_GAIN, 1.5f).withMaster(MasterParam.MST_EQ_HIGH_G, 1.5f)
            .withMaster(MasterParam.BUS_A_SIZE, 0.65f)

        val chords = listOf(listOf(57, 60, 64, 67), listOf(53, 57, 60, 64), listOf(55, 60, 62, 64), listOf(55, 59, 62, 67))
        val roots = listOf(45, 41, 36, 43)

        // electric piano comping: 1, 2&, 3& (ghost), 4
        val keys = ArrayList<Note>()
        for (bar in 0 until 8) {
            val c = chords[bar % 4]
            val o = bar * 4.0
            c.forEach { keys += n(it, o, 1.4, 0.68f); keys += n(it, o + 1.5, 0.45, 0.55f); keys += n(it, o + 2.5, 0.4, 0.4f); keys += n(it, o + 3.0, 0.9, 0.58f) }
        }
        // bass: root, syncopated root, octave pickup, fifth
        val bass = ArrayList<Note>()
        for (bar in 0 until 8) {
            val r = roots[bar % 4]
            val o = bar * 4.0
            bass += n(r, o, 0.85, 0.9f); bass += n(r, o + 1.5, 0.45, 0.7f); bass += n(r + 12, o + 2.5, 0.25, 0.6f)
            bass += n(if (bar % 4 == 3) r + 2 else r + 7, o + 3.0, 0.8, 0.72f)
        }
        // drums: laid-back groove with ghost notes; crash on bar 1, open hat lift on bars 4 and 8
        val drums = ArrayList<Note>()
        for (bar in 0 until 8) {
            val o = bar * 4.0
            listOf(0.0, 1.75, 2.5).forEach { drums += n(36, o + it, 0.2, if (it == 0.0) 1f else 0.8f) }
            if (bar % 2 == 1) drums += n(36, o + 3.5, 0.2, 0.7f)
            drums += n(38, o + 1.0, 0.2, 0.95f); drums += n(38, o + 3.0, 0.2, 0.95f)
            drums += n(38, o + 2.75, 0.1, 0.22f)
            for (k in 0 until 8) drums += n(42, o + k * 0.5, 0.1, if (k % 2 == 0) 0.62f else 0.42f)
            if (bar % 4 == 3) { drums.removeAll { it.pitch == 42 && it.start == ((o + 3.5) * B).toLong() }; drums += n(46, o + 3.5, 0.4, 0.6f) }
            if (bar == 7) listOf(3.0, 3.25, 3.5, 3.75).forEachIndexed { i, t -> drums += n(listOf(50, 47, 45, 41)[i], o + t, 0.2, 0.55f + 0.1f * i) }
        }
        drums += n(49, 0.0, 1.0, 0.7f)
        // pad: sustained upper voicings
        val padV = listOf(listOf(64, 69, 72), listOf(65, 69, 72), listOf(64, 67, 72), listOf(62, 67, 71))
        val pad = ArrayList<Note>()
        for (bar in 0 until 8) padV[bar % 4].forEach { pad += n(it, bar * 4.0, 3.95, 0.5f) }
        // melody (bars 1-8)
        val mel = listOf(
            n(76, 0.0, 1.5, 0.8f), n(74, 1.5, 0.5, 0.65f), n(72, 2.0, 1.0, 0.72f), n(71, 3.0, 0.5, 0.6f), n(72, 3.5, 0.5, 0.65f),
            n(69, 4.0, 1.5, 0.78f), n(72, 5.5, 0.5, 0.62f), n(77, 6.0, 1.5, 0.82f), n(76, 7.5, 0.5, 0.62f),
            n(76, 8.0, 1.0, 0.78f), n(74, 9.0, 0.5, 0.62f), n(72, 9.5, 1.5, 0.72f), n(67, 11.0, 1.0, 0.6f),
            n(71, 12.0, 1.0, 0.72f), n(72, 13.0, 0.5, 0.65f), n(74, 13.5, 2.3, 0.78f),
            n(76, 16.0, 1.5, 0.84f), n(79, 17.5, 0.5, 0.7f), n(81, 18.0, 1.0, 0.86f), n(79, 19.0, 0.5, 0.66f), n(76, 19.5, 0.5, 0.66f),
            n(77, 20.0, 1.5, 0.8f), n(76, 21.5, 0.5, 0.64f), n(74, 22.0, 1.0, 0.72f), n(72, 23.0, 1.0, 0.66f),
            n(72, 24.0, 0.5, 0.68f), n(74, 24.5, 0.5, 0.66f), n(76, 25.0, 1.0, 0.76f), n(79, 26.0, 1.0, 0.8f), n(76, 27.0, 1.0, 0.68f),
            n(74, 28.0, 1.0, 0.74f), n(71, 29.0, 1.0, 0.68f), n(71, 30.0, 0.5, 0.62f), n(72, 30.5, 0.5, 0.64f), n(69, 31.0, 0.9, 0.7f),
        )
        val shaker = (0 until 64).map { k -> n(70, k * 0.5, 0.2, if (k % 2 == 1) 0.45f else 0.25f) }

        fun add(presetId: String, name: String, notes: List<Note>, vararg mix: Pair<TrackParam, Float>) {
            var t = ProjectFactory.trackFromPreset(p, Presets.byId(presetId)!!, hebrew, name)!!
            mix.forEach { (k, v) -> t = t.withParam(k, v) }
            t = t.copy(clips = listOf(Clip(newId(), ClipKind.MIDI, 0, 8 * BAR, name = name, notes = notes)))
            p = p.copy(tracks = p.tracks + t)
        }
        add("keys.tine", if (hebrew) "פסנתר חשמלי" else "Keys", keys, TrackParam.VOLUME_DB to -7f, TrackParam.PAN to -0.2f, TrackParam.SEND_A to 0.2f)
        add("bass.finger", if (hebrew) "בס" else "Bass", bass, TrackParam.VOLUME_DB to -3.5f)
        add("drums.acoustic", if (hebrew) "תופים" else "Drums", drums, TrackParam.VOLUME_DB to -3f, TrackParam.SEND_A to 0.05f)
        add("pad.warm", if (hebrew) "פד" else "Pad", pad, TrackParam.VOLUME_DB to -15f, TrackParam.SEND_A to 0.35f)
        add("mallet.vibes", if (hebrew) "מלודיה" else "Melody", mel, TrackParam.VOLUME_DB to -6f, TrackParam.PAN to 0.18f,
            TrackParam.SEND_A to 0.25f, TrackParam.SEND_B to 0.15f)
        add("drums.world", if (hebrew) "שייקר" else "Shaker", shaker, TrackParam.VOLUME_DB to -14f, TrackParam.PAN to 0.4f)
        return p
    }
}
