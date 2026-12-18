package io.github.gthclde.veneer.ui

/** What can be open over a playlist's page; at most one at a time. */
enum class PlaylistOverlay { Menu, Rename, ConfirmDelete }

/**
 * A playlist's page: its menu and dialogs, and whether the playlist still exists, as one state
 * with one transition function (issue #109). Unchanged from the behaviour before; written down
 * 2026-12-16:
 * - The menu leads to Rename or Delete; choosing one closes the menu and opens its dialog.
 * - Confirming or dismissing a dialog closes it.
 * - A playlist that was there and is gone (deleted here, or elsewhere while the page is open)
 *   closes whatever is open and leaves the page. Before the database first answers, "not
 *   there" is only "not loaded yet".
 */
data class PlaylistPage(
    val overlay: PlaylistOverlay? = null,
    /** The playlist has been there; once it is not, it was deleted. */
    val seen: Boolean = false,
    /** Deleted: the page leaves. */
    val gone: Boolean = false,
) {
    sealed interface Event {
        data object MenuTapped : Event
        data object RenameChosen : Event
        data object DeleteChosen : Event
        /** The menu or a dialog was closed without an answer (Cancel, Back, a tap outside). */
        data object Dismissed : Event
        /** A dialog's confirm button: the new name, or the deletion. */
        data object Confirmed : Event
        /** The database's answer: whether the playlist is there. */
        data class Loaded(val present: Boolean) : Event
    }

    fun on(event: Event): PlaylistPage = when (event) {
        Event.MenuTapped -> if (gone) this else copy(overlay = PlaylistOverlay.Menu)
        Event.RenameChosen -> if (gone) this else copy(overlay = PlaylistOverlay.Rename)
        Event.DeleteChosen -> if (gone) this else copy(overlay = PlaylistOverlay.ConfirmDelete)
        Event.Dismissed, Event.Confirmed -> copy(overlay = null)
        is Event.Loaded -> when {
            event.present -> copy(seen = true)
            seen -> copy(overlay = null, gone = true)
            else -> this
        }
    }
}
