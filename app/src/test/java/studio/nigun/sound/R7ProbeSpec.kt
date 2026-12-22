package studio.nigun.sound

import java.io.File
import studio.nigun.audio.TrackParam
import studio.nigun.instruments.Family
import studio.nigun.instruments.InstrumentIds
import studio.nigun.instruments.Kind
import studio.nigun.instruments.Preset
import studio.nigun.instruments.Presets
import studio.nigun.model.Note
import studio.nigun.model.PPQ

/**
 * Round 7 (sound quality of the existing presets): the probes every measurement of docs/SOUND_R7.md
 * is made on, and the phrases of its A/B files. One list, used three ways: [SoundQualityR7Test]
 * renders the probes through the engine (JNI) and measures them; the A/B script renders the phrases
 * with this tree's engine and with v0.1.32's (render_spec, the spec written here).
 *
 * Probes, per melodic preset, at 120 BPM (one beat = 0.5 s):
 *  - rep:    the same note 8 times at the same velocity 0.8, 0.5 s apart, 0.3 s long (repeat variation)
 *  - held:   one note held 2.5 s at velocity 0.8, then released, 1.5 s of tail (release, vibrato, steady spectrum)
 *  - vel:    the same note at velocity 0.3 and at 1.0, 1.5 s apart (velocity timbre)
 *  - high:   the instrument's high register held 1.5 s (aliasing / inharmonic energy)
 *  - phrase: [PresetLevelTest]'s typical phrase (long-term spectrum, harshness, stereo)
 * Drum presets: the main strokes, each 8 times at velocity 0.8.
 */
object R7ProbeSpec {
    /** The presets this round measured: the most played, and round 6's weakest. */
    val presets = listOf(
        "piano.grand", "piano.bright", "str.ensemble", "str.slow", "str.violin", "str.cello", "klezmer.violin",
        "world.oud", "oud.turkish", "oud.iraqi", "oud.taqsim", "world.qanun", "qanun.recorded", "wind.ney", "ney.recorded",
        "violin.arabic", "violin.arabic.tarab", "kamancheh", "wind.clarinet.sampled", "wind.clarinet", "klezmer.clarinet",
        "wind.accordion", "organ.mizrahi", "lead.mizrahi", "bass.finger", "bass.upright", "pad.warm", "pad.dark",
        "gtr.nylon", "perc.darbuka", "drums.acoustic", "drums.wedding",
    )

    fun register(p: Preset): Int = when (p.instrumentId) {
        InstrumentIds.BASS -> 40
        InstrumentIds.CELLO -> 48
        InstrumentIds.VIOLIN, InstrumentIds.ARABIC_VIOLIN, InstrumentIds.REBAB -> 67
        InstrumentIds.FLUTE, InstrumentIds.NEY, InstrumentIds.KAWALA -> 72
        InstrumentIds.CLARINET, InstrumentIds.SAX -> 62
        InstrumentIds.MIZMAR, InstrumentIds.TRUMPET -> 67
        InstrumentIds.OUD -> 55
        InstrumentIds.QANUN -> 64
        InstrumentIds.GUITAR -> 52
        else -> when (p.family) { Family.LEAD -> 72; Family.BASS -> 40; Family.PAD -> 60; else -> 60 }
    }
    fun high(p: Preset): Int = when (p.family) { Family.BASS -> 60; else -> minOf(register(p) + 19, 88) }

    data class Probe(val name: String, val notes: List<Note>, val seconds: Double)

    private fun t(sec: Double) = (sec * 2 * PPQ).toLong()   // 120 BPM: 2 beats per second
    private fun nt(k: Int, start: Double, len: Double, v: Float) = Note(k, t(start), t(len), v)

    fun probes(p: Preset): List<Probe> {
        if (p.kind == Kind.DRUMS) {
            val main = Presets.mainNotes(p)
            return listOf(Probe("rep", main.flatMapIndexed { j, k -> (0 until 8).map { i -> nt(k, j * 4.0 + i * 0.5, 0.1, 0.8f) } }, main.size * 4.0 + 0.5))
        }
        val n = register(p)
        val mono = (p.params[TrackParam.MONO] ?: 0f) > 0.5f
        val mel = listOf(0, 2, 4, 5, 7).mapIndexed { i, d -> Note(n + d, i * 960L, 900L, 0.8f) }
        val chord = if (mono) listOf(n + 4) else listOf(n, n + 4, n + 7)
        return listOf(
            Probe("rep", (0 until 8).map { nt(n, it * 0.5, 0.3, 0.8f) }, 4.5),
            Probe("held", listOf(nt(n, 0.0, 2.5, 0.8f)), 4.0),
            Probe("vel", listOf(nt(n, 0.0, 1.0, 0.3f), nt(n, 1.5, 1.0, 1.0f)), 3.0),
            Probe("high", listOf(nt(high(p), 0.0, 1.5, 0.8f)), 2.0),
            Probe("phrase", mel + chord.map { Note(it, 5 * 960L, 2880L, 0.75f) }, 5.0),
        )
    }

