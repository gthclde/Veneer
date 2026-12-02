package io.github.gthclde.veneer.ui

import io.github.gthclde.veneer.player.HomeTab
import org.junit.Assert.assertEquals
import org.junit.Test

class DragOrderTest {
    private val order = listOf("a", "b", "c", "d")
    private val widths = mapOf("a" to 100f, "b" to 200f, "c" to 100f, "d" to 100f)
    private fun DragOrder<String>.drag(item: String, by: Float) = moved(item, by) { widths.getValue(it) }

    @Test fun staysInPlaceBeforeTheMiddleOfTheNeighbour() {
        val drag = DragOrder(order, 0f).drag("a", 90f)
        assertEquals(order, drag.order)
        assertEquals(90f, drag.offset)
    }

    @Test fun swapsPastTheMiddleOfTheNeighbour() {
        val drag = DragOrder(order, 0f).drag("a", 110f)
        assertEquals(listOf("b", "a", "c", "d"), drag.order)
        // The finger has not moved: the tab is now 90 px left of its new place.
        assertEquals(-90f, drag.offset)
    }

    @Test fun swapsBackwards() {
        val drag = DragOrder(order, 0f).drag("c", -120f)
        assertEquals(listOf("a", "c", "b", "d"), drag.order)
        assertEquals(80f, drag.offset)
    }

    @Test fun aLongDragPassesSeveralTabs() {
        val drag = DragOrder(order, 0f).drag("a", 380f)
        assertEquals(listOf("b", "c", "d", "a"), drag.order)
        // 380 px moved, 400 px of tabs passed.
        assertEquals(-20f, drag.offset)
    }

    @Test fun doesNotLeaveTheRow() {
        assertEquals(DragOrder(order, 0f), DragOrder(order, 0f).drag("a", -50f))
        assertEquals(DragOrder(order, 0f), DragOrder(order, 0f).drag("d", 50f))
    }

    @Test fun storedOrderIsRead() {
        assertEquals(
            listOf(HomeTab.History, HomeTab.Feed, HomeTab.Subscriptions, HomeTab.Playlists),
            HomeTab.parseOrder("History,Feed,Subscriptions,Playlists"),
        )
    }

    @Test fun unknownAndMissingTabsInTheStoredOrder() {
        assertEquals(HomeTab.entries, HomeTab.parseOrder(null))
        assertEquals(
            listOf(HomeTab.Playlists, HomeTab.Feed, HomeTab.Subscriptions, HomeTab.History),
            HomeTab.parseOrder("Playlists,Gone,Playlists"),
        )
    }
}
