package studio.nigun.ui.perform

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.abs
import kotlin.math.floor
import studio.nigun.R
import studio.nigun.StudioViewModel
import studio.nigun.model.Project
import studio.nigun.model.QuarterTones
import studio.nigun.model.baseTuning
import studio.nigun.model.maqam
import studio.nigun.model.quarterStepName
import studio.nigun.model.quarterToneStates
import studio.nigun.model.scaleKeys
import studio.nigun.ui.instruments.LiveSink
import studio.nigun.ui.instruments.Player
import studio.nigun.ui.instruments.Tp
import studio.nigun.ui.instruments.label
import studio.nigun.ui.instruments.multiTouch
import studio.nigun.ui.instruments.strikeVelocity
import studio.nigun.ui.theme.C

// =============================================================================================
// The quarter-tone buttons (QuarterToneRow in PlayParts.kt)
// =============================================================================================

/**
 * Twelve quarter-tone buttons laid out like a small keyboard (naturals below, sharps/flats above between
 * them), as on oriental arranger keyboards: a tap cycles its pitch class natural -> half-flat -> half-sharp
 * while playing. The maqam's own quarter tones show lit (choosing a maqam sets the buttons), a button you
 * changed from the scale's own has a brass ring; the last button goes back to the scale's own tuning.
 */
@Composable
internal fun QuarterToneButtons(vm: StudioViewModel, modifier: Modifier) {
    val project by vm.project.collectAsState()
    val ui by vm.ui.collectAsState()
    val p = project ?: return
    val hebrew = ui.hebrew
    val states = p.quarterToneStates()
    val base = p.baseTuning()
    val stateNames = mapOf(QuarterTones.HALF_FLAT to stringResource(R.string.qt_half_flat), QuarterTones.NATURAL to stringResource(R.string.qt_natural),
        QuarterTones.HALF_SHARP to stringResource(R.string.qt_half_sharp))
    val btnDesc = stringResource(R.string.qt_button)
    val resetDesc = stringResource(R.string.qt_reset)
    val rowDesc = stringResource(R.string.qt_row)
    val tuning = p.tuning()
    val changed = (0 until 12).any { states[it] != QuarterTones.stateOf(base[it]) || abs(tuning[it] - base[it]) > 0.5f }
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        BoxWithConstraints(modifier.fillMaxWidth().heightIn(min = 48.dp).height(52.dp).testTag("qt.row")
            .semantics { contentDescription = rowDesc }) {
            val resetW = 44.dp
            val whiteW = (maxWidth - resetW - 4.dp) / 7
            val naturals = intArrayOf(0, 2, 4, 5, 7, 9, 11)
            naturals.forEachIndexed { i, k ->
                QtKey(k, states[k], states[k] != QuarterTones.stateOf(base[k]), hebrew, black = false,
                    Modifier.offset(x = whiteW * i).width(whiteW - 2.dp).fillMaxHeight(),
                    String.format(btnDesc, QuarterTones.NAMES_EN[k].let { if (hebrew) QuarterTones.NAMES_HE[k] else it }, stateNames[states[k]] ?: "")) { vm.perform.cycleQuarterTone(k) }
            }
            // the accidentals sit over the boundary between their naturals, on the upper part
            val sharps = listOf(1 to 1, 3 to 2, 6 to 4, 8 to 5, 10 to 6)
            for ((k, boundary) in sharps) {
                val w = whiteW * 0.64f
                QtKey(k, states[k], states[k] != QuarterTones.stateOf(base[k]), hebrew, black = true,
                    Modifier.offset(x = whiteW * boundary - w / 2 - 1.dp).width(w).fillMaxHeight(0.54f),
                    String.format(btnDesc, if (hebrew) QuarterTones.NAMES_HE[k] else QuarterTones.NAMES_EN[k], stateNames[states[k]] ?: "")) { vm.perform.cycleQuarterTone(k) }
            }
            Box(Modifier.align(Alignment.CenterEnd).width(resetW).fillMaxHeight().clip(studio.nigun.ui.theme.Shapes.small)
                .background(if (changed) C.brass else C.surface2)
                .clickable(role = Role.Button) { vm.perform.resetQuarterTones() }
                .semantics { contentDescription = resetDesc }.testTag("qt.reset"), contentAlignment = Alignment.Center) {
                Text("↺", color = if (changed) C.onBrass else C.text2, fontSize = 20.sp, fontWeight = FontWeight.Bold)
            }
        }
    }
}

