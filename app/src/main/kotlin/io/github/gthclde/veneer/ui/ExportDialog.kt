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
import io.github.gthclde.veneer.data.backup.BackupWriter
import io.github.gthclde.veneer.exporter.ExportController
import io.github.gthclde.veneer.exporter.ExportState

/** Writing → what was exported, or that it failed. */
@Composable
fun ExportDialog(controller: ExportController) {
    when (val state = controller.state) {
        ExportState.Idle -> Unit
        ExportState.Writing -> AlertDialog(
            onDismissRequest = {},
            text = {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    CircularProgressIndicator(color = Neon)
                    Text(stringResource(R.string.export_writing))
                }
            },
            confirmButton = {},
        )
        is ExportState.Done -> AlertDialog(
            onDismissRequest = controller::dismiss,
            title = { Text(stringResource(R.string.export_done)) },
            text = {
                Column {
                    EXPORT_LINES.forEach { (table, line) ->
                        val count = state.rows[table] ?: 0
                        if (count > 0) Text(pluralStringResource(line, count, count))
                    }
                    Text(
                        stringResource(R.string.export_note),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 12.dp),
                    )
                }
            },
            confirmButton = { TextButton(onClick = controller::dismiss) { Text(stringResource(R.string.import_close)) } },
        )
        ExportState.Failed -> AlertDialog(
            onDismissRequest = controller::dismiss,
            text = { Text(stringResource(R.string.export_failed)) },
            confirmButton = { TextButton(onClick = controller::dismiss) { Text(stringResource(R.string.import_close)) } },
        )
    }
}

/** What the user knows by name; the other tables (videos, feed) come along unmentioned. */
private val EXPORT_LINES = listOf(
    "subscriptions" to R.plurals.import_subscriptions,
    "watch_history" to R.plurals.import_history,
    "playback_positions" to R.plurals.import_positions,
    BackupWriter.WATCHED to R.plurals.import_watched,
    "playlists" to R.plurals.import_playlists,
    "saved_playlists" to R.plurals.import_saved_playlists,
    "search_history" to R.plurals.import_searches,
)
