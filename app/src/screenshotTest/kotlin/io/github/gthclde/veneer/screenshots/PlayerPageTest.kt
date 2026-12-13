package io.github.gthclde.veneer.screenshots

import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import io.github.gthclde.veneer.R
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * The page under the player (issue #109): full screen hides it for a while and changes
 * nothing on it; another video closes what belonged to the old one (the machine itself:
 * PlayerPageMachineTest). Runs with the screenshots.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [37], qualifiers = "en-rUS-w412dp-h915dp-420dpi", application = android.app.Application::class)
class PlayerPageTest : ScreenshotBase() {
    private fun count(value: String) = compose.onAllNodes(hasText(value)).fetchSemanticsNodes().size
    private val fullscreen = mutableStateOf(false)

    private fun throughFullscreen() {
        fullscreen.value = true
        settle()
        fullscreen.value = false
        settle()
    }

    @Test fun commentsStayOpenThroughFullscreenAndBackClosesThem() {
        val world = world(fixtures = true)
        play(world, withComments = true)
        show(world, fullscreen = fullscreen)
        compose.onNodeWithText(text(R.string.comments_title)).performClick()
        compose.waitUntil(5_000) { count(text(R.string.comments_sort_newest)) > 0 }
        throughFullscreen()
        assertEquals("comments still open", 1, count(text(R.string.comments_sort_newest)))
        back()
        assertEquals("Back closed them", 0, count(text(R.string.comments_sort_newest)))
        assertTrue("the page is back", count(text(R.string.queue_title)) > 0)
    }

    @Test fun descriptionAndChaptersStayOpenThroughFullscreen() {
        val world = world()
        play(world, description = SAMPLE_DESCRIPTION_WITH_LINKS)
        show(world, fullscreen = fullscreen)
        compose.onAllNodes(hasText(text(R.string.details_show_more))).onFirst().performClick()
        settle()
        compose.onNodeWithText(text(R.string.details_chapters)).performClick()
        settle()
        assertEquals("description and chapters open", 2, count(text(R.string.details_show_less)))
        // Scrolled down to the related videos.
        compose.onAllNodes(hasScrollToNodeAction()).onLast().performScrollToNode(hasText(text(R.string.details_related)))
        settle()
        throughFullscreen()
        compose.onNodeWithText(text(R.string.details_related)).assertIsDisplayed()
        compose.onAllNodes(hasScrollToNodeAction()).onLast().performScrollToNode(hasText(text(R.string.details_chapters)))
        settle()
        assertEquals("both still open", 2, count(text(R.string.details_show_less)))
    }

    @Test fun anotherVideoClosesTheDescription() {
        val world = world()
        play(world, description = SAMPLE_DESCRIPTION_WITH_LINKS)
        show(world, fullscreen = fullscreen)
        compose.onAllNodes(hasText(text(R.string.details_show_more))).onFirst().performClick()
        settle()
        assertEquals("expanded", 1, count(text(R.string.details_show_less)))
        world.online.value = false
        world.player.next()
        settle()
        // The sample's details stay (nothing loads offline): the description is there, closed.
        assertEquals(0, count(text(R.string.details_show_less)))
    }
}
