package studio.nigun.ui.play

import androidx.compose.ui.test.junit4.createComposeRule
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "en-w411dp-h860dp-port-xhdpi")
class PlayScreenshotPortraitTest {
    @get:Rule val rule = createComposeRule()
    @Test fun allInstrumentsPortrait() = PlayShots.shoot(rule, "port")
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "en-w860dp-h411dp-land-xhdpi")
class PlayScreenshotLandscapeTest {
    @get:Rule val rule = createComposeRule()
    @Test fun allInstrumentsLandscape() = PlayShots.shoot(rule, "land")
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "iw-w411dp-h860dp-port-xhdpi")
class PlayScreenshotHebrewTest {
    @get:Rule val rule = createComposeRule()
    @Test fun hebrewPortrait() = PlayShots.shoot(rule, "he-port", listOf("darbuka", "oud", "qanun", "organ.tonewheel", "drumkit"))
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "en-w411dp-h860dp-port-xhdpi")
class PlayScreenshotPadsTest {
    @get:Rule val rule = createComposeRule()
    @Test fun padsAndKeys() = PlayShots.shoot(rule, "port", listOf("darbuka", "drumkit", "oud", "riq"), pads = true)
}
