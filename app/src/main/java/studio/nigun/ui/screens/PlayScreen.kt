package studio.nigun.ui.screens

import android.view.MotionEvent
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.pointerInteropFilter
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlinx.coroutines.launch
import androidx.compose.foundation.verticalScroll
import studio.nigun.R
import studio.nigun.Screen
import studio.nigun.StudioViewModel
import studio.nigun.audio.TrackParam
import studio.nigun.instruments.DrumKits
import studio.nigun.instruments.Kind
import studio.nigun.instruments.Presets
import studio.nigun.model.*
import studio.nigun.ui.components.*
import studio.nigun.ui.theme.C

private enum class Inst { KEYS, PADS, GUITAR, CHORDS, THEREMIN, SAMPLER }

@Composable
fun PlayScreen(vm: StudioViewModel) {
    val project by vm.project.collectAsState()
    val ui by vm.ui.collectAsState()
    val p = project ?: return
    val track = p.track(ui.selectedTrackId)?.takeIf { it.type != TrackType.AUDIO } ?: p.tracks.firstOrNull { it.type != TrackType.AUDIO }
    LaunchedEffect(track?.id) { if (track != null && track.id != ui.selectedTrackId) vm.selectTrack(track.id) }
    var inst by remember { mutableStateOf(if (track?.type == TrackType.DRUMS) Inst.PADS else Inst.KEYS) }
    var octave by remember { mutableIntStateOf(4) }
    var sustain by remember { mutableStateOf(false) }
    val haptics = rememberHaptics()
    val info by vm.audio.info.collectAsState()

    Column(Modifier.fillMaxSize()) {
        // track chooser
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            p.tracks.filter { it.type != TrackType.AUDIO }.forEach { t ->
                Row(
                    Modifier.heightIn(min = 48.dp).clip(RoundedCornerShape(10.dp)).background(if (t.id == track?.id) C.surface3 else C.surface)
                        .clickable { vm.selectTrack(t.id) }.padding(horizontal = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(Modifier.size(10.dp).clip(RoundedCornerShape(50)).background(C.trackColor(t.color)))
                    Text("  " + t.name, color = if (t.id == track?.id) C.text else C.text2, style = MaterialTheme.typography.labelLarge, maxLines = 1)
                }
            }
        }
        if (track == null) { Text(stringResource(R.string.pick_track_to_play), Modifier.padding(16.dp), color = C.text2); return }
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
            listOf(Inst.KEYS to R.string.keys, Inst.PADS to R.string.pads, Inst.GUITAR to R.string.guitar, Inst.CHORDS to R.string.chords,
                Inst.THEREMIN to R.string.theremin, Inst.SAMPLER to R.string.sampler).forEach { (i, l) ->
                StudioButton(label = stringResource(l), active = inst == i) { vm.audio.allNotesOff(); inst = i }
            }
            StudioButton(glyph = Glyph.CAMERA, label = stringResource(R.string.air)) { vm.navigate(Screen.AIR) }
            StudioButton(glyph = Glyph.KNOB, label = stringResource(R.string.sound)) { vm.navigate(Screen.SOUND) }
        }
        Row(Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.playing_on, Presets.byId(track.presetId)?.name(ui.hebrew) ?: track.name), Modifier.weight(1f), color = C.brass,
                style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (inst == Inst.KEYS || inst == Inst.GUITAR || inst == Inst.CHORDS) {
                StudioButton(label = "−", description = stringResource(R.string.octave)) { octave = (octave - 1).coerceAtLeast(1) }
                Text("C$octave", color = C.text, style = MaterialTheme.typography.labelLarge)
                StudioButton(label = "+", description = stringResource(R.string.octave)) { octave = (octave + 1).coerceAtMost(7) }
                StudioButton(label = stringResource(R.string.sustain), active = sustain) { sustain = !sustain; vm.liveSustain(sustain) }
            }
        }
        if (vm.audio.isBluetoothOutput()) Text(stringResource(R.string.bt_latency_warning, maxOf(120, info.latencyMs.toInt())), Modifier.padding(horizontal = 10.dp), color = C.warn, style = MaterialTheme.typography.bodySmall)
        Box(Modifier.weight(1f).fillMaxWidth().padding(6.dp)) {
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                when (inst) {
                    Inst.KEYS -> Keyboard(vm, p, octave, haptics)
                    Inst.PADS -> Pads(vm, p, track, haptics)
                    Inst.GUITAR -> GuitarNeck(vm, p, octave, haptics)
                    Inst.CHORDS -> ChordStrip(vm, p, octave, haptics)
                    Inst.THEREMIN -> Theremin(vm, p)
                    Inst.SAMPLER -> SamplerPanel(vm, p, track)
                }
            }
        }
    }
    DisposableEffect(Unit) { onDispose { vm.audio.allNotesOff(); vm.liveBend(0f); vm.liveExpression(1f); vm.liveMod(0f) } }
}

