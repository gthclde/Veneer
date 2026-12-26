package io.github.gthclde.veneer.player

import io.github.gthclde.veneer.player.Recovery.Effect
import io.github.gthclde.veneer.player.Recovery.Event
import io.github.gthclde.veneer.player.Recovery.Watch
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class RecoveryMachineTest {
    private fun Recovery.after(vararg events: Event) = events.fold(this) { state, event -> state.on(event).first }

    private val opened = Recovery().after(Event.Load(1), Event.Opened)
    private val paused = opened.after(Event.Started, Event.Playing)

    private fun timeUp(online: Boolean = true, paused: Boolean = false) = Event.TimeUp(online, paused)

    @Test fun `a page that does not start is shown, or waits for the network`() {
        assertEquals(Effect.StartTimer, Recovery(uid = 1).on(Event.Opened).second)
        assertEquals(Effect.NothingPlayed, opened.on(timeUp()).second)
        assertEquals(Effect.WaitForNetwork, opened.on(timeUp(online = false)).second)
    }

    @Test fun `the network coming back loads a page again that has not started`() {
        val (next, effect) = opened.on(Event.NetworkBack)
        assertEquals(Effect.Reload, effect)
        assertNull("the old countdown is over", next.on(timeUp()).second)
        assertEquals("a fresh one", Effect.StartTimer, next.after(Event.Load(1)).on(Event.Opened).second)
        var state = opened
        repeat(Recovery.MAX_REVIVALS + 1) { state = state.after(Event.NetworkBack, Event.Load(1), Event.Opened) }
        assertEquals("not counted as a page that died", 0, state.revivals)
        assertEquals(Effect.Reload, state.on(Event.NetworkBack).second)
    }

    @Test fun `the network coming back changes nothing otherwise`() {
        val others = listOf(Recovery(), paused, paused.after(Event.PlaySent), opened.after(Event.Settled), opened.after(Event.Load(2)))
        for (state in others) assertEquals(state to null, state.on(Event.NetworkBack))
    }

    @Test fun `once started, shown or closed there is nothing to wait for`() {
        for (event in listOf(Event.Started, Event.Playing, Event.Settled, Event.Load(1), Event.Load(2))) {
            val next = opened.after(event)
            assertEquals("$event", Watch.None, next.watch)
            assertNull("$event", next.on(timeUp()).second)
        }
    }

    @Test fun `play that does not work loads the video again`() {
        val (sent, effect) = paused.on(Event.PlaySent)
        assertEquals(Effect.StartTimer, effect)
        assertEquals(Effect.Reload, sent.on(timeUp(paused = true)).second)
        assertNull("not paused: it plays", sent.on(timeUp()).second)
    }

    @Test fun `pause ends the wait for play, not the wait for a page to start`() {
        val sent = paused.after(Event.PlaySent, Event.PauseSent)
        assertNull(sent.on(timeUp(paused = true)).second)
        assertEquals(Watch.Start, opened.after(Event.PauseSent).watch)
    }

    @Test fun `a page is brought back twice, then shown`() {
        var state = opened
        repeat(Recovery.MAX_REVIVALS) {
            val (next, effect) = state.on(Event.PageGone)
            assertEquals(Effect.Reload, effect)
            // Dying as it starts still counts.
            state = next.after(Event.Load(1), Event.Opened, Event.Started)
        }
        assertEquals(Effect.GiveUp, state.on(Event.PageGone).second)
        for (event in listOf(Event.Playing, Event.AskedAgain, Event.Load(2))) {
            assertEquals("$event", Effect.Reload, state.after(event).on(Event.PageGone).second)
        }
    }

    @Test fun `a bot check is retried once per video`() {
        val (retried, effect) = opened.on(Event.BotCheck)
        assertEquals(Effect.Reload, effect)
        val again = retried.after(Event.Load(1), Event.Opened)
        assertEquals(Effect.Block, again.on(Event.BotCheck).second)
        assertEquals("the next video", Effect.Reload, again.after(Event.Load(2), Event.Opened).on(Event.BotCheck).second)
        assertEquals("asked by hand", Effect.Reload, again.after(Event.AskedAgain).on(Event.BotCheck).second)
    }

    @Test fun `a video loaded again goes on where it was`() {
        val playing = PlayerState(phase = Phase.Playing, positionSec = 300.7)
        assertEquals(300L, Recovery.placeToReload(playing, requestedStart = 20))
        assertEquals("after an interruption", 298L, Recovery.placeToReload(playing, 20, rewind = 2.0))
        assertEquals(0L, Recovery.placeToReload(playing.copy(positionSec = 1.0), 20, rewind = 2.0))
    }

    @Test fun `before it plays, the place it was meant to start at counts`() {
        val loading = PlayerState(phase = Phase.Loading, positionSec = 3.0)
        assertEquals(120L, Recovery.placeToReload(loading, requestedStart = 120))
        assertEquals("blocked", 120L, Recovery.placeToReload(PlayerState(phase = Phase.Blocked), 120))
        assertNull("the queue entry decides", Recovery.placeToReload(loading, requestedStart = null))
    }

    @Test fun `a stream comes back at its live edge, unless it was behind`() {
        val live = PlayerState(phase = Phase.Playing, positionSec = 900.0, isLive = true, atLiveHead = true)
        assertNull(Recovery.placeToReload(live, requestedStart = 50))
        assertEquals(900L, Recovery.placeToReload(live.copy(atLiveHead = false), requestedStart = null))
    }
}
