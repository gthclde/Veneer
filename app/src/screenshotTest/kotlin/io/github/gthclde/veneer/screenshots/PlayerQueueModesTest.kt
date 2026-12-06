package io.github.gthclde.veneer.screenshots

import androidx.media3.common.Player
import io.github.gthclde.veneer.player.RepeatMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Shuffle and repeat (issue #77): from the app and from the system's controls, which see the
 * same modes. Offline, so nothing loads. Runs with the screenshots.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [37], qualifiers = "en-rUS-w412dp-h915dp-420dpi", application = android.app.Application::class)
class PlayerQueueModesTest : ScreenshotBase() {
    private fun startQueue(world: SampleWorld, size: Int = 5) {
        world.online.value = false
        val items = world.feed.take(size).map { world.player.newItem(it.id, it.title, it.channelName, it.durationSeconds) }
        world.player.playNow(items)
        settle()
    }

    @Test fun shuffleFromTheAppAndTheNotification() {
        val world = world()
        show(world)
        startQueue(world)
        val order = world.player.state.value.queue.items.map { it.uid }
        world.player.setShuffle(true)
        settle()
        assertTrue(world.player.state.value.queue.shuffled)
        assertTrue("the system's controls see it", world.player.player.shuffleModeEnabled)
        assertEquals("the playing video stays", order.first(), world.player.state.value.queue.current?.uid)

        world.player.player.setShuffleModeEnabled(false)
        settle()
        assertFalse(world.player.state.value.queue.shuffled)
        assertEquals(order, world.player.state.value.queue.items.map { it.uid })
    }

    @Test fun shuffleButtonOfAPlaylistTurnsShuffleOn() {
        val world = world()
        show(world)
        world.online.value = false
        world.player.playShuffled(world.feed.take(5).map { world.player.newItem(it.id, it.title) })
        settle()
        assertTrue(world.player.state.value.queue.shuffled)
        world.player.playNow(world.feed.take(5).map { world.player.newItem(it.id, it.title) })
        settle()
        assertFalse("Play all plays in order", world.player.state.value.queue.shuffled)
    }

    @Test fun repeatAllGoesFromTheLastVideoToTheFirst() {
        val world = world()
        show(world)
        startQueue(world, size = 3)
        val first = world.player.state.value.queue.current?.uid
        world.player.next()
        world.player.next()
        settle()
        world.player.next()
        settle()
        assertEquals("repeat off: stays on the last", 2, world.player.state.value.queue.currentIndex)

        world.player.setRepeat(RepeatMode.All)
        world.player.next()
        settle()
        assertEquals(first, world.player.state.value.queue.current?.uid)
        assertEquals(Player.REPEAT_MODE_ALL, world.player.player.repeatMode)
        assertEquals("kept for the next start", RepeatMode.All, world.settings.repeatMode)
    }

    @Test fun repeatFromTheSystemControls() {
        val world = world()
        show(world)
        startQueue(world)
        world.player.player.repeatMode = Player.REPEAT_MODE_ONE
        settle()
        assertEquals(RepeatMode.One, world.player.state.value.repeat)
        world.player.setRepeat(RepeatMode.Off)
    }
}