/**
 * Multi-touch keyboard. Velocity comes from where the key is struck (towards the player = louder,
 * like a real key's leverage) combined with contact size; sliding plays glissando.
 */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
private fun Keyboard(vm: StudioViewModel, p: Project, octave: Int, haptics: Haptics) {
    var size by remember { mutableStateOf(androidx.compose.ui.unit.IntSize(1, 1)) }
    val held = remember { mutableStateMapOf<Int, Int>() }          // pointerId -> note
    val landscape = size.width > size.height * 1.6f
    val whiteCount = if (landscape) 22 else 15
    val start = 12 * (octave + 1)
    val whites = remember(start, whiteCount) {
        val out = ArrayList<Int>(); var n = start
        while (out.size < whiteCount) { if (Math.floorMod(n, 12) !in intArrayOf(1, 3, 6, 8, 10)) out += n; n++ }
        out
    }
    fun keyAt(x: Float, y: Float): Pair<Int, Float>? {
        val ww = size.width.toFloat() / whites.size
        val h = size.height.toFloat()
        val wi = (x / ww).toInt().coerceIn(0, whites.size - 1)
        if (y < h * 0.6f) {
            // black keys sit between whites
            val left = whites[wi] + 1; val right = whites[wi] - 1
            val frac = x / ww - wi
            if (frac > 0.65f && Math.floorMod(left, 12) in intArrayOf(1, 3, 6, 8, 10)) return left to (y / (h * 0.6f))
            if (frac < 0.35f && wi > 0 && Math.floorMod(right, 12) in intArrayOf(1, 3, 6, 8, 10)) return right to (y / (h * 0.6f))
        }
        return whites[wi] to (y / h)
    }
    Canvas(
        Modifier.fillMaxSize().onSizeChanged { size = it }.pointerInteropFilter { ev ->
            fun press(id: Int, x: Float, y: Float, major: Float) {
                val (note, depth) = keyAt(x, y) ?: return
                val contact = (major / (size.width / whites.size.toFloat())).coerceIn(0f, 1f)
                val vel = (0.3f + 0.55f * depth.coerceIn(0f, 1f) + 0.15f * contact).coerceIn(0.1f, 1f)
                held[id] = note
                vm.noteOn(note, vel)
                haptics.tap(vel)
            }
            when (ev.actionMasked) {
                MotionEvent.ACTION_DOWN, MotionEvent.ACTION_POINTER_DOWN -> { val i = ev.actionIndex; press(ev.getPointerId(i), ev.getX(i), ev.getY(i), ev.getTouchMajor(i)) }
                MotionEvent.ACTION_MOVE -> for (i in 0 until ev.pointerCount) {
                    val id = ev.getPointerId(i)
                    val note = keyAt(ev.getX(i), ev.getY(i))?.first ?: continue
                    val old = held[id]
                    if (old != null && old != note) { vm.noteOff(old); press(id, ev.getX(i), ev.getY(i), ev.getTouchMajor(i)) }
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_POINTER_UP -> { val id = ev.getPointerId(ev.actionIndex); held.remove(id)?.let { vm.noteOff(it) } }
                MotionEvent.ACTION_CANCEL -> { held.values.forEach { vm.noteOff(it) }; held.clear() }
            }
            true
        }
    ) {
        val ww = this.size.width / whites.size
        val h = this.size.height
        val down = held.values.toSet()
        val paint = android.graphics.Paint().apply { textSize = 11.sp.toPx(); isAntiAlias = true; color = android.graphics.Color.rgb(90, 85, 78) }
        whites.forEachIndexed { i, n ->
            val inScale = p.scale.contains(p.keyRoot, n)
            drawRoundRect(if (n in down) C.brass else Color(0xFFEDE8E0), Offset(i * ww + 1.5f, 0f), Size(ww - 3f, h), CornerRadius(8f))
            if (inScale && p.scale != ScaleType.CHROMATIC) drawRect(C.sage, Offset(i * ww + ww * 0.3f, h - 10f), Size(ww * 0.4f, 4f))
            if (Math.floorMod(n, 12) == 0) drawContext.canvas.nativeCanvas.drawText(noteName(n), i * ww + 6f, h - 18f, paint)
        }
        whites.forEachIndexed { i, n ->
            val b = n + 1
            if (Math.floorMod(b, 12) in intArrayOf(1, 3, 6, 8, 10) && i < whites.size - 1) {
                val x = (i + 1) * ww - ww * 0.32f
                drawRoundRect(if (b in down) C.copper else Color(0xFF15171A), Offset(x, 0f), Size(ww * 0.64f, h * 0.6f), CornerRadius(6f))
                if (p.scale.contains(p.keyRoot, b) && p.scale != ScaleType.CHROMATIC) drawRect(C.sage, Offset(x + ww * 0.2f, h * 0.6f - 10f), Size(ww * 0.24f, 4f))
            }
        }
    }
}

/** 4x4 pads; velocity from strike position (top = soft, bottom = hard). */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
private fun Pads(vm: StudioViewModel, p: Project, track: Track, haptics: Haptics) {
    val ui by vm.ui.collectAsState()
    val kind = track.param(TrackParam.KIND).toInt()
    val pads: List<Pair<Int, String>> = when {
        kind == Kind.DRUMS -> DrumKits.rowsForKit(track.param(TrackParam.K1)).take(16).map { it.note to (if (ui.hebrew) it.he else it.en) }
        kind == Kind.SAMPLER && track.param(TrackParam.K5) > 0.5f -> (0 until 16).map { (36 + it) to "${it + 1}" }
        else -> (0 until 16).map { k -> p.scale.degreeToPitch(p.keyRoot, k, 48).let { it to noteName(it) } }
    }
    var size by remember { mutableStateOf(androidx.compose.ui.unit.IntSize(1, 1)) }
    val held = remember { mutableStateMapOf<Int, Int>() }
    Canvas(
        Modifier.fillMaxSize().onSizeChanged { size = it }.pointerInteropFilter { ev ->
            val cw = size.width / 4f; val ch = size.height / 4f
            fun idx(x: Float, y: Float) = (3 - (y / ch).toInt().coerceIn(0, 3)) * 4 + (x / cw).toInt().coerceIn(0, 3)
            when (ev.actionMasked) {
                MotionEvent.ACTION_DOWN, MotionEvent.ACTION_POINTER_DOWN -> {
                    val i = ev.actionIndex
                    val k = idx(ev.getX(i), ev.getY(i))
                    val local = (ev.getY(i) % ch) / ch
                    val vel = (0.35f + 0.65f * local).coerceIn(0.1f, 1f)
                    held[ev.getPointerId(i)] = k
                    vm.noteOn(pads[k].first, vel); haptics.tap(vel)
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_POINTER_UP -> held.remove(ev.getPointerId(ev.actionIndex))?.let { vm.noteOff(pads[it].first) }
                MotionEvent.ACTION_CANCEL -> { held.values.forEach { vm.noteOff(pads[it].first) }; held.clear() }
            }
            true
        }
    ) {
        val cw = this.size.width / 4f; val ch = this.size.height / 4f
        val paint = android.graphics.Paint().apply { textSize = 13.sp.toPx(); isAntiAlias = true; color = android.graphics.Color.rgb(237, 232, 224) }
        val col = C.trackColor(track.color)
        for (k in 0 until 16) {
            val x = (k % 4) * cw; val y = (3 - k / 4) * ch
            val on = k in held.values
            drawRoundRect(if (on) col else C.surface2, Offset(x + 5f, y + 5f), Size(cw - 10f, ch - 10f), CornerRadius(14f))
            drawRoundRect(col.copy(alpha = 0.5f), Offset(x + 5f, y + 5f), Size(cw - 10f, 6f), CornerRadius(3f))
            drawContext.canvas.nativeCanvas.drawText(pads[k].second, x + 16f, y + ch - 20f, paint.apply { color = if (on) android.graphics.Color.rgb(14, 15, 17) else android.graphics.Color.rgb(237, 232, 224) })
        }
    }
}

/**
 * Guitar neck: hold frets with one hand (or pick a chord shape above), strum across the strings
 * in the strum zone; each string sounds as the finger crosses it, velocity from crossing speed.
 */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
private fun GuitarNeck(vm: StudioViewModel, p: Project, octave: Int, haptics: Haptics) {
    val tuning = remember(octave) { listOf(40, 45, 50, 55, 59, 64).map { it + (octave - 4) * 12 } }  // low E at the top row? drawn high-to-low
    val frets = 12
    val fretted = remember { mutableStateMapOf<Int, Int>() }      // string -> fret
    val ringing = remember { mutableStateMapOf<Int, Int>() }      // string -> sounding note
    var size by remember { mutableStateOf(androidx.compose.ui.unit.IntSize(1, 1)) }
    val chords = (0 until 7).map { diatonicChord(p.keyRoot, p.scale, it) }
    var activeChord by remember { mutableIntStateOf(-1) }
    val fingerOwner = remember { HashMap<Int, Int>() }   // pointer -> string held on the neck
    val lastY = remember { HashMap<Int, Float>() }
    val lastT = remember { HashMap<Int, Long>() }

    fun shapeFor(c: Chord): Map<Int, Int> = tuning.mapIndexed { s, open ->
        val f = (0..4).firstOrNull { f -> Math.floorMod(open + f - c.root, 12) in c.quality.intervals.map { it % 12 } } ?: -1
        s to f
    }.filter { it.second >= 0 }.toMap()

    fun pluck(s: Int, vel: Float) {
        val f = fretted[s] ?: 0
        if (f < 0) return
        ringing.remove(s)?.let { vm.noteOff(it) }
        val note = tuning[s] + f
        vm.noteOn(note, vel); ringing[s] = note
        haptics.tap(vel * 0.7f)
    }

    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            chords.forEachIndexed { i, c ->
                StudioButton(label = c.name(), active = activeChord == i) {
                    if (activeChord == i) { activeChord = -1; fretted.clear() }
                    else { activeChord = i; fretted.clear(); fretted.putAll(shapeFor(c)); tuning.indices.filter { it !in fretted }.forEach { fretted[it] = -1 } }
                }
            }
        }
        Spacer(Modifier.height(6.dp))
        Canvas(
            Modifier.fillMaxSize().onSizeChanged { size = it }.pointerInteropFilter { ev ->
                val neckW = size.width * 0.68f
                val sh = size.height / 6f
                fun stringAt(y: Float) = (5 - (y / sh).toInt()).coerceIn(0, 5)    // high E on top
                val i = ev.actionIndex
                when (ev.actionMasked) {
                    MotionEvent.ACTION_DOWN, MotionEvent.ACTION_POINTER_DOWN -> {
                        val x = ev.getX(i); val y = ev.getY(i); val id = ev.getPointerId(i)
                        if (x < neckW) {
                            val s = stringAt(y)
                            val f = 1 + (x / (neckW / frets)).toInt().coerceIn(0, frets - 1)
                            fretted[s] = f; fingerOwner[id] = s
                            // tapping a fret also sounds it (hammer-on)
                            pluck(s, 0.55f)
                        } else {
                            lastY[id] = y; lastT[id] = ev.eventTime
                            pluck(stringAt(y), 0.75f)
                        }
                    }
                    MotionEvent.ACTION_MOVE -> for (k in 0 until ev.pointerCount) {
                        val id = ev.getPointerId(k); val x = ev.getX(k); val y = ev.getY(k)
                        val ly = lastY[id] ?: continue
                        if (x < neckW) continue
                        val s0 = stringAt(ly); val s1 = stringAt(y)
                        if (s0 != s1) {
                            val dt = (ev.eventTime - (lastT[id] ?: ev.eventTime)).coerceAtLeast(1)
                            val speed = abs(y - ly) / dt   // px per ms
                            val vel = (0.3f + speed / 6f).coerceIn(0.2f, 1f)
                            val range = if (s1 > s0) (s0 + 1)..s1 else (s0 - 1) downTo s1
                            for (s in range) pluck(s, vel)
                            lastY[id] = y; lastT[id] = ev.eventTime
                        }
                    }
                    MotionEvent.ACTION_UP, MotionEvent.ACTION_POINTER_UP -> {
                        val id = ev.getPointerId(i)
                        fingerOwner.remove(id)?.let { s -> if (activeChord < 0) { fretted.remove(s); ringing.remove(s)?.let { vm.noteOff(it) } } }
                        lastY.remove(id); lastT.remove(id)
                    }
                    MotionEvent.ACTION_CANCEL -> { ringing.values.forEach { vm.noteOff(it) }; ringing.clear() }
                }
                true
            }
        ) {
            val neckW = this.size.width * 0.68f
            val sh = this.size.height / 6f
            drawRoundRect(Color(0xFF2A1F17), Offset.Zero, Size(neckW, this.size.height), CornerRadius(10f))
            for (f in 0..frets) { val x = f * neckW / frets; drawLine(Color(0xFFB8AFA2), Offset(x, 0f), Offset(x, this.size.height), if (f == 0) 6f else 2f) }
            for (f in listOf(3, 5, 7, 9)) drawCircle(Color(0x55EDE8E0), 7f, Offset((f - 0.5f) * neckW / frets, this.size.height / 2))
            drawCircle(Color(0x55EDE8E0), 7f, Offset(11.5f * neckW / frets, this.size.height / 3)); drawCircle(Color(0x55EDE8E0), 7f, Offset(11.5f * neckW / frets, this.size.height * 2 / 3))
            drawRoundRect(C.surface2, Offset(neckW + 8f, 0f), Size(this.size.width - neckW - 8f, this.size.height), CornerRadius(10f))
            for (s in 0 until 6) {
                val y = (5 - s) * sh + sh / 2
                val ring = s in ringing
                drawLine(if (ring) C.brass else Color(0xFFD8CFC2), Offset(0f, y), Offset(this.size.width, y), 1.5f + s * 0.7f)
                val f = fretted[s]
                if (f != null && f > 0) drawCircle(C.brass, sh * 0.28f, Offset((f - 0.5f) * neckW / frets, y))
                if (f == -1) drawContext.canvas.nativeCanvas.drawText("×", 6f, y + 8f, android.graphics.Paint().apply { textSize = 18.sp.toPx(); color = android.graphics.Color.rgb(255, 95, 82) })
            }
        }
    }
}

