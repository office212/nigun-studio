package studio.nigun.audio.hum

import kotlin.math.abs
import studio.nigun.arranger.Chord
import studio.nigun.arranger.ChordType
import studio.nigun.arranger.StyleGroup
import studio.nigun.arranger.StyleLibrary
import studio.nigun.arranger.TakhtMaqam
import studio.nigun.audio.TrackParam
import studio.nigun.model.Clip
import studio.nigun.model.ClipKind
import studio.nigun.model.Project
import studio.nigun.model.ProjectFactory
import studio.nigun.model.SampleRef
import studio.nigun.model.ScaleType
import studio.nigun.model.newId
import studio.nigun.ui.wizard.SongBlock
import studio.nigun.ui.wizard.SongBuilder
import studio.nigun.ui.wizard.SongPart
import studio.nigun.ui.wizard.SongPlan

/** Hasidic (shtayger, major, minor: klezmer band) or Mizrahi (maqam: takht, darbuka, qanun). */
enum class HumFlavor { HASIDIC, MIZRAHI }

/**
 * Hum a song, step 5: dress the melody. Chords (or maqam centres) bar by bar from the melody's own notes,
 * a band style that fits its tempo and meter, and a form: the band's intro, the melody twice or more
 * (a different variation each time, a fill into each), the band's ending. Built by the guided song's
 * offline arranger (SongBuilder), so it is a normal project to edit and export.
 */
object HumSong {
    /** maqam material (any quarter tone, or a maqam scale) -> Mizrahi; shtaygers, major, minor -> Hasidic */
    fun flavorFor(scale: ScaleType): HumFlavor = if (scale.isMaqam || scale.hasQuarterTones) HumFlavor.MIZRAHI else HumFlavor.HASIDIC

    /**
     * The same notes under the name each tradition gives them: Ahava Rabbah is Hijaz, natural minor is the
     * Nahawand family's lower form, major is Ajam. Quarter-tone maqamat keep their name in both.
     */
    fun scaleFor(scale: ScaleType, flavor: HumFlavor): ScaleType = when (flavor) {
        HumFlavor.MIZRAHI -> when (scale) {
            ScaleType.SHTAYGER_AHAVA_RABBAH -> ScaleType.MAQAM_HIJAZ
            ScaleType.HARMONIC_MINOR -> ScaleType.MAQAM_NAHAWAND
            ScaleType.PHRYGIAN -> ScaleType.MAQAM_KURD
            else -> scale
        }
        HumFlavor.HASIDIC -> when (scale) {
            ScaleType.MAQAM_HIJAZ -> ScaleType.SHTAYGER_AHAVA_RABBAH
            ScaleType.MAQAM_NAHAWAND -> ScaleType.HARMONIC_MINOR
            ScaleType.MAQAM_KURD -> ScaleType.PHRYGIAN
            else -> scale
        }
    }

    /** Styles offered for a flavor (quarter-note meters only: the melody's bars are counted in quarters). */
    fun styles(flavor: HumFlavor, scale: ScaleType): List<String> {
        val maqamId = TakhtMaqam.forScale(scale)?.id
        val ids = when (flavor) {
            HumFlavor.HASIDIC -> listOf("hasidic.wedding", "hasidic.freylekhs", "klezmer.bulgar", "hasidic.waltz", "hasidic.slow_nigun")
            HumFlavor.MIZRAHI -> listOf("takht.classic", "takht.wahda", "wedding.levant", "mizrahi.maqsum", "oriental.baladi", "mizrahi.synth_maqam", "oriental.ballad_nahawand")
                .map { id -> maqamId?.let { StyleLibrary.inMaqam(id, it) } ?: id }
        }
        return ids.filter { id -> StyleLibrary.byId(id)?.let { it.beatUnit == 4 && !it.rubato } == true }
    }

    /** The style the app picks: by tempo and meter (3/4 -> waltz or slow nigun). */
    fun defaultStyle(flavor: HumFlavor, scale: ScaleType, bpm: Float, beatsPerBar: Int): String {
        val all = styles(flavor, scale)
        fun pick(vararg prefs: String) = prefs.firstNotNullOfOrNull { p -> all.firstOrNull { it == p || it.startsWith("$p@") } } ?: all.first()
        return when (flavor) {
            HumFlavor.HASIDIC -> when {
                beatsPerBar == 3 -> if (bpm < 110) pick("hasidic.slow_nigun") else pick("hasidic.waltz")
                bpm >= 112 -> pick("hasidic.wedding")
                else -> pick("klezmer.bulgar", "hasidic.wedding")
            }
            HumFlavor.MIZRAHI -> when {
                bpm >= 122 -> pick("wedding.levant", "takht.classic")
                bpm < 82 -> pick("takht.wahda", "takht.classic")
                else -> pick("takht.classic")
            }
        }
    }

