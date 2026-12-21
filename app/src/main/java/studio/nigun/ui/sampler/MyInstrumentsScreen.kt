package studio.nigun.ui.sampler

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import java.io.File
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import studio.nigun.R
import studio.nigun.Screen
import studio.nigun.StudioViewModel
import studio.nigun.audio.NativeEngine
import studio.nigun.audio.sampler.InstrumentBuilder
import studio.nigun.audio.sampler.SamplerSession
import studio.nigun.audio.sampler.UserInstrument
import studio.nigun.audio.sampler.UserInstruments
import studio.nigun.audio.sampler.WavMono
import studio.nigun.export.AudioImport
import studio.nigun.instruments.InstrumentIds
import studio.nigun.ui.components.*
import studio.nigun.ui.screens.ScreenHeader
import studio.nigun.ui.theme.C
import studio.nigun.ui.theme.LiveUi

/**
 * State of the "Build an instrument" flow. One per app process, so leaving the screen (to answer the
 * microphone permission, to look at something else) keeps the takes.
 */
object BuildFlow {
    enum class Step { LIST, HOW, PLAN, TAKES, RESULT, SAVED }

    var step by mutableStateOf(Step.LIST)
    var session: SamplerSession? = null
    var low by mutableStateOf(55)
    var high by mutableStateOf(79)
    var stepSize by mutableStateOf(3)
    var dynamics by mutableStateOf(2)
    var takes by mutableStateOf<List<SamplerSession.TakeRef>>(emptyList())
    var recording by mutableStateOf<File?>(null)
    var level by mutableStateOf(0f)
    var building by mutableStateOf(false)
    var result by mutableStateOf<InstrumentBuilder.Result?>(null)
    var character by mutableStateOf(InstrumentBuilder.Character.AUTO)
    var name by mutableStateOf("")
    var look by mutableStateOf(InstrumentIds.PIANO)
    var saved by mutableStateOf<UserInstrument?>(null)
    var error by mutableStateOf<Int?>(null)
    /** per take: peaks (max |x| in 600 buckets) for the drawing of the slices */
    var peaks by mutableStateOf<List<FloatArray>>(emptyList())

    fun session(filesDir: File): SamplerSession = session ?: SamplerSession(File(filesDir, "instruments/takes")).also { session = it }

    fun start(filesDir: File, mode: InstrumentBuilder.Mode) {
        val s = session(filesDir)
        s.clear()
        s.mode = mode
        takes = emptyList(); result = null; saved = null; error = null; peaks = emptyList(); character = InstrumentBuilder.Character.AUTO
        step = if (mode == InstrumentBuilder.Mode.ONE_NOTE_PER_TAKE) Step.PLAN else Step.TAKES
    }

    fun refresh() { takes = session?.takes?.value ?: emptyList() }

    fun reset() {
        session?.clear(); takes = emptyList(); result = null; saved = null; error = null; peaks = emptyList(); step = Step.LIST
    }

    /** Builds from the takes (blocking: call it off the main thread). */
    fun buildNow(): InstrumentBuilder.Result? {
        val s = session ?: return null
        return try {
            val r = s.build(character)
            peaks = s.takes.value.map { t -> runCatching { bucket(WavMono.read(t.file).first, 600) }.getOrDefault(FloatArray(600)) }
            error = null
            r
        } catch (e: InstrumentBuilder.BuildError) {
            error = R.string.mi_no_notes; null
        }
    }

    fun bucket(x: FloatArray, n: Int): FloatArray = FloatArray(n) { b ->
        val a = (x.size.toLong() * b / n).toInt(); val e = max(a + 1, (x.size.toLong() * (b + 1) / n).toInt())
        var m = 0f
        for (i in a until min(e, x.size)) m = max(m, abs(x[i]))
        m
    }
}

