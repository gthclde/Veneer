package io.github.gthclde.veneer.screenshots

import io.github.gthclde.veneer.player.Phase
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * At the end of the queue the page is closed; seeking then loads the video again at that point
 * instead of jumping back to the end (owner's report, 2026-12-14).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [37], qualifiers = "en-rUS-w412dp-h915dp-420dpi", application = android.app.Application::class)
class SeekAfterEndTest : ScreenshotBase() {
    private fun ended(): SampleWorld {
        val world = world()
        play(world)
        val s = world.player.state.value
        world.player.showForScreenshot(s.copy(phase = Phase.Ended, positionSec = s.durationSec))
        return world
    }

    @Test fun theSeekBarLoadsTheVideoAgainThere() {
        val world = ended()
        world.player.seekTo(120_000)
        val s = world.player.state.value
        assertEquals(Phase.Loading, s.phase)
        assertEquals(120L, s.queue.current?.startSeconds)
        assertEquals("the bar stays where it was let go", 120.0, s.positionSec, 0.0)
    }

    @Test fun aDoubleTapBackStartsTenSecondsBeforeTheEnd() {
        val world = ended()
        val duration = world.player.state.value.durationSec
        world.player.seekBy(-10.0)
        val s = world.player.state.value
        assertEquals(Phase.Loading, s.phase)
        assertEquals((duration - 10).toLong(), s.queue.current?.startSeconds)
    }

    @Test fun forwardAtTheEndDoesNothing() {
        val world = ended()
        world.player.seekBy(10.0)
        assertEquals(Phase.Ended, world.player.state.value.phase)
    }
}
