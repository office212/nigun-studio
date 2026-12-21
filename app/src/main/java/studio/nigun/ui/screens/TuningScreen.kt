package studio.nigun.ui.screens

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import studio.nigun.R
import studio.nigun.model.withDescent
import studio.nigun.StudioViewModel
import studio.nigun.resetMaqamOffsets
import studio.nigun.setMandal
import studio.nigun.model.*
import studio.nigun.ui.components.*
import studio.nigun.ui.scaleName
import studio.nigun.ui.theme.C
import studio.nigun.ui.theme.NumberStyle

/** Names of a scale's degrees on a tonic, with quarter-tone marks: "D E½♭ F G A B♭ C". */
fun degreeNames(scale: ScaleType, root: Int, cents: FloatArray): List<String> = scale.intervals.map { iv ->
    val pc = Math.floorMod(root + iv, 12)
    NOTE_NAMES_SHARP[pc] + centsMark(cents[pc])
}

@Composable
fun TuningScreen(vm: StudioViewModel) {
    val project by vm.project.collectAsState()
    val previewing by vm.scalePreview.collectAsState()
    val p = project ?: return
    var family by remember { mutableStateOf(p.scale.family) }
    val tuning = p.tuning()
    DisposableEffect(Unit) { onDispose { if (vm.scalePreview.value) vm.previewScale(false) } }

    Column(Modifier.fillMaxSize()) {
        ScreenHeader(vm, stringResource(R.string.tuning_title))
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 14.dp)) {
            Text(stringResource(R.string.tuning_desc), color = C.text2, style = MaterialTheme.typography.bodyMedium)
            Spacer(Modifier.height(10.dp))
            // current scale summary + preview
            Column(Modifier.fillMaxWidth().clip(studio.nigun.ui.theme.Shapes.large).background(C.panel).border(1.dp, C.rim, studio.nigun.ui.theme.Shapes.large).padding(14.dp)) {
                Text(NOTE_NAMES_SHARP[p.keyRoot] + centsMark(tuning[p.keyRoot]) + " " + scaleName(p.scale), style = MaterialTheme.typography.headlineSmall, color = C.text)
                Text(degreeNames(p.scale, p.keyRoot, tuning).joinToString("  "), style = NumberStyle.copy(fontSize = 18.sp), color = C.brass)
                if (p.customCents != null || (p.maqam != null && p.maqamOffsets[p.maqam!!.id] != null)) Pill(stringResource(R.string.tuning_custom_on), C.warn, Modifier.padding(top = 4.dp))
                if (p.maqam != null) Text((if (vm.ui.value.hebrew) p.school.he else p.school.en), color = C.text2, style = MaterialTheme.typography.bodySmall)
                Spacer(Modifier.height(10.dp))
                CentsRuler(p.scale, p.keyRoot, tuning)
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    StudioButton(glyph = if (previewing) Glyph.STOP else Glyph.PLAY, label = stringResource(if (previewing) R.string.tuning_stop else R.string.tuning_play_scale),
                        active = previewing, activeColor = C.sage) { vm.previewScale(!previewing) }
                    if (p.maqam != null) StudioButton(Modifier.testTag("tuning.learn"), label = stringResource(R.string.mq_learn)) { MaqamFocus.id = null; vm.navigate(studio.nigun.Screen.MAQAM) }
                }
            }
            SectionTitle(stringResource(R.string.scale))
            Segmented(listOf(ScaleFamily.MAQAM to stringResource(R.string.tuning_family_maqam), ScaleFamily.JEWISH to stringResource(R.string.tuning_family_jewish),
                ScaleFamily.WESTERN to stringResource(R.string.tuning_family_western)), family) { family = it }
            Spacer(Modifier.height(8.dp))
            // maqamat: search by Hebrew, Arabic or English name (and other spellings), grouped by family
            var query by remember { mutableStateOf("") }
            if (family == ScaleFamily.MAQAM) {
                Row(Modifier.fillMaxWidth().height(48.dp).clip(studio.nigun.ui.theme.Shapes.medium).background(C.surface2).padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    androidx.compose.foundation.text.BasicTextField(query, { query = it }, Modifier.weight(1f).testTag("tuning.search"), singleLine = true,
                        textStyle = MaterialTheme.typography.bodyLarge.copy(color = C.text), cursorBrush = androidx.compose.ui.graphics.SolidColor(C.brass),
                        decorationBox = { inner -> if (query.isEmpty()) Text(stringResource(R.string.mq_search_hint), color = C.text2); inner() })
                }
                Spacer(Modifier.height(6.dp))
            }
            val groups: List<Pair<String, List<ScaleType>>> = if (family == ScaleFamily.MAQAM) {
                val found = MaqamSearch.search(query)
                if (query.isNotBlank()) listOf("" to found.map { it.scale })
                else found.groupBy { it.family }.entries.sortedBy { (k, _) -> listOf("Rast", "Bayati", "Hijaz", "Saba", "Nahawand", "Kurd", "Ajam", "Sikah", "Nikriz").indexOf(k).let { if (it < 0) 99 else it } }
                    .map { (k, v) -> k to v.map { it.scale } }
            } else listOf("" to ScaleType.entries.filter { it.family == family })
            groups.forEach { (groupName, list) ->
            if (groupName.isNotEmpty()) Text(Maqamat.jins.firstOrNull { it.nameEn == groupName }?.let { if (vm.ui.value.hebrew) it.nameHe else it.nameEn } ?: groupName,
                color = C.brass, style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(top = 8.dp, bottom = 2.dp))
            FlowRowCompat(list.size, minCell = 170.dp) { i ->
                val s = list[i]
                val on = s == p.scale
                val root = if (s.family == ScaleFamily.WESTERN) p.keyRoot else s.defaultRoot
                Column(
                    Modifier.fillMaxWidth().padding(3.dp).heightIn(min = 72.dp).clip(studio.nigun.ui.theme.Shapes.large)
                        .background(if (on) C.brass.copy(alpha = 0.18f) else C.surface2)
                        .border(1.dp, if (on) C.brass else C.rim, studio.nigun.ui.theme.Shapes.large)
                        .clickable(role = Role.RadioButton) {
                            vm.setCustomCents(null)
                            vm.setKey(if (s.family == ScaleFamily.WESTERN || s == p.scale) p.keyRoot else root, s)
                        }
                        .semantics { stateDescription = if (on) "selected" else "" }
                        .padding(10.dp),
                ) {
                    Text(scaleName(s), color = C.text, style = MaterialTheme.typography.titleSmall, maxLines = 2)
                    val shown = if (s.isMaqam) p.copy(scale = s, keyRoot = root, customCents = null).tuning() else s.tuningCents(root)
                    Text(degreeNames(s, root, shown).joinToString(" "), color = if (s.hasQuarterTones) C.brass else C.text2,
                        style = MaterialTheme.typography.bodySmall, maxLines = 2)
                }
            }
            }
            SectionTitle(stringResource(R.string.tuning_tonic))
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                NOTE_NAMES_SHARP.forEachIndexed { i, n -> StudioButton(label = n, active = p.keyRoot == i) { vm.setKey(i, p.scale) } }
            }
            if (p.scale.family != ScaleFamily.WESTERN && p.keyRoot != p.scale.defaultRoot) {
                Spacer(Modifier.height(6.dp))
                StudioButton(label = stringResource(R.string.tuning_traditional) + ": " + NOTE_NAMES_SHARP[p.scale.defaultRoot]) { vm.setKey(p.scale.defaultRoot, p.scale) }
            }
            // Avigdor's review: Rast comes down with B-flat, Nahawand with the Kurd upper tetrachord
            if (p.scale.hasDescent) {
                SectionTitle(stringResource(R.string.descent_title))
                Text(stringResource(R.string.descent_hint), color = C.text2, style = MaterialTheme.typography.bodySmall)
                Spacer(Modifier.height(4.dp))
                Segmented(listOf(studio.nigun.model.Descent.AUTO to stringResource(R.string.descent_auto),
                    studio.nigun.model.Descent.ASCENDING to stringResource(R.string.descent_ascending),
                    studio.nigun.model.Descent.DESCENDING to stringResource(R.string.descent_descending)), p.descent, Modifier.fillMaxWidth().testTag("descent")) { d ->
                    vm.edit { it.withDescent(d) }
                }
            }
            SectionTitle(stringResource(R.string.tuning_custom))
            Text(stringResource(R.string.tuning_on_track), color = C.text2, style = MaterialTheme.typography.bodySmall)
            p.scale.intervals.forEachIndexed { d, iv ->
                val pc = Math.floorMod(p.keyRoot + iv, 12)
                ValueSlider(
                    "${d + 1} · " + NOTE_NAMES_SHARP[pc] + centsMark(tuning[pc]), tuning[pc], -100f, 100f,
                    format = { String.format("%+.0f¢", it) }, onStart = vm::beginGesture, onEnd = vm::endGesture,
                ) { v ->
                    // detents at the maqam's own tuning (school), quarter tones and equal temperament make exact values easy to hit
                    val home = p.baseTuning()[pc]
                    val snapped = listOf(home, -50f, 0f, 50f).firstOrNull { kotlin.math.abs(it - v) < 4f } ?: Math.round(v).toFloat()
                    if (p.maqam != null && p.customCents == null) vm.setMandal(pc, snapped)   // kept per maqam, as the player's offsets
                    else { val next = tuning.copyOf(); next[pc] = snapped; vm.setCustomCents(next.toList()) }
                }
            }
            if (p.customCents != null || (p.maqam != null && p.maqamOffsets[p.maqam!!.id] != null)) {
                Spacer(Modifier.height(6.dp))
                StudioButton(label = stringResource(R.string.tuning_reset)) { vm.setCustomCents(null); vm.resetMaqamOffsets() }
            }
            Spacer(Modifier.height(24.dp))
        }
    }
}

