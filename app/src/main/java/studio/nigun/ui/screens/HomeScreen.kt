package studio.nigun.ui.screens

import android.content.res.Configuration
import android.text.format.DateUtils
import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.max
import studio.nigun.R
import studio.nigun.RecState
import studio.nigun.Screen
import studio.nigun.StudioViewModel
import studio.nigun.audio.NativeEngine
import studio.nigun.instruments.InstrumentIds
import studio.nigun.instruments.Preset
import studio.nigun.instruments.Presets
import studio.nigun.model.NOTE_NAMES_SHARP
import studio.nigun.model.Project
import studio.nigun.ui.components.*
import studio.nigun.ui.scaleName
import studio.nigun.ui.theme.C
import studio.nigun.ui.theme.NumberStyle

/** Instruments shown first in the gallery (the rest follow in preset order). */
private val galleryOrder = listOf(
    InstrumentIds.PIANO, InstrumentIds.OUD, InstrumentIds.DARBUKA, InstrumentIds.ORGAN_TONEWHEEL, InstrumentIds.QANUN,
    InstrumentIds.VIOLIN, InstrumentIds.NEY, InstrumentIds.DRUMKIT, InstrumentIds.CLARINET, InstrumentIds.ACCORDION,
    InstrumentIds.ORGAN_CHURCH, InstrumentIds.GUITAR, InstrumentIds.ARABIC_VIOLIN, InstrumentIds.SANTUR, InstrumentIds.BUZUQ,
    InstrumentIds.SAZ, InstrumentIds.KAWALA, InstrumentIds.MIZMAR, InstrumentIds.RIQ, InstrumentIds.DAF, InstrumentIds.TRUMPET,
)

/** One representative preset per instrument, ordered for the gallery. */
fun galleryInstruments(): List<Preset> {
    val first = LinkedHashMap<String, Preset>()
    Presets.all.forEach { p -> first.putIfAbsent(p.instrumentId, p) }
    val ordered = galleryOrder.mapNotNull { first[it] }
    return ordered + first.values.filter { it !in ordered }
}

@Composable
fun HomeScreen(vm: StudioViewModel) {
    val project by vm.project.collectAsState()
    val ui by vm.ui.collectAsState()
    val projects by vm.projects.collectAsState()
    val p = project ?: return
    val landscape = LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE
    LaunchedEffect(Unit) { vm.refreshProjects() }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 14.dp, vertical = 10.dp)) {
        // wordmark + theme switch
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.app_name), Modifier.weight(1f), style = MaterialTheme.typography.headlineMedium, color = C.text, maxLines = 1)
            var searching by remember { mutableStateOf(false) }
            StudioButton(Modifier.size(52.dp).testTag("home.search"), glyph = Glyph.ZOOM_IN, description = stringResource(R.string.sr_search)) { searching = true }
            if (searching) studio.nigun.ui.search.SearchSheet(vm) { searching = false }
            Spacer(Modifier.width(6.dp))
            val dark = C.isDark
            StudioButton(glyph = if (dark) Glyph.SUN else Glyph.MOON,
                description = stringResource(if (dark) R.string.home_theme_light else R.string.home_theme_dark)) { vm.setTheme(if (dark) "light" else "dark") }
            Spacer(Modifier.width(6.dp))
            StudioButton(glyph = Glyph.GEAR, description = stringResource(R.string.more_settings)) { vm.navigate(Screen.SETTINGS) }
        }
        Spacer(Modifier.height(10.dp))
        if (landscape) {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Box(Modifier.weight(1.1f)) { HeroCard(vm, p, ui.rec != RecState.IDLE) }
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(10.dp)) { QuickTiles(vm, columns = 2) }
            }
        } else {
            HeroCard(vm, p, ui.rec != RecState.IDLE)
            Spacer(Modifier.height(12.dp))
            QuickTiles(vm, columns = 2)
        }
        SectionHeading(stringResource(R.string.home_play_instrument))
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            galleryInstruments().forEach { pr -> InstrumentCard(pr, ui.hebrew) { vm.playInstrument(pr) } }
        }
        SectionHeading(stringResource(R.string.home_recent))
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            projects.take(8).forEach { s ->
                val current = s.id == p.id
                Column(
                    Modifier.width(176.dp).heightIn(min = 96.dp).clip(studio.nigun.ui.theme.Shapes.large)
                        .background(if (current) Brush.verticalGradient(listOf(C.brass.copy(alpha = 0.22f), C.surface)) else C.panel)
                        .border(1.dp, if (current) C.brass.copy(alpha = 0.5f) else C.rim, studio.nigun.ui.theme.Shapes.large)
                        .clickable(role = Role.Button) { vm.openProject(s.id) }.padding(12.dp),
                ) {
                    Text(s.name, color = C.text, style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Spacer(Modifier.height(4.dp))
                    Text(String.format("%.0f BPM · ", s.tempo) + stringResource(R.string.home_tracks, s.tracks), color = C.text2, style = NumberStyle.copy(fontSize = 12.sp, textDirection = androidx.compose.ui.text.style.TextDirection.Content), maxLines = 1)
                    Text(DateUtils.getRelativeTimeSpanString(s.modifiedAt).toString(), color = C.text2, style = MaterialTheme.typography.bodySmall, maxLines = 1)
                }
            }
            StudioButton(Modifier.height(96.dp), glyph = Glyph.FOLDER, label = stringResource(R.string.home_all_projects)) { vm.navigate(Screen.PROJECTS) }
        }
        SectionHeading(stringResource(R.string.home_tools))
        val tools = listOf(
            Triple(Glyph.SHARE, R.string.more_export, Screen.EXPORT), Triple(Glyph.CAMERA, R.string.more_air, Screen.AIR),
            Triple(Glyph.HEADPHONES, R.string.more_calibration, Screen.CALIBRATION), Triple(Glyph.GEAR, R.string.more_settings, Screen.SETTINGS),
            Triple(Glyph.INFO, R.string.more_about, Screen.ABOUT),
        )
        FlowRowCompat(tools.size, minCell = 160.dp) { i ->
            val (g, l, s) = tools[i]
            StudioButton(Modifier.fillMaxWidth().padding(3.dp), glyph = g, label = stringResource(l)) { vm.navigate(s) }
        }
        Spacer(Modifier.height(24.dp))
    }
}

