package studio.nigun.ui.wizard

import studio.nigun.arranger.ArrangerApi
import studio.nigun.arranger.BandStyle
import studio.nigun.arranger.Chord
import studio.nigun.arranger.ChordDetector
import studio.nigun.arranger.ChordType
import studio.nigun.arranger.StyleEncoder
import studio.nigun.arranger.StyleLibrary
import studio.nigun.arranger.Takht
import studio.nigun.arranger.TakhtMaqam
import studio.nigun.audio.NativeEngine
import studio.nigun.audio.TrackParam
import studio.nigun.composer.ArabicForm
import studio.nigun.composer.ComposerForm
import studio.nigun.composer.FormPiece
import studio.nigun.composer.FormSection
import studio.nigun.composer.Forms
import studio.nigun.instruments.Presets
import studio.nigun.model.Clip
import studio.nigun.model.ClipKind
import studio.nigun.model.Note
import studio.nigun.model.Project
import studio.nigun.model.ProjectFactory
import studio.nigun.model.newId

/**
 * The guided song's Arabic forms: the melody from [Forms] (a starting point to edit) and the band
 * arranged offline by the engine section by section: khana on Main B, taslim on Main C, a fill into
 * each change, the band modulating with a modulating khana; a 3/4 last khana gets its own takht. A
 * taqsim gets no clocked band: a drone track that follows the taqsim's sections (tonic, ghammaz,
 * the modulation's tonic) and a cello on the tonic.
 */
object FormBuilder {
    fun piece(plan: SongPlan, form: ArabicForm): FormPiece {
        val info = TakhtMaqam.forScale(plan.scale) ?: TakhtMaqam.byId("bayati")!!
        return Forms.build(form, info, plan.root)
    }

    fun build(plan: SongPlan, form: ArabicForm, name: String, hebrew: Boolean, melodyPresetId: String, now: Long): SongBuilder.Result? =
        buildPiece(piece(plan, form), name, hebrew, melodyPresetId, now)

    /**
     * A project from a composed piece (any [studio.nigun.composer.ComposerForm]): the melody track, and
     * the band arranged offline ([band]) or, for a taqsim, the drone that follows its sections.
     */
    fun buildPiece(pc: FormPiece, name: String, hebrew: Boolean, melodyPresetId: String, now: Long, band: Boolean = true): SongBuilder.Result? {
        val info = TakhtMaqam.byId(pc.maqamId)
        val first = pc.sections.first()
        val end = pc.endTick + 2 * 960L * 4
        var p = Project(id = newId(), name = name, createdAt = now, modifiedAt = now, tempo = pc.tempo.toFloat(),
            timeSigNum = first.num, timeSigDen = first.den, keyRoot = pc.root, scale = pc.scale)
        val partNotes = LinkedHashMap<Triple<String, String, String>, MutableList<Note>>()   // (preset, en, he) -> notes
        fun add(preset: String, en: String, he: String, ns: List<Note>) { partNotes.getOrPut(Triple(preset, en, he)) { ArrayList() } += ns }
        if (pc.form == ComposerForm.TAQSIM && info != null) {
            for (s in pc.sections) {
                val m = TakhtMaqam.byId(s.maqamId) ?: info
                val root = if (s.kind == "ghammaz" || s.kind == "upper") s.root + TakhtMaqam.ghammazSemi(m) else s.root
                val len = s.endTick - s.startTick
                add("str.slow", "Drone", "דרון", listOf(Note(48 + Math.floorMod(root, 12), s.startTick, len, 0.4f), Note(48 + Math.floorMod(root, 12) + 7, s.startTick, len, 0.32f)))
                add("cello.arabic", "Cello", "צ'לו", listOf(Note(36 + Math.floorMod(s.root, 12), s.startTick, len, 0.45f)))
            }
        } else if (band) {
            // runs of sections in one meter share a band
            var i = 0
            while (i < pc.sections.size) {
                var j = i
                while (j + 1 < pc.sections.size && pc.sections[j + 1].num == pc.sections[i].num && pc.sections[j + 1].den == pc.sections[i].den) j++
                val run = pc.sections.subList(i, j + 1)
                val style = styleFor(pc.form, info, run.first()) ?: return null
                for ((part, ns) in arrange(style, run, pc)) {
                    val sp = style.parts[part]
                    add(sp.presetId, sp.nameEn, sp.nameHe, ns)
                }
                i = j + 1
            }
        }
        for ((key, ns) in partNotes) {
            val (presetId, en, he) = key
            val preset = Presets.byId(presetId) ?: Presets.defaultInstrument
            val (withTrack, t) = ProjectFactory.addTrack(p, preset, hebrew)
            if (t == null) { p = withTrack; continue }
            val clip = Clip(newId(), ClipKind.MIDI, 0, end, name = if (hebrew) he else en, notes = ns.sortedBy { it.start })
            p = withTrack.updateTrack(t.id) { tt -> tt.copy(name = if (hebrew) he else en, clips = listOf(clip)) }
        }
        val mp = Presets.byId(melodyPresetId) ?: Presets.defaultInstrument
        val (withMelody, mt) = ProjectFactory.addTrack(p, mp, hebrew)
        p = withMelody
        if (mt != null) p = p.updateTrack(mt.id) { tt -> tt.copy(clips = listOf(Clip(newId(), ClipKind.MIDI, 0, end, name = (if (hebrew) pc.form.he else pc.form.en), notes = pc.notes))) }
        p = p.copy(loopEnabled = false, loopEnd = end)
        return SongBuilder.Result(p, mt?.id)
    }

