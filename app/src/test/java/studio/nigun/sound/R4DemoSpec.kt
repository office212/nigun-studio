package studio.nigun.sound

import java.io.File
import studio.nigun.arranger.ArrangerApi
import studio.nigun.arranger.BandStyle
import studio.nigun.arranger.Chord
import studio.nigun.arranger.ChordDetector
import studio.nigun.arranger.ChordType
import studio.nigun.arranger.SectionKind
import studio.nigun.arranger.StyleEncoder
import studio.nigun.arranger.StyleLibrary
import studio.nigun.audio.NativeEngine
import studio.nigun.audio.TrackParam
import studio.nigun.instruments.Presets
import studio.nigun.model.Descent
import studio.nigun.model.Note
import studio.nigun.model.PPQ
import studio.nigun.model.ScaleType

/**
 * Round 4 A/B passages (docs/audio/r4-ab): piano, strings and drums played as fixed notes, and four
 * band passages arranged by the app's own band engine (native Arranger, offline over a fixed command
 * timeline: intro -> Main A -> fill -> Main B -> ending) with a fixed lead melody on top. Written in
 * the render_spec format of [SoundDemoSpec] (notes + every preset parameter + the tuning table), so an
 * engine build renders exactly what that version of the app played.
 *
 * The same file is used for both sides: "after" ([write] with before = false) by R4DemoExportTest in
 * this tree, "before" by a copy run once inside a v0.1.12 checkout (which got ArrangeOffline and its
 * JNI function added for the purpose), frozen as scripts/demos/specs/r4-before.spec. Only the style
 * ids differ ([Band.styleBefore] / [Band.styleAfter]); notes, chords, tempo, tuning and lead presets
 * are the same.
 *
 *   ./gradlew :app:testDebugUnitTest --tests 'studio.nigun.sound.R4DemoExportTest'
 *   scripts/demos/render_r4.sh
 */
object R4DemoSpec {
    /** After-side style of the takht passage: switch this to the takht style once it lands (e.g. "takht.classic"). */
    const val TAKHT_STYLE = "oriental.hijaz"
    /**
     * What v0.1.12 had closest to a classical takht: riq, qanun, ney, strings and bass over malfuf (2/4).
     * It has no oud and no solo violin; the band is snapped into Bayati by the scale command, as the
     * Play screen does when the project is in Bayati.
     */
    const val TAKHT_STYLE_BEFORE = "oriental.hijaz"

    private const val B = PPQ
    private fun n(p: Int, beat: Double, len: Double, v: Float) = Note(p, (beat * B).toLong(), (len * B).toLong(), v)

    /**
     * Quarter tones: the project table both versions play (ScaleType cents, identical in v0.1.12 and
     * this tree): Rast on C = E and B -50 c, Bayati on D = E -50 c. (Maqam.kt's measured Levantine
     * table — Rast E at 354.6 c = -45.4 — is a per-school option, not the default the band plays.)
     */
    val RAST_C = FloatArray(12).also { it[4] = -50f; it[11] = -50f }
    val BAYATI_D = FloatArray(12).also { it[4] = -50f }

    data class Solo(val name: String, val tempo: Float, val preset: String, val notes: List<Note>)

    /** chordsA / chordsB: one chord per 4 quarter beats; melodyA / melodyB: beats from the section start (16 beats each). */
    data class Band(
        val name: String, val styleBefore: String, val styleAfter: String, val tempo: Int, val root: Int, val scale: ScaleType,
        val tuning: FloatArray, val chordsA: List<Chord>, val chordsB: List<Chord>, val lead: String,
        val melodyA: List<Note>, val melodyB: List<Note>, val last: Int,
    )

    private fun mel(vararg x: Triple<Int, Double, Double>, accent: Float = 0.82f, soft: Float = 0.68f) =
        x.map { (p, t, len) -> n(p, t, len * 0.95, if (t % 1.0 == 0.0) accent else soft) }
    private fun t(p: Int, beat: Double, len: Double) = Triple(p, beat, len)
    private fun ch(root: Int, type: ChordType = ChordType.ROOT) = Chord(root, type)