@Composable
private fun SectionHeading(text: String) {
    Text(text, Modifier.padding(top = 20.dp, bottom = 8.dp), style = MaterialTheme.typography.titleLarge, color = C.text)
}

/** The song you're in: title, key/maqam and tempo, and a big play button that breathes with the music. */
@Composable
private fun HeroCard(vm: StudioViewModel, p: Project, recording: Boolean) {
    val spectrum = remember { FloatArray(48) }
    val smooth = remember { FloatArray(48) }
    var tick by remember { mutableIntStateOf(0) }
    var playing by remember { mutableStateOf(false) }
    var beat by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(Unit) {
        while (studio.nigun.ui.theme.LiveUi.enabled) {
            withFrameNanos { }
            playing = vm.playing
            if (playing) {
                runCatching { NativeEngine.nativeSpectrum(spectrum) }
                val pos = vm.position
                beat = ((pos % p.beatTicks) / p.beatTicks).toFloat()
            }
            for (i in smooth.indices) {
                val target = if (playing) ((spectrum[i] + 72f) / 60f).coerceIn(0f, 1f) else 0f
                smooth[i] += (target - smooth[i]) * (if (target > smooth[i]) 0.45f else 0.12f)
            }
            tick++
        }
    }
    val energy = smooth.average().toFloat()
    val glowPulse = if (playing) (1f - beat).let { it * it } else 0f
    Box(
        Modifier.fillMaxWidth().shadow(14.dp, RoundedCornerShape(24.dp), ambientColor = C.shadow, spotColor = C.shadow)
            .clip(RoundedCornerShape(24.dp))
            .background(Brush.linearGradient(listOf(C.brass.copy(alpha = if (C.isDark) 0.30f else 0.20f), C.surface2, C.surface), Offset.Zero, Offset(900f, 900f)))
            .border(1.dp, Brush.verticalGradient(listOf(C.rim, C.rimLow)), RoundedCornerShape(24.dp))
            .padding(18.dp),
    ) {
        Column {
            Text(stringResource(R.string.home_now).uppercase(), color = C.brass, style = MaterialTheme.typography.labelMedium, letterSpacing = 1.5.sp)
            Text(p.name, style = MaterialTheme.typography.headlineMedium, color = C.text, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.height(6.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Pill(NOTE_NAMES_SHARP[p.keyRoot] + " " + scaleName(p.scale), C.text)
                Pill("${p.tempo.toInt()} BPM", C.text)
                Pill(stringResource(R.string.home_bars, (p.contentEnd() / p.barTicks).toInt()), C.text)
            }
            Spacer(Modifier.height(14.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                // play button with level rings
                Box(Modifier.size(112.dp), contentAlignment = Alignment.Center) {
                    Canvas(Modifier.fillMaxSize()) {
                        @Suppress("UNUSED_EXPRESSION") tick
                        val c = Offset(size.width / 2, size.height / 2)
                        for (k in 0 until 3) {
                            val r = size.minDimension / 2 * (0.62f + 0.12f * k + energy * 0.25f * (3 - k) / 3)
                            drawCircle((if (recording) C.record else C.brass).copy(alpha = (0.10f + 0.25f * glowPulse) / (k + 1)), r, c, style = Stroke(3f + 3f * glowPulse))
                        }
                    }
                    Box(
                        Modifier.size(76.dp).shadow(10.dp, CircleShape, spotColor = C.glow).clip(CircleShape)
                            .background(Brush.verticalGradient(if (playing) listOf(C.sage, C.sage.copy(alpha = 0.8f)) else listOf(C.brass, C.brass.copy(alpha = 0.85f))))
                            .clickable(role = Role.Button) { vm.togglePlay() }
                            .semantics { contentDescription = if (playing) "stop" else "play" },
                        contentAlignment = Alignment.Center,
                    ) { GlyphIcon(if (playing) Glyph.STOP else Glyph.PLAY, if (playing) C.bg else C.onBrass, size = 34.dp) }
                }
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    StudioButton(Modifier.fillMaxWidth(), glyph = Glyph.SONG, label = stringResource(R.string.home_open_song)) { vm.tab(Screen.ARRANGE) }
                    StudioButton(Modifier.fillMaxWidth(), glyph = Glyph.MIXER, label = stringResource(R.string.tab_mix)) { vm.tab(Screen.MIX) }
                }
            }
            Spacer(Modifier.height(12.dp))
            // spectrum ribbon
            Canvas(Modifier.fillMaxWidth().height(44.dp)) {
                @Suppress("UNUSED_EXPRESSION") tick
                val n = smooth.size
                val w = size.width / n
                for (i in 0 until n) {
                    val h = max(2f, smooth[i] * size.height)
                    drawRoundRect(Brush.verticalGradient(listOf(C.brass, C.copper.copy(alpha = 0.6f)), size.height - h, size.height),
                        Offset(i * w + 1.5f, size.height - h), Size(w - 3f, h), CornerRadius(2f))
                }
            }
        }
    }
}

@Composable
private fun QuickTiles(vm: StudioViewModel, columns: Int) {
    data class Tile(val glyph: Glyph, val title: Int, val desc: Int, val action: () -> Unit, val accent: Color)
    val micGate = rememberMicGate(vm)
    val tiles = listOf(
        Tile(Glyph.SONG, R.string.home_wizard, R.string.home_wizard_sub, { vm.navigate(Screen.SONGWIZARD) }, C.brass),
        Tile(Glyph.MIC, R.string.home_hum, R.string.home_hum_desc, { vm.navigate(Screen.HUM) }, C.copper),
        Tile(Glyph.KEYS, R.string.home_live, R.string.home_live_desc, { vm.navigate(Screen.LIVE) }, C.sage),
        Tile(Glyph.DRUMS, R.string.home_rhythms, R.string.home_rhythms_desc, { vm.openRhythms() }, C.copper),
        Tile(Glyph.WAVE, R.string.home_tuning, R.string.home_tuning_desc, { vm.navigate(Screen.TUNING) }, C.sage),
        Tile(Glyph.SPARK, R.string.home_compose, R.string.home_compose_desc, { vm.navigate(Screen.COMPOSE) }, C.brass),
        Tile(Glyph.WAVE, R.string.home_mine, R.string.home_mine_desc, { vm.navigate(Screen.MY_INSTRUMENTS) }, C.copper),
        Tile(Glyph.MIC, R.string.home_record, R.string.home_record_desc, {
            if (vm.recordTarget()?.type == studio.nigun.model.TrackType.AUDIO) micGate { vm.toggleRecord() } else vm.addAudioTrack()
            vm.tab(Screen.ARRANGE)
        }, C.record),
    )
    FlowRowCompat(tiles.size, minCell = 168.dp) { i ->
        val t = tiles[i]
        Row(
            Modifier.fillMaxWidth().padding(4.dp).heightIn(min = 84.dp).clip(studio.nigun.ui.theme.Shapes.large).background(C.panel)
                .border(1.dp, C.rim, studio.nigun.ui.theme.Shapes.large).clickable(role = Role.Button) { t.action() }.padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(Modifier.size(42.dp).clip(studio.nigun.ui.theme.Shapes.medium).background(t.accent.copy(alpha = 0.16f)), contentAlignment = Alignment.Center) {
                GlyphIcon(t.glyph, t.accent, size = 24.dp)
            }
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(stringResource(t.title), color = C.text, style = MaterialTheme.typography.titleSmall, maxLines = 2)
                Text(stringResource(t.desc), color = C.text2, style = MaterialTheme.typography.bodySmall, maxLines = 3)
            }
        }
    }
}

@Composable
fun InstrumentCard(pr: Preset, hebrew: Boolean, size: Dp = 132.dp, onClick: () -> Unit) {
    val name = pr.name(hebrew)
    Column(
        Modifier.width(size).clip(studio.nigun.ui.theme.Shapes.large).background(C.panel).border(1.dp, C.rim, studio.nigun.ui.theme.Shapes.large)
            .clickable(role = Role.Button) { onClick() }.semantics { contentDescription = name }.padding(10.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(Modifier.fillMaxWidth().aspectRatio(1.1f).clip(studio.nigun.ui.theme.Shapes.medium)
            .background(Brush.radialGradient(listOf(C.brass.copy(alpha = 0.14f), Color.Transparent))), contentAlignment = Alignment.Center) {
            InstrumentArt(pr.instrumentId, Modifier.fillMaxSize().padding(6.dp))
        }
        Spacer(Modifier.height(6.dp))
        Text(name, color = C.text, style = MaterialTheme.typography.labelLarge, maxLines = 3, overflow = TextOverflow.Ellipsis,
            textAlign = androidx.compose.ui.text.style.TextAlign.Center)
    }
}
