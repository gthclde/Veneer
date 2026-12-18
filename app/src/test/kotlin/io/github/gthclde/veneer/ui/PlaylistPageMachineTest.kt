package io.github.gthclde.veneer.ui

import io.github.gthclde.veneer.ui.PlaylistPage.Event
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PlaylistPageMachineTest {
    private val loaded = PlaylistPage().on(Event.Loaded(present = true))

    @Test fun theMenuLeadsToOneDialogAtATime() {
        val menu = loaded.on(Event.MenuTapped)
        assertEquals(PlaylistOverlay.Menu, menu.overlay)
        assertEquals(PlaylistOverlay.Rename, menu.on(Event.RenameChosen).overlay)
        assertEquals(PlaylistOverlay.ConfirmDelete, menu.on(Event.DeleteChosen).overlay)
    }

    @Test fun dismissingOrConfirmingClosesWhatIsOpen() {
        for (open in listOf(Event.MenuTapped, Event.RenameChosen, Event.DeleteChosen)) {
            assertNull(loaded.on(open).on(Event.Dismissed).overlay)
            assertNull(loaded.on(open).on(Event.Confirmed).overlay)
        }
    }

    @Test fun notThereBeforeTheFirstAnswerIsOnlyNotLoadedYet() {
        val waiting = PlaylistPage().on(Event.Loaded(present = false))
        assertFalse(waiting.gone)
        assertFalse(waiting.seen)
    }

    @Test fun aPlaylistDeletedWhileOpenClosesTheDialogAndLeavesThePage() {
        val deleted = loaded.on(Event.RenameChosen).on(Event.Loaded(present = false))
        assertTrue(deleted.gone)
        assertNull(deleted.overlay)
    }

    @Test fun nothingOpensOnceThePlaylistIsGone() {
        val gone = loaded.on(Event.Loaded(present = false))
        for (open in listOf(Event.MenuTapped, Event.RenameChosen, Event.DeleteChosen)) {
            assertNull(gone.on(open).overlay)
        }
    }
}
