package io.github.gthclde.veneer.screenshots

import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

/**
 * The screenshots for the store listings (F-Droid reads them from fastlane/metadata), drawn
 * from the app's real screens with made-up sample content. Run with -Pveneer.screenshots=true.
 */
@RunWith(RobolectricTestRunner::class)
// A Pixel-sized phone. A plain Application: Veneer's own starts Gecko, WorkManager and the
// feed refresh.
@Config(sdk = [37], qualifiers = "en-rUS-w412dp-h915dp-420dpi", application = android.app.Application::class)
class StoreScreenshots : ScreenshotBase() {
    private val dir = File(System.getProperty("veneer.screenshotDir")!!, "en-US/images/phoneScreenshots")

    @Test
    fun feed() {
        val world = world()
        play(world)
        show(world)
        // Back lowers the player to the mini bar above the feed.
        back()
        capture(dir, "1_feed")
    }

    @Test
    fun player() {
        val world = world()
        play(world)
        show(world)
        revealControls()
        capture(dir, "2_player")
    }

    @Test
    fun subscriptions() {
        show(world())
        compose.onNodeWithText("Subscriptions").performClick()
        capture(dir, "3_subscriptions")
    }

    @Test
    fun playlists() {
        show(world())
        compose.onNodeWithText("Playlists").performClick()
        capture(dir, "4_playlists")
    }

    @Test
    fun feedLight() {
        show(world(), dark = false)
        capture(dir, "5_feed_light")
    }
}
