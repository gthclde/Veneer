package io.github.gthclde.veneer.screenshots

import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import io.github.gthclde.veneer.R
import io.github.gthclde.veneer.ui.Navigator
import io.github.gthclde.veneer.ui.Route
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** What a page remembers: its tab while another page is on top, nothing once it was left (issue #44). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [37], qualifiers = "en-rUS-w412dp-h915dp-420dpi", application = android.app.Application::class)
class PageStatesTest : ScreenshotBase() {
    private val channel = Route.Channel("UCsXVk37bltHxD1rDPwtNM8Q", "Kurzgesagt")

    /** The Shorts tab, once the channel has loaded (it loads each time it is shown). */
    private fun shorts(): SemanticsNodeInteraction {
        compose.waitUntil(20_000) { compose.onAllNodesWithText(text(R.string.feed_shorts)).fetchSemanticsNodes().isNotEmpty() }
        return compose.onNodeWithText(text(R.string.feed_shorts))
    }

    @Test fun aChannelKeepsItsTabUnderAnotherPageButNotAfterItWasLeft() {
        val navigator = Navigator().apply { open(channel) }
        show(world(fixtures = true), navigator = navigator)
        settle()
        shorts().performClick()
        settle()
        shorts().assertIsSelected()

        compose.runOnUiThread { navigator.open(Route.Playlist(1)) }
        settle()
        back()
        settle()
        shorts().assertIsSelected()

        back()
        settle()
        compose.runOnUiThread { navigator.open(channel) }
        settle()
        shorts().assertIsNotSelected()
    }

    @Test fun diagnosticsIsAPageThatBackAndLinksLeave() {
        val navigator = Navigator().apply { open(Route.Settings) }
        show(world(fixtures = true), navigator = navigator)
        compose.onNodeWithText(text(R.string.about_title)).performScrollTo().performClick()
        settle()
        compose.onNodeWithText(text(R.string.open_diagnostics)).performScrollTo().performClick()
        settle()
        assertEquals(Route.Diagnostics, navigator.current)
        compose.onNodeWithText(text(R.string.diagnostics_copy_log)).assertIsDisplayed()

        // A channel link opened from another app (MainActivity) lies on top of it.
        compose.runOnUiThread { navigator.open(channel) }
        settle()
        compose.onNodeWithText(text(R.string.diagnostics_copy_log)).assertDoesNotExist()

        back()
        settle()
        assertEquals(Route.Diagnostics, navigator.current)
        back()
        settle()
        assertEquals(Route.About, navigator.current)
        back()
        settle()
        assertEquals(Route.Settings, navigator.current)
    }
}
