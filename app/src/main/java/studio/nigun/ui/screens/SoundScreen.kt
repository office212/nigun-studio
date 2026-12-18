package studio.nigun.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import studio.nigun.R
import studio.nigun.StudioViewModel
import studio.nigun.audio.TrackParam
import studio.nigun.audio.TrackParam.*
import studio.nigun.instruments.Family
import studio.nigun.instruments.Kind
import studio.nigun.instruments.Preset
import studio.nigun.instruments.Presets
import studio.nigun.model.Track
import studio.nigun.ui.components.*
import studio.nigun.ui.theme.C

@Composable
fun familyName(f: Family): String {
    val ctx = LocalContext.current
    return stringResource(ctx.resources.getIdentifier("fam_${f.name}", "string", ctx.packageName))
}

/** Preset browser: families as tabs, presets as a list. Auditions the preset on the selected track's slot is not done (no hidden sounds): picking applies it. */
@Composable
fun PresetPickerDialog(vm: StudioViewModel, onDismiss: () -> Unit, onPick: (Preset) -> Unit) {
    val ui by vm.ui.collectAsState()
    var fam by remember { mutableStateOf(Family.PIANO) }
    AlertDialog(
        onDismissRequest = onDismiss, containerColor = C.surface2,
        title = { Text(stringResource(R.string.presets), color = C.text) },
        text = {
            Column {
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    Family.entries.forEach { f -> StudioButton(label = familyName(f), active = f == fam) { fam = f } }
                }
                Spacer(Modifier.height(8.dp))
                LazyColumn(Modifier.heightIn(max = 420.dp)) {
                    items(Presets.family(fam), key = { it.id }) { pr ->
                        Text(pr.name(ui.hebrew), Modifier.fillMaxWidth().heightIn(min = 52.dp).clickable { onPick(pr) }.padding(horizontal = 8.dp, vertical = 14.dp),
                            color = C.text, style = MaterialTheme.typography.bodyLarge)
                    }
                }
            }
        },
        confirmButton = { TextButton(onDismiss) { Text(stringResource(R.string.cancel), color = C.brass) } },
    )
}

private data class K(val p: TrackParam, val label: String, val log: Boolean = false, val fmt: (Float) -> String = { String.format("%.2f", it) })