    /** A/B phrases: a short musical passage per instrument (Rast tuning on the oriental ones). */
    fun abPassage(p: Preset): List<Note> {
        val n = register(p)
        val b = PPQ.toLong()
        fun q(k: Int, beat: Double, len: Double, v: Float) = Note(k, (beat * b).toLong(), (len * b).toLong(), v)
        if (p.kind == Kind.DRUMS) {
            val m = Presets.mainNotes(p)
            val out = ArrayList<Note>()
            for (bar in 0 until 4) for (s in 0 until 8) {
                val k = m[(s * 3 + bar) % m.size]
                out += q(k, bar * 4.0 + s * 0.5, 0.2, if (s % 2 == 0) 0.9f else 0.6f)
            }
            return out
        }
        val mono = (p.params[TrackParam.MONO] ?: 0f) > 0.5f
        val out = ArrayList<Note>()
        val line = listOf(0 to 1.0, 2 to 0.5, 4 to 0.5, 5 to 1.0, 7 to 1.0, 5 to 0.5, 4 to 0.5, 2 to 1.0, 4 to 0.5, 2 to 0.5, 0 to 2.0,
            7 to 0.5, 9 to 0.5, 11 to 0.5, 12 to 1.5, 11 to 0.5, 9 to 0.5, 7 to 3.0)
        var beat = 0.0
        line.forEachIndexed { i, (d, len) ->
            out += q(n + d, beat, len * 0.92, 0.55f + 0.3f * ((i * 7) % 5) / 4f); beat += len
        }
        if (!mono) listOf(0, 4, 7, 12).forEachIndexed { i, d -> out += q(n - 12 + d, beat + i * 0.05, 3.5, 0.7f) }
        else out += q(n, beat, 3.5, 0.75f)
        return out
    }

    private val rast = FloatArray(12).also { it[4] = -50f; it[11] = -50f }
    private val oriental = setOf(Family.ORIENTAL_STRINGS, Family.ORIENTAL_WIND)

    /** Writes the A/B spec for render_spec (format: SoundDemoSpec); one demo per preset, app defaults (sends, master chain). */
    fun writeAb(file: File, ids: List<String> = presets) {
        val sb = StringBuilder()
        for (id in ids) {
            val p = Presets.byId(id) ?: error("no preset $id")
            val notes = abPassage(p)
            val ticks = notes.maxOf { it.start + it.length } + PPQ
            val tuning = if (p.family in oriental) rast else FloatArray(12)
            sb.append("demo $id 100.0 $ticks ${tuning.joinToString(" ")}\n")
            sb.append("track 0 $id\n")
            p.toParamMap().forEach { (k, v) -> sb.append("param $k $v\n") }
            notes.sortedBy { it.start }.forEach { sb.append("note ${it.start} ${it.length} ${it.pitch} ${it.velocity}\n") }
            sb.append("end\n")
        }
        file.parentFile.mkdirs()
        file.writeText(sb.toString())
    }

    // ---- round 7, second pass: the bowed model's start
    val bowStartOffsets = listOf(-12, -7, 0, 5, 12, 17)
    val bowStartVelocities = listOf(0.4f, 0.6f, 0.8f)
    /** Seconds per (pitch, velocity) cell: a stroke on a silent string at 0, the same note re-bowed while it rings at 0.5. */
    const val BOW_CELL = 2.0
    const val BOW_REBOW = 0.5
    /**
     * Every bowed preset: 6 pitches x 3 velocities, each a stroke on a silent string (0.3 s) and the same
     * note bowed again 0.5 s later while it still rings (0.6 s): 36 strokes. Cell i starts at i x [BOW_CELL] s.
     */
    fun bowStart(p: Preset): Probe {
        val n = register(p)
        val notes = ArrayList<Note>()
        var i = 0
        for (o in bowStartOffsets) for (v in bowStartVelocities) {
            notes += nt(n + o, i * BOW_CELL, 0.3, v); notes += nt(n + o, i * BOW_CELL + BOW_REBOW, 0.6, v); i++
        }
        return Probe("bowstart", notes, i * BOW_CELL + 0.5)
    }
    val bowedPresets: List<String> get() = Presets.all.filter { it.kind == Kind.BOWED }.map { it.id }

