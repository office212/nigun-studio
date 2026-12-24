package studio.nigun.ui

import android.content.res.Configuration
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import studio.nigun.R
import studio.nigun.Screen
import studio.nigun.StudioViewModel
import studio.nigun.ui.components.Glyph
import studio.nigun.ui.components.GlyphIcon
import studio.nigun.ui.screens.*
import studio.nigun.ui.theme.C

private data class Tab(val screen: Screen, val glyph: Glyph, val label: Int)
private val tabs = listOf(
    Tab(Screen.PERFORM, Glyph.KEYS, R.string.nav_play), Tab(Screen.RHYTHMS, Glyph.DRUMS, R.string.nav_rhythms),
    Tab(Screen.PLAY, Glyph.HAND, R.string.nav_instruments), Tab(Screen.RECORD, Glyph.MIC, R.string.nav_record),
    Tab(Screen.ARRANGE, Glyph.SONG, R.string.nav_studio), Tab(Screen.HOME, Glyph.SPARK, R.string.nav_create),
)
/** Which tab a screen belongs to. Every screen of the app has a home in one of the six. */
fun tabOf(s: Screen): Screen = when (s) {
    Screen.PERFORM, Screen.LIVE -> Screen.PERFORM
    Screen.RHYTHMS -> Screen.RHYTHMS
    Screen.PLAY, Screen.SOUND, Screen.AIR, Screen.CAMERA_DIAG -> Screen.PLAY
    Screen.RECORD, Screen.CALIBRATION -> Screen.RECORD
    Screen.ARRANGE, Screen.EDIT, Screen.MIX, Screen.FX, Screen.EXPORT, Screen.PROJECTS -> Screen.ARRANGE
    Screen.HOME, Screen.COMPOSE, Screen.TUNING, Screen.MAQAM, Screen.SETTINGS, Screen.ABOUT, Screen.MORE, Screen.SONGWIZARD, Screen.HUM, Screen.MY_INSTRUMENTS -> Screen.HOME
}
/** Screens that show the song transport (play/stop/record of the timeline). */
private fun showsTransport(s: Screen) = s !in setOf(Screen.PERFORM, Screen.LIVE, Screen.HOME, Screen.SETTINGS, Screen.ABOUT, Screen.CAMERA_DIAG, Screen.MY_INSTRUMENTS)

@Composable
fun StudioApp(vm: StudioViewModel) {
    val ui by vm.ui.collectAsState()
    val project by vm.project.collectAsState()
    val landscape = LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE
    val snack = remember { SnackbarHostState() }
    val msg = ui.message?.let { stringResource(it, ui.messageArg) }
    // a long one (what an import brought) stays longer, except over the keys: it would block them. A player who goes to
    // the keys while it shows sees it again from there, for the short time
    val long = (msg?.length ?: 0) > 80 && ui.screen !in setOf(Screen.PERFORM, Screen.LIVE, Screen.PLAY)
    LaunchedEffect(msg, long) {
        if (msg == null) return@LaunchedEffect
        snack.showSnackbar(msg, duration = if (long) SnackbarDuration.Long else SnackbarDuration.Short); vm.clearMessage()
    }

    // landscape Play is the main playing mode: the whole display, no system bars, no tab rail (a button opens it)
    val playFull = landscape && project != null && ui.screen == Screen.PERFORM
    // the live mode is a stage: full screen in both orientations, no tabs to touch by accident (its own Exit leaves it)
    val liveFull = project != null && ui.screen == Screen.LIVE
    var tabsOpen by remember { mutableStateOf(false) }
    if (!playFull) tabsOpen = false
    ImmersiveMode(playFull || liveFull)

    Box(Modifier.fillMaxSize().background(C.bg)) {
        if (project == null) {
            Column(Modifier.fillMaxSize().systemBarsPadding()) { ProjectsScreen(vm) }
        } else {
            // One tree for both orientations: rotating changes the frame around the screen, never the
            // screen itself, so the Play screen, its player and the band are not torn down (music
            // does not stop). MainActivity handles the rotation itself (configChanges), nothing is recreated.
            Row(Modifier.fillMaxSize().systemBarsPadding().then(if (landscape) Modifier.displayCutoutPadding() else Modifier)) {
                if (landscape && !playFull && !liveFull) NavRail(ui.screen) { vm.tab(it) }
                Column(Modifier.weight(1f)) {
                    if (showsTransport(ui.screen)) TransportBar(vm, compact = landscape)
                    if (tabOf(ui.screen) == Screen.ARRANGE) StudioSwitcher(ui.screen) { vm.tab(it) }
                    if (!liveFull) ScreenHint(vm, ui.screen)
                    Box(Modifier.weight(1f)) {
                        CompositionLocalProvider(studio.nigun.ui.perform.LocalOpenTabs provides (if (playFull) ({ tabsOpen = true }) else null)) {
                            ScreenContent(vm, ui.screen)
                        }
                    }
                    if (!landscape && !liveFull) BottomNav(ui.screen) { vm.tab(it) }
                }
            }
            if (playFull && tabsOpen) {
                androidx.activity.compose.BackHandler { tabsOpen = false }
                val close = stringResource(R.string.pf_screens_close)
                Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.45f)).clickable { tabsOpen = false }
                    .semantics { contentDescription = close }.testTag("tabs.scrim")) {
                    Box(Modifier.fillMaxHeight().displayCutoutPadding().clickable(enabled = false) {}) { NavRail(ui.screen) { tabsOpen = false; vm.tab(it) } }
                }
            }
        }
        SnackbarHost(snack, Modifier.align(Alignment.BottomCenter).padding(bottom = 90.dp)) { d ->
            Snackbar(d, containerColor = C.surface3, contentColor = C.text)
        }
    }
}