@Composable
private fun QtKey(k: Int, state: Int, changed: Boolean, hebrew: Boolean, black: Boolean, modifier: Modifier, desc: String, onTap: () -> Unit) {
    val lit = state != QuarterTones.NATURAL
    val bg = when {
        state == QuarterTones.HALF_FLAT -> Color(0xFFB4501E)
        state == QuarterTones.HALF_SHARP -> Color(0xFF3E7A5A)
        black -> Color(0xFF2B2724)
        else -> Color(0xFFEDE6D6)
    }
    val fg = if (lit || black) Color.White else Color(0xFF2A241D)
    Box(modifier.clip(RoundedCornerShape(if (black) 6.dp else 8.dp)).background(bg)
        .then(if (changed) Modifier.border(2.5.dp, C.brass, RoundedCornerShape(if (black) 6.dp else 8.dp)) else Modifier)
        .clickable(role = Role.Button) { onTap() }
        .semantics { contentDescription = desc; stateDescription = QuarterTones.mark(state).ifEmpty { "♮" } }
        .testTag("qt.$k"),
        contentAlignment = if (black) Alignment.Center else Alignment.BottomCenter) {
        val name = if (hebrew) QuarterTones.NAMES_HE[k] else QuarterTones.NAMES_EN[k]
        Text(name + QuarterTones.mark(state), color = fg, fontSize = if (black) 10.sp else 13.sp, fontWeight = if (lit) FontWeight.Bold else FontWeight.Medium,
            maxLines = 1, softWrap = false, textAlign = TextAlign.Center, modifier = Modifier.padding(bottom = if (black) 0.dp else 3.dp))
    }
}

// =============================================================================================
// The maqam keyboard and the 24-tone keyboard (MaqamKeyboard in PlayParts.kt)
// =============================================================================================

/** Melody keyboards without a chord zone: every key is the melody instrument, whatever the split. */
class MelodySink(vm: StudioViewModel, private val inner: LiveSink) : LiveSink(vm) {
    override fun noteOn(note: Int, velocity: Float) = vm.perform.melodyKeyDown(note, velocity)
    override fun noteOff(note: Int) = vm.perform.melodyKeyUp(note)
    override fun bend(semis: Float) = inner.bend(semis)
    override fun vibrato(depth: Float) = inner.vibrato(depth)
    override fun sustain(on: Boolean) = inner.sustain(on)
    override fun trill(semis: Float) = inner.trill(semis)
    override fun slide(seconds: Float) = inner.slide(seconds)
    override fun expression(v: Float) = inner.expression(v)
    override fun mod(v: Float) = inner.mod(v)
    override fun allOff() = inner.allOff()
}

/** One key of the maqam / 24-tone keyboards: [id] = MIDI note (maqam) or quarter-tone step (24-tone). */
class LayoutKey(
    val id: Int, val rect: Rect, val name: String, val role: Int, val dark: Boolean,
    /** the pitch is one of the scale's (24-tone: a dot) */
    val inScale: Boolean,
    /** cents of the key's pitch class (maqam keyboard), for the quarter-tone mark */
    val cents: Float = 0f,
) {
    companion object { const val PLAIN = 0; const val TONIC = 1; const val GHAMMAZ = 2; const val DESCENT = 3 }
}

/** Where the keys of the maqam and 24-tone keyboards are (pure geometry: the tests press them by it). */
object LayoutKeys {
    /** About this wide a key (dp) on the maqam keyboard; the 24-tone keyboard's semitone columns. */
    const val MAQAM_KEY_DP = 66f
    const val Q24_KEY_DP = 56f
    /** tiers of keys stacked (the higher notes above) when the keyboard is at least this tall (dp) */
    const val TWO_TIERS_DP = 230f

    fun tiers(heightDp: Float) = if (heightDp >= TWO_TIERS_DP) 2 else 1

