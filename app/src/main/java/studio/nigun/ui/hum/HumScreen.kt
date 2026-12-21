package studio.nigun.ui.hum

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import studio.nigun.R
import studio.nigun.Screen
import studio.nigun.StudioViewModel
import studio.nigun.arranger.StyleLibrary
import studio.nigun.audio.hum.HumFlavor
import studio.nigun.audio.hum.HumPhase
import studio.nigun.audio.hum.HumSong
import studio.nigun.audio.hum.HumState
import studio.nigun.audio.hum.ScaleDetector
import studio.nigun.instruments.Presets
import studio.nigun.model.QuarterTones
import studio.nigun.ui.components.*
import studio.nigun.ui.screens.ScreenHeader
import studio.nigun.ui.scaleName
import studio.nigun.ui.theme.C
import studio.nigun.ui.theme.Dim

/**
 * Hum a song: sing or hum a tune (or open a recording), see the notes the app heard with their maqam and
 * tempo, fix what it got wrong, choose Hasidic or Mizrahi, listen, and build a song to edit in the studio.
 * Tags: hum.record, hum.stop, hum.import, hum.flavor.<FLAVOR>, hum.scale.<i>, hum.root.<pc>, hum.tempo.minus/plus,
 * hum.quantize, hum.style.<id>, hum.listen, hum.build, hum.open, hum.export, hum.again.
 */
@Composable
fun HumScreen(vm: StudioViewModel) {
    val ui by vm.ui.collectAsState()
    val he = ui.hebrew
    val st by vm.hum.state.collectAsState()
    val micGate = rememberMicGate(vm)
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> if (uri != null) vm.hum.importUri(uri) }
    val wide = LocalConfiguration.current.screenWidthDp > LocalConfiguration.current.screenHeightDp
    Column(Modifier.fillMaxSize()) {
        ScreenHeader(vm, stringResource(R.string.hum_title))
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            when (st.phase) {
                HumPhase.IDLE, HumPhase.FAILED -> {
                    Text(stringResource(R.string.hum_intro), color = C.text2, style = MaterialTheme.typography.bodyMedium)
                    if (st.phase == HumPhase.FAILED) Text(stringResource(if (st.error == "no melody") R.string.hum_no_melody else R.string.hum_failed), color = C.record, style = MaterialTheme.typography.bodyMedium)
                    StudioButton(Modifier.fillMaxWidth().height(84.dp).testTag("hum.record"), glyph = Glyph.MIC, label = stringResource(R.string.hum_record), active = true, activeColor = C.record) {
                        micGate { vm.hum.startRecording() }
                    }
                    ToggleRow(stringResource(R.string.hum_count_in), st.countIn, sub = stringResource(R.string.hum_count_in_sub)) { vm.hum.setCountIn(it) }
                    StudioButton(Modifier.fillMaxWidth().height(60.dp).testTag("hum.import"), glyph = Glyph.FOLDER, label = stringResource(R.string.hum_import)) {
                        picker.launch(arrayOf("audio/*"))
                    }
                    Text(stringResource(R.string.hum_tips), color = C.text3, style = MaterialTheme.typography.bodySmall)
                }
                HumPhase.COUNT_IN -> {
                    Box(Modifier.fillMaxWidth().height(200.dp), contentAlignment = Alignment.Center) {
                        Text("${st.countBeat}", color = C.brass, style = MaterialTheme.typography.displayLarge)
                    }
                    StudioButton(Modifier.fillMaxWidth().height(60.dp).testTag("hum.stop"), glyph = Glyph.STOP, label = stringResource(R.string.cancel)) { vm.hum.stopRecording() }
                }
                HumPhase.RECORDING -> {
                    Text(stringResource(R.string.hum_recording), color = C.text, style = MaterialTheme.typography.titleMedium)
                    LevelBar(st.level)
                    Text(String.format("%.1f s", st.seconds), color = C.text2, style = MaterialTheme.typography.headlineSmall)
                    StudioButton(Modifier.fillMaxWidth().height(84.dp).testTag("hum.stop"), glyph = Glyph.STOP, label = stringResource(R.string.hum_stop), active = true, activeColor = C.record) { vm.hum.stopRecording() }
                }
                HumPhase.ANALYZING -> Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    CircularProgressIndicator(color = C.brass)
                    Text(stringResource(R.string.hum_analyzing), color = C.text)
                }
                HumPhase.READY -> Ready(vm, st, he, wide, onAgain = { vm.hum.reset() }, onImport = { picker.launch(arrayOf("audio/*")) })
            }
        }
    }
}