@Composable
fun SoundScreen(vm: StudioViewModel) {
    val project by vm.project.collectAsState()
    val ui by vm.ui.collectAsState()
    val t = project?.track(ui.selectedTrackId) ?: project?.tracks?.firstOrNull()
    var picker by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxSize()) {
        ScreenHeader(vm, stringResource(R.string.sound) + (t?.let { " · ${it.name}" } ?: ""))
        if (t == null) return
        val kind = t.param(KIND).toInt()
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(Presets.byId(t.presetId)?.name(ui.hebrew) ?: "—", Modifier.weight(1f), color = C.brass, style = MaterialTheme.typography.titleMedium)
                StudioButton(label = stringResource(R.string.presets)) { picker = true }
            }
            val hz: (Float) -> String = { if (it >= 1000) String.format("%.1fk", it / 1000) else String.format("%.0f", it) }
            val sec: (Float) -> String = { if (it < 1) String.format("%.0f ms", it * 1000) else String.format("%.2f s", it) }
            val pct: (Float) -> String = { String.format("%.0f%%", it * 100) }
            val waves = listOf("sin", "saw", "sqr", "tri", "noise")
            when (kind) {
                Kind.PIANO -> Group(vm, t, stringResource(R.string.character), listOf(K(K1, stringResource(R.string.snd_hardness), fmt = pct), K(K2, stringResource(R.string.snd_decay), fmt = pct), K(K3, stringResource(R.string.snd_inharmonicity), fmt = pct),
                    K(K4, stringResource(R.string.snd_string_detune), fmt = pct), K(K5, stringResource(R.string.snd_hammer), fmt = pct), K(K6, stringResource(R.string.snd_stereo_width), fmt = pct), K(K7, stringResource(R.string.snd_damper_release), fmt = pct), K(CUTOFF, stringResource(R.string.snd_tone), true, hz)))
                Kind.FM -> Group(vm, t, stringResource(R.string.character), listOf(K(K1, stringResource(R.string.snd_ratio), fmt = { ratioLabel(it) }), K(K2, stringResource(R.string.snd_index), fmt = { String.format("%.1f", it * 12) }),
                    K(K3, stringResource(R.string.snd_mod_decay), fmt = pct), K(K4, stringResource(R.string.snd_feedback), fmt = pct), K(K5, stringResource(R.string.snd_tine), fmt = pct), K(K6, stringResource(R.string.snd_tine_decay), fmt = pct), K(K7, stringResource(R.string.snd_mod_sustain), fmt = pct), K(K8, stringResource(R.string.snd_vel_to_bright), fmt = pct)))
                Kind.PLUCK -> Group(vm, t, stringResource(R.string.character), listOf(K(K1, stringResource(R.string.snd_brightness), fmt = pct), K(K2, stringResource(R.string.snd_damping), fmt = pct), K(K3, stringResource(R.string.snd_pick_position), fmt = pct),
                    K(K4, stringResource(R.string.snd_sustain), fmt = pct), K(K5, stringResource(R.string.snd_body), fmt = pct), K(AMP_R, stringResource(R.string.snd_mute_time), fmt = sec)))
                Kind.ORGAN -> Group(vm, t, stringResource(R.string.drawbars), listOf("16'", "5⅓'", "8'", "4'", "2⅔'", "2'", "1⅗'", "1⅓'", "1'").mapIndexed { i, l ->
                    K(TrackParam.valueOf("K${i + 1}"), l, fmt = { String.format("%.0f", it * 8) }) } + listOf(K(OSC2_LEVEL, stringResource(R.string.snd_percussion), fmt = pct), K(NOISE_LEVEL, stringResource(R.string.snd_key_click), fmt = pct)))
                Kind.DRUMS -> Group(vm, t, stringResource(R.string.character), listOf(K(K1, stringResource(R.string.snd_kit), fmt = { listOf("Acoustic", "808", "909", "Lo-fi", "World")[(it * 4 + 0.5f).toInt().coerceIn(0, 4)] }),
                    K(K2, stringResource(R.string.snd_tune), fmt = { String.format("%+.0f st", (it - 0.5f) * 24) }), K(K3, stringResource(R.string.snd_decay), fmt = pct), K(K4, stringResource(R.string.snd_tone), fmt = pct)))
                Kind.SAMPLER -> Group(vm, t, stringResource(R.string.character), listOf(K(K1, stringResource(R.string.snd_start), fmt = pct), K(K2, stringResource(R.string.snd_end), fmt = pct),
                    K(K3, stringResource(R.string.snd_root), fmt = { studio.nigun.model.noteName(24 + Math.round(it * 72)) })))
                Kind.FORMANT -> Group(vm, t, stringResource(R.string.character), listOf(K(K1, stringResource(R.string.snd_vowel_atou), fmt = { listOf("A", "E", "I", "O", "U")[(it * 4 + 0.5f).toInt().coerceIn(0, 4)] }),
                    K(K2, stringResource(R.string.snd_breath), fmt = pct), K(K3, stringResource(R.string.snd_formant_shift), fmt = pct)))
            }
            if (kind == Kind.ANALOG || kind == Kind.FORMANT) {
                Group(vm, t, stringResource(R.string.oscillators), listOf(K(OSC1_WAVE, stringResource(R.string.snd_osc_1), fmt = { waves[it.toInt().coerceIn(0, 4)] }), K(OSC1_OCT, stringResource(R.string.snd_octave), fmt = { String.format("%+.0f", it) }),
                    K(OSC1_LEVEL, stringResource(R.string.snd_level_1), fmt = pct), K(OSC2_WAVE, stringResource(R.string.snd_osc_2), fmt = { waves[it.toInt().coerceIn(0, 4)] }), K(OSC2_SEMI, stringResource(R.string.snd_semitones), fmt = { String.format("%+.0f", it) }),
                    K(OSC2_DETUNE, stringResource(R.string.snd_detune), fmt = { String.format("%+.0f c", it) }), K(OSC2_LEVEL, stringResource(R.string.snd_level_2), fmt = pct), K(SUB_LEVEL, stringResource(R.string.snd_sub), fmt = pct), K(NOISE_LEVEL, stringResource(R.string.snd_noise), fmt = pct),
                    K(PULSE_WIDTH, stringResource(R.string.snd_pulse_width), fmt = pct), K(UNISON, stringResource(R.string.snd_unison), fmt = { it.toInt().toString() }), K(UNISON_DETUNE, stringResource(R.string.snd_spread_c), fmt = { String.format("%.0f", it) }),
                    K(UNISON_SPREAD, stringResource(R.string.snd_stereo), fmt = pct)))
            }
            if (kind != Kind.DRUMS) {
                Group(vm, t, stringResource(R.string.filter), listOf(K(FILTER_TYPE, stringResource(R.string.snd_type), fmt = { listOf("LP", "HP", "BP")[it.toInt().coerceIn(0, 2)] }), K(CUTOFF, stringResource(R.string.snd_cutoff), true, hz),
                    K(RESONANCE, stringResource(R.string.snd_resonance), fmt = pct), K(FILTER_ENV, stringResource(R.string.snd_env_amount), fmt = { String.format("%+.1f oct", it) }), K(KEY_TRACK, stringResource(R.string.snd_key_track), fmt = pct), K(FILTER_DRIVE, stringResource(R.string.snd_drive), fmt = pct)))
                if (kind != Kind.PIANO && kind != Kind.PLUCK)
                    Group(vm, t, stringResource(R.string.amp_env), listOf(K(AMP_A, stringResource(R.string.snd_attack), true, sec), K(AMP_D, stringResource(R.string.snd_decay), true, sec), K(AMP_S, stringResource(R.string.snd_sustain), fmt = pct), K(AMP_R, stringResource(R.string.snd_release), true, sec)))
                Group(vm, t, stringResource(R.string.filter_env), listOf(K(FLT_A, stringResource(R.string.snd_attack), true, sec), K(FLT_D, stringResource(R.string.snd_decay), true, sec), K(FLT_S, stringResource(R.string.snd_sustain), fmt = pct), K(FLT_R, stringResource(R.string.snd_release), true, sec)))
                Group(vm, t, stringResource(R.string.lfo), listOf(K(LFO_RATE, stringResource(R.string.snd_rate), true, { String.format("%.2f Hz", it) }), K(LFO_SHAPE, stringResource(R.string.snd_shape), fmt = { listOf("sin", "tri", "sqr", "S&H")[it.toInt().coerceIn(0, 3)] }),
                    K(LFO_DELAY, stringResource(R.string.snd_delay), fmt = sec), K(LFO_PITCH, stringResource(R.string.snd_to_pitch_c), fmt = { String.format("%.0f", it) }), K(LFO_CUTOFF, stringResource(R.string.snd_to_filter), fmt = { String.format("%.1f oct", it) }), K(LFO_AMP, stringResource(R.string.snd_to_volume), fmt = pct)))
                Group(vm, t, stringResource(R.string.voice), listOf(K(GLIDE, stringResource(R.string.snd_glide), fmt = sec), K(MONO, stringResource(R.string.snd_mono), fmt = { if (it > 0.5f) "on" else "off" }), K(VEL_SENS, stringResource(R.string.snd_velocity), fmt = pct),
                    K(GAIN, stringResource(R.string.snd_gain), fmt = { String.format("%+.1f dB", it) })))
            } else {
                Group(vm, t, stringResource(R.string.voice), listOf(K(VEL_SENS, stringResource(R.string.snd_velocity), fmt = pct), K(GAIN, stringResource(R.string.snd_gain), fmt = { String.format("%+.1f dB", it) })))
            }
            Spacer(Modifier.height(24.dp))
        }
    }
    if (picker && t != null) PresetPickerDialog(vm, { picker = false }) { vm.setPreset(t.id, it); picker = false }
}

