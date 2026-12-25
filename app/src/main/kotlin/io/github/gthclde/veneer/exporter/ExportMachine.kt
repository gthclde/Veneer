package io.github.gthclde.veneer.exporter

/**
 * Where an export stands; drives the export dialog. An explicit state machine (issue #109):
 * [ExportController] sends the events and writes the file.
 *
 * - A chosen place is written to, unless an export is running (then the choice is ignored).
 * - Writing ends in what was exported, or "failed".
 * - The dialog can be closed except while writing.
 */
sealed interface ExportState {
    data object Idle : ExportState
    data object Writing : ExportState
    /** Rows per table of the database. */
    data class Done(val rows: Map<String, Int>) : ExportState
    data object Failed : ExportState

    sealed interface Event {
        data object PlaceChosen : Event
        data class Written(val rows: Map<String, Int>) : Event
        data object WriteFailed : Event
        data object Dismissed : Event
    }

    enum class Effect { Write }

    fun on(event: Event): Pair<ExportState, Effect?> = when (event) {
        Event.PlaceChosen -> if (this == Writing) this to null else Writing to Effect.Write
        is Event.Written -> (if (this == Writing) Done(event.rows) else this) to null
        Event.WriteFailed -> (if (this == Writing) Failed else this) to null
        Event.Dismissed -> (if (this == Writing) this else Idle) to null
    }
}
