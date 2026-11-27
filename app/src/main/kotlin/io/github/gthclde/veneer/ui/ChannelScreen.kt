package io.github.gthclde.veneer.ui

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import io.github.gthclde.veneer.R
import io.github.gthclde.veneer.data.repo.HistoryRepository
import io.github.gthclde.veneer.data.repo.SubscriptionRepository
import io.github.gthclde.veneer.diagnostics.DebugLog
import io.github.gthclde.veneer.feed.FeedRefresher
import io.github.gthclde.veneer.feed.YouTubeHttp
import io.github.gthclde.veneer.player.PlayerController
import io.github.gthclde.veneer.web.ChannelPage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

/** A channel: banner, avatar, name, subscribe, description and its newest videos. */
@Composable
fun ChannelScreen(
    channelId: String,
    knownName: String?,
    http: YouTubeHttp,
    subscriptions: SubscriptionRepository,
    refresher: FeedRefresher,
    watchHistory: HistoryRepository,
    player: PlayerController,
    onBack: () -> Unit,
    modifier: Modifier,
) {
    var page by remember(channelId) { mutableStateOf<Load<ChannelPage>>(Load.Loading) }
    var attempt by remember(channelId) { mutableIntStateOf(0) }
    LaunchedEffect(channelId, attempt) {
        page = Load.Loading
        page = try {
            val loaded = http.channel(channelId)
            // Subscribed channels keep their stored name current; the feed gets durations.
            subscriptions.rename(channelId, loaded.channel.name)
            subscriptions.fillDurations(loaded.videos.mapNotNull { v -> v.durationSeconds?.let { v.id to it } }.toMap())
            Load.Done(loaded)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            DebugLog.add("channel $channelId failed: $e")
            Load.Failed
        }
    }

    Column(modifier) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) {
                Icon(painterResource(R.drawable.ic_arrow_back), contentDescription = stringResource(R.string.navigate_back), tint = MaterialTheme.colorScheme.onSurface)
            }
            val title = (page as? Load.Done)?.value?.channel?.name ?: knownName.orEmpty()
            Text(title, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
        }
        HorizontalDivider()
        when (val state = page) {
            Load.Idle, Load.Loading -> Centered(Modifier.weight(1f)) { CircularProgressIndicator(color = Neon) }
            Load.Failed -> LoadFailed(Modifier.weight(1f), onRetry = { attempt++ })
            is Load.Done -> {
                var more by remember(channelId) { mutableStateOf<Load<Unit>>(Load.Idle) }
                val scope = rememberCoroutineScope()
                ChannelContent(
                    page = state.value,
                    more = more,
                    onLoadMore = {
                        if (more != Load.Loading && state.value.hasMore) {
                            more = Load.Loading
                            scope.launch {
                                more = try {
                                    val next = http.channelMore(state.value)
                                    subscriptions.fillDurations(next.videos.mapNotNull { v -> v.durationSeconds?.let { v.id to it } }.toMap())
                                    page = Load.Done(next)
                                    Load.Idle
                                } catch (e: CancellationException) {
                                    throw e
                                } catch (e: Exception) {
                                    DebugLog.add("channel $channelId: loading more failed: $e")
                                    Load.Failed
                                }
                            }
                        }
                    },
                    subscriptions = subscriptions,
                    refresher = refresher,
                    watchHistory = watchHistory,
                    player = player,
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

@Composable
private fun ChannelContent(
    page: ChannelPage,
    more: Load<Unit>,
    onLoadMore: () -> Unit,
    subscriptions: SubscriptionRepository,
    refresher: FeedRefresher,
    watchHistory: HistoryRepository,
    player: PlayerController,
    modifier: Modifier,
) {
    val progress = rememberProgress(watchHistory, remember(page.videos) { page.videos.map { it.id } })
    LazyColumn(modifier.fillMaxWidth()) {
        page.bannerUrl?.let { banner ->
            item(key = "banner") {
                AsyncImage(
                    model = banner,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxWidth().aspectRatio(6f),
                )
            }
        }
        item(key = "header") {
            Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                Avatar(page.channel.avatarUrl, size = 64)
                Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                    Text(page.channel.name, style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    val details = listOfNotNull(page.channel.handle, page.statsText).joinToString(" • ")
                    if (details.isNotEmpty()) {
                        Text(details, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                SubscribeButton(page.channel.id, page.channel.name, subscriptions, refresher, avatarUrl = page.channel.avatarUrl)
            }
        }
        page.description?.let { description ->
            item(key = "description") { ExpandableText(description, collapsedLines = 2, modifier = Modifier.padding(horizontal = 16.dp)) }
        }
        item(key = "divider") { HorizontalDivider(Modifier.padding(top = 8.dp)) }
        items(page.videos, key = { it.id }) { video ->
            val watched = progress[video.id]?.finished == true
            val entity = video.toEntity()
            VideoRow(
                video = entity,
                positionMs = progress[video.id]?.positionMs,
                watched = watched,
                actions = listOf(watchedAction(watchHistory, entity, watched), addToPlaylistAction(entity)),
                channelLine = null,
                metaLine = video.metaLine(),
                onPlay = { player.playNow(listOf(player.queueItem(entity))) },
                onPlayNext = { player.playNext(listOf(player.queueItem(entity))) },
                onEnqueue = { player.enqueue(listOf(player.queueItem(entity))) },
            )
        }
        if (page.hasMore) {
            item(key = "more") { LoadMoreFooter(more, next = page.continuation, onLoad = onLoadMore) }
        }
    }
}

/** Text cut to [collapsedLines]; a tap shows all of it, another tap shortens it again. */
@Composable
fun ExpandableText(text: String, collapsedLines: Int, modifier: Modifier = Modifier) {
    var expanded by remember(text) { mutableStateOf(false) }
    var overflows by remember(text) { mutableStateOf(false) }
    Column(modifier.fillMaxWidth().animateContentSize().clickable { expanded = !expanded }) {
        Text(
            text,
            style = MaterialTheme.typography.bodySmall,
            maxLines = if (expanded) Int.MAX_VALUE else collapsedLines,
            overflow = TextOverflow.Ellipsis,
            onTextLayout = { if (!expanded) overflows = it.hasVisualOverflow },
        )
        if (overflows || expanded) {
            Text(
                stringResource(if (expanded) R.string.details_show_less else R.string.details_show_more),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.padding(vertical = 4.dp),
            )
        }
    }
}
