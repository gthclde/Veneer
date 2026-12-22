package io.github.gthclde.veneer.screenshots

import androidx.compose.ui.test.click
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performTouchInput
import io.github.gthclde.veneer.R
import io.github.gthclde.veneer.player.Phase
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Double taps on the video in the app (issue #109; the machine itself: SeekTapsMachineTest).
 * There is no page here, so the video has ended: a seek then loads it again at that point,
 * which shows in the queue entry's start.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [37], qualifiers = "en-rUS-w412dp-h915dp-420dpi", application = android.app.Application::class)
class SeekTapsTest : ScreenshotBase() {
    private var expanded = false

    private fun ended(): SampleWorld {
        val world = world()
        play(world)
        val s = world.player.state.value
        world.player.showForScreenshot(s.copy(phase = Phase.Ended, positionSec = s.durationSec))
        show(world, onPlayerExpandedChange = { expanded = it })
        settle()
        return world
    }

    private fun tapLeft(times: Int) = repeat(times) {
        compose.onNodeWithContentDescription(text(R.string.player_video)).performTouchInput { click(percentOffset(0.2f, 0.3f)) }
        compose.mainClock.advanceTimeBy(100)
    }

    private fun SampleWorld.start() = player.state.value.queue.current?.startSeconds

    private fun SampleWorld.beforeEnd(seconds: Int) = (player.state.value.durationSec - seconds).toLong()

    @Test fun threeTapsAreTwoStepsBackInOneSeek() {
        val world = ended()
        tapLeft(3)
        assertNull("not before the taps stop", world.start())
        settle()
        assertEquals(world.beforeEnd(20), world.start())
    }

    @Test fun aSingleTapDoesNotSeek() {
        val world = ended()
        tapLeft(1)
        settle()
        assertNull(world.start())
    }

    @Test fun loweringThePlayerStillSeeks() {
        val world = ended()
        tapLeft(2)
        assertNull(world.start())
        back()
        settle()
        assertEquals("lowered", false, expanded)
        assertEquals(world.beforeEnd(10), world.start())
    }

    @Test fun theNextVideoIsNotSeeked() {
        val world = ended()
        tapLeft(2)
        val s = world.player.state.value
        world.player.showForScreenshot(s.copy(queue = s.queue.next()))
        settle()
        assertNull(world.start())
    }
}
