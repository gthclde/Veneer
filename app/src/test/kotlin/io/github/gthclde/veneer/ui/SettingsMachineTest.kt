package io.github.gthclde.veneer.ui

import io.github.gthclde.veneer.ui.SettingsPage.Effect
import io.github.gthclde.veneer.ui.SettingsPage.Event
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SettingsMachineTest {
    private val off = SettingsPage()
    private val on = SettingsPage(adapterUpdatesOn = true)

    @Test fun switchingAdapterUpdatesOnAsksFirst() {
        val (asking, effect) = off.on(Event.AdapterSwitch(true))
        assertEquals(SettingsDialog.AdapterConsent, asking.dialog)
        assertFalse("not on before agreeing", asking.adapterUpdatesOn)
        assertNull(effect)
    }

    @Test fun agreeingSwitchesThemOnAndChecksAtOnce() {
        val (agreed, effect) = off.on(Event.AdapterSwitch(true)).first.on(Event.Agreed)
        assertTrue(agreed.adapterUpdatesOn)
        assertTrue(agreed.checking)
        assertNull(agreed.dialog)
        assertEquals(Effect.SetAdapterUpdates(on = true, checkNow = true), effect)
    }

    @Test fun decliningLeavesThemOff() {
        val (declined, effect) = off.on(Event.AdapterSwitch(true)).first.on(Event.Dismissed)
        assertFalse(declined.adapterUpdatesOn)
        assertNull(declined.dialog)
        assertNull(effect)
    }

    @Test fun switchingOffNeedsNoQuestion() {
        val (switched, effect) = on.on(Event.AdapterSwitch(false))
        assertFalse(switched.adapterUpdatesOn)
        assertNull(switched.dialog)
        assertEquals(Effect.SetAdapterUpdates(on = false, checkNow = false), effect)
    }

    @Test fun checkNowOnlyWhileOnAndNotAlreadyChecking() {
        val (checking, effect) = on.on(Event.CheckNow)
        assertTrue(checking.checking)
        assertEquals(Effect.Check, effect)
        assertNull("already checking", checking.on(Event.CheckNow).second)
        assertNull("updates off", off.on(Event.CheckNow).second)
        assertFalse(checking.on(Event.CheckDone).first.checking)
    }

    @Test fun onAgainWhileACheckRunsDoesNotStartASecondOne() {
        val running = on.on(Event.CheckNow).first
        val (agreed, effect) = running.on(Event.AdapterSwitch(false)).first.on(Event.AdapterSwitch(true)).first.on(Event.Agreed)
        assertTrue(agreed.adapterUpdatesOn)
        assertEquals(Effect.SetAdapterUpdates(on = true, checkNow = false), effect)
    }

    @Test fun eachClearAsksAndOnlyAgreeingDeletes() {
        for (action in ClearAction.entries) {
            val asking = off.on(Event.ClearTapped(action)).first
            assertEquals(SettingsDialog.Clear(action), asking.dialog)
            assertEquals(Effect.Delete(action), asking.on(Event.Agreed).second)
            assertNull(asking.on(Event.Agreed).first.dialog)
            assertNull(asking.on(Event.Dismissed).second)
        }
    }

    @Test fun agreeingWithNoDialogOpenDoesNothing() {
        assertEquals(off to null, off.on(Event.Agreed))
    }
}
