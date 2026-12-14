package io.github.gthclde.veneer.ui

import io.github.gthclde.veneer.ui.PlayerControls.Event
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

/** The player's controls (issue #109): one test per rule and event. */
class PlayerControlsMachineTest {
    private fun PlayerControls.then(vararg events: Event) = events.fold(this) { c, e -> c.on(e) }
    private val playing = PlayerControls(videoUid = 1).then(Event.Playing(true))

    @Test
    fun startsShownAndHidesWhenIdleWhilePlaying() {
        assertTrue(playing.shown)
        assertTrue(playing.hidesSoon)
        assertFalse(playing.then(Event.Idle).shown)
    }

    @Test
    fun tapShowsAndHides() {
        val hidden = playing.then(Event.TapVideo)
        assertFalse(hidden.shown)
        assertTrue(hidden.then(Event.TapVideo).shown)
    }

    @Test
    fun everyTouchStartsTheWaitOver() {
        assertEquals(playing.touches + 1, playing.then(Event.Touched).touches)
        assertEquals(playing.touches + 1, playing.then(Event.TapVideo).touches)
    }

    @Test
    fun pausedLoadingOrEndedStayShown() {
        val paused = playing.then(Event.Playing(false))
        assertFalse(paused.hidesSoon)
        assertSame(paused, paused.then(Event.Idle))
        assertTrue("playing again starts the wait", paused.then(Event.Playing(true)).hidesSoon)
    }

    @Test
    fun aScreenReaderShowsThemAndKeepsThem() {
        val hidden = playing.then(Event.Idle)
        val reader = hidden.then(Event.ScreenReader(true))
        assertTrue(reader.shown)
        assertFalse(reader.hidesSoon)
        assertTrue("off again: they hide as usual", reader.then(Event.ScreenReader(false)).hidesSoon)
    }

    @Test
    fun oneMenuAtATimeAndNoHidingWhileOpen() {
        val quality = playing.then(Event.OpenMenu(ControlsMenu.Quality))
        assertEquals(ControlsMenu.Quality, quality.menu)
        assertFalse(quality.hidesSoon)
        assertSame(quality, quality.then(Event.Idle))
        val speed = quality.then(Event.OpenMenu(ControlsMenu.Speed))
        assertEquals(ControlsMenu.Speed, speed.menu)
        assertSame("closing another menu changes nothing", speed, speed.then(Event.CloseMenu(ControlsMenu.Quality)))
        val closed = speed.then(Event.CloseMenu(ControlsMenu.Speed))
        assertNull(closed.menu)
        assertTrue(closed.hidesSoon)
    }

    @Test
    fun hidingTheControlsClosesTheMenu() {
        assertNull(playing.then(Event.OpenMenu(ControlsMenu.Captions), Event.TapVideo).menu)
    }

    @Test
    fun aFingerOnTheSeekBarKeepsThemUntilItLifts() {
        val down = playing.then(Event.SeekBarDown)
        assertFalse(down.hidesSoon)
        assertSame(down, down.then(Event.Idle))
        val up = down.then(Event.SeekBarUp)
        assertTrue(up.hidesSoon)
        assertEquals("lifting starts the wait", down.touches + 1, up.touches)
        assertSame(up, up.then(Event.SeekBarUp))
    }

    @Test
    fun anotherVideoClosesTheMenuButNotTheControls() {
        val open = playing.then(Event.OpenMenu(ControlsMenu.Captions))
        val next = open.then(Event.VideoChanged(2))
        assertNull(next.menu)
        assertTrue(next.shown)
        assertSame("the same video again changes nothing", open, open.then(Event.VideoChanged(1)))
    }

    @Test
    fun fullScreenClosesTheMenuAndShowsTheControls() {
        val open = playing.then(Event.OpenMenu(ControlsMenu.Speed))
        val full = open.then(Event.Fullscreen(true))
        assertNull(full.menu)
        assertTrue(full.shown)
        assertTrue(full.hidesSoon)
        val hidden = full.then(Event.Idle)
        val back = hidden.then(Event.Fullscreen(false))
        assertTrue("out of full screen shows them too", back.shown)
        assertEquals(hidden.touches + 1, back.touches)
        assertSame(back, back.then(Event.Fullscreen(false)))
    }
}
