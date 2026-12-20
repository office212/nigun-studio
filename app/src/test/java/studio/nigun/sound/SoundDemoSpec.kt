package studio.nigun.sound

import java.io.File
import studio.nigun.audio.MasterParam
import studio.nigun.audio.TrackParam
import studio.nigun.instruments.Presets
import studio.nigun.model.DemoProject
import studio.nigun.model.Note
import studio.nigun.model.PPQ

/**
 * The passages of docs/SOUND.md's before/after demos, written as plain-text specs that
 * scripts/demos/render_spec.cpp renders with a given engine build (this round's, and v0.1.9's).
 *
 *   demo <name> <tempo> <ticks> <12 tuning cents>
 *   master <NAME> <value>
 *   track <slot> <preset id>
 *   param <NAME> <value>
 *   note <tick> <length> <key> <velocity>
 *   end
 *
 * "before" uses the presets v0.1.9 played for the same parts: the synthesised instruments that this
 * round replaced by recordings are still in the app under new ids, with unchanged parameters.
 */
object SoundDemoSpec {
    private const val B = PPQ
    private fun n(p: Int, beat: Double, len: Double, v: Float) = Note(p, (beat * B).toLong(), (len * B).toLong(), v)

    /** v0.1.9 equivalents of presets that are sampled now. */
    val before = mapOf(
        "piano.grand" to "piano.modal", "piano.bright" to "piano.modal.bright",
        "str.ensemble" to "str.ensemble.analog", "str.slow" to "str.slow.analog", "str.cello" to "str.cello.analog",
        "gtr.nylon" to "gtr.nylon.model", "wind.clarinet.sampled" to "wind.clarinet",
    )

    data class Part(val preset: String, val notes: List<Note>, val mix: Map<TrackParam, Float> = emptyMap())
    data class Demo(val name: String, val tempo: Float, val bars: Int, val parts: List<Part>, val tuning: FloatArray = FloatArray(12),
                    val master: Map<MasterParam, Float> = emptyMap())

    private val rast = FloatArray(12).also { it[4] = -50f; it[11] = -50f }   // maqam Rast on C: E and B half-flat

