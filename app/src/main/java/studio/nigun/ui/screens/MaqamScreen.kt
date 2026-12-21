package studio.nigun.ui.screens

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
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import studio.nigun.R
import studio.nigun.StudioViewModel
import studio.nigun.applyTuningPreset
import studio.nigun.deleteTuningPreset
import studio.nigun.model.*
import studio.nigun.previewMaqamPhrase
import studio.nigun.previewMaqamScale
import studio.nigun.resetMaqamOffsets
import studio.nigun.saveTuningPreset
import studio.nigun.setDegreeOffset
import studio.nigun.setSchool
import studio.nigun.switchMaqam
import studio.nigun.tuningPresets
import studio.nigun.ui.components.*
import studio.nigun.ui.theme.C
import studio.nigun.ui.theme.NumberStyle

/** Which maqam the Maqam screen shows when it opens (set by search and the Tuning screen); null = the song's. */
object MaqamFocus {
    var id by mutableStateOf<String?>(null)
}

/** Display name of a maqam: Hebrew or English with the Arabic in brackets. */
fun maqamTitle(m: MaqamInfo, hebrew: Boolean) = studio.nigun.ui.theme.Names.maqam(m, hebrew)

/**
 * One maqam, to learn it by playing: its degrees on a keyboard and on an oud neck (by cents), the two
 * ajnas, the ghammaz and the notes to rest on or pass over, the sayr in a sentence, a button for the scale
 * (up in the ascending form, down in the descending one) and for each characteristic phrase, the tuning
 * school, fine tuning by ear with saved tunings, and the maqamat it moves to.
 */