    /** The maqam keyboard: the scale's notes from [start] up, [perRow] to a tier, the lowest tier at the bottom. */
    fun maqam(p: Project, start: Int, size: Size, density: Float, hebrew: Boolean): List<LayoutKey> {
        val tiers = tiers(size.height / density)
        val perRow = (size.width / (MAQAM_KEY_DP * density)).toInt().coerceIn(4, 24)
        val keys = p.scaleKeys(start, 127).take(perRow * tiers)
        val kw = size.width / perRow
        val gap = 3f * density
        val rowH = (size.height - gap * (tiers - 1)) / tiers
        val t = p.tuning()
        return keys.mapIndexed { i, k ->
            val row = i / perRow; val col = i % perRow
            val top = size.height - (row + 1) * rowH - row * gap
            val c = t[Math.floorMod(k.note, 12)]
            LayoutKey(k.note, Rect(col * kw + gap / 2, top, (col + 1) * kw - gap / 2, top + rowH),
                QuarterTones.noteLabel(k.note, c, hebrew),
                when { k.tonic -> LayoutKey.TONIC; k.ghammaz -> LayoutKey.GHAMMAZ; k.descentOnly -> LayoutKey.DESCENT; else -> LayoutKey.PLAIN },
                dark = false, inScale = true, cents = c)
        }
    }

    /**
     * The 24-tone keyboard: per tier, the semitones along the lower half and the quarter tones between them
     * on the upper half (each as wide as a semitone, offset by half), like the two rows of a button accordion.
     */
    fun q24(p: Project, start: Int, size: Size, density: Float, hebrew: Boolean): List<LayoutKey> {
        val tiers = tiers(size.height / density)
        val perRow = (size.width / (Q24_KEY_DP * density)).toInt().coerceIn(5, 30)
        val kw = size.width / perRow
        val gap = 3f * density
        val rowH = (size.height - gap * (tiers - 1)) / tiers
        val t = p.tuning()
        // pitches the scale plays now, in cents from C-1: a 24-tone step near one of them is "in the scale"
        val scalePitches = (0 until 12).filter { p.scale.contains(p.keyRoot, it, p.descent) }.map { it * 100f + t[it] }
        fun inScale(qStep: Int): Boolean {
            val c = Math.floorMod(qStep, 24) * 50f
            return scalePitches.any { s -> val d = ((s - c) % 1200f + 1200f) % 1200f; minOf(d, 1200f - d) <= QuarterTones.NEAR }
        }
        val out = ArrayList<LayoutKey>()
        for (row in 0 until tiers) {
            val top = size.height - (row + 1) * rowH - row * gap
            val mid = top + rowH * 0.5f
            for (col in 0 until perRow) {
                val n = start + row * perRow + col
                if (n > 127) break
                val dark = !QuarterTones.isNatural(n)
                out += LayoutKey(2 * n, Rect(col * kw + gap / 2, mid + gap / 2, (col + 1) * kw - gap / 2, top + rowH), semitoneName(n, hebrew),
                    if (Math.floorMod(n - p.keyRoot, 12) == 0) LayoutKey.TONIC else LayoutKey.PLAIN, dark, inScale(2 * n))
                // at the left edge, the quarter tone below the first semitone (half of it shows)
                if (col == 0 && n > 0) out += LayoutKey(2 * n - 1, Rect(0f, top, kw / 2 - gap / 2, mid - gap / 2), quarterStepName(2 * n - 1, hebrew),
                    LayoutKey.PLAIN, false, inScale(2 * n - 1))
                // the quarter tone above it: centred on the boundary to the next semitone
                val q = 2 * n + 1
                val x0 = col * kw + kw / 2
                val right = minOf(x0 + kw, size.width)
                if (right - x0 > kw * 0.4f) out += LayoutKey(q, Rect(x0 + gap / 2, top, right - gap / 2, mid - gap / 2), quarterStepName(q, hebrew),
                    LayoutKey.PLAIN, false, inScale(q))
            }
        }
        return out
    }

    private fun semitoneName(n: Int, hebrew: Boolean) = QuarterTones.noteLabel(n, 0f, hebrew)