    fun solos(): List<Solo> {
        val list = ArrayList<Solo>()
        // ---- piano: 8 bars, C Am F G twice; broken chords in the left hand, a singing line, soft to strong
        val pno = ArrayList<Note>()
        val lh = listOf(listOf(36, 43, 48, 52), listOf(33, 40, 45, 48), listOf(29, 36, 41, 45), listOf(31, 38, 43, 47))
        for (bar in 0 until 8) {
            val c = lh[bar % 4]; val o = bar * 4.0; val v = 0.4f + 0.04f * bar
            listOf(0, 1, 2, 3, 2, 1, 2, 3).forEachIndexed { i, k -> pno += n(c[k], o + i * 0.5, if (i == 0) 3.9 else 0.6, v + if (i == 0) 0.1f else 0f) }
        }
        val rh = listOf(76 to 0.0 to 1.5, 74 to 1.5 to 0.5, 72 to 2.0 to 2.0, 72 to 4.0 to 1.0, 76 to 5.0 to 1.0, 79 to 6.0 to 2.0,
            77 to 8.0 to 1.5, 76 to 9.5 to 0.5, 74 to 10.0 to 1.0, 72 to 11.0 to 1.0, 74 to 12.0 to 4.0,
            79 to 16.0 to 1.5, 77 to 17.5 to 0.5, 76 to 18.0 to 2.0, 76 to 20.0 to 1.0, 79 to 21.0 to 1.0, 84 to 22.0 to 2.0,
            81 to 24.0 to 1.0, 79 to 25.0 to 1.0, 77 to 26.0 to 1.0, 76 to 27.0 to 1.0, 74 to 28.0 to 2.0, 71 to 30.0 to 2.0)
        rh.forEach { (pt, len) -> pno += n(pt.first, pt.second, len * 0.95, 0.5f + (pt.second / 64).toFloat()) }
        listOf(36, 48, 55, 64, 67, 72).forEachIndexed { i, k -> pno += n(k, 32.0 + i * 0.03, 4.0, 0.8f) }
        list += Solo("piano", 80f, "piano.grand", pno)

        // ---- strings: 8 bars of sustained chords (Dm Bb F C | Gm Bb A A), a moving top voice, a swell and short releases
        val str = ArrayList<Note>()
        val chords = listOf(listOf(38, 50, 57, 62, 65), listOf(34, 46, 53, 62, 65), listOf(41, 48, 57, 60, 65), listOf(36, 48, 55, 64, 67),
            listOf(43, 50, 58, 62, 67), listOf(34, 46, 53, 58, 65), listOf(33, 45, 57, 61, 64), listOf(33, 45, 52, 61, 69))
        chords.forEachIndexed { b, c -> c.forEach { str += n(it, b * 4.0, 3.9, 0.45f + 0.05f * b) } }
        listOf(69 to 0.0 to 2.0, 70 to 2.0 to 2.0, 72 to 4.0 to 4.0, 74 to 8.0 to 2.0, 72 to 10.0 to 2.0, 76 to 12.0 to 4.0,
            74 to 16.0 to 3.0, 77 to 19.0 to 1.0, 77 to 20.0 to 4.0, 76 to 24.0 to 4.0, 73 to 28.0 to 4.0)
            .forEach { (pt, len) -> str += n(pt.first, pt.second, len * 0.97, 0.6f + (pt.second / 80).toFloat()) }
        listOf(38, 50, 57, 62, 65, 74).forEach { str += n(it, 32.0, 3.0, 0.85f) }
        list += Solo("strings", 72f, "str.ensemble", str)

        // ---- drums: 8 bars of a pop/rock groove with ghost notes, open hats, a short fill at bar 4, a tom fill at bar 8, crashes
        val dr = ArrayList<Note>()
        for (bar in 0 until 8) {
            val o = bar * 4.0
            listOf(0.0, 1.75, 2.5).forEach { dr += n(36, o + it, 0.2, if (it == 0.0) 1f else 0.85f) }
            dr += n(38, o + 1.0, 0.2, 0.95f); dr += n(38, o + 3.0, 0.2, 0.95f); dr += n(38, o + 2.75, 0.1, 0.25f); dr += n(38, o + 0.75, 0.1, 0.2f)
            val fill = bar == 3 || bar == 7
            for (k in 0 until 8) if (!(fill && k >= 6)) dr += n(if (k == 7 && bar % 2 == 1) 46 else 42, o + k * 0.5, 0.1, if (k % 2 == 0) 0.7f else 0.45f)
        }
        listOf(38, 38, 38, 38).forEachIndexed { i, k -> dr += n(k, 15.0 + i * 0.25, 0.1, 0.55f + 0.1f * i) }
        listOf(50, 50, 47, 47, 45, 43).forEachIndexed { i, k -> dr += n(k, 31.0 + i * 0.167, 0.15, 0.7f + 0.05f * i) }
        dr += n(49, 0.0, 1.0, 0.8f); dr += n(49, 16.0, 1.0, 0.85f); dr += n(49, 32.0, 1.0, 0.95f); dr += n(36, 32.0, 0.2, 1f)
        list += Solo("drums", 100f, "drums.acoustic", dr)
        return list
    }