/**
 * Full screen: hides the status and navigation bars while [on]; a swipe from the edge shows them for
 * a moment over the app (they do not push the layout). Shown again when [on] turns false.
 */
@Composable
fun ImmersiveMode(on: Boolean) {
    val view = androidx.compose.ui.platform.LocalView.current
    DisposableEffect(on) {
        val window = view.context.findActivity()?.window
        if (window != null) {
            val c = androidx.core.view.WindowCompat.getInsetsController(window, view)
            val bars = androidx.core.view.WindowInsetsCompat.Type.systemBars()
            if (on) {
                c.systemBarsBehavior = androidx.core.view.WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
                c.hide(bars)
            } else c.show(bars)
        }
        onDispose { if (on && window != null) androidx.core.view.WindowCompat.getInsetsController(window, view).show(androidx.core.view.WindowInsetsCompat.Type.systemBars()) }
    }
}

private tailrec fun android.content.Context.findActivity(): android.app.Activity? = when (this) {
    is android.app.Activity -> this
    is android.content.ContextWrapper -> baseContext.findActivity()
    else -> null
}

@Composable
private fun ScreenContent(vm: StudioViewModel, s: Screen) {
    when (s) {
        Screen.PERFORM -> studio.nigun.ui.perform.PerformScreen(vm)
        Screen.RECORD -> RecordScreen(vm)
        Screen.SONGWIZARD -> studio.nigun.ui.wizard.SongWizardScreen(vm)
        Screen.HOME -> HomeScreen(vm)
        Screen.TUNING -> TuningScreen(vm)
        Screen.MAQAM -> studio.nigun.ui.screens.MaqamScreen(vm)
        Screen.MY_INSTRUMENTS -> studio.nigun.ui.sampler.MyInstrumentsScreen(vm)
        Screen.ARRANGE -> ArrangeScreen(vm)
        Screen.EDIT -> EditScreen(vm)
        Screen.PLAY -> PlayScreen(vm)
        Screen.MIX -> MixScreen(vm)
        Screen.MORE -> MoreScreen(vm)
        Screen.PROJECTS -> ProjectsScreen(vm)
        Screen.COMPOSE -> ComposeScreen(vm)
        Screen.EXPORT -> ExportScreen(vm)
        Screen.SETTINGS -> SettingsScreen(vm)
        Screen.SOUND -> SoundScreen(vm)
        Screen.FX -> FxScreen(vm)
        Screen.CALIBRATION -> CalibrationScreen(vm)
        Screen.AIR -> AirScreen(vm)
        Screen.CAMERA_DIAG -> CameraDiagnosticsScreen(vm)
        Screen.ABOUT -> AboutScreen(vm)
        Screen.RHYTHMS -> RhythmScreen(vm)
        Screen.HUM -> studio.nigun.ui.hum.HumScreen(vm)
        Screen.LIVE -> studio.nigun.ui.live.LiveScreen(vm)
    }
}