    fun writeBowStart(file: File) {
        val sb = StringBuilder()
        for (id in bowedPresets) {
            val p = Presets.byId(id)!!
            val pr = bowStart(p)
            sb.append("demo ${id}__bowstart 120.0 ${t(pr.seconds)} ${FloatArray(12).joinToString(" ")}\n")
            sb.append("master MASTERING_ON 0\nmaster LIMITER_ON 0\n")
            sb.append("track 0 $id\n")
            val params = p.toParamMap().toMutableMap()
            params[TrackParam.SEND_A.name] = 0f; params[TrackParam.SEND_B.name] = 0f
            params[TrackParam.VOLUME_DB.name] = 0f; params[TrackParam.PAN.name] = 0f
            params.forEach { (k, v) -> sb.append("param $k $v\n") }
            pr.notes.sortedBy { it.start }.forEach { sb.append("note ${it.start} ${it.length} ${it.pitch} ${it.velocity}\n") }
            sb.append("end\n")
        }
        file.parentFile.mkdirs()
        file.writeText(sb.toString())
    }

    // ---- round 7, second pass: the ouds' average tone over many strokes
    val ouds = listOf("world.oud", "oud.turkish", "oud.iraqi", "oud.taqsim")
    /** 39 strokes: every other semitone A2-A4 (45-69) at velocity 0.55, 0.7 and 0.85, 0.6 s apart, 0.4 s long. */
    fun pluckStat(): Probe {
        val notes = ArrayList<Note>()
        var i = 0
        for (v in listOf(0.55f, 0.7f, 0.85f)) for (k in 45..69 step 2) { notes += nt(k, i * 0.6, 0.4, v); i++ }
        return Probe("stat", notes, i * 0.6 + 0.5)
    }

    // ---- round 7, second pass: organs, leads and pads across their range
    val rangeKeys = (48..84 step 3).toList()   // C3 .. C6
    val rangeChords = listOf(listOf(48, 52, 55), listOf(48, 52, 55, 58), listOf(60, 64, 67), listOf(60, 64, 67, 70), listOf(72, 76, 79), listOf(72, 76, 79, 82))
    /** Single notes C3-C6 (velocity 0.8, 0.8 s each, 1.2 s apart), six chords (2 s each), then C4 at 0.4 and at 1.0. */
    fun range(): Probe {
        val notes = ArrayList<Note>()
        var t0 = 0.0
        for (k in rangeKeys) { notes += nt(k, t0, 0.8, 0.8f); t0 += 1.2 }
        for (c in rangeChords) { c.forEach { notes += nt(it, t0, 2.0, 0.8f) }; t0 += 2.6 }
        notes += nt(60, t0, 1.0, 0.4f); t0 += 1.6
        notes += nt(60, t0, 1.0, 1.0f); t0 += 1.6
        return Probe("range", notes, t0 + 0.5)
    }
    val rangePresets: List<String> get() = Presets.all.filter { it.family == Family.ORGAN || it.family == Family.LEAD || it.family == Family.PAD }.map { it.id }

    fun writeRange(file: File) {
        val sb = StringBuilder()
        for (id in rangePresets) {
            val p = Presets.byId(id)!!
            val pr = range()
            sb.append("demo ${id}__range 120.0 ${t(pr.seconds)} ${FloatArray(12).joinToString(" ")}\n")
            sb.append("master MASTERING_ON 0\nmaster LIMITER_ON 0\n")
            sb.append("track 0 $id\n")
            val params = p.toParamMap().toMutableMap()
            params[TrackParam.SEND_A.name] = 0f; params[TrackParam.SEND_B.name] = 0f
            params[TrackParam.VOLUME_DB.name] = 0f; params[TrackParam.PAN.name] = 0f
            params.forEach { (k, v) -> sb.append("param $k $v\n") }
            pr.notes.sortedBy { it.start }.forEach { sb.append("note ${it.start} ${it.length} ${it.pitch} ${it.velocity}\n") }
            sb.append("end\n")
        }
        file.parentFile.mkdirs()
        file.writeText(sb.toString())
    }

    /** Writes the probes as a render_spec file (master chain and sends off), for offline analysis. */
    fun writeProbes(file: File, ids: List<String> = presets) {
        val sb = StringBuilder()
        for (id in ids) {
            val p = Presets.byId(id) ?: error("no preset $id")
            for (pr in probes(p)) {
                sb.append("demo ${id}__${pr.name} 120.0 ${t(pr.seconds)} ${FloatArray(12).joinToString(" ")}\n")
                sb.append("master MASTERING_ON 0\nmaster LIMITER_ON 0\n")
                sb.append("track 0 $id\n")
                val params = p.toParamMap().toMutableMap()
                params[TrackParam.SEND_A.name] = 0f; params[TrackParam.SEND_B.name] = 0f
                params[TrackParam.VOLUME_DB.name] = 0f; params[TrackParam.PAN.name] = 0f
                params.forEach { (k, v) -> sb.append("param $k $v\n") }
                pr.notes.sortedBy { it.start }.forEach { sb.append("note ${it.start} ${it.length} ${it.pitch} ${it.velocity}\n") }
                sb.append("end\n")
            }
        }
        file.parentFile.mkdirs()
        file.writeText(sb.toString())
    }
}
