package io.github.gthclde.veneer.importer

import io.github.gthclde.veneer.data.backup.Backup
import io.github.gthclde.veneer.data.importer.ImportReport
import io.github.gthclde.veneer.data.importer.Importable

/**
 * Where an import stands; drives the import dialog. An explicit state machine (issue #109):
 * [ImportController] sends the events and runs the effects (reading the file, writing, starting
 * a feed refresh, deleting the work file).
 *
 * - A picked file is read, unless a file is being read or written (then the pick is ignored).
 * - Reading ends in what was found (to confirm), "nothing found", or "could not be read".
 * - A Veneer backup may bring settings; they replace the ones here only when that is ticked.
 * - Only what was found can be confirmed; writing ends in the report, or "importing failed"
 *   (one transaction: nothing was changed).
 * - New subscriptions start a feed refresh.
 * - The dialog can be closed except while reading or writing; closing deletes the work file.
 * - An answer nothing waits for (a read or write result in another state) is ignored.
 */
sealed interface ImportState {
    data object Idle : ImportState
    data object Reading : ImportState
    data class Found(val source: Source, val data: Importable, val useSettings: Boolean = false) : ImportState {
        val hasSettings: Boolean get() = data is Backup && data.settings.isNotEmpty()
    }
    data object Writing : ImportState
    data class Done(val report: ImportReport) : ImportState
    data class Failed(val reason: Reason) : ImportState

    enum class Source { VeneerBackup, NewPipeBackup, NewPipeSubscriptions, Takeout }
    enum class Reason { Unreadable, NewerVersion, NothingFound, WriteFailed }

    sealed interface Event {
        data object Picked : Event
        data class Read(val source: Source, val data: Importable) : Event
        /** The file is none of the known kinds. */
        data object NothingFound : Event
        data object ReadFailed : Event
        /** A backup of a newer Veneer, in a format this one does not know. */
        data object TooNew : Event
        data class UseSettings(val on: Boolean) : Event
        data object Confirmed : Event
        data class Written(val report: ImportReport) : Event
        data object WriteFailed : Event
        data object Dismissed : Event
    }

    sealed interface Effect {
        data object ReadFile : Effect
        data class Write(val data: Importable, val useSettings: Boolean) : Effect
        data object RefreshFeeds : Effect
        data object CleanUp : Effect
    }

    val busy: Boolean get() = this == Reading || this == Writing

    fun on(event: Event): Pair<ImportState, Effect?> = when (event) {
        Event.Picked -> if (busy) this to null else Reading to Effect.ReadFile
        is Event.Read -> when {
            this != Reading -> this to null
            event.data.isEmpty -> Failed(Reason.NothingFound) to null
            else -> Found(event.source, event.data) to null
        }
        Event.NothingFound -> if (this == Reading) Failed(Reason.NothingFound) to null else this to null
        Event.ReadFailed -> if (this == Reading) Failed(Reason.Unreadable) to null else this to null
        Event.TooNew -> if (this == Reading) Failed(Reason.NewerVersion) to null else this to null
        is Event.UseSettings -> if (this is Found && hasSettings) copy(useSettings = event.on) to null else this to null
        Event.Confirmed -> if (this is Found) Writing to Effect.Write(data, useSettings) else this to null
        is Event.Written -> when {
            this != Writing -> this to null
            event.report.subscriptionsAdded > 0 -> Done(event.report) to Effect.RefreshFeeds
            else -> Done(event.report) to null
        }
        Event.WriteFailed -> if (this == Writing) Failed(Reason.WriteFailed) to null else this to null
        Event.Dismissed -> if (busy || this == Idle) this to null else Idle to Effect.CleanUp
    }
}
