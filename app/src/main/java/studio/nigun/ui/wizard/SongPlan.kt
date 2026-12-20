package studio.nigun.ui.wizard

import studio.nigun.arranger.ArrangerApi
import studio.nigun.arranger.BandStyle
import studio.nigun.arranger.Chord
import studio.nigun.arranger.ChordDetector
import studio.nigun.arranger.ChordType
import studio.nigun.arranger.SectionKind
import studio.nigun.arranger.StyleGroup
import studio.nigun.model.Note
import studio.nigun.model.ScaleType
import kotlin.random.Random

enum class SongPart(val en: String, val he: String) {
    VERSE("Verse", "בית"), CHORUS("Chorus", "פזמון"), BRIDGE("Bridge", "גשר"), SOLO("Instrumental", "קטע כלי")
}

/** One block of the song: which part, how many bars, which band variation (A-D) plays it. */
data class SongBlock(val part: SongPart, val bars: Int, val variation: Int)

/** Everything the guided song needs. Chords: one per [barsPerChord] bars, repeating. */
data class SongPlan(
    val styleId: String,
    val tempo: Int,
    val root: Int,
    val scale: ScaleType,
    val verse: List<Chord>,
    val chorus: List<Chord>,
    val barsPerChord: Int = 1,
    val intro: Boolean = true,
    val ending: Boolean = true,
    val blocks: List<SongBlock> = defaultBlocks(),
    /** an Arabic form instead of a song (taqsim, sama'i, longa, bashraf, muwashshah, dulab): built by FormBuilder */
    val form: studio.nigun.composer.ArabicForm? = null,
) {
    fun chordsOf(p: SongPart) = if (p == SongPart.CHORUS || p == SongPart.BRIDGE) chorus.ifEmpty { verse } else verse
    companion object {
        fun defaultBlocks() = listOf(
            SongBlock(SongPart.VERSE, 8, 0), SongBlock(SongPart.CHORUS, 8, 2),
            SongBlock(SongPart.VERSE, 8, 1), SongBlock(SongPart.CHORUS, 8, 3),
        )
    }
}

/** A progression to start from, with its name in both languages. */
data class Progression(val en: String, val he: String, val chords: List<Chord>)

object Progressions {
    private fun c(root: Int, t: ChordType = ChordType.MAJ) = Chord(Math.floorMod(root, 12), t)

    /** Suggestions for a style's family, on [root] (the key's tonic). */
    fun forStyle(style: BandStyle?, root: Int): List<Progression> {
        val r = root
        val pop = listOf(
            Progression("I–V–vi–IV", "הכי נפוץ בפופ", listOf(c(r), c(r + 7), c(r + 9, ChordType.MIN), c(r + 5))),
            Progression("vi–IV–I–V", "פופ מינורי-מז'ורי", listOf(c(r + 9, ChordType.MIN), c(r + 5), c(r), c(r + 7))),
            Progression("I–IV–V–IV", "רוק ועממי", listOf(c(r), c(r + 5), c(r + 7), c(r + 5))),
        )
        val minor = listOf(
            Progression("i–iv–V–i", "מינורי עם דומיננטה", listOf(c(r, ChordType.MIN), c(r + 5, ChordType.MIN), c(r + 7), c(r, ChordType.MIN))),
            Progression("i–VII–VI–V", "ירידה אנדלוסית", listOf(c(r, ChordType.MIN), c(r + 10), c(r + 8), c(r + 7))),
        )
        val freygish = listOf(
            Progression("I–iv–I (freygish)", "פריגיש: מז'ור ומינור הרביעי", listOf(c(r), c(r + 5, ChordType.MIN), c(r), c(r))),
            Progression("I–bII–I–iv", "פריגיש עם הצעד החצי", listOf(c(r), c(r + 1), c(r), c(r + 5, ChordType.MIN))),
        )
        val maqam = listOf(
            Progression("I–IV–V–I (on the tonic)", "טוניקה, רביעית, חמישית", listOf(c(r), c(r + 5), c(r + 7), c(r))),
            Progression("I–I–IV–I (drone)", "שורש מתמשך עם רביעית", listOf(c(r, ChordType.ROOT), c(r, ChordType.ROOT), c(r + 5, ChordType.ROOT), c(r, ChordType.ROOT))),
        )
        val jazz = listOf(
            Progression("ii–V–I–VI", "ג'אז: 2-5-1", listOf(c(r + 2, ChordType.MIN7), c(r + 7, ChordType.DOM7), c(r, ChordType.MAJ7), c(r + 9, ChordType.DOM7))),
            Progression("I–vi–ii–V", "סיבוב", listOf(c(r, ChordType.MAJ7), c(r + 9, ChordType.MIN7), c(r + 2, ChordType.MIN7), c(r + 7, ChordType.DOM7))),
        )
        return when (style?.group) {
            StyleGroup.ORIENTAL -> maqam + minor
            StyleGroup.HASIDIC -> freygish + minor
            StyleGroup.JAZZ -> jazz + pop
            StyleGroup.LATIN -> jazz + minor
            else -> pop + minor
        }
    }
}

/** The arranger timeline for a plan: what the band is told and when (ticks at PPQ 960). */
object SongTimeline {
    data class Cmd(val tick: Long, val cmd: Int, val a: Int = 0, val b: Int = 0)
    data class Layout(val cmds: List<Cmd>, val introBars: Int, val bodyStart: Long, val bodyEnd: Long, val endTick: Long,
                      /** body bars with their chord and part, for the melody */ val bars: List<Pair<Chord, SongPart>>)

