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
