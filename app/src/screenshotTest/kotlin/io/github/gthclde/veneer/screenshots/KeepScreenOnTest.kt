package io.github.gthclde.veneer.screenshots

import android.view.View
import android.view.ViewGroup
import io.github.gthclde.veneer.player.Phase
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * The screen stays on while a video plays, and only then (issue #85: Gecko's own lock kept it
 * on in the background). Runs with the screenshots.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [37], qualifiers = "en-rUS-w412dp-h915dp-420dpi", application = android.app.Application::class)
class KeepScreenOnTest : ScreenshotBase() {
    private fun screenKeptOn(): Boolean {
        fun View.any(): Boolean = keepScreenOn || (this is ViewGroup && (0 until childCount).any { getChildAt(it).any() })
        return compose.activity.window.decorView.any()
    }

    @Test fun onlyWhilePlaying() {
        val world = world()
        play(world)
        show(world)
        settle()
        assertTrue("playing", screenKeptOn())

        world.player.showForScreenshot(world.player.state.value.copy(phase = Phase.Paused))
        settle()
        assertFalse("paused", screenKeptOn())

        world.player.showForScreenshot(world.player.state.value.copy(phase = Phase.Playing))
        settle()
        back()
        settle()
        assertTrue("playing in the mini player", screenKeptOn())

        world.player.clearQueue()
        settle()
        assertFalse("player closed", screenKeptOn())
    }
}