@Composable
fun MaqamScreen(vm: StudioViewModel) {
    val project by vm.project.collectAsState()
    val ui by vm.ui.collectAsState()
    val previewing by vm.scalePreview.collectAsState()
    val p = project ?: return
    val he = ui.hebrew
    var query by remember { mutableStateOf("") }
    val m = MaqamFocus.id?.let { Maqamat.byId(it) } ?: p.maqam ?: Maqamat.byId("rast")!!
    val inSong = p.scale == m.scale
    val root = if (inSong) p.keyRoot else m.tonic
    val schoolProject = if (inSong) p else p.copy(scale = m.scale, keyRoot = root, customCents = null)
    val tuning = schoolProject.tuning()
    DisposableEffect(Unit) { onDispose { if (vm.scalePreview.value) vm.previewNotes(null) } }

    Column(Modifier.fillMaxSize().testTag("maqam.screen")) {
        ScreenHeader(vm, stringResource(R.string.mq_title))
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 14.dp)) {
            // search in three scripts
            Row(Modifier.fillMaxWidth().height(48.dp).clip(studio.nigun.ui.theme.Shapes.medium).background(C.surface2).padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                BasicTextField(query, { query = it }, Modifier.weight(1f).testTag("maqam.search"), singleLine = true,
                    textStyle = MaterialTheme.typography.bodyLarge.copy(color = C.text), cursorBrush = SolidColor(C.brass),
                    decorationBox = { inner -> if (query.isEmpty()) Text(stringResource(R.string.mq_search_hint), color = C.text2); inner() })
            }
            if (query.isNotBlank()) {
                val hits = MaqamSearch.search(query)
                if (hits.isEmpty()) Text(stringResource(R.string.mq_none), color = C.text2, modifier = Modifier.padding(6.dp))
                Row(Modifier.horizontalScroll(rememberScrollState()).padding(vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    hits.take(12).forEach { h -> StudioButton(Modifier.testTag("maqam.hit.${h.id}"), label = maqamTitle(h, he)) { MaqamFocus.id = h.id; query = "" } }
                }
            }
            Spacer(Modifier.height(8.dp))
            // name, family, ajnas
            Column(Modifier.fillMaxWidth().clip(studio.nigun.ui.theme.Shapes.large).background(C.panel).border(1.dp, C.rim, studio.nigun.ui.theme.Shapes.large).padding(14.dp)) {
                Text(if (he) m.nameHe else m.nameEn, style = MaterialTheme.typography.headlineSmall, color = C.text, modifier = Modifier.testTag("maqam.name"))
                Text(m.nameAr + studio.nigun.ui.theme.Names.SEP + (if (he) m.nameEn else m.nameHe), style = MaterialTheme.typography.titleMedium, color = C.brass)
                val lower = Maqamat.jinsById(m.lowerJins)!!; val upper = Maqamat.jinsById(m.upperJins)!!
                val regions = Maqamat.regions(m)
                @Composable fun jinsLine(j: JinsSpec, at: Int) = stringResource(R.string.mq_on, studio.nigun.ui.theme.Names.withArabic(if (he) j.nameHe else j.nameEn, j.nameAr),
                    NOTE_NAMES_SHARP[Math.floorMod(root + m.ascending[at].semi, 12)] + centsMark(tuning[Math.floorMod(root + m.ascending[at].semi, 12)]))
                Text(stringResource(R.string.mq_lower) + ": " + jinsLine(lower, regions[0].fromDegree) + "   " + stringResource(R.string.mq_upper) + ": " + jinsLine(upper, regions[1].fromDegree),
                    color = C.text2, style = MaterialTheme.typography.bodyMedium)
                if (m.descending != null) Pill(stringResource(R.string.mq_descends), C.copper, Modifier.padding(top = 4.dp))
                Spacer(Modifier.height(8.dp))
                if (inSong) Pill(stringResource(R.string.mq_in_song), C.sage)
                else StudioButton(Modifier.testTag("maqam.use"), label = stringResource(R.string.mq_use), active = true) { vm.switchMaqam(m, m.tonic) }
            }
            SectionTitle(stringResource(R.string.mq_keyboard))
            MaqamKeyboard(m, root, tuning)
            Legend()
            SectionTitle(stringResource(R.string.mq_neck))
            OudNeck(m, root, tuning, stringResource(R.string.mq_neck_up), stringResource(R.string.mq_neck_down))
            SectionTitle(stringResource(R.string.mq_sayr))
            Text(if (he) m.sayrHe else m.sayrEn, color = C.text, style = MaterialTheme.typography.bodyLarge)
            Spacer(Modifier.height(10.dp))
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                StudioButton(Modifier.testTag("maqam.play.scale"), glyph = Glyph.PLAY, label = stringResource(R.string.mq_play_scale), active = true, activeColor = C.sage) { vm.previewMaqamScale(m) }
                m.phrases.forEachIndexed { i, ph ->
                    StudioButton(Modifier.testTag("maqam.play.phrase.$i"), glyph = Glyph.PLAY,
                        label = (if (he) ph.he else ph.en).ifEmpty { stringResource(R.string.mq_play_phrase, i + 1) }) { vm.previewMaqamPhrase(i, m) }
                }
                if (previewing) StudioButton(glyph = Glyph.STOP, label = stringResource(R.string.mq_stop)) { vm.previewNotes(null) }
            }
            SectionTitle(stringResource(R.string.mq_school))
            Text(stringResource(R.string.mq_school_hint), color = C.text2, style = MaterialTheme.typography.bodySmall)
            Spacer(Modifier.height(4.dp))
            Segmented(TuningSchool.entries.map { it to (if (he) it.he else it.en) }, p.school, Modifier.fillMaxWidth().testTag("maqam.school")) { vm.setSchool(it) }
            if (inSong) FineTune(vm, p, m, he)
            SectionTitle(stringResource(R.string.mq_modulations))
            FlowRowCompat(m.modulations.size, minCell = 150.dp) { i ->
                val (t, r) = Maqamat.modulationTargets(m, root)[i]
                StudioButton(Modifier.fillMaxWidth().padding(2.dp).testTag("maqam.mod.${t.id}"), label = maqamTitle(t, he) + " · " + NOTE_NAMES_SHARP[r]) {
                    MaqamFocus.id = t.id; vm.switchMaqam(t, r)
                }
            }
            SectionTitle(stringResource(R.string.mq_source))
            Text(m.source, color = C.text2, style = MaterialTheme.typography.bodySmall)
            Spacer(Modifier.height(24.dp))
        }
    }
}

