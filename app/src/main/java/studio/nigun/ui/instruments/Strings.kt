package studio.nigun.ui.instruments

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.material3.Text
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import studio.nigun.model.Chord
import studio.nigun.model.baseTuning
import studio.nigun.stepMandal
import studio.nigun.model.diatonicChord
import studio.nigun.ui.components.StudioButton
import studio.nigun.ui.theme.C

/**
 * Orientation-free geometry for long-necked instruments. Everything is computed along the strings
 * ("along", nut = 0) and across them ("across", lowest string first); landscape lays the neck
 * left-to-right with the low string on top (as the player sees it), portrait stands it up with the
 * nut at the top and the low string on the left.
 */
class NeckGeo(val box: Size, val strings: Int, neckFrac: Float, val spanSemis: Float) {
    val vertical = box.height > box.width * 1.15f
    val L = if (vertical) box.height else box.width
    val A = if (vertical) box.width else box.height
    val neckLen = L * neckFrac
    val margin = A * 0.19f
    fun pt(along: Float, across: Float) = if (vertical) Offset(across, along) else Offset(along, across)
    fun along(p: Offset) = if (vertical) p.y else p.x
    fun across(p: Offset) = if (vertical) p.x else p.y
    fun rect(a0: Float, a1: Float, c0: Float, c1: Float): Rect = if (vertical) Rect(min(c0, c1), min(a0, a1), max(c0, c1), max(a0, a1)) else Rect(min(a0, a1), min(c0, c1), max(a0, a1), max(c0, c1))
    fun stringAt(s: Int) = margin + (A - 2 * margin) * (s + 0.5f) / strings
    val spacing get() = (A - 2 * margin) / strings
    fun stringFor(p: Offset): Int = ((across(p) - margin) / spacing).toInt().coerceIn(0, strings - 1)
    /** Position along the neck of an interval of [semis] above the open string (real fret spacing). */
    fun posOf(semis: Float): Float = neckLen * (1f - 2f.pow(-semis / 12f)) / (1f - 2f.pow(-spanSemis / 12f))
    fun semisAt(along: Float): Float {
        val k = (along / neckLen).coerceIn(0f, 1.05f) * (1f - 2f.pow(-spanSemis / 12f))
        return (-12f * ln((1f - k).coerceAtLeast(0.05f)) / ln(2f))
    }
    fun linear(a0: Float, a1: Float, colors: List<Color>): Brush = if (vertical) Brush.horizontalGradient(colors, a0, a1) else Brush.verticalGradient(colors, a0, a1)
    fun alongBrush(a0: Float, a1: Float, colors: List<Color>): Brush = if (vertical) Brush.verticalGradient(colors, a0, a1) else Brush.horizontalGradient(colors, a0, a1)
}

enum class BodyStyle { GUITAR, ELECTRIC_BASS, BOUZOUKI, OUD, SAZ, VIOLIN, CELLO, REBAB }

data class NeckSpec(
    val id: String,
    /** open strings at octave 4, lowest first */
    val tuning: List<Int>,
    val frets: Int,
    val fretless: Boolean,
    /** frets placed for the current maqam (quarter-tone frets where the maqam has them) */
    val maqamFrets: Boolean,
    val doubled: Boolean,
    val board: Pair<Color, Color>,
    val body: BodyStyle,
    val chords: Boolean,
    val neckFrac: Float = 0.68f,
)

object Necks {
    val guitar = NeckSpec("guitar", listOf(40, 45, 50, 55, 59, 64), 12, false, false, false, Mat.rosewood, BodyStyle.GUITAR, true)
    val bass = NeckSpec("bass", listOf(28, 33, 38, 43), 12, false, false, false, Mat.rosewood, BodyStyle.ELECTRIC_BASS, false)
    val bouzouki = NeckSpec("bouzouki", listOf(48, 53, 57, 62), 14, false, false, true, Mat.ebony, BodyStyle.BOUZOUKI, true)
    val saz = NeckSpec("saz", listOf(50, 55, 57), 17, false, true, true, Mat.maple, BodyStyle.SAZ, false, 0.74f)
    val buzuq = NeckSpec("buzuq", listOf(48, 55), 17, false, true, true, Mat.walnut, BodyStyle.SAZ, false, 0.74f)
    val oud = NeckSpec("oud", listOf(36, 41, 45, 50, 55, 60), 0, true, false, true, Mat.ebony, BodyStyle.OUD, false, 0.58f)
    val violin = NeckSpec("violin", listOf(55, 62, 69, 76), 0, true, false, false, Mat.ebony, BodyStyle.VIOLIN, false, 0.6f)
    val arabicViolin = NeckSpec("violin.arabic", listOf(55, 62, 67, 74), 0, true, false, false, Mat.ebony, BodyStyle.VIOLIN, false, 0.6f)
    val cello = NeckSpec("cello", listOf(36, 43, 50, 57), 0, true, false, false, Mat.ebony, BodyStyle.CELLO, false, 0.6f)
    val rebab = NeckSpec("rebab", listOf(55, 62), 0, true, false, false, Mat.walnut, BodyStyle.REBAB, false, 0.6f)

    fun of(id: String): NeckSpec = when (id) {
        "bass" -> bass; "bouzouki" -> bouzouki; "saz" -> saz; "buzuq" -> buzuq; "oud" -> oud
        "violin" -> violin; "violin.arabic" -> arabicViolin; "cello" -> cello; "rebab" -> rebab
        else -> guitar
    }
}

/** Fret positions in semitones above the open string for a fretted neck (maqam frets move with the tuning). */
fun fretSemis(pc: Player, spec: NeckSpec, open: Int): List<Pair<Int, Float>> = (1..spec.frets).map { f ->
    val n = open + f
    f to (if (spec.maqamFrets) pc.tuned(n) - pc.tuned(open) else f.toFloat())
}

// =============================================================================================
// Plucked necks: guitar, bass, bouzouki, saz, buzuq (fretted) and oud (fretless with risha)
// =============================================================================================

