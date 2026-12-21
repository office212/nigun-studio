package studio.nigun.arranger

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import studio.nigun.model.MaqamInfo
import studio.nigun.model.MaqamPhrase
import studio.nigun.model.ScaleType
import studio.nigun.rhythm.Dn

/**
 * The oriental band as a takht, not a pop band with a darbuka (docs/TAKHT.md). Every part is
 * written from the maqam's own knowledge ([TakhtMaqam] / MaqamInfo), on C, and the engine moves it
 * to the maqam's tonic and snaps it into the maqam with its quarter tones (chordFollow = false):
 *
 * - qanun: holds the melody: the maqam's characteristic phrases (heterophony), octave doublings,
 *   tremolo on an emphasised degree at the top energy; never a chord;
 * - oud: ornaments: short turns into the tonic and the ghammaz on the tek strokes;
 * - strings: unison lines (the qanun's phrase, simplified and held), never triads;
 * - bass (cello / bass): the tonic on the first doum, the ghammaz and the emphasised degrees on
 *   the others, a scale step into the next bar: the maqam's anchors, not Western roots;
 * - drone (PAD): tonic and ghammaz held ("drone" and "melodic" families); light dyads for the
 *   "light-chords" families (Rast, Nahawand, Ajam): two notes at most, never a triad;
 * - percussion leads: the iqa' with its ornament layers, the riq on top.
 */
internal object Takht {
    class M(val info: MaqamInfo) {
        val s: ScaleType = info.scale
        val gh = TakhtMaqam.ghammaz(info)
        val anchors = TakhtMaqam.anchors(info)
        val phrases: List<MaqamPhrase> = TakhtMaqam.phrases(info)
        val kind = TakhtMaqam.accompaniment(info)
        val n = s.intervals.size
        /** pitch of degree [d] on C (octave of [base]); descending form when [desc] */
        fun p(d: Int, base: Int = 60, desc: Boolean = false) = Defaults.deg(s, d, desc, base)
    }

    /** A phrase's notes from [from], durations scaled to fit [region] quarters (descending steps in the descending form). */
    private fun phrase(m: M, ph: MaqamPhrase, from: Double, region: Double, base: Int, v: Float): List<N> {
        val total = ph.beats.sum().toDouble().coerceAtLeast(0.25)
        val k = min(1.0, region / total)
        var q = from
        return ph.degrees.mapIndexed { i, d ->
            val len = ph.beats.getOrElse(i) { 0.5f } * k
            val desc = i > 0 && d < ph.degrees[i - 1]
            N(q, len * 0.92, m.p(d, base, desc), v * (if (i == 0) 1f else 0.9f)).also { q += len }
        }
    }

    /** Qanun: the phrases answer at A, every bar at B, doubled at the octave at C, a tremolo then a run at D. */
    fun qanun(m: M): BarGen = { c, bar ->
        val b = c.barQ
        val ph = m.phrases[(bar + c.energy) % m.phrases.size]
        when (c.energy) {
            0 -> if (bar % 2 == 1 || c.bars == 1) phrase(m, ph, b / 2, b / 2, 72, 0.55f) else emptyList()
            1 -> phrase(m, ph, if (bar % 2 == 0) c.beatQ else 0.0, b - c.beatQ, 72, 0.6f)
            2 -> { val l = phrase(m, ph, 0.0, b, 72, 0.64f); l + l.filterIndexed { i, _ -> i == 0 || i == l.size - 1 }.map { it.copy(note = it.note - 12, v = it.v * 0.7f) } }
            else -> {
                val emph = m.anchors[(bar / 2) % m.anchors.size]
                val trem = (0 until (c.beatQ / 0.125).roundToInt()).map { N(it * 0.125, 0.11, m.p(emph, 72), if (it % 2 == 0) 0.62f else 0.48f) }
                trem + phrase(m, ph, c.beatQ, b - c.beatQ, 72, 0.66f)
            }
        }
    }