    fun bands(): List<Band> = listOf(
        // Hasidic wedding: Ahava Rabbah (freygish) on D, klezmer clarinet
        Band("hasidic-wedding", "hasidic.wedding", "hasidic.wedding", 138, 2, ScaleType.SHTAYGER_AHAVA_RABBAH, FloatArray(12),
            listOf(ch(2, ChordType.MAJ), ch(7, ChordType.MIN), ch(0, ChordType.MIN), ch(2, ChordType.MAJ)),
            listOf(ch(7, ChordType.MIN), ch(2, ChordType.MAJ), ch(0, ChordType.MIN), ch(2, ChordType.MAJ)), "klezmer.clarinet",
            mel(t(69, 0.0, 1.0), t(74, 1.0, 1.0), t(72, 2.0, 0.5), t(70, 2.5, 0.5), t(69, 3.0, 1.0),
                t(70, 4.0, 1.0), t(67, 5.0, 0.5), t(69, 5.5, 0.5), t(70, 6.0, 1.0), t(72, 7.0, 1.0),
                t(72, 8.0, 0.5), t(70, 8.5, 0.5), t(69, 9.0, 0.5), t(67, 9.5, 0.5), t(66, 10.0, 1.0), t(67, 11.0, 1.0),
                t(69, 12.0, 3.5)),
            mel(t(74, 0.0, 1.0), t(74, 1.0, 0.5), t(75, 1.5, 0.5), t(74, 2.0, 1.0), t(72, 3.0, 1.0),
                t(70, 4.0, 0.5), t(72, 4.5, 0.5), t(70, 5.0, 0.5), t(69, 5.5, 0.5), t(66, 6.0, 2.0),
                t(67, 8.0, 1.0), t(69, 9.0, 0.5), t(70, 9.5, 0.5), t(72, 10.0, 1.0), t(70, 11.0, 1.0),
                t(69, 12.0, 1.0), t(66, 13.0, 0.5), t(63, 13.5, 0.5), t(62, 14.0, 2.0)), 62),
        // Mizrahi wedding in maqam Rast on C (E and B half-flat; B-flat on the way down), Arabic violin
        Band("mizrahi-rast", "mizrahi.wedding_rast", "mizrahi.wedding_rast", 128, 0, ScaleType.MAQAM_RAST, RAST_C,
            listOf(ch(0), ch(0), ch(5), ch(7)), listOf(ch(0), ch(5), ch(7), ch(0)), "violin.arabic.tarab",
            mel(t(67, 0.0, 1.0), t(69, 1.0, 0.5), t(67, 1.5, 0.5), t(65, 2.0, 0.5), t(64, 2.5, 0.5), t(62, 3.0, 1.0),
                t(64, 4.0, 1.0), t(65, 5.0, 0.5), t(64, 5.5, 0.5), t(62, 6.0, 1.0), t(60, 7.0, 1.0),
                t(65, 8.0, 1.0), t(67, 9.0, 0.5), t(69, 9.5, 0.5), t(70, 10.0, 1.0), t(69, 11.0, 1.0),
                t(67, 12.0, 3.5)),
            mel(t(72, 0.0, 1.0), t(71, 1.0, 0.5), t(72, 1.5, 0.5), t(74, 2.0, 1.0), t(72, 3.0, 1.0),
                t(70, 4.0, 0.5), t(69, 4.5, 0.5), t(67, 5.0, 0.5), t(65, 5.5, 0.5), t(69, 6.0, 2.0),
                t(67, 8.0, 1.0), t(65, 9.0, 0.5), t(64, 9.5, 0.5), t(62, 10.0, 1.0), t(64, 11.0, 1.0),
                t(62, 12.0, 0.5), t(64, 12.5, 0.5), t(62, 13.0, 1.0), t(60, 14.0, 2.0)), 60),
        // classical takht in Bayati on D (E half-flat), Arabic violin
        Band("takht", TAKHT_STYLE_BEFORE, TAKHT_STYLE, 96, 2, ScaleType.MAQAM_BAYATI, BAYATI_D,
            listOf(ch(2), ch(2), ch(7), ch(2)), listOf(ch(2), ch(7), ch(0), ch(2)), "violin.arabic.tarab",
            mel(t(62, 0.0, 1.0), t(64, 1.0, 1.0), t(65, 2.0, 1.0), t(67, 3.0, 1.0),
                t(69, 4.0, 1.5), t(67, 5.5, 0.5), t(65, 6.0, 0.5), t(64, 6.5, 0.5), t(65, 7.0, 1.0),
                t(67, 8.0, 1.0), t(70, 9.0, 0.5), t(69, 9.5, 0.5), t(67, 10.0, 1.0), t(65, 11.0, 1.0),
                t(64, 12.0, 0.5), t(65, 12.5, 0.5), t(64, 13.0, 0.5), t(62, 13.5, 2.5)),
            mel(t(74, 0.0, 2.0), t(72, 2.0, 0.5), t(70, 2.5, 0.5), t(69, 3.0, 1.0),
                t(70, 4.0, 1.0), t(69, 5.0, 0.5), t(67, 5.5, 0.5), t(69, 6.0, 2.0),
                t(72, 8.0, 1.0), t(70, 9.0, 0.5), t(69, 9.5, 0.5), t(67, 10.0, 1.0), t(65, 11.0, 1.0),
                t(67, 12.0, 0.5), t(65, 12.5, 0.5), t(64, 13.0, 1.0), t(62, 14.0, 2.0)), 62),
        // Levantine dabke in Bayati on D, mizmar
        Band("dabke", "oriental.dabke", "oriental.dabke", 132, 2, ScaleType.MAQAM_BAYATI, BAYATI_D,
            listOf(ch(2), ch(2), ch(0), ch(2)), listOf(ch(2), ch(7), ch(0), ch(2)), "mizmar",
            mel(t(69, 0.0, 0.5), t(69, 0.5, 0.5), t(70, 1.0, 0.5), t(69, 1.5, 0.5), t(67, 2.0, 1.0), t(65, 3.0, 1.0),
                t(67, 4.0, 0.5), t(69, 4.5, 0.5), t(67, 5.0, 0.5), t(65, 5.5, 0.5), t(64, 6.0, 1.0), t(62, 7.0, 1.0),
                t(64, 8.0, 0.5), t(65, 8.5, 0.5), t(67, 9.0, 1.0), t(65, 10.0, 0.5), t(64, 10.5, 0.5), t(60, 11.0, 1.0),
                t(62, 12.0, 2.0), t(62, 14.0, 0.5), t(64, 14.5, 0.5), t(65, 15.0, 1.0)),
            mel(t(74, 0.0, 1.0), t(72, 1.0, 0.5), t(70, 1.5, 0.5), t(69, 2.0, 1.0), t(70, 3.0, 1.0),
                t(67, 4.0, 1.0), t(69, 5.0, 0.5), t(70, 5.5, 0.5), t(69, 6.0, 1.0), t(67, 7.0, 1.0),
                t(72, 8.0, 0.5), t(70, 8.5, 0.5), t(69, 9.0, 0.5), t(67, 9.5, 0.5), t(65, 10.0, 1.0), t(64, 11.0, 1.0),
                t(65, 12.0, 0.5), t(64, 12.5, 0.5), t(62, 13.0, 3.0)), 62),
    )