    fun demos(): List<Demo> {
        val list = ArrayList<Demo>()
        // piano: a ballad phrase, low chords and a singing line, soft to strong
        val pno = ArrayList<Note>()
        listOf(listOf(45, 52, 57, 60, 64), listOf(41, 48, 53, 57, 60), listOf(43, 50, 55, 59, 62), listOf(40, 47, 52, 56, 59)).forEachIndexed { b, c ->
            c.forEachIndexed { i, k -> pno += n(k, b * 4.0 + i * 0.25, 3.6 - i * 0.25, 0.45f + 0.08f * b) }
        }
        listOf(76 to 0.0, 74 to 1.0, 72 to 1.5, 76 to 2.0, 77 to 4.0, 76 to 5.0, 72 to 6.0, 74 to 8.0, 79 to 9.0, 77 to 10.0, 76 to 11.0,
            71 to 12.0, 72 to 13.0, 74 to 14.0, 76 to 14.5).forEach { (k, t) -> pno += n(k, t + 0.5, 0.9, 0.55f + (t / 30).toFloat()) }
        pno += n(33, 16.0, 3.0, 0.8f); pno += n(45, 16.0, 3.0, 0.75f); pno += n(64, 16.0, 3.0, 0.7f); pno += n(69, 16.0, 3.0, 0.75f); pno += n(81, 16.0, 3.0, 0.8f)
        list += Demo("piano", 76f, 5, listOf(Part("piano.grand", pno)))
        // strings: a slow chord progression with a moving top voice
        val str = ArrayList<Note>()
        listOf(listOf(38, 50, 57, 62, 65), listOf(34, 46, 53, 62, 65), listOf(36, 48, 55, 64, 67), listOf(33, 45, 57, 61, 64)).forEachIndexed { b, c ->
            c.forEach { str += n(it, b * 4.0, 3.9, 0.7f) }
        }
        str += n(69, 0.0, 2.0, 0.6f); str += n(70, 2.0, 2.0, 0.65f); str += n(72, 8.0, 4.0, 0.7f); str += n(73, 12.0, 4.0, 0.75f)
        list += Demo("strings", 70f, 4, listOf(Part("str.ensemble", str)))
        // drums: pop/rock groove with ghost notes, open hats, a tom fill and a crash
        val dr = ArrayList<Note>()
        for (bar in 0 until 4) {
            val o = bar * 4.0
            listOf(0.0, 1.75, 2.5).forEach { dr += n(36, o + it, 0.2, if (it == 0.0) 1f else 0.85f) }
            dr += n(38, o + 1.0, 0.2, 0.95f); dr += n(38, o + 3.0, 0.2, 0.95f); dr += n(38, o + 2.75, 0.1, 0.25f); dr += n(38, o + 0.75, 0.1, 0.2f)
            for (k in 0 until 8) if (!(bar == 3 && k >= 6)) dr += n(if (k == 7 && bar == 1) 46 else 42, o + k * 0.5, 0.1, if (k % 2 == 0) 0.7f else 0.45f)
        }
        listOf(50, 50, 47, 47, 45, 43).forEachIndexed { i, k -> dr += n(k, 15.0 + i * 0.167, 0.15, 0.7f + 0.05f * i) }
        dr += n(49, 0.0, 1.0, 0.8f); dr += n(49, 16.0, 1.0, 0.9f); dr += n(36, 16.0, 0.2, 1f)
        list += Demo("drums", 100f, 5, listOf(Part("drums.acoustic", dr)))
        // darbuka: maqsum with ornaments
        val db = ArrayList<Note>()
        for (bar in 0 until 4) {
            val o = bar * 4.0
            db += n(84, o, 0.2, 1f); db += n(85, o + 0.5, 0.1, 0.8f); db += n(86, o + 0.75, 0.1, 0.45f); db += n(85, o + 1.5, 0.1, 0.85f)
            db += n(84, o + 2.0, 0.2, 0.95f); db += n(86, o + 2.5, 0.1, 0.5f); db += n(85, o + 3.0, 0.1, 0.85f); db += n(86, o + 3.25, 0.1, 0.4f)
            db += n(85, o + 3.5, 0.1, 0.7f); if (bar % 2 == 1) db += n(87, o + 3.75, 0.1, 0.8f)
        }
        list += Demo("darbuka", 100f, 4, listOf(Part("perc.darbuka", db)))
        // oud: a taqsim-like phrase in Rast (quarter-flat E and B)
        val oud = listOf(n(60, 0.0, 0.5, 0.85f), n(62, 0.5, 0.5, 0.7f), n(64, 1.0, 1.0, 0.8f), n(65, 2.0, 0.5, 0.7f), n(67, 2.5, 1.5, 0.85f),
            n(65, 4.0, 0.25, 0.6f), n(64, 4.25, 0.25, 0.6f), n(62, 4.5, 0.5, 0.7f), n(64, 5.0, 0.5, 0.75f), n(60, 5.5, 1.5, 0.8f),
            n(67, 7.0, 0.5, 0.8f), n(69, 7.5, 0.5, 0.75f), n(70, 8.0, 0.5, 0.8f), n(71, 8.5, 0.5, 0.75f), n(72, 9.0, 2.0, 0.9f),
            n(71, 11.0, 0.25, 0.6f), n(69, 11.25, 0.25, 0.6f), n(67, 11.5, 1.0, 0.75f), n(48, 12.5, 0.5, 0.9f), n(60, 13.0, 2.0, 0.85f))
        list += Demo("oud", 84f, 4, listOf(Part("world.oud", oud)), rast)
        // qanun: fast runs up and down Rast, then a tremolo-like repeated note and chord
        val qn = ArrayList<Note>()
        val scale = listOf(60, 62, 64, 65, 67, 69, 71, 72, 74, 76, 77, 79)
        scale.forEachIndexed { i, k -> qn += n(k, i * 0.25, 0.3, 0.75f) }
        scale.reversed().forEachIndexed { i, k -> qn += n(k, 3.0 + i * 0.25, 0.3, 0.7f) }
        for (i in 0 until 12) qn += n(72, 6.0 + i * 0.125, 0.15, if (i % 2 == 0) 0.8f else 0.6f)
        listOf(48, 55, 60, 64, 67).forEachIndexed { i, k -> qn += n(k, 8.0 + i * 0.06, 2.5, 0.85f) }
        list += Demo("qanun", 96f, 3, listOf(Part("world.qanun", qn)), rast)
        // ney: long breathy notes with rises, Rast
        val ney = listOf(n(67, 0.0, 2.0, 0.7f), n(69, 2.0, 1.0, 0.75f), n(71, 3.0, 1.0, 0.8f), n(72, 4.0, 3.0, 0.85f),
            n(71, 7.0, 0.5, 0.7f), n(69, 7.5, 0.5, 0.65f), n(67, 8.0, 2.0, 0.75f), n(65, 10.0, 1.0, 0.7f), n(64, 11.0, 3.0, 0.75f))
        list += Demo("ney", 72f, 4, listOf(Part("wind.ney", ney)), rast)
        // band: a Mizrahi-pop passage in A minor (piano, strings, nylon guitar, bass, drums, darbuka, oud lead)
        val chords = listOf(listOf(57, 60, 64), listOf(53, 57, 60), listOf(55, 59, 62), listOf(52, 56, 59))
        val roots = listOf(45, 41, 43, 40)
        val piano = ArrayList<Note>(); val strings = ArrayList<Note>(); val gtr = ArrayList<Note>(); val bass = ArrayList<Note>()
        val drums = ArrayList<Note>(); val darb = ArrayList<Note>()
        for (bar in 0 until 8) {
            val o = bar * 4.0; val c = chords[bar % 4]; val r = roots[bar % 4]
            c.forEach { k -> piano += n(k + 12, o, 0.9, 0.6f); piano += n(k + 12, o + 1.5, 0.4, 0.5f); piano += n(k + 12, o + 2.5, 1.2, 0.55f) }
            c.forEach { k -> strings += n(k, o, 3.95, 0.55f) }; strings += n(r + 12, o, 3.95, 0.55f)
            for (s in 0 until 8) gtr += n(c[s % 3] + (if (s % 4 == 3) 12 else 0), o + s * 0.5, 0.45, if (s % 2 == 0) 0.6f else 0.45f)
            bass += n(r, o, 0.9, 0.9f); bass += n(r, o + 1.5, 0.4, 0.7f); bass += n(r + 7, o + 2.0, 0.9, 0.8f); bass += n(r + 12, o + 3.5, 0.4, 0.6f)
            drums += n(36, o, 0.2, 1f); drums += n(36, o + 2.0, 0.2, 0.9f); drums += n(38, o + 1.0, 0.2, 0.9f); drums += n(38, o + 3.0, 0.2, 0.95f)
            for (k in 0 until 8) drums += n(42, o + k * 0.5, 0.1, if (k % 2 == 0) 0.6f else 0.4f)
            darb += n(84, o, 0.2, 0.9f); darb += n(85, o + 0.5, 0.1, 0.7f); darb += n(85, o + 1.5, 0.1, 0.75f); darb += n(84, o + 2.0, 0.2, 0.85f)
            darb += n(86, o + 2.5, 0.1, 0.45f); darb += n(85, o + 3.0, 0.1, 0.75f); darb += n(86, o + 3.5, 0.1, 0.5f)
        }
        drums += n(49, 0.0, 1.0, 0.8f); drums += n(49, 16.0, 1.0, 0.8f)
        val lead = listOf(76 to 2.0, 77 to 0.5, 76 to 0.5, 74 to 1.0, 72 to 2.0, 71 to 1.0, 72 to 1.0, 74 to 2.0, 76 to 1.0, 69 to 3.0,
            72 to 1.0, 74 to 1.0, 76 to 2.0, 79 to 1.0, 77 to 1.0, 76 to 2.0, 74 to 1.0, 72 to 1.0, 71 to 2.0, 69 to 4.0)
        var t = 0.0
        val oudLead = lead.map { (k, len) -> n(k, t, len * 0.95, 0.8f).also { t += len } }
        list += Demo("band", 104f, 8, listOf(
            Part("piano.grand", piano, mapOf(TrackParam.VOLUME_DB to -6f, TrackParam.PAN to -0.15f)),
            Part("str.ensemble", strings, mapOf(TrackParam.VOLUME_DB to -9f, TrackParam.PAN to 0.2f)),
            Part("gtr.nylon", gtr, mapOf(TrackParam.VOLUME_DB to -9f, TrackParam.PAN to -0.35f)),
            Part("bass.finger", bass, mapOf(TrackParam.VOLUME_DB to -3f)),
            Part("drums.acoustic", drums, mapOf(TrackParam.VOLUME_DB to -4f)),
            Part("perc.darbuka", darb, mapOf(TrackParam.VOLUME_DB to -7f, TrackParam.PAN to 0.3f)),
            Part("world.oud", oudLead, mapOf(TrackParam.VOLUME_DB to -3f, TrackParam.PAN to 0.1f)),
        ))
        // the app's own demo song, unchanged
        val d = DemoProject.build(false)
        list += Demo("demo-song", d.tempo, 8, d.tracks.map { tr ->
            Part(tr.presetId!!, tr.clips.flatMap { it.notes }, TrackParam.entries.filter { tr.params[it.name] != null && it in mixParams }
                .associateWith { tr.param(it) })
        }, master = MasterParam.entries.filter { d.master[it.name] != null }.associateWith { d.master[it.name]!! })
        return list
    }