    /** Oud: ornaments (lower neighbour turn into an anchor) on the tek strokes; a single tonic stroke with its octave at A. */
    fun oud(m: M): BarGen = { c, bar ->
        val backs = c.backs.filter { it < c.barQ }.ifEmpty { c.beats.drop(1) }
        when (c.energy) {
            0 -> listOf(N(0.0, c.barQ * 0.45, m.p(0, 48), 0.55f), N(0.0, c.barQ * 0.45, m.p(0, 60), 0.4f))
            else -> backs.flatMapIndexed { i, q ->
                val target = m.anchors[(i + bar) % m.anchors.size]
                val turn = if (c.energy >= 2 && q - 0.25 >= 0) listOf(N(q - 0.25, 0.1, m.p(target - 1, 60), 0.42f), N(q - 0.125, 0.1, m.p(target + 1, 60), 0.4f)) else emptyList()
                // one string at a time: the stroke ends before the next figure begins
                val nextStart = backs.getOrNull(i + 1)?.let { it - (if (c.energy >= 2) 0.25 else 0.0) } ?: c.barQ
                turn + N(q, min(if (c.energy >= 3) 0.2 else 0.35, nextStart - q - 0.05).coerceAtLeast(0.08), m.p(target, 60), 0.6f)
            }
        }
    }

    /** Strings in unison: nothing at A, the ghammaz then the tonic held at B, the phrase's long notes at C, the phrase in eighths at D. */
    fun strings(m: M): BarGen = { c, bar ->
        val b = c.barQ
        when (c.energy) {
            0 -> emptyList()
            1 -> listOf(N(0.0, b * 0.95, m.p(if (bar % 2 == 0) m.gh else 0, 60), 0.42f))
            2 -> { val ph = m.phrases[bar % m.phrases.size]; val l = phrase(m, ph, 0.0, b, 60, 0.5f); l.filterIndexed { i, _ -> i % 2 == 0 }.let { pick ->
                pick.mapIndexed { i, n -> n.copy(len = (pick.getOrNull(i + 1)?.q ?: b) - n.q - 0.05) } } }
            else -> phrase(m, m.phrases[(bar + 1) % m.phrases.size], 0.0, b, 60, 0.55f)
        }
    }

    /**
     * Bass on the maqam's anchors: tonic on the first low stroke, ghammaz / emphasis on the others, a
     * scale step into the next bar. Only anchors that make no triad with the drone's tonic and ghammaz
     * (in Rast or Sikah the emphasised third would) go to the bass; the melody lines carry those.
     * Writes its own alternates ([Ctx.alt]): rotated anchors, the octave, the approach from below.
     */
    fun bass(m: M): BarGen = { c, bar ->
        val lows = c.lows.filter { it < c.barQ }.ifEmpty { listOf(0.0) }
        // every low stroke from Main A on (round 5: one note per bar at A was the same line under every iqa')
        val chosen = lows
        val gs = m.s.intervals[m.gh]
        fun triad(pcs: Set<Int>) = pcs.any { r -> (r + 7) % 12 in pcs && ((r + 3) % 12 in pcs || (r + 4) % 12 in pcs) }
        val safe = m.anchors.filter { d -> d == 0 || d == m.gh || !triad(setOf(0, gs, m.s.intervals[d % m.n])) }
        val out = ArrayList<N>()
        chosen.forEachIndexed { i, q ->
            val next = chosen.getOrNull(i + 1) ?: c.barQ
            val d = when {
                i == 0 -> if ((bar % 4 == 3 && c.energy >= 2) || (c.alt == 3 && bar % 2 == 1)) m.gh else 0
                // the doum on the bar's middle (maqsum, baladi, saidi: beat three) is a strong one: the tonic again
                // (the bass rests on the centre; the ghammaz and the anchors take the weaker doums)
                c.barQ >= 4.0 && abs(q - c.barQ / 2) < 1e-6 && c.energy <= 2 -> if (c.alt == 2) m.n else 0
                c.alt == 2 && i % 2 == 1 -> m.n          // the tonic an octave up
                (i + c.alt) % 2 == 1 -> m.gh
                else -> safe[(i / 2 + bar + c.alt) % safe.size]
            }
            out += N(q, (next - q) * (if (c.energy >= 2) 0.75 else 0.92), m.p(d, 36), if (i == 0) 0.86f else 0.74f)
        }
        // an iqa' with a single doum in a long bar (wahda): the ghammaz answers softly on the middle beat
        if (chosen.size == 1 && c.barQ >= 4.0 && c.energy <= 1) {
            out[0] = out[0].copy(len = min(out[0].len, c.barQ / 2 - 0.05))
            out += N(c.barQ / 2, c.barQ / 4, m.p(m.gh, 36), 0.6f)
        }
        if (c.energy >= 1 && bar % 2 == 1 && (chosen.size >= 2 || c.alt >= 2)) {
            // a scale step into the next bar's tonic: from above, or (alternates 1 and 3) from below
            val at = c.barQ - 0.5
            if (out.none { abs(it.q - at) < 0.2 } && at > (out.lastOrNull()?.q ?: 0.0)) {
                out.lastOrNull()?.let { l -> out[out.size - 1] = l.copy(len = min(l.len, at - l.q - 0.02)) }
                out += N(at, 0.45, m.p(if (c.alt % 2 == 1) -1 else 1, 36), 0.64f)
            }
        }
        out
    }

