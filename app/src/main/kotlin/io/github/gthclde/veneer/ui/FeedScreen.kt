package io.github.gthclde.veneer.ui

import androidx.compose.ui.semantics.heading
import io.github.gthclde.veneer.data.db.FeedItem
import androidx.compose.ui.platform.LocalContext
import androidx.compose.material3.HorizontalDivider
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.lazy.LazyItemScope
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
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
import android.widget.Toast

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
    onOpenSubscriptions: () -> Unit,
    onOpenSearch: () -> Unit,
    onImport: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    // Tab and menu switches (FeedViewMachine). The settings come from the settings each time;
    // the tab and "show hidden" are kept across a rotation or a trip to another screen.
    val viewSaver = remember(settings) {
        listSaver<FeedView, Any>(
            save = { listOf(it.tab.name, it.showHidden) },
            restore = { saved ->
                FeedView(
                    tab = FeedTab.valueOf(saved[0] as String),
                    showShorts = settings.showShorts,
                    showStreams = settings.showStreams,
                    hideWatched = settings.hideWatched,
                    showHidden = saved[1] as Boolean,
                ).offered()
            },
        )
    }
    var view by rememberSaveable(settings.restores, stateSaver = viewSaver) {
        mutableStateOf(FeedView(showShorts = settings.showShorts, showStreams = settings.showStreams, hideWatched = settings.hideWatched))
    }
    fun on(event: FeedView.Event) {
        val (next, effect) = view.on(event)
        view = next
        if (next.showShorts != settings.showShorts) settings.showShorts = next.showShorts
        if (next.showStreams != settings.showStreams) settings.showStreams = next.showStreams
        if (next.hideWatched != settings.hideWatched) settings.hideWatched = next.hideWatched
        when (effect) {
            FeedView.Effect.RefreshAll -> refresher.start()
            null -> Unit
        }
    }
    val showShorts = view.showShorts
    val showStreams = view.showStreams
    val hideWatched = view.hideWatched
    val showHidden = view.showHidden
    val tab = view.tab
    var liveOrder by remember(settings.restores) { mutableStateOf(settings.liveOrder) }
    val liveLoaded by remember(hideWatched, showHidden) { subscriptions.observeLiveNow(hideWatched, showHidden) }.collectAsState(initial = null)
    val upcomingLoaded by remember(hideWatched, showHidden) { subscriptions.observeUpcoming(hideWatched, showHidden) }.collectAsState(initial = null)
    val live = liveLoaded.orEmpty()
    val upcoming = upcomingLoaded.orEmpty()
    val shortsFeed = tab == FeedTab.Shorts
    val feed by remember(shortsFeed, hideWatched, showHidden) {
        subscriptions.observeFeed(shorts = shortsFeed, hideWatched = hideWatched, showHidden = showHidden)
    }.collectAsState(initial = null)
    val channels by remember { subscriptions.observeSubscriptions() }.collectAsState(initial = null)
    val progress by refresher.progress.collectAsState()
    val scope = rememberCoroutineScope()

    // Opening the feed refreshes channels that were not refreshed in the last half hour.
    LaunchedEffect(Unit) { refresher.start(maxAgeMs = TimeUnit.MINUTES.toMillis(30)) }

    Column(modifier) {
        Row(Modifier.fillMaxWidth().padding(start = LIST_MARGIN), verticalAlignment = Alignment.CenterVertically) {
            // With large fonts the tabs scroll sideways; the menu keeps its place.
            val chipScroll = rememberScrollState()
            Row(
                Modifier.weight(1f).fadingEdges(chipScroll.canScrollBackward, chipScroll.canScrollForward).horizontalScroll(chipScroll),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                FilterChip(selected = tab == FeedTab.Videos, onClick = { on(FeedView.Event.Select(FeedTab.Videos)) }, label = { Text(stringResource(R.string.feed_videos)) })
                if (showShorts) {
                    FilterChip(
                        selected = tab == FeedTab.Shorts,
                        onClick = { on(FeedView.Event.Select(FeedTab.Shorts)) },
                        label = { Text(stringResource(R.string.feed_shorts)) },
                        modifier = Modifier.padding(start = 8.dp),
                    )
                }
                // Streams on air and scheduled ones share a tab (owner's choice), not groups above
                // the feed; a dot on the tab says something is on air.
                if (showStreams) {
                    val count = live.size + upcoming.size
                    FilterChip(
                        selected = tab == FeedTab.Streams,
                        onClick = { on(FeedView.Event.Select(FeedTab.Streams)) },
                        label = {
                            Text(
                                if (count == 0) stringResource(R.string.feed_streams_tab)
                                else pluralStringResource(R.plurals.feed_streams, count, count),
                            )
                        },
                        leadingIcon = if (live.isEmpty()) null else {
                            { LiveDot() }
                        },
                        modifier = Modifier.padding(start = 8.dp),
                    )
                }
            }
            FeedMenu(
                switches = listOf(
                    MenuSwitch(stringResource(R.string.feed_show_shorts), showShorts) { on(FeedView.Event.ShortsSwitched(it)) },
                    MenuSwitch(stringResource(R.string.feed_hide_watched), hideWatched) { on(FeedView.Event.HideWatchedSwitched(it)) },
                    MenuSwitch(stringResource(R.string.feed_show_hidden), showHidden) { on(FeedView.Event.ShowHiddenSwitched(it)) },
                    MenuSwitch(stringResource(R.string.feed_show_streams), showStreams) { on(FeedView.Event.StreamsSwitched(it)) },
                ),
            )
        }
        // One feed row with its swipes and menu; used by the live, upcoming and main lists.
        // Without [details] the row says "4.9M views · 2 days ago".
        val rowFor: @Composable LazyItemScope.(FeedItem, String?) -> Unit = { entry, details ->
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
                    metaLine = details ?: feedFacts(entry.video),
                    onOpenChannel = entry.video.channelId?.let { id -> { onOpenChannel(id, entry.video.channelName) } },
                    watched = entry.watched,
                    dimmed = entry.hidden,
                    actions = listOf(
                        watchedAction(history, entry.video, entry.watched),
                        addToPlaylistAction(entry.video),
                        RowAction(stringResource(if (entry.hidden) R.string.video_unhide else R.string.video_hide), toggleHidden),
                    ),
                )
            }
        }
        val pullState = rememberPullToRefreshState()
        PullToRefreshBox(
            isRefreshing = progress.running,
            onRefresh = { refresher.startManual { Toast.makeText(context, R.string.feed_up_to_date, Toast.LENGTH_SHORT).show() } },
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
            // The top fades out while there is something above: by position while scrolling, and
            // slowly when a refresh put new videos above the one that was first.
            val listState = rememberLazyListState()
            LazyColumn(Modifier.fillMaxSize().fadingTop(listState, animateJumps = true), state = listState) {
                if (!progress.running && progress.failed > 0) {
                    // The channels that failed are marked on the subscription list.
                    item {
                        Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                pluralStringResource(R.plurals.feed_refresh_failed, progress.failed, progress.failed),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.error,
                                modifier = Modifier.weight(1f),
                            )
                            TextButton(onClick = onOpenSubscriptions) { Text(stringResource(R.string.feed_refresh_failed_show)) }
                        }
                    }
                }
                // Nothing is said until the database has answered: an "empty" flash would be wrong.
                val shown = if (tab == FeedTab.Streams) liveLoaded?.let { l -> upcomingLoaded?.let { l + it } } else feed
                if (shown != null && channels != null && shown.isEmpty()) {
                    item {
                        when {
                            // A new user: the two ways to get channels (issue #57).
                            channels.isNullOrEmpty() -> EmptyState(
                                R.drawable.ic_search,
                                stringResource(R.string.feed_empty_no_subscriptions),
                                action = EmptyAction(stringResource(R.string.empty_search_channels), onOpenSearch),
                                secondAction = EmptyAction(stringResource(R.string.settings_import), onImport),
                            )
                            // The first refresh after subscribing or importing.
                            progress.running && progress.total > 0 -> Text(
                                pluralStringResource(R.plurals.feed_loading, progress.total, progress.total),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(24.dp),
                            )
                            progress.running -> Unit
                            else -> EmptyState(
                                R.drawable.ic_play,
                                stringResource(
                                    when {
                                        tab == FeedTab.Streams -> R.string.feed_streams_empty
                                        shortsFeed -> R.string.feed_shorts_empty
                                        else -> R.string.feed_empty
                                    },
                                ),
                            )
                        }
                    }
                }
                if (tab == FeedTab.Streams) {
                    // On air first ("11K watching"), then the scheduled ones, soonest first.
                    if (live.isNotEmpty()) {
                        item(key = "live-header") {
                            LiveNowHeader(liveOrder) { order ->
                                liveOrder = order
                                settings.liveOrder = order
                            }
                        }
                        items(sortedLive(live, liveOrder) { it.video.liveViewers }, key = { "live:" + it.video.id }, contentType = { "video" }) { entry ->
                            rowFor(entry, watchingText(entry.video.liveViewers) ?: entry.video.liveStartAt?.let { relativeAge(it) } ?: "")
                        }
                    }
                    if (upcoming.isNotEmpty()) {
                        if (live.isNotEmpty()) item(key = "streams-divider") { HorizontalDivider() }
                        item(key = "upcoming-header") { SectionHeader(stringResource(R.string.video_upcoming)) }
                        items(upcoming, key = { "upcoming:" + it.video.id }, contentType = { "video" }) { entry ->
                            rowFor(entry, startsLine(entry.video))
                        }
                    }
                } else {
                    items(items, key = { it.video.id }, contentType = { "video" }) { entry -> rowFor(entry, null) }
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
                    // TalkBack hears "switch, on/off" (issue #62).
                    modifier = Modifier.semantics {
                        role = Role.Switch
                        toggleableState = ToggleableState(item.checked)
                    },
                    trailingIcon = {
                        Switch(
                            checked = item.checked,
                            onCheckedChange = null,
                            colors = veneerSwitchColors(),
                        )
                    },
                )
            }
        }
    }
}

fun PlayerController.queueItem(video: VideoEntity): QueueItem =
    newItem(video.id, title = video.title, channelName = video.channelName, durationSeconds = video.durationSeconds)

/** The tabs above the feed. */
@Composable
private fun SectionHeader(title: String) {
    Text(title, style = MaterialTheme.typography.titleSmall, color = NeonText, modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp).semantics { heading() })
}

/** "4.9M views · 2 days ago", leaving out what is not known. */
@Composable
internal fun feedFacts(video: VideoEntity): String? =
    listOfNotNull(video.viewCount?.let { compactViews(it) }, video.publishedAt?.let { relativeAge(it) })
        .joinToString(" · ")
        .ifEmpty { null }

/** "Starts Sat 29 Nov, 16:25" for a scheduled stream, in the device's time zone. */
@Composable
private fun startsLine(video: VideoEntity): String? {
    val start = video.liveStartAt ?: return null
    return stringResource(R.string.stream_starts, dateTimeText(start))
}
