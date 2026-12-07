package io.github.gthclde.veneer.ui

import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import io.github.gthclde.veneer.R
import io.github.gthclde.veneer.data.db.SavedPlaylistEntity
import io.github.gthclde.veneer.data.repo.HistoryRepository
import io.github.gthclde.veneer.data.repo.PlaylistRepository
import io.github.gthclde.veneer.diagnostics.DebugLog
import io.github.gthclde.veneer.feed.YouTubeHttp
import io.github.gthclde.veneer.player.PlayerController
import io.github.gthclde.veneer.web.PlaylistPage
import io.github.gthclde.veneer.web.RemotePlaylist
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

/** The most videos "Play all" and "Shuffle" load from a long playlist before they start. */
private const val PLAY_ALL_LIMIT = 1_000

/**
 * A playlist on YouTube, opened from a link, the search or the saved ones: its videos, play
 * all or shuffled, and a bookmark that keeps it in the Playlists tab. The videos stay on
 * YouTube; saving keeps only the playlist's name and address.
 */
@Composable
fun RemotePlaylistScreen(
    playlistId: String,
    knownTitle: String?,
    http: YouTubeHttp,
    playlists: PlaylistRepository,
    watchHistory: HistoryRepository,
    player: PlayerController,
    onOpenChannel: (channelId: String, name: String?) -> Unit,
    onOpen: (Route) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier,
) {
    var page by remember(playlistId) { mutableStateOf<Load<PlaylistPage>>(Load.Loading) }
    var more by remember(playlistId) { mutableStateOf<Load<Unit>>(Load.Idle) }
    var attempt by remember(playlistId) { mutableIntStateOf(0) }
    // "Play all" or "Shuffle" while they load the rest of a long playlist.
    var gathering by remember(playlistId) { mutableStateOf<Boolean?>(null) }
    val saved by remember { playlists.observeSaved() }.collectAsState(initial = null)
    val savedEntry = saved?.firstOrNull { it.id == playlistId }
    val scope = rememberCoroutineScope()
    val context = LocalContext.current

    LaunchedEffect(playlistId, attempt) {
        if (page is Load.Done) return@LaunchedEffect
        page = Load.Loading
        page = try {
            Load.Done(http.playlist(playlistId))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            DebugLog.add("playlist $playlistId failed: $e")
            Load.Failed
        }
    }
    val loaded = (page as? Load.Done)?.value
    // A saved playlist keeps its stored name, owner and count current.
    LaunchedEffect(loaded?.playlist, savedEntry != null) {
        val playlist = loaded?.playlist ?: return@LaunchedEffect
        val entry = savedEntry ?: return@LaunchedEffect
        val updated = playlist.toSaved(savedAt = entry.savedAt)
        if (updated != entry) playlists.save(updated)
    }

    fun play(shuffle: Boolean) {
        val first = loaded ?: return
        if (gathering != null) return
        gathering = shuffle
        scope.launch {
            var current = first
            try {
                while (current.hasMore && current.videos.size < PLAY_ALL_LIMIT) {
                    val next = http.playlistMore(current)
                    if (next.videos.size == current.videos.size) break
                    current = next
                    page = Load.Done(current)
                }
            } catch (e: CancellationException) {
                gathering = null
                throw e
            } catch (e: Exception) {
                // Plays what has loaded so far.
                DebugLog.add("playlist $playlistId: loading the rest failed: $e")
            }
            val queue = current.videos.map { player.queueItem(it.toEntity()) }
            if (shuffle) player.playShuffled(queue) else player.playNow(queue)
            gathering = null
        }
    }

    Column(modifier) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) {
                Icon(painterResource(R.drawable.ic_arrow_back), contentDescription = stringResource(R.string.navigate_back), tint = MaterialTheme.colorScheme.onSurface)
            }
            val title = loaded?.playlist?.title ?: savedEntry?.name ?: knownTitle.orEmpty()
            Text(title, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
            if (loaded != null && saved != null) {
                val isSaved = savedEntry != null
                IconButton(onClick = {
                    scope.launch {
                        if (isSaved) {
                            playlists.removeSaved(playlistId)
                        } else {
                            playlists.save(loaded.playlist.toSaved(savedAt = System.currentTimeMillis()))
                            Toast.makeText(context, R.string.playlist_saved, Toast.LENGTH_SHORT).show()
                        }
                    }
                }) {
                    Icon(
                        painterResource(if (isSaved) R.drawable.ic_bookmark else R.drawable.ic_bookmark_border),
                        contentDescription = stringResource(if (isSaved) R.string.playlist_unsave else R.string.playlist_save),
                        tint = if (isSaved) NeonText else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
        HorizontalDivider()
        when {
            page == Load.Failed -> LoadFailed(Modifier.weight(1f), onRetry = { attempt++ })
            loaded == null -> Centered(Modifier.weight(1f)) { CircularProgressIndicator(color = Neon) }
            else -> PlaylistContent(
                page = loaded,
                gathering = gathering,
                more = more,
                onPlay = ::play,
                onLoadMore = {
                    if (more != Load.Loading && loaded.hasMore) {
                        more = Load.Loading
                        scope.launch {
                            more = try {
                                page = Load.Done(http.playlistMore(loaded))
                                Load.Idle
                            } catch (e: CancellationException) {
                                throw e
                            } catch (e: Exception) {
                                DebugLog.add("playlist $playlistId: loading more failed: $e")
                                Load.Failed
                            }
                        }
                    }
                },
                watchHistory = watchHistory,
                player = player,
                onOpenChannel = onOpenChannel,
                onOpen = onOpen,
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Composable
private fun PlaylistContent(
    page: PlaylistPage,
    gathering: Boolean?,
    more: Load<Unit>,
    onPlay: (shuffle: Boolean) -> Unit,
    onLoadMore: () -> Unit,
    watchHistory: HistoryRepository,
    player: PlayerController,
    onOpenChannel: (channelId: String, name: String?) -> Unit,
    onOpen: (Route) -> Unit,
    modifier: Modifier,
) {
    val openLink = rememberLinkOpener(player, playingVideoId = null, onOpen)
    val playlist = page.playlist
    val videos = page.videos
    val progress = rememberProgress(watchHistory, remember(videos) { videos.map { it.id } })
    LazyColumn(modifier.fillMaxWidth()) {
        item(key = "header") {
            Column(Modifier.fillMaxWidth().padding(16.dp)) {
                playlist.thumbnailUrl?.let { thumbnail ->
                    AsyncImage(
                        model = thumbnail,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxWidth().aspectRatio(16f / 9f).background(Color.Black),
                    )
                }
                Text(playlist.title, style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(top = 12.dp))
                val owner = playlist.channelName
                if (owner != null) {
                    val channelId = playlist.channelId
                    Text(
                        owner,
                        style = MaterialTheme.typography.bodyMedium,
                        color = if (channelId != null) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 4.dp)
                            .then(if (channelId != null) Modifier.clickable { onOpenChannel(channelId, owner) } else Modifier),
                    )
                }
                playlist.videoCountText?.let { count ->
                    Text(count, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 2.dp))
                }
                playlist.description?.let { description ->
                    ExpandableText(description, collapsedLines = 2, modifier = Modifier.padding(top = 8.dp), onLink = openLink)
                }
                Row(
                    Modifier.fillMaxWidth().padding(top = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Button(onClick = { onPlay(false) }, enabled = videos.isNotEmpty() && gathering == null) {
                        Text(stringResource(R.string.playlist_play_all))
                    }
                    OutlinedButton(onClick = { onPlay(true) }, enabled = videos.size > 1 && gathering == null) {
                        Text(stringResource(R.string.playlist_shuffle))
                    }
                    if (gathering != null) {
                        CircularProgressIndicator(color = Neon, strokeWidth = 2.dp, modifier = Modifier.size(20.dp))
                    }
                }
                if (gathering != null) {
                    Text(
                        stringResource(R.string.playlist_loading_all),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 4.dp),
                    )
                }
            }
        }
        item(key = "divider") { HorizontalDivider() }
        if (videos.isEmpty()) {
            item(key = "empty") {
                Text(
                    stringResource(R.string.playlist_remote_empty),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(24.dp),
                )
            }
        }
        itemsIndexed(videos, key = { _, video -> video.id }) { index, video ->
            val entity = video.toEntity()
            val watched = progress[video.id]?.finished == true
            VideoRow(
                video = entity,
                positionMs = progress[video.id]?.positionMs,
                watched = watched,
                actions = listOf(watchedAction(watchHistory, entity, watched), addToPlaylistAction(entity)),
                metaLine = video.metaLine(),
                // Playing one video plays the loaded part of the playlist from there on.
                onPlay = { player.playNow(videos.map { player.queueItem(it.toEntity()) }, startIndex = index) },
                onPlayNext = { player.playNext(listOf(player.queueItem(entity))) },
                onEnqueue = { player.enqueue(listOf(player.queueItem(entity))) },
                onOpenChannel = video.channelId?.let { id -> { onOpenChannel(id, video.channelName) } },
            )
        }
        if (page.hasMore) {
            item(key = "more") { LoadMoreFooter(more, next = page.continuation, onLoad = onLoadMore) }
        }
    }
}

/** What the Playlists tab keeps of a saved YouTube playlist. */
private fun RemotePlaylist.toSaved(savedAt: Long) = SavedPlaylistEntity(
    id = id,
    name = title,
    channelName = channelName,
    itemCount = videoCountText?.let(::leadingNumber),
    thumbnailUrl = thumbnailUrl,
    savedAt = savedAt,
)

/** "1,234 videos" or "1.234 Videos" → 1234. */
internal fun leadingNumber(text: String): Int? =
    Regex("""\d[\d.,   ]*""").find(text)?.value?.filter(Char::isDigit)?.toIntOrNull()
