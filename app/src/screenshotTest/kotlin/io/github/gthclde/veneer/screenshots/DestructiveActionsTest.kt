package io.github.gthclde.veneer.screenshots

import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import io.github.gthclde.veneer.R
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** One tap no longer loses a queue or a subscription (issue #59). Runs with the screenshots. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [37], qualifiers = "en-rUS-w412dp-h915dp-420dpi", application = android.app.Application::class)
class DestructiveActionsTest : ScreenshotBase() {
    private fun count(value: String) = compose.onAllNodes(hasText(value)).fetchSemanticsNodes().size

    @Test fun aClearedQueueComesBackWithUndo() {
        val world = world()
        play(world)
        show(world)
        settle()
        val before = world.player.state.value.queue
        compose.onNodeWithContentDescription(text(R.string.queue_more)).performClick()
        settle()
        compose.onNodeWithText(text(R.string.queue_clear)).performClick()
        compose.mainClock.advanceTimeBy(1_000)
        assertTrue("queue emptied", world.player.state.value.queue.isEmpty)
        compose.onNodeWithText(text(R.string.undo)).performClick()
        compose.mainClock.advanceTimeBy(1_000)
        val after = world.player.state.value.queue
        assertEquals(before.items.map { it.videoId }, after.items.map { it.videoId })
        assertEquals(before.currentIndex, after.currentIndex)
        // The video goes on where it was (the sample plays at 8:54).
        assertEquals(534L, after.current?.startSeconds)
        assertEquals(0, count(text(R.string.undo)))
    }

    @Test fun theUndoOfferEndsByItself() {
        val world = world()
        play(world)
        show(world)
        settle()
        world.player.clearQueue()
        compose.mainClock.advanceTimeBy(1_000)
        assertEquals(1, count(text(R.string.undo)))
        compose.mainClock.advanceTimeBy(15_000)
        assertEquals(0, count(text(R.string.undo)))
        assertEquals(null, world.player.state.value.clearedQueue)
    }

    @Test fun thePlayersSubscribedButtonAsksFirst() {
        val world = world()
        play(world)
        show(world)
        settle()
        val channel = world.playing.channelId!!
        compose.onNodeWithText(text(R.string.subscribed)).performClick()
        settle()
        assertTrue("still subscribed while asked", runBlocking { world.subscriptions.observeIsSubscribed(channel).first() })
        compose.onNodeWithText(text(R.string.unsubscribe)).performClick()
        settle()
        assertTrue("unsubscribed after the answer", !runBlocking { world.subscriptions.observeIsSubscribed(channel).first() })
    }

    @Test fun theSubscriptionsListKeepsUnsubscribeInTheMenu() {
        show(world())
        settle()
        compose.onNodeWithText(text(R.string.tab_subscriptions)).performClick()
        settle()
        assertEquals(0, count(text(R.string.unsubscribe)))
        compose.onAllNodesWithContentDescription(text(R.string.video_more))[0].performClick()
        settle()
        assertEquals(1, count(text(R.string.unsubscribe)))
    }

    @Test fun holdingRowsSelectsThemAndUnsubscribesThemTogether() {
        val world = world()
        show(world)
        settle()
        compose.onNodeWithText(text(R.string.tab_subscriptions)).performClick()
        settle()
        val before = runBlocking { world.subscriptions.observeSubscriptions().first() }
        val (first, second) = before.take(2)
        compose.onNodeWithText(first.name).performTouchInput { longClick() }
        settle()
        compose.onNodeWithText(second.name).performClick()
        settle()
        compose.onNodeWithText(compose.activity.resources.getQuantityString(R.plurals.subscriptions_selected, 2, 2)).assertIsDisplayed()
        compose.onNodeWithText(text(R.string.unsubscribe)).performClick()
        settle()
        compose.onNodeWithText(compose.activity.resources.getQuantityString(R.plurals.unsubscribe_confirm_many, 2, 2)).assertIsDisplayed()
        compose.onAllNodesWithText(text(R.string.unsubscribe))[1].performClick()
        settle()
        val after = runBlocking { world.subscriptions.observeSubscriptions().first() }
        assertEquals(before.drop(2).map { it.channelId }, after.map { it.channelId })
    }

    @Test fun backLeavesTheSelection() {
        val world = world()
        show(world)
        settle()
        compose.onNodeWithText(text(R.string.tab_subscriptions)).performClick()
        settle()
        val name = runBlocking { world.subscriptions.observeSubscriptions().first() }.first().name
        compose.onNodeWithText(name).performTouchInput { longClick() }
        settle()
        assertEquals(1, count(compose.activity.resources.getQuantityString(R.plurals.subscriptions_selected, 1, 1)))
        back()
        settle()
        assertEquals(0, count(compose.activity.resources.getQuantityString(R.plurals.subscriptions_selected, 1, 1)))
        // Still on the Subscriptions tab: Back only left the selection.
        compose.onNodeWithText(text(R.string.tab_subscriptions)).assertIsSelected()
    }
}
