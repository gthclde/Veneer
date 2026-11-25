package io.github.gthclde.veneer.player

import org.junit.Assert.assertEquals
import org.junit.Test

class PlayabilityTest {
    @Test
    fun playable() = assertEquals(Playability.Playable, Playability.classify("OK", null))

    @Test
    fun ageRestrictionSeenOnTheDevice() {
        // Exact values from the owner's test of an age-restricted video (decisions log).
        assertEquals(Playability.AgeRestricted, Playability.classify("LOGIN_REQUIRED", "Sign in to confirm your age"))
        assertEquals(Playability.AgeRestricted, Playability.classify("LOGIN_REQUIRED", "Melde dich an, um dein Alter zu bestätigen"))
    }

    @Test
    fun botCheck() {
        assertEquals(Playability.BotCheck, Playability.classify("LOGIN_REQUIRED", "Sign in to confirm you’re not a bot"))
        assertEquals(Playability.BotCheck, Playability.classify("LOGIN_REQUIRED", "Melde dich an, um zu bestätigen, dass du kein Bot bist"))
    }

    @Test
    fun otherSignInReasons() {
        assertEquals(Playability.SignInRequired("This video is private"), Playability.classify("LOGIN_REQUIRED", "This video is private"))
        assertEquals(Playability.SignInRequired(null), Playability.classify("LOGIN_REQUIRED", null))
    }

    @Test
    fun unavailable() {
        assertEquals(Playability.Unavailable("Video unavailable"), Playability.classify("ERROR", "Video unavailable"))
        assertEquals(Playability.Unavailable(null), Playability.classify("UNPLAYABLE", null))
        assertEquals(Playability.Unavailable("Offline"), Playability.classify("LIVE_STREAM_OFFLINE", "Offline"))
    }

    @Test
    fun unknownStatusFallsBackToThePage() {
        assertEquals(Playability.Unknown("CONTENT_CHECK_REQUIRED", "x"), Playability.classify("CONTENT_CHECK_REQUIRED", "x"))
        assertEquals(Playability.Unknown(null, null), Playability.classify(null, null))
    }
}
