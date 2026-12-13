package io.github.gthclde.veneer.ui

import io.github.gthclde.veneer.ui.PlayerPage.Event
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

/** The page under the player (issue #109): one test per event. */
class PlayerPageMachineTest {
    private fun PlayerPage.then(vararg events: Event) = events.fold(this) { page, event -> page.on(event) }
    private val playing = PlayerPage().then(Event.VideoChanged(1))
    private val everythingOpen = playing.then(Event.OpenComments, Event.ExpandDescription, Event.ToggleChapters, Event.ToggleWholeQueue)

    @Test
    fun startsWithEverythingClosed() {
        assertEquals(PlayerPage(videoUid = 1), playing)
        assertFalse(playing.takesBack)
    }

    @Test
    fun commentsOpenAndCloseAndTakeBackWhileOpen() {
        val open = playing.then(Event.OpenComments)
        assertTrue(open.commentsOpen)
        assertTrue("Back closes them first", open.takesBack)
        val closed = open.then(Event.CloseComments)
        assertFalse(closed.commentsOpen)
        assertFalse(closed.takesBack)
    }

    @Test
    fun descriptionExpandsAndCollapses() {
        val expanded = playing.then(Event.ExpandDescription)
        assertTrue(expanded.descriptionExpanded)
        assertTrue("expanding twice stays expanded", expanded.then(Event.ExpandDescription).descriptionExpanded)
        assertFalse(expanded.then(Event.CollapseDescription).descriptionExpanded)
    }

    @Test
    fun chaptersToggle() {
        assertTrue(playing.then(Event.ToggleChapters).chaptersOpen)
        assertFalse(playing.then(Event.ToggleChapters, Event.ToggleChapters).chaptersOpen)
    }

    @Test
    fun wholeQueueToggles() {
        assertTrue(playing.then(Event.ToggleWholeQueue).wholeQueue)
        assertFalse(playing.then(Event.ToggleWholeQueue, Event.ToggleWholeQueue).wholeQueue)
    }

    @Test
    fun anotherVideoClosesWhatBelongedToTheOldOneButNotTheWholeQueue() {
        val next = everythingOpen.then(Event.VideoChanged(2))
        assertEquals(PlayerPage(videoUid = 2, wholeQueue = true), next)
    }

    @Test
    fun theSameVideoAgainChangesNothing() {
        assertSame(everythingOpen, everythingOpen.then(Event.VideoChanged(1)))
    }

    @Test
    fun anEmptiedQueueClosesEverythingButTheQueueChoice() {
        assertEquals(PlayerPage(videoUid = null, wholeQueue = true), everythingOpen.then(Event.VideoChanged(null)))
    }
}
