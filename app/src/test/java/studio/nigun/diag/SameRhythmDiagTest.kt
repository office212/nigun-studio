package studio.nigun.diag

import org.junit.After
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import studio.nigun.arranger.ArrangerApi
import studio.nigun.arranger.ArrangerControllerImpl
import studio.nigun.arranger.Chord
import studio.nigun.arranger.ChordDetector
import studio.nigun.arranger.ChordType
import studio.nigun.arranger.PartRole
import studio.nigun.arranger.StyleEncoder
import studio.nigun.arranger.StyleLibrary
import studio.nigun.audio.NativeEngine
import studio.nigun.ui.StudioHarness
import studio.nigun.ui.theme.LiveUi

/** Round 5 diagnosis: why do the styles sound alike? Live path and offline content, measured side by side. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class SameRhythmDiagTest {
    @After fun restore() { LiveUi.enabled = true }

    private val ids = listOf("pop.8beat", "hasidic.wedding", "oriental.dabke", "jazz.swing", "mizrahi.maqsum", "oriental.saidi",
        "hasidic.slow_nigun", "takht.classic", "wedding.dabke", "mizrahi.wedding_rast")

    @Test fun diagnose() {
        LiveUi.enabled = false
        val h = StudioHarness()
        val out = StringBuilder()
        // ---- content: the drum part of each style, offline, 8 bars of Main A on C major
        val pats = HashMap<String, Set<Pair<Int, Int>>>()
        for (id in ids) {
            val s = StyleLibrary.current(id)
            if (s == null) { out.appendLine("$id: NOT FOUND"); continue }
            val bar = s.barTicks.toLong()
            val ticks = longArrayOf(0, 0)
            val cmds = intArrayOf(ArrangerApi.CMD_CHORD, ChordDetector.pack(Chord(0, ChordType.MAJ)), 0,
                ArrangerApi.CMD_START, 0, 0)
            val ev = NativeEngine.nativeArrangeOffline(StyleEncoder.encode(s), ticks, cmds, bar * 8) ?: LongArray(0)
            val drumParts = s.parts.indices.filter { s.parts[it].role == PartRole.DRUMS }.toSet()
            val set = HashSet<Pair<Int, Int>>()
            val perPart = IntArray(s.parts.size)
            var i = 0
            while (i + 4 < ev.size) {
                val part = ev[i + 1].toInt(); val on = ev[i + 3] != 0L
                if (on && part in perPart.indices) perPart[part]++
                if (on && part in drumParts) set += ((ev[i] % bar) * 16 / bar).toInt() to ev[i + 2].toInt()
                i += 5
            }
            pats[id] = set
            out.appendLine("$id: rhythm=${s.rhythmId} tempo=${s.tempo} bar=${s.beatsPerBar} parts=" +
                s.parts.mapIndexed { k, p -> "${p.role}:${p.presetId}(${perPart[k]})" }.joinToString(" ") + " drumSteps=${set.size}")
        }
        out.appendLine("-- drum pattern Jaccard (offline content)")
        for (a in ids) for (b in ids) if (a < b) {
            val x = pats[a] ?: continue; val y = pats[b] ?: continue
            val j = (x intersect y).size.toDouble() / maxOf(1, (x union y).size)
            if (j > 0.5) out.appendLine(String.format("  %-22s %-22s %.2f", a, b, j))
        }
        // ---- live: the Play screen path (select, chord, start), audio onsets per 16th over 4 bars
        val env = HashMap<String, DoubleArray>()
        val ctrl = h.vm.arranger as ArrangerControllerImpl
        for (id in ids) {
            h.vm.perform.selectStyle(id)
            out.appendLine("live $id: controller style=${ctrl.style?.id} tempo=${h.project.tempo}")
            ctrl.setBandChord(Chord(0, ChordType.MAJ))
            h.vm.perform.start(false)
            h.render(0.3)
            val bars = 4
            val sec = bars * (ctrl.style?.beatsPerBar ?: 4) * 60.0 / h.project.tempo
            val a = h.render(sec).first
            h.vm.perform.stop(false); h.render(0.5)
            val steps = bars * 16
            val e = DoubleArray(steps) { k -> val f = k * a.size / steps; val t = (k + 1) * a.size / steps
                var s2 = 0.0; for (q in f until t) s2 += a[q] * a[q]; Math.sqrt(s2 / (t - f)) }
            env[id] = e
            out.appendLine("   rms=" + String.format("%.4f", StudioHarness.rms(a)) + " env=" + e.take(16).joinToString(" ") { String.format("%.2f", it * 10) })
        }
        out.appendLine("-- live onset-envelope correlation (>0.9 = sounds the same)")
        fun corr(x: DoubleArray, y: DoubleArray): Double {
            val n = minOf(x.size, y.size); val mx = x.take(n).average(); val my = y.take(n).average()
            var sxy = 0.0; var sxx = 0.0; var syy = 0.0
            for (k in 0 until n) { sxy += (x[k] - mx) * (y[k] - my); sxx += (x[k] - mx) * (x[k] - mx); syy += (y[k] - my) * (y[k] - my) }
            return sxy / Math.sqrt(sxx * syy + 1e-30)
        }
        for (a in ids) for (b in ids) if (a < b) {
            val c = corr(env[a]!!, env[b]!!)
            if (c > 0.8) out.appendLine(String.format("  %-22s %-22s %.2f", a, b, c))
        }
        println(out)
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class RhythmLibraryDupDiagTest {
    @Test fun duplicates() {
        val all = studio.nigun.rhythm.RhythmLibrary.all
        val out = StringBuilder()
        // a rhythm's core pattern: its main A on a 16-per-bar-agnostic grid: set of (position in bar as fraction*48, sound class)
        fun cls(n: Int) = when (n) { 35, 36, 84, 89, 93, 96, 98, 101, 103, 111, 112, 114 -> "D"; 38, 40, 37, 39, 85, 86, 87, 90, 94, 97, 99, 102, 113, 115 -> "T"; else -> "h" }
        fun sig(lines: Map<Int, String>): String {
            val s = java.util.TreeSet<String>()
            for ((n, l) in lines) for (i in l.indices) if (l[i] != '-' && l[i] != ' ') s += "${i * 48 / l.length}${cls(n)}"
            return s.joinToString(",")
        }
        val full = all.groupBy { it.num.toString() + "/" + it.den + ":" + it.main.lines.toSortedMap().toString() }
        val core = all.groupBy { it.num.toString() + "/" + it.den + ":" + sig(it.main.lines) }
        val skel = all.groupBy { it.num.toString() + "/" + it.den + ":" + sig(it.main.lines.filterKeys { k -> cls(k) != "h" }) }
        out.appendLine("rhythms ${all.size}; identical main A (notes+steps) groups: ${full.size}; same pattern by sound class: ${core.size}; same dum/tek skeleton: ${skel.size}")
        out.appendLine("kits: " + all.groupingBy { it.kit }.eachCount())
        core.values.filter { it.size > 1 }.sortedByDescending { it.size }.take(15).forEach { g -> out.appendLine("  ${g.size}: " + g.joinToString { it.id }) }
        out.appendLine("-- dum/tek skeleton groups of size > 2")
        skel.values.filter { it.size > 2 }.sortedByDescending { it.size }.take(15).forEach { g -> out.appendLine("  ${g.size}: " + g.joinToString { it.id }) }
        // styles: drum preset per style, and how many styles share their Main A drum lines with another
        val styles = StyleLibrary.all
        out.appendLine("named styles ${styles.size}: drum presets " + styles.groupingBy { s -> s.parts.firstOrNull { it.role == PartRole.DRUMS }?.presetId }.eachCount())
        println(out)
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class OrientalGridDiagTest {
    @Test fun grids() {
        val out = StringBuilder()
        for (id in listOf("oriental.dabke", "mizrahi.maqsum", "oriental.saidi", "takht.classic", "wedding.dabke", "pop.8beat", "mizrahi.wedding_rast")) {
            val s = StyleLibrary.current(id)!!
            val bar = s.barTicks.toLong()
            val ev = NativeEngine.nativeArrangeOffline(StyleEncoder.encode(s), longArrayOf(0, 0),
                intArrayOf(ArrangerApi.CMD_CHORD, ChordDetector.pack(Chord(0, ChordType.MAJ)), 0, ArrangerApi.CMD_START, 0, 0), bar * 2) ?: LongArray(0)
            val rows = java.util.TreeMap<String, CharArray>()
            var i = 0
            while (i + 4 < ev.size) {
                if (ev[i + 3] != 0L && s.parts.getOrNull(ev[i + 1].toInt())?.role == PartRole.DRUMS) {
                    val key = "p${ev[i + 1]} n${ev[i + 2]}"
                    val row = rows.getOrPut(key) { CharArray(32) { '-' } }
                    val st = (ev[i] * 16 / bar).toInt().coerceIn(0, 31)
                    row[st] = 'x'
                }
                i += 5
            }
            val r = studio.nigun.rhythm.RhythmLibrary.all.firstOrNull { it.id == s.rhythmId }
            out.appendLine("$id (rhythm ${s.rhythmId}: ${r?.structure}) kit ${s.parts.filter { it.role == PartRole.DRUMS }.map { it.presetId }}")
            for ((k, v) in rows) out.appendLine("   %-10s %s|%s".format(k, String(v, 0, 16), String(v, 16, 16)))
        }
        println(out)
    }
}