    fun keyAt(keys: List<LayoutKey>, p: Offset): LayoutKey? = keys.firstOrNull { it.rect.contains(p) }
        ?: keys.minByOrNull { k -> val dx = maxOf(k.rect.left - p.x, 0f, p.x - k.rect.right); val dy = maxOf(k.rect.top - p.y, 0f, p.y - k.rect.bottom); dx * dx + dy * dy }
            ?.takeIf { k -> abs(k.rect.center.x - p.x) < k.rect.width && abs(k.rect.center.y - p.y) < k.rect.height }
}

/** Touch on the maqam / 24-tone keyboards: velocity from where the key is struck, slides glide when Slide is on, a wobble adds vibrato. */
private class LayoutTouch(val vm: StudioViewModel, val pc: Player, val q24: Boolean) {
    var keys: List<LayoutKey> = emptyList()
    val pressed = mutableStateMapOf<Int, Int>()                 // key id -> touches
    private val held = HashMap<Long, Pair<Int, Int>>()          // pointer -> (key id, MIDI note)
    private val startY = HashMap<Long, Float>()
    private val lastStep = HashMap<Long, Long>()
    private fun noteFor(k: LayoutKey): Int = if (q24) vm.perform.quarterStepNote(k.id) else k.id
    private fun vel(k: LayoutKey, t: Tp) = strikeVelocity(0.32f + 0.68f * ((t.y - k.rect.top) / k.rect.height).coerceIn(0f, 1f), t)
    private fun press(k: LayoutKey) { pressed[k.id] = (pressed[k.id] ?: 0) + 1 }
    private fun release(id: Int) { val c = (pressed[id] ?: 0) - 1; if (c <= 0) pressed.remove(id) else pressed[id] = c }
    fun down(t: Tp) {
        val k = LayoutKeys.keyAt(keys, t.pos) ?: return
        val n = noteFor(k)
        pc.on(n, vel(k, t)); studio.nigun.audio.TouchLatency.noteSent(t.time)
        held[t.id] = k.id to n; startY[t.id] = t.y; lastStep[t.id] = t.time; press(k)
    }
    fun move(t: Tp) {
        val (oldId, oldNote) = held[t.id] ?: return
        val k = LayoutKeys.keyAt(keys, t.pos) ?: return
        if (k.id == oldId) {
            val h = k.rect.height
            if (h > 0f) pc.sink.vibrato(((abs(t.y - (startY[t.id] ?: t.y)) / h) - 0.12f).coerceIn(0f, 0.5f))
            return
        }
        val n = noteFor(k)
        val v = vel(k, t)
        if (pc.slideOn) {
            // legato glide, as long as the finger took to get here (the maqam's own steps, quarter tones included)
            pc.sink.slide(ScrollKeyTouch.glideSeconds(t.time - (lastStep[t.id] ?: t.time)))
            pc.on(n, v, tap = false); pc.off(oldNote)
        } else { pc.off(oldNote); pc.on(n, v) }
        lastStep[t.id] = t.time
        release(oldId); press(k)
        held[t.id] = k.id to n; startY[t.id] = t.y
    }
    fun up(t: Tp) {
        held.remove(t.id)?.let { (id, n) -> pc.off(n); release(id) }
        startY.remove(t.id); lastStep.remove(t.id)
        if (held.isEmpty()) pc.sink.vibrato(0f)
    }
}

