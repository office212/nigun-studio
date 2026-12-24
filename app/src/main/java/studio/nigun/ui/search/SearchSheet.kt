package studio.nigun.ui.search

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import studio.nigun.R
import studio.nigun.Screen
import studio.nigun.StudioViewModel
import studio.nigun.arranger.StyleLibrary
import studio.nigun.instruments.Presets
import studio.nigun.rhythm.RhythmLibrary
import studio.nigun.ui.components.*
import studio.nigun.ui.theme.C

/** One result of the search: what it is, its name, a line under it, and what tapping does. */
data class Hit(val kind: Kind, val key: String, val title: String, val sub: String, val glyph: Glyph, val action: () -> Unit) {
    enum class Kind { SCENE, INSTRUMENT, STYLE, RHYTHM, MAQAM, PROJECT, PLACE }
}

/**
 * One search for everything: scenes, instruments, styles, rhythms, projects and places in the app.
 * With an empty field: your favourites and what you used last, first.
 */
object Search {
    private fun norm(s: String) = s.lowercase().replace("'", "").replace("׳", "").replace("-", " ")
    private fun matches(q: String, vararg fields: String?) = q.split(' ').filter { it.isNotBlank() }.all { t -> fields.any { f -> f != null && norm(f).contains(t) } }

    fun hits(vm: StudioViewModel, ctx: android.content.Context, query: String): List<Hit> {
        val q = norm(query.trim())
        val he = vm.ui.value.hebrew
        val out = ArrayList<Hit>()
        val goPlay = { vm.tab(Screen.PERFORM) }
        if (q.isEmpty()) {
            // favourites and recents first
            vm.perform.scenes.forEach { sc -> out += Hit(Hit.Kind.SCENE, sc.id, if (he) sc.nameHe else sc.nameEn, ctx.getString(R.string.sr_scene), Glyph.SPARK) { vm.perform.applyScene(sc); goPlay() } }
            val fav = vm.prefs.favoriteStyles; val recent = vm.prefs.recentStyles
            (fav.toList() + recent).distinct().mapNotNull { StyleLibrary.byId(it) }.forEach { st ->
                out += Hit(Hit.Kind.STYLE, st.id, if (he) st.nameHe else st.nameEn, ctx.getString(if (st.id in fav) R.string.sr_favorite_style else R.string.sr_recent_style), Glyph.DRUMS) { vm.perform.selectStyle(st.id); goPlay() }
            }
            vm.prefs.recentPresets.mapNotNull { Presets.byId(it) }.forEach { pr ->
                out += Hit(Hit.Kind.INSTRUMENT, pr.id, pr.name(he), ctx.getString(R.string.sr_recent_instrument), Glyph.KEYS) { vm.perform.setMelodyPreset(pr.id); goPlay() }
            }
            vm.projects.value.sortedByDescending { it.modifiedAt }.take(5).forEach { ps ->
                out += Hit(Hit.Kind.PROJECT, ps.id, ps.name, ctx.getString(R.string.sr_project), Glyph.FOLDER) { vm.openProject(ps.id); vm.tab(Screen.ARRANGE) }
            }
            return out
        }
        vm.perform.scenes.filter { matches(q, it.nameEn, it.nameHe) }.forEach { sc ->
            out += Hit(Hit.Kind.SCENE, sc.id, if (he) sc.nameHe else sc.nameEn, ctx.getString(R.string.sr_scene), Glyph.SPARK) { vm.perform.applyScene(sc); goPlay() }
        }
        (studio.nigun.audio.sampler.UserInstruments.presets() + Presets.all).filter { matches(q, it.en, it.he, it.id, it.instrumentId) }.take(30).forEach { pr ->
            out += Hit(Hit.Kind.INSTRUMENT, pr.id, pr.name(he), ctx.getString(R.string.sr_instrument), Glyph.KEYS) { vm.perform.setMelodyPreset(pr.id); goPlay() }
        }
        StyleLibrary.all.filter { matches(q, it.nameEn, it.nameHe, it.group.en, it.group.he, "${it.beatsPerBar}/${it.beatUnit}", *it.tags.toTypedArray()) }.forEach { st ->
            out += Hit(Hit.Kind.STYLE, st.id, if (he) st.nameHe else st.nameEn, ctx.getString(R.string.sr_style), Glyph.DRUMS) { vm.perform.selectStyle(st.id); goPlay() }
        }
        RhythmLibrary.search(RhythmLibrary.Filter(query = query)).take(30).forEach { r ->
            out += Hit(Hit.Kind.RHYTHM, r.id, r.name(he), ctx.getString(R.string.sr_rhythm, r.meter), Glyph.DRUMS) {
                vm.perform.selectStyle(StyleLibrary.forRhythm(r).id); goPlay()
            }
        }
        // maqamat by Hebrew, Arabic script, English and other spellings (diacritics, hamza and apostrophes ignored)
        studio.nigun.model.MaqamSearch.search(query).take(12).forEach { m ->
            out += Hit(Hit.Kind.MAQAM, m.id, studio.nigun.ui.screens.maqamTitle(m, he), ctx.getString(R.string.sr_maqam) + " · " + (if (he) m.sayrHe else m.sayrEn).take(70), Glyph.KEYS) {
                studio.nigun.ui.screens.MaqamFocus.id = m.id; vm.navigate(Screen.MAQAM)
            }
        }
        vm.projects.value.filter { matches(q, it.name) }.forEach { ps ->
            out += Hit(Hit.Kind.PROJECT, ps.id, ps.name, ctx.getString(R.string.sr_project), Glyph.FOLDER) { vm.openProject(ps.id); vm.tab(Screen.ARRANGE) }
        }
        places.forEach { (screen, res) ->
            val name = ctx.getString(res)
            val hint = ctx.resources.getIdentifier("hint_${screen.name}", "string", ctx.packageName).let { if (it != 0) ctx.getString(it) else "" }
            if (matches(q, name, hint, screen.name)) out += Hit(Hit.Kind.PLACE, screen.name, name, ctx.getString(R.string.sr_place), Glyph.CHEVRON_DOWN) { vm.navigate(screen) }
        }
        return out
    }