@Composable
private fun FineTune(vm: StudioViewModel, p: Project, m: MaqamInfo, he: Boolean) {
    SectionTitle(stringResource(R.string.mq_fine))
    Text(stringResource(R.string.mq_fine_hint), color = C.text2, style = MaterialTheme.typography.bodySmall)
    val offsets = p.maqamOffsets[m.id] ?: List(12) { 0f }
    val tuning = p.tuning()
    val semis = (m.ascending.map { it.semi } + (m.descending?.map { it.semi } ?: emptyList())).distinct()
    semis.forEach { semi ->
        val pc = Math.floorMod(p.keyRoot + semi, 12)
        val d = m.ascending.indexOfFirst { it.semi == semi }
        val name = NOTE_NAMES_SHARP[pc] + centsMark(tuning[pc])
        // cents above the tonic as it sounds now (school + the player's offsets)
        val above = semi * 100f + tuning[pc] - tuning[Math.floorMod(p.keyRoot, 12)]
        ValueSlider("${if (d >= 0) d + 1 else "↓"} · $name\n${String.format("%.1f¢", above)}",
            offsets[semi], -50f, 50f, Modifier.testTag("maqam.fine.$semi"),
            format = { String.format("%+.0f¢", it) }, onStart = vm::beginGesture, onEnd = vm::endGesture) { v ->
            vm.setDegreeOffset(semi, if (kotlin.math.abs(v) < 2f) 0f else Math.round(v).toFloat())
        }
    }
    var name by remember { mutableStateOf("") }
    var presets by remember { mutableStateOf(vm.tuningPresets()) }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Row(Modifier.weight(1f).height(48.dp).clip(studio.nigun.ui.theme.Shapes.medium).background(C.surface2).padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            BasicTextField(name, { name = it }, Modifier.weight(1f).testTag("maqam.preset.name"), singleLine = true,
                textStyle = MaterialTheme.typography.bodyLarge.copy(color = C.text), cursorBrush = SolidColor(C.brass),
                decorationBox = { inner -> if (name.isEmpty()) Text(stringResource(R.string.mq_preset_hint), color = C.text2); inner() })
        }
        Spacer(Modifier.width(6.dp))
        StudioButton(Modifier.testTag("maqam.preset.save"), label = stringResource(R.string.mq_save_as)) { vm.saveTuningPreset(name); presets = vm.tuningPresets(); name = "" }
    }
    if (p.maqamOffsets[m.id] != null) StudioButton(Modifier.padding(top = 6.dp), label = stringResource(R.string.mq_reset)) { vm.resetMaqamOffsets() }
    if (presets.isNotEmpty()) {
        SectionTitle(stringResource(R.string.mq_my_tunings))
        presets.forEach { pr ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                StudioButton(Modifier.weight(1f), label = pr.name + " · " + (Maqamat.byId(pr.maqam)?.let { maqamTitle(it, he) } ?: pr.maqam) + " · " + (if (he) pr.school.he else pr.school.en)) {
                    vm.applyTuningPreset(pr)
                }
                StudioButton(glyph = Glyph.CLOSE, description = stringResource(R.string.close)) { vm.deleteTuningPreset(pr); presets = vm.tuningPresets() }
            }
        }
    }
}

@Composable
private fun Legend() {
    Row(Modifier.padding(top = 4.dp).horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
        Pill(stringResource(R.string.mq_lower), C.brass); Pill(stringResource(R.string.mq_upper), C.sage)
        Pill("◎ " + stringResource(R.string.mq_ghammaz), C.copper); Pill("● " + stringResource(R.string.mq_emphasis), C.text); Pill("○ " + stringResource(R.string.mq_passing), C.text2)
    }
}

/** Which jins a degree belongs to: 0 = lower (up to the lower jins' last note), 1 = upper. */
private fun jinsOf(m: MaqamInfo, degree: Int): Int = if (degree <= Maqamat.regions(m)[0].toDegree) 0 else 1

