package io.github.gthclde.veneer.ui

/**
 * What is open on the page under the player, as one state with one transition function
 * (issue #109). Owner's decisions of 2026-12-13:
 * - Full screen, turning the phone and collapsing the player to the mini bar only hide the
 *   page for a while. Nothing on it changes: when it comes back, what was open is open and
 *   scrolled where it was. That is why there is no event for them: the state is kept outside
 *   the page, which only shows it.
 * - Another video closes the comments, the description and the chapters, and the page starts
 *   at the top: they belonged to the video before. Whether the whole queue is shown stays, as
 *   the queue is the same.
 * - Back closes the comments first ([takesBack]); with them closed, Back is not the page's.
 */
data class PlayerPage(
    /** The queue entry the page is about; another one starts the page afresh. */
    val videoUid: Long? = null,
    val commentsOpen: Boolean = false,
    val descriptionExpanded: Boolean = false,
    val chaptersOpen: Boolean = false,
    val wholeQueue: Boolean = false,
) {
    sealed interface Event {
        /** The playing queue entry; the same video played again (repeat) is not another one. */
        data class VideoChanged(val uid: Long?) : Event
        data object OpenComments : Event
        /** The close button, or Back while they are open. */
        data object CloseComments : Event
        data object ExpandDescription : Event
        data object CollapseDescription : Event
        data object ToggleChapters : Event
        data object ToggleWholeQueue : Event
    }

    /** Back is the page's while the comments are open: it closes them. */
    val takesBack: Boolean get() = commentsOpen

    fun on(event: Event): PlayerPage = when (event) {
        is Event.VideoChanged -> if (event.uid == videoUid) this else PlayerPage(videoUid = event.uid, wholeQueue = wholeQueue)
        Event.OpenComments -> copy(commentsOpen = true)
        Event.CloseComments -> copy(commentsOpen = false)
        Event.ExpandDescription -> copy(descriptionExpanded = true)
        Event.CollapseDescription -> copy(descriptionExpanded = false)
        Event.ToggleChapters -> copy(chaptersOpen = !chaptersOpen)
        Event.ToggleWholeQueue -> copy(wholeQueue = !wholeQueue)
    }
}
