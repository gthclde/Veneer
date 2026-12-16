package io.github.gthclde.veneer.screenshots

import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.click
import androidx.compose.ui.test.performTouchInput
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * When the player sheet opens by itself (issue #40): Play opens it from the mini bar, adding to
 * the queue does not. Runs with the screenshots (-Pveneer.screenshots=true), which bring the
 * whole app screen to the JVM.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [37], qualifiers = "en-rUS-w412dp-h915dp-420dpi", application = android.app.Application::class)
class PlayerSheetTest : ScreenshotBase() {
    private var expanded = false

    private fun miniBar(): SampleWorld {
        val world = world()
        play(world)
        show(world, onPlayerExpandedChange = { expanded = it })
        settle()
        assertTrue("the player starts expanded", expanded)
        back()
        settle()
        assertFalse("Back lowers it to the mini bar", expanded)
        return world
    }

    @Test fun playOpensThePlayer() {
        val world = miniBar()
        val state = world.player.state.value
        world.player.showForScreenshot(state.copy(playRequests = state.playRequests + 1))
        settle()
        assertTrue(expanded)
    }

    @Test fun addingToTheQueueKeepsTheMiniBar() {
        val world = miniBar()
        val state = world.player.state.value
        world.player.showForScreenshot(state.copy(queue = state.queue.withAppended(listOf(state.queue.items.last().copy(uid = 99)))))
        settle()
        assertFalse(expanded)
    }

    /** Opens the playing video's channel from the page under the player. */
    private fun channelFromPlayer(): SampleWorld {
        val world = world()
        play(world)
        show(world, onPlayerExpandedChange = { expanded = it })
        settle()
        // On the name at the row's start: its middle belongs to the buttons beside the name.
        compose.onAllNodesWithText(world.playing.channelName!!).onFirst().performTouchInput { click(percentOffset(0.1f, 0.5f)) }
        settle()
        assertFalse("a page opened out of the player lowers it to the mini bar", expanded)
        return world
    }

    @Test fun backFromAPageOpenedOutOfThePlayerBringsThePlayerBackUp() {
        channelFromPlayer()
        back()
        settle()
        assertTrue("the player is back up", expanded)
        back()
        settle()
        assertFalse("and Back lowers it as usual", expanded)
    }

    @Test fun openedByHandInBetweenThePageJustCloses() {
        val world = channelFromPlayer()
        val state = world.player.state.value
        world.player.showForScreenshot(state.copy(playRequests = state.playRequests + 1))
        settle()
        assertTrue("playing something opens the player", expanded)
        back()
        settle()
        assertFalse("Back lowers the player", expanded)
        back()
        settle()
        assertFalse("the page closes; the player stays a mini bar", expanded)
    }
}
