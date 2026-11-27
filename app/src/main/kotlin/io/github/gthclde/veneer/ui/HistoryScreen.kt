package io.github.gthclde.veneer.ui

import android.text.format.DateUtils
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.github.gthclde.veneer.R
import io.github.gthclde.veneer.data.repo.HistoryRepository
import io.github.gthclde.veneer.player.PlayerController
import kotlinx.coroutines.launch

/**
 * Watch history, last watched first. Playing an entry continues where it was left (resume
 * rule: videos opened directly continue from the saved position).
 */
@Composable
fun HistoryScreen(
    history: HistoryRepository,
    player: PlayerController,
    onOpenChannel: (channelId: String, name: String?) -> Unit,
    modifier: Modifier,
) {
    val entries by remember { history.observeHistory() }.collectAsState(initial = null)
    val scope = rememberCoroutineScope()
    var confirmClear by remember { mutableStateOf(false) }

    Column(modifier) {
        Row(Modifier.fillMaxWidth().padding(start = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            Spacer(Modifier.weight(1f))
            var menu by remember { mutableStateOf(false) }
            Box {
                IconButton(onClick = { menu = true }) {
                    Icon(painterResource(R.drawable.ic_more_vert), contentDescription = stringResource(R.string.video_more), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.history_clear)) },
                        enabled = !entries.isNullOrEmpty(),
                        onClick = { menu = false; confirmClear = true },
                    )
                }
            }
        }
        val items = entries.orEmpty()
        if (entries != null && items.isEmpty()) {
            Box(Modifier.fillMaxSize().padding(24.dp)) {
                Text(stringResource(R.string.history_empty), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            return@Column
        }
        LazyColumn(Modifier.weight(1f)) {
            items(items, key = { it.video.id }) { entry ->
                val watched = entry.finishedAt != null
                val video = entry.video
                val ago = DateUtils.getRelativeTimeSpanString(entry.lastWatchedAt, System.currentTimeMillis(), DateUtils.MINUTE_IN_MILLIS).toString()
                VideoRow(
                    video = video,
                    positionMs = entry.positionMs,
                    watched = watched,
                    details = listOfNotNull(video.channelName, ago).joinToString(" · "),
                    // Opened directly, so it continues where it was left (playNow marks it).
                    onPlay = { player.playNow(listOf(player.queueItem(video))) },
                    onPlayNext = { player.playNext(listOf(player.queueItem(video))) },
                    onEnqueue = { player.enqueue(listOf(player.queueItem(video))) },
                    onOpenChannel = video.channelId?.let { id -> { onOpenChannel(id, video.channelName) } },
                    actions = listOf(
                        watchedAction(history, video, watched),
                        addToPlaylistAction(video),
                        RowAction(stringResource(R.string.history_remove)) { scope.launch { history.removeFromHistory(video.id) } },
                    ),
                )
            }
        }
    }

    if (confirmClear) {
        AlertDialog(
            onDismissRequest = { confirmClear = false },
            text = { Text(stringResource(R.string.history_clear_confirm)) },
            confirmButton = {
                TextButton(onClick = {
                    confirmClear = false
                    scope.launch { history.clearWatchHistory() }
                }) { Text(stringResource(R.string.history_clear_do)) }
            },
            dismissButton = { TextButton(onClick = { confirmClear = false }) { Text(stringResource(R.string.cancel)) } },
        )
    }
}
