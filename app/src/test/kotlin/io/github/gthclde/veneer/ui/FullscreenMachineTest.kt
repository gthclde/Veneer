package io.github.gthclde.veneer.ui

import io.github.gthclde.veneer.ui.ScreenMode.Event
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FullscreenMachineTest {
    private fun ScreenMode.then(vararg events: Event) = events.fold(this) { mode, event -> mode.reduce(event) }
    private val expanded = ScreenMode().then(Event.PlayerExpanded(true))
    private val sideways = Event.PhoneHeld(Hold.Landscape)
    private val upright = Event.PhoneHeld(Hold.Portrait)

    @Test
    fun turningThePhoneSwitchesFullscreen() {
        val full = expanded.then(sideways)
        assertTrue(full.fullscreen)
        assertEquals(ScreenOrientation.Landscape, full.orientation)
        assertFalse(full.then(upright).fullscreen)
    }

    @Test
    fun buttonFromPortraitThenRotateSidewaysAndBack() {
        val pressed = expanded.then(Event.ButtonPressed)
        assertTrue(pressed.fullscreen)
        assertTrue(pressed.buttonOverride)
        val turned = pressed.then(sideways)
        assertTrue(turned.fullscreen)
        assertFalse("held to match: override ends", turned.buttonOverride)
        assertFalse("turning back upright leaves full screen", turned.then(upright).fullscreen)
    }

    @Test
    fun exitButtonWhileSidewaysThenUprightThenSidewaysAgain() {
        // Owner's case: exiting while held sideways, then upright, then sideways again.
        val exited = expanded.then(sideways, Event.ButtonPressed)
        assertFalse(exited.fullscreen)
        assertEquals(ScreenOrientation.Portrait, exited.orientation)
        assertFalse("still sideways: the button wins", exited.then(sideways).fullscreen)
        val upAgain = exited.then(upright)
        assertFalse(upAgain.buttonOverride)
        assertTrue("sideways again enters full screen", upAgain.then(sideways).fullscreen)
    }

    @Test
    fun exitButtonWorksRightAfterRotatingByHand() {
        val full = expanded.then(sideways)
        assertFalse(full.then(Event.ButtonPressed).fullscreen)
    }

    @Test
    fun collapsingLeavesFullscreenAndFollowsTheSystem() {
        val collapsed = expanded.then(sideways, Event.PlayerExpanded(false))
        assertFalse(collapsed.fullscreen)
        assertEquals(ScreenOrientation.FollowSystem, collapsed.orientation)
        assertFalse("rotation while collapsed does not enter full screen", collapsed.then(upright, sideways).fullscreen)
        assertTrue("expanding while held sideways does", collapsed.then(Event.PlayerExpanded(true)).fullscreen)
    }

    @Test
    fun buttonDoesNothingWhileCollapsed() {
        assertFalse(ScreenMode().then(Event.ButtonPressed).fullscreen)
    }

    @Test
    fun autoRotateOffOnlyTheButtonDecides() {
        val locked = expanded.then(Event.AutoRotateChanged(false))
        assertFalse(locked.then(sideways).fullscreen)
        val pressed = locked.then(Event.ButtonPressed)
        assertTrue(pressed.fullscreen)
        assertTrue("turning the phone does not end it", pressed.then(sideways, upright).fullscreen)
        assertFalse(pressed.then(Event.ButtonPressed).fullscreen)
    }

    @Test
    fun repeatedExpandKeepsState() {
        val full = expanded.then(Event.ButtonPressed)
        assertTrue(full.then(Event.PlayerExpanded(true)).fullscreen)
    }

    @Test
    fun holdFromSensorDegrees() {
        assertEquals(Hold.Portrait, Hold.fromDegrees(10))
        assertEquals(Hold.Portrait, Hold.fromDegrees(350))
        assertEquals(Hold.Portrait, Hold.fromDegrees(185))
        assertEquals(Hold.Landscape, Hold.fromDegrees(95))
        assertEquals(Hold.Landscape, Hold.fromDegrees(260))
        assertNull("diagonal keeps the previous hold", Hold.fromDegrees(45))
        assertNull(Hold.fromDegrees(-1))
    }

    @Test
    fun `end of the queue leaves full screen until the phone is turned upright and back`() {
        val sideways = ScreenMode()
            .reduce(ScreenMode.Event.PlayerExpanded(true))
            .reduce(ScreenMode.Event.PhoneHeld(Hold.Landscape))
        assertTrue(sideways.fullscreen)
        val ended = sideways.reduce(ScreenMode.Event.PlaybackEnded)
        assertFalse(ended.fullscreen)
        // Still held sideways: stays out of full screen.
        assertFalse(ended.reduce(ScreenMode.Event.PhoneHeld(Hold.Landscape)).fullscreen)
        // Upright, then sideways again: full screen as usual.
        assertTrue(ended.reduce(ScreenMode.Event.PhoneHeld(Hold.Portrait)).reduce(ScreenMode.Event.PhoneHeld(Hold.Landscape)).fullscreen)
        // Not in full screen: nothing changes.
        assertEquals(ScreenMode(), ScreenMode().reduce(ScreenMode.Event.PlaybackEnded))
    }
}
