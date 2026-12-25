package io.github.gthclde.veneer.ui

import io.github.gthclde.veneer.ui.RemotePlaylistState.Effect
import io.github.gthclde.veneer.ui.RemotePlaylistState.Event
import io.github.gthclde.veneer.web.PlaylistPage
import io.github.gthclde.veneer.web.RemotePlaylist
import io.github.gthclde.veneer.web.RemoteVideo
import io.github.gthclde.veneer.web.WebClient
import org.junit.Assert.assertEquals
import org.junit.Test

class RemotePlaylistMachineTest {
    private fun page(videos: Int, more: Boolean = true) = PlaylistPage(
        RemotePlaylist("PL", "List", null, null, null, null, null),
        List(videos) { RemoteVideo("v$it", "Video $it", null, null, 60, isLive = false, isShort = false, viewsText = null, publishedText = null) },
        continuation = if (more) "after $videos" else null,
        client = WebClient("WEB", "1", "2", null, null, null),
    )

    private fun shown(videos: Int, more: Boolean = true) = RemotePlaylistState(Load.Done(page(videos, more)))

    @Test fun theFirstPartLoadsOnceAndAgainOnlyAfterAFailure() {
        val (loading, effect) = RemotePlaylistState().on(Event.Opened)
        assertEquals(RemotePlaylistState(Load.Loading) to Effect.Load, loading to effect)
        for (event in listOf(Event.Opened, Event.Retry)) {
            assertEquals(loading to null, loading.on(event))
            assertEquals(shown(2) to null, shown(2).on(event))
        }
        assertEquals(shown(2) to null, loading.on(Event.Loaded(page(2))))
        val failed = loading.on(Event.LoadFailed).first
        assertEquals(RemotePlaylistState(Load.Failed), failed)
        assertEquals(loading to Effect.Load, failed.on(Event.Retry))
    }

    @Test fun onePartLoadsAtATimeAndOnlyWhenThereIsMore() {
        val (loading, effect) = shown(2).on(Event.MoreWanted)
        assertEquals(Effect.LoadMore(page(2)), effect)
        assertEquals(loading to null, loading.on(Event.MoreWanted))
        assertEquals(shown(4) to null, loading.on(Event.MoreLoaded(page(4))))
        assertEquals(shown(2, more = false) to null, shown(2, more = false).on(Event.MoreWanted))
        assertEquals(RemotePlaylistState() to null, RemotePlaylistState().on(Event.MoreWanted))
    }

    @Test fun aFailedPartKeepsTheListAndCanBeRetried() {
        val failed = shown(2).on(Event.MoreWanted).first.on(Event.MoreFailed).first
        assertEquals(shown(2).copy(more = Load.Failed), failed)
        assertEquals(Effect.LoadMore(page(2)), failed.on(Event.MoreWanted).second)
    }

    @Test fun aWholePlaylistPlaysAtOnce() {
        for (shuffle in listOf(false, true)) {
            assertEquals(shown(3, more = false) to Effect.Play(page(3, more = false), shuffle), shown(3, more = false).on(Event.PlayPressed(shuffle)))
        }
        assertEquals("nothing to play", null, shown(0, more = false).on(Event.PlayPressed(false)).second)
    }

    @Test fun playAllLoadsTheRestFirst() {
        val (first, load) = shown(2).on(Event.PlayPressed(true))
        assertEquals(Effect.LoadMore(page(2)), load)
        assertEquals(true, first.gathering)
        assertEquals("only once", first to null, first.on(Event.PlayPressed(false)))
        assertEquals("the list's end asks too", first to null, first.on(Event.MoreWanted))
        val (second, next) = first.on(Event.MoreLoaded(page(4)))
        assertEquals(Effect.LoadMore(page(4)), next)
        assertEquals(shown(5, more = false) to Effect.Play(page(5, more = false), true), second.on(Event.MoreLoaded(page(5, more = false))))
    }

    @Test fun playAllJoinsAPartAlreadyLoading() {
        val scrolling = shown(2).on(Event.MoreWanted).first
        val (joined, effect) = scrolling.on(Event.PlayPressed(false))
        assertEquals(scrolling.copy(gathering = false) to null, joined to effect)
        assertEquals(Effect.Play(page(4, more = false), false), joined.on(Event.MoreLoaded(page(4, more = false))).second)
    }

    @Test fun playAllPlaysWhatIsThereWhenAPartFailsOrBringsNothingNew() {
        val gathering = shown(2).on(Event.PlayPressed(false)).first
        assertEquals(shown(2).copy(more = Load.Failed) to Effect.Play(page(2), false), gathering.on(Event.MoreFailed))
        assertEquals(shown(2) to Effect.Play(page(2), false), gathering.on(Event.MoreLoaded(page(2))))
    }

    @Test fun playAllStopsLoadingAtTheLimit() {
        val gathering = shown(990).on(Event.PlayPressed(false)).first
        assertEquals(shown(1090) to Effect.Play(page(1090), false), gathering.on(Event.MoreLoaded(page(1090))))
    }

    @Test fun answersNothingWaitsForAreIgnored() {
        for (event in listOf(Event.Loaded(page(9)), Event.LoadFailed, Event.MoreLoaded(page(9)), Event.MoreFailed)) {
            assertEquals(shown(2) to null, shown(2).on(event))
        }
    }
}