@Composable
fun NeckView(pc: Player, spec: NeckSpec, modifier: Modifier = Modifier) {
    var box by remember { mutableStateOf(Size(1f, 1f)) }
    val fretted = remember(spec.id) { mutableStateMapOf<Int, Float>() }      // string -> stopped semitones (0 = open, -1 = muted)
    val ringing = remember(spec.id) { mutableStateMapOf<Int, Int>() }        // string -> sounding MIDI note
    val owner = remember(spec.id) { HashMap<Long, Int>() }                    // pointer on the neck -> string
    val downAcross = remember(spec.id) { HashMap<Long, Float>() }
    val lastAcross = remember(spec.id) { HashMap<Long, Float>() }
    val lastT = remember(spec.id) { HashMap<Long, Long>() }
    var lead by remember(spec.id) { mutableIntStateOf(-1) }
    var leadNote by remember(spec.id) { mutableIntStateOf(0) }
    var risha by remember { mutableStateOf<Offset?>(null) }
    var activeChord by remember(spec.id) { mutableIntStateOf(-1) }
    FxDriver(pc.fx)
    val tuning = spec.tuning.map { it + (pc.octave - 4) * 12 }
    val geo = NeckGeo(box, tuning.size, spec.neckFrac, if (spec.fretless) 12f else spec.frets + 0.5f)

    fun stoppedPitch(s: Int): Float = pc.tuned(tuning[s]) + (fretted[s]?.coerceAtLeast(0f) ?: 0f)

    fun pluck(s: Int, vel: Float) {
        val f = fretted[s] ?: 0f
        if (f < 0f) return
        ringing.remove(s)?.let { pc.off(it) }
        val note: Int
        if (spec.fretless) {
            val (n, b) = pc.nearestTuned(stoppedPitch(s))
            pc.sink.bend(b); note = n
        } else note = tuning[s] + f.toInt()
        pc.on(note, vel, tap = false); ringing[s] = note
        lead = s; leadNote = note
        pc.haptics?.tap(vel * 0.7f)
        pc.fx.hit(100 + s, Offset.Zero, vel, 1400, replace = true)
    }

    fun magnet(s: Int, semis: Float): Float {
        // soft magnet to the maqam degrees: exact intonation when close, free glides in between
        val open = tuning[s]
        var best = semis; var bestD = 0.12f
        for (n in open..open + 13) if (pc.inScale(n)) { val d = abs(pc.tuned(n) - pc.tuned(open) - semis); if (d < bestD) { bestD = d; best = pc.tuned(n) - pc.tuned(open) } }
        return best
    }

    fun neckDown(t: Tp, s: Int) {
        val a = geo.along(t.pos)
        if (spec.fretless) {
            fretted[s] = magnet(s, geo.semisAt(a))
            if (lead == s && ringing[s] != null) pc.sink.bend(stoppedPitch(s) - pc.tuned(leadNote))
            else pluck(s, strikeVelocity(0.45f, t))     // hammer-on
        } else {
            val semis = fretSemis(pc, spec, tuning[0])     // the frets are shared by all strings
            // the zone of fret f runs from fret f-1 to fret f
            val f = semis.firstOrNull { (_, st) -> a <= geo.posOf(st) }?.first ?: spec.frets
            fretted[s] = f.toFloat()
            pluck(s, strikeVelocity(0.55f, t))
        }
    }

    fun chordShape(c: Chord): Map<Int, Float> = tuning.mapIndexed { s, open ->
        val f = (0..4).firstOrNull { f -> Math.floorMod(open + f - c.root, 12) in c.quality.intervals.map { it % 12 } } ?: -1
        s to f.toFloat()
    }.toMap()

    Column(modifier.fillMaxSize()) {
        if (spec.chords) {
            val chords = (0 until 7).map { diatonicChord(pc.root, if (pc.scale.intervals.size == 7) pc.scale else studio.nigun.model.ScaleType.MAJOR, it) }
            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(bottom = 4.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                chords.forEachIndexed { i, c ->
                    StudioButton(label = c.name(), active = activeChord == i) {
                        if (activeChord == i) { activeChord = -1; fretted.clear() }
                        else { activeChord = i; fretted.clear(); fretted.putAll(chordShape(c)) }
                    }
                }
            }
        }
        Canvas(Modifier.fillMaxSize().testTag("stage.${spec.id}").onSizeChanged { box = Size(it.width.toFloat(), it.height.toFloat()) }
            .multiTouch(geo.box to spec.id, onDown = { t ->
                val s = geo.stringFor(t.pos)
                if (geo.along(t.pos) < geo.neckLen) {
                    owner[t.id] = s; downAcross[t.id] = geo.across(t.pos)
                    neckDown(t, s)
                } else {
                    lastAcross[t.id] = geo.across(t.pos); lastT[t.id] = t.time
                    risha = t.pos
                    pluck(s, strikeVelocity(0.75f, t))
                }
            }, onMove = { t, _ ->
                val s0 = owner[t.id]
                if (s0 != null) {
                    if (spec.fretless) {
                        fretted[s0] = magnet(s0, geo.semisAt(geo.along(t.pos)))
                        if (lead == s0 && ringing[s0] != null) pc.sink.bend(stoppedPitch(s0) - pc.tuned(leadNote))
                    } else if (lead == s0 && ringing[s0] != null) {
                        // push the string across the fret: a real string bend, up to a whole tone
                        val push = abs(geo.across(t.pos) - (downAcross[t.id] ?: geo.across(t.pos))) / (geo.spacing * 1.6f)
                        pc.sink.bend((push * 2f).coerceAtMost(2f))
                    }
                    return@multiTouch
                }
                val la = lastAcross[t.id] ?: return@multiTouch
                risha = t.pos
                val a = geo.across(t.pos)
                val s1 = geo.stringFor(t.pos); val sPrev = ((la - geo.margin) / geo.spacing).toInt().coerceIn(0, tuning.size - 1)
                if (s1 != sPrev) {
                    val dt = (t.time - (lastT[t.id] ?: t.time)).coerceAtLeast(1)
                    val vel = (0.3f + abs(a - la) / dt / 5f).coerceIn(0.2f, 1f)
                    val range = if (s1 > sPrev) (sPrev + 1)..s1 else (sPrev - 1) downTo s1
                    for (s in range) pluck(s, vel)
                    lastAcross[t.id] = a; lastT[t.id] = t.time
                }
            }, onUp = { t ->
                owner.remove(t.id)?.let { s ->
                    if (activeChord < 0 && owner.values.none { it == s }) {
                        fretted.remove(s)
                        if (spec.fretless) {
                            // pull-off: the still-ringing string glides back to its open pitch
                            if (lead == s && ringing[s] != null) pc.sink.bend(stoppedPitch(s) - pc.tuned(leadNote))
                        } else {
                            ringing.remove(s)?.let { pc.off(it) }
                            if (lead == s) pc.sink.bend(0f)
                        }
                    }
                }
                lastAcross.remove(t.id); lastT.remove(t.id)
            })
        ) {
            val fx = pc.fx; fx.now
            val g = NeckGeo(size, tuning.size, spec.neckFrac, geo.spanSemis)
            drawNeckInstrument(g, spec, pc, tuning, fretted, ringing.keys)
            risha?.takeIf { spec.body == BodyStyle.OUD }?.let { p ->
                // the risha (plectrum) where the right hand plays
                val dir = g.pt(0f, 1f) - g.pt(0f, 0f)
                val q = Path().apply {
                    moveTo(p.x, p.y)
                    val tip = p + Offset(dir.y, dir.x) * 0f + Offset(-dir.x * 0f, 0f)
                    lineTo(tip.x + (if (g.vertical) 18f else 90f), tip.y + (if (g.vertical) 90f else -18f))
                    lineTo(tip.x + (if (g.vertical) 30f else 84f), tip.y + (if (g.vertical) 84f else -30f))
                    close()
                }
                drawPath(q, Brush.linearGradient(listOf(Color(0xFFF4E8D0), Color(0xFFB89A6A)), p, p + Offset(80f, 80f)))
                drawPath(q, Color.Black.copy(alpha = 0.3f), style = Stroke(1.2f))
            }
        }
    }
}