    /** Drone (tonic + ghammaz) for the harmony-free families; at most two notes for the light-chords families. */
    fun drone(m: M): BarGen = { c, bar ->
        val b = c.barQ
        val tonic = m.p(0, 48)
        val fifth = m.p(m.gh, 48)
        when (m.kind) {
            TakhtMaqam.LIGHT -> {
                // tonic-fifth, then the third with the fifth (a light colour of the jins), at most two voices
                val pair = if (bar % 2 == 0 || c.energy < 2) listOf(tonic, m.p(4, 48)) else listOf(m.p(2, 48), m.p(4, 48))
                if (c.energy == 0 && bar % 2 == 1) emptyList() else pair.map { N(0.0, (if (c.energy == 0) 2 * b else b) - 0.05, it, 0.4f) }
            }
            else -> if (bar % 2 == 0) listOf(N(0.0, 2 * b - 0.05, tonic, 0.42f), N(0.0, 2 * b - 0.05, fifth, 0.36f)) else emptyList()
        }
    }

    /** Riq leading: skin on the doums and teks, jingles on the eighths, shakes at D. */
    fun riq(): BarGen = Gen.riq()

    // ---------------------------------------------------------------- assembling takht styles

    class Spec(
        val id: String, val en: String, val he: String, val rhythmId: String, val maqamId: String, val descEn: String, val descHe: String,
        val tempo: Int? = null, val tags: List<String> = emptyList(),
        /** a separate riq part (the darbuka part already plays the rhythm's riq layer) */
        val withRiq: Boolean = false, val qanunPreset: String = "world.qanun",
        /** a seventh part (a ney or a reed answering), only where the band has room */
        val lead2: Pair<String, Pair<String, String>>? = null,
        /** the percussion: preset of the iqa' part (null = the rhythm's own kit) and the strokes moved to another frame drum */
        val drumPreset: String? = null, val drumRemap: Map<Int, Int>? = null, val drumEn: String = "Darbuka", val drumHe: String = "דרבוקה",
        val feel: Int = 100,
    )

