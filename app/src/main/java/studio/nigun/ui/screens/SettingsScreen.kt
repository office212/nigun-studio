package studio.nigun.ui.screens

import androidx.compose.ui.platform.testTag
import android.Manifest
import android.app.LocaleManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.LocaleList
import android.os.PowerManager
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import kotlinx.coroutines.delay
import studio.nigun.R
import studio.nigun.RecState
import studio.nigun.StudioViewModel
import studio.nigun.audio.MasterParam
import studio.nigun.midi.MidiInput
import studio.nigun.ui.components.*
import studio.nigun.ui.theme.C

internal fun Context.granted(perm: String) = ContextCompat.checkSelfPermission(this, perm) == PackageManager.PERMISSION_GRANTED

/** Runs `block` now and every time the activity resumes (the user may come back from system settings). */
@Composable
internal fun OnResume(block: () -> Unit) {
    val owner = LocalLifecycleOwner.current
    val cur by rememberUpdatedState(block)
    DisposableEffect(owner) {
        val obs = LifecycleEventObserver { _, e -> if (e == Lifecycle.Event.ON_RESUME) cur() }
        owner.lifecycle.addObserver(obs)
        onDispose { owner.lifecycle.removeObserver(obs) }
    }
}

@Composable
fun SettingsScreen(vm: StudioViewModel) {
    val project by vm.project.collectAsState()
    val p = project
    Column(Modifier.fillMaxSize()) {
        MxHeader(vm, stringResource(R.string.more_settings))
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            ThemeCard(vm)
            LanguageCard(vm)
            AudioCard(vm, p)
            BackgroundCard(vm)
            TouchCard(vm)
            HapticsCard(vm)
            MidiCard(vm)
        }
    }
}

// ------------------------------------------------------------------ appearance
@Composable
private fun ThemeCard(vm: StudioViewModel) {
    val ui by vm.ui.collectAsState()
    MxCard(stringResource(R.string.st_theme)) {
        Segmented(listOf("dark" to stringResource(R.string.st_theme_dark), "light" to stringResource(R.string.st_theme_light),
            "system" to stringResource(R.string.st_theme_system)), ui.theme) { vm.setTheme(it) }
    }
}

// ------------------------------------------------------------------ language
@Composable
private fun LanguageCard(vm: StudioViewModel) {
    val ctx = LocalContext.current
    MxCard(stringResource(R.string.st_language)) {
        if (Build.VERSION.SDK_INT >= 33) {
            val lm = ctx.getSystemService(LocaleManager::class.java)
            fun current(): String = lm.applicationLocales.let { if (it.isEmpty) "" else if (it[0].language in listOf("iw", "he")) "he" else "en" }
            var lang by remember { mutableStateOf(current()) }
            Segmented(listOf("" to stringResource(R.string.st_lang_system), "he" to "עברית", "en" to "English"), lang, Modifier.fillMaxWidth()) { code ->
                lang = code
                val sysHebrew = lm.systemLocales.let { !it.isEmpty && it[0].language in listOf("iw", "he") }
                vm.setHebrew(if (code == "") sysHebrew else code == "he")
                lm.applicationLocales = if (code == "") LocaleList.getEmptyLocaleList() else LocaleList.forLanguageTags(code)
            }
            Text(stringResource(R.string.st_lang_note), color = C.text2, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 4.dp))
        } else {
            Text(stringResource(R.string.st_lang_follows_system), color = C.text2, style = MaterialTheme.typography.bodyMedium)
            StudioButton(Modifier.padding(top = 6.dp), glyph = Glyph.GEAR, label = stringResource(R.string.st_open_system_language)) {
                runCatching { ctx.startActivity(Intent(Settings.ACTION_LOCALE_SETTINGS)) }
            }
        }
    }
}