/** One octave of keys from the tonic; the maqam's keys coloured by jins, with their tuned names. */
@Composable
private fun MaqamKeyboard(m: MaqamInfo, root: Int, tuning: FloatArray) {
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        Canvas(Modifier.fillMaxWidth().height(120.dp).semantics { contentDescription = "maqam keyboard" }.testTag("maqam.keyboard")) {
            val keys = 13
            val w = size.width / keys
            val paint = android.graphics.Paint().apply { isAntiAlias = true; textSize = 11.sp.toPx(); textAlign = android.graphics.Paint.Align.CENTER; color = (C.text.value shr 32).toInt() }
            for (k in 0 until keys) {
                val pc = Math.floorMod(root + k, 12)
                val black = pc in setOf(1, 3, 6, 8, 10)
                val x = k * w
                val top = if (black) 0f else 18f
                val d = m.ascending.indexOfFirst { Math.floorMod(it.semi, 12) == k % 12 }
                val dd = m.descending?.indexOfFirst { Math.floorMod(it.semi, 12) == k % 12 } ?: -1
                val col = when {
                    d >= 0 -> if (jinsOf(m, if (k == 12) m.ascending.size else d) == 0) C.brass else C.sage
                    dd >= 0 -> C.copper.copy(alpha = 0.6f)
                    black -> Color(0xFF222222)
                    else -> Color(0xFFEDE6D6)
                }
                drawRoundRect(col, Offset(x + 2f, top), Size(w - 4f, size.height - top - 26f), CornerRadius(8f))
                val deg = if (d >= 0) m.ascending[d] else null
                val cy = size.height - 44f
                if (deg != null || k == 12) {
                    val isG = deg?.ghammaz == true
                    if (isG) drawCircle(C.copper, w * 0.28f, Offset(x + w / 2, cy), style = Stroke(4f))
                    if (deg?.emphasis == true || k == 0 || k == 12) drawCircle(C.text, 6f, Offset(x + w / 2, cy))
                    else if (deg?.passing == true) drawCircle(C.text2, 6f, Offset(x + w / 2, cy), style = Stroke(2f))
                }
                if (d >= 0 || dd >= 0 || k == 12) drawContext.canvas.nativeCanvas.drawText(NOTE_NAMES_SHARP[pc] + centsMark(tuning[pc]), x + w / 2, size.height - 6f, paint)
            }
        }
    }
}

/**
 * A fretless oud string from the tonic to the octave: each degree sits where the finger stops it, by its
 * cents (string length 1 - 2^(-c/1200)); ascending marks above the string, descending below where they differ.
 */
@Composable
private fun OudNeck(m: MaqamInfo, root: Int, tuning: FloatArray, upLabel: String, downLabel: String) {
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        Canvas(Modifier.fillMaxWidth().height(96.dp).semantics { contentDescription = "oud neck" }.testTag("maqam.neck")) {
            val w = size.width; val y = size.height / 2
            fun xOf(cents: Float) = 16f + (w - 32f) * ((1 - Math.pow(2.0, -cents / 1200.0)) / 0.5).toFloat()
            drawRoundRect(Color(0xFF3A2414), Offset(0f, y - 22f), Size(w, 44f), CornerRadius(10f))
            drawLine(Color(0xFFD8CFB8), Offset(8f, y), Offset(w - 8f, y), 3f)
            val paint = android.graphics.Paint().apply { isAntiAlias = true; textSize = 10.sp.toPx(); textAlign = android.graphics.Paint.Align.CENTER; color = (C.text.value shr 32).toInt() }
            val t0 = tuning[Math.floorMod(root, 12)]
            fun centsOf(semi: Int) = semi * 100f + tuning[Math.floorMod(root + semi, 12)] - t0
            m.ascending.forEachIndexed { i, d ->
                val x = xOf(centsOf(d.semi))
                drawCircle(if (jinsOf(m, i) == 0) C.brass else C.sage, if (d.emphasis) 10f else 7f, Offset(x, y - 8f))
                drawContext.canvas.nativeCanvas.drawText(NOTE_NAMES_SHARP[Math.floorMod(root + d.semi, 12)] + centsMark(tuning[Math.floorMod(root + d.semi, 12)]), x, y - 26f, paint)
            }
            drawCircle(C.brass, 10f, Offset(xOf(1200f), y - 8f))
            m.descending?.forEach { d ->
                if (m.ascending.any { it.semi == d.semi }) return@forEach
                val x = xOf(centsOf(d.semi))
                drawCircle(C.copper, 7f, Offset(x, y + 8f))
                drawContext.canvas.nativeCanvas.drawText(NOTE_NAMES_SHARP[Math.floorMod(root + d.semi, 12)] + " " + downLabel, x, y + 36f, paint)
            }
        }
    }
}