/** Fingerboard, frets or maqam markers, the body and the strings, with vibrating strings. */
fun DrawScope.drawNeckInstrument(g: NeckGeo, spec: NeckSpec, pc: Player, tuning: List<Int>, stopped: Map<Int, Float>, ringing: Set<Int>) {
    val fx = pc.fx
    val boardC0 = g.A * 0.13f; val boardC1 = g.A * 0.87f
    // body (drawn first, under the strings)
    drawBody(g, spec)
    // fingerboard
    val board = g.rect(0f, g.neckLen + (if (spec.fretless) g.L * 0.06f else 0f), boardC0, boardC1)
    shadowRect(board, 6f, 0.45f, 6f, 6f)
    drawRect(g.linear(boardC0, boardC1, listOf(shade(spec.board.second, -0.1f), spec.board.first, shade(spec.board.first, 0.06f), spec.board.second)), board.topLeft, board.size)
    wood(board, spec.board, 21, vertical = g.vertical, grain = 0.5f)
    // nut
    val nut = g.rect(0f, g.L * 0.012f, boardC0, boardC1)
    drawRect(g.linear(boardC0, boardC1, listOf(Color(0xFFF7F1E1), Color(0xFFD9CDB2))), nut.topLeft, nut.size)
    if (!spec.fretless) {
        tuning.indices.take(1).forEach { _ ->
            val open = tuning[0]
            fretSemis(pc, spec, open).forEach { (f, st) ->
                val a = g.posOf(st)
                val inScale = !spec.maqamFrets || pc.inScale(open + f)
                val fr = g.rect(a - 2.5f, a + 2.5f, boardC0, boardC1)
                if (spec.body == BodyStyle.SAZ) {
                    // tied gut frets: faint when the maqam does not use that fret
                    drawRect(Color(0xFFE8D8B0).copy(alpha = if (inScale) 0.95f else 0.22f), fr.topLeft, fr.size)
                    drawRect(Color.Black.copy(alpha = 0.25f), g.rect(a + 2.5f, a + 4f, boardC0, boardC1).topLeft, g.rect(a + 2.5f, a + 4f, boardC0, boardC1).size)
                    val cents = pc.tuning()[Math.floorMod(open + f, 12)]
                    if (inScale && cents != 0f) label(studio.nigun.model.centsMark(cents), g.pt(a - 14f, boardC0 - 2f).x, g.pt(a - 14f, boardC0 - 10f).y, 10.sp.toPx(), C.copper, bold = true)
                } else {
                    drawRect(g.linear(boardC0, boardC1, listOf(Color(0xFF8E9399), Color(0xFFF1F3F5), Color(0xFF9DA2A8))), fr.topLeft, fr.size)
                }
            }
            // inlays
            if (spec.body != BodyStyle.SAZ) listOf(3, 5, 7, 9, 12, 15).filter { it <= spec.frets }.forEach { f ->
                val a = (g.posOf(f - 1f) + g.posOf(f.toFloat())) / 2
                val mid = (boardC0 + boardC1) / 2
                if (f == 12) listOf(0.3f, 0.7f).forEach { k -> val c = g.pt(a, boardC0 + (boardC1 - boardC0) * k); drawCircle(pearl(c, 7f), 7f, c) }
                else { val c = g.pt(a, mid); drawCircle(pearl(c, 7f), 7f, c) }
            }
        }
    } else {
        // fretless: maqam degrees as dots on each string, where the finger must stop it (the maqam's real
        // positions: the tuned pitch, so a half-flat sits between the frets of a guitar); the quarter-tone
        // degrees are larger, copper, and named with their sign ("E½♭") on the lowest string's side
        val hebrew = pc.vm.ui.value.hebrew
        val tn = pc.tuning()
        tuning.forEachIndexed { s, open ->
            for (n in open + 1..open + 12) if (pc.inScale(n)) {
                val a = g.posOf(pc.tuned(n) - pc.tuned(open))
                val c = g.pt(a, g.stringAt(s) + g.spacing * 0.32f)
                val cents = tn[Math.floorMod(n, 12)]
                val quarter = studio.nigun.model.QuarterTones.isQuarter(cents)
                val tonic = Math.floorMod(n - pc.root, 12) == 0
                drawCircle((if (quarter) Color(0xFFFF8A4C) else if (cents != 0f) Color(0xFFFFA36B) else Color(0xFFE8DCC0)).copy(alpha = if (quarter) 0.9f else 0.55f),
                    (if (quarter || tonic) 2.4f else 1.6f) * density, c)
                if (quarter && s == 0) {
                    val lp = g.pt(a, g.stringAt(s) - g.spacing * 0.5f)
                    label(studio.nigun.model.QuarterTones.name(n, cents, hebrew), lp.x, lp.y, 10.sp.toPx(), Color(0xFFFFB07A), bold = true, shadow = true)
                }
            }
        }
    }
    // strings: from the nut to the bridge
    val bridgeAt = bridgeAlong(g, spec)
    tuning.forEachIndexed { s, _ ->
        val c = g.stringAt(s)
        val h = fx.hits.lastOrNull { it.key == 100 + s }
        val amp = if (h != null) (1f - fx.age(h)).pow(1.6f) * g.spacing * 0.22f * h.strength else 0f
        val st = stopped[s]
        val from = if (st != null && st > 0f) (if (spec.fretless) g.posOf(st) else g.posOf(fretSemis(pc, spec, tuning[0]).getOrNull(st.toInt() - 1)?.second ?: st)) else 0f
        val width = density * 0.85f * when {
            spec.body == BodyStyle.ELECTRIC_BASS || spec.body == BodyStyle.CELLO -> 4.5f - s * 0.5f
            else -> (3.4f - s * 0.38f).coerceAtLeast(1.1f)
        }
        val wound = spec.body != BodyStyle.OUD && s < tuning.size / 2 || spec.body == BodyStyle.ELECTRIC_BASS
        val col = when (spec.body) {
            BodyStyle.OUD, BodyStyle.REBAB -> Mat.nylon
            BodyStyle.GUITAR -> if (wound) Mat.woundString else Mat.steelString
            else -> if (wound) Color(0xFFBFC3C9) else Mat.steelString
        }
        val offs = if (spec.doubled) listOf(-g.spacing * 0.09f, g.spacing * 0.09f) else listOf(0f)
        offs.forEach { o ->
            // the stopped part (nut to finger) is drawn without vibration
            if (from > 0f) string(g.pt(0f, c + o), g.pt(from, c + o), width, col.copy(alpha = 0.8f), wound)
            string(g.pt(from, c + o), g.pt(bridgeAt, c + o), width, if (s in ringing && amp > 0.5f) shade(col, 0.15f) else col, wound, amp, fx.now / 9f + s)
        }
        // finger on the string
        if (st != null && st > 0f) {
            val p = g.pt(from - (if (spec.fretless) 0f else min(18f, g.posOf(1f) * 0.35f)), c)
            drawCircle(Color.Black.copy(alpha = 0.3f), g.spacing * 0.3f, p + Offset(2f, 3f))
            drawCircle(Brush.radialGradient(listOf(Color(0xFFFFE0A8), C.brass), p - Offset(4f, 4f), g.spacing * 0.34f), g.spacing * 0.28f, p)
        }
        if (st != null && st < 0f) label("×", g.pt(g.L * 0.03f, c).x, g.pt(g.L * 0.03f, c).y, 18.sp.toPx(), C.record, bold = true)
    }
}