/** One button per diatonic chord; hold to sound it, optional strum and seventh/sus/add9 colours. */
@Composable
private fun ChordStrip(vm: StudioViewModel, p: Project, octave: Int, haptics: Haptics) {
    var colour by remember { mutableIntStateOf(0) }  // 0 triad, 1 seventh, 2 sus4, 3 add9
    var strum by remember { mutableStateOf(true) }
    val scope = rememberCoroutineScope()
    val roman = listOf("I", "II", "III", "IV", "V", "VI", "VII")
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Segmented(listOf(0 to stringResource(R.string.snd_triad), 1 to "7", 2 to "sus4", 3 to "add9"), colour, Modifier.width(260.dp)) { colour = it }
            StudioButton(label = stringResource(R.string.snd_strum), active = strum) { strum = !strum }
        }
        Spacer(Modifier.height(8.dp))
        FlowRowCompat(7, minCell = 110.dp) { i ->
            val base = diatonicChord(p.keyRoot, p.scale, i, colour == 1)
            val chord = when (colour) {
                2 -> Chord(base.root, ChordQuality.SUS4)
                3 -> if (base.quality == ChordQuality.MAJOR) Chord(base.root, ChordQuality.ADD9) else base
                else -> base
            }
            val notes = chord.voicing(12 * (octave + 1) + 6)
            val bass = 12 * octave + chord.root
            HoldPad("${roman[i]}\n${chord.name()}", Modifier.fillMaxWidth().height(110.dp).padding(4.dp),
                onDown = {
                    haptics.tap(0.8f)
                    vm.noteOn(bass, 0.7f)
                    if (strum) scope.launch { notes.forEachIndexed { k, n -> kotlinx.coroutines.delay(if (k == 0) 0 else 18); vm.noteOn(n, 0.78f) } }
                    else notes.forEach { vm.noteOn(it, 0.78f) }
                },
                onUp = { (notes + bass).forEach { vm.noteOff(it) } })
        }
    }
}


