package io.github.gthclde.veneer.ui

import io.github.gthclde.veneer.player.LiveOrder
import org.junit.Assert.assertEquals
import org.junit.Test

class LiveOrderTest {
    /** Newest first, as the feed and YouTube give them; "?" has no readable viewer count. */
    private val live = listOf("a" to "142 watching", "b" to "8.3K watching", "c" to "?", "d" to "1.2K watching")

    private fun order(order: LiveOrder) = sortedLive(live, order) { it.second }.map { it.first }

    @Test fun byViewersBothWaysWithUnreadableCountsLast() {
        assertEquals(listOf("b", "d", "a", "c"), order(LiveOrder.MostViewers))
        assertEquals(listOf("a", "d", "b", "c"), order(LiveOrder.FewestViewers))
    }

    @Test fun byStartBothWays() {
        assertEquals(listOf("a", "b", "c", "d"), order(LiveOrder.Newest))
        assertEquals(listOf("d", "c", "b", "a"), order(LiveOrder.Oldest))
    }
}
