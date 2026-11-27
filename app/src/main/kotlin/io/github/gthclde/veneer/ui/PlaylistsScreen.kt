package io.github.gthclde.veneer.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import io.github.gthclde.veneer.R
import io.github.gthclde.veneer.data.repo.HistoryRepository
import io.github.gthclde.veneer.data.repo.PlaylistRepository
import io.github.gthclde.veneer.player.PlayerController
import kotlinx.coroutines.launch

/** The local playlists, by name; tap one to open it. */
@Composable
fun PlaylistsScreen(playlists: PlaylistRepository, onOpen: (Long) -> Unit, modifier: Modifier) {
    val all by remember { playlists.observePlaylists() }.collectAsState(initial = null)
    val scope = rememberCoroutineScope()
    var naming by remember { mutableStateOf(false) }
    Column(modifier) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.weight(1f))
            OutlinedButton(onClick = { naming = true }) { Text(stringResource(R.string.playlist_new)) }
        }
        val items = all.orEmpty()
        if (all != null && items.isEmpty()) {
            Text(
                stringResource(R.string.playlists_empty),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(24.dp),
            )
        }
        LazyColumn(Modifier.weight(1f)) {
            items(items, key = { it.id }) { playlist ->
                Row(
                    Modifier.fillMaxWidth().clickable { onOpen(playlist.id) }.padding(horizontal = 12.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(Modifier.width(160.dp).aspectRatio(16f / 9f).background(Color.Black)) {
                        playlist.firstVideoId?.let {
                            AsyncImage(model = thumbnailUrl(it), contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                        }
                    }
                    Column(Modifier.weight(1f).padding(start = 12.dp)) {
                        Text(playlist.name, style = MaterialTheme.typography.bodyLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        Text(
                            pluralStringResource(R.plurals.playlist_count, playlist.itemCount, playlist.itemCount),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
    }
    if (naming) {
        NameDialog(
            title = stringResource(R.string.playlist_new),
            initial = "",
            confirm = stringResource(R.string.playlist_create),
            onDismiss = { naming = false },
            onConfirm = { name ->
                naming = false
                scope.launch { onOpen(playlists.create(name)) }
            },
        )
    }
}

/** One playlist: play all or shuffled, rename, delete, and per video move, remove, mark watched. */
@Composable
fun PlaylistScreen(
    playlistId: Long,
    playlists: PlaylistRepository,
    watchHistory: HistoryRepository,
    player: PlayerController,
    onOpenChannel: (channelId: String, name: String?) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier,
) {
    val playlist by remember(playlistId) { playlists.observePlaylist(playlistId) }.collectAsState(initial = null)
    val entries by remember(playlistId) { playlists.observeEntries(playlistId) }.collectAsState(initial = emptyList())
    val scope = rememberCoroutineScope()
    var renaming by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }
    var menu by remember { mutableStateOf(false) }
    var seen by remember { mutableStateOf(false) }
    // Deleted (here or elsewhere): nothing left to show.
    LaunchedEffect(playlist) {
        if (playlist != null) seen = true else if (seen) onBack()
    }

    Column(modifier) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) {
                Icon(painterResource(R.drawable.ic_arrow_back), contentDescription = stringResource(R.string.navigate_back), tint = MaterialTheme.colorScheme.onSurface)
            }
            Text(playlist?.name.orEmpty(), style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
            Box {
                IconButton(onClick = { menu = true }) {
                    Icon(painterResource(R.drawable.ic_more_vert), contentDescription = stringResource(R.string.video_more), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                    DropdownMenuItem(text = { Text(stringResource(R.string.playlist_rename)) }, onClick = { menu = false; renaming = true })
                    DropdownMenuItem(text = { Text(stringResource(R.string.playlist_delete)) }, onClick = { menu = false; confirmDelete = true })
                }
            }
        }
        HorizontalDivider()
        val queue = entries.map { player.queueItem(it.video) }
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Button(onClick = { player.playNow(queue) }, enabled = queue.isNotEmpty()) { Text(stringResource(R.string.playlist_play_all)) }
            OutlinedButton(onClick = { player.playNow(queue.shuffled()) }, enabled = queue.size > 1) { Text(stringResource(R.string.playlist_shuffle)) }
            Text(
                pluralStringResource(R.plurals.playlist_count, entries.size, entries.size),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (entries.isEmpty()) {
            Text(
                stringResource(R.string.playlist_empty),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(24.dp),
            )
        }
        LazyColumn(Modifier.weight(1f)) {
            items(entries, key = { it.itemId }, contentType = { "video" }) { entry ->
                val video = entry.video
                val watched = entry.finishedAt != null
                val last = entries.lastIndex
                VideoRow(
                    video = video,
                    positionMs = entry.positionMs,
                    watched = watched,
                    // Playing one entry plays the playlist from there on.
                    onPlay = { player.playNow(queue, startIndex = entry.position.coerceIn(0, queue.lastIndex)) },
                    onPlayNext = { player.playNext(listOf(player.queueItem(video))) },
                    onEnqueue = { player.enqueue(listOf(player.queueItem(video))) },
                    onOpenChannel = video.channelId?.let { id -> { onOpenChannel(id, video.channelName) } },
                    actions = listOfNotNull(
                        watchedAction(watchHistory, video, watched),
                        addToPlaylistAction(video),
                        RowAction(stringResource(R.string.playlist_move_up)) { scope.launch { playlists.move(playlistId, entry.position, entry.position - 1) } }
                            .takeIf { entry.position > 0 },
                        RowAction(stringResource(R.string.playlist_move_down)) { scope.launch { playlists.move(playlistId, entry.position, entry.position + 1) } }
                            .takeIf { entry.position < last },
                        RowAction(stringResource(R.string.playlist_remove)) { scope.launch { playlists.removeItem(playlistId, entry.itemId) } },
                    ),
                    modifier = Modifier.animateItem(),
                )
            }
        }
    }

    if (renaming) {
        NameDialog(
            title = stringResource(R.string.playlist_rename),
            initial = playlist?.name.orEmpty(),
            confirm = stringResource(R.string.playlist_rename_do),
            onDismiss = { renaming = false },
            onConfirm = { name ->
                renaming = false
                scope.launch { playlists.rename(playlistId, name) }
            },
        )
    }
    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            text = { Text(stringResource(R.string.playlist_delete_confirm, playlist?.name.orEmpty())) },
            confirmButton = {
                TextButton(onClick = {
                    confirmDelete = false
                    scope.launch { playlists.delete(playlistId) }
                }) { Text(stringResource(R.string.playlist_delete)) }
            },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text(stringResource(R.string.cancel)) } },
        )
    }
}

@Composable
private fun NameDialog(title: String, initial: String, confirm: String, onDismiss: () -> Unit, onConfirm: (String) -> Unit) {
    val field = rememberTextFieldState()
    LaunchedEffect(Unit) { field.setTextAndPlaceCursorAtEnd(initial) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            OutlinedTextField(
                state = field,
                label = { Text(stringResource(R.string.playlist_name)) },
                lineLimits = TextFieldLineLimits.SingleLine,
                modifier = Modifier.fillMaxWidth(),
            )
        },
        confirmButton = {
            TextButton(enabled = field.text.isNotBlank(), onClick = { onConfirm(field.text.toString().trim()) }) { Text(confirm) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}