@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun HoldPad(label: String, modifier: Modifier, onDown: () -> Unit, onUp: () -> Unit) {
    var down by remember { mutableStateOf(false) }
    Box(
        modifier.clip(RoundedCornerShape(14.dp)).background(if (down) C.brass else C.surface2).pointerInteropFilter { ev ->
            when (ev.actionMasked) {
                MotionEvent.ACTION_DOWN -> { down = true; onDown() }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> { if (down) onUp(); down = false }
            }
            true
        },
        contentAlignment = Alignment.Center,
    ) { Text(label, color = if (down) C.onBrass else C.text, style = MaterialTheme.typography.titleMedium, textAlign = androidx.compose.ui.text.style.TextAlign.Center) }
}

/** Theremin pad: x = pitch (continuous, optional scale snap), y = volume; second finger = vibrato depth. */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
private fun Theremin(vm: StudioViewModel, p: Project) {
    var size by remember { mutableStateOf(androidx.compose.ui.unit.IntSize(1, 1)) }
    var snap by remember { mutableStateOf(false) }
    var pos by remember { mutableStateOf<Offset?>(null) }
    var pitchNow by remember { mutableFloatStateOf(0f) }
    val base = 48
    val range = 24f
    Column(Modifier.fillMaxSize()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            StudioButton(label = stringResource(R.string.quantize_pitch), active = snap) { snap = !snap }
            Text("  " + stringResource(R.string.theremin_hint), color = C.text2, style = MaterialTheme.typography.bodySmall)
        }
        Canvas(
            Modifier.fillMaxSize().onSizeChanged { size = it }.pointerInteropFilter { ev ->
                fun update(x: Float, y: Float) {
                    var pitch = base + range * (x / size.width).coerceIn(0f, 1f)
                    if (snap) pitch = p.scale.snap(p.keyRoot, Math.round(pitch)).toFloat()
                    pitchNow = pitch
                    vm.liveBend(pitch - base)
                    vm.liveExpression((1f - y / size.height).coerceIn(0f, 1f))
                    pos = Offset(x, y)
                }
                when (ev.actionMasked) {
                    MotionEvent.ACTION_DOWN -> { update(ev.x, ev.y); vm.noteOn(base, 0.9f) }
                    MotionEvent.ACTION_MOVE -> { update(ev.getX(0), ev.getY(0)); if (ev.pointerCount > 1) vm.liveMod(((ev.getY(1) / size.height) - 0.5f).coerceIn(-1f, 1f)) }
                    MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> { vm.noteOff(base); pos = null; vm.liveMod(0f) }
                }
                true
            }
        ) {
            drawRoundRect(C.well, Offset.Zero, this.size, CornerRadius(16f))
            val paint = android.graphics.Paint().apply { textSize = 11.sp.toPx(); isAntiAlias = true; color = android.graphics.Color.rgb(142, 136, 128) }
            for (k in 0..range.toInt()) {
                val n = base + k
                val x = k / range * this.size.width
                val inScale = p.scale.contains(p.keyRoot, n)
                drawLine(if (inScale) C.gridStrong else C.grid, Offset(x, 0f), Offset(x, this.size.height), if (Math.floorMod(n - p.keyRoot, 12) == 0) 3f else 1f)
                if (Math.floorMod(n - p.keyRoot, 12) == 0) drawContext.canvas.nativeCanvas.drawText(noteName(n), x + 4f, 18f, paint)
            }
            pos?.let {
                drawCircle(C.brass.copy(alpha = 0.25f), 60f, it); drawCircle(C.brass, 18f, it)
                drawContext.canvas.nativeCanvas.drawText(noteName(Math.round(pitchNow)), it.x + 24f, it.y - 24f, paint.apply { textSize = 16.sp.toPx(); color = android.graphics.Color.rgb(232, 163, 61) })
            }
        }
    }
}

