package io.github.gthclde.veneer.playback

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class OutsidePlayGuardTest {
    private val guard = OutsidePlayGuard(quietMs = 10_000)

    @Test fun `play from outside is followed when nothing interrupted`() {
        assertTrue(guard.allows(0))
    }

    @Test fun `a video paused by hand stays paused during and shortly after voice typing`() {
        guard.interruptionStarted(resumeLater = false)
        assertFalse("while it lasts", guard.allows(1_000))
        guard.interruptionOver(56_000)
        // The owner's log: the car's play came 0.1 s and 3.9 s after the sound was back.
        assertFalse(guard.allows(56_100))
        assertFalse(guard.allows(59_900))
        assertTrue("later the button works again", guard.allows(66_000))
    }

    @Test fun `a video the interruption paused may be started from outside`() {
        guard.interruptionStarted(resumeLater = true)
        assertTrue(guard.allows(1_000))
        guard.interruptionOver(5_000)
        assertTrue(guard.allows(5_100))
    }

    @Test fun `asked again while already interrupted keeps what was true at first`() {
        guard.interruptionStarted(resumeLater = true)
        guard.interruptionStarted(resumeLater = true)
        guard.interruptionOver(5_000)
        assertTrue(guard.allows(5_100))
    }

    @Test fun `playing by the user's own hand ends the quiet time`() {
        guard.interruptionStarted(resumeLater = false)
        guard.interruptionOver(5_000)
        guard.reset()
        assertTrue(guard.allows(5_100))
    }
}
