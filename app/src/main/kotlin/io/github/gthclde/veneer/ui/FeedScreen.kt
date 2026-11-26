package io.github.gthclde.veneer.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.github.gthclde.veneer.R
import io.github.gthclde.veneer.data.db.VideoEntity
import io.github.gthclde.veneer.data.repo.SubscriptionRepository
import io.github.gthclde.veneer.feed.FeedRefresher
import io.github.gthclde.veneer.player.PlayerController
import io.github.gthclde.veneer.player.QueueItem
import kotlinx.coroutines.launch
import java.util.concurrent.TimeUnit

/** Newest videos of all subscribed channels; pull down to refresh. */
@Composable
fun FeedScreen(
    player: PlayerController,
    subscriptions: SubscriptionRepository,
    refresher: FeedRefresher,
    onOpenChannel: (channelId: String, name: String?) -> Unit,
    modifier: Modifier = Modifier,
) {
    val feed by subscriptions.observeFeed().collectAsState(initial = null)
    val channels by subscriptions.observeSubscriptions().collectAsState(initial = null)
    val progress by refresher.progress.collectAsState()
    val scope = rememberCoroutineScope()

    // Opening the feed refreshes channels that were not refreshed in the last half hour.
    LaunchedEffect(Unit) { refresher.refresh(maxAgeMs = TimeUnit.MINUTES.toMillis(30)) }

    PullToRefreshBox(
        isRefreshing = progress.running,
        onRefresh = { scope.launch { refresher.refresh() } },
        modifier = modifier,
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
                        Text(
                            stringResource(if (channels.isNullOrEmpty()) R.string.feed_empty_no_subscriptions else R.string.feed_empty),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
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

fun PlayerController.queueItem(video: VideoEntity): QueueItem =
    newItem(video.id, title = video.title, channelName = video.channelName, durationSeconds = video.durationSeconds)