    fun build(spec: Spec, info: MaqamInfo = TakhtMaqam.byId(spec.maqamId) ?: error("no maqam ${spec.maqamId}"), idSuffix: String = ""): BandStyle {
        val m = M(info)
        val r = StyleContent.rhythm(spec.rhythmId)
        val parts = ArrayList<PartSpec>()
        if (spec.withRiq) parts += PartSpec(part(PartRole.DRUMS, "perc.riq", "Riq", "ריק", 0, 127, -4f, 0.2f).copy(lagMs = 0), main = riq(), fill = Gen::riqFill)
        parts += PartSpec(part(PartRole.BASS, "cello.arabic", "Cello", "צ'לו", 31, 62, -2f, -0.1f), main = bass(m)).also { it.vary = false }
        // round 6: the takht listens: the qanun follows the player's melody (heterophony), the oud turns
        // around a held note, the strings answer the end of a phrase (engine/Arranger.h, ArrListen)
        parts += PartSpec(part(PartRole.PHRASE, spec.qanunPreset, "Qanun", "קאנון", 55, 91, -2f, 0.3f).copy(listen = Listen.FOLLOW), scale = m.s, main = qanun(m))
        parts += PartSpec(part(PartRole.PHRASE, "world.oud", "Oud", "עוד", 43, 79, -3f, -0.3f).copy(listen = Listen.ORNAMENT), scale = m.s, main = oud(m))
        parts += PartSpec(part(PartRole.PHRASE, "violin.arabic.tarab", "Violins", "כינורות", 55, 88, -5f, -0.15f).copy(listen = Listen.ANSWER), scale = m.s, main = strings(m))
        parts += PartSpec(part(PartRole.PAD, "str.slow", "Drone", "דרון", 40, 72, -10f, 0.1f).copy(lagMs = 12), voicing = intArrayOf(m.p(0, 48), m.p(m.gh, 48)), main = drone(m))
        spec.lead2?.let { (p, n) -> if (parts.size < 7) parts += PartSpec(part(PartRole.PHRASE, p, n.first, n.second, 55, 91, -6f, 0.0f), scale = m.s, main = Gen.wind(m.s)) }
        val meta = StyleContent.meta(spec.id + idSuffix, spec.en, spec.he, StyleGroup.ORIENTAL, r, spec.tempo ?: r.tempo, m.s, chordFollow = false,
            descEn = spec.descEn, descHe = spec.descHe, tags = listOf("takht", "maqam:" + info.id, "acc:" + m.kind) + spec.tags, feel = spec.feel)
        val long = 4.0 * r.num / r.den >= 6.0
        return Assembler.build(meta, StyleContent.drums(spec.rhythmId, spec.drumPreset ?: r.kit, null, spec.drumEn, spec.drumHe, remap = spec.drumRemap),
            parts, if (long) 1 else 2, if (long) 1 else 2)
    }

    /**
     * The free taqsim band: no clock, no drums; a cello on the tonic and a soft drone of tonic and
     * ghammaz that the player's taqsim moves (TaqsimFollower sends the drone's root).
     */
    fun taqsim(id: String, en: String, he: String, info: MaqamInfo, descEn: String, descHe: String, tags: List<String> = emptyList()): BandStyle {
        val m = M(info)
        val parts = listOf(
            PartSpec(part(PartRole.BASS, "cello.arabic", "Cello", "צ'לו", 31, 62, -6f, -0.1f), main = { c, _ ->
                // in free time only the first stroke is held; the rest (busier from A to D) plays if the style is ever clocked
                listOf(N(0.0, c.barQ, 36, 0.5f)) + (1..c.energy).map { k -> N(c.barQ * k / (c.energy + 1), 0.5, if (k % 2 == 1) m.p(m.gh, 36) else 36, 0.4f) } }),
            PartSpec(part(PartRole.PAD, "str.slow", "Drone", "דרון", 40, 74, -9f, 0.15f), voicing = intArrayOf(48, m.p(m.gh, 48)),
                main = { c, _ -> listOf(N(0.0, c.barQ, 48, 0.4f), N(0.0, c.barQ, m.p(m.gh, 48), 0.34f)) }),
        )
        val meta = StyleMeta(id, en, he, StyleGroup.ORIENTAL, 60, 40, 90, 4, 4, m.s, chordFollow = false, rubato = true, descEn = descEn, descHe = descHe,
            tags = listOf("taqsim", "rubato", "maqam:" + info.id) + tags, feel = 0)
        return Assembler.build(meta, null, parts, 1, 1, alternates = 1)
    }
}
