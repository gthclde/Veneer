package io.github.gthclde.veneer.ui

import io.github.gthclde.veneer.feed.ChannelRef
import io.github.gthclde.veneer.feed.LinkTarget
import io.github.gthclde.veneer.player.VideoLink
import io.github.gthclde.veneer.ui.SearchPageState.Effect
import io.github.gthclde.veneer.ui.SearchPageState.Event
import io.github.gthclde.veneer.web.SearchPage
import io.github.gthclde.veneer.web.WebClient
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SearchPageMachineTest {
    private val withMore = SearchPage(emptyList(), continuation = "next", client = WebClient("WEB", "1", "2.0", null, null, null))
    private val last = SearchPage(emptyList(), continuation = null)
    private val showing = SearchPageState(query = "lofi", results = Load.Done(withMore), editing = false)

    @Test fun wordsSearchAndShowLoading() {
        val (state, effect) = SearchPageState().on(Event.Submitted("lofi", null))
        assertEquals(SearchPageState(query = "lofi", results = Load.Loading, editing = false), state)
        assertEquals(Effect.Search("lofi"), effect)
        assertEquals(Load.Done(last), state.on(Event.Found(last)).first.results)
        assertEquals(Load.Failed, state.on(Event.Failed).first.results)
    }

    @Test fun aVideoAddressLoadsThatVideo() {
        val text = "https://youtu.be/abc"
        val (state, effect) = SearchPageState().on(Event.Submitted(text, LinkTarget.Video(VideoLink("abc"))))
        assertFalse(state.editing)
        assertEquals(Load.Loading, state.results)
        assertEquals(Effect.LoadVideo("abc", text), effect)
    }

    @Test fun playlistAndChannelIdAddressesOpenTheirPageAndChangeNothingElse() {
        val (byPlaylist, open) = showing.on(Event.Submitted("x", LinkTarget.Playlist("PL1")))
        assertEquals(showing, byPlaylist)
        assertEquals(Effect.Open(Route.RemotePlaylist("PL1", null)), open)
        val (byId, openChannel) = showing.on(Event.Submitted("x", LinkTarget.Channel(ChannelRef.Id("UC1"))))
        assertEquals(showing, byId)
        assertEquals(Effect.Open(Route.Channel("UC1", null)), openChannel)
    }

    @Test fun aChannelNameIsLookedUpThenOpened() {
        val (looking, effect) = SearchPageState().on(Event.Submitted("@name", LinkTarget.Channel(ChannelRef.Path("@name"))))
        assertEquals(Effect.FindChannel("@name"), effect)
        assertEquals(Load.Loading, looking.results)
        val (found, open) = looking.on(Event.ChannelFound("UC1"))
        assertEquals(Effect.Open(Route.Channel("UC1", null)), open)
        assertTrue("ready for typing when coming back", found.editing)
        assertEquals(Load.Idle, found.results)
        assertEquals("not found shows Retry", Load.Failed, looking.on(Event.Failed).first.results)
    }

    @Test fun submittingForgetsAFailedMore() {
        val failed = showing.copy(more = Load.Failed)
        assertEquals(Load.Idle, failed.on(Event.Submitted("x", null)).first.more)
        assertEquals(Load.Idle, failed.on(Event.Submitted("x", LinkTarget.Playlist("PL1"))).first.more)
    }

    @Test fun moreLoadsOnlyWhenThereIsMoreAndOneAtATime() {
        val (loading, effect) = showing.on(Event.MoreWanted)
        assertEquals(Load.Loading, loading.more)
        assertEquals(Effect.LoadMore(withMore), effect)
        assertNull("one at a time", loading.on(Event.MoreWanted).second)
        assertNull("nothing more", showing.copy(results = Load.Done(last)).on(Event.MoreWanted).second)
        assertNull("no results", SearchPageState().on(Event.MoreWanted).second)
    }

    @Test fun moreAppendsOrFails() {
        val loading = showing.on(Event.MoreWanted).first
        val done = loading.on(Event.MoreFound(last)).first
        assertEquals(Load.Done(last), done.results)
        assertEquals(Load.Idle, done.more)
        assertEquals(Load.Failed, loading.on(Event.MoreFailed).first.more)
        assertEquals("a failed more can be tried again", Effect.LoadMore(withMore), loading.on(Event.MoreFailed).first.on(Event.MoreWanted).second)
    }

    @Test fun moreAnswersNobodyWaitsForAreIgnored() {
        assertEquals(showing, showing.on(Event.MoreFound(last)).first)
        assertEquals(showing, showing.on(Event.MoreFailed).first)
    }

    @Test fun switchingTheFilterSearchesTheSameWordsAgain() {
        val (state, effect) = showing.copy(more = Load.Failed).on(Event.FilterChanged)
        assertEquals(SearchPageState(query = "lofi", results = Load.Loading, editing = false), state)
        assertEquals(Effect.Search("lofi"), effect)
        assertEquals("nothing searched yet", SearchPageState() to null, SearchPageState().on(Event.FilterChanged))
    }

    @Test fun typingShowsSuggestions() {
        assertTrue(showing.on(Event.EditStarted).first.editing)
        assertEquals(showing.results, showing.on(Event.EditStarted).first.results)
    }
}