    /** The takht for a run of sections: the form's style in its maqam; a 3/4 run on sama'i darij. */
    internal fun styleFor(form: ComposerForm, info: studio.nigun.model.MaqamInfo?, s: FormSection): BandStyle? {
        if (info != null && form.arabic != null && s.num == 3 && s.den == 4) return Takht.build(Takht.Spec("takht.samai_darij", "Sama'i darij", "סמאעי דארג'", "samai_darij", info.id,
            "", "", tempo = 132), info, "@" + info.id)
        val base = form.styleId ?: return null
        return StyleLibrary.byId(info?.let { StyleLibrary.inMaqam(base, it.id) } ?: base)
    }

    /** The band's notes for [run] (ticks of the piece), per part index of [style]. */
    internal fun arrange(style: BandStyle, run: List<FormSection>, pc: FormPiece): Map<Int, List<Note>> {
        val start = run.first().startTick
        val bar = style.barTicks.toLong()
        val cmds = ArrayList<Triple<Long, Int, Pair<Int, Int>>>()
        val home = TakhtMaqam.byId(pc.maqamId)
        fun mask(m: studio.nigun.model.MaqamInfo) = m.scale.mask(studio.nigun.model.Descent.AUTO)
        val homeMask = home?.let { mask(it) } ?: pc.scale.mask(studio.nigun.model.Descent.AUTO)
        cmds += Triple(0L, ArrangerApi.CMD_OFFLINE_TEMPO, pc.tempo to 0)
        cmds += Triple(0L, ArrangerApi.CMD_SCALE, pc.root to homeMask)
        cmds += Triple(0L, ArrangerApi.CMD_CHORD, ChordDetector.pack(Chord(pc.root, ChordType.ROOT)) to 0)
        cmds += Triple(0L, ArrangerApi.CMD_VARIATION, (if (run.first().kind == "taslim") 2 else 1) to 0)
        cmds += Triple(0L, ArrangerApi.CMD_START, 0 to 0)
        var cur = pc.maqamId
        for ((k, s) in run.withIndex()) {
            val at = s.startTick - start
            if (k > 0) cmds += Triple(at - bar + bar / 8, ArrangerApi.CMD_VARIATION, (if (s.kind == "taslim" || s.kind == "qafla") 2 else 1) to 1)
            if (s.maqamId != cur) {
                // the band modulates with the section (lands on its first bar line)
                val m = TakhtMaqam.byId(s.maqamId) ?: home ?: continue
                cmds += Triple(maxOf(0L, at - bar / 2), ArrangerApi.CMD_STAGE, 12 to ChordDetector.pack(Chord(s.root, ChordType.ROOT)))
                cmds += Triple(maxOf(0L, at - bar / 2), ArrangerApi.CMD_MODULATE, s.root to mask(m))
                cur = s.maqamId
            }
        }
        // the piece's own chords (Hasidic forms), when it has them
        for (c in pc.chords) if (c.tick >= start && c.tick < run.last().endTick) {
            val type = runCatching { ChordType.valueOf(c.type) }.getOrDefault(ChordType.MAJ)
            cmds += Triple(c.tick - start, ArrangerApi.CMD_CHORD, ChordDetector.pack(Chord(c.root, type)) to 0)
        }
        val len = run.last().endTick - start
        cmds += Triple(len - bar + bar / 8, ArrangerApi.CMD_STOP, 1 to 1)
        val sorted = cmds.sortedBy { it.first }
        val ev = NativeEngine.nativeArrangeOffline(StyleEncoder.encode(style), sorted.map { it.first }.toLongArray(),
            sorted.flatMap { listOf(it.second, it.third.first, it.third.second) }.toIntArray(), len + bar) ?: return emptyMap()
        val open = HashMap<Long, Pair<Long, Float>>()
        val out = HashMap<Int, ArrayList<Note>>()
        var i = 0
        while (i + 4 < ev.size) {
            val tick = ev[i]; val part = ev[i + 1].toInt(); val note = ev[i + 2].toInt(); val on = ev[i + 3] == 1L; val vel = ev[i + 4] / 1000f
            val key = (part.toLong() shl 8) or note.toLong()
            open.remove(key)?.let { (s, v) -> out.getOrPut(part) { ArrayList() } += Note(note, start + s, maxOf(30, tick - s), v) }
            if (on) open[key] = tick to vel
            i += 5
        }
        return out
    }
}
