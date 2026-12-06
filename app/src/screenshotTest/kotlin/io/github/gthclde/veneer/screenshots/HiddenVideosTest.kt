package io.github.gthclde.veneer.screenshots

import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import io.github.gthclde.veneer.R
import kotlinx.coroutines.runBlocking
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
        compose.onNodeWithText(text(R.string.tab_subscriptions)).performClick()
        compose.onNodeWithText("Orbit Lab").performClick()
        settle()
        val rows = compose.onAllNodesWithContentDescription(text(R.string.video_more), useUnmergedTree = true).fetchSemanticsNodes().size
        assertTrue("every video of the channel was hidden from the feed, and the page still lists them ($rows rows)", rows > 0)
    }
}
