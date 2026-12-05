package io.github.gthclde.veneer.screenshots

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import coil3.annotation.ExperimentalCoilApi
import coil3.compose.LocalAsyncImagePreviewHandler
import com.github.takahirom.roborazzi.captureRoboImage
import io.github.gthclde.veneer.player.Chapter
import io.github.gthclde.veneer.player.Phase
import io.github.gthclde.veneer.player.PlayQueue
import io.github.gthclde.veneer.player.PlayerState
import io.github.gthclde.veneer.player.QueueItem
import io.github.gthclde.veneer.player.VideoDetails
import io.github.gthclde.veneer.ui.AppScreen
import io.github.gthclde.veneer.ui.LocalPlaylistPicker
import io.github.gthclde.veneer.ui.Navigator
import io.github.gthclde.veneer.ui.PlaylistPicker
import io.github.gthclde.veneer.ui.VeneerTheme
import io.github.gthclde.veneer.web.CommentsEntry
import io.github.gthclde.veneer.web.RemoteVideo
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.File
import java.time.LocalDate

/**
 * The screenshots for the store listings (F-Droid reads them from fastlane/metadata), drawn
 * from the app's real screens with made-up sample content. Run with -Pveneer.screenshots=true.
 */
@RunWith(RobolectricTestRunner::class)
// A Pixel-sized phone. A plain Application: Veneer's own starts Gecko, WorkManager and the
// feed refresh.
@Config(sdk = [37], qualifiers = "en-rUS-w412dp-h915dp-420dpi", application = android.app.Application::class)
class StoreScreenshots {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    private lateinit var world: SampleWorld

    @Before
    fun setUp() {
        world = SampleWorld(RuntimeEnvironment.getApplication())
        world.fill()
    }

    @OptIn(ExperimentalCoilApi::class)
    private fun show(dark: Boolean = true, navigator: Navigator = Navigator()) {
        compose.setContent {
            Sample(dark) {
                AppScreen(
                    player = world.player,
                    settings = world.settings,
                    subscriptions = world.subscriptions,
                    searchHistory = world.searchHistory,
                    watchHistory = world.history,
                    playlists = world.playlists,
                    refresher = world.refresher,
                    http = world.http,
                    navigator = navigator,
                    pictureInPicture = false,
                    landscape = false,
                    fullscreen = false,
                    onToggleFullscreen = {},
                    onPlayerExpandedChange = {},
                    onPlayerBounds = {},
                    onOpenDiagnostics = {},
                    onImport = {},
                )
            }
        }
        compose.waitForIdle()
    }

    private fun capture(name: String, locale: String = "en-US") {
        compose.waitForIdle()
        val dir = File(System.getProperty("veneer.screenshotDir")!!, "$locale/images/phoneScreenshots").also { it.mkdirs() }
        compose.onRoot().captureRoboImage(File(dir, "$name.png").path)
    }

    private fun play() {
        val video = world.playing
        val item = QueueItem(uid = 1, videoId = video.id, title = video.title, channelName = video.channelName, durationSeconds = video.durationSeconds)
        val related = world.feed.drop(1).take(6).map {
            RemoteVideo(it.id, it.title, it.channelId, it.channelName, it.durationSeconds, isLive = false, isShort = false, viewsText = null, publishedText = null)
        }
        world.player.showForScreenshot(
            PlayerState(
                queue = PlayQueue().replaced(listOf(item) + world.feed.drop(2).take(3).mapIndexed { i, v -> QueueItem(uid = 2L + i, videoId = v.id, title = v.title, channelName = v.channelName, durationSeconds = v.durationSeconds) }),
                phase = Phase.Playing,
                title = video.title,
                channelName = video.channelName,
                channelId = video.channelId,
                positionSec = 534.0,
                durationSec = video.durationSeconds!!.toDouble(),
                details = VideoDetails(
                    description = "Two old satellite dishes, a bit of copper and a lot of patience: this is how the backyard " +
                        "radio telescope came together, and what it can hear from the Milky Way.",
                    viewCount = 184_312,
                    publishDate = LocalDate.now().minusDays(2),
                    chapters = listOf(
                        Chapter("Why build one", 0),
                        Chapter("The dishes", 95),
                        Chapter("Feed horn and amplifier", 412),
                        Chapter("First light: the hydrogen line", 860),
                        Chapter("What's next", 1310),
                    ),
                    related = related,
                    comments = CommentsEntry(countText = "1.2K", top = "sample", newest = "sample", message = null),
                ),
            ),
        )
    }

    @Test
    fun feed() {
        play()
        show()
        // Back lowers the player to the mini bar above the feed.
        compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }
        compose.mainClock.advanceTimeBy(2_000)
        capture("1_feed")
    }

    @Test
    fun player() {
        play()
        show()
        capture("2_player")
    }

    @Test
    fun subscriptions() {
        show()
        compose.onNodeWithText("Subscriptions").performClick()
        capture("3_subscriptions")
    }

    @Test
    fun playlists() {
        show()
        compose.onNodeWithText("Playlists").performClick()
        capture("4_playlists")
    }

    @Test
    fun feedLight() {
        show(dark = false)
        capture("5_feed_light")
    }
}

/** The app's theme, the sample pictures, and previews' stand-in for the browser view. */
@OptIn(ExperimentalCoilApi::class)
@Composable
private fun Sample(dark: Boolean, content: @Composable () -> Unit) {
    VeneerTheme(dark = dark) {
        CompositionLocalProvider(
            LocalInspectionMode provides true,
            LocalAsyncImagePreviewHandler provides SampleImages.handler,
            LocalPlaylistPicker provides PlaylistPicker(),
            content = content,
        )
    }
}
