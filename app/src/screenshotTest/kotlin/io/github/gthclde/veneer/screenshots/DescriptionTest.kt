package io.github.gthclde.veneer.screenshots

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import io.github.gthclde.veneer.R
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The video description (issue #95): links can be tapped, text can be selected. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [37], qualifiers = "en-rUS-w412dp-h915dp-420dpi", application = android.app.Application::class)
class DescriptionTest : ScreenshotBase() {
    @Test fun aChannelLinkOpensTheChannelPage() {
        val link = "https://www.youtube.com/channel/UCsXVk37bltHxD1rDPwtNM8Q"
        val world = world(fixtures = true)
        play(world, description = link)
        show(world)
        settle()
        compose.onNodeWithText(link).performTouchInput { click(Offset(20f, 10f)) }
        settle()
        // The saved channel page answers for every channel.
        assertTrue("the channel page shows", count("Kurzgesagt – In a Nutshell") > 0)
    }

    @Test fun aLongPressSelectsInsteadOfExpanding() {
        val world = world()
        play(world, description = SAMPLE_DESCRIPTION_WITH_LINKS)
        show(world)
        settle()
        val description = compose.onNodeWithText("How the backyard", substring = true)
        description.performTouchInput { longClick(Offset(60f, 10f)) }
        settle()
        assertEquals("a long press does not expand", 0, count(text(R.string.details_show_less)))
        compose.onAllNodes(hasText(text(R.string.details_show_more))).onFirst().performClick()
        settle()
        assertTrue("Show more expands", count(text(R.string.details_show_less)) == 1)
    }

    private fun count(value: String) = compose.onAllNodes(hasText(value)).fetchSemanticsNodes().size
}