    data class Timeline(val cmds: List<Triple<Long, Int, Pair<Int, Int>>>, val aStart: Long, val bStart: Long, val bodyEnd: Long, val endTick: Long)

    /** The command timeline (as SongTimeline in the guided song): intro, Main A, fill into Main B, ending. */
    fun timeline(b: Band, style: BandStyle): Timeline {
        val bar = style.barTicks.toLong()
        val beat = bar / style.beatsPerBar
        val introBars = (style.section(SectionKind.INTRO, 1) ?: style.section(SectionKind.INTRO))?.bars ?: 0
        val endingBars = (style.section(SectionKind.ENDING, 1) ?: style.section(SectionKind.ENDING))?.bars ?: 0
        val secBars = maxOf(1L, (16L * B + bar / 2) / bar)   // 16 quarter beats per section, in the style's bars
        val cmds = ArrayList<Triple<Long, Int, Pair<Int, Int>>>()
        fun cmd(t: Long, c: Int, a: Int = 0, x: Int = 0) { cmds += Triple(t, c, a to x) }
        // after side only: the band's human timing at the passage's tempo (absent in v0.1.12)
        offlineTempoCmd?.let { cmd(0, it, b.tempo) }
        cmd(0, ArrangerApi.CMD_SCALE, b.root, b.scale.mask(Descent.AUTO))
        cmd(0, ArrangerApi.CMD_CHORD, ChordDetector.pack(b.chordsA[0]))
        cmd(0, ArrangerApi.CMD_VARIATION, 0, 0)
        cmd(0, ArrangerApi.CMD_START, if (introBars > 0) 1 else 0, if (introBars > 0) 1 else 0)
        val aStart = introBars * bar
        val bStart = aStart + secBars * bar
        val bodyEnd = bStart + secBars * bar
        b.chordsA.forEachIndexed { i, c -> cmd(aStart + i * 4L * B, ArrangerApi.CMD_CHORD, ChordDetector.pack(c)) }
        cmd(bStart - bar + beat / 4, ArrangerApi.CMD_VARIATION, 1, 1)   // fill in the last bar of A, then Main B
        b.chordsB.forEachIndexed { i, c -> cmd(bStart + i * 4L * B, ArrangerApi.CMD_CHORD, ChordDetector.pack(c)) }
        if (endingBars > 0) {
            cmd(bodyEnd - bar + beat / 4, ArrangerApi.CMD_STOP, 1, 1)
            cmd(bodyEnd, ArrangerApi.CMD_CHORD, ChordDetector.pack(b.chordsA[0]))
        } else cmd(bodyEnd, ArrangerApi.CMD_STOP, 0, 0)
        return Timeline(cmds.sortedBy { it.first }, aStart, bStart, bodyEnd, bodyEnd + endingBars * bar + bar)
    }