// ------------------------------------------------------------------ audio
@Composable
private fun AudioCard(vm: StudioViewModel, p: studio.nigun.model.Project?) {
    val ctx = LocalContext.current
    val info by vm.audio.info.collectAsState()
    LaunchedEffect(Unit) { while (true) { vm.audio.refreshInfo(); delay(500) } }
    var bursts by remember { mutableIntStateOf(vm.prefs.bufferBursts) }
    var monitoring by remember { mutableStateOf(vm.prefs.monitoring) }
    var headphones by remember { mutableStateOf(vm.audio.headphonesConnected()) }
    LaunchedEffect(info.outputName) { headphones = vm.audio.headphonesConnected() }

    fun enableMonitoring() {
        vm.audio.setInputEnabled(true)
        vm.audio.setMonitoring(true)
        monitoring = true
    }
    val micPerm = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        vm.prefs.micAsked = true
        if (ok) enableMonitoring() else vm.toast(R.string.msg_mic_denied)
    }

    MxCard(stringResource(R.string.st_audio)) {
        Text(stringResource(R.string.st_buffer), color = C.text2, style = MaterialTheme.typography.labelMedium)
        Segmented(listOf(0 to stringResource(R.string.st_buffer_auto), 1 to "1×", 2 to "2×", 3 to "3×", 4 to "4×"), bursts, Modifier.fillMaxWidth()) {
            bursts = it
            vm.prefs.bufferBursts = it
            vm.audio.start(vm.audio.inputOn)
        }
        Text(stringResource(R.string.st_buffer_desc), color = C.text2, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 4.dp))

        // sound for the phone's speaker or for headphones: automatic by what is connected, or fixed
        SectionTitle(stringResource(R.string.op_profile))
        val profile = vm.audio.outputProfile.collectAsState().value
        val active = vm.audio.activeProfile.collectAsState().value
        Segmented(listOf(studio.nigun.audio.OutputProfile.AUTO to stringResource(R.string.op_auto),
            studio.nigun.audio.OutputProfile.SPEAKER to stringResource(R.string.op_speaker),
            studio.nigun.audio.OutputProfile.HEADPHONES to stringResource(R.string.op_headphones)), profile, Modifier.fillMaxWidth().testTag("st.profile")) {
            vm.audio.setOutputProfile(it)
        }
        Text(stringResource(when (profile) {
            studio.nigun.audio.OutputProfile.AUTO -> R.string.op_auto_desc
            studio.nigun.audio.OutputProfile.SPEAKER -> R.string.op_speaker_desc
            studio.nigun.audio.OutputProfile.HEADPHONES -> R.string.op_headphones_desc
        }), color = C.text2, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 4.dp))
        InfoRow(stringResource(R.string.op_now), stringResource(if (active == studio.nigun.audio.OutputProfile.SPEAKER) R.string.op_speaker else R.string.op_headphones))

        SectionTitle(stringResource(R.string.st_stream))
        val ms = { frames: Int -> if (info.sampleRate > 0) String.format("%.1f ms", frames * 1000f / info.sampleRate) else "—" }
        InfoRow(stringResource(R.string.st_state), stringResource(if (info.running) R.string.st_running else R.string.st_stopped))
        InfoRow(stringResource(R.string.st_api), if (!info.running) "—" else if (info.aaudio) "AAudio" else "OpenSL ES")
        InfoRow(stringResource(R.string.st_mode), if (!info.running) "—" else stringResource(if (info.exclusive) R.string.st_exclusive else R.string.st_shared))
        InfoRow(stringResource(R.string.st_rate), if (info.sampleRate > 0) "${info.sampleRate} Hz" else "—")
        InfoRow(stringResource(R.string.st_burst), "${info.burst} (${ms(info.burst)})")
        InfoRow(stringResource(R.string.st_buffer_size), "${info.bufferFrames} (${ms(info.bufferFrames)})")
        InfoRow(stringResource(R.string.st_out_latency), if (info.latencyMs >= 0) String.format("%.1f ms", info.latencyMs) else stringResource(R.string.st_not_reported))
        if (info.inputOpen) InfoRow(stringResource(R.string.st_in_latency), if (info.inputLatencyMs >= 0) String.format("%.1f ms", info.inputLatencyMs) else stringResource(R.string.st_not_reported))
        run {
            val st = studio.nigun.audio.TouchLatency.stats()
            val total = studio.nigun.audio.TouchLatency.totalMs(info)
            val burstMs = if (info.sampleRate > 0) info.burst * 1000f / info.sampleRate else 0f
            val outMs = if (info.latencyMs >= 0f) info.latencyMs else if (info.sampleRate > 0) info.bufferFrames * 1000f / info.sampleRate else 0f
            InfoRow(stringResource(R.string.st_touch_latency), if (total < 0f) stringResource(R.string.st_touch_latency_none)
                else stringResource(R.string.st_touch_latency_value, total, st.medianMs, burstMs / 2f, outMs, st.n))
        }
        run {
            // round 6: the phone's own start (StartupTrace): process start -> first frame, song on screen, sound, recording mapped
            val t = studio.nigun.StartupTrace
            val f = { v: Long -> if (v >= 0) "$v ms" else "—" }
            InfoRow(stringResource(R.string.st_startup), f(t.fullyDrawnMs))
            Text(stringResource(R.string.st_startup_value, f(t.firstFrameMs), f(t.fullyDrawnMs), f(t.soundReadyMs), f(t.melodyReadyMs)),
                color = C.text2, style = MaterialTheme.typography.bodySmall)
            val steps = t.mainThreadSteps(4)
            if (steps.isNotEmpty()) Text(stringResource(R.string.st_startup_steps, steps.joinToString { "${it.name} ${"%.0f".format(it.ms)} ms" }),
                color = C.text2, style = MaterialTheme.typography.bodySmall)
        }
        InfoRow(stringResource(R.string.st_xruns), info.xruns.toString(), warn = info.xruns > 0)
        InfoRow(stringResource(R.string.st_cpu), String.format("%.0f%%", info.cpuLoad * 100), warn = info.cpuLoad > 0.8f)
        InfoRow(stringResource(R.string.st_cpu_peak), String.format("%.0f%%", info.cpuPeak * 100), warn = info.cpuPeak > 0.9f)
        if (info.running && info.aaudio) InfoRow(stringResource(R.string.st_mmap), stringResource(if (info.mmap) R.string.st_yes else R.string.st_no))
        InfoRow(stringResource(R.string.st_voices), info.voices.toString())
        InfoRow(stringResource(R.string.st_voices_stolen), info.voicesStolen.toString())
        InfoRow(stringResource(R.string.st_sample_mem), stringResource(R.string.st_sample_mem_value, info.samplePcmMb,
            if (info.sampleRamMb >= 0f) info.sampleRamMb else 0f, if (info.appRamMb >= 0f) info.appRamMb else 0f))
        Text(stringResource(R.string.st_load_desc), color = C.text2, style = MaterialTheme.typography.bodySmall)
        InfoRow(stringResource(R.string.st_output), info.outputName.ifEmpty { "—" })
        if (vm.audio.isBluetoothOutput()) Text(stringResource(R.string.bt_latency_warning, 200), color = C.warn, style = MaterialTheme.typography.bodySmall)

        SectionTitle(stringResource(R.string.st_input))
        ToggleRow(stringResource(R.string.st_monitoring), monitoring, sub = stringResource(R.string.st_monitoring_sub)) { on ->
            if (on) {
                if (ctx.granted(Manifest.permission.RECORD_AUDIO)) enableMonitoring() else micPerm.launch(Manifest.permission.RECORD_AUDIO)
            } else {
                vm.audio.setMonitoring(false)
                monitoring = false
                if (vm.ui.value.rec == RecState.IDLE) vm.audio.setInputEnabled(false)
            }
        }
        if (monitoring && !headphones) Text(stringResource(R.string.st_monitor_feedback), color = C.warn, style = MaterialTheme.typography.bodySmall)
        if (p != null) {
            ValueSlider(stringResource(R.string.st_monitor_level), p.master(MasterParam.MONITOR_GAIN), 0f, 2f, format = ::fmtPct,
                onStart = vm::beginGesture, onEnd = vm::endGesture) { vm.setMaster(MasterParam.MONITOR_GAIN, it) }
            ValueSlider(stringResource(R.string.st_input_gain), p.master(MasterParam.INPUT_GAIN_DB), -24f, 24f, format = { fmtDb(it) },
                onStart = vm::beginGesture, onEnd = vm::endGesture) { vm.setMaster(MasterParam.INPUT_GAIN_DB, if (kotlin.math.abs(it) < 0.4f) 0f else it) }
            ValueSlider(stringResource(R.string.st_metronome_volume), p.master(MasterParam.METRONOME_VOL), 0f, 1f, format = ::fmtPct,
                onStart = vm::beginGesture, onEnd = vm::endGesture) { vm.setMaster(MasterParam.METRONOME_VOL, it) }
        }
    }
}