@Composable
fun MyInstrumentsScreen(vm: StudioViewModel) {
    val ui by vm.ui.collectAsState()
    Column(Modifier.fillMaxSize().background(C.bg)) {
        ScreenHeader(vm, stringResource(R.string.mi_title))
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 12.dp).testTag("mi.root"),
            verticalArrangement = Arrangement.spacedBy(10.dp)) {
            when (BuildFlow.step) {
                BuildFlow.Step.LIST -> InstrumentList(vm, ui.hebrew)
                BuildFlow.Step.HOW -> HowStep(vm)
                BuildFlow.Step.PLAN -> PlanStep(vm)
                BuildFlow.Step.TAKES -> TakesStep(vm)
                BuildFlow.Step.RESULT -> ResultStep(vm)
                BuildFlow.Step.SAVED -> SavedStep(vm)
            }
            Spacer(Modifier.height(24.dp))
        }
    }
}

// ---------------------------------------------------------------------------- list

@Composable
private fun InstrumentList(vm: StudioViewModel, hebrew: Boolean) {
    val list by UserInstruments.all.collectAsState()
    var confirm by remember { mutableStateOf<UserInstrument?>(null) }
    Text(stringResource(R.string.mi_intro), color = C.text2, style = MaterialTheme.typography.bodyMedium)
    StudioButton(Modifier.fillMaxWidth().testTag("mi.build"), glyph = Glyph.PLUS, label = stringResource(R.string.mi_build), active = true) {
        BuildFlow.step = BuildFlow.Step.HOW
    }
    val visible = list.filter { !it.hidden }
    if (visible.isEmpty()) Text(stringResource(R.string.mi_empty), color = C.text3, style = MaterialTheme.typography.bodyMedium)
    visible.forEach { u ->
        Column(Modifier.fillMaxWidth().panel(studio.nigun.ui.theme.Dim.rLarge).padding(12.dp).testTag("mi.item.${u.uid}"), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                InstrumentArt(u.look, Modifier.size(56.dp))
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text(u.name, color = C.text, style = MaterialTheme.typography.titleMedium, maxLines = 1)
                    Text(stringResource(R.string.mi_line, InstrumentBuilder.name(u.lowKey), InstrumentBuilder.name(u.highKey), u.notes,
                        stringResource(if (!u.pitched) R.string.mi_kit else if (u.sustained) R.string.mi_sustained else R.string.mi_plucked)),
                        color = C.text2, style = MaterialTheme.typography.bodySmall, maxLines = 2)
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                StudioButton(Modifier.weight(1f), glyph = Glyph.KEYS, label = stringResource(R.string.mi_play_it)) { playIt(vm, u) }
                StudioButton(Modifier.weight(1f), glyph = Glyph.PLUS, label = stringResource(R.string.mi_add_to_song)) { addToSong(vm, u) }
                StudioButton(glyph = Glyph.TRASH, description = stringResource(R.string.mi_delete)) { confirm = u }
            }
        }
    }
    confirm?.let { u ->
        AlertDialog(onDismissRequest = { confirm = null }, containerColor = C.surface2,
            title = { Text(stringResource(R.string.mi_delete_confirm, u.name), color = C.text) },
            confirmButton = { TextButton({
                confirm = null
                val presetId = UserInstruments.PREFIX + u.uid
                val inUse = vm.repo.ids().any { id -> runCatching { vm.repo.load(id).tracks.any { it.presetId == presetId } }.getOrDefault(true) } ||
                    vm.project.value?.tracks?.any { it.presetId == presetId } == true
                if (!UserInstruments.delete(u.uid, inUse)) vm.toast(R.string.mi_deleted_hidden)
            }) { Text(stringResource(R.string.mi_delete), color = C.record) } },
            dismissButton = { TextButton({ confirm = null }) { Text(stringResource(R.string.cancel), color = C.brass) } })
    }
}

private fun playIt(vm: StudioViewModel, u: UserInstrument) {
    vm.perform.setMelodyPreset(UserInstruments.PREFIX + u.uid)
    vm.tab(Screen.PERFORM)
}

private fun addToSong(vm: StudioViewModel, u: UserInstrument) {
    UserInstruments.preset(UserInstruments.PREFIX + u.uid)?.let { vm.addTrack(it); vm.tab(Screen.ARRANGE) }
}

// ---------------------------------------------------------------------------- 1. how

