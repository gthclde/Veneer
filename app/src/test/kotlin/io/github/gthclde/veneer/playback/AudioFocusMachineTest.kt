package io.github.gthclde.veneer.playback

import io.github.gthclde.veneer.playback.AudioFocus.Effect
import io.github.gthclde.veneer.playback.AudioFocus.Event
import io.github.gthclde.veneer.playback.AudioFocus.Hold
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AudioFocusMachineTest {
    private val held = AudioFocus(Hold.Held)

    private fun AudioFocus.after(vararg events: Event) = events.fold(this) { state, event -> state.on(event).first }

    @Test fun `playing asks for the sound once`() {
        val (asked, effect) = AudioFocus().on(Event.Playing)
        assertEquals(Effect.Request, effect)
        assertEquals(held to null, asked.on(Event.Answered(granted = true)))
        assertEquals(held to null, held.on(Event.Playing))
    }

    @Test fun `refused is asked again while the video plays`() {
        val (refused, effect) = AudioFocus().on(Event.Answered(granted = false))
        assertEquals(Hold.Refused, refused.hold)
        assertEquals(Effect.RetryLater, effect)
        assertEquals(Effect.Request, refused.on(Event.RetryDue(playing = true)).second)
        assertNull(refused.on(Event.RetryDue(playing = false)).second)
        assertEquals("the next start asks too", Effect.Request, refused.on(Event.Playing).second)
        assertNull("granted meanwhile", held.on(Event.RetryDue(playing = true)).second)
    }

    @Test fun `stopping gives the sound back`() {
        assertEquals(AudioFocus() to Effect.Abandon, held.on(Event.Stopped))
        assertEquals(AudioFocus() to null, AudioFocus(Hold.Refused).on(Event.Stopped))
        assertEquals(AudioFocus() to null, AudioFocus().on(Event.Stopped))
    }

    @Test fun `a short interruption pauses and resumes`() {
        val (away, pause) = held.on(Event.LostForMoment(playing = true))
        assertEquals(Effect.Pause, pause)
        assertTrue("the car may start it", away.allowsOutsidePlay(1_000))
        assertEquals(held to Effect.Resume, away.on(Event.Back(5_000)))
    }

    @Test fun `asked again while interrupted still resumes`() {
        val away = held.after(Event.LostForMoment(playing = true), Event.LostForMoment(playing = false))
        assertEquals(Effect.Resume, away.on(Event.Back(5_000)).second)
    }

    @Test fun `a video paused by hand stays paused during and shortly after voice typing`() {
        val away = held.after(Event.LostForMoment(playing = false))
        assertFalse("while it lasts", away.allowsOutsidePlay(1_000))
        val (back, effect) = away.on(Event.Back(56_000))
        assertNull(effect)
        // The owner's log: the car's play came 0.1 s and 3.9 s after the sound was back.
        assertFalse(back.allowsOutsidePlay(56_100))
        assertFalse(back.allowsOutsidePlay(59_900))
        assertTrue("later the button works again", back.allowsOutsidePlay(66_000))
        assertTrue("played by hand: no more quiet time", back.after(Event.Playing).allowsOutsidePlay(56_100))
    }

    @Test fun `played on during the interruption - its end changes nothing`() {
        val over = held.after(Event.LostForMoment(playing = true), Event.Playing)
        assertEquals(Hold.PlayedOver, over.hold)
        assertEquals("paused again by hand: stays paused", held to null, over.on(Event.Back(5_000)))
        val again = over.on(Event.LostForMoment(playing = true))
        assertEquals("another sound pauses it again", Effect.Pause, again.second)
        assertEquals(Effect.Resume, again.first.on(Event.Back(5_000)).second)
    }

    @Test fun `lost for good pauses and is asked for afresh`() {
        val (gone, effect) = held.on(Event.LostForGood)
        assertEquals(AudioFocus() to Effect.Pause, gone to effect)
        assertTrue(gone.allowsOutsidePlay(0))
        assertEquals(Effect.Request, gone.on(Event.Playing).second)
    }

    @Test fun `closed during an interruption - nothing resumes and the car's button works`() {
        val closed = held.after(Event.LostForMoment(playing = false), Event.Stopped)
        assertNull(closed.on(Event.Back(5_000)).second)
        assertTrue(closed.allowsOutsidePlay(5_000))
    }

    @Test fun `closing keeps a quiet time that already runs`() {
        val closed = held.after(Event.LostForMoment(playing = false), Event.Back(5_000), Event.Stopped)
        assertFalse(closed.allowsOutsidePlay(6_000))
    }

    @Test fun `the sound is asked for when a video starts to load`() {
        assertEquals(Effect.Request, AudioFocus().on(Event.Loading).second)
        assertEquals("the next one in the queue", held to null, held.on(Event.Loading))
        assertEquals("refused: asked again as it plays", Effect.Request, AudioFocus(Hold.Refused).on(Event.Playing).second)
    }

    @Test fun `a loading video waits - paused as it starts, played afterwards`() {
        val (waiting, effect) = held.on(Event.LostForMoment(playing = false, loading = true))
        assertNull("nothing to pause yet", effect)
        val (paused, pause) = waiting.on(Event.Playing)
        assertEquals(Effect.Pause, pause)
        assertEquals(held to Effect.Resume, paused.on(Event.Back(5_000)))
    }

    @Test fun `a loading video plays by itself when the interruption is over first`() {
        val waiting = held.after(Event.LostForMoment(playing = false, loading = true))
        val (back, effect) = waiting.on(Event.Back(5_000))
        assertNull(effect)
        assertEquals(held to null, back.on(Event.Playing))
    }

    @Test fun `another video opened during the interruption plays`() {
        for (loss in listOf(Event.LostForMoment(playing = true), Event.LostForMoment(playing = false), Event.LostForMoment(playing = false, loading = true))) {
            val opened = held.after(loss, Event.Loading)
            assertNull(opened.on(Event.Playing).second)
            assertNull(opened.on(Event.Back(5_000)).second)
        }
    }
}