@Composable
private fun InfoRow(label: String, value: String, warn: Boolean = false) {
    Row(Modifier.fillMaxWidth().padding(vertical = 3.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f), color = C.text2, style = MaterialTheme.typography.bodyMedium)
        Text(value, color = if (warn) C.warn else C.text, style = studio.nigun.ui.theme.NumberStyle.copy(fontSize = androidx.compose.ui.unit.TextUnit.Unspecified),
            maxLines = 2)
    }
}

// ------------------------------------------------------------------ background and battery
@Composable
private fun BackgroundCard(vm: StudioViewModel) {
    val ctx = LocalContext.current
    var keepRec by remember { mutableStateOf(vm.prefs.keepRecordingScreenOff) }
    var bgPlay by remember { mutableStateOf(vm.prefs.backgroundPlayback) }
    val pm = ctx.getSystemService(Context.POWER_SERVICE) as PowerManager
    var unrestricted by remember { mutableStateOf(pm.isIgnoringBatteryOptimizations(ctx.packageName)) }
    OnResume { unrestricted = pm.isIgnoringBatteryOptimizations(ctx.packageName) }

    MxCard(stringResource(R.string.st_background)) {
        ToggleRow(stringResource(R.string.st_keep_recording), keepRec, sub = stringResource(R.string.st_keep_recording_sub)) {
            keepRec = it; vm.prefs.keepRecordingScreenOff = it
        }
        ToggleRow(stringResource(R.string.st_bg_play), bgPlay, sub = stringResource(R.string.st_bg_play_sub)) {
            bgPlay = it; vm.prefs.backgroundPlayback = it
        }
        SectionTitle(stringResource(R.string.st_battery))
        Text(stringResource(if (unrestricted) R.string.st_battery_ok else R.string.st_battery_restricted),
            color = if (unrestricted) C.sage else C.warn, style = MaterialTheme.typography.bodyLarge)
        Text(stringResource(R.string.st_battery_oneui), color = C.text2, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(vertical = 4.dp))
        if (!unrestricted) StudioButton(Modifier.fillMaxWidth(), glyph = Glyph.GEAR, label = stringResource(R.string.st_battery_allow)) {
            val req = Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:" + ctx.packageName))
            runCatching { ctx.startActivity(req) }.onFailure {
                runCatching { ctx.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + ctx.packageName))) }
            }
        }
        StudioButton(Modifier.fillMaxWidth().padding(top = 6.dp), label = stringResource(R.string.st_open_app_settings)) {
            runCatching { ctx.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + ctx.packageName))) }
        }
    }
}

