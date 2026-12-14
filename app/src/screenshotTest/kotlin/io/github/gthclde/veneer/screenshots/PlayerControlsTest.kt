package io.github.gthclde.veneer.screenshots

import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.isPopup
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import io.github.gthclde.veneer.R
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * The player's controls in the app (issue #109; the machine itself: PlayerControlsMachineTest).
 * The sample video plays, so the controls hide after their wait, which [settle] lets pass.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [37], qualifiers = "en-rUS-w412dp-h915dp-420dpi", application = android.app.Application::class)
class PlayerControlsTest : ScreenshotBase() {
    private val fullscreen = mutableStateOf(false)
    private fun shown() = compose.onAllNodes(hasContentDescription(text(R.string.player_pause))).fetchSemanticsNodes().size
    private fun menus() = compose.onAllNodes(isPopup()).fetchSemanticsNodes().size
    private fun openSpeedMenu() {
        compose.onNode(hasContentDescription(text(R.string.player_speed_spoken).substringBefore("%"), substring = true)).performClick()
        compose.mainClock.advanceTimeBy(500)
        assertEquals("speed menu open", 1, menus())
    }

    /**
     * Well past the controls' wait. Their delay runs on the looper's clock, which [settle]'s test
     * clock alone does not move far enough: each settle also passes about a second of real time.
     */
    private fun waitLong() = repeat(5) { settle() }

    private fun start() {
        val world = world()
        play(world)
        show(world, fullscreen = fullscreen)
        revealControls()
        assertEquals("controls shown", 1, shown())
    }

    @Test fun theyHideAfterTheirWaitButNotWhileAMenuIsOpen() {
        start()
        openSpeedMenu()
        waitLong()
        assertEquals("still shown with the menu open", 1, shown())
        assertEquals(1, menus())
    }

    @Test fun aFingerHeldStillOnTheSeekBarKeepsThem() {
        start()
        val bar = compose.onNodeWithContentDescription(text(R.string.player_seek_bar), useUnmergedTree = true)
        bar.performTouchInput { down(center) }
        waitLong()
        assertEquals("still shown while the finger rests on the bar", 1, shown())
        bar.performTouchInput { up() }
        waitLong()
        assertEquals("hidden after the wait once it lifted", 0, shown())
    }

    @Test fun fullScreenClosesTheMenuAndShowsTheControls() {
        start()
        openSpeedMenu()
        fullscreen.value = true
        compose.mainClock.advanceTimeBy(500)
        assertEquals("menu closed", 0, menus())
        assertEquals("controls shown", 1, shown())
    }

    @Test fun anotherVideoClosesTheMenu() {
        val world = world()
        play(world)
        show(world, fullscreen = fullscreen)
        revealControls()
        openSpeedMenu()
        world.online.value = false
        world.player.next()
        compose.mainClock.advanceTimeBy(500)
        assertEquals("menu closed", 0, menus())
    }
}
