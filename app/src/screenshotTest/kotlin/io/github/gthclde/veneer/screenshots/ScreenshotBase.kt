package io.github.gthclde.veneer.screenshots

import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.State
import androidx.activity.ComponentActivity
import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.Density
import coil3.annotation.ExperimentalCoilApi
import coil3.compose.LocalAsyncImagePreviewHandler
import com.github.takahirom.roborazzi.captureRoboImage
import io.github.gthclde.veneer.R
import io.github.gthclde.veneer.player.Chapter
import io.github.gthclde.veneer.player.Phase
import io.github.gthclde.veneer.player.PlayQueue
import io.github.gthclde.veneer.player.PlayerState
import io.github.gthclde.veneer.player.QueueItem
import io.github.gthclde.veneer.player.VideoDetails
import io.github.gthclde.veneer.exporter.ExportController
import io.github.gthclde.veneer.importer.ImportController
import io.github.gthclde.veneer.ui.AppScreen
import io.github.gthclde.veneer.ui.ExportDialog
import io.github.gthclde.veneer.ui.ImportDialog
import io.github.gthclde.veneer.ui.LocalPlaylistPicker
import io.github.gthclde.veneer.ui.Navigator
import io.github.gthclde.veneer.ui.PlaylistPicker
import io.github.gthclde.veneer.ui.PlaylistPickerDialog
import io.github.gthclde.veneer.ui.DiagnosticsScreen
import io.github.gthclde.veneer.ui.VeneerTheme
import io.github.gthclde.veneer.web.CommentsEntry
import io.github.gthclde.veneer.web.PageParsers
import io.github.gthclde.veneer.web.RemoteVideo
import io.github.gthclde.veneer.web.WebClient
import io.github.gthclde.veneer.web.YtJson
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.robolectric.RuntimeEnvironment
import java.io.File
import java.time.LocalDate

/** The whole app screen on sample data, and a way to save what it shows. */
abstract class ScreenshotBase {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    protected fun world(fill: Boolean = true, fixtures: Boolean = false): SampleWorld =
        SampleWorld(RuntimeEnvironment.getApplication(), fixtures).also { if (fill) it.fill() }

    protected fun text(@StringRes id: Int): String = compose.activity.getString(id)

    private val picker = PlaylistPicker()

    @OptIn(ExperimentalCoilApi::class)
    protected fun show(
        world: SampleWorld,
        dark: Boolean = true,
        navigator: Navigator = Navigator(),
        landscape: Boolean = false,
        onPlayerExpandedChange: (Boolean) -> Unit = {},
        /** Full screen the test can switch while the app is shown; by default, as [landscape]. */
        fullscreen: State<Boolean> = mutableStateOf(landscape),
        exporter: ExportController? = null,
        importer: ImportController? = null,
    ) {
        compose.setContent {
            Sample(dark, picker) {
                AppScreen(
                    player = world.player,
                    settings = world.settings,
                    subscriptions = world.subscriptions,
                    searchHistory = world.searchHistory,
                    watchHistory = world.history,
                    playlists = world.playlists,
                    refresher = world.refresher,
                    adapterUpdates = world.adapterUpdates,
                    http = world.http,
                    navigator = navigator,
                    pictureInPicture = false,
                    landscape = landscape,
                    fullscreen = fullscreen.value,
                    onToggleFullscreen = {},
                    onPlayerExpandedChange = onPlayerExpandedChange,
                    onReorderingChange = {},
                    onPlayerBounds = {},
                    versionName = "1.2.3",
                    // The engine draws this page itself; there is no engine in a test.
                    engineLicencesPage = { _, _ -> },
                    diagnosticsPage = { onBack, modifier ->
                        DiagnosticsScreen(world.gecko, world.player, "1.2.3", onCopyLog = {}, onSaveLog = {}, onBack = onBack, modifier = modifier)
                    },
                    onImport = {},
                    onExport = {},
                )
                PlaylistPickerDialog(picker, world.playlists)
                exporter?.let { ExportDialog(it) }
                importer?.let { ImportDialog(it) }
            }
        }
        settle()
    }

    /**
     * Lets the database and the (sample) network answer: they run on their own threads, which
     * the test clock does not wait for. Without this a page could be drawn before its data.
     */
    protected fun settle() {
        repeat(20) {
            compose.mainClock.advanceTimeBy(250)
            Thread.sleep(50)
        }
        compose.waitForIdle()
    }

    /** Saves the screen as [dir]/[name].png. */
    protected fun capture(dir: File, name: String) {
        compose.waitForIdle()
        dir.mkdirs()
        compose.onRoot().captureRoboImage(File(dir, "$name.png").path)
        checkLayout("${if (dir.name == "phoneScreenshots") "store" else dir.name}/$name")
    }

    /** The videos of the saved channel page (Orbit Lab, Videos tab), in page order. */
    protected fun sampleChannelVideos(): List<RemoteVideo> {
        val text = checkNotNull(javaClass.getResource("/youtube/channel.json")).readText()
        return checkNotNull(PageParsers.channelPage(YtJson.parser.parseToJsonElement(text), "videos")).videos
    }

    /** Opens the sample channel (Orbit Lab) from the Subscriptions tab. */
    protected fun openSampleChannel() {
        compose.onNodeWithText(text(R.string.tab_subscriptions)).performClick()
        // The list comes from the database a moment after the tab: without waiting, "Orbit Lab"
        // is sometimes not there yet, or still only on a feed row.
        settle()
        compose.onNodeWithText("Orbit Lab").performClick()
        settle()
    }

