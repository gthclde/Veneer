package io.github.gthclde.veneer.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.size
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import io.github.gthclde.veneer.web.ChannelStat
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Box
import androidx.compose.material3.FilterChip
import androidx.compose.runtime.saveable.rememberSaveable
import io.github.gthclde.veneer.feed.ChannelTab
import io.github.gthclde.veneer.player.AppSettings
import io.github.gthclde.veneer.web.RemoteVideo
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyItemScope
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

/**
 * A channel: banner, avatar, name, subscribe, description, and its Videos, Shorts and Streams
 * as tabs like the feed's (owner's request). Each tab loads when first shown; Shorts and
 * Streams follow the feed's switches.
 */
@Composable
fun ChannelScreen(
    channelId: String,
    knownName: String?,
    http: YouTubeHttp,
    subscriptions: SubscriptionRepository,
    refresher: FeedRefresher,
    watchHistory: HistoryRepository,
    player: PlayerController,
    settings: AppSettings,
    onOpen: (Route) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier,
) {
    val tabs = remember { listOfNotNull(ChannelTab.Videos, ChannelTab.Shorts.takeIf { settings.showShorts }, ChannelTab.Streams.takeIf { settings.showStreams }) }
    // The tab outlives a rotation; what was loaded is loaded again.
    var savedTab by rememberSaveable(channelId) { mutableStateOf(ChannelTab.Videos) }
    var state by remember(channelId) { mutableStateOf(ChannelPageState(savedTab)) }
    val scope = rememberCoroutineScope()
    fun on(event: ChannelPageState.Event) {
        val (next, effect) = state.on(event)
        state = next
        savedTab = next.tab
        // Loads a page, or gives the event for a failure.
        fun load(what: String, failed: ChannelPageState.Event, block: suspend () -> ChannelPageState.Event) = scope.launch {
            on(
                try {
                    block()
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    DebugLog.add("channel $channelId $what failed: $e")
                    failed
                },
            )
        }
        // The feed gets the durations the page shows.
        suspend fun fillDurations(page: ChannelPage) =
            subscriptions.fillDurations(page.videos.mapNotNull { v -> v.durationSeconds?.let { v.id to it } }.toMap())
        when (effect) {
            null -> Unit
            is ChannelPageState.Effect.Load -> load(effect.tab.path, ChannelPageState.Event.LoadFailed(effect.tab)) {
                val loaded = http.channel(channelId, effect.tab)
                // Subscribed channels keep their stored name current.
                subscriptions.rename(channelId, loaded.channel.name)
                fillDurations(loaded)
                ChannelPageState.Event.Loaded(effect.tab, loaded)
            }
            is ChannelPageState.Effect.LoadMore -> load("${effect.tab.path}: loading more", ChannelPageState.Event.MoreFailed(effect.tab)) {
                val loaded = http.channelMore(effect.page)
                fillDurations(loaded)
                ChannelPageState.Event.MoreLoaded(effect.tab, loaded)
            }
        }
    }
    LaunchedEffect(channelId) { on(ChannelPageState.Event.Opened) }
    val tab = state.tab
    val header = state.header

    Column(modifier) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) {
                Icon(painterResource(R.drawable.ic_arrow_back), contentDescription = stringResource(R.string.navigate_back), tint = MaterialTheme.colorScheme.onSurface)
            }
            val title = header?.channel?.name ?: knownName.orEmpty()
            Text(title, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
        }
        HorizontalDivider()
        if (header == null) {
            if (state.pages[tab] == Load.Failed) {
                LoadFailed(Modifier.weight(1f), onRetry = { on(ChannelPageState.Event.Retry) })
            } else {
                Centered(Modifier.weight(1f)) { CircularProgressIndicator(color = Neon) }
            }
        } else {
            ChannelContent(
                header = header,
                tabs = tabs,
                tab = tab,
                onTab = { on(ChannelPageState.Event.TabChosen(it)) },
                page = state.pages[tab] ?: Load.Loading,
                streamsTab = state.page(ChannelTab.Streams),
                more = state.more[tab] ?: Load.Idle,
                onRetry = { on(ChannelPageState.Event.Retry) },
                onLoadMore = { on(ChannelPageState.Event.MoreWanted) },
                subscriptions = subscriptions,
                refresher = refresher,
                watchHistory = watchHistory,
                player = player,
                settings = settings,
                onOpen = onOpen,
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Composable
private fun ChannelContent(
    header: ChannelPage,
    tabs: List<ChannelTab>,
    tab: ChannelTab,
    onTab: (ChannelTab) -> Unit,
    page: Load<ChannelPage>,
    streamsTab: ChannelPage?,
    more: Load<Unit>,
    onRetry: () -> Unit,
    onLoadMore: () -> Unit,
    subscriptions: SubscriptionRepository,
    refresher: FeedRefresher,
    watchHistory: HistoryRepository,
    player: PlayerController,
    settings: AppSettings,
    onOpen: (Route) -> Unit,
    modifier: Modifier,
) {
    val loaded = (page as? Load.Done)?.value
    val openLink = rememberLinkOpener(player, playingVideoId = null, onOpen)
    val videos = loaded?.videos.orEmpty()
    // From the channel's header (any tab), or from its Streams tab once loaded.
    val streamsLive = header.isLive || streamsTab?.videos?.any { it.isLive } == true
    val ids = remember(videos) { videos.map { it.id } }
    val progress = rememberProgress(watchHistory, ids)
    // Videos hidden from the feed stay here, dimmed, with the feed's swipes (issue #93).
    val hidden = rememberHidden(subscriptions, ids)
    val scope = rememberCoroutineScope()
    var liveOrder by remember { mutableStateOf(settings.liveOrder) }
    val row: @Composable LazyItemScope.(RemoteVideo) -> Unit = { video ->
        val watched = progress[video.id]?.finished == true
        val isHidden = video.id in hidden
        val entity = video.toEntity()
        val toggleHidden = {
            scope.launch { if (isHidden) subscriptions.showInFeed(video.id) else subscriptions.hideFromFeed(video.id) }
            Unit
        }
        val toggleWatched = {
            scope.launch { if (watched) watchHistory.markUnwatched(video.id) else watchHistory.markWatched(entity) }
            Unit
        }
        SwipeableRow(
            hidden = isHidden,
            watched = watched,
            onSwipeHide = toggleHidden,
            onSwipeWatched = toggleWatched,
            modifier = Modifier.animateItem(),
        ) {
            VideoRow(
                video = entity,
                positionMs = progress[video.id]?.positionMs,
                watched = watched,
                dimmed = isHidden,
                actions = listOf(
                    watchedAction(watchHistory, entity, watched),
                    addToPlaylistAction(entity),
                    RowAction(stringResource(if (isHidden) R.string.video_unhide else R.string.video_hide), toggleHidden),
                ),
                channelLine = null,
                metaLine = video.metaLine(),
                onPlay = { player.playNow(listOf(player.queueItem(entity))) },
                onPlayNext = { player.playNext(listOf(player.queueItem(entity))) },
                onEnqueue = { player.enqueue(listOf(player.queueItem(entity))) },
            )
        }
    }
    LazyColumn(modifier.fillMaxWidth()) {
        header.bannerUrl?.let { banner ->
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
                Avatar(header.channel.avatarUrl, size = 64)
                Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                    Text(header.channel.name, style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    header.channel.handle?.let {
                        Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    ChannelStats(header.stats)
                }
                SubscribeButton(header.channel.id, header.channel.name, subscriptions, refresher, avatarUrl = header.channel.avatarUrl)
            }
        }
        header.description?.let { description ->
            item(key = "description") { ExpandableText(description, collapsedLines = 2, modifier = Modifier.padding(horizontal = 16.dp), onLink = openLink) }
        }
        if (tabs.size > 1) {
            item(key = "tabs") {
                Row(Modifier.fillMaxWidth().padding(start = LIST_MARGIN, top = 8.dp)) {
                    tabs.forEachIndexed { i, t ->
                        FilterChip(
                            selected = t == tab,
                            onClick = { onTab(t) },
                            label = { Text(stringResource(t.label)) },
                            leadingIcon = if (t == ChannelTab.Streams && streamsLive) {
                                { LiveDot() }
                            } else {
                                null
                            },
                            modifier = Modifier.padding(start = if (i == 0) 0.dp else 8.dp),
                        )
                    }
                }
            }
        }
        item(key = "divider") { HorizontalDivider(Modifier.padding(top = 8.dp)) }
        when {
            page == Load.Failed -> item(key = "failed") { LoadFailed(Modifier, onRetry) }
            loaded == null -> item(key = "loading") {
                Box(Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator(color = Neon) }
            }
            videos.isEmpty() -> item(key = "empty") {
                EmptyState(R.drawable.ic_play, stringResource(R.string.channel_tab_empty))
            }
            tab == ChannelTab.Streams -> {
                // On air first, in the chosen order; then the rest as YouTube lists them
                // (scheduled ones, then past streams).
                val live = videos.filter { it.isLive }
                val others = videos.filterNot { it.isLive }
                if (live.isNotEmpty()) {
                    item(key = "live-header") {
                        LiveNowHeader(liveOrder) { order ->
                            liveOrder = order
                            settings.liveOrder = order
                        }
                    }
                    items(sortedLive(live, liveOrder) { it.viewsText }, key = { "live:" + it.id }) { row(it) }
                    if (others.isNotEmpty()) item(key = "live-divider") { HorizontalDivider() }
                }
                items(others, key = { it.id }) { row(it) }
            }
            else -> items(videos, key = { it.id }) { row(it) }
        }
        if (loaded?.hasMore == true) {
            item(key = "more") { LoadMoreFooter(more, next = loaded.continuation, onLoad = onLoadMore) }
        }
    }
}

private val ChannelTab.label: Int
    @StringRes get() = when (this) {
        ChannelTab.Videos -> R.string.feed_videos
        ChannelTab.Shorts -> R.string.feed_shorts
        ChannelTab.Streams -> R.string.feed_streams_tab
    }

/**
 * Subscribers and videos under a channel's name: a count behind its icon where YouTube sends
 * icons (a screen reader hears the words), else the words as the page has them.
 */
@Composable
private fun ChannelStats(stats: List<ChannelStat>) {
    if (stats.isEmpty()) return
    val style = MaterialTheme.typography.bodySmall
    val color = MaterialTheme.colorScheme.onSurfaceVariant
    val iconSize = with(LocalDensity.current) { style.fontSize.toDp() }
    FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        for (stat in stats) {
            val spoken = stat.spoken ?: stat.text
            Row(Modifier.clearAndSetSemantics { if (spoken.isNotEmpty()) contentDescription = spoken }, verticalAlignment = Alignment.CenterVertically) {
                val icon = when (stat.icon) {
                    ChannelStat.Icon.Subscribers -> R.drawable.ic_person
                    ChannelStat.Icon.Videos -> R.drawable.ic_video
                    null -> null
                }
                if (icon != null) {
                    Icon(painterResource(icon), contentDescription = null, tint = color, modifier = Modifier.padding(end = 4.dp).size(iconSize))
                }
                Text(stat.text, style = style, color = color, maxLines = 1)
            }
        }
    }
}