@Composable
private fun HowStep(vm: StudioViewModel) {
    val ctx = LocalContext.current
    ModeCard(Glyph.KEYS, R.string.mi_mode_guided, R.string.mi_mode_guided_sub, "mi.mode.guided") { BuildFlow.start(ctx.filesDir, InstrumentBuilder.Mode.ONE_NOTE_PER_TAKE) }
    ModeCard(Glyph.WAVE, R.string.mi_mode_free, R.string.mi_mode_free_sub, "mi.mode.free") { BuildFlow.start(ctx.filesDir, InstrumentBuilder.Mode.MANY_NOTES) }
    StudioButton(Modifier.fillMaxWidth(), glyph = Glyph.BACK, label = stringResource(R.string.mi_back_to_list), mirrorInRtl = true) { BuildFlow.step = BuildFlow.Step.LIST }
}

@Composable
private fun ModeCard(glyph: Glyph, title: Int, sub: Int, tag: String, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min = 96.dp).clip(studio.nigun.ui.theme.Shapes.large).background(C.panel).border(1.dp, C.rim, studio.nigun.ui.theme.Shapes.large)
        .clickable(role = Role.Button) { onClick() }.padding(14.dp).testTag(tag), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(52.dp).clip(studio.nigun.ui.theme.Shapes.large).background(C.brass.copy(alpha = 0.16f)), contentAlignment = Alignment.Center) { GlyphIcon(glyph, C.brass, size = 28.dp) }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(stringResource(title), color = C.text, style = MaterialTheme.typography.titleMedium)
            Text(stringResource(sub), color = C.text2, style = MaterialTheme.typography.bodySmall)
        }
    }
}

// ---------------------------------------------------------------------------- 2. plan (guided)

@Composable
private fun PlanStep(vm: StudioViewModel) {
    NoteStepper(stringResource(R.string.mi_lowest), BuildFlow.low, "mi.low") { BuildFlow.low = it.coerceIn(21, BuildFlow.high) }
    NoteStepper(stringResource(R.string.mi_highest), BuildFlow.high, "mi.high") { BuildFlow.high = it.coerceIn(BuildFlow.low, 108) }
    Text(stringResource(R.string.mi_step) + " … " + stringResource(R.string.mi_semitones), color = C.text2, style = MaterialTheme.typography.labelLarge)
    Segmented(listOf(1, 2, 3, 4, 6, 12).map { it to "$it" }, BuildFlow.stepSize, Modifier.fillMaxWidth()) { BuildFlow.stepSize = it }
    Text(stringResource(R.string.mi_dynamics), color = C.text2, style = MaterialTheme.typography.labelLarge)
    Segmented(listOf(1 to "1", 2 to "2", 3 to "3"), BuildFlow.dynamics, Modifier.fillMaxWidth()) { BuildFlow.dynamics = it }
    val count = InstrumentBuilder.plan(BuildFlow.low, BuildFlow.high, BuildFlow.stepSize, BuildFlow.dynamics).size
    Text(stringResource(R.string.mi_plan_summary, count), color = C.brass, style = MaterialTheme.typography.titleMedium)
    StudioButton(Modifier.fillMaxWidth().testTag("mi.plan.start"), glyph = Glyph.CHECK, label = stringResource(R.string.mi_start), active = true) {
        BuildFlow.session?.setPlan(BuildFlow.low, BuildFlow.high, BuildFlow.stepSize, BuildFlow.dynamics)
        BuildFlow.step = BuildFlow.Step.TAKES
    }
    StudioButton(Modifier.fillMaxWidth(), glyph = Glyph.BACK, label = stringResource(R.string.mi_start_over), mirrorInRtl = true) { BuildFlow.reset() }
}

@Composable
private fun NoteStepper(label: String, note: Int, tag: String, onChange: (Int) -> Unit) {
    Row(Modifier.fillMaxWidth().panel(studio.nigun.ui.theme.Dim.rMedium).padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f), color = C.text2, style = MaterialTheme.typography.labelLarge)
        StudioButton(label = "−12", description = "$label −12") { onChange(note - 12) }
        Spacer(Modifier.width(4.dp))
        StudioButton(glyph = Glyph.CHEVRON_DOWN, description = "$label −1") { onChange(note - 1) }
        Text(InstrumentBuilder.name(note), Modifier.widthIn(min = 64.dp).testTag(tag), color = C.brass, style = MaterialTheme.typography.titleLarge,
            textAlign = androidx.compose.ui.text.style.TextAlign.Center)
        StudioButton(glyph = Glyph.CHEVRON_UP, description = "$label +1") { onChange(note + 1) }
        Spacer(Modifier.width(4.dp))
        StudioButton(label = "+12", description = "$label +12") { onChange(note + 12) }
    }
}