    /**
     * One chord per bar from the melody notes in it (longer notes and notes on strong beats count more):
     * for a maqam, the takht's centres (the tonic, or the ghammaz when the bar lives in the upper jins),
     * played as single-note ROOT chords so the band drones and moves in the maqam; for other scales the
     * scale's own triads (freygish: I, bII, iv, vii), with a pull toward I, IV and V and the tonic at both ends.
     */
    fun chords(tr: Transcription, scale: ScaleType, root: Int, beatsPerBar: Int): List<Chord> {
        val bars = tr.bars
        val beat = tr.barTicks / beatsPerBar
        val perBar = (0 until bars).map { b -> tr.notes.filter { it.note.start / tr.barTicks == b.toLong() || (it.note.start < b * tr.barTicks && it.note.end > b * tr.barTicks) } }
        fun weight(m: MelodyNote, bar: Int): Double {
            val s = maxOf(m.note.start, bar * tr.barTicks); val e = minOf(m.note.end, (bar + 1) * tr.barTicks)
            val inBar = s - bar * tr.barTicks
            val strong = when { inBar == 0L -> 1.6; inBar % (beat * 2) == 0L -> 1.25; inBar % beat == 0L -> 1.0; else -> 0.7 }
            return (e - s).toDouble() / beat * strong
        }
        if (scale.isMaqam || scale.hasQuarterTones) {
            val info = TakhtMaqam.forScale(scale)
            val gh = info?.let { TakhtMaqam.ghammazSemi(it) } ?: 7
            return (0 until bars).map { b ->
                var low = 0.0; var high = 0.0
                for (m in perBar[b]) {
                    val rel = Math.floorMod(m.note.pitch - root, 12)
                    if (rel >= gh) high += weight(m, b) else low += weight(m, b)
                }
                val centre = if (b > 0 && b < bars - 1 && high > low * 1.3) Math.floorMod(root + gh, 12) else root
                Chord(centre, ChordType.ROOT)
            }
        }
        // triads of the scale
        val iv = scale.intervals
        val triads = ArrayList<Pair<Int, Chord>>()   // degree, chord
        if (iv.size == 7) for (d in 0 until 7) {
            val r = iv[d]; val t = Math.floorMod(iv[(d + 2) % 7] - r, 12); val f = Math.floorMod(iv[(d + 4) % 7] - r, 12)
            val type = when { t == 4 && f == 7 -> ChordType.MAJ; t == 3 && f == 7 -> ChordType.MIN; t == 3 && f == 6 -> ChordType.DIM; else -> null } ?: continue
            triads += d to Chord(Math.floorMod(root + r, 12), type)
        }
        if (triads.isEmpty()) triads += 0 to Chord(root, ChordType.MAJ)
        val tonic = triads.firstOrNull { it.first == 0 }?.second ?: Chord(root, ChordType.ROOT)
        val out = ArrayList<Chord>()
        for (b in 0 until bars) {
            var best = tonic; var bestS = Double.NEGATIVE_INFINITY
            val total = perBar[b].sumOf { weight(it, b) }.coerceAtLeast(0.5)
            for ((d, ch) in triads) {
                val tones = ch.type.intervals.map { Math.floorMod(ch.root + it, 12) }
                var s = 0.0
                for (m in perBar[b]) {
                    val pc = Math.floorMod(m.note.pitch, 12)
                    val w = weight(m, b)
                    s += w * when (pc) { tones[0] -> 1.0; tones.getOrNull(1) -> 0.85; tones.getOrNull(2) -> 0.75; else -> -0.4 }
                }
                s += total * when (d) { 0 -> 0.35; 3, 4 -> 0.15; else -> 0.0 }
                if (ch.type == ChordType.DIM) s -= total * 0.3
                if (out.lastOrNull() == ch) s += total * 0.1
                if (b == 0 || b == bars - 1) s += if (d == 0) total * 0.8 else 0.0
                if (s > bestS) { bestS = s; best = ch }
            }
            out += best
        }
        return out
    }