@Composable
private fun LevelBar(level: Float) {
    val db = if (level > 1e-5f) 20f * kotlin.math.log10(level) else -60f
    val frac = ((db + 60f) / 60f).coerceIn(0f, 1f)
    Box(Modifier.fillMaxWidth().height(22.dp).clip(studio.nigun.ui.theme.Shapes.small).background(C.surface2).semantics { contentDescription = "level ${db.toInt()} dB" }) {
        Box(Modifier.fillMaxWidth(frac).fillMaxHeight().background(if (db > -3f) C.record else if (db > -30f) C.sage else C.copper))
    }
}

@Composable
private fun Ready(vm: StudioViewModel, st: HumState, he: Boolean, wide: Boolean, onAgain: () -> Unit, onImport: () -> Unit) {
    val fit = st.fit
    val tr = st.transcription
    // what was heard
    val root = Math.floorMod(st.root + st.transpose, 12)
    val tuning = remember(st.scale, root) { ScaleDetector.tuning(st.scale, root) }
    val rootName = QuarterTones.name(root, tuning[root], he)
    val conf = ((st.ranks.firstOrNull()?.confidence ?: 0f) * 100).toInt()
    WorkPanel(null) {
        Text(stringResource(R.string.hum_heard, scaleName(st.scale), rootName), color = C.text, style = MaterialTheme.typography.titleMedium, modifier = Modifier.testTag("hum.summary"))
        Text(stringResource(R.string.hum_heard_sub, st.notes.size, st.bpm, conf, ((st.tempo?.confidence ?: 0f) * 100).toInt(), (fit?.meanErrorCents ?: 0f).toInt(), st.analysisMs.toInt()),
            color = C.text2, style = MaterialTheme.typography.bodySmall)
        val quarters = tr?.notes?.count { QuarterTones.isQuarter(tuning[Math.floorMod(it.note.pitch, 12)]) } ?: 0
        if (quarters > 0) Text(stringResource(R.string.hum_quarters, quarters), color = C.brass, style = MaterialTheme.typography.bodySmall)
        if (tr != null) { Spacer(Modifier.height(Dim.s)); NoteStrip(st, tuning, he) }
        Text(stringResource(R.string.hum_fix_hint), Modifier.padding(top = Dim.xs), color = C.text3, style = MaterialTheme.typography.bodySmall)
    }

    // the tradition
    WorkPanel(stringResource(R.string.hum_flavor)) { Row(horizontalArrangement = Arrangement.spacedBy(Dim.s)) {
        HumFlavor.entries.forEach { f ->
            StudioButton(Modifier.weight(1f).heightIn(min = 52.dp).testTag("hum.flavor.${f.name}"), label = stringResource(if (f == HumFlavor.HASIDIC) R.string.hum_hasidic else R.string.hum_mizrahi),
                active = st.flavor == f) { vm.hum.setFlavor(f) }
        }
    } }
    // maqam / scale: the best different answers, then any root
    WorkPanel(stringResource(R.string.hum_scale)) { Column(verticalArrangement = Arrangement.spacedBy(Dim.s)) {
    val options = remember(st.ranks, st.flavor) {
        val seen = HashSet<Pair<studio.nigun.model.ScaleType, Int>>()
        st.ranks.map { HumSong.scaleFor(it.scale, st.flavor) to it.root }.filter { seen.add(it) }.take(6)
    }
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        options.forEachIndexed { i, (sc, r) ->
            val t = ScaleDetector.tuning(sc, r)
            StudioButton(Modifier.heightIn(min = 52.dp).testTag("hum.scale.$i"), label = scaleName(sc) + " · " + QuarterTones.name(r, t[r], he),
                active = st.scale == sc && st.root == r) { vm.hum.setScale(sc, r) }
        }
    }
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        ScaleDetector.CANDIDATES.map { HumSong.scaleFor(it.first, st.flavor) }.distinct().forEach { sc ->
            StudioButton(Modifier.heightIn(min = 48.dp), label = scaleName(sc), active = st.scale == sc) { vm.hum.setScale(sc, st.root) }
        }
    }
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        (0 until 12).forEach { pc ->
            StudioButton(Modifier.heightIn(min = 48.dp).testTag("hum.root.$pc"), label = QuarterTones.name(pc, 0f, he), active = st.root == pc) { vm.hum.setScale(st.scale, pc) }
        }
    }
    } }
    // tempo, timing, key
    val controls: @Composable () -> Unit = {
        Labeled(stringResource(R.string.pf_tempo)) {
            StudioButton(Modifier.size(52.dp).testTag("hum.tempo.minus"), label = "−") { vm.hum.setTempo(st.bpm - 2) }
            Text("${st.bpm}", Modifier.padding(horizontal = 8.dp), color = C.text, style = MaterialTheme.typography.headlineSmall)
            StudioButton(Modifier.size(52.dp).testTag("hum.tempo.plus"), label = "+") { vm.hum.setTempo(st.bpm + 2) }
            StudioButton(Modifier.heightIn(min = 52.dp), label = "×½") { vm.hum.setTempo(st.bpm / 2) }
            StudioButton(Modifier.heightIn(min = 52.dp), label = "×2") { vm.hum.setTempo(st.bpm * 2) }
        }
        Labeled(stringResource(R.string.hum_transpose)) {
            StudioButton(Modifier.size(52.dp), label = "−") { vm.hum.setTranspose(st.transpose - 1) }
            Text(if (st.transpose > 0) "+${st.transpose}" else "${st.transpose}", Modifier.padding(horizontal = 8.dp), color = C.text, style = MaterialTheme.typography.headlineSmall)
            StudioButton(Modifier.size(52.dp), label = "+") { vm.hum.setTranspose(st.transpose + 1) }
        }
    }
    WorkPanel(null) {
        if (wide) Row(horizontalArrangement = Arrangement.spacedBy(24.dp)) { controls() } else controls()
        ToggleRow(stringResource(R.string.hum_quantize), st.quantize, Modifier.testTag("hum.quantize"), sub = stringResource(R.string.hum_quantize_sub)) { vm.hum.setQuantize(it) }
    }

    // the band
    WorkPanel(stringResource(R.string.hum_style)) { Column(verticalArrangement = Arrangement.spacedBy(Dim.s)) {
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        HumSong.styles(st.flavor, st.scale).forEach { id ->
            val s = StyleLibrary.byId(id) ?: return@forEach
            StudioButton(Modifier.heightIn(min = 52.dp).testTag("hum.style.$id"), label = (if (he) s.nameHe else s.nameEn) + " · ${s.beatsPerBar}/${s.beatUnit}", active = st.styleId == id) { vm.hum.setStyle(id) }
        }
    }
    ToolbarLabel(stringResource(R.string.wiz_melody_instrument))
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        listOf("klezmer.clarinet", "klezmer.violin", "violin.arabic.tarab", "wind.ney", "world.oud", "world.qanun", "lead.mizrahi", "piano.grand", "choir.ooh")
            .mapNotNull { Presets.byId(it) }.forEach { pr -> StudioButton(Modifier.heightIn(min = 48.dp), label = pr.name(he), active = st.melodyPresetId == pr.id) { vm.hum.setMelodyPreset(pr.id) } }
    }
    Labeled(stringResource(R.string.hum_repeats)) {
        (1..4).forEach { n -> StudioButton(Modifier.size(52.dp), label = "$n", active = st.repeats == n) { vm.hum.setRepeats(n) } }
    }
    Text(stringResource(R.string.hum_form, tr?.bars ?: 0, st.repeats), color = C.text3, style = MaterialTheme.typography.bodySmall)
    } }

    // listen, build
    val previewing by vm.scalePreview.collectAsState()
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        StudioButton(Modifier.weight(1f).height(60.dp).testTag("hum.listen"), glyph = if (previewing) Glyph.STOP else Glyph.PLAY,
            label = stringResource(R.string.hum_listen_melody), active = previewing) { vm.hum.listen(!previewing) }
        StudioButton(Modifier.weight(1.4f).height(60.dp).testTag("hum.build"), glyph = Glyph.SPARK, label = stringResource(R.string.hum_build), active = st.builtId == null) { vm.hum.build() }
    }
    if (st.builtId != null) {
        Text(stringResource(R.string.hum_built), color = C.text, style = MaterialTheme.typography.bodyMedium)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            StudioButton(Modifier.weight(1f).height(56.dp).testTag("hum.play"), glyph = Glyph.PLAY, label = stringResource(R.string.wiz_listen)) { vm.seek(0); vm.play() }
            StudioButton(Modifier.weight(1f).height(56.dp).testTag("hum.open"), glyph = Glyph.SONG, label = stringResource(R.string.wiz_open_studio)) { vm.stop(); vm.tab(Screen.ARRANGE) }
            StudioButton(Modifier.weight(1f).height(56.dp).testTag("hum.export"), glyph = Glyph.SHARE, label = stringResource(R.string.wiz_export)) { vm.stop(); vm.navigate(Screen.EXPORT) }
        }
    }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        StudioButton(Modifier.weight(1f).height(52.dp).testTag("hum.again"), glyph = Glyph.MIC, label = stringResource(R.string.hum_again)) { onAgain() }
        StudioButton(Modifier.weight(1f).height(52.dp), glyph = Glyph.FOLDER, label = stringResource(R.string.hum_import)) { onImport() }
    }
}