// ---------------------------------------------------------------------------- 3. takes

@Composable
private fun dynName(d: Int, of: Int): String = stringResource(when {
    of <= 1 -> R.string.mi_dyn_medium
    d == 0 -> R.string.mi_dyn_soft
    d == of - 1 -> R.string.mi_dyn_loud
    else -> R.string.mi_dyn_medium
})

@Composable
private fun TakesStep(vm: StudioViewModel) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val s = BuildFlow.session(ctx.filesDir)
    val micGate = rememberMicGate(vm)
    val guided = s.mode == InstrumentBuilder.Mode.ONE_NOTE_PER_TAKE
    val prompt = if (guided) s.nextPrompt() else null
    var importing by remember { mutableStateOf(false) }
    val importer = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        importing = true
        scope.launch {
            val f = s.newTakeFile()
            val frames = withContext(Dispatchers.IO) { runCatching { AudioImport.decodeToWav(ctx, uri, f) }.getOrDefault(-1L) }
            importing = false
            if (frames <= 0) { f.delete(); vm.toast(R.string.msg_record_failed); return@launch }
            s.addTake(f, uri.lastPathSegment?.substringAfterLast('/') ?: "file")
            BuildFlow.refresh()
        }
    }
    // the input level while recording
    LaunchedEffect(BuildFlow.recording) {
        while (BuildFlow.recording != null && LiveUi.enabled) { BuildFlow.level = runCatching { NativeEngine.nativeInputPeak() }.getOrDefault(0f); delay(50) }
        BuildFlow.level = 0f
    }
    if (guided) {
        val total = s.plan.size
        Column(Modifier.fillMaxWidth().panel(studio.nigun.ui.theme.Dim.rLarge).padding(16.dp).testTag("mi.prompt"), horizontalAlignment = Alignment.CenterHorizontally) {
            if (prompt != null) {
                Text(stringResource(R.string.mi_take_of, s.promptIndex() + 1, total), color = C.text2, style = MaterialTheme.typography.labelLarge)
                Text(stringResource(R.string.mi_play_this, InstrumentBuilder.name(prompt.first), dynName(prompt.second, s.dynamics)),
                    color = C.brass, style = MaterialTheme.typography.headlineMedium)
                Text(stringResource(R.string.mi_guided_hint), color = C.text2, style = MaterialTheme.typography.bodySmall)
            } else Text(stringResource(R.string.mi_all_done), color = C.sage, style = MaterialTheme.typography.titleMedium)
        }
    } else Text(stringResource(R.string.mi_free_hint), color = C.text2, style = MaterialTheme.typography.bodyMedium)
    // level
    Box(Modifier.fillMaxWidth().height(10.dp).clip(RoundedCornerShape(5.dp)).background(C.surface3)) {
        Box(Modifier.fillMaxWidth(BuildFlow.level.coerceIn(0f, 1f)).fillMaxHeight().background(if (BuildFlow.level > 0.9f) C.record else C.sage))
    }
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        val rec = BuildFlow.recording
        StudioButton(Modifier.weight(1f).testTag("mi.record"), glyph = if (rec != null) Glyph.STOP else Glyph.RECORD,
            label = stringResource(if (rec != null) R.string.mi_stop else R.string.mi_record), active = rec != null, activeColor = C.record,
            enabled = !importing && (rec != null || !guided || prompt != null)) {
            if (rec == null) micGate { startTake(vm, s) } else stopTake(vm, s)
        }
        if (importing) CircularProgressIndicator(color = C.brass)
        else StudioButton(Modifier.weight(1f).testTag("mi.import"), glyph = Glyph.FOLDER, label = stringResource(R.string.mi_import),
            enabled = rec == null && (!guided || prompt != null)) { importer.launch(arrayOf("audio/*")) }
    }
    // the takes so far
    if (BuildFlow.takes.isNotEmpty()) SectionTitle(stringResource(R.string.mi_takes))
    BuildFlow.takes.forEachIndexed { i, t ->
        Row(Modifier.fillMaxWidth().panel(studio.nigun.ui.theme.Dim.rMedium).padding(horizontal = 10.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("${i + 1}", color = C.text3, style = MaterialTheme.typography.labelLarge)
            Spacer(Modifier.width(10.dp))
            Text((t.prompt?.let { InstrumentBuilder.name(it) + " · " + dynName(t.dynamic ?: 0, s.dynamics) + " · " } ?: "") + "%.1f s".format(t.seconds) + " · " + t.source,
                Modifier.weight(1f), color = C.text, style = MaterialTheme.typography.bodyMedium, maxLines = 1)
            StudioButton(glyph = Glyph.TRASH, description = stringResource(R.string.mi_again)) { s.remove(t); BuildFlow.refresh() }
        }
    }
    StudioButton(Modifier.fillMaxWidth().testTag("mi.build.now"), glyph = Glyph.SPARK, label = stringResource(if (BuildFlow.building) R.string.mi_building else R.string.mi_build_now),
        active = BuildFlow.takes.isNotEmpty(), enabled = BuildFlow.takes.isNotEmpty() && !BuildFlow.building && BuildFlow.recording == null) {
        BuildFlow.building = true
        scope.launch {
            val r = withContext(Dispatchers.Default) { BuildFlow.buildNow() }
            BuildFlow.building = false
            if (r != null) {
                BuildFlow.result = r
                if (BuildFlow.name.isBlank()) BuildFlow.name = ctx.getString(R.string.mi_default_name, UserInstruments.all.value.size + 1)
                BuildFlow.step = BuildFlow.Step.RESULT
            }
        }
    }
    BuildFlow.error?.let { Text(stringResource(it), color = C.warn, style = MaterialTheme.typography.bodyMedium) }
    StudioButton(Modifier.fillMaxWidth(), glyph = Glyph.BACK, label = stringResource(R.string.mi_start_over), mirrorInRtl = true) { stopTake(vm, s, keep = false); BuildFlow.reset() }
}

