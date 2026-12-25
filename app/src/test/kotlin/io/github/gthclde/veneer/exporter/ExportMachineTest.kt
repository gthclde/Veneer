package io.github.gthclde.veneer.exporter

import io.github.gthclde.veneer.exporter.ExportState.Effect
import io.github.gthclde.veneer.exporter.ExportState.Event
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate

class ExportMachineTest {
    private val rows = mapOf("subscriptions" to 3)
    private val closed = listOf(ExportState.Idle, ExportState.Done(rows), ExportState.Failed)

    @Test fun aChosenPlaceIsWrittenToUnlessAnExportRuns() {
        for (state in closed) assertEquals(ExportState.Writing to Effect.Write, state.on(Event.PlaceChosen))
        assertEquals(ExportState.Writing to null, ExportState.Writing.on(Event.PlaceChosen))
    }

    @Test fun writingEndsInWhatWasExportedOrFailed() {
        assertEquals(ExportState.Done(rows) to null, ExportState.Writing.on(Event.Written(rows)))
        assertEquals(ExportState.Failed to null, ExportState.Writing.on(Event.WriteFailed))
        for (state in closed) {
            assertEquals(state to null, state.on(Event.Written(emptyMap())))
            assertEquals(state to null, state.on(Event.WriteFailed))
        }
    }

    @Test fun theDialogClosesExceptWhileWriting() {
        for (state in closed) assertEquals(ExportState.Idle to null, state.on(Event.Dismissed))
        assertEquals(ExportState.Writing to null, ExportState.Writing.on(Event.Dismissed))
    }

    @Test fun theSuggestedNameCarriesTheDay() {
        assertEquals("veneer-backup-2026-12-05.zip", ExportController.fileName(LocalDate.of(2026, 12, 5)))
    }
}
