package io.github.gthclde.veneer.ui

import androidx.compose.foundation.gestures.AnchoredDraggableState
import androidx.compose.foundation.gestures.snapTo
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test

/** The player sheet stays at its end when the way between the ends changes length. */
class SheetTravelTest {
    private val upright = 2000f
    private val sideways = 800f

    @Test fun theMiniBarStaysTheMiniBarWhenThePhoneIsTurnedAndTurnedBack() = runBlocking<Unit> {
        val sheet = AnchoredDraggableState(Sheet.Expanded)
        sheet.setTravel(upright)
        sheet.snapTo(Sheet.Collapsed)

        sheet.setTravel(sideways)
        assertEquals(Sheet.Collapsed, sheet.settledValue)
        assertEquals(sideways, sheet.offset)

        sheet.setTravel(upright)
        assertEquals(Sheet.Collapsed, sheet.settledValue)
        assertEquals(upright, sheet.offset)
    }

    @Test fun theOpenPlayerStaysOpen() = runBlocking<Unit> {
        val sheet = AnchoredDraggableState(Sheet.Expanded)
        sheet.setTravel(upright)
        sheet.setTravel(sideways)
        sheet.setTravel(upright)
        assertEquals(Sheet.Expanded, sheet.settledValue)
        assertEquals(0f, sheet.offset)
    }
}
