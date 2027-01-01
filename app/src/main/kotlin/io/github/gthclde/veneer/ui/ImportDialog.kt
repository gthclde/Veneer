package io.github.gthclde.veneer.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import io.github.gthclde.veneer.R
import io.github.gthclde.veneer.importer.ImportController
import io.github.gthclde.veneer.importer.ImportState

/** Reading → what was found (confirm) → writing → what was imported. */
@Composable
fun ImportDialog(controller: ImportController) {
    when (val state = controller.state) {
        ImportState.Idle -> Unit
        ImportState.Reading, ImportState.Writing -> AlertDialog(
            onDismissRequest = {},
            text = {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    CircularProgressIndicator(color = Neon)
                    Text(stringResource(if (state == ImportState.Reading) R.string.import_reading else R.string.import_writing))
                }
            },
            confirmButton = {},
        )
        is ImportState.Found -> {
            val c = state.data.counts
            AlertDialog(
                onDismissRequest = controller::dismiss,
                title = {
                    Text(
                        stringResource(
                            when (state.source) {
                                ImportState.Source.VeneerBackup -> R.string.import_found_veneer
                                ImportState.Source.NewPipeBackup -> R.string.import_found_backup
                                ImportState.Source.NewPipeSubscriptions -> R.string.import_found_newpipe_subscriptions
                                ImportState.Source.Takeout -> R.string.import_found_takeout
                            },
                        ),
                    )
                },
                text = {
                    Column {
                        Lines(
                            pluralLine(R.plurals.import_subscriptions, c.subscriptions),
                            pluralLine(R.plurals.import_history, c.history),
                            pluralLine(R.plurals.import_positions, c.positions),
                            pluralLine(R.plurals.import_watched, c.watched),
                            pluralLine(R.plurals.import_playlists, c.playlists),
                            pluralLine(R.plurals.import_saved_playlists, c.savedPlaylists),
                            pluralLine(R.plurals.import_searches, c.searches),
                        )
                        Text(
                            stringResource(R.string.import_merge_note),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(top = 12.dp),
                        )
                        Skipped(c.skipped, state.source == ImportState.Source.VeneerBackup)
                        if (state.hasSettings) UseSettings(state.useSettings, controller::useSettings)
                    }
                },
                confirmButton = { TextButton(onClick = controller::confirm) { Text(stringResource(R.string.import_do)) } },
                dismissButton = { TextButton(onClick = controller::dismiss) { Text(stringResource(R.string.cancel)) } },
            )
        }
        is ImportState.Done -> {
            val r = state.report
            AlertDialog(
                onDismissRequest = controller::dismiss,
                title = { Text(stringResource(R.string.import_done)) },
                text = {
                    Column {
                        Lines(
                            pluralLine(R.plurals.import_subscriptions_added, r.subscriptionsAdded),
                            pluralLine(R.plurals.import_subscriptions_known, r.subscriptionsKnown),
                            pluralLine(R.plurals.import_history, r.historyEntries),
                            pluralLine(R.plurals.import_positions, r.positions),
                            pluralLine(R.plurals.import_watched, r.watched),
                            pluralLine(R.plurals.import_playlists_created, r.playlistsCreated),
                            pluralLine(R.plurals.import_playlists_merged, r.playlistsMerged),
                            pluralLine(R.plurals.import_playlist_items, r.playlistItems),
                            pluralLine(R.plurals.import_saved_playlists, r.savedPlaylists),
                            pluralLine(R.plurals.import_searches, r.searches),
                        )
                        Skipped(r.skipped.values.sum(), "unreadable" in r.skipped)
                    }
                },
                confirmButton = { TextButton(onClick = controller::dismiss) { Text(stringResource(R.string.import_close)) } },
            )
        }
        is ImportState.Failed -> AlertDialog(
            onDismissRequest = controller::dismiss,
            text = {
                Text(
                    stringResource(
                        when (state.reason) {
                            ImportState.Reason.Unreadable -> R.string.import_unreadable
                            ImportState.Reason.NewerVersion -> R.string.import_newer_version
                            ImportState.Reason.NothingFound -> R.string.import_nothing
                            ImportState.Reason.WriteFailed -> R.string.import_write_failed
                        },
                    ),
                )
            },
            confirmButton = { TextButton(onClick = controller::dismiss) { Text(stringResource(R.string.import_close)) } },
        )
    }
}

@Composable
private fun pluralLine(id: Int, count: Int): String? = if (count > 0) pluralStringResource(id, count, count) else null

@Composable
private fun Lines(vararg lines: String?) {
    lines.filterNotNull().forEach { Text(it) }
}

@Composable
private fun Skipped(total: Int, unreadable: Boolean) {
    if (total > 0) {
        Text(
            pluralStringResource(if (unreadable) R.plurals.import_unreadable_entries else R.plurals.import_skipped, total, total),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 8.dp),
        )
    }
}

/** Settings are the one thing an import replaces, so only when asked to. */
@Composable
private fun UseSettings(checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(top = 12.dp).toggleable(value = checked, role = Role.Checkbox, onValueChange = onChange).padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Checkbox(checked = checked, onCheckedChange = null, colors = veneerCheckboxColors())
        Column(Modifier.weight(1f)) {
            Text(stringResource(R.string.import_use_settings))
            Text(
                stringResource(R.string.import_use_settings_hint),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