/** Where the strings end on the bridge (matches the drawn bridge). */
fun bridgeAlong(g: NeckGeo, spec: NeckSpec): Float {
    val a0 = g.neckLen * (if (spec.body == BodyStyle.OUD || spec.body == BodyStyle.SAZ) 0.9f else 0.94f); val a1 = g.L - 4f
    return when (spec.body) {
        BodyStyle.GUITAR, BodyStyle.BOUZOUKI -> a0 + (a1 - a0) * 0.818f
        BodyStyle.ELECTRIC_BASS -> a0 + (a1 - a0) * 0.85f
        BodyStyle.OUD -> a0 + (a1 - a0) * 0.875f
        BodyStyle.SAZ -> a0 + (a1 - a0) * 0.855f
        else -> g.L * 0.86f
    }
}

/** Half-ellipse profile between [s] and [e] (0 outside): used to build body outlines. */
private fun ell(t: Float, s: Float, e: Float): Float {
    if (t < s || t > e) return 0f
    val m = (s + e) / 2; val h = (e - s) / 2
    return kotlin.math.sqrt((1f - ((t - m) / h).pow(2)).coerceAtLeast(0f))
}

/** Outline of a body from [a0] to [a1] along the strings, half-width profile w(t) * A/2 around the centre line. */
private fun bodyPath(g: NeckGeo, a0: Float, a1: Float, w: (Float) -> Float): Path {
    val p = Path(); val n = 60; val c = g.A / 2
    for (i in 0..n) { val t = i / n.toFloat(); val q = g.pt(a0 + (a1 - a0) * t, c - w(t) * c); if (i == 0) p.moveTo(q.x, q.y) else p.lineTo(q.x, q.y) }
    for (i in n downTo 0) { val t = i / n.toFloat(); val q = g.pt(a0 + (a1 - a0) * t, c + w(t) * c); p.lineTo(q.x, q.y) }
    p.close(); return p
}

private fun profile(style: BodyStyle): (Float) -> Float = when (style) {
    BodyStyle.GUITAR -> { t -> max(0.74f * ell(t, -0.02f, 0.47f), 0.97f * ell(t, 0.3f, 1f)) }
    BodyStyle.ELECTRIC_BASS -> { t -> max(0.8f * ell(t, -0.1f, 0.5f), 0.97f * ell(t, 0.25f, 1f)) }
    BodyStyle.BOUZOUKI -> { t -> 0.97f * ell(t, -0.12f, 1f) }
    BodyStyle.OUD -> { t -> 0.98f * ell(t, -0.3f, 1f) * (0.82f + 0.18f * t) }
    BodyStyle.SAZ -> { t -> 0.92f * ell(t, -0.2f, 1f) * (0.8f + 0.2f * t) }
    BodyStyle.VIOLIN, BodyStyle.CELLO -> { t -> max(max(0.8f * ell(t, -0.02f, 0.44f), 0.96f * ell(t, 0.5f, 1f)), 0.62f * ell(t, 0.2f, 0.75f)) }
    BodyStyle.REBAB -> { t -> 0.86f * ell(t, -0.25f, 1.15f) }
}

