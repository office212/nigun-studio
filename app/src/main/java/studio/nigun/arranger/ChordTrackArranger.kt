package studio.nigun.arranger

import studio.nigun.audio.NativeEngine
import studio.nigun.model.BandTakeRef
import studio.nigun.model.ChordMark
import studio.nigun.model.Note
import studio.nigun.model.Project
import studio.nigun.model.ScaleType
import studio.nigun.model.scaleMask

/**
 * Plays a recorded band take again from the chord track, offline, through the same engine code as the
 * Play screen (nativeArrangeOffline, as the guided song does): the take's style starts at its first
 * tick on the chord the take started on, takes every chord mark of the chord track at its tick (and a
 * maqam mark's modulation), and stops at the take's end.
 */
object ChordTrackArranger {
    fun packed(m: ChordMark): Int {
        if (m.root < 0 || m.type == "NONE") return ArrangerApi.CHORD_RELEASED
        val t = runCatching { ChordType.valueOf(m.type) }.getOrDefault(ChordType.MAJ)
        return ChordDetector.pack(Chord(m.root, t, if (m.bass >= 0) m.bass else m.root))
    }

    /** part index -> notes (ticks from the take's start), or null when the engine refused the style */
    fun arrange(p: Project, take: BandTakeRef, style: BandStyle): Map<Int, List<Note>>? {
        val len = take.end - take.start
        if (len <= 0) return null
        val scale = runCatching { ScaleType.valueOf(take.scale) }.getOrDefault(p.scale)
        val home = p.copy(keyRoot = take.keyRoot, scale = scale, customCents = null)
        val marks = p.chordTrack.marks.filter { it.tick > take.start && it.tick < take.end }
        val first = p.chordTrack.at(take.start)
        val cmds = ArrayList<Triple<Long, Int, Pair<Int, Int>>>()
        cmds += Triple(0L, ArrangerApi.CMD_OFFLINE_TEMPO, p.tempo.toInt() to 0)
        cmds += Triple(0L, ArrangerApi.CMD_SCALE, home.keyRoot to home.scaleMask())
        cmds += Triple(0L, ArrangerApi.CMD_CHORD, (first?.let { packed(it) } ?: ChordDetector.pack(Chord(home.keyRoot, ChordType.ROOT))) to 0)
        cmds += Triple(0L, ArrangerApi.CMD_VARIATION, take.variation.coerceIn(0, 3) to 0)
        cmds += Triple(0L, ArrangerApi.CMD_START, 0 to 0)
        for (m in marks) {
            val at = m.tick - take.start
            val target = m.maqam?.let { TakhtMaqam.byId(it) }
            if (target != null) {
                val next = home.copy(keyRoot = m.root.coerceAtLeast(0), scale = target.scale)
                cmds += Triple(at, ArrangerApi.CMD_STAGE, 12 to packed(m))
                cmds += Triple(at, ArrangerApi.CMD_MODULATE, next.keyRoot to next.scaleMask())
            } else cmds += Triple(at, ArrangerApi.CMD_CHORD, packed(m) to 0)
        }
        cmds += Triple(len, ArrangerApi.CMD_STOP, 0 to 0)
        val ev = NativeEngine.nativeArrangeOffline(StyleEncoder.encode(style), cmds.map { it.first }.toLongArray(),
            cmds.flatMap { listOf(it.second, it.third.first, it.third.second) }.toIntArray(), len) ?: return null
        val open = HashMap<Long, Pair<Long, Float>>()
        val notes = HashMap<Int, ArrayList<Note>>()
        var i = 0
        while (i + 4 < ev.size) {
            val tick = ev[i]; val part = ev[i + 1].toInt(); val note = ev[i + 2].toInt(); val on = ev[i + 3] == 1L; val vel = ev[i + 4] / 1000f
            val key = (part.toLong() shl 8) or note.toLong()
            if (on) {
                open.remove(key)?.let { (s, v) -> notes.getOrPut(part) { ArrayList() } += Note(note, s, maxOf(30, tick - s), v) }
                open[key] = tick to vel
            } else open.remove(key)?.let { (s, v) -> notes.getOrPut(part) { ArrayList() } += Note(note, s, maxOf(30, tick - s), v) }
            i += 5
        }
        open.forEach { (key, sv) -> notes.getOrPut((key shr 8).toInt()) { ArrayList() } += Note((key and 0xFF).toInt(), sv.first, maxOf(30, len - sv.first), sv.second) }
        return notes.mapValues { (_, v) -> v.filter { it.start < len }.sortedBy { it.start } }
    }
}