@Composable
private fun BottomNav(current: Screen, onTab: (Screen) -> Unit) {
    val active = tabOf(current)
    Row(Modifier.fillMaxWidth().background(Brush.verticalGradient(listOf(C.surface, C.bg))).padding(horizontal = 4.dp, vertical = 4.dp)) {
        tabs.forEach { t ->
            val on = t.screen == active
            val label = stringResource(t.label)
            Column(
                Modifier.weight(1f).heightIn(min = 56.dp).clip(studio.nigun.ui.theme.Shapes.medium)
                    .clickable(role = Role.Tab) { onTab(t.screen) }.semantics { selected = on; contentDescription = label },
                horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center,
            ) {
                Box(Modifier.clip(RoundedCornerShape(50)).background(if (on) C.surface3 else Color.Transparent).padding(horizontal = 16.dp, vertical = 3.dp)) {
                    GlyphIcon(t.glyph, if (on) C.brass else C.text2, size = 22.dp)
                }
                Text(label, color = if (on) C.text else C.text2, style = MaterialTheme.typography.labelSmall, maxLines = 1)
            }
        }
    }
}

@Composable
private fun NavRail(current: Screen, onTab: (Screen) -> Unit) {
    val active = tabOf(current)
    Column(Modifier.fillMaxHeight().width(76.dp).background(C.surface).padding(vertical = 6.dp), verticalArrangement = Arrangement.spacedBy(2.dp, Alignment.CenterVertically)) {
        tabs.forEach { t ->
            val on = t.screen == active
            val label = stringResource(t.label)
            Column(
                Modifier.fillMaxWidth().heightIn(min = 56.dp).clickable(role = Role.Tab) { onTab(t.screen) }.semantics { selected = on },
                horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center,
            ) {
                GlyphIcon(t.glyph, if (on) C.brass else C.text2, size = 22.dp)
                Text(label, color = if (on) C.text else C.text2, style = MaterialTheme.typography.labelSmall, maxLines = 1)
            }
        }
    }
}

/** Song · Edit · Mix · Projects: the studio's own switcher, under the transport. */
@Composable
private fun StudioSwitcher(current: Screen, onPick: (Screen) -> Unit) {
    val items = listOf(Screen.ARRANGE to R.string.studio_song, Screen.EDIT to R.string.studio_edit, Screen.MIX to R.string.studio_mix, Screen.PROJECTS to R.string.studio_projects)
    val active = when (current) { Screen.FX -> Screen.MIX; Screen.EXPORT -> Screen.ARRANGE; else -> current }
    Row(Modifier.fillMaxWidth().background(C.surface).padding(horizontal = 6.dp, vertical = 3.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        items.forEach { (s, l) ->
            val on = s == active
            val label = stringResource(l)
            Box(
                Modifier.weight(1f).heightIn(min = 40.dp).clip(studio.nigun.ui.theme.Shapes.medium).background(if (on) C.surface3 else Color.Transparent)
                    .clickable(role = Role.Tab) { onPick(s) }.semantics { selected = on; contentDescription = label },
                contentAlignment = Alignment.Center,
            ) { Text(label, color = if (on) C.brass else C.text2, style = MaterialTheme.typography.labelLarge, maxLines = 1) }
        }
    }
}

/** One sentence that says what the screen is for; tap it to hide it for good. */
@Composable
private fun ScreenHint(vm: StudioViewModel, s: Screen) {
    val ctx = androidx.compose.ui.platform.LocalContext.current
    val res = remember(s) { ctx.resources.getIdentifier("hint_${s.name}", "string", ctx.packageName) }
    var hidden by remember { mutableStateOf(vm.prefs.hiddenHints) }
    // the line on Projects says something new (the songs are only on this phone): it shows again to those who put the old one away
    val key = if (s == Screen.PROJECTS) "PROJECTS.2" else s.name
    if (res == 0 || key in hidden) return
    Text(stringResource(res), Modifier.fillMaxWidth().clickable { hidden = hidden + key; vm.prefs.hiddenHints = hidden }
        .padding(horizontal = 12.dp, vertical = 3.dp).semantics { contentDescription = ctx.getString(res) },
        color = C.text2, style = MaterialTheme.typography.bodySmall, maxLines = 2)
}
