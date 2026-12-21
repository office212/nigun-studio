package studio.nigun.ui

import androidx.compose.animation.core.*
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import studio.nigun.R
import studio.nigun.RecState
import studio.nigun.StudioViewModel
import studio.nigun.model.NOTE_NAMES_SHARP
import studio.nigun.model.PPQ
import studio.nigun.model.Project
import studio.nigun.model.ScaleType
import studio.nigun.ui.components.*
import studio.nigun.ui.theme.C
import studio.nigun.ui.theme.LcdStyle
import studio.nigun.ui.theme.NumberStyle

/** Live transport position, sampled once per display frame (up to 120 Hz). */
@Composable
fun rememberPlayhead(vm: StudioViewModel): State<Double> {
    val pos = remember { mutableDoubleStateOf(vm.project.value?.playhead?.toDouble() ?: 0.0) }
    LaunchedEffect(Unit) {
        while (studio.nigun.ui.theme.LiveUi.enabled) {
            withFrameNanos { }
            pos.doubleValue = if (vm.playing || vm.ui.value.rec != RecState.IDLE) vm.position else (vm.project.value?.playhead?.toDouble() ?: 0.0)
        }
    }
    return pos
}

fun formatPosition(p: Project, tick: Double): String {
    val t = tick.toLong()
    if (t < 0) return "-" + formatPosition(p, -tick)
    val bar = t / p.barTicks + 1
    val beat = (t % p.barTicks) / p.beatTicks + 1
    val sixteenth = (t % p.beatTicks) / (p.beatTicks / 4).coerceAtLeast(1) + 1
    return String.format("%3d.%d.%d", bar, beat, sixteenth)
}

fun formatTime(p: Project, tick: Double): String {
    val s = maxOf(0.0, tick) / PPQ * 60.0 / p.tempo
    return String.format("%d:%02d.%d", (s / 60).toInt(), (s % 60).toInt(), ((s * 10) % 10).toInt())
}

@Composable
fun TransportBar(vm: StudioViewModel, compact: Boolean) {
    val project by vm.project.collectAsState()
    val ui by vm.ui.collectAsState()
    val p = project ?: return
    val pos by rememberPlayhead(vm)
    var playing by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { while (studio.nigun.ui.theme.LiveUi.enabled) { withFrameNanos { }; playing = vm.playing } }
    var settings by remember { mutableStateOf(false) }
    val recording = ui.rec != RecState.IDLE
    val micGate = rememberMicGate(vm)
    val pulse = rememberInfiniteTransition(label = "rec").animateFloat(0.55f, 1f, infiniteRepeatable(tween(600), RepeatMode.Reverse), label = "a")

    Row(
        Modifier.fillMaxWidth().background(C.surface).padding(horizontal = 6.dp, vertical = 5.dp).horizontalScroll(rememberScrollState()),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        StudioButton(glyph = Glyph.STOP, description = stringResource(R.string.stop)) { vm.stopOrRewind() }
        StudioButton(glyph = Glyph.PLAY, active = playing && !recording, activeColor = C.sage, description = stringResource(R.string.play)) { vm.togglePlay() }
        StudioButton(
            glyph = Glyph.RECORD, active = recording, activeColor = C.record.copy(alpha = if (recording) pulse.value else 1f),
            description = stringResource(R.string.record),
        ) {
            if (recording) vm.toggleRecord()
            else if (vm.recordTarget()?.type == studio.nigun.model.TrackType.AUDIO) micGate { vm.toggleRecord() }
            else vm.toggleRecord()
        }
        // LCD: position, time, tempo, key; tap for song settings
        Column(
            Modifier.clip(studio.nigun.ui.theme.Shapes.medium).background(C.well).clickable(role = Role.Button) { settings = true }
                .semantics { contentDescription = "position" }.padding(horizontal = 12.dp, vertical = 3.dp).widthIn(min = 128.dp),
        ) {
            Text(formatPosition(p, pos), style = LcdStyle, color = if (recording) C.lcdRecord else C.lcdText, maxLines = 1)
            Text(
                "${formatTime(p, pos)}  ${p.tempo.toInt()} · ${p.timeSigNum}/${p.timeSigDen}" + if (!compact) "" else "",
                style = NumberStyle.copy(fontSize = 11.sp), color = C.lcdText2, maxLines = 1,
            )
        }
        StudioButton(glyph = Glyph.LOOP, active = p.loopEnabled, description = stringResource(R.string.loop)) { vm.toggleLoop() }
        StudioButton(glyph = Glyph.METRONOME, active = p.metronome, description = stringResource(R.string.metronome)) { vm.toggleMetronome() }
        StudioButton(glyph = Glyph.UNDO, enabled = ui.canUndo, description = stringResource(R.string.undo)) { vm.undo() }
        StudioButton(glyph = Glyph.REDO, enabled = ui.canRedo, description = stringResource(R.string.redo)) { vm.redo() }
    }
    if (settings) SongSettingsDialog(vm, p) { settings = false }
}

