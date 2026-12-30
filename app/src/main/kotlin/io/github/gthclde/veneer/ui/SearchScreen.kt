package io.github.gthclde.veneer.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import io.github.gthclde.veneer.R
import io.github.gthclde.veneer.data.repo.HistoryRepository
import io.github.gthclde.veneer.data.repo.SearchHistoryRepository
import io.github.gthclde.veneer.data.repo.SubscriptionRepository
import io.github.gthclde.veneer.diagnostics.DebugLog
import io.github.gthclde.veneer.feed.YouTubeHttp
import io.github.gthclde.veneer.player.AppSettings
import io.github.gthclde.veneer.player.PlayerController
import io.github.gthclde.veneer.web.RemoteChannel
import io.github.gthclde.veneer.web.SearchItem
import io.github.gthclde.veneer.web.RemoteVideo
import io.github.gthclde.veneer.feed.LinkTargets
import io.github.gthclde.veneer.web.SearchPage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch

/** Loading state of something fetched from YouTube. */
sealed interface Load<out T> {
    data object Idle : Load<Nothing>
    data object Loading : Load<Nothing>
    data class Done<T>(val value: T) : Load<T>
    data object Failed : Load<Nothing>
}

/**
 * The search page's state. Kept outside the page so that opening a channel from the results
 * and coming back finds the results as they were.
 */
class SearchModel(
    private val http: YouTubeHttp,
    private val history: SearchHistoryRepository,
    private val subscriptions: SubscriptionRepository,
    private val settings: AppSettings,
    private val scope: CoroutineScope,
) {
    val field = TextFieldState()
    /** What was searched and what shows; changed only through [on] (SearchPageState). */
    var page by mutableStateOf(SearchPageState())
        private set
    val query get() = page.query
    val results get() = page.results
    val editing get() = page.editing
    val more get() = page.more
    var remoteSuggestions by mutableStateOf<List<String>>(emptyList())
        private set
    private var job: Job? = null
    private var open: (Route) -> Unit = {}

    /**
     * Searches for [text]. A YouTube address opens what it points at instead: a video shows as
     * the only result, a channel or playlist opens its page ([open]). Addresses are not kept in
     * the search history.
     */
    fun submit(text: String, open: (Route) -> Unit) {
        val normalized = text.trim().replace(Regex("\\s+"), " ")
        if (normalized.isEmpty()) return
        field.setTextAndPlaceCursorAtEnd(normalized)
        job?.cancel()
        this.open = open
        on(SearchPageState.Event.Submitted(normalized, LinkTargets.parseAddress(normalized)))
    }

    /** Whether the search was for words; an address shows just what it points at. */
    val filterable get() = query?.let { LinkTargets.parseAddress(it) == null } == true
    val hideShorts get() = settings.hideShortsInSearch

    /** Leaves Shorts out of the results, now and in later searches, or shows them again. */
    fun switchShorts() {
        settings.hideShortsInSearch = !settings.hideShortsInSearch
        job?.cancel()
        on(SearchPageState.Event.FilterChanged)
    }

    fun startEditing() = on(SearchPageState.Event.EditStarted)

    fun retry(open: (Route) -> Unit) = query?.let { submit(it, open) }

    /** Appends the next page of results; called when the end of the list comes into view. */
    fun loadMore() = on(SearchPageState.Event.MoreWanted)

    private fun on(event: SearchPageState.Event) {
        val (next, effect) = page.on(event)
        page = next
        when (effect) {
            null -> Unit
            is SearchPageState.Effect.Open -> open(effect.route)
            is SearchPageState.Effect.Search -> job = scope.launch { search(effect.query) }
            is SearchPageState.Effect.FindChannel -> job = scope.launch { findChannel(effect.path) }
            is SearchPageState.Effect.LoadVideo -> job = scope.launch { loadVideo(effect.videoId, effect.text) }
            is SearchPageState.Effect.LoadMore -> job = scope.launch { loadMore(effect.page) }
        }
    }

    private suspend fun search(query: String) {
        history.record(query)
        on(
            try {
                val page = if (settings.hideShortsInSearch) http.searchWithoutShorts(query) else http.search(query)
                subscriptions.fillDurations(
                    page.items.filterIsInstance<SearchItem.Video>().mapNotNull { item -> item.video.durationSeconds?.let { item.video.id to it } }.toMap(),
                )
                SearchPageState.Event.Found(page)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                DebugLog.add("search failed: $e")
                SearchPageState.Event.Failed
            },
        )
    }

    private suspend fun findChannel(path: String) {
        val id = try {
            http.resolveChannelId(path)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            DebugLog.add("search: channel link not resolved: $e")
            null
        }
        on(if (id == null) SearchPageState.Event.Failed else SearchPageState.Event.ChannelFound(id))
    }

    private suspend fun loadVideo(videoId: String, text: String) {
        val video = try {
            http.videoFromLink(videoId)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // Private, removed or not embeddable: still offered, under its address.
            DebugLog.add("search: video link details failed: $e")
            RemoteVideo(videoId, text, null, null, null, isLive = false, isShort = false, viewsText = null, publishedText = null)
        }
        on(SearchPageState.Event.Found(SearchPage(listOf(SearchItem.Video(video)), continuation = null)))
    }

    private suspend fun loadMore(page: SearchPage) {
        on(
            try {
                SearchPageState.Event.MoreFound(http.searchMore(page))
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                DebugLog.add("search: loading more failed: $e")
                SearchPageState.Event.MoreFailed
            },
        )
    }

    suspend fun loadSuggestions(typed: String) {
        remoteSuggestions = if (typed.isBlank() || !settings.remoteSuggestions) emptyList() else {
            try {
                http.suggestions(typed)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                DebugLog.add("suggestions failed: $e")
                emptyList()
            }
        }
    }

    fun forget(query: String) {
        scope.launch { history.delete(query) }
    }
}

