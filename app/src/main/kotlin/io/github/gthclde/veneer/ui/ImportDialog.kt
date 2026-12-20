package io.github.gthclde.veneer.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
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
            val d = state.data
            AlertDialog(
                onDismissRequest = controller::dismiss,
                title = {
                    Text(
                        stringResource(
                            when (state.source) {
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
                            pluralLine(R.plurals.import_subscriptions, d.subscriptions.size),
                            pluralLine(R.plurals.import_history, d.history.size),
                            pluralLine(R.plurals.import_positions, d.positions.count { !it.finished }),
                            pluralLine(R.plurals.import_watched, d.positions.count { it.finished }),
                            pluralLine(R.plurals.import_playlists, d.playlists.size),
                            pluralLine(R.plurals.import_saved_playlists, d.savedPlaylists.size),
                            pluralLine(R.plurals.import_searches, d.searches.size),
                        )
                        Text(
                            stringResource(R.string.import_merge_note),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(top = 12.dp),
                        )
                        Skipped(d.skipped)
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
                        Skipped(r.skipped)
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
private fun Skipped(skipped: Map<String, Int>) {
    val total = skipped.values.sum()
    if (total > 0) {
        Text(
            pluralStringResource(R.plurals.import_skipped, total, total),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 8.dp),
        )
    }
}