private fun startTake(vm: StudioViewModel, s: SamplerSession) {
    if (!vm.audio.isRunning) vm.audio.start()
    vm.audio.setInputEnabled(true)
    val f = s.newTakeFile()
    if (!NativeEngine.nativeStartRecording(f.absolutePath, -1e18)) { vm.toast(R.string.msg_record_failed); return }
    BuildFlow.recording = f
}

private fun stopTake(vm: StudioViewModel, s: SamplerSession, keep: Boolean = true) {
    val f = BuildFlow.recording ?: return
    BuildFlow.recording = null
    val res = NativeEngine.nativeStopRecording()
    if (!vm.prefs.monitoring) vm.audio.setInputEnabled(false)
    if (!keep || res[0] < 4800) { f.delete(); if (keep) vm.toast(R.string.msg_recording_too_short); return }
    s.addTake(f, "mic")
    BuildFlow.refresh()
}

// ---------------------------------------------------------------------------- 4. result

@Composable
private fun ResultStep(vm: StudioViewModel) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val r = BuildFlow.result ?: run { BuildFlow.step = BuildFlow.Step.TAKES; return }
    val kind = stringResource(if (!r.pitched) R.string.mi_kit else if (r.sustained) R.string.mi_sustained else R.string.mi_plucked)
    Text(stringResource(R.string.mi_result, r.slices.size, r.layers, r.roundRobins, kind), color = C.brass, style = MaterialTheme.typography.titleMedium,
        modifier = Modifier.testTag("mi.result"))
    Text(stringResource(R.string.mi_range, InstrumentBuilder.name(r.lowKey), InstrumentBuilder.name(r.highKey)), color = C.text2, style = MaterialTheme.typography.bodySmall)
    // each take with the notes cut from it
    BuildFlow.peaks.forEachIndexed { ti, pk ->
        val take = BuildFlow.takes.getOrNull(ti)
        val total = take?.let { t -> runCatching { studio.nigun.export.WavFormat.read(t.file)?.frames }.getOrNull() } ?: 0L
        val slices = r.slices.filter { it.take == ti }
        if (pk.isNotEmpty() && total > 0) TakeView(pk, total, slices, Modifier.fillMaxWidth().height(if (BuildFlow.peaks.size > 4) 48.dp else 84.dp))
    }
    // the notes
    Column(Modifier.fillMaxWidth().panel(studio.nigun.ui.theme.Dim.rMedium).padding(10.dp).testTag("mi.slices"), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        r.slices.sortedWith(compareBy({ it.root }, { it.layer }, { it.rr })).forEach { sl ->
            Row {
                Text(sl.noteName, Modifier.width(96.dp), color = C.text, style = MaterialTheme.typography.bodyMedium)
                Text(stringResource(R.string.mi_layer, sl.layer + 1, sl.layers), Modifier.weight(1f), color = C.text2, style = MaterialTheme.typography.bodySmall)
                if (sl.rrCount > 1) Text(stringResource(R.string.mi_variant, sl.rr + 1, sl.rrCount), color = C.text2, style = MaterialTheme.typography.bodySmall)
            }
        }
    }
    if (r.skipped.isNotEmpty()) {
        SectionTitle(stringResource(R.string.mi_skipped))
        r.skipped.forEach { sk ->
            val why = stringResource(ctx.resources.getIdentifier("mi_skip_${sk.reason.name}", "string", ctx.packageName))
            Text(stringResource(R.string.mi_at, sk.take + 1, sk.atS) + ": " + why, color = C.text2, style = MaterialTheme.typography.bodySmall)
        }
    }
    Text(stringResource(R.string.mi_character), color = C.text2, style = MaterialTheme.typography.labelLarge)
    Segmented(listOf(InstrumentBuilder.Character.AUTO to stringResource(R.string.mi_auto), InstrumentBuilder.Character.PLUCKED to stringResource(R.string.mi_plucked_short),
        InstrumentBuilder.Character.SUSTAINED to stringResource(R.string.mi_held_short)), BuildFlow.character, Modifier.fillMaxWidth()) { c ->
        if (c != BuildFlow.character) {
            BuildFlow.character = c; BuildFlow.building = true
            scope.launch { val nr = withContext(Dispatchers.Default) { BuildFlow.buildNow() }; BuildFlow.building = false; if (nr != null) BuildFlow.result = nr }
        }
    }
    Text(stringResource(R.string.mi_name), color = C.text2, style = MaterialTheme.typography.labelLarge)
    Box(Modifier.fillMaxWidth().heightIn(min = 52.dp).clip(studio.nigun.ui.theme.Shapes.medium).background(C.surface2).padding(horizontal = 14.dp), contentAlignment = Alignment.CenterStart) {
        BasicTextField(BuildFlow.name, { BuildFlow.name = it.take(40) }, Modifier.fillMaxWidth().testTag("mi.name"), singleLine = true,
            textStyle = MaterialTheme.typography.bodyLarge.copy(color = C.text), cursorBrush = SolidColor(C.brass))
    }
    Text(stringResource(R.string.mi_look), color = C.text2, style = MaterialTheme.typography.labelLarge)
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        listOf(InstrumentIds.PIANO to R.string.mi_look_keys, InstrumentIds.OUD to R.string.mi_look_oud, InstrumentIds.QANUN to R.string.mi_look_qanun,
            InstrumentIds.GUITAR to R.string.mi_look_guitar, InstrumentIds.VIOLIN to R.string.mi_look_violin, InstrumentIds.NEY to R.string.mi_look_ney).forEach { (id, res) ->
            StudioButton(label = stringResource(res), active = BuildFlow.look == id) { BuildFlow.look = id }
        }
    }
    StudioButton(Modifier.fillMaxWidth().testTag("mi.save"), glyph = Glyph.CHECK, label = stringResource(R.string.mi_save), active = true, enabled = !BuildFlow.building) {
        scope.launch {
            val u = withContext(Dispatchers.IO) {
                runCatching { UserInstruments.save(BuildFlow.name, r, BuildFlow.look, BuildFlow.takes.map { it.source }.distinct().joinToString()) }
            }.getOrElse { e -> vm.toast(if (e is UserInstruments.Full) R.string.mi_full else R.string.msg_record_failed); return@launch }
            BuildFlow.saved = u
            BuildFlow.session?.clear(); BuildFlow.takes = emptyList(); BuildFlow.name = ""
            BuildFlow.step = BuildFlow.Step.SAVED
        }
    }
    StudioButton(Modifier.fillMaxWidth(), glyph = Glyph.BACK, label = stringResource(R.string.mi_takes), mirrorInRtl = true) { BuildFlow.step = BuildFlow.Step.TAKES }
}