private fun DrawScope.drawBody(g: NeckGeo, spec: NeckSpec) {
    val a0 = g.neckLen * (if (spec.body == BodyStyle.OUD || spec.body == BodyStyle.SAZ) 0.9f else 0.94f); val a1 = g.L - 4f
    val mid = g.A / 2
    val prof = profile(spec.body)
    val outline = bodyPath(g, a0, a1, prof)
    val bounds = outline.getBounds()
    // contact shadow
    drawPath(bodyPath(g, a0 + 10f, a1 + 6f, prof), Color.Black.copy(alpha = 0.45f))
    fun inner(k: Float) = bodyPath(g, a0 + (a1 - a0) * (1 - k) / 2 * 0.2f, a1 - (a1 - a0) * (1 - k) / 2 * 0.2f) { t -> prof(t) * k }
    when (spec.body) {
        BodyStyle.GUITAR, BodyStyle.BOUZOUKI -> {
            drawPath(outline, Brush.radialGradient(listOf(Color(0xFF6A3A1A), Color(0xFF2A1408)), bounds.center, bounds.maxDimension * 0.6f))
            val top = inner(0.96f)
            drawPath(top, Brush.radialGradient(listOf(shade(Mat.spruce.first, 0.12f), Mat.spruce.first, Mat.spruce.second), bounds.center, bounds.maxDimension * 0.65f))
            drawPath(top, Color(0xFF2A1A0E), style = Stroke(3f))
            val hole = g.pt(a0 + (a1 - a0) * (if (spec.body == BodyStyle.GUITAR) 0.3f else 0.36f), mid)
            val hr = g.A * (if (spec.body == BodyStyle.GUITAR) 0.17f else 0.12f)
            for (k in 0 until 6) drawCircle(if (k % 2 == 0) Color(0xFF3A2414) else Color(0xFFE9DCC0), hr * (1.32f - k * 0.04f), hole, style = Stroke(hr * 0.035f))
            drawCircle(Brush.radialGradient(listOf(Color(0xFF0A0604), Color(0xFF1E120A)), hole, hr), hr, hole)
            if (spec.body == BodyStyle.BOUZOUKI) { val pg = hole + (g.pt(hr * 1.6f, hr * 1.2f) - g.pt(0f, 0f)); drawCircle(Brush.radialGradient(listOf(Color(0xFF6A3A1A), Color(0xFF2A1408)), pg, hr), hr * 0.7f, pg) }
            val br = g.rect(a0 + (a1 - a0) * 0.8f, a0 + (a1 - a0) * 0.84f, g.A * 0.2f, g.A * 0.8f)
            drawRoundRect(Brush.linearGradient(Mat.rosewood.toList(), br.topLeft, br.bottomRight), br.topLeft, br.size, CornerRadius(8f))
            val sd = g.rect(a0 + (a1 - a0) * 0.815f, a0 + (a1 - a0) * 0.822f, g.A * 0.24f, g.A * 0.76f)
            drawRect(Color(0xFFF3ECDA), sd.topLeft, sd.size)
        }
        BodyStyle.ELECTRIC_BASS -> {
            drawPath(outline, Brush.radialGradient(listOf(Color(0xFFE6A84A), Color(0xFFA0401A), Color(0xFF2A0C04)), bounds.center, bounds.maxDimension * 0.55f))
            drawPath(outline, Color.White.copy(alpha = 0.25f), style = Stroke(3f))
            for (pa in listOf(0.45f, 0.62f)) {
                val a = a0 + (a1 - a0) * pa
                val pu = g.rect(a, a + g.L * 0.035f, g.A * 0.2f, g.A * 0.8f)
                drawRoundRect(Color(0xFF141414), pu.topLeft, pu.size, CornerRadius(8f))
                for (s in 0 until g.strings) drawCircle(Mat.chromeMetal[1], 4f, g.pt(a + g.L * 0.0175f, g.stringAt(s)))
            }
            val br = g.rect(a0 + (a1 - a0) * 0.82f, a0 + (a1 - a0) * 0.88f, g.A * 0.22f, g.A * 0.78f)
            drawRect(Brush.linearGradient(Mat.chromeMetal, br.topLeft, br.bottomRight), br.topLeft, br.size)
        }
        BodyStyle.OUD -> {
            // the ribbed bowl shows at the edge, spruce soundboard with three carved rosettes
            drawPath(outline, Brush.radialGradient(listOf(Mat.oudBowl.first, Mat.oudBowl.second), bounds.center, bounds.maxDimension * 0.6f))
            val sb = inner(0.93f)
            drawPath(sb, Brush.radialGradient(listOf(shade(Mat.spruce.first, 0.1f), Mat.spruce.first, Mat.spruce.second), bounds.center, bounds.maxDimension * 0.6f))
            drawPath(sb, Color(0xFF3A2414), style = Stroke(2.5f))
            val big = g.pt(a0 + (a1 - a0) * 0.36f, mid)
            val br = g.A * 0.16f
            drawCircle(Color(0xFF2A1A0E).copy(alpha = 0.88f), br, big)
            for (k in 0 until 8) star8(polar(big, br * 0.62f, k * PI.toFloat() / 4), br * 0.26f, Color(0xFFE8D2A0), 1.4f)
            star8(big, br * 0.42f, Color(0xFFE8D2A0), 1.8f)
            drawCircle(Color(0xFFE8D2A0), br, big, style = Stroke(2.5f))
            for (k in listOf(-1f, 1f)) {
                val sm = g.pt(a0 + (a1 - a0) * 0.6f, mid + k * g.A * 0.27f)
                drawCircle(Color(0xFF2A1A0E).copy(alpha = 0.88f), br * 0.36f, sm); star8(sm, br * 0.28f, Color(0xFFE8D2A0), 1.2f)
            }
            // the pick guard under the risha
            val pg = g.pt(a0 + (a1 - a0) * 0.66f, mid)
            drawOval(Color(0xFF3A1C0C).copy(alpha = 0.35f), Rect(pg, g.A * 0.09f).topLeft, Rect(pg, g.A * 0.09f).size)
            val bridge = g.rect(a0 + (a1 - a0) * 0.86f, a0 + (a1 - a0) * 0.89f, g.A * 0.18f, g.A * 0.82f)
            drawRoundRect(Brush.linearGradient(Mat.walnut.toList(), bridge.topLeft, bridge.bottomRight), bridge.topLeft, bridge.size, CornerRadius(5f))
        }
        BodyStyle.SAZ -> {
            drawPath(outline, Brush.radialGradient(listOf(Mat.mahogany.first, Mat.mahogany.second), bounds.center, bounds.maxDimension * 0.6f))
            val sb = inner(0.9f)
            drawPath(sb, Brush.radialGradient(listOf(Mat.spruce.first, Mat.spruce.second), bounds.center, bounds.maxDimension * 0.6f))
            for (k in listOf(-1f, 1f)) drawCircle(Color(0xFF1A0E06), g.A * 0.04f, g.pt(a0 + (a1 - a0) * 0.4f, mid + k * g.A * 0.24f))
            val bridge = g.rect(a0 + (a1 - a0) * 0.84f, a0 + (a1 - a0) * 0.87f, g.A * 0.25f, g.A * 0.75f)
            drawRect(Color(0xFF3A2414), bridge.topLeft, bridge.size)
        }
        BodyStyle.VIOLIN, BodyStyle.CELLO, BodyStyle.REBAB -> {
            val tone = if (spec.body == BodyStyle.REBAB) Mat.walnut else if (spec.body == BodyStyle.CELLO) Mat.mahogany else (Color(0xFFC0602A) to Color(0xFF5A1E08))
            drawPath(outline, Brush.radialGradient(listOf(shade(tone.first, 0.3f), tone.first, tone.second), bounds.center - Offset(bounds.width * 0.1f, bounds.height * 0.1f), bounds.maxDimension * 0.6f))
            drawPath(inner(0.95f), Color(0xFF1A0A04).copy(alpha = 0.6f), style = Stroke(2f))   // purfling
            if (spec.body == BodyStyle.REBAB) {
                val c = g.pt(a0 + (a1 - a0) * 0.55f, mid); skin(c, g.A * 0.36f, Mat.goatSkin)
            } else {
                for (k in listOf(-1f, 1f)) {
                    val cc = mid + k * g.A * 0.26f
                    val p = Path()
                    val p0 = g.pt(a0 + (a1 - a0) * 0.46f, cc); val p1 = g.pt(a0 + (a1 - a0) * 0.58f, cc + k * g.A * 0.05f); val p2 = g.pt(a0 + (a1 - a0) * 0.7f, cc)
                    p.moveTo(p0.x, p0.y); p.quadraticTo(p1.x, p1.y, p2.x, p2.y)
                    drawPath(p, Color(0xFF140804), style = Stroke(5f, cap = StrokeCap.Round))
                    drawCircle(Color(0xFF140804), 6f, p0); drawCircle(Color(0xFF140804), 6f, p2)
                }
                // tailpiece
                val tp = g.rect(a0 + (a1 - a0) * 0.74f, a1 - (a1 - a0) * 0.03f, g.A * 0.36f, g.A * 0.64f)
                drawRoundRect(Brush.linearGradient(Mat.ebony.toList(), tp.topLeft, tp.bottomRight), tp.topLeft, tp.size, CornerRadius(14f))
            }
            val bridge = g.rect(g.L * 0.855f, g.L * 0.865f, g.A * 0.2f, g.A * 0.8f)
            drawRect(Mat.maple.first, bridge.topLeft, bridge.size)
        }
    }
}

// =============================================================================================
// Bowed: violin, Arabic violin, cello, rebab. Fretless fingerboard + bow zone you stroke.
// =============================================================================================