    private val offlineTempoCmd: Int? = runCatching { ArrangerApi::class.java.getField("CMD_OFFLINE_TEMPO").getInt(null) }.getOrNull()

    /** The band's parts as notes (index = style part), arranged offline by the engine this test links. */
    fun arrange(b: Band, style: BandStyle, tl: Timeline): Map<Int, List<Note>> {
        val ev = NativeEngine.nativeArrangeOffline(StyleEncoder.encode(style), tl.cmds.map { it.first }.toLongArray(),
            tl.cmds.flatMap { listOf(it.second, it.third.first, it.third.second) }.toIntArray(), tl.endTick) ?: error("style ${style.id} rejected")
        val open = HashMap<Long, Pair<Long, Float>>()
        val notes = HashMap<Int, ArrayList<Note>>()
        var i = 0
        while (i + 4 < ev.size) {
            val tick = ev[i]; val part = ev[i + 1].toInt(); val note = ev[i + 2].toInt(); val on = ev[i + 3] == 1L; val vel = ev[i + 4] / 1000f
            val key = (part.toLong() shl 8) or note.toLong()
            open.remove(key)?.let { (s, v) -> notes.getOrPut(part) { ArrayList() } += Note(note, s, maxOf(30, tick - s), v) }
            if (on) open[key] = tick to vel
            i += 5
        }
        return notes
    }