    private val places = listOf(
        Screen.PERFORM to R.string.nav_play, Screen.RHYTHMS to R.string.nav_rhythms, Screen.PLAY to R.string.nav_instruments,
        Screen.RECORD to R.string.nav_record, Screen.ARRANGE to R.string.nav_studio, Screen.HOME to R.string.nav_create,
        Screen.EDIT to R.string.studio_edit, Screen.MIX to R.string.studio_mix, Screen.PROJECTS to R.string.studio_projects,
        Screen.COMPOSE to R.string.compose, Screen.TUNING to R.string.tuning_title, Screen.EXPORT to R.string.more_export,
        Screen.SETTINGS to R.string.more_settings, Screen.ABOUT to R.string.more_about, Screen.AIR to R.string.more_air,
        Screen.CALIBRATION to R.string.more_calibration, Screen.SONGWIZARD to R.string.wiz_title, Screen.MAQAM to R.string.mq_title,
        Screen.HUM to R.string.hum_title,
        Screen.MY_INSTRUMENTS to R.string.mi_title,
        Screen.EDIT to R.string.pen_draw_mode, Screen.CAMERA_DIAG to R.string.diag_title,
    )
}

@Composable
fun SearchSheet(vm: StudioViewModel, onDismiss: () -> Unit) {
    val ctx = LocalContext.current
    var query by remember { mutableStateOf("") }
    val focus = remember { FocusRequester() }
    val results = remember(query) { Search.hits(vm, ctx, query) }
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Column(Modifier.fillMaxWidth(0.96f).fillMaxHeight(0.94f).clip(studio.nigun.ui.theme.Shapes.large).background(C.surface).padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Row(Modifier.weight(1f).height(52.dp).clip(studio.nigun.ui.theme.Shapes.large).background(C.surface2).padding(horizontal = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                    BasicTextField(query, { query = it }, Modifier.weight(1f).focusRequester(focus).testTag("search.field"), singleLine = true,
                        textStyle = MaterialTheme.typography.bodyLarge.copy(color = C.text), cursorBrush = SolidColor(C.brass),
                        decorationBox = { inner -> if (query.isEmpty()) Text(stringResource(R.string.sr_hint), color = C.text2); inner() })
                }
                Spacer(Modifier.width(8.dp))
                StudioButton(glyph = Glyph.CLOSE, description = stringResource(R.string.close)) { onDismiss() }
            }
            if (query.isEmpty()) Text(stringResource(R.string.sr_empty_hint), color = C.text2, style = MaterialTheme.typography.bodySmall)
            if (query.isNotEmpty() && results.isEmpty()) Text(stringResource(R.string.sr_none), color = C.text2)
            LazyColumn(Modifier.weight(1f).testTag("search.results"), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                // with the title: the Edit screen is in the list under two names, and two rows with one key crash the list
                items(results, key = { it.kind.name + it.key + it.title }) { h ->
                    Row(Modifier.fillMaxWidth().heightIn(min = 56.dp).clip(studio.nigun.ui.theme.Shapes.medium).clickable(role = Role.Button) { h.action(); onDismiss() }
                        .padding(horizontal = 12.dp).testTag("search.${h.kind.name}.${h.key}"), verticalAlignment = Alignment.CenterVertically) {
                        GlyphIcon(h.glyph, C.brass, size = 22.dp)
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(h.title, color = C.text, style = MaterialTheme.typography.titleSmall, maxLines = 1)
                            Text(h.sub, color = C.text2, style = MaterialTheme.typography.bodySmall, maxLines = 1)
                        }
                    }
                }
            }
        }
    }
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
}