/** A take's waveform with the notes cut from it: each slice shaded, its loop (if any) marked. */
@Composable
fun TakeView(peaks: FloatArray, frames: Long, slices: List<InstrumentBuilder.Slice>, modifier: Modifier) {
    val wave = C.text2; val sl = C.brass; val loop = C.sage; val bg = C.surface2
    Canvas(modifier.clip(studio.nigun.ui.theme.Shapes.medium).background(bg)) {
        val w = size.width; val h = size.height
        val top = peaks.maxOrNull()?.coerceAtLeast(1e-4f) ?: 1f
        fun x(f: Int) = (f.toDouble() / frames * w).toFloat()
        slices.forEach { s ->
            drawRect(sl.copy(alpha = 0.16f), Offset(x(s.start), 0f), Size(max(2f, x(s.end) - x(s.start)), h))
            drawLine(sl, Offset(x(s.start), 0f), Offset(x(s.start), h), strokeWidth = 2f)
            if (s.loopEnd > s.loopStart) drawRect(loop.copy(alpha = 0.35f), Offset(x(s.start + s.loopStart), h * 0.82f), Size(max(2f, x(s.start + s.loopEnd) - x(s.start + s.loopStart)), h * 0.12f))
        }
        val n = peaks.size
        for (i in 0 until n) {
            val a = peaks[i] / top * h * 0.45f
            val xx = (i + 0.5f) / n * w
            drawLine(wave, Offset(xx, h / 2 - a), Offset(xx, h / 2 + a), strokeWidth = max(1f, w / n * 0.7f))
        }
    }
}

