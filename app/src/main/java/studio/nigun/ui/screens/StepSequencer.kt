package studio.nigun.ui.screens

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import studio.nigun.R
import studio.nigun.StudioViewModel
import studio.nigun.audio.TrackParam
import studio.nigun.edit.NoteOps
import androidx.compose.ui.platform.testTag
import studio.nigun.Screen
import studio.nigun.instruments.DrumKits
import studio.nigun.instruments.DrumRow
import studio.nigun.instruments.Presets
import studio.nigun.rhythm.ClipRhythm
import studio.nigun.rhythm.Dn
import studio.nigun.rhythm.PartKind
import studio.nigun.rhythm.RhythmLibrary
import studio.nigun.rhythm.RhythmPreview
import studio.nigun.model.*
import studio.nigun.ui.components.*
import studio.nigun.ui.rememberPlayhead
import studio.nigun.ui.theme.C

/**
 * Drum step sequencer. Steps are 16ths (or 8th-triplet grid for 3/4 and 6/8). Each cell is a real
 * note in the clip: tap toggles, drag up/down on an active cell sets its velocity.
 */
@Composable
fun StepSequencer(vm: StudioViewModel, track: Track, clip: Clip) {
    val project by vm.project.collectAsState()
    val ui by vm.ui.collectAsState()
    val p = project ?: return
    // kit rows, plus a row for every other drum the clip uses (e.g. riq or poyk from a library rhythm)
    val rows = remember(track.param(TrackParam.K1), clip.notes) {
        // an oriental groove shows the darbuka/riq rows first, whatever the kit
        val oriental = clip.notes.any { it.pitch >= Dn.DOUM }
        val base = DrumKits.rowsForKit(if (oriental) 1f else track.param(TrackParam.K1))
        val extra = clip.notes.map { it.pitch }.distinct().filter { n -> base.none { it.note == n } }.sorted()
            .map { n -> Dn.names[n]?.let { DrumRow(n, it.first, it.second) } ?: DrumRow(n, "Drum $n", "תוף $n") }
        if (oriental) base.take(4) + extra + base.drop(4) else base + extra
    }
    val step = remember(clip.notes, p.beatTicks) { gridFor(clip, p.beatTicks / 4) }
    val stepsPerBeat = (p.beatTicks / step).toInt().coerceAtLeast(1)
    val steps = (clip.loopLength / step).toInt().coerceIn(1, 192)
    val density = LocalDensity.current
    val cellW = with(density) { 40.dp.toPx() }
    val cellH = with(density) { 48.dp.toPx() }
    val playhead by rememberPlayhead(vm)
    var patternMenu by remember { mutableStateOf(false) }
    var swing by remember { mutableFloatStateOf(0f) }
    val clipRef = rememberUpdatedState(clip)

    fun noteIndex(c: Clip, row: Int, s: Int): Int = c.notes.indexOfFirst { it.pitch == rows[row].note && it.start >= s * step && it.start < (s + 1) * step }

    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().background(C.bg).horizontalScroll(rememberScrollState()).padding(6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
            RhythmBrowserButton(vm)
            Box {
                StudioButton(label = stringResource(R.string.load_pattern), glyph = Glyph.CHEVRON_DOWN) { patternMenu = true }
                DropdownMenu(patternMenu, { patternMenu = false }, containerColor = C.surface2) {
                    // a few of each style here; the full library is one tap away
                    RhythmLibrary.styles.forEach { style ->
                        DropdownMenuItem({ Text(style.label(ui.hebrew), color = C.brass, style = MaterialTheme.typography.labelMedium) }, {
                            patternMenu = false
                            RhythmPreview.of(vm).filter.value = RhythmLibrary.Filter(styles = setOf(style))
                            vm.navigate(Screen.RHYTHMS)
                        }, Modifier.heightIn(min = 48.dp))
                        RhythmLibrary.all.filter { it.style == style }.take(4).forEach { r ->
                            DropdownMenuItem({ Text("   " + r.name(ui.hebrew) + "  " + r.meter, color = C.text) }, {
                                patternMenu = false
                                vm.edit { pr ->
                                    var np = pr.updateTrack(track.id) { t ->
                                        t.copy(clips = t.clips.map { c ->
                                            if (c.id != clip.id) c
                                            else c.copy(notes = r.notes(r.main), loopLength = r.cycleTicks(), length = maxOf(c.length, r.cycleTicks()), name = r.name(ui.hebrew))
                                        })
                                    }
                                    if (r.kit == "drums.world" && track.presetId != r.kit)
                                        Presets.byId(r.kit)?.let { pre -> np = np.updateTrack(track.id) { t -> ProjectFactory.applyPreset(t, pre) } }
                                    np
                                }
                            }, Modifier.heightIn(min = 48.dp))
                        }
                    }
                }
            }
            StudioButton(Modifier.testTag("steps_fill"), label = stringResource(R.string.rhythm_part_fill), glyph = Glyph.PLUS) {
                vm.updateClip(track.id, clip.id) { c -> ClipRhythm.insert(c, p, PartKind.FILL, step) }
            }
            StudioButton(Modifier.testTag("steps_intro"), label = stringResource(R.string.rhythm_part_intro), glyph = Glyph.PLUS) {
                vm.updateClip(track.id, clip.id) { c -> ClipRhythm.insert(c, p, PartKind.INTRO, step) }
            }
            var naming by remember { mutableStateOf(false) }
            StudioButton(Modifier.testTag("steps_save_mine"), label = stringResource(R.string.my_rhythm_save), glyph = Glyph.PLUS) { naming = true }
            if (naming) {
                var name by remember { mutableStateOf(clip.name.ifBlank { track.name }) }
                androidx.compose.material3.AlertDialog(onDismissRequest = { naming = false }, containerColor = C.surface,
                    title = { Text(stringResource(R.string.my_rhythm_save), color = C.text) },
                    text = { androidx.compose.material3.OutlinedTextField(name, { name = it }, singleLine = true, label = { Text(stringResource(R.string.my_rhythm_name)) }) },
                    confirmButton = { androidx.compose.material3.TextButton(onClick = { vm.saveMyRhythm(track.id, clip.id, name); naming = false }) { Text(stringResource(R.string.ok), color = C.brass) } },
                    dismissButton = { androidx.compose.material3.TextButton(onClick = { naming = false }) { Text(stringResource(R.string.cancel), color = C.text) } })
            }
            StudioButton(label = stringResource(R.string.clear)) { vm.setClipNotes(track.id, clip.id, emptyList()) }
            StudioButton(label = "×2") {
                // double the pattern length (copy) so a second bar can differ
                vm.updateClip(track.id, clip.id) { c -> c.copy(notes = c.notes + c.notes.map { it.copy(start = it.start + c.loopLength) }, loopLength = c.loopLength * 2, length = maxOf(c.length, c.loopLength * 2)) }
            }
            ValueSlider(stringResource(R.string.swing), swing, 0f, 1f, Modifier.width(280.dp), format = { String.format("%.0f%%", it * 100) },
                onEnd = { vm.setClipNotes(track.id, clip.id, NoteOps.swing(NoteOps.quantize(clip.notes, step), step, swing)) }) { swing = it }
        }
        Text(stringResource(R.string.steps_hint), Modifier.padding(horizontal = 10.dp), color = C.text2, style = MaterialTheme.typography.bodySmall)
        Row(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
            Column(Modifier.width(108.dp)) {
                rows.forEach { r ->
                    Box(Modifier.height(48.dp).fillMaxWidth().clickable { vm.noteOn(r.note, 0.9f); vm.noteOff(r.note) }.padding(horizontal = 6.dp), contentAlignment = Alignment.CenterStart) {
                        Text(if (ui.hebrew) r.he else r.en, color = C.text, style = MaterialTheme.typography.labelMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                Box(Modifier.weight(1f).horizontalScroll(rememberScrollState())) {
                    Canvas(
                        Modifier.size(with(density) { (cellW * steps).toDp() }, with(density) { (cellH * rows.size).toDp() })
                            .pointerInput(rows, steps) {
                                awaitEachGesture {
                                    val down = awaitFirstDown()
                                    val s = (down.position.x / cellW).toInt().coerceIn(0, steps - 1)
                                    val r = (down.position.y / cellH).toInt().coerceIn(0, rows.size - 1)
                                    val c0 = clipRef.value
                                    val idx = noteIndex(c0, r, s)
                                    var dragged = false
                                    vm.beginGesture()
                                    while (true) {
                                        val ev = awaitPointerEvent()
                                        val ch = ev.changes.first()
                                        if (!ch.pressed) break
                                        val dy = ch.position.y - down.position.y
                                        if (kotlin.math.abs(dy) > 12 && idx >= 0) {
                                            dragged = true
                                            val v = (c0.notes[idx].velocity - dy / (cellH * 3)).coerceIn(0.1f, 1f)
                                            vm.setClipNotes(track.id, clip.id, c0.notes.mapIndexed { i, n -> if (i == idx) n.copy(velocity = v) else n })
                                            ch.consume()
                                        }
                                    }
                                    if (!dragged) {
                                        if (idx >= 0) vm.setClipNotes(track.id, clip.id, c0.notes.filterIndexed { i, _ -> i != idx })
                                        else {
                                            vm.setClipNotes(track.id, clip.id, c0.notes + Note(rows[r].note, s * step, (step * 0.9).toLong().coerceAtLeast(1), 0.8f))
                                            vm.noteOn(rows[r].note, 0.8f); vm.noteOff(rows[r].note)
                                        }
                                    }
                                    vm.endGesture()
                                }
                            }
                    ) {
                        val local = playhead - clip.start
                        val playStep = if (local >= 0 && local < clip.length) ((local % clip.loopLength) / step).toInt() else -1
                        val col = C.trackColor(track.color)
                        for (s in 0 until steps) {
                            val beatGroup = (s / stepsPerBeat) % 2 == 0
                            for (r in rows.indices) {
                                val x = s * cellW; val y = r * cellH
                                drawRoundRect(if (s == playStep) C.surface3 else if (beatGroup) C.surface2 else C.surface, Offset(x + 2f, y + 2f), Size(cellW - 4f, cellH - 4f), CornerRadius(6f))
                            }
                        }
                        clip.notes.forEach { n ->
                            val r = rows.indexOfFirst { it.note == n.pitch }
                            if (r < 0) return@forEach
                            val s = (n.start / step).toInt()
                            if (s >= steps) return@forEach
                            val x = s * cellW; val y = r * cellH
                            val h = (cellH - 8f) * n.velocity
                            drawRoundRect(col.copy(alpha = 0.35f), Offset(x + 4f, y + 4f), Size(cellW - 8f, cellH - 8f), CornerRadius(5f))
                            drawRoundRect(col, Offset(x + 4f, y + cellH - 4f - h), Size(cellW - 8f, h), CornerRadius(5f))
                        }
                    }
                }
            }
        }
    }
}

/**
 * The grid a clip is written on: 16ths, or 8th / 16th triplets for swing and compound grooves,
 * whichever holds (nearly) all of its notes.
 */
internal fun gridFor(clip: Clip, sixteenth: Long): Long {
    if (clip.notes.isEmpty()) return sixteenth
    val candidates = listOf(sixteenth, sixteenth * 4 / 3, sixteenth * 2 / 3, sixteenth / 2).filter { it > 0 && clip.loopLength % it == 0L }
    for (g in candidates) {
        val on = clip.notes.count { n -> val r = n.start % g; r <= g / 8 || g - r <= g / 8 }
        if (on >= clip.notes.size * 0.9) return g
    }
    return sixteenth
}
