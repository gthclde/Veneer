package io.github.gthclde.veneer.screenshots

import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * A related video tapped by accident (issue #112): it goes into the queue after the playing
 * one, so Previous returns to that video where it was left. Runs with the screenshots.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [37], qualifiers = "en-rUS-w412dp-h915dp-420dpi", application = android.app.Application::class)
class RelatedIntoQueueTest : ScreenshotBase() {
    @Test fun aRelatedVideoGoesIntoTheQueueAndPreviousReturns() {
        val world = world()
        play(world)
        world.online.value = false
        show(world)
        settle()
        val before = world.player.state.value.queue
        val related = world.player.state.value.details!!.related.first()

        val page = compose.onAllNodes(hasScrollToNodeAction()).onLast()
        page.performScrollToNode(hasText(related.title))
        compose.onNodeWithText(related.title).performClick()
        settle()

        val after = world.player.state.value.queue
        assertEquals(related.id, after.current?.videoId)
        assertEquals(1, after.currentIndex)
        assertEquals(
            "the old queue stays, the related video after the playing one",
            listOf(before.items[0].videoId, related.id) + before.items.drop(1).map { it.videoId },
            after.items.map { it.videoId },
        )

        world.player.previous()
        settle()
        val back = world.player.state.value.queue
        assertEquals(before.items[0].uid, back.current?.uid)
        // It goes on where it was left (the sample plays at 8:54).
        assertEquals(534L, back.current?.startSeconds)
    }

    @Test fun withNothingPlayingARelatedVideoStartsAQueue() {
        val world = world()
        world.online.value = false
        show(world)
        val video = world.feed.first()
        world.player.playRelated(world.player.newItem(video.id, video.title))
        settle()
        val queue = world.player.state.value.queue
        assertEquals(listOf(video.id), queue.items.map { it.videoId })
        assertEquals(0, queue.currentIndex)
    }
}