/** Sampler set-up: record or import, trim, root note, keys/pads mode, slices. Playing happens on Keys and Pads. */
@Composable
private fun SamplerPanel(vm: StudioViewModel, p: Project, track: Track) {
    val recording by vm.samplerRecording.collectAsState()
    val micGate = rememberMicGate(vm)
    if (track.param(TrackParam.KIND).toInt() != Kind.SAMPLER) {
        Column(Modifier.fillMaxSize().padding(12.dp)) {
            Text(stringResource(R.string.sampler_needs_track), color = C.text2)
            Spacer(Modifier.height(8.dp))
            StudioButton(glyph = Glyph.PLUS, label = stringResource(R.string.add_sampler_track)) { vm.addTrack(Presets.byId("sampler.basic")!!) }
        }
        return
    }
    var peaks by remember(track.samplerSampleId) { mutableStateOf(FloatArray(0)) }
    LaunchedEffect(track.samplerSampleId) { if (track.samplerSampleId >= 0) { vm.audio.flush(); peaks = studio.nigun.audio.NativeEngine.nativePeaks(track.samplerSampleId, 0, -1, 400) } }
    val trackRef = rememberUpdatedState(track)
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            if (!recording) StudioButton(glyph = Glyph.MIC, label = stringResource(R.string.record_sample)) { micGate { vm.startSamplerRecording() } }
            else StudioButton(glyph = Glyph.STOP, label = stringResource(R.string.recording_ellipsis), active = true, activeColor = C.record) { vm.stopSamplerRecording(track.id) }
            SampleImportButton(vm, track)
        }
        if (track.samplerSampleId < 0 || peaks.isEmpty()) { Text(stringResource(R.string.no_sample), Modifier.padding(8.dp), color = C.text2); return@Column }
        Spacer(Modifier.height(8.dp))
        Canvas(Modifier.fillMaxWidth().height(150.dp).androidx_dragSlices(vm, trackRef)) {
            val w = this.size.width; val h = this.size.height; val mid = h / 2
            drawRect(C.well, Offset.Zero, this.size)
            val n = peaks.size / 2
            val s0 = track.param(TrackParam.K1) * w; val s1 = track.param(TrackParam.K2) * w
            for (k in 0 until n) {
                val x = w * k / n
                drawLine(if (x in s0..s1) C.trackColor(track.color) else C.text3, Offset(x, mid - peaks[2 * k + 1] * mid), Offset(x, mid - peaks[2 * k] * mid), 2f)
            }
            if (track.param(TrackParam.K5) > 0.5f) track.slices.forEachIndexed { i, s ->
                drawLine(C.brass, Offset(s * w, 0f), Offset(s * w, h), 2f)
                drawContext.canvas.nativeCanvas.drawText("${i + 1}", s * w + 4f, 16f, android.graphics.Paint().apply { textSize = 12.sp.toPx(); color = android.graphics.Color.rgb(232, 163, 61) })
            } else { drawRect(C.brass, Offset(s0 - 3f, 0f), Size(6f, h)); drawRect(C.brass, Offset(s1 - 3f, 0f), Size(6f, h)) }
        }
        Segmented(listOf(false to stringResource(R.string.mode_keys), true to stringResource(R.string.mode_pads)), track.param(TrackParam.K5) > 0.5f) {
            vm.setParam(track.id, TrackParam.K5, if (it) 1f else 0f)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.horizontalScroll(rememberScrollState()).padding(vertical = 6.dp)) {
            StudioButton(label = stringResource(R.string.auto_slice)) { vm.autoSlice(track.id, 16) }
            StudioButton(label = stringResource(R.string.equal_slices, 8)) { vm.setSlices(track.id, List(8) { it / 8f }) }
            StudioButton(label = stringResource(R.string.equal_slices, 16)) { vm.setSlices(track.id, List(16) { it / 16f }) }
            StudioButton(label = stringResource(R.string.loop_sample), active = track.param(TrackParam.K4) > 0.5f) { vm.toggleParam(track.id, TrackParam.K4) }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Knob(stringResource(R.string.root_note), track.param(TrackParam.K3), 0f, 1f, 0.5f, format = { noteName(24 + Math.round(it * 72)) },
                onStart = vm::beginGesture, onEnd = vm::endGesture) { vm.setParam(track.id, TrackParam.K3, Math.round(it * 72) / 72f) }
            Knob(stringResource(R.string.trim_start), track.param(TrackParam.K1), 0f, 1f, 0f, format = { String.format("%.0f%%", it * 100) },
                onStart = vm::beginGesture, onEnd = vm::endGesture) { vm.setParam(track.id, TrackParam.K1, it) }
            Knob(stringResource(R.string.trim_end), track.param(TrackParam.K2), 0f, 1f, 1f, format = { String.format("%.0f%%", it * 100) },
                onStart = vm::beginGesture, onEnd = vm::endGesture) { vm.setParam(track.id, TrackParam.K2, it) }
        }
    }
}

