package io.github.gthclde.veneer.player

import io.github.gthclde.veneer.player.Phase.Event
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PhaseMachineTest {
    @Test fun loadingStartsFromAnyPhaseAndAnEmptyQueueLeavesNothing() {
        for (phase in Phase.entries) {
            assertEquals(Phase.Loading, phase.on(Event.Load(hasItem = true)))
            assertEquals(Phase.Idle, phase.on(Event.Load(hasItem = false)))
        }
    }

    @Test fun stopOfflinePageBlockedStartedAndQueueEndedHoldFromAnyPhase() {
        for (phase in Phase.entries) {
            assertEquals(Phase.Idle, phase.on(Event.Stop))
            assertEquals(Phase.Offline, phase.on(Event.WentOffline))
            assertEquals(Phase.ShowingPage, phase.on(Event.PageShown))
            assertEquals(Phase.Blocked, phase.on(Event.Blocked))
            assertEquals(Phase.Playing, phase.on(Event.Started))
            assertEquals(Phase.Ended, phase.on(Event.QueueEnded))
        }
    }

    @Test fun aPausedPageWhileLoadingIsStillLoading() {
        assertEquals(Phase.Loading, Phase.Loading.on(Event.Progress(paused = true)))
        assertEquals(Phase.Playing, Phase.Loading.on(Event.Progress(paused = false)))
    }

    @Test fun timeUpdatesSwitchBetweenPlayingAndPaused() {
        assertEquals(Phase.Paused, Phase.Playing.on(Event.Progress(paused = true)))
        assertEquals(Phase.Playing, Phase.Paused.on(Event.Progress(paused = false)))
        assertEquals(Phase.Playing, Phase.Playing.on(Event.Progress(paused = false)))
        assertEquals(Phase.Paused, Phase.Paused.on(Event.Progress(paused = true)))
    }

    @Test fun timeUpdatesDoNotLeaveTheEndTheShownPageABlockOrNoPage() {
        for (phase in listOf(Phase.Ended, Phase.ShowingPage, Phase.Blocked, Phase.Idle, Phase.Offline)) {
            assertEquals(phase, phase.on(Event.Progress(paused = false)))
            assertEquals(phase, phase.on(Event.Progress(paused = true)))
        }
    }

    @Test fun playLoadsAgainOnlyWithoutAPage() {
        assertEquals(setOf(Phase.Idle, Phase.Ended, Phase.Offline), Phase.entries.filter { it.playLoads }.toSet())
    }

    @Test fun anEndIsTakenOnceAndNotWhileLoading() {
        assertFalse(Phase.Ended.takesEnd)
        assertFalse(Phase.Loading.takesEnd)
        assertTrue(Phase.Playing.takesEnd)
        assertTrue(Phase.Paused.takesEnd)
    }

    @Test fun aDeadPageIsRevivedOnlyWhileItShouldPlay() {
        assertEquals(setOf(Phase.Playing, Phase.Loading), Phase.entries.filter { it.revivesWhenPageDies }.toSet())
    }

    @Test fun theSystemsMediaControlsShowPlayingPausedAndLoading() {
        assertEquals(setOf(Phase.Playing, Phase.Paused, Phase.Loading), Phase.entries.filter { it.mediaActive }.toSet())
    }
}

class AfterEndTest {
    @Test fun repeatOnePlaysTheSameVideoAgainEvenWithMoreQueued() {
        assertEquals(AfterEnd.Again, AfterEnd.of(RepeatMode.One, hasNext = true, queueSize = 3))
        assertEquals(AfterEnd.Again, AfterEnd.of(RepeatMode.One, hasNext = false, queueSize = 1))
    }

    @Test fun theNextEntryFollowsWhenThereIsOne() {
        assertEquals(AfterEnd.Next, AfterEnd.of(RepeatMode.Off, hasNext = true, queueSize = 2))
        assertEquals(AfterEnd.Next, AfterEnd.of(RepeatMode.All, hasNext = true, queueSize = 2))
    }

    @Test fun repeatAllStartsTheQueueOverOrTheOnlyVideoAgain() {
        assertEquals(AfterEnd.FromTheTop, AfterEnd.of(RepeatMode.All, hasNext = false, queueSize = 2))
        assertEquals(AfterEnd.Again, AfterEnd.of(RepeatMode.All, hasNext = false, queueSize = 1))
    }

    @Test fun withoutRepeatTheQueueEnds() {
        assertEquals(AfterEnd.Stop, AfterEnd.of(RepeatMode.Off, hasNext = false, queueSize = 3))
    }
}
