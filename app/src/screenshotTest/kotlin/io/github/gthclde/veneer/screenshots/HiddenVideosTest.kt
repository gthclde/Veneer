package io.github.gthclde.veneer.screenshots

import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import io.github.gthclde.veneer.R
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Hiding a video cleans up the feed only: the channel's own page still lists it (owner's
 * question, 2026-12-06). Runs with the screenshots.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [37], qualifiers = "en-rUS-w412dp-h915dp-420dpi", application = android.app.Application::class)
class HiddenVideosTest : ScreenshotBase() {
    @Test fun hiddenVideosStayOnTheChannelPage() {
        val world = world(fixtures = true)
        val channelPage = checkNotNull(javaClass.getResource("/youtube/channel.json")).readText()
        val ids = Regex("\"(?:videoId|contentId)\"\\s*:\\s*\"([\\w-]{11})\"").findAll(channelPage).map { it.groupValues[1] }.toSet()
        assertTrue("the saved channel page has videos", ids.isNotEmpty())
        runBlocking { ids.forEach { world.subscriptions.hideFromFeed(it) } }
        show(world)
        openSampleChannel()
        val rows = compose.onAllNodesWithContentDescription(text(R.string.video_more), useUnmergedTree = true).fetchSemanticsNodes().size
        assertTrue("every video of the channel was hidden from the feed, and the page still lists them ($rows rows)", rows > 0)
    }

    /** The feed's swipes work on channel pages too, and undo themselves (issue #93). */
    @Test fun channelRowsHaveTheFeedsSwipes() {
        val world = world(fixtures = true)
        val video = sampleChannelVideos().first()
        show(world)
        openSampleChannel()
        fun hidden() = runBlocking { video.id in world.subscriptions.observeHidden(listOf(video.id)).first() }
        fun watched() = runBlocking { world.history.observeProgress(listOf(video.id)).first()[video.id]?.finished == true }

        swipeRow(video.title, -0.6f, release = true)
        settle()
        assertTrue("swiping left hides the video from the feed", hidden())
        compose.onNodeWithText(video.title).assertExists()

        swipeRow(video.title, -0.6f, release = true)
        settle()
        assertFalse("swiping left again shows it in the feed again", hidden())

        swipeRow(video.title, 0.6f, release = true)
        settle()
        assertTrue("swiping right marks it as watched", watched())
        swipeRow(video.title, 0.6f, release = true)
        settle()
        assertFalse("swiping right again marks it as unwatched", watched())
    }
}
