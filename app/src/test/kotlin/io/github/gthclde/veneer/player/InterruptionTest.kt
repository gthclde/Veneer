package io.github.gthclde.veneer.player

import org.junit.Assert.assertEquals
import org.junit.Test

class InterruptionTest {
    private val interruption = Interruption(rewindSeconds = 2.0)

    @Test
    fun `going on after an interruption goes back once`() {
        interruption.paused(itemUid = 7)
        assertEquals(2.0, interruption.resume(itemUid = 7, liveAtHead = false), 0.0)
        assertEquals(0.0, interruption.resume(itemUid = 7, liveAtHead = false), 0.0)
    }

    @Test
    fun `no rewind without an interruption`() {
        assertEquals(0.0, interruption.resume(itemUid = 7, liveAtHead = false), 0.0)
    }

    @Test
    fun `another video, a seek or the user's own pause forget it`() {
        interruption.paused(itemUid = 7)
        assertEquals(0.0, interruption.resume(itemUid = 8, liveAtHead = false), 0.0)

        interruption.paused(itemUid = 7)
        interruption.clear()
        assertEquals(0.0, interruption.resume(itemUid = 7, liveAtHead = false), 0.0)
    }

    @Test
    fun `not at a live stream's live edge`() {
        interruption.paused(itemUid = 7)
        assertEquals(0.0, interruption.resume(itemUid = 7, liveAtHead = true), 0.0)
    }
}