@Composable
fun BowedView(pc: Player, spec: NeckSpec, modifier: Modifier = Modifier) {
    var box by remember { mutableStateOf(Size(1f, 1f)) }
    val stopped = remember(spec.id) { mutableStateMapOf<Int, Float>() }
    val fingers = remember(spec.id) { HashMap<Long, Pair<Int, Float>>() }      // pointer -> (string, semis)
    var bowString by remember(spec.id) { mutableIntStateOf(-1) }
    var bowNote by remember(spec.id) { mutableIntStateOf(-1) }
    var bowPos by remember { mutableStateOf<Offset?>(null) }
    val bowId = remember { longArrayOf(-1L) }
    val motion = remember { floatArrayOf(0f, 0f, 0f, 0f) }    // last along, last time, speed, last move time
    var bowing by remember { mutableStateOf(false) }
    FxDriver(pc.fx)
    val tuning = spec.tuning.map { it + (pc.octave - 4) * 12 }
    val geo = NeckGeo(box, tuning.size, spec.neckFrac, 12f)

    fun pitch(s: Int) = pc.tuned(tuning[s]) + (stopped[s] ?: 0f)
    fun refreshStop(s: Int) {
        val v = fingers.values.filter { it.first == s }.maxOfOrNull { it.second }
        if (v == null) stopped.remove(s) else stopped[s] = v
        if (bowString == s && bowNote >= 0) pc.sink.bend(pitch(s) - pc.tuned(bowNote))
    }
    fun magnet(s: Int, semis: Float): Float {
        val open = tuning[s]
        var best = semis; var bestD = 0.12f
        for (n in open..open + 13) if (pc.inScale(n)) { val d = abs(pc.tuned(n) - pc.tuned(open) - semis); if (d < bestD) { bestD = d; best = pc.tuned(n) - pc.tuned(open) } }
        return best
    }
    fun startBow(s: Int, t: Tp) {
        val (n, b) = pc.nearestTuned(pitch(s))
        pc.sink.bend(b); pc.sink.expression(0.3f)
        pc.on(n, strikeVelocity(0.55f, t), tap = false)
        bowString = s; bowNote = n
    }
    fun stopBow() {
        if (bowNote >= 0) pc.off(bowNote)
        bowNote = -1; bowString = -1; bowing = false; bowPos = null
        pc.sink.expression(1f); pc.sink.bend(0f)
    }
    // a bow resting without motion fades, like real bow pressure without speed
    LaunchedEffect(bowing) {
        var lastMoveFrame = 0L; var lastDecay = 0L
        while (bowing) {
            val t = withFrameMillis { it }
            if (motion[3] < 0f) { motion[3] = 0f; lastMoveFrame = t }       // the bow moved since the last frame
            if (lastMoveFrame == 0L) lastMoveFrame = t
            if (t - lastMoveFrame > 140 && t - lastDecay >= 50) {
                lastDecay = t
                motion[2] *= 0.6f
                pc.sink.expression((0.15f + motion[2] * 0.5f).coerceIn(0.15f, 1.2f))
            }
        }
    }
    Canvas(modifier.fillMaxSize().testTag("stage.${spec.id}").onSizeChanged { box = Size(it.width.toFloat(), it.height.toFloat()) }
        .multiTouch(geo.box to spec.id, onDown = { t ->
            val s = geo.stringFor(t.pos)
            if (geo.along(t.pos) < geo.neckLen) {
                fingers[t.id] = s to magnet(s, geo.semisAt(geo.along(t.pos))); refreshStop(s)
            } else if (bowId[0] < 0) {
                bowId[0] = t.id; bowing = true; bowPos = t.pos
                motion[0] = geo.along(t.pos); motion[1] = t.time.toFloat(); motion[2] = 0f; motion[3] = -1f
                startBow(s, t)
            }
        }, onMove = { t, _ ->
            fingers[t.id]?.let { (s, _) -> fingers[t.id] = s to magnet(s, geo.semisAt(geo.along(t.pos))); refreshStop(s); return@multiTouch }
            if (t.id != bowId[0]) return@multiTouch
            bowPos = t.pos
            val s = geo.stringFor(t.pos)
            if (s != bowString) { pc.off(bowNote); startBow(s, t) }     // string crossing
            val a = geo.along(t.pos)
            val dt = (t.time - motion[1]).coerceAtLeast(1f)
            val speed = abs(a - motion[0]) / dt
            motion[2] = motion[2] * 0.55f + speed * 0.45f
            motion[0] = a; motion[1] = t.time.toFloat(); motion[3] = -1f
            pc.sink.expression((0.2f + motion[2] * 0.6f).coerceIn(0.15f, 1.2f))
            pc.fx.hit(100 + s, Offset.Zero, (motion[2] * 0.6f).coerceIn(0.2f, 1f), 260, replace = true)
        }, onUp = { t ->
            fingers.remove(t.id)?.let { (s, _) -> refreshStop(s); return@multiTouch }
            if (t.id == bowId[0]) { bowId[0] = -1; stopBow() }
        })
    ) {
        val fx = pc.fx; fx.now
        val g = NeckGeo(size, tuning.size, spec.neckFrac, 12f)
        drawNeckInstrument(g, spec, pc, tuning, stopped, if (bowString >= 0) setOf(bowString) else emptySet())
        // bow zone hint and the bow itself where it touches the strings
        bowPos?.let { p ->
            val a = g.along(p)
            val hair0 = g.pt(a, -g.A * 0.2f); val hair1 = g.pt(a, g.A * 1.2f)
            drawLine(Color.Black.copy(alpha = 0.35f), hair0 + Offset(3f, 4f), hair1 + Offset(3f, 4f), 10f)
            drawLine(Color(0xFFF3EEDF), hair0, hair1, 7f)
            val stick0 = g.pt(a + 14f, -g.A * 0.2f); val stick1 = g.pt(a + 14f, g.A * 1.2f)
            drawLine(Color(0xFF5A2A10), stick0, stick1, 6f, StrokeCap.Round)
            drawCircle(Mat.glow.copy(alpha = 0.5f), 10f, g.pt(a, g.stringAt(bowString.coerceAtLeast(0))))
        }
    }
}

// =============================================================================================
// Qanun, santur and harp: one course of strings per maqam degree, tap or sweep to pluck
// =============================================================================================

enum class BoardStyle { QANUN, SANTUR, HARP }

/** Courses stack low-to-high (bottom-to-top in portrait for qanun/santur, left-to-right otherwise). */
class BoardGeo(val box: Size, val style: BoardStyle, val count: Int) {
    val horizontalStrings = style != BoardStyle.HARP && box.height > box.width * 1.15f
    /** across = the direction courses stack in, low first; along = the string direction */
    val A = if (horizontalStrings) box.height else box.width
    val Lw = if (horizontalStrings) box.width else box.height
    val margin = A * 0.05f
    fun across(p: Offset) = if (horizontalStrings) box.height - p.y else p.x
    fun along(p: Offset) = if (horizontalStrings) p.x else p.y
    fun pt(along: Float, across: Float) = if (horizontalStrings) Offset(along, box.height - across) else Offset(across, along)
    val spacing get() = (A - 2 * margin) / count
    fun courseAt(i: Int) = margin + spacing * (i + 0.5f)
    fun courseFor(p: Offset) = ((across(p) - margin) / spacing).toInt().coerceIn(0, count - 1)
    /** string extent along, shorter for higher courses (the trapezoid) */
    fun extent(i: Int): Pair<Float, Float> {
        val k = i / (count - 1f).coerceAtLeast(1f)
        return when (style) {
            BoardStyle.QANUN -> Lw * (0.08f + 0.3f * k) to Lw * 0.9f
            BoardStyle.SANTUR -> Lw * (0.06f + 0.16f * k) to Lw * (0.94f - 0.16f * k)
            BoardStyle.HARP -> Lw * (0.08f + 0.42f * k * k) to Lw * (0.94f - 0.2f * k)
        }
    }
    /** the santur's treble bridges: left of this the course sounds an octave higher */
    fun bridge(i: Int): Float { val (a, b) = extent(i); return a + (b - a) * 0.36f }

    companion object {
        fun courses(box: Size, style: BoardStyle, density: Float): Int {
            val horiz = style != BoardStyle.HARP && box.height > box.width * 1.15f
            val a = if (horiz) box.height else box.width
            // a real qanun has 26 courses: about 26 dp per course keeps them playable and shows 3+ octaves
            return (a / (24f * density)).toInt().coerceIn(8, 30)
        }
    }
}

@Composable
fun StringBoardView(pc: Player, style: BoardStyle, modifier: Modifier = Modifier) {
    if (style == BoardStyle.QANUN) {
        Column(modifier) {
            MandalRow(pc)
            BoardCanvas(pc, style, Modifier.weight(1f))
        }
    } else BoardCanvas(pc, style, modifier)
}

