package io.github.gthclde.veneer.ui

import io.github.gthclde.veneer.ui.FeedView.Effect
import io.github.gthclde.veneer.ui.FeedView.Event
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class FeedViewMachineTest {
    private val all = FeedView(showShorts = true, showStreams = true)

    @Test fun onlyOfferedTabsCanBeChosen() {
        val plain = FeedView()
        assertEquals(listOf(FeedTab.Videos), plain.tabs)
        assertEquals(FeedTab.Videos, plain.on(Event.Select(FeedTab.Shorts)).first.tab)
        assertEquals(FeedTab.Videos, plain.on(Event.Select(FeedTab.Streams)).first.tab)
        assertEquals(listOf(FeedTab.Videos, FeedTab.Shorts, FeedTab.Streams), all.tabs)
        assertEquals(FeedTab.Shorts, all.on(Event.Select(FeedTab.Shorts)).first.tab)
        assertEquals(FeedTab.Streams, all.on(Event.Select(FeedTab.Streams)).first.tab)
    }

    @Test fun switchingOffTheOpenTabGoesBackToVideos() {
        val onShorts = all.copy(tab = FeedTab.Shorts)
        assertEquals(FeedTab.Videos, onShorts.on(Event.ShortsSwitched(false)).first.tab)
        val onStreams = all.copy(tab = FeedTab.Streams)
        assertEquals(FeedTab.Videos, onStreams.on(Event.StreamsSwitched(false)).first.tab)
    }

    @Test fun switchingOffAnotherTabKeepsTheOpenOne() {
        val onStreams = all.copy(tab = FeedTab.Streams)
        assertEquals(FeedTab.Streams, onStreams.on(Event.ShortsSwitched(false)).first.tab)
    }

    @Test fun switchingShortsOnRefreshesAllChannelsOnce() {
        assertEquals(Effect.RefreshAll, FeedView().on(Event.ShortsSwitched(true)).second)
        assertNull("already on", all.on(Event.ShortsSwitched(true)).second)
        assertNull(all.on(Event.ShortsSwitched(false)).second)
    }

    @Test fun theFiltersChangeOnlyThemselves() {
        val (watched, e1) = all.on(Event.HideWatchedSwitched(true))
        assertEquals(all.copy(hideWatched = true), watched)
        assertNull(e1)
        val (hidden, e2) = all.on(Event.ShowHiddenSwitched(true))
        assertEquals(all.copy(showHidden = true), hidden)
        assertNull(e2)
    }

    @Test fun aRestoredTabThatIsNoLongerOfferedBecomesVideos() {
        assertEquals(FeedTab.Videos, FeedView(tab = FeedTab.Shorts).offered().tab)
        assertEquals(FeedTab.Shorts, all.copy(tab = FeedTab.Shorts).offered().tab)
    }
}
