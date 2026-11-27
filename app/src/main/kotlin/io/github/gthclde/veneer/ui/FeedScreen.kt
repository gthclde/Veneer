package io.github.gthclde.veneer.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.rememberSwipeToDismissBoxState
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.pulltorefresh.PullToRefreshDefaults
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.github.gthclde.veneer.R
import io.github.gthclde.veneer.data.db.VideoEntity
import io.github.gthclde.veneer.data.repo.HistoryRepository
import io.github.gthclde.veneer.data.repo.SubscriptionRepository
import io.github.gthclde.veneer.feed.FeedRefresher
import io.github.gthclde.veneer.player.AppSettings
import io.github.gthclde.veneer.player.PlayerController
import io.github.gthclde.veneer.player.QueueItem
import kotlinx.coroutines.launch
import java.util.concurrent.TimeUnit

/**
 * Newest videos of all subscribed channels; pull down to refresh. Shorts have their own feed
 * (owner's request: they crowd out videos), which the menu can switch off entirely.
 */
@OptIn(ExperimentalMaterial3Api::class) // PullToRefreshDefaults.Indicator
@Composable
fun FeedScreen(
    player: PlayerController,
    subscriptions: SubscriptionRepository,
    refresher: FeedRefresher,
    settings: AppSettings,
    history: HistoryRepository,
    onOpenChannel: (channelId: String, name: String?) -> Unit,
    modifier: Modifier = Modifier,
) {
    var showShorts by remember { mutableStateOf(settings.showShorts) }
    var hideWatched by remember { mutableStateOf(settings.hideWatched) }
    var showHidden by rememberSaveable { mutableStateOf(false) }
    var shortsFeed by rememberSaveable { mutableStateOf(false) }
    val feed by remember(shortsFeed, hideWatched, showHidden) {
        subscriptions.observeFeed(shorts = shortsFeed, hideWatched = hideWatched, showHidden = showHidden)
    }.collectAsState(initial = null)
    val channels by subscriptions.observeSubscriptions().collectAsState(initial = null)
    val progress by refresher.progress.collectAsState()
    val scope = rememberCoroutineScope()

    // Opening the feed refreshes channels that were not refreshed in the last half hour.
    LaunchedEffect(Unit) { refresher.refresh(maxAgeMs = TimeUnit.MINUTES.toMillis(30)) }

    Column(modifier) {
        Row(Modifier.fillMaxWidth().padding(start = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            FilterChip(selected = !shortsFeed, onClick = { shortsFeed = false }, label = { Text(stringResource(R.string.feed_videos)) })
            if (showShorts) {
                FilterChip(
                    selected = shortsFeed,
                    onClick = { shortsFeed = true },
                    label = { Text(stringResource(R.string.feed_shorts)) },
                    modifier = Modifier.padding(start = 8.dp),
                )
            }
            Spacer(Modifier.weight(1f))
            FeedMenu(
                switches = listOf(
                    MenuSwitch(stringResource(R.string.feed_show_shorts), showShorts) { on ->
                        showShorts = on
                        settings.showShorts = on
                        if (on) {
                            // Fetch the channels' Shorts lists now rather than at the next refresh.
                            scope.launch { refresher.refresh() }
                        } else {
                            shortsFeed = false
                        }
                    },
                    MenuSwitch(stringResource(R.string.feed_hide_watched), hideWatched) { on ->
                        hideWatched = on
                        settings.hideWatched = on
                    },
                    MenuSwitch(stringResource(R.string.feed_show_hidden), showHidden) { showHidden = it },
                ),
            )
        }
        val pullState = rememberPullToRefreshState()
        PullToRefreshBox(
            isRefreshing = progress.running,
            onRefresh = { scope.launch { refresher.refresh() } },
            state = pullState,
            indicator = {
                PullToRefreshDefaults.Indicator(
                    state = pullState,
                    isRefreshing = progress.running,
                    color = Neon,
                    modifier = Modifier.align(Alignment.TopCenter),
                )
            },
            modifier = Modifier.weight(1f),
        ) {
            val items = feed.orEmpty()
            LazyColumn(Modifier.fillMaxSize()) {
                if (!progress.running && progress.failed > 0) {
                    item {
                        Text(
                            pluralStringResource(R.plurals.feed_refresh_failed, progress.failed, progress.failed),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error,
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                        )
                    }
                }
                if (feed != null && items.isEmpty()) {
                    item {
                        Box(Modifier.padding(24.dp)) {
                            val empty = when {
                                channels.isNullOrEmpty() -> R.string.feed_empty_no_subscriptions
                                shortsFeed -> R.string.feed_shorts_empty
                                else -> R.string.feed_empty
                            }
                            Text(stringResource(empty), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
                items(items, key = { it.video.id }) { entry ->
                    val toggleHidden = {
                        scope.launch { if (entry.hidden) subscriptions.showInFeed(entry.video.id) else subscriptions.hideFromFeed(entry.video.id) }
                        Unit
                    }
                    val toggleWatched = {
                        scope.launch { if (entry.watched) history.markUnwatched(entry.video.id) else history.markWatched(entry.video) }
                        Unit
                    }
                    SwipeableRow(
                        hidden = entry.hidden,
                        watched = entry.watched,
                        onSwipeHide = toggleHidden,
                        onSwipeWatched = toggleWatched,
                        modifier = Modifier.animateItem(),
                    ) {
                        VideoRow(
                            video = entry.video,
                            positionMs = entry.positionMs,
                            onPlay = { player.playNow(listOf(player.queueItem(entry.video))) },
                            onPlayNext = { player.playNext(listOf(player.queueItem(entry.video))) },
                            onEnqueue = { player.enqueue(listOf(player.queueItem(entry.video))) },
                            onOpenChannel = entry.video.channelId?.let { id -> { onOpenChannel(id, entry.video.channelName) } },
                            watched = entry.watched,
                            dimmed = entry.hidden,
                            actions = listOf(
                                watchedAction(history, entry.video, entry.watched),
                                RowAction(stringResource(if (entry.hidden) R.string.video_unhide else R.string.video_hide), toggleHidden),
                            ),
                        )
                    }
                }
            }
        }
    }
}

private class MenuSwitch(val label: String, val checked: Boolean, val onChange: (Boolean) -> Unit)

@Composable
private fun FeedMenu(switches: List<MenuSwitch>) {
    var open by remember { mutableStateOf(false) }
    Box {
        IconButton(onClick = { open = true }) {
            Icon(painterResource(R.drawable.ic_more_vert), contentDescription = stringResource(R.string.video_more), tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            switches.forEach { item ->
                DropdownMenuItem(
                    text = { Text(item.label) },
                    onClick = { item.onChange(!item.checked) },
                    trailingIcon = {
                        Switch(
                            checked = item.checked,
                            onCheckedChange = null,
                            colors = SwitchDefaults.colors(checkedTrackColor = Neon, checkedThumbColor = MaterialTheme.colorScheme.background),
                        )
                    },
                )
            }
        }
    }
}

/**
 * Swipe left: hide from the feed ("not interested"); swipe right: mark as watched (owner's
 * choice, issue #15). On a hidden or watched row the same swipe undoes it. The row always
 * springs back; the feed itself drops rows that its filters now leave out.
 */
@Composable
private fun SwipeableRow(
    hidden: Boolean,
    watched: Boolean,
    onSwipeHide: () -> Unit,
    onSwipeWatched: () -> Unit,
    modifier: Modifier,
    content: @Composable () -> Unit,
) {
    val state = rememberSwipeToDismissBoxState()
    val scope = rememberCoroutineScope()
    SwipeToDismissBox(
        state = state,
        modifier = modifier,
        backgroundContent = {
            val direction = state.dismissDirection
            val toEnd = direction == SwipeToDismissBoxValue.StartToEnd
            val label = when (direction) {
                SwipeToDismissBoxValue.StartToEnd -> stringResource(if (watched) R.string.video_mark_unwatched else R.string.swipe_watched)
                SwipeToDismissBoxValue.EndToStart -> stringResource(if (hidden) R.string.video_unhide else R.string.swipe_hide)
                SwipeToDismissBoxValue.Settled -> ""
            }
            Box(
                Modifier.fillMaxSize()
                    .background(if (toEnd) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surfaceContainerHighest)
                    .padding(horizontal = 24.dp),
                contentAlignment = if (toEnd) Alignment.CenterStart else Alignment.CenterEnd,
            ) {
                Text(label, style = MaterialTheme.typography.labelLarge, color = if (toEnd) NeonText else MaterialTheme.colorScheme.onSurface)
            }
        },
        onDismiss = { direction ->
            when (direction) {
                SwipeToDismissBoxValue.StartToEnd -> onSwipeWatched()
                SwipeToDismissBoxValue.EndToStart -> onSwipeHide()
                SwipeToDismissBoxValue.Settled -> Unit
            }
            scope.launch { state.reset() }
        },
        content = { content() },
    )
}

fun PlayerController.queueItem(video: VideoEntity): QueueItem =
    newItem(video.id, title = video.title, channelName = video.channelName, durationSeconds = video.durationSeconds)
