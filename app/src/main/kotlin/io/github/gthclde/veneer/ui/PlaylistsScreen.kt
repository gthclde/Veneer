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
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.zIndex

/** The local playlists, by name, then the saved YouTube playlists; tap one to open it. */
@Composable
fun PlaylistsScreen(
    playlists: PlaylistRepository,
    onOpen: (Long) -> Unit,
    onOpenRemote: (playlistId: String, title: String?) -> Unit,
    modifier: Modifier,
) {
    val all by remember { playlists.observePlaylists() }.collectAsState(initial = null)
    val savedLoaded by remember { playlists.observeSaved() }.collectAsState(initial = null)
    val saved = savedLoaded.orEmpty()
    val scope = rememberCoroutineScope()
    var naming by remember { mutableStateOf(false) }
    Column(modifier) {
        val items = all.orEmpty()
        val nothing = all != null && savedLoaded != null && items.isEmpty() && saved.isEmpty()
        // With no playlist yet, the button is part of the empty state below.
        if (!nothing) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.weight(1f))
                OutlinedButton(onClick = { naming = true }) { Text(stringResource(R.string.playlist_new)) }
            }
        }
        if (nothing) {
            EmptyState(
                R.drawable.ic_playlist_add,
                stringResource(R.string.playlists_empty),
                action = EmptyAction(stringResource(R.string.playlist_new)) { naming = true },
            )
        }
        val homeListState = rememberLazyListState()
        LazyColumn(Modifier.weight(1f).fadingTop(homeListState), state = homeListState) {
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
            if (saved.isNotEmpty()) {
                item(key = "saved-header") {
                    Text(
                        stringResource(R.string.playlists_saved),
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 20.dp, bottom = 4.dp),
                    )
                }
                items(saved, key = { "saved:" + it.id }) { playlist ->
                    Row(
                        Modifier.fillMaxWidth().clickable { onOpenRemote(playlist.id, playlist.name) }.padding(horizontal = 12.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(Modifier.width(160.dp).aspectRatio(16f / 9f).background(Color.Black)) {
                            playlist.thumbnailUrl?.let {
                                AsyncImage(model = it, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                            }
                        }
                        Column(Modifier.weight(1f).padding(start = 12.dp)) {
                            Text(playlist.name, style = MaterialTheme.typography.bodyLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            val count = playlist.itemCount?.let { pluralStringResource(R.plurals.playlist_count, it, it) }
                            val details = listOfNotNull(playlist.channelName, count).joinToString(" · ")
                            if (details.isNotEmpty()) {
                                Text(details, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2)
                            }
                        }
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
    // null until the database has answered: no "0 videos" and "empty" flash.
    val loaded by remember(playlistId) { playlists.observeEntries(playlistId) }.collectAsState(initial = null)
    val entries = loaded.orEmpty()
    val scope = rememberCoroutineScope()
    // Menu, dialogs and whether the playlist still exists (PlaylistPageMachine).
    var page by remember(playlistId) { mutableStateOf(PlaylistPage()) }
    fun on(event: PlaylistPage.Event) {
        page = page.on(event)
    }
    // Deleted (here or elsewhere): nothing left to show.
    LaunchedEffect(playlist) { on(PlaylistPage.Event.Loaded(present = playlist != null)) }
    LaunchedEffect(page.gone) { if (page.gone) onBack() }

    Column(modifier) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) {
                Icon(painterResource(R.drawable.ic_arrow_back), contentDescription = stringResource(R.string.navigate_back), tint = MaterialTheme.colorScheme.onSurface)
            }
            Text(playlist?.name.orEmpty(), style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
            Box {
                IconButton(onClick = { on(PlaylistPage.Event.MenuTapped) }) {
                    Icon(painterResource(R.drawable.ic_more_vert), contentDescription = stringResource(R.string.video_more), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                DropdownMenu(expanded = page.overlay == PlaylistOverlay.Menu, onDismissRequest = { on(PlaylistPage.Event.Dismissed) }) {
                    DropdownMenuItem(text = { Text(stringResource(R.string.playlist_rename)) }, onClick = { on(PlaylistPage.Event.RenameChosen) })
                    DropdownMenuItem(text = { Text(stringResource(R.string.playlist_delete)) }, onClick = { on(PlaylistPage.Event.DeleteChosen) })
                }
            }
        }
        HorizontalDivider()
        val queue = entries.map { player.queueItem(it.video) }
        if (loaded != null) Row(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Button(onClick = { player.playNow(queue) }, enabled = queue.isNotEmpty()) { Text(stringResource(R.string.playlist_play_all)) }
            OutlinedButton(onClick = { player.playShuffled(queue) }, enabled = queue.size > 1) { Text(stringResource(R.string.playlist_shuffle)) }
            Text(
                pluralStringResource(R.plurals.playlist_count, entries.size, entries.size),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (loaded != null && entries.isEmpty()) {
            EmptyState(R.drawable.ic_playlist_add, stringResource(R.string.playlist_empty))
        }
        // Drag to reorder: hold an entry's handle and move it; the new place is saved when it is
        // let go. While dragging (and until the saved order comes back from the database) the
        // list shows the dragged order.
        val currentEntries by rememberUpdatedState(entries)
        var order by remember { mutableStateOf(emptyList<Long>()) }
        var dragging by remember { mutableStateOf<Long?>(null) }
        var settling by remember { mutableStateOf(false) }
        var dragOffset by remember { mutableFloatStateOf(0f) }
        val heights = remember { mutableMapOf<Long, Int>() }
        val listState = rememberLazyListState()
        val haptics = LocalHapticFeedback.current
        val edge = with(LocalDensity.current) { 64.dp.toPx() }
        LaunchedEffect(entries) {
            val ids = entries.map { it.itemId }
            if (settling && (ids == order || ids.toSet() != order.toSet())) settling = false
        }
        fun dragBy(id: Long, by: Float) {
            val moved = DragOrder(order, dragOffset).moved(id, by) { heights[it]?.toFloat() ?: 0f }
            order = moved.order
            dragOffset = moved.offset
        }
        // Near the top or bottom edge the list scrolls by itself, and the entry stays under the finger.
        LaunchedEffect(dragging) {
            val id = dragging ?: return@LaunchedEffect
            while (dragging == id) {
                val info = listState.layoutInfo
                val item = info.visibleItemsInfo.firstOrNull { it.key == id }
                if (item != null) {
                    val top = item.offset + dragOffset
                    val delta = when {
                        top < info.viewportStartOffset + edge && listState.canScrollBackward -> -AUTO_SCROLL_PX
                        top + item.size > info.viewportEndOffset - edge && listState.canScrollForward -> AUTO_SCROLL_PX
                        else -> 0f
                    }
                    if (delta != 0f) {
                        val used = listState.scrollBy(delta)
                        if (used != 0f) dragBy(id, used)
                    }
                }
                withFrameNanos { }
            }
        }
        fun endDrag() {
            val id = dragging ?: return
            val from = currentEntries.indexOfFirst { it.itemId == id }
            val to = order.indexOf(id)
            dragging = null
            dragOffset = 0f
            if (from >= 0 && to >= 0 && from != to) {
                settling = true
                scope.launch { playlists.move(playlistId, from, to) }
            }
        }
        val byId = entries.associateBy { it.itemId }
        val shown = if (dragging != null || settling) order.mapNotNull(byId::get) else entries
        LazyColumn(Modifier.weight(1f), state = listState) {
            items(shown, key = { it.itemId }, contentType = { "video" }) { entry ->
                val video = entry.video
                val watched = entry.finishedAt != null
                val last = entries.lastIndex
                val isDragged = dragging == entry.itemId
                Row(
                    Modifier.fillMaxWidth()
                        .onSizeChanged { heights[entry.itemId] = it.height }
                        .zIndex(if (isDragged) 1f else 0f)
                        .graphicsLayer {
                            translationY = if (isDragged) dragOffset else 0f
                            shadowElevation = if (isDragged) 8.dp.toPx() else 0f
                        }
                        // The dragged entry follows the finger; the others slide out of its way.
                        .then(if (isDragged) Modifier else Modifier.animateItem())
                        .background(MaterialTheme.colorScheme.background),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        Modifier.width(36.dp).height(72.dp)
                            .pointerInput(entry.itemId) {
                                detectDragGestures(
                                    onDragStart = {
                                        order = currentEntries.map { it.itemId }
                                        dragging = entry.itemId
                                        dragOffset = 0f
                                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                    },
                                    onDrag = { change, amount ->
                                        change.consume()
                                        dragBy(entry.itemId, amount.y)
                                    },
                                    onDragEnd = ::endDrag,
                                    onDragCancel = ::endDrag,
                                )
                            },
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            painterResource(R.drawable.ic_drag_handle),
                            contentDescription = stringResource(R.string.playlist_drag),
                            tint = if (isDragged) NeonText else MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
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
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }
    }

    if (page.overlay == PlaylistOverlay.Rename) {
        NameDialog(
            title = stringResource(R.string.playlist_rename),
            initial = playlist?.name.orEmpty(),
            confirm = stringResource(R.string.playlist_rename_do),
            onDismiss = { on(PlaylistPage.Event.Dismissed) },
            onConfirm = { name ->
                on(PlaylistPage.Event.Confirmed)
                scope.launch { playlists.rename(playlistId, name) }
            },
        )
    }
    if (page.overlay == PlaylistOverlay.ConfirmDelete) {
        AlertDialog(
            onDismissRequest = { on(PlaylistPage.Event.Dismissed) },
            text = { Text(stringResource(R.string.playlist_delete_confirm, playlist?.name.orEmpty())) },
            confirmButton = {
                TextButton(onClick = {
                    on(PlaylistPage.Event.Confirmed)
                    scope.launch { playlists.delete(playlistId) }
                }) { Text(stringResource(R.string.playlist_delete)) }
            },
            dismissButton = { TextButton(onClick = { on(PlaylistPage.Event.Dismissed) }) { Text(stringResource(R.string.cancel)) } },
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

/** How far a playlist scrolls per frame while an entry is dragged at its top or bottom edge. */
private const val AUTO_SCROLL_PX = 14f