@Composable
internal fun LayoutKeyboard(vm: StudioViewModel, pc: Player, layout: KeyboardLayout, modifier: Modifier) {
    val ui by vm.ui.collectAsState()
    val hebrew = ui.hebrew
    val mp = remember(pc) { Player(vm, MelodySink(vm, pc.sink), pc.haptics) }
    mp.project = pc.project
    mp.slideOn = pc.slideOn
    mp.sustainOn = pc.sustainOn
    val q24 = layout == KeyboardLayout.QUARTER24
    val kt = remember(mp, q24) { LayoutTouch(vm, mp, q24) }
    var size by remember { mutableStateOf(Size(1f, 1f)) }
    val density = LocalDensity.current.density
    val window = vm.perform.window
    val p = pc.project
    val start = window.lowNote
    val keys = remember(p, start, size, hebrew, q24) {
        if (q24) LayoutKeys.q24(p, start, size, density, hebrew) else LayoutKeys.maqam(p, start, size, density, hebrew)
    }
    kt.keys = keys
    val ctx = androidx.compose.ui.platform.LocalContext.current
    val desc = if (q24) stringResource(R.string.kb_q24_desc)
        else stringResource(R.string.kb_maqam_desc, p.maqam?.let { studio.nigun.ui.theme.Names.maqam(it, hebrew) } ?: studio.nigun.ui.screens.scaleLabel(ctx, p))
    val tonicWord = stringResource(R.string.kb_tonic)
    val ghammazWord = stringResource(R.string.kb_ghammaz)
    DisposableEffect(mp) { onDispose { mp.releaseAll() } }
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        Canvas(modifier.fillMaxSize().clip(studio.nigun.ui.theme.Shapes.medium).testTag(if (q24) "perform.q24" else "perform.maqamKeys")
            .semantics { contentDescription = desc; stateDescription = keys.filter { it.inScale }.joinToString(" ") { it.name } }
            .onSizeChanged { size = Size(it.width.toFloat(), it.height.toFloat()) }
            .multiTouch(kt, onDown = kt::down, onMove = { t, _ -> kt.move(t) }, onUp = kt::up)) {
            kt.pressed.size
            drawRect(Color(0xFF0B0907))
            if (q24) keys.forEach { drawQ24Key(it, kt.pressed.containsKey(it.id)) }
            else keys.forEach { drawMaqamKey(it, kt.pressed.containsKey(it.id), tonicWord, ghammazWord) }
        }
    }
}

private fun DrawScope.drawMaqamKey(k: LayoutKey, down: Boolean, tonicWord: String, ghammazWord: String) {
    val r = k.rect
    val face = when (k.role) {
        LayoutKey.TONIC -> listOf(Color(0xFFF2D28A), Color(0xFFC9A24E))
        LayoutKey.GHAMMAZ -> listOf(Color(0xFFDCE9D8), Color(0xFFA9C4A2))
        LayoutKey.DESCENT -> listOf(Color(0xFFD9D3C6), Color(0xFFB8B0A0))
        else -> listOf(Color(0xFFFBF6EA), Color(0xFFE3DACA))
    }.map { if (down) studio.nigun.ui.instruments.shade(it, -0.12f) else it }
    drawRoundRect(Color.Black.copy(alpha = 0.4f), r.topLeft + Offset(2f, 3f), r.size, CornerRadius(12f))
    drawRoundRect(Brush.verticalGradient(face, r.top, r.bottom), r.topLeft, r.size, CornerRadius(12f))
    if (down) drawRoundRect(Color(0xFFFFC46B).copy(alpha = 0.55f), Offset(r.left + 6f, r.bottom - 10f), Size(r.width - 12f, 6f), CornerRadius(3f))
    val w = r.width
    val big = minOf(22.sp.toPx(), w * 0.34f, r.height * 0.22f)
    val quarter = QuarterTones.isQuarter(k.cents)
    val st = QuarterTones.stateOf(k.cents)
    val mark = if (quarter) QuarterTones.mark(st) else ""
    val base = if (quarter) k.name.removeSuffix(mark) else k.name
    // the name low on the key (where the thumb does not cover it), the quarter-tone sign in a copper badge above
    label(base, r.center.x, r.bottom - big * 1.0f, big, Color(0xFF2A241D), bold = true, maxWidth = w - 8f)
    if (quarter) {
        val bw = minOf(w - 12f, big * 2.6f); val bh = big * 1.35f
        val top = r.bottom - big * 1.9f - bh
        drawRoundRect(Color(0xFFB4501E), Offset(r.center.x - bw / 2, top), Size(bw, bh), CornerRadius(8f))
        label(mark, r.center.x, top + bh / 2, big * 1.05f, Color.White, bold = true, maxWidth = bw - 4f)
    }
    val small = minOf(12.sp.toPx(), w * 0.2f)
    when (k.role) {
        LayoutKey.TONIC -> label(tonicWord, r.center.x, r.top + small * 1.2f, small, Color(0xFF5A3A0A), bold = true, maxWidth = w - 6f)
        LayoutKey.GHAMMAZ -> label(ghammazWord, r.center.x, r.top + small * 1.2f, small, Color(0xFF24502E), bold = true, maxWidth = w - 6f)
        LayoutKey.DESCENT -> label("↓", r.center.x, r.top + small * 1.2f, small, Color(0xFF5A5148), bold = true)
    }
}

