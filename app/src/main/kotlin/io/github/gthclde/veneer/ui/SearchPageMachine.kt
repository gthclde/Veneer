package io.github.gthclde.veneer.ui

import io.github.gthclde.veneer.feed.ChannelRef
import io.github.gthclde.veneer.feed.LinkTarget
import io.github.gthclde.veneer.web.SearchPage

/**
 * The search page's state machine (issue #109): what was searched, its results and the next
 * page, and whether suggestions (typing) or results show. [SearchModel] sends the events and
 * runs the effects (searching, resolving a channel address, loading a video, opening a page).
 *
 * - Submitting words searches; a video address shows that video as the only result; a channel
 *   address or a playlist address opens its page (a channel by name is looked up first).
 *   Submitting always forgets a failed "more".
 * - A channel name that is found opens the channel and leaves the page ready for typing; one
 *   that is not found shows the failure with Retry.
 * - Switching the Shorts filter searches for the same words again. It is offered for words only,
 *   not for an address.
 * - "More" loads only after results with more to come, and one at a time.
 */
data class SearchPageState(
    val query: String? = null,
    val results: Load<SearchPage> = Load.Idle,
    /** Suggestions are shown while typing; a submitted search shows its results. */
    val editing: Boolean = true,
    val more: Load<Unit> = Load.Idle,
) {
    sealed interface Event {
        /** [text] is the normalized, non-empty search; [link] what it points at, if an address. */
        data class Submitted(val text: String, val link: LinkTarget?) : Event
        data object EditStarted : Event
        /** Shorts are left out from now on, or no longer ([SearchModel] knows which). */
        data object FilterChanged : Event
        /** The results of a search, or the single video of a video address. */
        data class Found(val page: SearchPage) : Event
        data object Failed : Event
        data class ChannelFound(val channelId: String) : Event
        data object MoreWanted : Event
        data class MoreFound(val page: SearchPage) : Event
        data object MoreFailed : Event
    }

    sealed interface Effect {
        data class Search(val query: String) : Effect
        data class FindChannel(val path: String) : Effect
        data class LoadVideo(val videoId: String, val text: String) : Effect
        data class Open(val route: Route) : Effect
        data class LoadMore(val page: SearchPage) : Effect
    }

    fun on(event: Event): Pair<SearchPageState, Effect?> = when (event) {
        is Event.Submitted -> submitted(event.text, event.link)
        Event.EditStarted -> copy(editing = true) to null
        Event.FilterChanged ->
            if (query == null) this to null
            else copy(results = Load.Loading, more = Load.Idle) to Effect.Search(query)
        is Event.Found -> copy(results = Load.Done(event.page)) to null
        Event.Failed -> copy(results = Load.Failed) to null
        is Event.ChannelFound -> copy(results = Load.Idle, editing = true) to Effect.Open(Route.Channel(event.channelId, null))
        Event.MoreWanted -> {
            val page = (results as? Load.Done)?.value
            if (page == null || !page.hasMore || more == Load.Loading) this to null
            else copy(more = Load.Loading) to Effect.LoadMore(page)
        }
        is Event.MoreFound -> if (more != Load.Loading) this to null else copy(results = Load.Done(event.page), more = Load.Idle) to null
        Event.MoreFailed -> if (more != Load.Loading) this to null else copy(more = Load.Failed) to null
    }

    private fun submitted(text: String, link: LinkTarget?): Pair<SearchPageState, Effect?> {
        val fresh = copy(more = Load.Idle)
        val showing = fresh.copy(editing = false, query = text, results = Load.Loading)
        return when (link) {
            null -> showing to Effect.Search(text)
            is LinkTarget.Video -> showing to Effect.LoadVideo(link.link.videoId, text)
            is LinkTarget.Playlist -> fresh to Effect.Open(Route.RemotePlaylist(link.playlistId, null))
            is LinkTarget.Channel -> when (val ref = link.ref) {
                is ChannelRef.Id -> fresh to Effect.Open(Route.Channel(ref.channelId, null))
                is ChannelRef.Path -> showing to Effect.FindChannel(ref.path)
            }
        }
    }
}
