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
import io.github.gthclde.veneer.feed.ChannelRef
import io.github.gthclde.veneer.feed.LinkTarget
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
    var query by mutableStateOf<String?>(null)
        private set
    var results by mutableStateOf<Load<SearchPage>>(Load.Idle)
        private set
    /** Suggestions are shown while typing; a submitted search shows its results. */
    var editing by mutableStateOf(true)
    var remoteSuggestions by mutableStateOf<List<String>>(emptyList())
        private set
    var more by mutableStateOf<Load<Unit>>(Load.Idle)
        private set
    private var job: Job? = null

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
        more = Load.Idle
        val link = LinkTargets.parseAddress(normalized)
        if (link != null) {
            openLink(normalized, link, open)
            return
        }
        editing = false
        query = normalized
        job = scope.launch {
            history.record(normalized)
            results = Load.Loading
            results = try {
                val page = http.search(normalized)
                subscriptions.fillDurations(
                    page.items.filterIsInstance<SearchItem.Video>().mapNotNull { item -> item.video.durationSeconds?.let { item.video.id to it } }.toMap(),
                )
                Load.Done(page)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                DebugLog.add("search failed: $e")
                Load.Failed
            }
        }
    }

    private fun openLink(text: String, link: LinkTarget, open: (Route) -> Unit) {
        when (link) {
            is LinkTarget.Playlist -> open(Route.RemotePlaylist(link.playlistId, null))
            is LinkTarget.Channel -> when (val ref = link.ref) {
                is ChannelRef.Id -> open(Route.Channel(ref.channelId, null))
                is ChannelRef.Path -> {
                    editing = false
                    query = text
                    results = Load.Loading
                    job = scope.launch {
                        val id = try {
                            http.resolveChannelId(ref.path)
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            DebugLog.add("search: channel link not resolved: $e")
                            null
                        }
                        if (id == null) {
                            results = Load.Failed
                        } else {
                            results = Load.Idle
                            editing = true
                            open(Route.Channel(id, null))
                        }
                    }
                }
            }
            is LinkTarget.Video -> {
                editing = false
                query = text
                results = Load.Loading
                job = scope.launch {
                    val video = try {
                        http.videoFromLink(link.link.videoId)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        // Private, removed or not embeddable: still offered, under its address.
                        DebugLog.add("search: video link details failed: $e")
                        RemoteVideo(link.link.videoId, text, null, null, null, isLive = false, isShort = false, viewsText = null, publishedText = null)
                    }
                    results = Load.Done(SearchPage(listOf(SearchItem.Video(video)), continuation = null))
                }
            }
        }
    }

    fun retry(open: (Route) -> Unit) = query?.let { submit(it, open) }

    /** Appends the next page of results; called when the end of the list comes into view. */
    fun loadMore() {
        val page = (results as? Load.Done)?.value ?: return
        if (!page.hasMore || more == Load.Loading) return
        more = Load.Loading
        job = scope.launch {
            more = try {
                val next = http.searchMore(page)
                results = Load.Done(next)
                Load.Idle
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                DebugLog.add("search: loading more failed: $e")
                Load.Failed
            }
        }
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
                            model.editing = true
                            focusRequester.requestFocus()
                        }) {
                            Icon(painterResource(R.drawable.ic_close), contentDescription = stringResource(R.string.search_clear), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                },
                colors = TextFieldDefaults.colors(
                    focusedContainerColor = Color.Transparent,
                    unfocusedContainerColor = Color.Transparent,
                ),
                modifier = Modifier.weight(1f)
                    .focusRequester(focusRequester)
                    .onFocusChanged { if (it.isFocused) model.editing = true },
            )
        }
        HorizontalDivider()
        if (model.editing) {
            Suggestions(model, history, onPick = { text ->
                model.submit(text, onOpen)
                focusManager.clearFocus()
            }, modifier = Modifier.weight(1f))
        } else {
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
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // Same width as a video thumbnail, so titles line up.
        Box(Modifier.width(160.dp), contentAlignment = Alignment.Center) {
            Avatar(channel.avatarUrl, size = 72)
        }
        Column(Modifier.weight(1f).padding(start = 12.dp)) {
            Text(channel.name, style = MaterialTheme.typography.bodyLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
            val details = listOfNotNull(channel.handle, channel.subscribersText).joinToString(" · ")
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