private val fmRatios = floatArrayOf(0.5f, 1f, 1.5f, 2f, 2.5f, 3f, 3.5f, 4f, 5f, 6f, 7f, 8f, 9f, 11f, 14f, 16f)
private fun ratioLabel(k: Float) = String.format("%.1f", fmRatios[(k * 15.99f).toInt().coerceIn(0, 15)])

@Composable
private fun Group(vm: StudioViewModel, t: Track, title: String, knobs: List<K>) {
    SectionTitle(title)
    FlowRowCompat(knobs.size) { i ->
        val k = knobs[i]
        val discrete = k.p in setOf(OSC1_WAVE, OSC2_WAVE, OSC1_OCT, OSC2_SEMI, UNISON, FILTER_TYPE, LFO_SHAPE, MONO)
        Knob(k.label, t.param(k.p), k.p.min, k.p.max, k.p.def, log = k.log, format = k.fmt,
            onStart = vm::beginGesture, onEnd = vm::endGesture) { v -> vm.setParam(t.id, k.p, if (discrete) Math.round(v).toFloat() else v) }
    }
}

/** Simple wrapping grid of fixed-size cells (works on every Compose version). */
@Composable
fun FlowRowCompat(count: Int, minCell: androidx.compose.ui.unit.Dp = 84.dp, cell: @Composable (Int) -> Unit) {
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val perRow = (maxWidth / minCell).toInt().coerceAtLeast(1)
        Column {
            for (r in 0 until (count + perRow - 1) / perRow) {
                Row(Modifier.fillMaxWidth()) {
                    for (c in 0 until perRow) {
                        val i = r * perRow + c
                        Box(Modifier.weight(1f), contentAlignment = Alignment.TopCenter) { if (i < count) cell(i) }
                    }
                }
                Spacer(Modifier.height(6.dp))
            }
        }
    }
}
