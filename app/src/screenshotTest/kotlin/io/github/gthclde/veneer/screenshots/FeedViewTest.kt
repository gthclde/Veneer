package io.github.gthclde.veneer.screenshots

import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import io.github.gthclde.veneer.R
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * The feed's tabs and menu switches (FeedViewMachine): switching on Shorts offers its tab and
 * is saved; switching it off while it is open goes back to Videos. Runs with the screenshots.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [37], qualifiers = "en-rUS-w412dp-h915dp-420dpi", application = android.app.Application::class)
class FeedViewTest : ScreenshotBase() {
    private fun count(value: String) = compose.onAllNodes(hasText(value)).fetchSemanticsNodes().size

    private fun switchInMenu(label: String) {
        compose.onAllNodesWithContentDescription(text(R.string.video_more)).onFirst().performClick()
        settle()
        compose.onNodeWithText(label).performClick()
        settle()
        // The menu stays open for the next switch; Back closes it.
        back()
        settle()
    }

    @Test fun shortsTabComesAndGoesWithItsSwitch() {
        val world = world()
        world.settings.showShorts = false
        show(world)
        val shorts = text(R.string.feed_shorts)
        assertEquals("no Shorts tab", 0, count(shorts))

        switchInMenu(text(R.string.feed_show_shorts))
        assertTrue("saved", world.settings.showShorts)
        compose.onNodeWithText(shorts).performClick()
        settle()
        compose.onNodeWithText(shorts).assertIsSelected()

        switchInMenu(text(R.string.feed_show_shorts))
        assertFalse("saved", world.settings.showShorts)
        assertEquals("no Shorts tab", 0, count(shorts))
        compose.onNodeWithText(text(R.string.feed_videos)).assertIsSelected()
    }
}