/**
 * The qanun's mandals: one lever per course group (pitch class of the maqam, tonic first). A tap on the
 * upper / lower half flips it one stop up / down (quarter tones for the Arabic schools, Holdrian commas for
 * the Turkish; the maqam's own tuning of the course is always one of the stops), while playing: the
 * project's tuning changes at once and the next notes struck sound at the new pitch. The dots show the
 * stops, the lit one is where the lever is.
 */
@Composable
fun MandalRow(pc: Player) {
    val p = pc.project
    val m = studio.nigun.model.Maqamat.forScale(p.scale)
    val semis = m?.let { (it.ascending.map { d -> d.semi } + (it.descending?.map { d -> d.semi } ?: emptyList())).distinct().sorted() }
        ?: p.scale.intervals.toList()
    val tuning = p.tuning()
    val base = p.baseTuning()
    val upDesc = androidx.compose.ui.res.stringResource(studio.nigun.R.string.mq_mandal_up, "")
    val downDesc = androidx.compose.ui.res.stringResource(studio.nigun.R.string.mq_mandal_down, "")
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).background(Color(0xFF2A1A0E)).padding(horizontal = 6.dp, vertical = 3.dp).testTag("qanun.mandals"),
        horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        for (semi in semis) {
            val k = Math.floorMod(p.keyRoot + semi, 12)
            val cents = tuning[k]
            val stops = studio.nigun.model.Mandals.positions(p.school, base[k])
            val at = stops.indexOfFirst { abs(it - cents) < 0.5f }
            val name = if (studio.nigun.model.QuarterTones.isQuarter(cents)) studio.nigun.model.QuarterTones.name(k, cents, pc.vm.ui.value.hebrew)
                else studio.nigun.model.NOTE_NAMES_SHARP[k] + studio.nigun.model.centsMark(cents)
            Column(Modifier.width(54.dp).clip(androidx.compose.foundation.shape.RoundedCornerShape(6.dp))
                .background(Brush.verticalGradient(listOf(Color(0xFFE8C068), Color(0xFF9A6A2A)))), horizontalAlignment = androidx.compose.ui.Alignment.CenterHorizontally) {
                Box(Modifier.fillMaxWidth().height(22.dp).clickable(role = androidx.compose.ui.semantics.Role.Button) { pc.vm.stepMandal(k, 1) }
                    .semantics { contentDescription = upDesc + name }.testTag("mandal.up.$k"), contentAlignment = androidx.compose.ui.Alignment.Center) {
                    Text("▲", color = Color(0xFF2A1A0E), fontSize = 11.sp)
                }
                Text(name, color = Color(0xFF1A0E06), fontSize = 12.sp, maxLines = 1, modifier = Modifier.testTag("mandal.label.$k"))
                Text(String.format("%+.0f¢", cents), color = Color(0xFF3A2414), fontSize = 10.sp, maxLines = 1)
                Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                    stops.forEachIndexed { i, _ -> Box(Modifier.size(4.dp).clip(androidx.compose.foundation.shape.CircleShape).background(if (i == at) Color(0xFF2A1A0E) else Color(0x552A1A0E))) }
                }
                Box(Modifier.fillMaxWidth().height(22.dp).clickable(role = androidx.compose.ui.semantics.Role.Button) { pc.vm.stepMandal(k, -1) }
                    .semantics { contentDescription = downDesc + name }.testTag("mandal.down.$k"), contentAlignment = androidx.compose.ui.Alignment.Center) {
                    Text("▼", color = Color(0xFF2A1A0E), fontSize = 11.sp)
                }
            }
        }
    }
}