    /**
     * Drags the video row titled [title] sideways by [fraction] of the screen width (negative:
     * to the left) and, unless [release], keeps the finger down so the swipe background shows.
     */
    protected fun swipeRow(title: String, fraction: Float, release: Boolean) {
        val distance = compose.onRoot().fetchSemanticsNode().size.width * fraction
        compose.onNodeWithText(title).performTouchInput {
            down(Offset(width * 0.6f, centerY))
            repeat(10) { moveBy(Offset(distance / 10, 0f), delayMillis = 16) }
            if (release) up()
        }
        compose.waitForIdle()
    }

    /**
     * Checks the screen just captured ([LayoutChecks], issue #73). Every finding goes to
     * layout-findings.txt next to the pictures; one that has no issue yet (not in
     * [KnownLayoutFindings]) fails the test.
     */
    private fun checkLayout(screen: String) {
        // The screen, plus one more root for each open menu or dialog.
        val roots = compose.onAllNodes(isRoot(), useUnmergedTree = true).fetchSemanticsNodes()
        val merged = compose.onAllNodes(hasClickAction()).fetchSemanticsNodes()
        val findings = LayoutChecks(compose.activity, Density(compose.activity)).check(screen, roots, merged)
        val report = System.getProperty("veneer.reviewDir")?.let { File(it, "layout-findings.txt") }
        if (report != null && findings.isNotEmpty()) {
            report.parentFile?.mkdirs()
            synchronized(LayoutChecks::class.java) { report.appendText(findings.joinToString("") { it.key + "\n" }) }
        }
        val unknown = findings.filterNot { KnownLayoutFindings.covers(it) }
        assertTrue("Layout problems without an issue:\n" + unknown.joinToString("\n") { it.key }, unknown.isEmpty())
    }

    /** Puts the first sample video in the player, with details, a queue and related videos. */
    protected fun play(world: SampleWorld, withComments: Boolean = false, description: String = SAMPLE_DESCRIPTION) {
        val video = world.playing
        // Uids far above the ones the player hands out, so videos added in a test never clash.
        val item = QueueItem(uid = 1_001, videoId = video.id, title = video.title, channelName = video.channelName, durationSeconds = video.durationSeconds)
        val related = world.feed.drop(1).take(6).map {
            RemoteVideo(it.id, it.title, it.channelId, it.channelName, it.durationSeconds, isLive = false, isShort = false, viewsText = null, publishedText = null)
        }
        world.player.showForScreenshot(
            PlayerState(
                queue = PlayQueue().replaced(listOf(item) + world.feed.drop(2).take(3).mapIndexed { i, v -> QueueItem(uid = 1_002L + i, videoId = v.id, title = v.title, channelName = v.channelName, durationSeconds = v.durationSeconds) }),
                phase = Phase.Playing,
                title = video.title,
                channelName = video.channelName,
                channelId = video.channelId,
                positionSec = 534.0,
                durationSec = video.durationSeconds!!.toDouble(),
                playingQuality = "720p",
                details = VideoDetails(
                    channelAvatar = world.channels.firstOrNull { it.id == video.channelId }?.avatarUrl,
                    description = description,
                    viewCount = 184_312,
                    likeCount = 12_408,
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
                    client = if (withComments) WebClient("WEB", "1", "2.20261201.00.00", "en", "US", null) else null,
                ),
            ),
        )
    }

    /**
     * The player's controls hide after a few seconds of playing, which [settle] lets pass: a tap
     * on the video brings them back, and the picture is taken before they hide again.
     */
    protected fun revealControls() {
        if (compose.onAllNodesWithContentDescription(text(R.string.player_pause)).fetchSemanticsNodes().isNotEmpty()) return
        compose.onRoot().performTouchInput { click(Offset(centerX, height * 0.1f)) }
        compose.mainClock.advanceTimeBy(1_000)
    }

    protected fun back() {
        compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }
        compose.mainClock.advanceTimeBy(2_000)
    }
}

/** The app's theme, the sample pictures, and previews' stand-in for the browser view. */
@OptIn(ExperimentalCoilApi::class)
@Composable
private fun Sample(dark: Boolean, picker: PlaylistPicker, content: @Composable () -> Unit) {
    VeneerTheme(dark = dark) {
        CompositionLocalProvider(
            LocalInspectionMode provides true,
            LocalAsyncImagePreviewHandler provides SampleImages.handler,
            LocalPlaylistPicker provides picker,
            content = content,
        )
    }
}

private const val SAMPLE_DESCRIPTION = "Two old satellite dishes, a bit of copper and a lot of patience: this is how the backyard " +
    "radio telescope came together, and what it can hear from the Milky Way."

/** A description with every kind of link (issue #95). */
const val SAMPLE_DESCRIPTION_WITH_LINKS = "How the backyard radio telescope came together.\n\n" +
    "0:00 Why build one\n1:35 The dishes\n6:52 Feed horn and amplifier\n14:20 First light\n\n" +
    "Part 1: https://www.youtube.com/watch?v=dQw4w9WgXcQ\n" +
    "All parts: https://www.youtube.com/playlist?list=PLorbitLab01\n" +
    "Parts list and wiring: https://example.org/radio-telescope\n" +
    "Our channel: https://www.youtube.com/channel/UCsXVk37bltHxD1rDPwtNM8Q"