/**
 * One octave as a continuous line: equal-tempered semitones are the grey ticks, the scale's
 * degrees are brass marks at their real (tuned) positions, so quarter tones are visible.
 */
@Composable
private fun CentsRuler(scale: ScaleType, root: Int, cents: FloatArray) {
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        Canvas(Modifier.fillMaxWidth().height(64.dp).semantics { contentDescription = "tuning ruler" }) {
            val w = size.width; val y = size.height * 0.45f
            drawLine(C.outline, Offset(0f, y), Offset(w, y), 2f)
            for (k in 0..12) { val x = k / 12f * w; drawLine(C.gridStrong, Offset(x, y - 8f), Offset(x, y + 8f), 2f) }
            val paint = android.graphics.Paint().apply { isAntiAlias = true; textSize = 11.sp.toPx(); color = android.graphics.Color.argb(255, 0, 0, 0)
                textAlign = android.graphics.Paint.Align.CENTER }
            paint.color = (C.text.value shr 32).toInt()
            scale.intervals.forEach { iv ->
                val pc = Math.floorMod(root + iv, 12)
                val pos = (iv * 100f + cents[pc] - cents[Math.floorMod(root, 12)]) / 1200f
                val x = pos * w
                val quarter = kotlin.math.abs(cents[pc]) >= 25f
                drawRoundRect(if (quarter) C.brass else C.sage, Offset(x - 5f, y - 16f), Size(10f, 32f), CornerRadius(5f))
                drawContext.canvas.nativeCanvas.drawText(NOTE_NAMES_SHARP[pc] + centsMark(cents[pc]), x, size.height - 2f, paint)
            }
            drawRoundRect(C.brass, Offset(w - 5f, y - 16f), Size(10f, 32f), CornerRadius(5f), style = Stroke(2f))
        }
    }
}
