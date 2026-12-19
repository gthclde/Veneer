package io.github.gthclde.veneer.ui

/** The feed's tabs. Shorts and Streams are there only while their switch is on. */
enum class FeedTab { Videos, Shorts, Streams }

/**
 * What the feed shows: the tab and the four switches in its menu, as one state with one
 * transition function (issue #109). Unchanged from the behaviour before; written down
 * 2026-12-18:
 * - Shorts, streams and "hide watched" are settings and stay; "show hidden videos" is for this
 *   visit only.
 * - A tab whose switch is off can't be chosen; switching off the tab that is open goes back to
 *   Videos.
 * - Switching Shorts on refreshes all channels at once, so their Shorts lists are there now
 *   rather than at the next refresh ([Effect.RefreshAll]).
 */
data class FeedView(
    val tab: FeedTab = FeedTab.Videos,
    val showShorts: Boolean = false,
    val showStreams: Boolean = false,
    val hideWatched: Boolean = false,
    val showHidden: Boolean = false,
) {
    sealed interface Event {
        data class Select(val tab: FeedTab) : Event
        data class ShortsSwitched(val on: Boolean) : Event
        data class StreamsSwitched(val on: Boolean) : Event
        data class HideWatchedSwitched(val on: Boolean) : Event
        data class ShowHiddenSwitched(val on: Boolean) : Event
    }

    sealed interface Effect {
        data object RefreshAll : Effect
    }

    /** The tabs offered, in their order. */
    val tabs: List<FeedTab>
        get() = listOfNotNull(FeedTab.Videos, FeedTab.Shorts.takeIf { showShorts }, FeedTab.Streams.takeIf { showStreams })

    fun on(event: Event): Pair<FeedView, Effect?> = when (event) {
        is Event.Select -> (if (event.tab in tabs) copy(tab = event.tab) else this) to null
        is Event.ShortsSwitched -> copy(showShorts = event.on).offered() to (if (event.on && !showShorts) Effect.RefreshAll else null)
        is Event.StreamsSwitched -> copy(showStreams = event.on).offered() to null
        is Event.HideWatchedSwitched -> copy(hideWatched = event.on) to null
        is Event.ShowHiddenSwitched -> copy(showHidden = event.on) to null
    }

    /** Back to Videos if the open tab is no longer offered. */
    fun offered(): FeedView = if (tab in tabs) this else copy(tab = FeedTab.Videos)
}