// ------------------------------------------------------------------ haptics
@Composable
private fun HapticsCard(vm: StudioViewModel) {
    val ctx = LocalContext.current
    var on by remember { mutableStateOf(vm.prefs.haptics) }
    var strength by remember { mutableFloatStateOf(vm.prefs.hapticStrength) }
    val vibrator = remember {
        if (Build.VERSION.SDK_INT >= 31) (ctx.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as VibratorManager).defaultVibrator
        else @Suppress("DEPRECATION") (ctx.getSystemService(Context.VIBRATOR_SERVICE) as Vibrator)
    }
    fun buzz() {
        if (!on || !vibrator.hasVibrator()) return
        val amp = if (vibrator.hasAmplitudeControl()) (strength * 255).toInt().coerceIn(1, 255) else VibrationEffect.DEFAULT_AMPLITUDE
        vibrator.vibrate(VibrationEffect.createOneShot(18, amp))
    }
    MxCard(stringResource(R.string.st_haptics)) {
        if (!vibrator.hasVibrator()) Text(stringResource(R.string.st_no_vibrator), color = C.text2, style = MaterialTheme.typography.bodySmall)
        ToggleRow(stringResource(R.string.st_haptics_on), on, sub = stringResource(R.string.st_haptics_sub)) { on = it; vm.prefs.haptics = it }
        if (on) {
            ValueSlider(stringResource(R.string.strength), strength, 0.05f, 1f, format = ::fmtPct, onEnd = { vm.prefs.hapticStrength = strength; buzz() }) {
                strength = it
            }
            StudioButton(label = stringResource(R.string.st_haptics_test)) { buzz() }
        }
    }
}

// ------------------------------------------------------------------ touch velocity
@Composable
private fun TouchCard(vm: StudioViewModel) {
    var curve by remember { mutableIntStateOf(vm.prefs.touchCurve) }
    MxCard(stringResource(R.string.st_touch)) {
        Text(stringResource(R.string.st_touch_sub), color = C.text2, style = MaterialTheme.typography.bodySmall)
        Segmented(listOf("0" to stringResource(R.string.st_touch_soft), "1" to stringResource(R.string.st_touch_normal),
            "2" to stringResource(R.string.st_touch_hard)), curve.toString(), Modifier.testTag("touchCurve")) {
            curve = it.toInt(); vm.prefs.touchCurve = curve
            studio.nigun.ui.instruments.TouchCurve.mode = curve
        }
    }
}

