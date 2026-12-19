package io.github.gthclde.veneer.ui

import io.github.gthclde.veneer.R

/** What can be deleted from the settings, each after a question. */
enum class ClearAction(val label: Int, val question: Int) {
    WatchHistory(R.string.history_clear, R.string.history_clear_confirm),
    Positions(R.string.settings_clear_positions, R.string.settings_clear_positions_confirm),
    Searches(R.string.settings_clear_searches, R.string.settings_clear_searches_confirm),
}

/** The settings page's dialogs; at most one is open. */
sealed interface SettingsDialog {
    /** Consent before adapter updates are switched on (F-Droid policy). */
    data object AdapterConsent : SettingsDialog
    data class Clear(val action: ClearAction) : SettingsDialog
}

/**
 * The settings page's dialogs and the adapter update switch with its check, as one state with
 * one transition function (issue #109). The plain switches only mirror a setting each and stay
 * as they are. Unchanged from the behaviour before; written down 2026-12-19:
 * - Switching adapter updates on asks first; only agreeing switches them on, and then looks for
 *   an update at once. Switching them off needs no question.
 * - "Check now" is there only while updates are on, and does nothing while a check runs.
 * - Each "clear" asks first; agreeing deletes, Cancel or Back deletes nothing.
 * - One edge that was never decided: switched off and on again while a check is still running,
 *   agreeing does not start a second check; the running one counts.
 */
data class SettingsPage(
    val dialog: SettingsDialog? = null,
    val adapterUpdatesOn: Boolean = false,
    val checking: Boolean = false,
) {
    sealed interface Event {
        data class AdapterSwitch(val on: Boolean) : Event
        data object CheckNow : Event
        data object CheckDone : Event
        data class ClearTapped(val action: ClearAction) : Event
        /** The open dialog's confirm button. */
        data object Agreed : Event
        /** Cancel, Back or a tap outside the open dialog. */
        data object Dismissed : Event
    }

    sealed interface Effect {
        data class SetAdapterUpdates(val on: Boolean, val checkNow: Boolean) : Effect
        data object Check : Effect
        data class Delete(val action: ClearAction) : Effect
    }

    fun on(event: Event): Pair<SettingsPage, Effect?> = when (event) {
        is Event.AdapterSwitch -> when {
            event.on == adapterUpdatesOn -> this to null
            event.on -> copy(dialog = SettingsDialog.AdapterConsent) to null
            else -> copy(adapterUpdatesOn = false) to Effect.SetAdapterUpdates(on = false, checkNow = false)
        }
        Event.CheckNow -> if (adapterUpdatesOn && !checking) copy(checking = true) to Effect.Check else this to null
        Event.CheckDone -> copy(checking = false) to null
        is Event.ClearTapped -> copy(dialog = SettingsDialog.Clear(event.action)) to null
        Event.Agreed -> when (val open = dialog) {
            SettingsDialog.AdapterConsent ->
                copy(dialog = null, adapterUpdatesOn = true, checking = true) to Effect.SetAdapterUpdates(on = true, checkNow = !checking)
            is SettingsDialog.Clear -> copy(dialog = null) to Effect.Delete(open.action)
            null -> this to null
        }
        Event.Dismissed -> copy(dialog = null) to null
    }
}
