package io.github.gthclde.veneer.screenshots

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import io.github.gthclde.veneer.R
import io.github.gthclde.veneer.player.QueueItem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Dragging a queue row up past the list's top, over the video, and holding it there: the list
 * scrolls on and the drag goes on until the finger lifts (owner's test of #77: the row was
 * lost soon after the video's edge), and the finger stays that far from the row once it is
 * first (owner's test of #91). Runs with the screenshots.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [37], qualifiers = "en-rUS-w412dp-h915dp-420dpi", application = android.app.Application::class)
class QueueDragTest : ScreenshotBase() {
    @Test fun holdingAboveTheListScrollsToTheTop() {
        val world = world()
        play(world)
        val state = world.player.state.value
        val more = world.feed.mapIndexed { i, v -> QueueItem(uid = 100L + i, videoId = v.id, title = v.title, channelName = v.channelName, durationSeconds = v.durationSeconds) }
        world.player.showForScreenshot(state.copy(queue = state.queue.withAppended(more)))
        show(world)
        val page = compose.onAllNodes(hasScrollToNodeAction()).onLast()
        page.performScrollToNode(hasText(text(R.string.queue_title)))
        compose.onNodeWithText(compose.activity.getString(R.string.queue_show_all, world.player.state.value.queue.items.size)).performClick()
        settle()
        // Down the list, so the first rows are out of sight.
        page.performTouchInput { swipe(Offset(centerX, bottom * 0.8f), Offset(centerX, bottom * 0.3f), durationMillis = 600) }
        settle()
        val before = world.player.state.value.queue.items.map { it.uid }

        val handle = compose.onAllNodesWithContentDescription(text(R.string.playlist_drag)).onLast()
        handle.performTouchInput {
            // The handle is the row's left end.
            down(Offset(50f, centerY))
            // Far up, well past the list's top edge (over the video)...
            repeat(40) { moveBy(Offset(0f, -40f)) }
            // ...and held there while the list scrolls up to the start (a held finger
            // trembles a little; each event moves the test clock on).
            repeat(400) { moveBy(Offset(0f, if (it % 2 == 0) -1f else 1f), delayMillis = 32) }
            // The row is first now and the finger far above it: coming back down part of the
            // way must not move the row (owner: they drifted apart).
            repeat(10) { moveBy(Offset(0f, 30f), delayMillis = 32) }
            up()
        }
        settle()

        val after = world.player.state.value.queue.items.map { it.uid }
        val moved = after.first()
        assertNotEquals("the dragged row went to the top", before.first(), moved)
        assertEquals("only that row moved", before - moved, after.drop(1))
    }
}
