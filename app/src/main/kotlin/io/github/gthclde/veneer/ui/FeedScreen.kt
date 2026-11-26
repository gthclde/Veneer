package io.github.gthclde.veneer.ui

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
    onOpenChannel: (channelId: String, name: String?) -> Unit,
    modifier: Modifier = Modifier,
) {
    var showShorts by remember { mutableStateOf(settings.showShorts) }
    var shortsFeed by rememberSaveable { mutableStateOf(false) }
    val feed by remember(shortsFeed) { subscriptions.observeFeed(shorts = shortsFeed) }.collectAsState(initial = null)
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
            FeedMenu(showShorts) { on ->
                showShorts = on
                settings.showShorts = on
                if (on) {
                    // Fetch the channels' Shorts lists now rather than at the next refresh.
                    scope.launch { refresher.refresh() }
                } else {
                    shortsFeed = false
                }
            }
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
                    VideoRow(
                        video = entry.video,
                        positionMs = entry.positionMs,
                        onPlay = { player.playNow(listOf(player.queueItem(entry.video))) },
                        onPlayNext = { player.playNext(listOf(player.queueItem(entry.video))) },
                        onEnqueue = { player.enqueue(listOf(player.queueItem(entry.video))) },
                        onOpenChannel = entry.video.channelId?.let { id -> { onOpenChannel(id, entry.video.channelName) } },
                    )
                }
            }
        }
    }
}

@Composable
private fun FeedMenu(showShorts: Boolean, onShowShortsChange: (Boolean) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        IconButton(onClick = { open = true }) {
            Icon(painterResource(R.drawable.ic_more_vert), contentDescription = stringResource(R.string.video_more), tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            DropdownMenuItem(
                text = { Text(stringResource(R.string.feed_show_shorts)) },
                onClick = { onShowShortsChange(!showShorts) },
                trailingIcon = {
                    Switch(
                        checked = showShorts,
                        onCheckedChange = null,
                        colors = SwitchDefaults.colors(checkedTrackColor = Neon, checkedThumbColor = MaterialTheme.colorScheme.background),
                    )
                },
            )
        }
    }
}

fun PlayerController.queueItem(video: VideoEntity): QueueItem =
    newItem(video.id, title = video.title, channelName = video.channelName, durationSeconds = video.durationSeconds)
