package io.github.gthclde.veneer.screenshots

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
}