@Composable
private fun BoardCanvas(pc: Player, style: BoardStyle, modifier: Modifier = Modifier) {
    var box by remember { mutableStateOf(Size(1f, 1f)) }
    val density = androidx.compose.ui.platform.LocalDensity.current.density
    val held = remember { HashMap<Long, Int>() }                 // pointer -> sounding note
    val lastCourse = remember { HashMap<Long, Int>() }
    val lastT = remember { HashMap<Long, Long>() }
    val mallets = remember { mutableStateListOf<Offset>() }
    FxDriver(pc.fx)
    val count = BoardGeo.courses(box, style, density)
    val notes = run {
        val start = 12 * pc.octave + pc.root
        val out = ArrayList<Int>(); var n = start
        while (out.size < count) { if (pc.inScale(n)) out += n; n++ }
        out
    }
    val geo = BoardGeo(box, style, count)
    fun noteFor(i: Int, p: Offset): Int = notes[i] + (if (style == BoardStyle.SANTUR && geo.along(p) < geo.bridge(i)) 12 else 0)
    fun pluck(id: Long, i: Int, p: Offset, vel: Float) {
        held.remove(id)?.let { pc.off(it) }
        val n = noteFor(i, p)
        pc.on(n, vel, tap = false); held[id] = n
        pc.haptics?.tap(vel * 0.5f)
        pc.fx.hit(200 + i, p, vel, if (style == BoardStyle.SANTUR) 1600 else 1300, replace = true)
    }
    Canvas(modifier.fillMaxSize().testTag("stage.${style.name.lowercase()}").onSizeChanged { box = Size(it.width.toFloat(), it.height.toFloat()) }
        .multiTouch(geo.box to count, onDown = { t ->
            val i = geo.courseFor(t.pos)
            val (a0, a1) = geo.extent(i)
            val along = geo.along(t.pos)
            if (along < a0 - geo.spacing || along > a1 + geo.spacing) return@multiTouch
            lastCourse[t.id] = i; lastT[t.id] = t.time
            if (style == BoardStyle.SANTUR) { mallets.add(t.pos); if (mallets.size > 2) mallets.removeAt(0) }
            pluck(t.id, i, t.pos, strikeVelocity(0.55f + 0.4f * ((along - a0) / (a1 - a0)).coerceIn(0f, 1f), t))
        }, onMove = { t, _ ->
            val li = lastCourse[t.id] ?: return@multiTouch
            val i = geo.courseFor(t.pos)
            if (i == li) return@multiTouch
            // glissando: every course crossed sounds, velocity from the sweep speed
            val dt = (t.time - (lastT[t.id] ?: t.time)).coerceAtLeast(1)
            val vel = (0.35f + abs(i - li) * geo.spacing / dt / 4f).coerceIn(0.3f, 1f)
            val range = if (i > li) (li + 1)..i else (li - 1) downTo i
            for (k in range) { pc.on(noteFor(k, t.pos), vel, tap = false); pc.off(noteFor(k, t.pos)); pc.fx.hit(200 + k, t.pos, vel, 1100, replace = true) }
            lastCourse[t.id] = i; lastT[t.id] = t.time
        }, onUp = { t -> held.remove(t.id)?.let { pc.off(it) }; lastCourse.remove(t.id); lastT.remove(t.id) })
    ) {
        val fx = pc.fx; fx.now
        val g = BoardGeo(size, style, count)
        // body
        val poly = Path()
        val first = g.extent(0); val last = g.extent(count - 1)
        val c0 = g.courseAt(0) - g.spacing; val c1 = g.courseAt(count - 1) + g.spacing
        if (style == BoardStyle.HARP) {
            // soundboard on the diagonal, neck curve on top, column on the left
            val p0 = g.pt(first.second + 16f, c0); val p1 = g.pt(last.second + 16f, c1)
            drawLine(Brush.linearGradient(Mat.walnut.toList(), p0, p1), p0, p1, 34f, StrokeCap.Round)
            val q0 = g.pt(first.first - 18f, c0); val q1 = g.pt(last.first - 18f, c1)
            val mid = g.pt((first.first + last.first) / 2 - 60f, (c0 + c1) / 2)
            val neck = Path().apply { moveTo(q0.x, q0.y); quadraticTo(mid.x, mid.y, q1.x, q1.y) }
            drawPath(neck, Brush.linearGradient(listOf(Color(0xFFD9A65A), Color(0xFF8A5A22)), q0, q1), style = Stroke(26f, cap = StrokeCap.Round))
            drawLine(Brush.linearGradient(listOf(Color(0xFFE6B86A), Color(0xFF9A6A2A)), q0, p0), q0, p0, 22f, StrokeCap.Round)
        } else {
            val pts = listOf(g.pt(first.first - 20f, c0), g.pt(first.second + 20f, c0), g.pt(last.second + 20f, c1), g.pt(last.first - 20f, c1))
            poly.moveTo(pts[0].x, pts[0].y); pts.drop(1).forEach { poly.lineTo(it.x, it.y) }; poly.close()
            val bounds = Rect(pts.minOf { it.x }, pts.minOf { it.y }, pts.maxOf { it.x }, pts.maxOf { it.y })
            shadowRect(bounds, 8f, 0.4f, 10f, 10f)
            drawPath(poly, Brush.linearGradient(listOf(Mat.walnut.first, Mat.walnut.second), bounds.topLeft, bounds.bottomRight))
            val inner = Path()
            val ip = listOf(g.pt(first.first + 8f, c0 + 10f), g.pt(first.second - 4f, c0 + 10f), g.pt(last.second - 4f, c1 - 10f), g.pt(last.first + 8f, c1 - 10f))
            inner.moveTo(ip[0].x, ip[0].y); ip.drop(1).forEach { inner.lineTo(it.x, it.y) }; inner.close()
            drawPath(inner, Brush.linearGradient(listOf(Mat.spruce.first, Mat.spruce.second), bounds.topLeft, bounds.bottomRight))
            if (style == BoardStyle.QANUN) {
                // skin panels under the bridge and the carved rosettes
                val skinA = g.extent(0).second - g.Lw * 0.1f
                val sk = Path().apply {
                    val a = g.pt(skinA, c0 + 10f); val b = g.pt(g.Lw * 0.9f + 4f, c0 + 10f); val c = g.pt(g.Lw * 0.9f + 4f, c1 - 10f); val d = g.pt(skinA, c1 - 10f)
                    moveTo(a.x, a.y); lineTo(b.x, b.y); lineTo(c.x, c.y); lineTo(d.x, d.y); close()
                }
                drawPath(sk, Brush.linearGradient(Mat.goatSkin.toList(), g.pt(skinA, c0), g.pt(g.Lw, c1)))
                for (k in listOf(0.3f, 0.55f, 0.8f)) {
                    val rc = g.pt(g.Lw * 0.5f, c0 + (c1 - c0) * k)
                    drawCircle(Color(0xFF3A2414).copy(alpha = 0.7f), g.spacing * 1.1f, rc); star8(rc, g.spacing * 0.9f, Color(0xFFE8D2A0), 1.4f)
                }
                // mandal levers on the tuning side, one per course
                for (i in 0 until count) { val a = g.extent(i).first; drawRect(Mat.brassMetal[1], g.pt(a + 6f, g.courseAt(i) - 3f).let { Offset(min(it.x, it.x), it.y) }, Size(if (g.horizontalStrings) 14f else 6f, if (g.horizontalStrings) 6f else 14f)) }
            }
            if (style == BoardStyle.SANTUR) for (i in 0 until count) {
                val b = g.pt(g.bridge(i), g.courseAt(i))
                drawRect(Color(0xFF2A1A0E), b - Offset(if (g.horizontalStrings) 4f else g.spacing * 0.3f, if (g.horizontalStrings) g.spacing * 0.3f else 4f),
                    if (g.horizontalStrings) Size(8f, g.spacing * 0.6f) else Size(g.spacing * 0.6f, 8f))
            }
        }
        // strings: courses, with the root courses coloured like real markings
        for (i in 0 until count) {
            val (a0, a1) = g.extent(i)
            val c = g.courseAt(i)
            val h = fx.hits.lastOrNull { it.key == 200 + i }
            val amp = if (h != null) (1f - fx.age(h)).pow(1.5f) * g.spacing * 0.18f * h.strength else 0f
            val n = notes[i]
            val col = when {
                style == BoardStyle.HARP && Math.floorMod(n, 12) == 0 -> Color(0xFFC0392B)
                style == BoardStyle.HARP && Math.floorMod(n, 12) == 5 -> Color(0xFF2A3A8A)
                Math.floorMod(n - pc.root, 12) == 0 -> Color(0xFFE8C068)
                else -> Mat.steelString
            }
            val strands = if (style == BoardStyle.QANUN) listOf(-1f, 0f, 1f) else if (style == BoardStyle.SANTUR) listOf(-1f, 1f) else listOf(0f)
            strands.forEach { k ->
                val cc = c + k * g.spacing * 0.12f
                string(g.pt(a0, cc), g.pt(a1, cc), if (style == BoardStyle.HARP) 2.6f else 1.6f, col, false, amp, fx.now / 8f + i)
            }
            val cents = pc.tuning()[Math.floorMod(n, 12)]
            val tag = if (studio.nigun.model.QuarterTones.isQuarter(cents)) studio.nigun.model.QuarterTones.noteLabel(n, cents, pc.vm.ui.value.hebrew)
                else if (cents != 0f) pc.tunedName(n) else if (Math.floorMod(n - pc.root, 12) == 0) pc.tunedName(n) else ""
            if (tag.isNotEmpty()) {
                val p = g.pt(a1 + 26f, c)
                label(tag, p.x, p.y, 10.sp.toPx(), if (cents != 0f) C.copper else C.text2, bold = cents != 0f, maxWidth = 56f)
            }
        }
        if (style == BoardStyle.QANUN || style == BoardStyle.SANTUR) {
            // the bridge
            val b0 = g.pt(g.extent(0).second, c0 + 6f); val b1 = g.pt(g.extent(count - 1).second, c1 - 6f)
            drawLine(Color(0xFF3A2414), b0, b1, 8f)
        }
        if (style == BoardStyle.SANTUR) mallets.forEachIndexed { k, p ->
            // mezrab: light walnut hammers
            val tail = p + Offset(if (k == 0) 64f else -64f, 72f)
            drawLine(Color(0xFF8A5A2A), p, tail, 5f, StrokeCap.Round)
            drawCircle(Color(0xFFE9DCC0), 7f, p)
        }
    }
}

@Suppress("unused") private fun s(x: Float) = sin(x)