    private fun StringBuilder.track(slot: Int, id: String, mix: Map<TrackParam, Float>, notes: List<Note>) {
        val preset = Presets.byId(id) ?: error("no preset $id")
        append("track $slot $id\n")
        val params = preset.toParamMap().toMutableMap()
        mix.forEach { (k, v) -> params[k.name] = v }
        params.forEach { (k, v) -> append("param $k $v\n") }
        notes.sortedWith(compareBy({ it.start }, { it.pitch })).forEach { append("note ${it.start} ${it.length} ${it.pitch} ${it.velocity}\n") }
    }

    /** Writes the spec; [before] = the v0.1.12 style ids (run in a v0.1.12 checkout). */
    fun write(file: File, before: Boolean, header: String = "") {
        val sb = StringBuilder()
        header.lines().filter { it.isNotBlank() }.forEach { sb.append("# $it\n") }
        for (s in solos()) {
            val end = s.notes.maxOf { it.end }
            sb.append("demo ${s.name} ${s.tempo} ${(end / B + 1) * B} ${FloatArray(12).joinToString(" ")}\n")
            sb.track(0, s.preset, emptyMap(), s.notes)
            sb.append("end\n")
        }
        for (b in bands()) {
            val id = if (before) b.styleBefore else b.styleAfter
            val style = StyleLibrary.byId(id) ?: error("no style $id")
            val tl = timeline(b, style)
            val parts = arrange(b, style, tl)
            sb.append("# ${b.name}: style $id, ${style.beatsPerBar}/${style.beatUnit}, intro ${tl.aStart / style.barTicks} bars, " +
                "A at ${tl.aStart}, B at ${tl.bStart}, ending at ${tl.bodyEnd}, lead ${b.lead}\n")
            sb.append("demo ${b.name} ${b.tempo.toFloat()} ${tl.endTick} ${b.tuning.joinToString(" ")}\n")
            var slot = 0
            style.parts.forEachIndexed { idx, part ->
                val ns = parts[idx].orEmpty()
                if (ns.isEmpty()) return@forEachIndexed
                sb.track(slot++, part.presetId, mapOf(TrackParam.VOLUME_DB to part.volumeDb, TrackParam.PAN to part.pan), ns)
            }
            val lead = b.melodyA.map { it.copy(start = it.start + tl.aStart) } + b.melodyB.map { it.copy(start = it.start + tl.bStart) } +
                Note(b.last, tl.bodyEnd, minOf(tl.endTick - tl.bodyEnd - B / 2, 4L * B), 0.8f)
            sb.track(slot, b.lead, mapOf(TrackParam.VOLUME_DB to -2f, TrackParam.PAN to 0.1f), lead)
            sb.append("end\n")
        }
        file.parentFile.mkdirs()
        file.writeText(sb.toString())
    }
}