/** Drag the nearest slice marker (pad mode) or trim handle (keys mode). */
private fun Modifier.androidx_dragSlices(vm: StudioViewModel, trackRef: State<Track>): Modifier = this.then(
    Modifier.pointerInteropFilterCompat(vm, trackRef)
)

@OptIn(ExperimentalComposeUiApi::class)
private fun Modifier.pointerInteropFilterCompat(vm: StudioViewModel, trackRef: State<Track>): Modifier {
    var which = -1
    var w = 1f
    return this.onSizeChanged { w = it.width.toFloat() }.pointerInteropFilter { ev ->
        val t = trackRef.value
        val f = (ev.x / w).coerceIn(0f, 1f)
        val pads = t.param(TrackParam.K5) > 0.5f
        when (ev.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                which = if (pads) t.slices.indices.minByOrNull { abs(t.slices[it] - f) } ?: -1
                else if (abs(t.param(TrackParam.K1) - f) < abs(t.param(TrackParam.K2) - f)) 100 else 101
                vm.beginGesture()
            }
            MotionEvent.ACTION_MOVE -> when {
                which == 100 -> vm.setParam(t.id, TrackParam.K1, min(f, t.param(TrackParam.K2) - 0.01f))
                which == 101 -> vm.setParam(t.id, TrackParam.K2, max(f, t.param(TrackParam.K1) + 0.01f))
                which >= 0 && which < t.slices.size -> vm.setSlices(t.id, t.slices.mapIndexed { i, s -> if (i == which) (if (i == 0) 0f else f) else s })
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> { vm.endGesture(); which = -1 }
        }
        true
    }
}

/** Import button placeholder replaced once the audio importer is available (see SampleImport.kt). */
@Composable
fun SampleImportButton(vm: StudioViewModel, track: Track) { SampleImport(vm, track) }
