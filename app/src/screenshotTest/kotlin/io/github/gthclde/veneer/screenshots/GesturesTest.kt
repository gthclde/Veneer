package io.github.gthclde.veneer.screenshots

import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.unit.dp
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import io.github.gthclde.veneer.R
import io.github.gthclde.veneer.player.HomeTab
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Long-press, Back on the home tabs and the tab order setting (issue #66). Runs with the screenshots. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [37], qualifiers = "en-rUS-w412dp-h915dp-420dpi", application = android.app.Application::class)
class GesturesTest : ScreenshotBase() {
    private fun count(value: String) = compose.onAllNodes(hasText(value)).fetchSemanticsNodes().size

    @Test fun holdingAVideoOpensItsMenu() {
        val world = world()
        show(world)
        settle()
        assertEquals(0, count(text(R.string.video_play_next)))
        compose.onNodeWithText(world.feed.first().title).performTouchInput { longClick() }
        settle()
        assertEquals(1, count(text(R.string.video_play_next)))
    }

    @Test fun backOnAnotherTabGoesToTheStartTab() {
        show(world())
        settle()
        compose.onNodeWithText(text(R.string.tab_history)).performClick()
        settle()
        compose.onNodeWithText(text(R.string.tab_history)).assertIsSelected()
        back()
        compose.onNodeWithText(text(R.string.tab_feed)).assertIsSelected()
    }

    @Test fun draggingATabInTheSettingMovesAndStoresIt() {
        val world = world()
        show(world)
        settle()
        compose.onNodeWithContentDescription(text(R.string.settings_title)).performClick()
        settle()
        compose.onNodeWithText(text(R.string.settings_tab_order)).performClick()
        settle()
        // The third handle is History's: dragged up by one row, it changes places with Subscriptions.
        compose.onAllNodesWithContentDescription(text(R.string.playlist_drag), useUnmergedTree = true)[2].performTouchInput {
            down(center)
            repeat(10) { moveBy(Offset(0f, -56.dp.toPx() / 10), delayMillis = 16) }
            up()
        }
        settle()
        assertEquals(listOf(HomeTab.Feed, HomeTab.History, HomeTab.Subscriptions, HomeTab.Playlists), world.settings.tabOrder)
    }
}
