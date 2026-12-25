package io.github.gthclde.veneer.ui

import io.github.gthclde.veneer.web.ChannelPage
import io.github.gthclde.veneer.feed.ChannelTab

/**
 * A channel's page (issue #109): which tab shows, and what each tab has loaded. [ChannelScreen]
 * sends the events and runs the effects.
 *
 * - A tab loads when it is first shown. Leaving it does not stop that, and coming back neither
 *   loads it again nor loses what was there.
 * - A tab that failed is tried again when it is shown again, or with Retry.
 * - In each tab one further part loads at a time. Answers belong to the tab that asked, also
 *   when another one shows by then.
 */
data class ChannelPageState(
    val tab: ChannelTab = ChannelTab.Videos,
    val pages: Map<ChannelTab, Load<ChannelPage>> = emptyMap(),
    val more: Map<ChannelTab, Load<Unit>> = emptyMap(),
) {
    sealed interface Event {
        data object Opened : Event
        data class TabChosen(val tab: ChannelTab) : Event
        data object Retry : Event
        data class Loaded(val tab: ChannelTab, val page: ChannelPage) : Event
        data class LoadFailed(val tab: ChannelTab) : Event
        data object MoreWanted : Event
        data class MoreLoaded(val tab: ChannelTab, val page: ChannelPage) : Event
        data class MoreFailed(val tab: ChannelTab) : Event
    }

    sealed interface Effect {
        data class Load(val tab: ChannelTab) : Effect
        data class LoadMore(val tab: ChannelTab, val page: ChannelPage) : Effect
    }

    fun page(of: ChannelTab): ChannelPage? = (pages[of] as? Load.Done)?.value

    /** The header is the same on every tab: taken from whichever has loaded, the shown one first. */
    val header: ChannelPage? get() = page(tab) ?: pages.keys.firstNotNullOfOrNull(::page)

    fun on(event: Event): Pair<ChannelPageState, Effect?> = when (event) {
        Event.Opened, Event.Retry -> show(tab)
        is Event.TabChosen -> show(event.tab)
        is Event.Loaded -> (if (pages[event.tab] == Load.Loading) with(event.tab, Load.Done(event.page)) else this) to null
        is Event.LoadFailed -> (if (pages[event.tab] == Load.Loading) with(event.tab, Load.Failed) else this) to null
        Event.MoreWanted -> {
            val now = page(tab)
            if (now == null || !now.hasMore || more[tab] == Load.Loading) this to null
            else copy(more = more + (tab to Load.Loading)) to Effect.LoadMore(tab, now)
        }
        is Event.MoreLoaded ->
            (if (more[event.tab] == Load.Loading) with(event.tab, Load.Done(event.page)).copy(more = more - event.tab) else this) to null
        is Event.MoreFailed -> (if (more[event.tab] == Load.Loading) copy(more = more + (event.tab to Load.Failed)) else this) to null
    }

    private fun show(shown: ChannelTab): Pair<ChannelPageState, Effect?> = when (pages[shown]) {
        Load.Loading, is Load.Done -> copy(tab = shown) to null
        else -> copy(tab = shown).with(shown, Load.Loading) to Effect.Load(shown)
    }

    private fun with(of: ChannelTab, load: Load<ChannelPage>) = copy(pages = pages + (of to load))
}