// ---------------------------------------------------------------------------- 5. saved

@Composable
private fun SavedStep(vm: StudioViewModel) {
    val u = BuildFlow.saved ?: run { BuildFlow.step = BuildFlow.Step.LIST; return }
    Column(Modifier.fillMaxWidth().panel(studio.nigun.ui.theme.Dim.rLarge).padding(16.dp).testTag("mi.saved"), horizontalAlignment = Alignment.CenterHorizontally) {
        InstrumentArt(u.look, Modifier.size(96.dp))
        Text(stringResource(R.string.mi_saved, u.name), color = C.brass, style = MaterialTheme.typography.titleLarge)
        Text(stringResource(R.string.mi_range, InstrumentBuilder.name(u.lowKey), InstrumentBuilder.name(u.highKey)), color = C.text2, style = MaterialTheme.typography.bodySmall)
    }
    StudioButton(Modifier.fillMaxWidth().testTag("mi.play"), glyph = Glyph.KEYS, label = stringResource(R.string.mi_play_it), active = true) { BuildFlow.step = BuildFlow.Step.LIST; playIt(vm, u) }
    StudioButton(Modifier.fillMaxWidth(), glyph = Glyph.PLUS, label = stringResource(R.string.mi_add_to_song)) { BuildFlow.step = BuildFlow.Step.LIST; addToSong(vm, u) }
    StudioButton(Modifier.fillMaxWidth(), glyph = Glyph.SPARK, label = stringResource(R.string.mi_build_another)) { BuildFlow.reset(); BuildFlow.step = BuildFlow.Step.HOW }
    StudioButton(Modifier.fillMaxWidth(), glyph = Glyph.BACK, label = stringResource(R.string.mi_back_to_list), mirrorInRtl = true) { BuildFlow.reset() }
}
