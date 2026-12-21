package studio.nigun.camera

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import com.github.takahirom.roborazzi.RoborazziOptions
import com.github.takahirom.roborazzi.RoborazziTaskType
import com.github.takahirom.roborazzi.captureRoboImage
import java.io.File
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import studio.nigun.model.Project
import studio.nigun.model.ScaleType
import studio.nigun.ui.screens.Overlay
import studio.nigun.ui.screens.ReadinessView
import studio.nigun.ui.screens.airKeyName
import studio.nigun.ui.theme.C
import studio.nigun.ui.theme.LiveUi
import studio.nigun.ui.theme.NigunTheme

/**
 * What the Air screen draws over the camera at the moment of a hit, from the recorded fixture replayed through the
 * engine (keys in Rast, scale keys): the keyboard line, key names with their quarter-tone signs, the struck key's
 * flash, the finger that is down, and the readiness strip. The camera picture is a plain gradient stand-in (there is
 * no camera in a JVM test); the fps in the strip is measured from the fixture's frame times, the light and detection
 * numbers are example values. docs/screenshots/air/.
 */
@RunWith(RobolectricTestRunner::class) @GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w412dp-h891dp-port-xxhdpi")
class AirOverlayShotTest {
    @get:Rule val rule = createComposeRule()
    private val out = File("../docs/screenshots/air").apply { mkdirs() }

    @After fun restore() { LiveUi.enabled = true }

    private fun hitSnapshot(): Pair<AirSnapshot, LatencyView> {
        val text = javaClass.classLoader!!.getResource("air/three_taps.lm")!!.readText()
        val frames = LandmarkLog.parse(text)
        val sink = object : NoteSink {
            override fun noteOn(note: Int, velocity: Float) {}
            override fun noteOff(note: Int) {}
            override fun bend(semis: Float) {}
            override fun expression(v: Float) {}
            override fun mod(v: Float) {}
            override fun schedule(delayMs: Long, action: () -> Unit) = action()
        }
        val e = GestureEngine(sink).apply { minConfidence = 0f; key = MusicKey(0, ScaleType.MAQAM_RAST) }
        e.setInstrument(KeysInstrument().apply { scaleAware = true; octaves = 1; lookaheadMs = 20f })
        val stats = LatencyStats()
        var best: AirSnapshot? = null; var lat = LatencyView()
        var hits = 0
        frames.forEachIndexed { i, f ->
            if (i == 1) e.requestCalibration()
            val s = e.process(f)
            lat = stats.add(FrameTiming(f.tNanos, 2_000_000L, 18_000_000L, 50_000L))
            val o = s.overlay as KeysOverlay
            if (o.flashes.values.any { it > 0.99f }) hits++
            // the second tap, a frame after the strike: flash still bright, finger down
            if (hits == 2 && best == null && o.down.any { it.note >= 0 }) best = s
        }
        return best!! to lat
    }

    private fun shot(hebrew: Boolean, name: String) {
        LiveUi.enabled = false
        val (snap, lat) = hitSnapshot()
        val tuning = Project(id = "t", name = "t", scale = ScaleType.MAQAM_RAST).tuning()
        val now = 100_000L
        val diag = DiagState(permission = PermState.GRANTED, providerReady = true, lenses = listOf(LensDiag("1", true, 2.2f, "FULL", "[15,30] [30,30]", false, true)), boundAtMs = now - 5000, firstFrameAtMs = now - 4000,
            lastFrameAtMs = now - 20, model = ModelState.READY, framesSent = 300, results = 300, lastResultAtMs = now - 20,
            luma = 104f, contrast = 41f, inFps = lat.fps, hands = 1, lastHandAtMs = now - 20)
        val items = AirReadiness.compute(diag, lat, snap, true, now)
        val o = snap.overlay as KeysOverlay
        assertTrue(o.flashes.isNotEmpty() && o.down.any { it.note >= 0 })
        rule.setContent {
            val cfg = androidx.compose.ui.platform.LocalConfiguration.current
            NigunTheme(true) {
                Column(Modifier.fillMaxSize().background(C.bg)) {
                    Box(Modifier.fillMaxWidth().aspectRatio(1f).background(Brush.verticalGradient(listOf(Color(0xFF2A2622), Color(0xFF4A4038), Color(0xFF6B5B4C))))) {
                        Overlay(snap, Modifier.fillMaxSize()) { n -> airKeyName(n, tuning, hebrew) }
                    }
                    ReadinessView(items, o, tuning)
                }
            }
        }
        rule.waitForIdle()
        rule.onRoot().captureRoboImage(File(out, "$name.png").path, roborazziOptions = RoborazziOptions(taskType = RoborazziTaskType.Record))
    }

    @Test fun keysHitInRastEnglish() = shot(false, "air-keys-hit-rast-en")
    @Config(qualifiers = "he-w412dp-h891dp-port-xxhdpi") @Test fun keysHitInRastHebrew() = shot(true, "air-keys-hit-rast-he")
}
