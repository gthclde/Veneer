package io.github.gthclde.veneer.player

import io.github.gthclde.veneer.player.QualityState.Event
import io.github.gthclde.veneer.player.QualityState.Place
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class QualityMachineTest {
    private val lowest = VideoQuality.P144

    private fun QualityState.after(vararg events: Event) = events.fold(this) { state, event -> state.reduce(event) }

    /** As the controller does: what is pending is sent. */
    private fun QualityState.sent() = pending?.let { reduce(Event.Sent(it)) } ?: this

    private fun playing(auto: Boolean, max: VideoQuality = VideoQuality.P720) =
        QualityState(auto = auto, maxUnmetered = max, maxMetered = VideoQuality.P360).after(Event.PageOpened, Event.VideoStarted).sent()

    @Test
    fun autoOffPlaysTheMaximum() {
        val state = QualityState(auto = false, maxUnmetered = VideoQuality.P720)
        assertEquals(QualityTarget.fixed(VideoQuality.P720), state.target)
    }

    @Test
    fun autoOnChoosesUpToTheMaximum() {
        val state = QualityState(auto = true, maxUnmetered = VideoQuality.P720)
        assertEquals(QualityTarget(lowest, VideoQuality.P720), state.target)
    }

    @Test
    fun eachNetworkHasItsMaximum() {
        val state = playing(auto = false)
        val mobile = state.reduce(Event.NetworkChanged(metered = true))
        assertEquals(VideoQuality.P360, mobile.max)
        assertEquals(QualityTarget.fixed(VideoQuality.P360), mobile.pending)
        // The other network's maximum changes nothing now.
        assertNull(mobile.sent().reduce(Event.MaxSet(metered = false, quality = VideoQuality.P1080)).pending)
        assertEquals(QualityTarget.fixed(VideoQuality.P240), mobile.sent().reduce(Event.MaxSet(metered = true, quality = VideoQuality.P240)).pending)
    }

    @Test
    fun aChangeIsSentOnceAndOnlyToAPageThatPlays() {
        val opened = QualityState(auto = false, maxUnmetered = VideoQuality.P720).reduce(Event.PageOpened)
        assertNull(opened.pending)
        // The first request checks that YouTube took the start quality.
        val started = opened.reduce(Event.VideoStarted)
        assertEquals(QualityTarget.fixed(VideoQuality.P720), started.pending)
        assertNull(started.sent().pending)
        assertEquals(QualityTarget.fixed(VideoQuality.P480), started.sent().reduce(Event.MaxSet(false, VideoQuality.P480)).pending)
        // The same choice again asks nothing.
        assertNull(started.sent().reduce(Event.MaxSet(false, VideoQuality.P720)).pending)
    }

    @Test
    fun autoSwitchChangesBetweenFixedAndSpan() {
        val fixed = playing(auto = false)
        val auto = fixed.reduce(Event.AutoSet(true))
        assertEquals(QualityTarget(lowest, VideoQuality.P720), auto.pending)
        assertEquals(QualityTarget.fixed(VideoQuality.P720), auto.sent().reduce(Event.AutoSet(false)).pending)
    }

    @Test
    fun aChoiceMadeBeforeTheVideoPlaysIsNotLost() {
        // Before: the page started with 720p, Auto was picked while it loaded, and nothing was
        // sent ("automatic" and "nothing sent yet" were the same value).
        val state = QualityState(auto = false, maxUnmetered = VideoQuality.P720).after(Event.PageOpened, Event.AutoSet(true), Event.VideoStarted)
        assertEquals(QualityTarget(lowest, VideoQuality.P720), state.pending)
    }

    @Test
    fun aShortTripAwayChangesNothing() {
        val away = playing(auto = false).reduce(Event.AppHidden)
        assertEquals(Place.Away, away.place)
        assertNull(away.pending)
        val back = away.reduce(Event.AppShown)
        assertEquals(Place.Foreground, back.place)
        assertNull(back.pending)
    }

    @Test
    fun backgroundLowersAndForegroundRestoresAFixedQuality() {
        val background = playing(auto = false).after(Event.AppHidden, Event.AwayLong)
        assertEquals(QualityTarget.fixed(lowest), background.pending)
        val back = background.sent().reduce(Event.AppShown)
        assertEquals(Place.Foreground, back.place)
        assertEquals(QualityTarget.fixed(VideoQuality.P720), back.pending)
    }

    @Test
    fun backgroundWithAutoStaysLow() {
        val background = playing(auto = true).after(Event.AppHidden, Event.AwayLong)
        assertEquals(QualityTarget(lowest, VideoQuality.P240), background.pending)
        // A maximum below that stays the maximum.
        assertEquals(QualityTarget.fixed(lowest), playing(auto = true, max = lowest).after(Event.AppHidden, Event.AwayLong).target)
    }

    @Test
    fun comingBackWithAutoAsksForTheQualitySeenBefore() {
        val background = playing(auto = true, max = VideoQuality.P1080)
            .after(Event.Playing(VideoQuality.P720), Event.AppHidden, Event.AwayLong).sent()
            // What plays in the background is not what to come back to.
            .reduce(Event.Playing(VideoQuality.P240))
        val returning = background.reduce(Event.AppShown)
        assertEquals(Place.Returning(VideoQuality.P720), returning.place)
        assertEquals(QualityTarget(VideoQuality.P720, VideoQuality.P1080), returning.pending)
        // Not there yet: the lower limit stays.
        assertEquals(returning.sent().place, returning.sent().reduce(Event.Playing(VideoQuality.P480)).place)
        // There: YouTube chooses freely again.
        val reached = returning.sent().reduce(Event.Playing(VideoQuality.P720))
        assertEquals(Place.Foreground, reached.place)
        assertEquals(QualityTarget(lowest, VideoQuality.P1080), reached.pending)
        // Or after a while.
        assertEquals(Place.Foreground, returning.sent().reduce(Event.ReturnOver).place)
    }

    @Test
    fun theLowerLimitNeverLiesAboveTheMaximum() {
        val returning = playing(auto = true, max = VideoQuality.P1080)
            .after(Event.Playing(VideoQuality.P1080), Event.AppHidden, Event.AwayLong, Event.MaxSet(false, VideoQuality.P480), Event.AppShown)
        // Not a fixed quality (YouTube would load again): one step of room below the maximum.
        assertEquals(QualityTarget(VideoQuality.P360, VideoQuality.P480), returning.target)
        assertEquals(Place.Foreground, returning.reduce(Event.Playing(VideoQuality.P480)).place)
        assertEquals(returning.place, returning.reduce(Event.Playing(VideoQuality.P360)).place)
    }

    @Test
    fun comingBackAtTheMaximumLeavesYouTubeAChoice() {
        val returning = playing(auto = true, max = VideoQuality.P480)
            .after(Event.Playing(VideoQuality.P480), Event.AppHidden, Event.AwayLong, Event.AppShown)
        assertEquals(QualityTarget(VideoQuality.P360, VideoQuality.P480), returning.pending)
    }

    @Test
    fun comingBackWithoutAQualitySeenJustGoesBack() {
        val back = playing(auto = true).after(Event.AppHidden, Event.AwayLong, Event.AppShown)
        assertEquals(Place.Foreground, back.place)
    }

    @Test
    fun aChoiceEndsTheLowerLimit() {
        val returning = playing(auto = true).after(Event.Playing(VideoQuality.P720), Event.AppHidden, Event.AwayLong, Event.AppShown)
        assertEquals(Place.Foreground, returning.reduce(Event.AutoSet(false)).place)
        assertEquals(Place.Foreground, returning.reduce(Event.MaxSet(false, VideoQuality.P360)).place)
        assertEquals(Place.Foreground, returning.reduce(Event.PageOpened).place)
        assertEquals(Place.Away, returning.reduce(Event.AppHidden).place)
    }

    @Test
    fun aVideoOpenedWhileAwayStartsLow() {
        val away = playing(auto = false).reduce(Event.AppHidden)
        assertEquals(QualityTarget.fixed(lowest), away.startTarget())
        val opened = away.reduce(Event.PageOpened)
        assertEquals(Place.Background, opened.place)
        assertEquals(away.startTarget(), opened.target)
        // In the foreground it starts with the user's choice.
        assertEquals(QualityTarget.fixed(VideoQuality.P720), playing(auto = false).startTarget())
    }

    @Test
    fun theBackgroundCanKeepTheQuality() {
        val background = playing(auto = true).after(Event.LowerInBackgroundSet(false), Event.Playing(VideoQuality.P720), Event.AppHidden, Event.AwayLong)
        assertEquals(Place.Background, background.place)
        assertNull(background.pending)
        // Nothing was lowered, so coming back needs no lower limit.
        assertEquals(Place.Foreground, background.reduce(Event.AppShown).place)
        // Switched on while in the background: lowered at once.
        assertEquals(QualityTarget(lowest, VideoQuality.P240), background.reduce(Event.LowerInBackgroundSet(true)).pending)
    }

    @Test
    fun timersThatComeLateDoNothing() {
        val state = playing(auto = true)
        assertEquals(state, state.reduce(Event.AwayLong))
        assertEquals(state, state.reduce(Event.ReturnOver))
        assertEquals(state, state.reduce(Event.AppShown))
    }
}
