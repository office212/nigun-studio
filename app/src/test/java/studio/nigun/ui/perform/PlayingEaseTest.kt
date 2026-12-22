package studio.nigun.ui.perform

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.junit4.ComposeContentTestRule
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.onLast
import androidx.compose.ui.text.TextLayoutResult
import com.github.takahirom.roborazzi.RoborazziOptions
import com.github.takahirom.roborazzi.RoborazziTaskType
import com.github.takahirom.roborazzi.captureRoboImage
import java.io.File
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import studio.nigun.Screen
import studio.nigun.arranger.ArrangerControllerImpl
import studio.nigun.ui.StudioApp
import studio.nigun.ui.StudioHarness
import studio.nigun.ui.theme.LiveUi
import studio.nigun.ui.theme.NigunTheme

/**
 * How easy it is to play (docs/PLAYING_EASE.md): the Play screen at the Galaxy S25 Ultra's size, measured the
 * same way before and after a change. Screenshots go to docs/screenshots/ease/<phase>-<tag>-<theme>-<state>.png
 * (phase from the EASE_PHASE environment variable, "after" by default) and the numbers to
 * build/ease/<phase>-<tag>.txt:
 *  - taps from a cold start to the first note, to the band playing, to another instrument (one in the quick
 *    list, and one used before that is not), to another maqam (from a western style, and within a maqam);
 *  - every touch target on the Play screen (dp and mm) and how many are under 48 dp;
 *  - how many controls and how many text labels are on screen at once, and the smallest text;
 *  - the keyboard's size and its share of the screen;
 *  - the octave buttons' order against the keys (the keys always run low to high left to right).
 * The flows are performed with real clicks and checked, so a count is what a player would do.
 */
object PlayingEase {
    private const val MM_PER_DP = PlayLayoutS25.MM_PER_DP
    private val phase = System.getenv("EASE_PHASE") ?: "after"
    private val shots = File("../docs/screenshots/ease").apply { mkdirs() }
    private val reportDir = File("build/ease").apply { mkdirs() }