private fun DrawScope.drawQ24Key(k: LayoutKey, down: Boolean) {
    val r = k.rect
    val quarterStep = k.id % 2 == 1
    val col = when {
        quarterStep -> listOf(Color(0xFFF3DCC6), Color(0xFFDDB896))
        k.dark -> listOf(Color(0xFF3A3A3F), Color(0xFF151517))
        k.role == LayoutKey.TONIC -> listOf(Color(0xFFF2D28A), Color(0xFFC9A24E))
        else -> listOf(Color(0xFFFBF6EA), Color(0xFFE3DACA))
    }.map { if (down) studio.nigun.ui.instruments.shade(it, -0.14f) else it }
    drawRoundRect(Brush.verticalGradient(col, r.top, r.bottom), r.topLeft, r.size, CornerRadius(9f))
    if (down) drawRoundRect(Color(0xFFFFC46B), r.topLeft, r.size, CornerRadius(9f), style = Stroke(4f))
    val ink = when { quarterStep -> Color(0xFF7A2E0A); k.dark -> Color.White; else -> Color(0xFF2A241D) }
    val size = minOf(15.sp.toPx(), r.width * 0.3f, r.height * 0.3f)
    label(k.name, r.center.x, r.center.y + (if (k.inScale) -size * 0.35f else 0f), size, ink, bold = quarterStep || k.inScale, maxWidth = r.width - 6f)
    // the scale's pitches (the maqam's quarter tones included): a dot under the name
    if (k.inScale) drawCircle(if (k.dark) Color(0xFF9FD6B0) else C.sage, minOf(5f * density, r.width * 0.08f), Offset(r.center.x, r.center.y + size * 0.95f))
}

// =============================================================================================
// The layout switch and the bend range (placed by the Play screen's layout)
// =============================================================================================

@Composable
internal fun LayoutSwitch(vm: StudioViewModel, modifier: Modifier) {
    val cur = vm.perform.keyboardLayout
    val opts = listOf(KeyboardLayout.PIANO to stringResource(R.string.kb_piano), KeyboardLayout.MAQAM to stringResource(R.string.kb_maqam),
        KeyboardLayout.QUARTER24 to stringResource(R.string.kb_q24))
    val title = stringResource(R.string.kb_layout)
    SmallSegments(opts, cur, title, "kb", modifier) { vm.perform.keyboardLayout = it }
}

@Composable
internal fun BendRange(vm: StudioViewModel, modifier: Modifier) {
    val cur = vm.perform.bendRange
    val opts = listOf(0.5f to stringResource(R.string.bend_quarter), 1f to stringResource(R.string.bend_half), 2f to stringResource(R.string.bend_whole),
        12f to stringResource(R.string.bend_octave))
    val title = stringResource(R.string.bend_range)
    Column(modifier) {
        Text(title, color = C.text2, style = MaterialTheme.typography.labelMedium, modifier = Modifier.padding(start = 4.dp, bottom = 3.dp))
        SmallSegments(opts, opts.minByOrNull { abs(it.first - cur) }?.first ?: 2f, title, "bend", Modifier.fillMaxWidth()) { vm.perform.bendRange = it }
    }
}

@Composable
private fun <T> SmallSegments(options: List<Pair<T, String>>, selected: T, title: String, tag: String, modifier: Modifier, onSelect: (T) -> Unit) {
    Row(modifier.height(40.dp).clip(studio.nigun.ui.theme.Shapes.medium).background(C.wellColor).padding(3.dp)
        .semantics { contentDescription = title }, horizontalArrangement = Arrangement.spacedBy(3.dp)) {
        options.forEach { (v, label) ->
            val on = v == selected
            Box(Modifier.weight(1f).fillMaxHeight().clip(studio.nigun.ui.theme.Shapes.small).background(if (on) C.brass else Color.Transparent)
                .clickable(role = Role.RadioButton) { onSelect(v) }
                .semantics { stateDescription = if (on) "selected" else "" }
                .testTag("$tag.$v"), contentAlignment = Alignment.Center) {
                studio.nigun.ui.components.FitText(label, color = if (on) C.onBrass else C.text, style = MaterialTheme.typography.labelMedium, minScale = 0.6f)
            }
        }
    }
}
