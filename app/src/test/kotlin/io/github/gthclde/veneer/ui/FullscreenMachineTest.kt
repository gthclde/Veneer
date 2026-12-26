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
    private val sideways = Event.PhoneHeld(Hold.SidewaysLeft)
    private val toTheRight = Event.PhoneHeld(Hold.SidewaysRight)
    private val upright = Event.PhoneHeld(Hold.Portrait)

    @Test
    fun turningThePhoneSwitchesFullscreen() {
        val full = expanded.then(sideways)
        assertTrue(full.fullscreen)
        assertEquals(ScreenOrientation.LandscapeLeft, full.orientation)
        assertFalse(full.then(upright).fullscreen)
    }

    @Test
    fun theScreenTurnsToTheSideThePhoneIsHeld() {
        val right = expanded.then(toTheRight)
        assertEquals(ScreenOrientation.LandscapeRight, right.orientation)
        val around = right.then(sideways)
        assertTrue(around.fullscreen)
        assertEquals("turned around", ScreenOrientation.LandscapeLeft, around.orientation)
        val opened = ScreenMode().then(toTheRight, Event.PlayerExpanded(true))
        assertEquals("already held so", ScreenOrientation.LandscapeRight, opened.orientation)
    }

    @Test
    fun theButtonLeavesTheSideToAndroidUntilThePhoneIsHeldSideways() {
        val pressed = expanded.then(Event.ButtonPressed)
        assertEquals(ScreenOrientation.Landscape, pressed.orientation)
        assertEquals(ScreenOrientation.LandscapeRight, pressed.then(toTheRight).orientation)
        val locked = expanded.then(Event.AutoRotateChanged(false), Event.ButtonPressed)
        assertEquals("also without auto-rotate", ScreenOrientation.LandscapeRight, locked.then(toTheRight).orientation)
    }

    @Test
    fun turningAroundAfterTheExitButtonStaysOutOfFullscreen() {
        assertFalse(expanded.then(sideways, Event.ButtonPressed, toTheRight).fullscreen)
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
    fun collapsedUprightWithThePhoneLyingFlatStaysUprightUntilItIsFelt() {
        // Watched sideways, put down flat (no more readings), left full screen with the button.
        val flat = expanded.then(sideways, Event.ButtonPressed)
        assertEquals(ScreenOrientation.Portrait, flat.orientation)
        val collapsed = flat.then(Event.PlayerExpanded(false))
        assertEquals("not handed to Android, which last measured sideways", ScreenOrientation.Portrait, collapsed.orientation)
        assertEquals("collapsing again changes nothing", collapsed, collapsed.then(Event.PlayerExpanded(false)))
        assertEquals("picked up: Android decides again", ScreenOrientation.FollowSystem, collapsed.then(Event.PhoneFelt).orientation)
        assertEquals("a hold counts as a reading", ScreenOrientation.FollowSystem, collapsed.then(sideways).orientation)
    }

    @Test
    fun collapsedFromSidewaysFullScreenFollowsTheSystemAtOnce() {
        val collapsed = expanded.then(sideways, Event.PlayerExpanded(false))
        assertFalse(collapsed.keepUpright)
        assertEquals(ScreenOrientation.FollowSystem, collapsed.orientation)
    }

    @Test
    fun expandingAgainEndsKeepingUpright() {
        val again = expanded.then(Event.PlayerExpanded(false), Event.PlayerExpanded(true), Event.PlayerExpanded(false), Event.PhoneFelt)
        assertFalse(again.keepUpright)
        assertFalse(expanded.then(Event.PlayerExpanded(false), Event.PlayerExpanded(true)).keepUpright)
        assertEquals("never expanded: nothing to keep", ScreenMode(), ScreenMode().then(Event.PhoneFelt, Event.PlayerExpanded(false)))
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
        assertEquals(Hold.SidewaysRight, Hold.fromDegrees(95))
        assertEquals(Hold.SidewaysLeft, Hold.fromDegrees(260))
        assertNull("diagonal keeps the previous hold", Hold.fromDegrees(45))
        assertNull(Hold.fromDegrees(-1))
    }

    @Test
    fun `end of the queue leaves full screen until the phone is turned upright and back`() {
        val sideways = ScreenMode()
            .reduce(ScreenMode.Event.PlayerExpanded(true))
            .reduce(ScreenMode.Event.PhoneHeld(Hold.SidewaysLeft))
        assertTrue(sideways.fullscreen)
        val ended = sideways.reduce(ScreenMode.Event.PlaybackEnded)
        assertFalse(ended.fullscreen)
        // Still held sideways: stays out of full screen.
        assertFalse(ended.reduce(ScreenMode.Event.PhoneHeld(Hold.SidewaysLeft)).fullscreen)
        // Upright, then sideways again: full screen as usual.
        assertTrue(ended.reduce(ScreenMode.Event.PhoneHeld(Hold.Portrait)).reduce(ScreenMode.Event.PhoneHeld(Hold.SidewaysLeft)).fullscreen)
        // Not in full screen: nothing changes.
        assertEquals(ScreenMode(), ScreenMode().reduce(ScreenMode.Event.PlaybackEnded))
    }

    private val vertical = Event.VideoShape(vertical = true)
    private val horizontal = Event.VideoShape(vertical = false)

    @Test
    fun aVerticalVideoIsFullScreenUprightAndOnlyTheButtonSwitchesIt() {
        val short = expanded.then(vertical)
        assertFalse("turning the phone does nothing", short.then(sideways).fullscreen)
        assertEquals(ScreenOrientation.Portrait, short.then(sideways).orientation)
        val full = short.then(Event.ButtonPressed)
        assertTrue(full.fullscreen)
        assertEquals(ScreenOrientation.Portrait, full.orientation)
        assertFalse(full.buttonOverride)
        assertTrue("held sideways and upright again: still full screen", full.then(sideways, upright).fullscreen)
        assertFalse(full.then(Event.ButtonPressed).fullscreen)
    }

    @Test
    fun fullScreenTurnsWithTheShapeOfTheNextVideo() {
        val landscape = expanded.then(sideways)
        val short = landscape.then(vertical)
        assertTrue(short.fullscreen)
        assertEquals(ScreenOrientation.Portrait, short.orientation)
        // Back to a horizontal video while the phone is still sideways: landscape, held to match.
        val wide = short.then(horizontal)
        assertTrue(wide.fullscreen)
        assertEquals(ScreenOrientation.LandscapeLeft, wide.orientation)
        assertFalse(wide.buttonOverride)
        // Held upright meanwhile: landscape until the phone is turned to match.
        val wideUpright = short.then(upright, horizontal)
        assertTrue(wideUpright.fullscreen)
        assertTrue(wideUpright.buttonOverride)
        assertFalse(wideUpright.then(sideways, upright).fullscreen)
    }

    @Test
    fun aHorizontalVideoAfterAVerticalOneOutsideFullScreenGoesByTheHold() {
        val short = expanded.then(vertical, sideways)
        assertFalse(short.fullscreen)
        assertTrue(short.then(horizontal).fullscreen)
        assertFalse(expanded.then(vertical, horizontal).fullscreen)
    }

    @Test
    fun theEndOfAVerticalVideoLeavesFullScreen() {
        val ended = expanded.then(vertical, Event.ButtonPressed, Event.PlaybackEnded)
        assertFalse(ended.fullscreen)
        assertFalse(ended.buttonOverride)
        assertEquals(ScreenOrientation.Portrait, ended.orientation)
    }

    @Test
    fun expandingWithAVerticalVideoWhileSidewaysStaysUpright() {
        val collapsed = ScreenMode().then(vertical, sideways, Event.PlayerExpanded(true))
        assertFalse(collapsed.fullscreen)
        assertEquals(ScreenOrientation.Portrait, collapsed.orientation)
    }

    @Test
    fun turningWhileDraggingWaitsForTheFingerToLift() {
        val dragging = expanded.then(Event.Reordering(true), sideways)
        assertFalse("no full screen in the middle of a drag", dragging.fullscreen)
        assertEquals(Hold.SidewaysLeft, dragging.hold)
        assertTrue("lifted while still sideways: full screen now", dragging.then(Event.Reordering(false)).fullscreen)
        val turnedBack = dragging.then(upright, Event.Reordering(false))
        assertFalse("turned back before lifting: nothing happens", turnedBack.fullscreen)
    }
}
