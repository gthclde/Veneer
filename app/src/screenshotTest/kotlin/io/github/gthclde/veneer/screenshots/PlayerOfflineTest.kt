package io.github.gthclde.veneer.screenshots

import io.github.gthclde.veneer.player.Phase
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Without a network the player waits instead of showing the browser's error page, and loads
 * by itself once the network is back (issue #81). Runs with the screenshots.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [37], qualifiers = "en-rUS-w412dp-h915dp-420dpi", application = android.app.Application::class)
class PlayerOfflineTest : ScreenshotBase() {
    @Test fun waitsForTheNetwork() {
        val world = world()
        show(world)
        world.online.value = false
        val video = world.playing
        world.player.playNow(listOf(world.player.newItem(video.id, video.title, video.channelName, video.durationSeconds)))
        settle()
        assertEquals(Phase.Offline, world.player.state.value.phase)

        world.player.retry()
        settle()
        assertEquals("still no network", Phase.Offline, world.player.state.value.phase)

        world.online.value = true
        settle()
        assertEquals(Phase.Loading, world.player.state.value.phase)
    }
}
