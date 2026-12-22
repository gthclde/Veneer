package io.github.gthclde.veneer.ui

import io.github.gthclde.veneer.ui.SeekTaps.Effect
import io.github.gthclde.veneer.ui.SeekTaps.Event
import io.github.gthclde.veneer.ui.SeekTaps.Phase
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SeekTapsMachineTest {
    private fun tapped(vararg forward: Boolean, uid: Long = 1) =
        forward.fold(SeekTaps()) { state, side -> state.on(Event.Tap(side, uid)).first }

    @Test fun `a single tap shows or hides the controls once no second one follows`() {
        val first = SeekTaps().on(Event.Tap(forward = true, uid = 1))
        assertNull("not yet", first.second)
        assertFalse(first.first.seeking)
        assertEquals(Effect.ToggleControls, first.first.on(Event.TimeUp(1)).second)
    }

    @Test fun `a double tap is one step`() {
        val state = tapped(true, true)
        assertTrue(state.seeking)
        val (done, effect) = state.on(Event.TimeUp(1))
        assertEquals(Effect.Seek(10.0), effect)
        assertFalse(done.seeking)
        assertEquals("kept while its display fades", 10.0, done.seconds, 0.0)
    }

    @Test fun `six quick taps on the left are five steps back`() {
        val state = tapped(false, false, false, false, false, false)
        assertEquals(Effect.Seek(-50.0), state.on(Event.TimeUp(1)).second)
        assertFalse(state.forward)
        assertEquals(6, state.taps)
    }

    @Test fun `taps on the other side count in their own direction`() {
        assertEquals(Effect.Seek(10.0), tapped(true, true, true, false).on(Event.TimeUp(1)).second)
        val zero = tapped(true, true, false)
        assertFalse("shown on the last tap's side", zero.forward)
        assertNull("nothing to skip", zero.on(Event.TimeUp(1)).second)
    }

    @Test fun `after the skip the next tap is an ordinary one again`() {
        val next = tapped(true, true).on(Event.TimeUp(1)).first.on(Event.Tap(true, 1)).first
        assertEquals(Phase.First, next.phase)
        assertEquals("a new double tap starts from zero", 10.0, next.on(Event.Tap(true, 1)).first.seconds, 0.0)
    }

    @Test fun `taps never seek in another video`() {
        val state = tapped(true, true)
        assertNull(state.on(Event.TimeUp(2)).second)
        assertNull(state.on(Event.Left(2)).second)
        assertEquals("a tap on the next video starts over", Phase.First, state.on(Event.Tap(true, 2)).first.phase)
    }

    @Test fun `leaving the full player finishes the seek, not a single tap`() {
        assertEquals(Effect.Seek(20.0), tapped(true, true, true).on(Event.Left(1)).second)
        assertNull(tapped(true).on(Event.Left(1)).second)
        assertNull(SeekTaps().on(Event.Left(1)).second)
    }
}