    private val mixParams = setOf(TrackParam.VOLUME_DB, TrackParam.PAN, TrackParam.SEND_A, TrackParam.SEND_B)

    /** Writes the spec; `old` = render with the v0.1.9 preset equivalents. */
    fun write(file: File, old: Boolean) {
        val sb = StringBuilder()
        for (d in demos()) {
            val ticks = d.bars * 4L * PPQ
            sb.append("demo ${d.name} ${d.tempo} $ticks ${d.tuning.joinToString(" ")}\n")
            d.master.forEach { (k, v) -> sb.append("master ${k.name} $v\n") }
            d.parts.forEachIndexed { slot, part ->
                val id = if (old) before[part.preset] ?: part.preset else part.preset
                val preset = Presets.byId(id) ?: error("no preset $id")
                sb.append("track $slot $id\n")
                val params = preset.toParamMap().toMutableMap()
                part.mix.forEach { (k, v) -> params[k.name] = v }
                if (old) params.remove(TrackParam.SMP_SET.name)
                params.forEach { (k, v) -> sb.append("param $k $v\n") }
                part.notes.sortedBy { it.start }.forEach { sb.append("note ${it.start} ${it.length} ${it.pitch} ${it.velocity}\n") }
            }
            sb.append("end\n")
        }
        file.parentFile.mkdirs()
        file.writeText(sb.toString())
    }
}