// ------------------------------------------------------------------ MIDI
@Composable
private fun MidiCard(vm: StudioViewModel) {
    val ctx = LocalContext.current
    val midi = vm.midi
    val devices by midi.devices.collectAsState()
    val notes by midi.notesReceived.collectAsState()
    val scanning by midi.scanning.collectAsState()
    val found by midi.found.collectAsState()
    var btMessage by remember { mutableStateOf<Int?>(null) }

    fun scan() {
        btMessage = when {
            !midi.bluetoothAvailable -> R.string.st_bt_unavailable
            !midi.bluetoothOn -> R.string.st_bt_off
            !midi.startScan() -> R.string.st_bt_scan_failed
            else -> null
        }
    }
    val btPerm = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { res ->
        if (res.values.all { it }) scan() else btMessage = R.string.st_bt_denied
    }

    MxCard(stringResource(R.string.st_midi)) {
        if (!midi.supported) {
            Text(stringResource(R.string.st_midi_unsupported), color = C.text2, style = MaterialTheme.typography.bodyMedium)
            return@MxCard
        }
        Text(stringResource(R.string.st_midi_desc), color = C.text2, style = MaterialTheme.typography.bodySmall)
        SectionTitle(stringResource(R.string.st_midi_devices))
        if (devices.isEmpty()) Text(stringResource(R.string.st_midi_none), color = C.text2, style = MaterialTheme.typography.bodyMedium)
        devices.forEach { d ->
            Row(Modifier.fillMaxWidth().heightIn(min = 52.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(d.name, color = C.text, style = MaterialTheme.typography.bodyLarge, maxLines = 2)
                    val tr = stringResource(when (d.transport) { MidiInput.Transport.USB -> R.string.st_usb; MidiInput.Transport.BLUETOOTH -> R.string.st_bluetooth; else -> R.string.st_virtual })
                    val st = stringResource(when (d.status) { MidiInput.Status.CONNECTED -> R.string.st_connected; MidiInput.Status.CONNECTING -> R.string.st_connecting; else -> R.string.st_failed })
                    Text("$tr · $st", color = when (d.status) { MidiInput.Status.CONNECTED -> C.sage; MidiInput.Status.FAILED -> C.record; else -> C.text2 },
                        style = MaterialTheme.typography.bodySmall)
                }
                if (d.transport == MidiInput.Transport.BLUETOOTH) StudioButton(label = stringResource(R.string.st_disconnect)) { midi.disconnect(d.key) }
            }
        }
        if (devices.any { it.status == MidiInput.Status.CONNECTED })
            Text(stringResource(R.string.st_midi_notes, notes), color = C.text2, style = MaterialTheme.typography.bodySmall)

        SectionTitle(stringResource(R.string.st_bt_midi))
        StudioButton(Modifier.fillMaxWidth(), label = stringResource(if (scanning) R.string.st_bt_stop else R.string.st_bt_scan), active = scanning) {
            if (scanning) midi.stopScan()
            else {
                val perms = midi.scanPermissions()
                if (perms.all { ctx.granted(it) }) scan() else btPerm.launch(perms)
            }
        }
        if (scanning) Text(stringResource(R.string.st_bt_scanning), color = C.text2, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 4.dp))
        btMessage?.let { m ->
            Text(stringResource(m), color = C.warn, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 4.dp))
            if (m == R.string.st_bt_off) StudioButton(Modifier.padding(top = 4.dp), label = stringResource(R.string.st_bt_settings)) {
                runCatching { ctx.startActivity(Intent(Settings.ACTION_BLUETOOTH_SETTINGS)) }
            }
        }
        found.forEach { f ->
            Row(Modifier.fillMaxWidth().heightIn(min = 52.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(f.name, color = C.text, style = MaterialTheme.typography.bodyLarge)
                    Text(f.address, color = C.text2, style = MaterialTheme.typography.bodySmall)
                }
                StudioButton(label = stringResource(R.string.st_connect), active = true) { midi.connectBluetooth(f.address) }
            }
        }
        if (!scanning && found.isEmpty() && btMessage == null)
            Text(stringResource(R.string.st_bt_hint), color = C.text2, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 4.dp))
    }
}