@Composable
fun SongSettingsDialog(vm: StudioViewModel, p: Project, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss, containerColor = C.surface2,
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.close), color = C.brass) } },
        title = { Text(stringResource(R.string.song_settings), color = C.text) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                ValueSlider(stringResource(R.string.tempo), p.tempo, 40f, 240f, format = { "${it.toInt()} BPM" },
                    onStart = vm::beginGesture, onEnd = vm::endGesture) { vm.setTempo(Math.round(it).toFloat()) }
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    StudioButton(label = "−1") { vm.setTempo(p.tempo - 1) }
                    StudioButton(label = "+1") { vm.setTempo(p.tempo + 1) }
                    TapTempo { vm.setTempo(it) }
                }
                SectionTitle(stringResource(R.string.time_signature))
                Segmented(listOf(2 to "2/4", 3 to "3/4", 4 to "4/4", 6 to "6/8", 7 to "7/8"), if (p.timeSigDen == 8) p.timeSigNum else p.timeSigNum) { n ->
                    vm.setTimeSig(n, if (n == 6 || n == 7) 8 else 4)
                }
                SectionTitle(stringResource(R.string.key))
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    NOTE_NAMES_SHARP.forEachIndexed { i, n -> StudioButton(label = n, active = p.keyRoot == i) { vm.setKey(i, p.scale) } }
                }
                SectionTitle(stringResource(R.string.scale))
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    ScaleType.entries.forEach { s -> StudioButton(label = scaleName(s), active = p.scale == s) { vm.setKey(p.keyRoot, s) } }
                }
                SectionTitle(stringResource(R.string.count_in))
                Segmented(listOf(0 to stringResource(R.string.off), 1 to stringResource(R.string.count_in_bars, 1), 2 to stringResource(R.string.count_in_bars, 2)), p.countInBars) { vm.setCountIn(it) }
            }
        },
    )
}

@Composable
fun scaleName(s: ScaleType): String {
    val ctx = androidx.compose.ui.platform.LocalContext.current
    val id = ctx.resources.getIdentifier("scale_${s.name}", "string", ctx.packageName)
    val m = studio.nigun.model.Maqamat.forScale(s)
    if (id != 0) return studio.nigun.ui.theme.Names.withArabic(stringResource(id), m?.nameAr)
    // maqamat added with the maqam library carry their names in the data, with the Arabic
    if (m == null) return s.name
    val he = androidx.compose.ui.platform.LocalConfiguration.current.locales[0].language.let { it == "iw" || it == "he" }
    return studio.nigun.ui.theme.Names.maqam(m, he)
}

@Composable
private fun TapTempo(onTempo: (Float) -> Unit) {
    val taps = remember { mutableListOf<Long>() }
    StudioButton(label = stringResource(R.string.tap_tempo_button)) {
        val now = System.nanoTime()
        if (taps.isNotEmpty() && now - taps.last() > 2_000_000_000L) taps.clear()
        taps += now
        if (taps.size > 6) taps.removeAt(0)
        if (taps.size >= 3) {
            val avg = (taps.last() - taps.first()) / (taps.size - 1).toDouble()
            onTempo((60e9 / avg).toFloat().coerceIn(40f, 240f).let { Math.round(it).toFloat() })
        }
    }
}

@Suppress("unused") private val unusedColor = Color.Transparent
