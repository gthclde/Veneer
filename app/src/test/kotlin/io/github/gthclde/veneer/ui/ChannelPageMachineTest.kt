package io.github.gthclde.veneer.ui

import io.github.gthclde.veneer.ui.ChannelPageState.Effect
import io.github.gthclde.veneer.ui.ChannelPageState.Event
import io.github.gthclde.veneer.web.ChannelPage
import io.github.gthclde.veneer.feed.ChannelTab
import io.github.gthclde.veneer.web.RemoteChannel
import io.github.gthclde.veneer.web.WebClient
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ChannelPageMachineTest {
    private fun page(name: String, more: Boolean = true) = ChannelPage(
        RemoteChannel("UC1", name, null, null, null), null, null, emptyList(), emptyList(),
        continuation = if (more) "next" else null,
        client = WebClient("WEB", "1", "2", null, null, null),
    )

    private val opened = ChannelPageState().on(Event.Opened).first
    private val shown = opened.on(Event.Loaded(ChannelTab.Videos, page("videos"))).first

    @Test fun theShownTabLoadsAndFailsAndRetries() {
        assertEquals(Effect.Load(ChannelTab.Shorts), ChannelPageState(ChannelTab.Shorts).on(Event.Opened).second)
        assertEquals(page("videos"), shown.page(ChannelTab.Videos))
        val failed = opened.on(Event.LoadFailed(ChannelTab.Videos)).first
        assertEquals(Load.Failed, failed.pages[ChannelTab.Videos])
        assertEquals(opened to Effect.Load(ChannelTab.Videos), failed.on(Event.Retry))
        assertEquals("nothing failed", shown to null, shown.on(Event.Retry))
    }

    @Test fun aTabLoadsWhenFirstShownAndKeepsLoadingWhenLeft() {
        val (streams, effect) = shown.on(Event.TabChosen(ChannelTab.Streams))
        assertEquals(Effect.Load(ChannelTab.Streams), effect)
        assertEquals("the header stays", page("videos"), streams.header)
        val back = streams.on(Event.TabChosen(ChannelTab.Videos))
        assertEquals(ChannelTab.Videos to null, back.first.tab to back.second)
        assertNull("still loading", back.first.on(Event.TabChosen(ChannelTab.Streams)).second)
        val arrived = back.first.on(Event.Loaded(ChannelTab.Streams, page("streams"))).first
        assertEquals("the answer goes to its own tab", page("videos"), arrived.page(ChannelTab.Videos))
        val again = arrived.on(Event.TabChosen(ChannelTab.Streams))
        assertEquals(page("streams") to null, again.first.header to again.second)
    }

    @Test fun aFailedTabIsTriedAgainWhenShownAgain() {
        val failed = shown.on(Event.TabChosen(ChannelTab.Shorts)).first.on(Event.LoadFailed(ChannelTab.Shorts)).first
        val away = failed.on(Event.TabChosen(ChannelTab.Videos)).first
        assertEquals(Effect.Load(ChannelTab.Shorts), away.on(Event.TabChosen(ChannelTab.Shorts)).second)
    }

    @Test fun oneFurtherPartLoadsAtATimePerTab() {
        val (loading, effect) = shown.on(Event.MoreWanted)
        assertEquals(Effect.LoadMore(ChannelTab.Videos, page("videos")), effect)
        assertEquals(loading to null, loading.on(Event.MoreWanted))
        val streams = loading.on(Event.TabChosen(ChannelTab.Streams)).first.on(Event.Loaded(ChannelTab.Streams, page("streams"))).first
        assertEquals(Effect.LoadMore(ChannelTab.Streams, page("streams")), streams.on(Event.MoreWanted).second)
        val arrived = streams.on(Event.MoreLoaded(ChannelTab.Videos, page("longer", more = false))).first
        assertEquals(page("longer", more = false), arrived.page(ChannelTab.Videos))
        assertEquals(page("streams"), arrived.page(ChannelTab.Streams))
        val whole = arrived.on(Event.TabChosen(ChannelTab.Videos)).first
        assertEquals("no more to come", whole to null, whole.on(Event.MoreWanted))
    }

    @Test fun aFailedPartKeepsTheListAndCanBeRetried() {
        val failed = shown.on(Event.MoreWanted).first.on(Event.MoreFailed(ChannelTab.Videos)).first
        assertEquals(page("videos"), failed.page(ChannelTab.Videos))
        assertEquals(Load.Failed, failed.more[ChannelTab.Videos])
        assertEquals(Effect.LoadMore(ChannelTab.Videos, page("videos")), failed.on(Event.MoreWanted).second)
    }

    @Test fun answersNothingWaitsForAreIgnored() {
        val late = listOf(
            Event.Loaded(ChannelTab.Videos, page("late")), Event.LoadFailed(ChannelTab.Videos),
            Event.MoreLoaded(ChannelTab.Videos, page("late")), Event.MoreFailed(ChannelTab.Videos),
        )
        for (event in late) assertEquals(shown to null, shown.on(event))
    }
}
