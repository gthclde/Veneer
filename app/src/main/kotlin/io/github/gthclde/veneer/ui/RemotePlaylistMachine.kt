package io.github.gthclde.veneer.ui

import io.github.gthclde.veneer.web.PlaylistPage

/**
 * The page of a playlist on YouTube (issue #109): its first part, the parts that follow, and
 * "Play all" or "Shuffle", which first load the rest. [RemotePlaylistScreen] sends the events
 * and runs the effects.
 *
 * - The first part loads when the page opens, and again with Retry after a failure.
 * - Only one part loads at a time, whether scrolling or "Play all" asked for it, so no answer
 *   can overwrite another.
 * - "Play all" loads part after part, up to [PLAY_ALL_LIMIT] videos, then plays. It joins a part
 *   already loading. When a part fails or brings nothing new, it plays what is there.
 * - While "Play all" or "Shuffle" is loading, neither can be pressed again.
 */
data class RemotePlaylistState(
    val page: Load<PlaylistPage> = Load.Idle,
    val more: Load<Unit> = Load.Idle,
    /** "Play all" (false) or "Shuffle" (true) waiting for the rest of the playlist. */
    val gathering: Boolean? = null,
) {
    sealed interface Event {
        data object Opened : Event
        data object Retry : Event
        data class Loaded(val page: PlaylistPage) : Event
        data object LoadFailed : Event
        data object MoreWanted : Event
        data class MoreLoaded(val page: PlaylistPage) : Event
        data object MoreFailed : Event
        data class PlayPressed(val shuffle: Boolean) : Event
    }

    sealed interface Effect {
        data object Load : Effect
        data class LoadMore(val page: PlaylistPage) : Effect
        data class Play(val page: PlaylistPage, val shuffle: Boolean) : Effect
    }

    val loaded: PlaylistPage? get() = (page as? Load.Done)?.value

    fun on(event: Event): Pair<RemotePlaylistState, Effect?> = when (event) {
        Event.Opened -> if (page == Load.Idle) copy(page = Load.Loading) to Effect.Load else this to null
        Event.Retry -> if (page == Load.Failed) copy(page = Load.Loading) to Effect.Load else this to null
        is Event.Loaded -> (if (page == Load.Loading) copy(page = Load.Done(event.page)) else this) to null
        Event.LoadFailed -> (if (page == Load.Loading) copy(page = Load.Failed) else this) to null
        Event.MoreWanted -> {
            val now = loaded
            if (now == null || !now.hasMore || more == Load.Loading) this to null else copy(more = Load.Loading) to Effect.LoadMore(now)
        }
        is Event.MoreLoaded -> when {
            more != Load.Loading -> this to null
            gathering != null -> gather(event.page, gathering, grew = event.page.videos.size > (loaded?.videos?.size ?: 0))
            else -> copy(page = Load.Done(event.page), more = Load.Idle) to null
        }
        Event.MoreFailed -> {
            val now = loaded
            when {
                more != Load.Loading || now == null -> this to null
                gathering != null -> copy(more = Load.Failed, gathering = null) to Effect.Play(now, gathering)
                else -> copy(more = Load.Failed) to null
            }
        }
        is Event.PlayPressed -> {
            val now = loaded
            when {
                now == null || now.videos.isEmpty() || gathering != null -> this to null
                more == Load.Loading -> copy(gathering = event.shuffle) to null
                else -> gather(now, event.shuffle, grew = true)
            }
        }
    }

    /** With [now] there: the next part, or play when there is enough or no more. */
    private fun gather(now: PlaylistPage, shuffle: Boolean, grew: Boolean): Pair<RemotePlaylistState, Effect> =
        if (grew && now.hasMore && now.videos.size < PLAY_ALL_LIMIT) {
            copy(page = Load.Done(now), more = Load.Loading, gathering = shuffle) to Effect.LoadMore(now)
        } else {
            copy(page = Load.Done(now), more = Load.Idle, gathering = null) to Effect.Play(now, shuffle)
        }

    companion object {
        /** The most videos "Play all" and "Shuffle" load from a long playlist before they start. */
        const val PLAY_ALL_LIMIT = 1_000
    }
}
