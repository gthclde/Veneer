package io.github.gthclde.veneer.ui

import android.widget.Toast
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.github.gthclde.veneer.R
import io.github.gthclde.veneer.data.db.VideoEntity
import io.github.gthclde.veneer.data.repo.PlaylistRepository
import io.github.gthclde.veneer.player.QueueItem
import kotlinx.coroutines.launch

/** Which videos are about to be added to a playlist; null while the picker is closed. */
class PlaylistPicker {
    var videos by mutableStateOf<List<VideoEntity>?>(null)
        private set

    fun open(videos: List<VideoEntity>) {
        if (videos.isNotEmpty()) this.videos = videos
    }

    fun close() {
        videos = null
    }
}

val LocalPlaylistPicker = staticCompositionLocalOf<PlaylistPicker> { error("No PlaylistPicker provided") }

/** "Add to playlist" for a video's menu. */
@Composable
fun addToPlaylistAction(video: VideoEntity): RowAction {
    val picker = LocalPlaylistPicker.current
    return RowAction(stringResource(R.string.playlist_add_to)) { picker.open(listOf(video)) }
}

/** A queue entry as a stored video (the queue does not know the channel ID). */
fun QueueItem.toEntity(): VideoEntity = VideoEntity(
    id = videoId,
    title = title.ifEmpty { videoId },
    channelId = null,
    channelName = channelName,
    durationSeconds = durationSeconds,
    updatedAt = System.currentTimeMillis(),
)

/** Lists the playlists to add the picked videos to, or creates a new one with them. */
@Composable
fun PlaylistPickerDialog(picker: PlaylistPicker, playlists: PlaylistRepository) {
    val videos = picker.videos ?: return
    val all by remember { playlists.observePlaylists() }.collectAsState(initial = emptyList())
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val resources = LocalResources.current
    val newName = rememberTextFieldState()
    val listState = rememberLazyListState()
    var creating by remember { mutableStateOf(false) }

    fun done(name: String) {
        Toast.makeText(context, resources.getQuantityString(R.plurals.playlist_added, videos.size, videos.size, name), Toast.LENGTH_SHORT).show()
        picker.close()
    }

    AlertDialog(
        onDismissRequest = picker::close,
        title = { Text(pluralStringResource(R.plurals.playlist_add_title, videos.size, videos.size)) },
        text = {
            Column {
                if (creating) {
                    OutlinedTextField(
                        state = newName,
                        label = { Text(stringResource(R.string.playlist_name)) },
                        lineLimits = TextFieldLineLimits.SingleLine,
                        modifier = Modifier.fillMaxWidth(),
                    )
                } else {
                    LazyColumn(Modifier.heightIn(max = 360.dp).scrollHints(listState), state = listState) {
                        item {
                            Row(
                                Modifier.fillMaxWidth().clickable { creating = true }.padding(vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Icon(painterResource(R.drawable.ic_add), contentDescription = null, tint = NeonText, modifier = Modifier.padding(end = 8.dp))
                                Text(stringResource(R.string.playlist_new), color = NeonText, style = MaterialTheme.typography.bodyLarge)
                            }
                            HorizontalDivider()
                        }
                        items(all, key = { it.id }) { playlist ->
                            Column(
                                Modifier.fillMaxWidth().clickable {
                                    scope.launch {
                                        playlists.add(playlist.id, videos)
                                        done(playlist.name)
                                    }
                                }.padding(vertical = 12.dp),
                            ) {
                                // The dialog's own text colour is the dimmed one: choices looked switched off (issue #60).
                                Text(playlist.name, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurface)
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
        },
        confirmButton = {
            if (creating) {
                TextButton(
                    enabled = newName.text.isNotBlank(),
                    onClick = {
                        val name = newName.text.toString().trim()
                        scope.launch {
                            playlists.createWith(name, videos)
                            done(name)
                        }
                    },
                ) { Text(stringResource(R.string.playlist_create)) }
            }
        },
        dismissButton = { TextButton(onClick = picker::close) { Text(stringResource(R.string.cancel)) } },
    )
}
