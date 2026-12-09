package io.github.gthclde.veneer.screenshots

import androidx.compose.ui.test.hasText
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

/** Empty states lead somewhere (issue #57). Runs with the screenshots. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [37], qualifiers = "en-rUS-w412dp-h915dp-420dpi", application = android.app.Application::class)
class EmptyStatesTest : ScreenshotBase() {
    private fun count(value: String) = compose.onAllNodes(hasText(value)).fetchSemanticsNodes().size

    @Test fun theEmptyFeedOffersSearchAndImport() {
        show(world(fill = false))
        settle()
        assertEquals(1, count(text(R.string.settings_import_newpipe)))
        compose.onNodeWithText(text(R.string.empty_search_channels)).performClick()
        settle()
        assertEquals("the search opened", 1, count(text(R.string.search_hint)))
    }

    @Test fun historyThatIsOffCanBeTurnedOnFromItsTab() {
        val world = world(fill = false)
        world.settings.watchHistoryEnabled = false
        show(world)
        compose.onNodeWithText(text(R.string.tab_history)).performClick()
        settle()
        assertEquals(1, count(text(R.string.history_off)))
        compose.onNodeWithText(text(R.string.history_turn_on)).performClick()
        settle()
        assertTrue(world.settings.watchHistoryEnabled)
        assertEquals(1, count(text(R.string.history_empty)))
    }

    @Test fun incognitoIsSaidAboveTheHistory() {
        val world = world()
        show(world)
        compose.onNodeWithText(text(R.string.tab_history)).performClick()
        // After opening the tab: the incognito marker pushes it out of the tab row (issue #51).
        world.settings.incognito = true
        settle()
        assertEquals(1, count(text(R.string.history_incognito)))
        compose.onNodeWithText(text(R.string.incognito_off)).performClick()
        settle()
        assertFalse(world.settings.incognito)
        assertEquals(0, count(text(R.string.history_incognito)))
    }

    @Test fun noPlaylistsYetOffersToCreateOne() {
        show(world(fill = false))
        compose.onNodeWithText(text(R.string.tab_playlists)).performClick()
        settle()
        assertEquals("one button, in the empty state", 1, count(text(R.string.playlist_new)))
    }
}