@Composable
fun SearchScreen(
    model: SearchModel,
    history: SearchHistoryRepository,
    watchHistory: HistoryRepository,
    player: PlayerController,
    onOpenChannel: (channelId: String, name: String?) -> Unit,
    onOpen: (Route) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier,
) {
    val focusRequester = remember { FocusRequester() }
    val focusManager = LocalFocusManager.current
    LaunchedEffect(Unit) {
        if (model.editing) focusRequester.requestFocus()
    }
    // Remote suggestions follow the typed text, at most a few requests per second.
    LaunchedEffect(model) {
        snapshotFlow { model.field.text.toString() }
            .distinctUntilChanged()
            .collectLatest { typed ->
                delay(250)
                if (model.editing) model.loadSuggestions(typed)
            }
    }

    Column(modifier) {
        Row(Modifier.fillMaxWidth().padding(end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) {
                Icon(painterResource(R.drawable.ic_arrow_back), contentDescription = stringResource(R.string.navigate_back), tint = MaterialTheme.colorScheme.onSurface)
            }
            TextField(
                state = model.field,
                placeholder = { Text(stringResource(R.string.search_hint)) },
                lineLimits = TextFieldLineLimits.SingleLine,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                onKeyboardAction = {
                    model.submit(model.field.text.toString(), onOpen)
                    focusManager.clearFocus()
                },
                trailingIcon = {
                    if (model.field.text.isNotEmpty()) {
                        IconButton(onClick = {
                            model.field.clearText()
                            model.startEditing()
                            focusRequester.requestFocus()
                        }) {
                            Icon(painterResource(R.drawable.ic_close), contentDescription = stringResource(R.string.search_clear), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                },
                colors = TextFieldDefaults.colors(
                    focusedContainerColor = Color.Transparent,
                    unfocusedContainerColor = Color.Transparent,
                    // The divider below is the line; the field's own made it a double one (issue #60).
                    focusedIndicatorColor = Color.Transparent,
                    unfocusedIndicatorColor = Color.Transparent,
                ),
                modifier = Modifier.weight(1f)
                    .focusRequester(focusRequester)
                    .onFocusChanged { if (it.isFocused) model.startEditing() },
            )
        }
        HorizontalDivider()
        if (model.editing) {
            Suggestions(model, history, onPick = { text ->
                model.submit(text, onOpen)
                focusManager.clearFocus()
            }, modifier = Modifier.weight(1f))
        } else {
            if (model.filterable) {
                FilterChip(
                    selected = model.hideShorts,
                    onClick = model::switchShorts,
                    label = { Text(stringResource(R.string.search_hide_shorts)) },
                    modifier = Modifier.padding(start = LIST_MARGIN),
                )
            }
            Results(model, watchHistory, player, onOpenChannel, onOpen, Modifier.weight(1f))
        }
    }
}

@Composable
private fun Suggestions(model: SearchModel, history: SearchHistoryRepository, onPick: (String) -> Unit, modifier: Modifier) {
    val typed = model.field.text.toString()
    val earlier by remember(typed) { history.suggestions(typed) }.collectAsState(initial = emptyList())
    val remote = model.remoteSuggestions.filter { it !in earlier }
    LazyColumn(modifier.fillMaxWidth()) {
        items(earlier, key = { "h:$it" }) { text ->
            SuggestionRow(text, R.drawable.ic_history, onPick = { onPick(text) }, onFill = { model.field.setTextAndPlaceCursorAtEnd("$text ") }, onRemove = { model.forget(text) })
        }
        items(remote, key = { "r:$it" }) { text ->
            SuggestionRow(text, R.drawable.ic_search, onPick = { onPick(text) }, onFill = { model.field.setTextAndPlaceCursorAtEnd("$text ") }, onRemove = null)
        }
    }
}

@Composable
private fun SuggestionRow(text: String, icon: Int, onPick: () -> Unit, onFill: () -> Unit, onRemove: (() -> Unit)?) {
    Row(Modifier.fillMaxWidth().clickable(onClick = onPick).padding(start = 16.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(painterResource(icon), contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(20.dp))
        Text(text, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f).padding(horizontal = 16.dp, vertical = 12.dp))
        if (onRemove != null) {
            IconButton(onClick = onRemove) {
                Icon(painterResource(R.drawable.ic_close), contentDescription = stringResource(R.string.search_remove_history), tint = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        IconButton(onClick = onFill) {
            Icon(painterResource(R.drawable.ic_north_west), contentDescription = stringResource(R.string.search_use_suggestion), tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun Results(
    model: SearchModel,
    watchHistory: HistoryRepository,
    player: PlayerController,
    onOpenChannel: (channelId: String, name: String?) -> Unit,
    onOpen: (Route) -> Unit,
    modifier: Modifier,
) {
    when (val results = model.results) {
        Load.Idle -> Spacer(modifier)
        Load.Loading -> Centered(modifier) { CircularProgressIndicator(color = Neon) }
        Load.Failed -> LoadFailed(modifier, onRetry = { model.retry(onOpen) })
        is Load.Done -> {
            if (results.value.items.isEmpty()) {
                Centered(modifier) { Text(stringResource(R.string.search_no_results)) }
                return
            }
            val ids = remember(results.value) { results.value.items.filterIsInstance<SearchItem.Video>().map { it.video.id } }
            val progress = rememberProgress(watchHistory, ids)
            LazyColumn(modifier.fillMaxWidth()) {
                items(results.value.items, key = { it.key }) { item ->
                    when (item) {
                        is SearchItem.Channel -> ChannelRow(item.channel, onClick = { onOpenChannel(item.channel.id, item.channel.name) })
                        is SearchItem.Video -> {
                            val video = item.video
                            val entity = video.toEntity()
                            val watched = progress[video.id]?.finished == true
                            VideoRow(
                                video = entity,
                                positionMs = progress[video.id]?.positionMs,
                                watched = watched,
                                actions = listOf(watchedAction(watchHistory, entity, watched), addToPlaylistAction(entity)),
                                metaLine = video.metaLine(),
                                onPlay = { player.playNow(listOf(player.queueItem(entity))) },
                                onPlayNext = { player.playNext(listOf(player.queueItem(entity))) },
                                onEnqueue = { player.enqueue(listOf(player.queueItem(entity))) },
                                onOpenChannel = video.channelId?.let { id -> { onOpenChannel(id, video.channelName) } },
                            )
                        }
                    }
                }
                if (results.value.hasMore) {
                    item(key = "more") { LoadMoreFooter(model.more, next = results.value.continuation, onLoad = model::loadMore) }
                }
            }
        }
    }
}

private val SearchItem.key: String
    get() = when (this) {
        is SearchItem.Video -> "v:" + video.id
        is SearchItem.Channel -> "c:" + channel.id
    }

@Composable
private fun ChannelRow(channel: RemoteChannel, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = LIST_MARGIN, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // Same width as a video thumbnail, so titles line up.
        Box(Modifier.width(160.dp), contentAlignment = Alignment.Center) {
            Avatar(channel.avatarUrl, size = 72)
        }
        Column(Modifier.weight(1f).padding(start = 12.dp)) {
            Text(channel.name, style = ListTitleStyle, maxLines = 2, overflow = TextOverflow.Ellipsis)
            val details = listOfNotNull(channel.handle, subscribers(channel.subscribersText)).joinToString(" · ")
            if (details.isNotEmpty()) {
                Text(details, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2)
            }
        }
    }
}

/**
 * The end of a list that continues: shown means "load the next part". A spinner while it
 * loads, a retry button when it failed.
 */
@Composable
fun LoadMoreFooter(state: Load<Unit>, next: String?, onLoad: () -> Unit) {
    Box(Modifier.fillMaxWidth().padding(16.dp), contentAlignment = Alignment.Center) {
        if (state == Load.Failed) {
            Button(onClick = onLoad) { Text(stringResource(R.string.retry)) }
        } else {
            // Keyed on the next-page token: each loaded part brings a new one, so the footer
            // asks again even when it stays in view (a part with only known items, for one).
            LaunchedEffect(next) { onLoad() }
            CircularProgressIndicator(color = Neon)
        }
    }
}

@Composable
fun Avatar(url: String?, size: Int) {
    AsyncImage(
        model = url,
        contentDescription = null,
        contentScale = ContentScale.Crop,
        modifier = Modifier.size(size.dp).clip(CircleShape).background(MaterialTheme.colorScheme.surfaceVariant),
    )
}

@Composable
fun Centered(modifier: Modifier, content: @Composable () -> Unit) {
    Box(modifier.fillMaxSize(), contentAlignment = Alignment.Center) { content() }
}

@Composable
fun LoadFailed(modifier: Modifier, onRetry: () -> Unit, message: String = stringResource(R.string.load_failed)) {
    Column(
        modifier.fillMaxSize().padding(24.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(message, style = MaterialTheme.typography.bodyMedium)
        Spacer(Modifier.size(12.dp))
        Button(onClick = onRetry) { Text(stringResource(R.string.retry)) }
    }
}