    fun build(plan: SongPlan, style: BandStyle, scaleMask: Int): Layout {
        val bar = style.barTicks.toLong()
        val beat = bar / style.beatsPerBar
        val introBars = if (plan.intro) (style.section(SectionKind.INTRO, 1) ?: style.section(SectionKind.INTRO))?.bars ?: 0 else 0
        val endingBars = if (plan.ending) (style.section(SectionKind.ENDING, 1) ?: style.section(SectionKind.ENDING))?.bars ?: 0 else 0
        val cmds = ArrayList<Cmd>()
        val first = plan.verse.firstOrNull() ?: Chord(plan.root, ChordType.MAJ)
        cmds += Cmd(0, ArrangerApi.CMD_OFFLINE_TEMPO, plan.tempo)   // the band's human timing in ms at the song's tempo
        cmds += Cmd(0, ArrangerApi.CMD_SCALE, plan.root, scaleMask)
        cmds += Cmd(0, ArrangerApi.CMD_CHORD, ChordDetector.pack(first))
        cmds += Cmd(0, ArrangerApi.CMD_VARIATION, plan.blocks.firstOrNull()?.variation ?: 0, 0)
        cmds += Cmd(0, ArrangerApi.CMD_START, if (introBars > 0) 1 else 0, if (introBars > 0) 1 else 0)
        var t = introBars * bar
        val bodyStart = t
        val bars = ArrayList<Pair<Chord, SongPart>>()
        plan.blocks.forEachIndexed { bi, blk ->
            val chords = plan.chordsOf(blk.part).ifEmpty { listOf(first) }
            // switch to this block's variation with a fill in the last bar of the previous block
            if (bi > 0) cmds += Cmd(t - bar + beat / 4, ArrangerApi.CMD_VARIATION, blk.variation, 1)
            for (k in 0 until blk.bars) {
                val ch = chords[(k / plan.barsPerChord.coerceAtLeast(1)) % chords.size]
                if (k % plan.barsPerChord.coerceAtLeast(1) == 0) cmds += Cmd(t + k * bar, ArrangerApi.CMD_CHORD, ChordDetector.pack(ch))
                bars += ch to blk.part
            }
            t += blk.bars * bar
        }
        val bodyEnd = t
        if (plan.ending && endingBars > 0) {
            cmds += Cmd(bodyEnd - bar + beat / 4, ArrangerApi.CMD_STOP, 1, 1)
            // the ending resolves on the first chord of the verse (the tonic)
            cmds += Cmd(bodyEnd, ArrangerApi.CMD_CHORD, ChordDetector.pack(first))
        } else cmds += Cmd(bodyEnd, ArrangerApi.CMD_STOP, 0, 0)
        val endTick = bodyEnd + endingBars * bar + bar
        return Layout(cmds.sortedBy { it.tick }, introBars, bodyStart, bodyEnd, endTick, bars)
    }
}

/**
 * A melody to start from: two-bar motifs that land on chord tones on the strong beats, step through
 * the scale (or the maqam) in between, answer each other, and sit higher in the chorus.
 */
object MelodyIdeas {
    private val rhythms4 = listOf(
        intArrayOf(0, 2, 3, 4, 6), intArrayOf(0, 3, 4, 6), intArrayOf(0, 1, 2, 4, 6, 7), intArrayOf(0, 4, 5, 6),
    )
    fun suggest(bars: List<Pair<Chord, SongPart>>, barTicks: Long, beatsPerBar: Int, scale: ScaleType, root: Int, seed: Long = 7): List<Note> {
        val rnd = Random(seed)
        val eighth = barTicks / (beatsPerBar * 2)
        val out = ArrayList<Note>()
        fun inScale(n: Int) = scale.contains(root, n)
        fun nearestChordTone(target: Int, ch: Chord): Int {
            val tones = ch.type.intervals.map { Math.floorMod(ch.root + it, 12) }
            return (target - 6..target + 6).filter { Math.floorMod(it, 12) in tones }.minByOrNull { kotlin.math.abs(it - target) } ?: target
        }
        var prev = 72
        var motif: IntArray = rhythms4[0]
        bars.forEachIndexed { i, (ch, part) ->
            val center = if (part == SongPart.CHORUS) 76 else 70
            if (i % 2 == 0) motif = rhythms4[rnd.nextInt(rhythms4.size)].filter { it < beatsPerBar * 2 }.toIntArray()
            val start = i * barTicks
            for ((k, step) in motif.withIndex()) {
                val strong = step % 2 == 0 && (step / 2) % 2 == 0
                var n = if (strong || k == 0) nearestChordTone((prev + center) / 2 + rnd.nextInt(-2, 3), ch)
                else {
                    // a step in the scale toward the centre, sometimes away (tension)
                    val dir = if (prev < center) 1 else -1
                    var c = prev + dir * (if (rnd.nextFloat() < 0.75f) 1 else -1)
                    var guard = 0
                    while (!inScale(c) && guard++ < 3) c += dir
                    c
                }
                n = n.coerceIn(60, 86)
                val next = motif.getOrNull(k + 1) ?: (beatsPerBar * 2)
                val len = (next - step) * eighth
                // the last note of a four-bar phrase is held and lands on the root
                if (i % 4 == 3 && k == motif.size - 1) n = nearestChordTone(n, Chord(ch.root, ChordType.ROOT))
                out += Note(n, start + step * eighth, (len * 0.92).toLong().coerceAtLeast(eighth / 2), if (strong) 0.82f else 0.68f)
                prev = n
            }
        }
        return out
    }
}
