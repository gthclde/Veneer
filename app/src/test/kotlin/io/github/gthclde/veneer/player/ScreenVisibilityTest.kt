package io.github.gthclde.veneer.player

import org.junit.Assert.assertEquals
import org.junit.Test

class ScreenVisibilityTest {
    private val changes = ArrayList<Boolean>()
    private val screens = ScreenVisibility { changes += it }

    @Test fun oneScreenGoingAndComing() {
        screens.started(1)
        screens.stopped(1)
        screens.started(1)
        assertEquals(listOf(true, false, true), changes)
    }

    @Test fun anOlderScreenStoppingAfterANewerOneStartedLeavesTheAppVisible() {
        screens.started(1)
        screens.started(2)
        screens.stopped(1)
        assertEquals(listOf(true), changes)
        screens.stopped(2)
        assertEquals(listOf(true, false), changes)
    }

    @Test fun aStopWithoutAStartChangesNothing() {
        screens.stopped(7)
        assertEquals(emptyList<Boolean>(), changes)
    }
}
