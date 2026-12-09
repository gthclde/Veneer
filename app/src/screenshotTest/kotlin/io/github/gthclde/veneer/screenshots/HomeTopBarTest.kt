package io.github.gthclde.veneer.screenshots

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import io.github.gthclde.veneer.R
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The row above the home tabs (issue #51). Runs with the screenshots. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [37], qualifiers = "en-rUS-w412dp-h915dp-420dpi", application = android.app.Application::class)
class HomeTopBarTest : ScreenshotBase() {
    private fun count(value: String) = compose.onAllNodes(hasText(value)).fetchSemanticsNodes().size

    private fun moveList(from: Float, to: Float) {
        compose.onRoot().performTouchInput { swipe(Offset(centerX, height * from), Offset(centerX, height * to), durationMillis = 600) }
        settle()
    }

    @Test fun allFourTabsAreInSight() {
        show(world())
        settle()
        for (tab in listOf(R.string.tab_feed, R.string.tab_subscriptions, R.string.tab_history, R.string.tab_playlists)) {
            compose.onNodeWithText(text(tab)).assertIsDisplayed()
        }
    }

    @Test fun theSearchFieldOpensTheSearch() {
        show(world())
        settle()
        compose.onNodeWithText(text(R.string.search_hint)).performClick()
        settle()
        assertEquals("the home tabs are gone", 0, count(text(R.string.tab_playlists)))
    }

    @Test fun theIncognitoSwitchTurnsItOnAndOff() {
        val world = world()
        show(world)
        settle()
        val switch = compose.onNodeWithContentDescription(text(R.string.incognito_chip))
        switch.assertIsOff()
        switch.performClick()
        settle()
        assertTrue(world.settings.incognito)
        switch.assertIsOn()
        switch.performClick()
        settle()
        assertFalse(world.settings.incognito)
    }

    @Test fun theSearchRowSlidesAwayAndComesBack() {
        show(world())
        settle()
        moveList(0.8f, 0.5f)
        assertEquals("slid away", 0, count(text(R.string.search_hint)))
        compose.onNodeWithText(text(R.string.tab_playlists)).assertIsDisplayed()
        moveList(0.5f, 0.6f)
        assertEquals("back with a small move down", 1, count(text(R.string.search_hint)))
    }

    /** The owner's wish: a refresh does not move the list; the new video waits above, and the top fades. */
    @Test fun aNewVideoWaitsAboveTheOneThatWasFirst() {
        val world = world()
        show(world)
        settle()
        val first = world.feed.first()
        compose.onNodeWithText(first.title).assertIsDisplayed()
        val new = first.copy(id = "smplnew0001", title = "Just published: the dish is up", publishedAt = (first.publishedAt ?: 0L) + 3_600_000)
        runBlocking { world.subscriptions.storeFeed(world.orbitLab.id, world.feed.filter { it.channelId == world.orbitLab.id } + new) }
        settle()
        compose.onNodeWithText(first.title).assertIsDisplayed()
        assertTrue("the new one is above, out of sight", runCatching { compose.onNodeWithText(new.title).assertIsDisplayed() }.isFailure)
        moveList(0.5f, 0.8f)
        compose.onNodeWithText(new.title).assertIsDisplayed()
    }
}