    fun run(rule: ComposeContentTestRule, tag: String) {
        LiveUi.enabled = false
        val out = StringBuilder()
        fun say(s: String) { out.appendLine(s); println("  $s") }
        val h = StudioHarness()
        val arr = h.vm.arranger as ArrangerControllerImpl
        var dark by mutableStateOf(true)
        rule.setContent { NigunTheme(dark) { StudioApp(h.vm) } }
        rule.waitForIdle()
        fun snap(name: String) {
            arr.refreshState(); rule.waitForIdle()
            rule.onAllNodes(androidx.compose.ui.test.isRoot()).onLast().captureRoboImage(File(shots, "$phase-$tag-$name.png").path, roborazziOptions = RoborazziOptions(taskType = RoborazziTaskType.Record))
        }
        val d = rule.density.density
        fun dp(px: Float) = px / d

        say("== $phase, $tag ==")
        // ---------------------------------------------------------------- a first run (the guide is on)
        assertEquals("the app opens on the Play screen", Screen.PERFORM, h.vm.ui.value.screen)
        val keysAtLaunch = rule.onAllNodesWithTag("perform.keys").fetchSemanticsNodes().isNotEmpty()
        say("cold start -> first note: ${if (keysAtLaunch) 0 else -1} taps before a key can be played (keyboard on screen at launch: $keysAtLaunch)")
        snap("dark-first-run")
        dark = false; snap("light-first-run"); dark = true
        h.vm.prefs.onboardingDone = true
        // the guide is a remembered state of the screen: start the screen again as a returning player sees it
        h.vm.navigate(Screen.HOME); rule.waitForIdle(); h.vm.navigate(Screen.PERFORM); rule.waitForIdle()
        snap("dark-play"); dark = false; snap("light-play"); dark = true

        // ---------------------------------------------------------------- what is on the screen
        val root = rule.onRoot().fetchSemanticsNode().boundsInRoot
        val clickable = rule.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsActions.OnClick), useUnmergedTree = false).fetchSemanticsNodes()
            .filter { it.boundsInRoot.overlaps(root) && it.boundsInRoot.width > 0f }
        fun name(n: SemanticsNode): String = n.config.getOrNull(SemanticsProperties.TestTag)
            ?: n.config.getOrNull(SemanticsProperties.ContentDescription)?.firstOrNull()
            ?: n.config.getOrNull(SemanticsProperties.Text)?.joinToString()
            ?: n.children.firstNotNullOfOrNull { c -> c.config.getOrNull(SemanticsProperties.Text)?.joinToString() } ?: "?"
        val small = clickable.filter { minOf(dp(it.boundsInRoot.width), dp(it.boundsInRoot.height)) < 47.5f }
        val minSide = clickable.minOf { minOf(dp(it.boundsInRoot.width), dp(it.boundsInRoot.height)) }
        say(String.format("tap targets on screen: %d (plus the keyboard, bend wheel and sustain); under 48 dp: %d; smallest side %.0f dp = %.1f mm",
            clickable.size, small.size, minSide, minSide * MM_PER_DP))
        small.sortedBy { minOf(it.boundsInRoot.width, it.boundsInRoot.height) }.forEach {
            say(String.format("    small: %-34s %3.0f x %3.0f dp (%.1f x %.1f mm)", name(it).take(34), dp(it.boundsInRoot.width), dp(it.boundsInRoot.height),
                dp(it.boundsInRoot.width) * MM_PER_DP, dp(it.boundsInRoot.height) * MM_PER_DP))
        }
        val texts = rule.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsActions.GetTextLayoutResult)).fetchSemanticsNodes().filter { it.boundsInRoot.overlaps(root) }
        var smallest = 99f; var smallestText = ""; var under12 = 0
        for (n in texts) {
            val rs = ArrayList<TextLayoutResult>()
            n.config.getOrNull(SemanticsActions.GetTextLayoutResult)?.action?.invoke(rs)
            val sp = rs.firstOrNull()?.layoutInput?.style?.fontSize?.value ?: continue
            if (sp < 12f) under12++
            if (sp < smallest) { smallest = sp; smallestText = n.config.getOrNull(SemanticsProperties.Text)?.joinToString() ?: "?" }
        }
        say(String.format("text labels on screen: %d; under 12 sp: %d; smallest %.1f sp (\"%s\")", texts.size, under12, smallest, smallestText.take(40)))
        val keys = rule.onAllNodesWithTag("perform.keys").fetchSemanticsNodes().firstOrNull()?.boundsInRoot
        if (keys != null) say(String.format("keyboard: %.0f x %.0f dp (%.0f x %.0f mm), %.0f%% of the screen height, %.1f white keys of %.1f mm",
            dp(keys.width), dp(keys.height), dp(keys.width) * MM_PER_DP, dp(keys.height) * MM_PER_DP, keys.height / root.height * 100,
            h.vm.perform.window.visible, dp(keys.width) / h.vm.perform.window.visible * MM_PER_DP))
        val hint = rule.onAllNodesWithTag("pf.hint").fetchSemanticsNodes().firstOrNull()?.boundsInRoot
        say("a hint lies over the keys: ${hint != null && keys != null && hint.overlaps(keys)}")
        val down = rule.onNodeWithTag("pf.octDown").fetchSemanticsNode().boundsInRoot
        val up = rule.onNodeWithTag("pf.octUp").fetchSemanticsNode().boundsInRoot
        say("octave buttons: up is ${if (up.left > down.left) "right" else "left"} of down (the keys go up to the right)")

        // ---------------------------------------------------------------- the first note: the hint makes room
        rule.onNodeWithTag("perform.keys").performTouchInput { down(center) }; rule.waitForIdle()
        rule.onNodeWithTag("perform.keys").performTouchInput { up() }; rule.waitForIdle()
        val hintAfter = rule.onAllNodesWithTag("pf.hint").fetchSemanticsNodes().isNotEmpty()
        val keysAfter = rule.onAllNodesWithTag("perform.keys").fetchSemanticsNodes().first().boundsInRoot
        say(String.format("after the first note: hint on screen %s; keyboard %.0f dp high, %.0f%% of the screen height", hintAfter, dp(keysAfter.height), keysAfter.height / root.height * 100))
        // sustain: slide off it and it stays on; a tap lets it go
        rule.onNodeWithTag("pf.sustain").performTouchInput { down(center); moveBy(androidx.compose.ui.geometry.Offset(0f, -40f * density)); up() }; rule.waitForIdle()
        val latched = rule.onNodeWithTag("pf.sustain").fetchSemanticsNode().config.getOrNull(SemanticsProperties.StateDescription)
        rule.onNodeWithTag("pf.sustain").performTouchInput { down(center); up() }; rule.waitForIdle()
        val released = rule.onNodeWithTag("pf.sustain").fetchSemanticsNode().config.getOrNull(SemanticsProperties.StateDescription)
        say("sustain: slide off -> \"$latched\"; then a tap -> \"$released\"")

        // the More drawer, where the rarely changed settings live (and the keyboard-layout switch in portrait outside a maqam)
        rule.onNodeWithTag("pf.more").performClick(); rule.waitForIdle()
        val layoutHint = androidx.test.core.app.ApplicationProvider.getApplicationContext<android.content.Context>().getString(studio.nigun.R.string.pf_layout_hint)
        rule.onNodeWithTag("pf.drawer", useUnmergedTree = true).performScrollToNode(androidx.compose.ui.test.hasText(layoutHint)); rule.waitForIdle()
        snap("dark-more")
        androidx.test.espresso.Espresso.pressBackUnconditionally(); rule.waitForIdle()

        // ---------------------------------------------------------------- flows, counted click by click
        var taps = 0
        // in the maqam sheet a button can be below its fold (landscape): the player scrolls to it (counted as no tap)
        fun tap(t: String) { rule.onNodeWithTag(t).let { if (t.startsWith("mod.")) it.performScrollTo() else it }.performClick(); rule.waitForIdle(); taps++ }
        fun tapDesc(desc: String) { rule.onNode(SemanticsMatcher.expectValue(SemanticsProperties.ContentDescription, listOf(desc))).performClick(); rule.waitForIdle(); taps++ }

        taps = 0; tap("pf.start"); h.render(0.3); arr.refreshState()
        assertTrue("the band plays", arr.ui.value.running != 0)
        say("cold start -> band playing: $taps tap (Start; or one scene)")
        tap("pf.start"); h.render(0.2)

        // another instrument from the quick list
        taps = 0; tap("pf.instrument"); tapDesc(studio.nigun.instruments.Presets.byId("world.qanun")!!.name(h.vm.ui.value.hebrew))
        assertEquals("world.qanun", h.vm.perform.melodyPresetId)
        say("change instrument (one of the quick list): $taps taps")
        // an instrument played before, not in the quick list: violin.arabic, used earlier, then piano again
        h.vm.perform.setMelodyPreset("violin.arabic"); h.vm.perform.setMelodyPreset("piano.grand"); rule.waitForIdle()
        taps = 0; tap("pf.instrument")
        val violin = studio.nigun.instruments.Presets.byId("violin.arabic")!!.name(h.vm.ui.value.hebrew)
        val inFirst = rule.onAllNodes(SemanticsMatcher.expectValue(SemanticsProperties.ContentDescription, listOf(violin))).fetchSemanticsNodes().isNotEmpty()
        if (!inFirst) {
            // its family tab, then the tile (scrolling the grid to it if needed)
            val ctx = androidx.test.core.app.ApplicationProvider.getApplicationContext<android.content.Context>()
            val fam = studio.nigun.instruments.Presets.byId("violin.arabic")!!.family
            val res = ctx.resources.getIdentifier("fam_${fam.name}", "string", ctx.packageName)
            rule.onNode(androidx.compose.ui.test.hasText(ctx.getString(res))).performScrollTo().performClick(); rule.waitForIdle(); taps++
        }
        val tile = SemanticsMatcher.expectValue(SemanticsProperties.ContentDescription, listOf(violin))
        var scrolls = 0
        if (rule.onAllNodes(tile).fetchSemanticsNodes().isEmpty()) {
            rule.onAllNodes(androidx.compose.ui.test.hasScrollToNodeAction()).onLast().performScrollToNode(tile); rule.waitForIdle(); scrolls++
        }
        rule.onNode(tile).performClick(); rule.waitForIdle(); taps++
        assertEquals("violin.arabic", h.vm.perform.melodyPresetId)
        say("change instrument back to one used before (not in the quick list): $taps taps" + if (scrolls > 0) " and $scrolls scroll" else "")
        h.vm.perform.setMelodyPreset("piano.grand"); rule.waitForIdle()

        // ---- the maqam button (every style): any maqam in 2 taps with the instrument kept, the keys retuned at once
        h.render(0.3); arr.refreshState(); rule.waitForIdle()   // the band's state (the UI's polling is off in tests)
        assertEquals("the band is stopped", 0, arr.ui.value.running)
        val preset = h.vm.perform.melodyPresetId
        val fromScale = h.project.scale
        if (rule.onAllNodesWithTag("pf.modulate").fetchSemanticsNodes().isEmpty()) say("maqam button: not on screen in a western style")
        else {
            taps = 0; tap("pf.modulate"); tap("mod.to.bayati")
            val e = h.project.tuning()[4]
            assertEquals(studio.nigun.model.ScaleType.MAQAM_BAYATI, h.project.scale)
            assertEquals("the instrument stays", preset, h.vm.perform.melodyPresetId)
            val marks = rule.onAllNodesWithTag("perform.keys").fetchSemanticsNodes().firstOrNull()?.config?.getOrNull(SemanticsProperties.StateDescription)
            say(String.format("%s -> Bayati from the Play screen, band stopped: %d taps (the maqam button, Bayati); instrument kept; E retuned to %+.0f c at once; keys marked: %s",
                fromScale, taps, e, marks ?: "none"))
            taps = 0; tap("pf.modulate"); tap("mod.scale.MINOR")
            assertEquals(studio.nigun.model.ScaleType.MINOR, h.project.scale)
            say("Bayati -> a plain minor scale: $taps taps")
            // Alf Leila wa Leila: Farahfaza (Nahawand on G), then Rast and Bayati and back, while the band plays
            taps = 0; tap("pf.modulate"); tap("mod.to.farahfaza")
            assertEquals(studio.nigun.model.ScaleType.MAQAM_FARAHFAZA, h.project.scale)
            assertEquals("Farahfaza sits on G by itself", 7, h.project.keyRoot)
            tap("pf.modulate"); val noQt = rule.onAllNodesWithTag("mod.noQuarters").fetchSemanticsNodes().isNotEmpty()
            snap("dark-maqam-sheet")
            androidx.test.espresso.Espresso.pressBackUnconditionally(); rule.waitForIdle()
            say("-> Farahfaza: 2 taps, tonic G set by itself; the sheet says it has no quarter tones: $noQt")
            rule.onNodeWithTag("pf.start").performClick(); rule.waitForIdle(); h.render(0.5); arr.refreshState()
            for (to in listOf("rast", "farahfaza", "bayati", "farahfaza")) {
                taps = 0; tap("pf.modulate"); tap("mod.to.$to")
                val a = h.render(2 * 4 * 60.0 / h.project.tempo + 0.3).first
                arr.refreshState(); rule.waitForIdle()
                var run = 0; var best = 0
                for (i in 0 until a.size / 480) { if (studio.nigun.ui.StudioHarness.rms(a, i * 480, (i + 1) * 480) < 1e-4) { run++; best = maxOf(best, run) } else run = 0 }
                val now = h.vm.perform.currentMaqam()?.id
                say(String.format("band playing -> %s: %d taps, landed in %s on %s, longest silence %d ms", to, taps, now,
                    studio.nigun.model.NOTE_NAMES_SHARP[h.project.keyRoot], best * 10))
                assertEquals(to, now)
                assertTrue("no gap", best * 10 <= 20)
            }
            rule.onNodeWithTag("pf.start").performClick(); rule.waitForIdle(); h.render(0.3); arr.refreshState(); rule.waitForIdle()
            // the tuning school in the same sheet (Bayati on D: its E½♭ in each school)
            tap("pf.modulate"); tap("mod.to.bayati"); val lev = h.project.tuning()[4]
            tap("pf.modulate"); taps = 0; tap("mod.school.EGYPTIAN")
            say(String.format("tuning school -> Egyptian: %d tap in the maqam sheet (%s); Bayati's E½♭ %+.1f c (Levantine) -> %+.1f c (Egyptian)", taps, h.project.school, lev, h.project.tuning()[4]))
            androidx.test.espresso.Espresso.pressBackUnconditionally(); rule.waitForIdle()
            h.vm.setKey(9, studio.nigun.model.ScaleType.MINOR); rule.waitForIdle()
        }

        // to a maqam from a western style, keeping the band and the instrument: the style picker's maqam filter
        taps = 0; tap("pf.style")
        val ctx = androidx.test.core.app.ApplicationProvider.getApplicationContext<android.content.Context>()
        val bayati = studio.nigun.ui.theme.Names.withArabic(ctx.getString(ctx.resources.getIdentifier("scale_MAQAM_BAYATI", "string", ctx.packageName)), studio.nigun.model.Maqamat.forScale(studio.nigun.model.ScaleType.MAQAM_BAYATI)?.nameAr)
        rule.onNode(androidx.compose.ui.test.hasText(bayati)).performScrollTo().performClick(); rule.waitForIdle(); taps++
        val style = studio.nigun.arranger.StyleLibrary.all.first { it.scale == studio.nigun.model.ScaleType.MAQAM_BAYATI }
        rule.onNode(androidx.compose.ui.test.hasText(if (h.vm.ui.value.hebrew) style.nameHe else style.nameEn)).performClick(); rule.waitForIdle(); taps++
        say("western style -> a maqam style (Bayati), instrument kept: $taps taps; or 1 tap on a maqam scene (instrument and band change with it)")
        // within a maqam: the modulation button
        rule.onNodeWithTag("scene.scene.rast").performClick(); rule.waitForIdle()
        // ---- Rast (the app's core case): the keyboard's share and the control rows above it, band playing and stopped
        fun rastLayout(state: String) {
            arr.refreshState(); rule.waitForIdle()
            val kb = (rule.onAllNodesWithTag("perform.keys").fetchSemanticsNodes().firstOrNull()
                ?: rule.onAllNodesWithTag("perform.maqamKeys").fetchSemanticsNodes().firstOrNull())?.boundsInRoot ?: return say("Rast $state: no keyboard found")
            val above = rule.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsActions.OnClick)).fetchSemanticsNodes()
                .map { it.boundsInRoot }.filter { it.width > 0f && it.bottom <= kb.top + 1f && it.top >= root.top - 1f }
                .sortedBy { it.top }
            // rows: vertical bands of tap targets (targets whose heights overlap are one row)
            var rows = 0; var bottom = -1f
            for (r in above) { if (r.top >= bottom - 1f) { rows++; bottom = r.bottom } else bottom = maxOf(bottom, r.bottom) }
            val shown = h.vm.perform.chordPadShown
            say(String.format("Rast, %s: keyboard %.0f dp high = %.0f%% of the screen height (%.0f mm), %d control rows above it (chord buttons %s)",
                state, dp(kb.height), kb.height / root.height * 100, dp(kb.height) * MM_PER_DP, rows, if (shown) "shown" else "hidden"))
        }
        rastLayout("band playing")
        snap("dark-rast-playing"); dark = false; snap("light-rast-playing"); dark = true
        taps = 0
        val modOnScreen = rule.onAllNodesWithTag("pf.modulate").fetchSemanticsNodes().isNotEmpty()
        if (modOnScreen) {
            tap("pf.modulate"); val to = h.vm.perform.modulationSuggestions().first().id; tap("mod.to.$to")
            say("maqam -> another maqam while the band plays: $taps taps (the maqam button, the new maqam)")
        } else say("maqam -> another maqam: the maqam button is not on screen (More, Modulate)")
        snap("dark-rast")
        rule.onNodeWithTag("pf.start").performClick(); rule.waitForIdle()
        rastLayout("band stopped")

        File(reportDir, "$phase-$tag.txt").writeText(out.toString())
        LiveUi.enabled = true
    }
}

@RunWith(RobolectricTestRunner::class) @GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "he-w891dp-h411dp-land-560dpi")
class PlayingEaseHeLandTest { @get:Rule val rule = createComposeRule(); @After fun r() { LiveUi.enabled = true }; @Test fun measure() = PlayingEase.run(rule, "he-land") }

@RunWith(RobolectricTestRunner::class) @GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "he-w411dp-h891dp-port-560dpi")
class PlayingEaseHePortTest { @get:Rule val rule = createComposeRule(); @After fun r() { LiveUi.enabled = true }; @Test fun measure() = PlayingEase.run(rule, "he-port") }

@RunWith(RobolectricTestRunner::class) @GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "en-w891dp-h411dp-land-560dpi")
class PlayingEaseEnLandTest { @get:Rule val rule = createComposeRule(); @After fun r() { LiveUi.enabled = true }; @Test fun measure() = PlayingEase.run(rule, "en-land") }

@RunWith(RobolectricTestRunner::class) @GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "en-w411dp-h891dp-port-560dpi")
class PlayingEaseEnPortTest { @get:Rule val rule = createComposeRule(); @After fun r() { LiveUi.enabled = true }; @Test fun measure() = PlayingEase.run(rule, "en-port") }