    /** Input of [build]: the edited melody and every choice on the screen. */
    data class Request(
        val transcription: Transcription,
        val scale: ScaleType,
        val root: Int,
        val bpm: Int,
        val styleId: String,
        val melodyPresetId: String,
        val repeats: Int = 2,
        val name: String,
        val hebrew: Boolean,
        /** the voice as a (muted) audio track: the WAV is already at [voiceRel] in the project folder */
        val voiceRel: String? = null,
        val voiceFrames: Long = 0,
        /** where the first melody note is in the take (seconds), to line the voice up with it */
        val voiceFirstNoteS: Double = 0.0,
    )

    class Built(val project: Project, val melodyTrackId: String?, val chords: List<Chord>, val bodyStart: Long)

    fun melodyPresetFor(flavor: HumFlavor) = if (flavor == HumFlavor.MIZRAHI) "violin.arabic.tarab" else "klezmer.clarinet"

    fun build(r: Request, projectId: String = newId(), now: Long = System.currentTimeMillis()): Built? {
        val style = StyleLibrary.byId(r.styleId) ?: return null
        val tr = r.transcription
        val chords = chords(tr, r.scale, r.root, style.beatsPerBar)
        val reps = r.repeats.coerceIn(1, 4)
        val blocks = (0 until reps).map { k -> SongBlock(if (k % 2 == 0) SongPart.VERSE else SongPart.CHORUS, tr.bars, k.coerceAtMost(3)) }
        val plan = SongPlan(style.id, r.bpm, r.root, r.scale, chords, chords, barsPerChord = 1, intro = true, ending = true, blocks = blocks)
        val res = SongBuilder.build(plan, r.name, r.hebrew, r.melodyPresetId, suggestMelody = false, now = now) ?: return null
        var p = res.project.copy(id = projectId)
        val layout = studio.nigun.ui.wizard.SongTimeline.build(plan, style, 0)
        val bar = style.barTicks.toLong()
        val melody = (0 until reps).flatMap { k -> tr.notes.map { m -> m.note.copy(start = m.note.start + layout.bodyStart + k * tr.bars * bar) } }
        val mt = res.melodyTrackId
        if (mt != null) p = p.updateTrack(mt) { t ->
            t.copy(name = if (r.hebrew) "המנגינה שלי" else "My melody",
                clips = listOf(Clip(newId(), ClipKind.MIDI, 0, p.contentEnd(), name = if (r.hebrew) "זמזום" else "Hum", notes = melody, role = "melody")))
                .withParam(TrackParam.VOLUME_DB, 0f)
        }
        // the voice itself, muted, lined up with the first sung note: there to compare, sing along, or unmute
        if (r.voiceRel != null && r.voiceFrames > 0) {
            ProjectFactory.audioTrack(p, if (r.hebrew) "הקול שלי" else "My voice")?.let { vt ->
                val id = p.nextSampleId
                val firstTick = layout.bodyStart + (tr.notes.firstOrNull()?.note?.start ?: 0L)
                val spt = 48000.0 * 60.0 / (r.bpm * studio.nigun.model.PPQ)     // frames per tick
                val takeFrames = (r.voiceFirstNoteS * 48000).toLong()
                var startTick = firstTick - (takeFrames / spt).toLong()
                var offset = 0L
                if (startTick < 0) { offset = (-startTick * spt).toLong(); startTick = 0 }
                val clip = Clip(newId(), ClipKind.AUDIO, startTick, ((r.voiceFrames - offset) / spt).toLong().coerceAtLeast(1), name = if (r.hebrew) "הקול שלי" else "My voice",
                    sampleId = id, sampleOffset = offset)
                p = p.copy(samples = p.samples + SampleRef(id, r.voiceRel, r.voiceFrames, "hum"), nextSampleId = id + 1,
                    tracks = p.tracks + vt.copy(clips = listOf(clip)).withParam(TrackParam.MUTE, 1f))
            }
        }
        p = p.copy(loopEnabled = false, loopEnd = p.contentEnd())
        return Built(p, mt, chords, layout.bodyStart)
    }

    /** distance in cents between two pitches given as float MIDI */
    fun cents(a: Float, b: Float) = abs(a - b) * 100f
}
