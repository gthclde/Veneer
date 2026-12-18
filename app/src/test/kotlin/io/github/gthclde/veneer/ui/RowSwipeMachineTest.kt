package io.github.gthclde.veneer.ui

import io.github.gthclde.veneer.ui.RowSwipe.Effect
import io.github.gthclde.veneer.ui.RowSwipe.Event
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class RowSwipeMachineTest {
    private val ready = RowSwipe(width = 300)

    private fun RowSwipe.run(vararg events: Event): Pair<RowSwipe, List<Effect>> {
        var state = this
        val effects = mutableListOf<Effect>()
        for (e in events) {
            val (next, effect) = state.on(e)
            state = next
            effect?.let(effects::add)
        }
        return state to effects
    }

    @Test fun letGoPastAThirdToTheRightMarksWatchedOnce() {
        val (state, effects) = ready.run(Event.FingerDown, Event.Moved(60f), Event.Moved(60f), Event.FingerUp)
        assertEquals(listOf(Effect.Tick, Effect.Run(SwipeAction.Watched)), effects)
        assertEquals(false, state.held)
    }

    @Test fun letGoPastAThirdToTheLeftHides() {
        val (_, effects) = ready.run(Event.FingerDown, Event.Moved(-150f), Event.FingerUp)
        assertEquals(listOf(Effect.Tick, Effect.Run(SwipeAction.Hide)), effects)
    }

    @Test fun letGoShortOfAThirdDoesNothing() {
        val (_, effects) = ready.run(Event.FingerDown, Event.Moved(99f), Event.FingerUp)
        assertEquals(emptyList<Effect>(), effects)
    }

    @Test fun goingBackUnderTheThirdAndOutAgainTicksAgain() {
        val (_, effects) = ready.run(Event.FingerDown, Event.Moved(120f), Event.Moved(-40f), Event.Moved(40f), Event.FingerUp)
        assertEquals(listOf(Effect.Tick, Effect.Tick, Effect.Run(SwipeAction.Watched)), effects)
    }

    @Test fun aJumpFromOneSideArmedToTheOtherTicksForTheNewSide() {
        val (_, effects) = ready.run(Event.FingerDown, Event.Moved(120f), Event.Moved(-240f), Event.FingerUp)
        assertEquals(listOf(Effect.Tick, Effect.Tick, Effect.Run(SwipeAction.Hide)), effects)
    }

    @Test fun nothingIsArmedBeforeTheWidthIsKnown() {
        val (state, effects) = RowSwipe().run(Event.FingerDown, Event.Moved(500f), Event.FingerUp)
        assertNull(state.armed)
        assertEquals(emptyList<Effect>(), effects)
    }

    @Test fun theRowSlidesBackAfterLettingGo() {
        val (state, _) = ready.run(Event.FingerDown, Event.Moved(150f), Event.FingerUp, Event.SlidBack(75f), Event.SlidBack(0f))
        assertEquals(0f, state.offset)
    }

    @Test fun aFingerThatCatchesTheSlidingRowTakesItFromWhereItIs() {
        val (caught, _) = ready.run(Event.FingerDown, Event.Moved(150f), Event.FingerUp, Event.SlidBack(80f), Event.FingerDown)
        assertEquals(80f, caught.offset)
        // The slide back's last frames no longer move it.
        val (held, _) = caught.run(Event.SlidBack(10f))
        assertEquals(80f, held.offset)
        val (_, effects) = held.run(Event.Moved(30f), Event.FingerUp)
        assertEquals(listOf(Effect.Tick, Effect.Run(SwipeAction.Watched)), effects)
    }

    @Test fun aSecondLetGoWithoutAFingerDownDoesNothing() {
        val (state, _) = ready.run(Event.FingerDown, Event.Moved(150f), Event.FingerUp)
        assertNull(state.on(Event.FingerUp).second)
    }
}