@Composable
private fun Labeled(label: String, content: @Composable RowScope.() -> Unit) {
    Column {
        Text(label, color = C.text, style = MaterialTheme.typography.titleSmall)
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp), content = content)
    }
}

/**
 * The notes as heard: a piano-roll strip on the song's grid (bars and beats), each note at its tuned pitch
 * (a quarter tone sits between the keys and is named: E½♭), with a thin mark where the voice really was.
 */
@Composable
private fun NoteStrip(st: HumState, tuning: FloatArray, he: Boolean) {
    val tr = st.transcription ?: return
    if (tr.notes.isEmpty()) return
    val measurer = rememberTextMeasurer()
    val lo = tr.notes.minOf { it.note.pitch } - 2
    val hi = tr.notes.maxOf { it.note.pitch } + 2
    val endTick = tr.bars * tr.barTicks
    val pxPerBeat = 34.dp
    val width = pxPerBeat * (endTick / 960f)
    val labelColor = C.lcdText; val noteColor = C.brass; val qColor = C.copper; val gridColor = C.outline; val voiceColor = C.text
    val bg = C.wellColor
    // time runs left to right in both languages (as on the piano roll)
    CompositionLocalProvider(androidx.compose.ui.platform.LocalLayoutDirection provides androidx.compose.ui.unit.LayoutDirection.Ltr) {
    Box(Modifier.fillMaxWidth().clip(studio.nigun.ui.theme.Shapes.medium).background(bg).horizontalScroll(rememberScrollState()).testTag("hum.strip")
        .semantics { contentDescription = "notes ${tr.notes.size}" }) {
        Canvas(Modifier.width(maxOf(width, 320.dp)).height(190.dp).padding(vertical = 8.dp)) {
            val beatPx = pxPerBeat.toPx()
            val rows = (hi - lo).coerceAtLeast(1)
            fun y(p: Float) = size.height - (p - lo) / rows * size.height
            val beatsPerBar = (tr.barTicks / 960).toInt()
            for (b in 0..(endTick / 960).toInt()) {
                val x = b * beatPx
                val strong = b % beatsPerBar == 0
                drawLine(gridColor.copy(alpha = if (strong) 0.7f else 0.2f), Offset(x, 0f), Offset(x, size.height), strokeWidth = if (strong) 2f else 1f)
            }
            for (m in tr.notes) {
                val n = m.note
                val c = tuning[Math.floorMod(n.pitch, 12)]
                val p = n.pitch + c / 100f
                val x0 = n.start / 960f * beatPx; val x1 = n.end / 960f * beatPx
                val q = QuarterTones.isQuarter(c)
                val h = size.height / rows * 0.9f
                drawRoundRect(if (q) qColor else noteColor, Offset(x0, y(p) - h / 2), Size(maxOf(4f, x1 - x0 - 2f), h), androidx.compose.ui.geometry.CornerRadius(4f))
                // where the voice was (sung pitch with the transposition applied)
                val v = m.sungMidi - (st.fit?.offsetCents ?: 0f) / 100f + st.transpose
                drawLine(voiceColor.copy(alpha = 0.7f), Offset(x0, y(v)), Offset(maxOf(x0 + 4f, x1 - 2f), y(v)), strokeWidth = 2f)
                if (x1 - x0 > 18f) label(measurer, QuarterTones.name(n.pitch, c, he), x0 + 2f, y(p) - h / 2 - 1f, labelColor)
            }
        }
    }
    }
}

/** a note name sitting just above its bar (its baseline box ends at [bottom]) */
private fun androidx.compose.ui.graphics.drawscope.DrawScope.label(m: TextMeasurer, s: String, x: Float, bottom: Float, color: androidx.compose.ui.graphics.Color) {
    val layout = m.measure(s, TextStyle(color = color, fontSize = 11.sp))
    drawText(layout, topLeft = Offset(x, (bottom - layout.size.height).coerceAtLeast(0f)))
}
