package io.github.gthclde.veneer.ui

/** What the Back button or gesture does. */
enum class BackAction {
    LeaveFullscreen,
    CloseComments,
    /** The open player goes down to the mini bar. */
    CollapsePlayer,
    /** The page on top (channel, search, playlist, settings) closes. */
    ClosePage,
    /**
     * Nothing above the home tabs takes Back: they may (back to the first tab, end a
     * selection), and otherwise Android does what it does at an app's start page.
     */
    Home,
}

/**
 * What Back does, decided in one place (issue #109). Before, five Back handlers were spread
 * over the screens and the one declared last in the code won. The order, from the top of
 * what is on screen downwards:
 * 1. Full screen is left first.
 * 2. The open player's comments close.
 * 3. The open player goes down to the mini bar.
 * 4. The page on top closes.
 * 5. The home tabs.
 * In picture-in-picture nothing of the app takes Back ([action] is null).
 */
data class BackSituation(
    val pictureInPicture: Boolean = false,
    val fullscreen: Boolean = false,
    /** The player is there (the queue has videos) and open, or on its way to open. */
    val playerOpen: Boolean = false,
    /** The comments are on screen in place of the page under the player. */
    val commentsShown: Boolean = false,
    /** A page lies on top of the home tabs. */
    val pageOpen: Boolean = false,
) {
    val action: BackAction?
        get() = when {
            pictureInPicture -> null
            fullscreen -> BackAction.LeaveFullscreen
            playerOpen && commentsShown -> BackAction.CloseComments
            playerOpen -> BackAction.CollapsePlayer
            pageOpen -> BackAction.ClosePage
            else -> BackAction.Home
        }
}

/**
 * A page opened out of the player (a channel from the video's page) lowers the player to the
 * mini bar. When that page closes again, by Back or by its own arrow, the player comes back up
 * (owner's decision, 2026-12-15): Back leads to where one came from.
 *
 * The page is remembered by its depth in the stack of pages. Pages opened on top of it close
 * first, without the player. Forgotten when the player is opened in between (by a tap on the
 * mini bar or by playing something: one is back at the player already) or when it is gone.
 */
data class PlayerReturn(
    /** Depth of the page that was opened out of the player; null when there is none. */
    val pageDepth: Int? = null,
) {
    sealed interface Event {
        /** A page was opened out of the player and now lies at [depth]. */
        data class OpenedFromPlayer(val depth: Int) : Event
        /** The stack of pages is now [depth] deep. */
        data class PagesChanged(val depth: Int) : Event
        /** The player is open again without that page having closed. */
        data object PlayerOpened : Event
        /** The queue is empty: there is no player. */
        data object PlayerGone : Event
    }

    /** The state after [event], and whether the player comes back up now. */
    fun on(event: Event): Pair<PlayerReturn, Boolean> = when (event) {
        is Event.OpenedFromPlayer -> copy(pageDepth = event.depth) to false
        is Event.PagesChanged -> if (pageDepth != null && event.depth < pageDepth) PlayerReturn() to true else this to false
        Event.PlayerOpened, Event.PlayerGone -> PlayerReturn() to false
    }
}
