package io.github.gthclde.veneer.importer

import io.github.gthclde.veneer.data.backup.Backup
import io.github.gthclde.veneer.data.importer.ImportData
import io.github.gthclde.veneer.data.importer.ImportReport
import io.github.gthclde.veneer.data.importer.ImportedChannel
import io.github.gthclde.veneer.importer.ImportState.Effect
import io.github.gthclde.veneer.importer.ImportState.Event
import io.github.gthclde.veneer.importer.ImportState.Reason
import io.github.gthclde.veneer.importer.ImportState.Source
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ImportMachineTest {
    private val data = ImportData(subscriptions = listOf(ImportedChannel("UC1", "One")))
    private val found = ImportState.Found(Source.NewPipeSubscriptions, data)
    private fun report(added: Int) = ImportReport(added, 0, 0, 0, 0, 0, 0, 0, 0, 0, emptyMap())
    private val all = listOf(
        ImportState.Idle, ImportState.Reading, found, ImportState.Writing,
        ImportState.Done(report(1)), ImportState.Failed(Reason.Unreadable),
    )

    @Test fun aPickedFileIsReadUnlessBusy() {
        for (state in all) {
            val (next, effect) = state.on(Event.Picked)
            if (state.busy) {
                assertEquals(state, next)
                assertNull(effect)
            } else {
                assertEquals(ImportState.Reading, next)
                assertEquals(Effect.ReadFile, effect)
            }
        }
    }

    @Test fun readingEndsInFoundNothingOrUnreadable() {
        assertEquals(found, ImportState.Reading.on(Event.Read(Source.NewPipeSubscriptions, data)).first)
        assertEquals(ImportState.Failed(Reason.NothingFound), ImportState.Reading.on(Event.Read(Source.Takeout, ImportData())).first)
        assertEquals(ImportState.Failed(Reason.NothingFound), ImportState.Reading.on(Event.NothingFound).first)
        assertEquals(ImportState.Failed(Reason.Unreadable), ImportState.Reading.on(Event.ReadFailed).first)
    }

    @Test fun aNewerBackupSaysSo() {
        assertEquals(ImportState.Failed(Reason.NewerVersion) to null, ImportState.Reading.on(Event.TooNew))
    }

    @Test fun settingsAreUsedOnlyWhenTickedAndOnlyFromABackupThatHasThem() {
        val backup = checkNotNull(Backup.parse("""{"format":"veneer-backup","version":1,"tables":{},"settings":{"theme":"DARK"}}"""))
        val offered = ImportState.Reading.on(Event.Read(Source.VeneerBackup, backup)).first
        assertEquals(ImportState.Found(Source.VeneerBackup, backup, useSettings = false), offered)
        assertEquals(Effect.Write(backup, useSettings = false), offered.on(Event.Confirmed).second)
        val ticked = offered.on(Event.UseSettings(true)).first
        assertEquals(Effect.Write(backup, useSettings = true), ticked.on(Event.Confirmed).second)
        assertEquals(offered, ticked.on(Event.UseSettings(false)).first)
        for (state in all) assertEquals(state to null, state.on(Event.UseSettings(true)))
    }

    @Test fun onlyWhatWasFoundCanBeConfirmed() {
        assertEquals(ImportState.Writing to Effect.Write(data, useSettings = false), found.on(Event.Confirmed))
        for (state in all - found) assertEquals(state to null, state.on(Event.Confirmed))
    }

    @Test fun newSubscriptionsRefreshTheFeeds() {
        assertEquals(ImportState.Done(report(2)) to Effect.RefreshFeeds, ImportState.Writing.on(Event.Written(report(2))))
        assertEquals(ImportState.Done(report(0)) to null, ImportState.Writing.on(Event.Written(report(0))))
        assertEquals(ImportState.Failed(Reason.WriteFailed), ImportState.Writing.on(Event.WriteFailed).first)
    }

    @Test fun closingWorksExceptWhileBusyAndCleansUp() {
        for (state in all) {
            val (next, effect) = state.on(Event.Dismissed)
            when {
                state.busy || state == ImportState.Idle -> assertEquals(state to null, next to effect)
                else -> assertEquals(ImportState.Idle to Effect.CleanUp, next to effect)
            }
        }
    }

    @Test fun answersNothingWaitsForAreIgnored() {
        val answers = listOf(
            Event.Read(Source.Takeout, data), Event.NothingFound, Event.ReadFailed, Event.TooNew,
            Event.Written(report(1)), Event.WriteFailed,
        )
        for (state in all - ImportState.Reading - ImportState.Writing) {
            for (answer in answers) assertEquals("$state $answer", state to null, state.on(answer))
        }
        assertEquals(ImportState.Reading to null, ImportState.Reading.on(Event.Written(report(1))))
        assertEquals(ImportState.Writing to null, ImportState.Writing.on(Event.Read(Source.Takeout, data)))
    }
}
