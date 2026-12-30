package io.github.gthclde.veneer.ui

import androidx.compose.foundation.layout.RowScope
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.traversalIndex
import androidx.compose.ui.semantics.isTraversalGroup
import android.graphics.Rect
import androidx.activity.compose.BackHandler
import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.AnchoredDraggableDefaults
import androidx.compose.foundation.gestures.AnchoredDraggableState
import androidx.compose.foundation.gestures.DraggableAnchors
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.anchoredDraggable
import androidx.compose.foundation.gestures.animateTo
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.exclude
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imeAnimationTarget
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.InlineTextContent
import androidx.compose.foundation.text.appendInlineContent
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconToggleButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.PrimaryScrollableTabRow
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRowDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.Placeholder
import androidx.compose.ui.text.PlaceholderVerticalAlign
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.lerp
import androidx.compose.ui.zIndex
import coil3.compose.AsyncImage
import io.github.gthclde.veneer.R
import io.github.gthclde.veneer.adapter.AdapterUpdates
import io.github.gthclde.veneer.data.repo.HistoryRepository
import io.github.gthclde.veneer.data.repo.PlaylistRepository
import io.github.gthclde.veneer.data.repo.SearchHistoryRepository
import io.github.gthclde.veneer.data.repo.SubscriptionRepository
import io.github.gthclde.veneer.feed.FeedRefresher
import io.github.gthclde.veneer.feed.YouTubeHttp
import io.github.gthclde.veneer.player.AppSettings
import io.github.gthclde.veneer.player.Chapter
import io.github.gthclde.veneer.player.HomeTab
import io.github.gthclde.veneer.player.PlayerController
import io.github.gthclde.veneer.player.PlayerState
import io.github.gthclde.veneer.player.QueueItem
import io.github.gthclde.veneer.player.RepeatMode
import io.github.gthclde.veneer.player.VideoDetails
import io.github.gthclde.veneer.player.YouTubeLinks
import java.text.NumberFormat
import kotlin.math.roundToInt
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

private val MINI_HEIGHT = 64.dp

/** Past this share of the way the sheet continues to the other end when released. */
private const val SNAP_THRESHOLD = 0.3f

/** Queue rows after the playing one before "Show all" (owner's choice, issue #56). */
private const val QUEUE_PEEK = 3

internal enum class Sheet { Expanded, Collapsed }

/**
 * Sets how far the sheet travels (the screen was turned, the keyboard came or went) and keeps
 * it at the end it was at. Left to itself the sheet picks the end nearest to its old position:
 * sideways the way down is short, so back upright the mini bar was nearer to the top and the
 * player opened by itself (owner, 2026-12-15).
 */
internal fun AnchoredDraggableState<Sheet>.setTravel(travelPx: Float) {
    updateAnchors(DraggableAnchors { Sheet.Expanded at 0f; Sheet.Collapsed at travelPx }, targetValue)
}

/**
 * The app's frame: home content underneath, and the player on top as a sheet that moves
 * between expanded (video, title, queue) and a mini bar at the bottom. Drag the video down to
 * collapse, tap the mini bar to expand, Back collapses. In landscape the expanded player is
 * full-screen video.
 */
@OptIn(ExperimentalLayoutApi::class) // WindowInsets.imeAnimationTarget
@Composable
fun AppScreen(
    player: PlayerController,
    settings: AppSettings,
    subscriptions: SubscriptionRepository,
    searchHistory: SearchHistoryRepository,
    watchHistory: HistoryRepository,
    playlists: PlaylistRepository,
    refresher: FeedRefresher,
    adapterUpdates: AdapterUpdates,
    http: YouTubeHttp,
    navigator: Navigator,
    pictureInPicture: Boolean,
    landscape: Boolean,
    /** Decided by the full-screen state machine ([ScreenMode]). */
    fullscreen: Boolean,
    onToggleFullscreen: () -> Unit,
    onPlayerExpandedChange: (Boolean) -> Unit,
    /** A queue row is being dragged: the screen does not turn to full screen meanwhile. */
    onReorderingChange: (Boolean) -> Unit,
    onPlayerBounds: (Rect) -> Unit,
    /** The diagnostics page; the activity fills it in, as copying and saving the log are its job. */
    diagnosticsPage: @Composable (onBack: () -> Unit, modifier: Modifier) -> Unit,
    onImport: () -> Unit,
    onExport: () -> Unit,
) {
    val state by player.state.collectAsState()
    val playerVisible = !state.queue.isEmpty
    val scope = rememberCoroutineScope()
    // Snaps to either end; a fast swipe (fling) or passing the threshold decides which.
    val sheet = remember { AnchoredDraggableState(Sheet.Expanded) }

    // Play (or a shared link) opens the player. The sheet starts expanded, so only later
    // requests count; it is laid out once the queue has items, so wait for its anchors.
    LaunchedEffect(player) {
        player.state.map { it.playRequests }.distinctUntilChanged().drop(1).collectLatest {
            snapshotFlow { sheet.anchors.size > 0 }.first { it }
            sheet.animateTo(Sheet.Expanded)
        }
    }
    // The keyboard belongs to the search, which the expanded player covers.
    val keyboardController = LocalSoftwareKeyboardController.current
    val focusManager = LocalFocusManager.current
    // Only once the player has settled at the top after the finger is lifted: a drag that
    // turns back before the end keeps the keyboard.
    val expanded = playerVisible && sheet.settledValue == Sheet.Expanded
    LaunchedEffect(expanded) {
        if (expanded) {
            focusManager.clearFocus()
            keyboardController?.hide()
            // Opened from the mini player, the video was found shifted down, the top of the
            // player black (owner's screenshot, 2026-12-13), as once after the background and
            // picture-in-picture: put the page back at its top left and log where it was.
            player.resetViewport("player expanded")
        }
        onPlayerExpandedChange(expanded)
    }
    // A page opened out of the player: when it closes, the player comes back up (PlayerReturn).
    var playerReturn by remember { mutableStateOf(PlayerReturn()) }
    fun onReturn(event: PlayerReturn.Event): Boolean {
        val (next, up) = playerReturn.on(event)
        playerReturn = next
        return up
    }
    LaunchedEffect(expanded, playerVisible) {
        if (!playerVisible) onReturn(PlayerReturn.Event.PlayerGone) else if (expanded) onReturn(PlayerReturn.Event.PlayerOpened)
    }
    val pageDepth = navigator.depth
    LaunchedEffect(pageDepth) {
        if (onReturn(PlayerReturn.Event.PagesChanged(pageDepth))) sheet.animateTo(Sheet.Expanded)
    }
    // What is open on the page under the player, kept here while full screen or the mini bar
    // hides the page (issue #109, PlayerPageMachine).
    var page by remember { mutableStateOf(PlayerPage()) }
    val playingUid = state.queue.current?.uid
    LaunchedEffect(playingUid) { page = page.on(PlayerPage.Event.VideoChanged(playingUid)) }
    val onPage: (PlayerPage.Event) -> Unit = { page = page.on(it) }
    val commentsLoadable = state.details?.comments?.canLoad == true && state.details?.client != null

    // What Back does is decided in one place (BackMachine.kt); the home tabs get their turn
    // only when nothing above them takes it.
    val back = BackSituation(
        pictureInPicture = pictureInPicture,
        fullscreen = fullscreen,
        playerOpen = playerVisible && sheet.targetValue == Sheet.Expanded,
        commentsShown = page.commentsOpen && commentsLoadable && !landscape,
        pageOpen = navigator.canGoBack,
    ).action
    BackHandler(enabled = back != null && back != BackAction.Home) {
        when (back) {
            BackAction.LeaveFullscreen -> onToggleFullscreen()
            BackAction.CloseComments -> onPage(PlayerPage.Event.CloseComments)
            BackAction.CollapsePlayer -> scope.launch { sheet.animateTo(Sheet.Collapsed) }
            BackAction.ClosePage -> navigator.back()
            BackAction.Home, null -> Unit
        }
    }

    if (pictureInPicture) {
        PlayerView(player, state, compact = true, modifier = Modifier.fillMaxSize())
        return
    }

    BoxWithConstraints(
        Modifier.fillMaxSize()
            .background(MaterialTheme.colorScheme.surface)
            // The frame does not shrink for the keyboard (that re-laid out everything on every
            // frame of the keyboard animation); the mini bar is lifted instead, see below.
            .then(if (fullscreen) Modifier else Modifier.windowInsetsPadding(WindowInsets.systemBars.union(WindowInsets.displayCutout))),
    ) {
        val width = maxWidth
        val height = maxHeight
        // Keyboard height above the navigation bar. Read only while placing (offset lambdas),
        // so the keyboard animation moves the mini bar without recomposing or re-measuring.
        val keyboard = WindowInsets.ime.exclude(WindowInsets.systemBars)
        MainContent(
            player = player,
            settings = settings,
            subscriptions = subscriptions,
            searchHistory = searchHistory,
            watchHistory = watchHistory,
            playlists = playlists,
            refresher = refresher,
            adapterUpdates = adapterUpdates,
            http = http,
            navigator = navigator,
            homeBack = back == BackAction.Home,
            diagnosticsPage = diagnosticsPage,
            onImport = onImport,
            onExport = onExport,
            // Covered by the open player: not there for a screen reader either (issue #62).
            modifier = Modifier.then(if (expanded || fullscreen) Modifier.clearAndSetSemantics { } else Modifier).fillMaxSize()
                .windowInsetsPadding(keyboard)
                .padding(bottom = if (playerVisible) MINI_HEIGHT else 0.dp),
        )
        // Emptying the queue takes one tap and closes the player; for a while it can be undone
        // (issue #59). The offer ends by itself, or when something else is played.
        val cleared = state.clearedQueue
        val undoHost = remember { SnackbarHostState() }
        val clearedText = stringResource(R.string.queue_cleared)
        val undoText = stringResource(R.string.undo)
        LaunchedEffect(cleared) {
            if (cleared == null) return@LaunchedEffect
            val result = undoHost.showSnackbar(clearedText, actionLabel = undoText, duration = SnackbarDuration.Long)
            if (result == SnackbarResult.ActionPerformed) player.restoreQueue() else player.forgetClearedQueue()
        }
        SnackbarHost(undoHost, Modifier.align(Alignment.BottomCenter).windowInsetsPadding(keyboard)) { data ->
            // In the app's own colours: Material's default action colour is a purple.
            Snackbar(
                data,
                containerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                contentColor = MaterialTheme.colorScheme.onSurface,
                actionColor = NeonText,
            )
        }
        if (!playerVisible) return@BoxWithConstraints

        val density = LocalDensity.current
        val collapsedTop = height - MINI_HEIGHT
        // Where the keyboard will end up: changes once per show/hide, not on every animation
        // frame. The collapsed end of the sheet sits on top of it, so the player follows the
        // finger 1:1 also while the keyboard is open (before, the travel assumed no keyboard).
        val keyboardTargetPx = WindowInsets.imeAnimationTarget.exclude(WindowInsets.systemBars).getBottom(density).toFloat()
        val travelPx = (with(density) { collapsedTop.toPx() } - keyboardTargetPx).coerceAtLeast(1f)
        LaunchedEffect(travelPx) {
            sheet.setTravel(travelPx)
        }
        val offsetPx = sheet.offset.takeUnless { it.isNaN() } ?: 0f
        val f = (offsetPx / travelPx).coerceIn(0f, 1f)
        // Vertical position of the video: the sheet offset, corrected while the keyboard is still
        // moving towards its target (placement only, so the animation stays cheap).
        fun Density.videoY(): Int = (offsetPx + (keyboardTargetPx - keyboard.getBottom(this)) * f).roundToInt()
        val expandedVideoWidth = width
        // Full screen fills the screen, upright too (vertical videos).
        val expandedVideoHeight = if (landscape || fullscreen) height else minOf(width * 9f / 16f, height)
        val miniVideoWidth = MINI_HEIGHT * 16f / 9f

        // The playing video's comments: a new list for each video, loaded only when opened.
        val language = stringResource(R.string.text_language)
        val commentsEntry = state.details?.comments?.takeIf { it.canLoad }
        val commentsClient = state.details?.client
        val comments = remember(commentsEntry, commentsClient, language) {
            if (commentsEntry != null && commentsClient != null) CommentsModel(http, scope, commentsEntry, commentsClient, language) else null
        }
        DisposableEffect(comments) { onDispose { comments?.close() } }
        // A new state per video for where the page is scrolled.
        val pageList = remember(page.videoUid) { LazyListState() }

        // Expanded page behind the video: title and queue, or the comments in its place.
        if (f < 1f && !landscape && !fullscreen) {
            val pageModifier = Modifier.fillMaxSize().offset { IntOffset(0, videoY()) }.alpha(1f - f).semantics { isTraversalGroup = true }
            // A page opened from the player: the player collapses to the mini bar above it.
            val openRoute = { route: Route ->
                navigator.open(route)
                onReturn(PlayerReturn.Event.OpenedFromPlayer(navigator.depth))
                scope.launch { sheet.animateTo(Sheet.Collapsed) }
                Unit
            }
            val openChannel = { id: String, name: String? -> openRoute(Route.Channel(id, name)) }
            if (comments != null && page.commentsOpen) {
                CommentsPanel(
                    model = comments,
                    playingVideoId = state.queue.current?.videoId,
                    topSpace = expandedVideoHeight,
                    onSeek = { player.seekTo(it * 1000) },
                    onPlayVideo = { id, start -> player.playNow(listOf(player.newItem(id, startSeconds = start))) },
                    onOpenChannel = { openChannel(it, null) },
                    onClose = { onPage(PlayerPage.Event.CloseComments) },
                    modifier = pageModifier,
                )
            } else {
                ExpandedPage(
                    watchHistory = watchHistory,
                    player = player,
                    state = state,
                    subscriptions = subscriptions,
                    refresher = refresher,
                    topSpace = expandedVideoHeight,
                    canOpenComments = comments != null,
                    page = page,
                    onPage = onPage,
                    listState = pageList,
                    onOpenChannel = openChannel,
                    onOpenRoute = openRoute,
                    onReorderingChange = onReorderingChange,
                    modifier = pageModifier,
                )
            }
        }
        // Mini bar: shown while collapsing.
        if (f > 0f) {
            MiniBar(
                player = player,
                state = state,
                videoWidth = miniVideoWidth,
                onExpand = { scope.launch { sheet.animateTo(Sheet.Expanded) } },
                // The whole bar can be dragged up, not only the small picture (issue #58).
                modifier = Modifier.offset { IntOffset(0, collapsedTop.roundToPx() - keyboard.getBottom(this)) }.alpha(f)
                    .anchoredDraggable(
                        state = sheet,
                        orientation = Orientation.Vertical,
                        flingBehavior = AnchoredDraggableDefaults.flingBehavior(
                            state = sheet,
                            positionalThreshold = { distance -> distance * SNAP_THRESHOLD },
                        ),
                    ),
            )
        }
        // The video itself, on top. Dragging it moves the sheet.
        Box(
            Modifier
                .offset { IntOffset(0, videoY()) }
                .size(lerp(expandedVideoWidth, miniVideoWidth, f), lerp(expandedVideoHeight, MINI_HEIGHT, f))
                // Drawn last, so it lies on top, but read first: the video and its controls
                // come before the page below them (issue #62).
                .semantics { isTraversalGroup = true; traversalIndex = -1f }
                .anchoredDraggable(
                    state = sheet,
                    orientation = Orientation.Vertical,
                    flingBehavior = AnchoredDraggableDefaults.flingBehavior(
                        state = sheet,
                        positionalThreshold = { distance -> distance * SNAP_THRESHOLD },
                    ),
                )
                .onGloballyPositioned {
                    val b = it.boundsInWindow()
                    onPlayerBounds(Rect(b.left.roundToInt(), b.top.roundToInt(), b.right.roundToInt(), b.bottom.roundToInt()))
                },
        ) {
            PlayerView(
                player = player,
                state = state,
                compact = f > 0.05f,
                modifier = Modifier.fillMaxSize(),
                // The browser keeps the expanded size and is only scaled into the box, so Gecko
                // never sees a resize while the player collapses or expands.
                videoSize = DpSize(expandedVideoWidth, expandedVideoHeight),
                fullscreen = fullscreen,
                onToggleFullscreen = onToggleFullscreen,
                onCollapse = { scope.launch { sheet.animateTo(Sheet.Collapsed) } },
                onCompactTap = { scope.launch { sheet.animateTo(Sheet.Expanded) } },
            )
        }
    }
}

@Composable
private fun ExpandedPage(
    watchHistory: HistoryRepository,
    player: PlayerController,
    state: PlayerState,
    subscriptions: SubscriptionRepository,
    refresher: FeedRefresher,
    topSpace: Dp,
    canOpenComments: Boolean,
    page: PlayerPage,
    onPage: (PlayerPage.Event) -> Unit,
    listState: LazyListState,
    onOpenChannel: (channelId: String, name: String?) -> Unit,
    onOpenRoute: (Route) -> Unit,
    onReorderingChange: (Boolean) -> Unit,
    modifier: Modifier,
) {
    val details = state.details
    val playingVideoId = state.queue.current?.videoId
    val openLink = rememberLinkOpener(player, playingVideoId, onOpenRoute)
    val relatedProgress = rememberProgress(watchHistory, remember(details) { details?.related.orEmpty().map { it.id } })
    val pxDensity = LocalDensity.current
    val reorder = remember(listState) { ListReorder<Long>(listState, edgePx = with(pxDensity) { 64.dp.toPx() }) }
    LaunchedEffect(reorder.dragging) { reorder.autoScroll() }
    val reordering = reorder.dragging != null
    DisposableEffect(reordering) {
        onReorderingChange(reordering)
        onDispose { if (reordering) onReorderingChange(false) }
    }
    val showWholeQueue = page.wholeQueue
    // Not showing all: the video before the playing one (so a related video tapped by accident
    // shows where Previous goes back to, issue #112), the playing one and the next few.
    val peekFirst = (state.queue.currentIndex - 1).coerceAtLeast(0)
    val peekLast = minOf(state.queue.items.lastIndex, state.queue.currentIndex.coerceAtLeast(0) + QUEUE_PEEK)
    val canShowAll = peekFirst > 0 || peekLast < state.queue.items.lastIndex
    val scope = rememberCoroutineScope()
    // "Show less" from deep in a long queue: back to the queue, not somewhere in Related.
    fun toggleWholeQueue() {
        val wasShowingAll = showWholeQueue
        onPage(PlayerPage.Event.ToggleWholeQueue)
        if (wasShowingAll) scope.launch {
            withFrameNanos { }
            val header = listState.layoutInfo.visibleItemsInfo.firstOrNull { it.key == "queue-header" }
            if (header == null || header.offset < 0) {
                val index = queueHeaderIndex(details, canOpenComments)
                listState.scrollToItem(index)
            }
        }
    }
    Surface(modifier) {
        // Below the video, not behind it: the list's top edge is where the video ends, so a
        // dragged queue row scrolls the list near the visible top (owner's report on #56) and
        // the queue header pins right under the video.
        LazyColumn(Modifier.fillMaxSize().padding(top = topSpace), state = listState) {
            item {
                Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
                    state.title?.let { Text(it, style = MaterialTheme.typography.titleMedium, maxLines = 3, overflow = TextOverflow.Ellipsis) }
                    if (details != null) VideoFacts(details)
                    val channelId = state.channelId
                    val channelRow = Modifier.fillMaxWidth()
                        .then(if (channelId != null) Modifier.clickable { onOpenChannel(channelId, state.channelName) } else Modifier)
                        .padding(vertical = 4.dp)
                    // Picture and a strong name, so the row reads as "the channel, tap it"
                    // (issue #58: a grey name alone did not).
                    val channel: @Composable RowScope.() -> Unit = {
                        Avatar(details?.channelAvatar, size = 36)
                        Text(
                            state.channelName.orEmpty(),
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f).padding(start = 12.dp, end = 4.dp),
                        )
                    }
                    val buttons: @Composable RowScope.() -> Unit = {
                        val current = state.queue.current
                        if (current != null) {
                            val picker = LocalPlaylistPicker.current
                            ShareButton(current.videoId, state.title ?: current.title, positionSec = { state.positionSec.toLong() })
                            IconButton(onClick = { picker.open(listOf(current.toEntity().copy(channelId = channelId))) }) {
                                Icon(painterResource(R.drawable.ic_playlist_add), contentDescription = stringResource(R.string.playlist_add_to), tint = MaterialTheme.colorScheme.onSurface)
                            }
                        }
                        if (channelId != null) SubscribeButton(channelId, state.channelName, subscriptions, refresher, avatarUrl = details?.channelAvatar)
                    }
                    if (LocalDensity.current.fontScale > 1.3f) {
                        // At large font sizes the buttons left the name a few letters
                        // (issue #64): the name gets the line, the buttons the next.
                        Column(channelRow) {
                            Row(verticalAlignment = Alignment.CenterVertically) { channel() }
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End, verticalAlignment = Alignment.CenterVertically) { buttons() }
                        }
                    } else {
                        Row(channelRow, verticalAlignment = Alignment.CenterVertically) {
                            channel()
                            buttons()
                        }
                    }
                    if (details != null && details.description.isNotBlank()) {
                        ExpandableText(
                            details.description,
                            collapsedLines = 3,
                            modifier = Modifier.padding(top = 4.dp),
                            linkVideoId = playingVideoId,
                            onLink = openLink,
                            expandedState = page.descriptionExpanded,
                            onExpandedChange = { onPage(if (it) PlayerPage.Event.ExpandDescription else PlayerPage.Event.CollapseDescription) },
                        )
                    }
                }
            }
            if (details != null && details.chapters.isNotEmpty()) {
                item {
                    Chapters(
                        details.chapters,
                        state.positionSec,
                        open = page.chaptersOpen,
                        onToggle = { onPage(PlayerPage.Event.ToggleChapters) },
                        onSeek = { player.seekTo(it * 1000) },
                    )
                }
            }
            // The comments row: opens them, or says why there are none ("turned off").
            val commentsEntry = details?.comments
            if (commentsEntry != null && (canOpenComments || !commentsEntry.canLoad)) {
                item { CommentsRow(commentsEntry, onOpen = { onPage(PlayerPage.Event.OpenComments) }) }
            }
            // Showing the whole queue, its header stays at the top while the list scrolls under
            // it, with "Show less" in reach however long the queue is (owner: 1,000 videos).
            val queueHeader: @Composable () -> Unit = {
                QueueHeader(
                    player = player,
                    state = state,
                    canShowAll = canShowAll,
                    showingAll = showWholeQueue,
                    onToggleShowAll = ::toggleWholeQueue,
                )
            }
            if (showWholeQueue) stickyHeader(key = "queue-header", contentType = "queue-header") { queueHeader() }
            else item(key = "queue-header", contentType = "queue-header") { queueHeader() }
            // The one before, the playing video and the next few; "Show all" lists the whole
            // queue (owner's choice, issue #56: after "Play all" on a big playlist, Related was
            // hundreds of rows down).
            val queueItems = state.queue.items
            val first = if (showWholeQueue) 0 else peekFirst
            val last = if (showWholeQueue) queueItems.lastIndex else peekLast
            val visible = if (queueItems.isEmpty()) emptyList() else queueItems.subList(first, last + 1)
            val byUid = visible.associateBy { it.uid }
            val shown = if (reorder.dragging != null) reorder.order.mapNotNull(byUid::get) else visible
            items(shown, key = { it.uid }, contentType = { "queue" }) { item ->
                val index = queueItems.indexOfFirst { it.uid == item.uid }
                QueueRow(
                    player = player,
                    state = state,
                    item = item,
                    current = index == state.queue.currentIndex,
                    reorder = reorder,
                    onDragStart = { reorder.start(visible.map { it.uid }, item.uid) },
                    onDragEnd = {
                        reorder.end()?.let { (uid, to) ->
                            val from = queueItems.indexOfFirst { it.uid == uid }
                            if (from >= 0) player.move(from, first + to)
                        }
                    },
                    canMoveUp = index > 0,
                    canMoveDown = index < queueItems.lastIndex,
                    onMove = { by -> player.move(index, index + by) },
                    modifier = if (reorder.dragging == item.uid) Modifier else Modifier.animateItem(),
                )
            }
            if (canShowAll) {
                item(key = "queue-toggle") {
                    TextButton(
                        onClick = ::toggleWholeQueue,
                        modifier = Modifier.padding(horizontal = 8.dp),
                    ) {
                        Text(
                            if (showWholeQueue) stringResource(R.string.queue_show_less)
                            else stringResource(R.string.queue_show_all, queueItems.size),
                        )
                    }
                }
            }
            if (details != null && details.related.isNotEmpty()) {
                val relatedHeader: @Composable () -> Unit = {
                    Text(
                        stringResource(R.string.details_related),
                        style = MaterialTheme.typography.titleSmall,
                        modifier = Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surface)
                            .padding(start = 16.dp, top = 16.dp, bottom = 4.dp).semantics { heading() },
                    )
                }
                // A pinned queue header would stay pinned over Related; this one takes its place.
                if (showWholeQueue) stickyHeader(key = "related-header") { relatedHeader() } else item(key = "related-header") { relatedHeader() }
                items(details.related, key = { "related:" + it.id }) { video ->
                    val entity = video.toEntity()
                    val watched = relatedProgress[video.id]?.finished == true
                    VideoRow(
                        video = entity,
                        positionMs = relatedProgress[video.id]?.positionMs,
                        watched = watched,
                        actions = listOf(watchedAction(watchHistory, entity, watched), addToPlaylistAction(entity)),
                        metaLine = video.metaLine(),
                        onPlay = { player.playRelated(player.queueItem(entity)) },
                        onPlayNext = { player.playNext(listOf(player.queueItem(entity))) },
                        onEnqueue = { player.enqueue(listOf(player.queueItem(entity))) },
                        onOpenChannel = video.channelId?.let { id -> { onOpenChannel(id, video.channelName) } },
                    )
                }
            }
        }
    }
}

/**
 * Share the playing video: the plain link, or the link with the current position ("&t=95s").
 * The position is read when the menu opens, so the offered time does not run on while the
 * menu is open.
 */
@Composable
private fun ShareButton(videoId: String, title: String?, positionSec: () -> Long) {
    val context = LocalContext.current
    var open by remember { mutableStateOf(false) }
    var at by remember { mutableLongStateOf(0L) }
    Box {
        IconButton(onClick = { at = positionSec(); open = true }) {
            Icon(painterResource(R.drawable.ic_share), contentDescription = stringResource(R.string.video_share), tint = MaterialTheme.colorScheme.onSurface)
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            DropdownMenuItem(
                text = { Text(stringResource(R.string.video_share_link)) },
                onClick = { open = false; shareVideo(context, videoId, title) },
            )
            if (at > 0) {
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.video_share_link_at, formatTime(at.toDouble()))) },
                    onClick = { open = false; shareVideo(context, videoId, title, atSeconds = at) },
                )
            }
        }
    }
}

/**
 * Views, date and likes under the title: an eye and a thumb instead of the words (owner's
 * wish, like the thumb on a comment). A screen reader hears the words.
 */
@Composable
private fun VideoFacts(details: VideoDetails) {
    val number = NumberFormat.getIntegerInstance(textLocale())
    val views = details.viewCount?.let { number.format(it) }
    val date = details.publishDate?.let { dateText(it) }
    // The exact number where YouTube gives it, else its short one ("12K"); none when hidden.
    val likes = details.likeCount?.let { number.format(it) } ?: details.likeText
    if (views == null && date == null && likes == null) return
    val spoken = listOfNotNull(
        details.viewCount?.let { pluralStringResource(R.plurals.video_views, it.coerceAtMost(Int.MAX_VALUE.toLong()).toInt(), views.orEmpty()) },
        date,
        details.likeCount?.let { pluralStringResource(R.plurals.video_likes, it.coerceAtMost(Int.MAX_VALUE.toLong()).toInt(), likes.orEmpty()) }
            ?: details.likeText?.let { stringResource(R.string.video_likes_short, it) },
    ).joinToString(" · ")
    val line = buildAnnotatedString {
        val parts = listOfNotNull(views?.let { FACT_VIEWS to it }, date?.let { null to it }, likes?.let { FACT_LIKES to it })
        parts.forEachIndexed { index, (icon, value) ->
            if (index > 0) append("  ·  ")
            if (icon != null) {
                appendInlineContent(icon, " ")
                append(" ")
            }
            append(value)
        }
    }
    val tint = MaterialTheme.colorScheme.onSurfaceVariant
    val icon = @Composable { drawable: Int ->
        Icon(painterResource(drawable), contentDescription = null, tint = tint, modifier = Modifier.fillMaxSize())
    }
    val place = Placeholder(1.15.em, 1.15.em, PlaceholderVerticalAlign.TextCenter)
    Text(
        line,
        style = MaterialTheme.typography.bodySmall,
        color = tint,
        inlineContent = mapOf(
            FACT_VIEWS to InlineTextContent(place) { icon(R.drawable.ic_views) },
            FACT_LIKES to InlineTextContent(place) { icon(R.drawable.ic_thumb_up) },
        ),
        modifier = Modifier.clearAndSetSemantics { contentDescription = spoken },
    )
}

private const val FACT_VIEWS = "views"
private const val FACT_LIKES = "likes"

/** The video's chapters; the current one is shown, a tap lists all, a chapter tap seeks there. */
@Composable
private fun Chapters(chapters: List<Chapter>, positionSec: Double, open: Boolean, onToggle: () -> Unit, onSeek: (Long) -> Unit) {
    val current = chapters.lastOrNull { it.startSeconds <= positionSec } ?: chapters.first()
    Column(Modifier.fillMaxWidth()) {
        Row(
            Modifier.fillMaxWidth().clickable(onClick = onToggle).padding(horizontal = 16.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(stringResource(R.string.details_chapters), style = MaterialTheme.typography.titleSmall)
            Text(
                current.title,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f).padding(start = 12.dp),
            )
            Text(
                stringResource(if (open) R.string.details_show_less else R.string.details_show_more),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.primary,
            )
        }
        if (open) {
            for (chapter in chapters) {
                val selected = chapter == current
                Row(
                    Modifier.fillMaxWidth()
                        .clickable { onSeek(chapter.startSeconds) }
                        .semantics { this.selected = selected }
                        .background(if (selected) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surface)
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                ) {
                    Text(
                        formatTime(chapter.startSeconds.toDouble()),
                        style = MaterialTheme.typography.bodySmall,
                        color = if (selected) NeonText else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.width(64.dp),
                    )
                    Text(chapter.title, style = MaterialTheme.typography.bodySmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
            }
        }
        HorizontalDivider()
    }
}

/** Where the queue header sits in the player page's list; follows the items above it. */
private fun queueHeaderIndex(details: VideoDetails?, canOpenComments: Boolean): Int {
    var index = 1 // title, facts, channel, description
    if (details != null && details.chapters.isNotEmpty()) index++
    val comments = details?.comments
    if (comments != null && (canOpenComments || !comments.canLoad)) index++
    return index
}

/**
 * "Queue", shuffle, repeat, show all / less, and a menu with "Save as playlist" and "Clear
 * queue" (issue #77: the two text buttons left no room for the modes, and "Clear" no longer
 * sits one tap away next to "Save"). Opaque, as it can be pinned over the list.
 */
@Composable
private fun QueueHeader(
    player: PlayerController,
    state: PlayerState,
    canShowAll: Boolean,
    showingAll: Boolean,
    onToggleShowAll: () -> Unit,
) {
    Row(
        Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surface).padding(start = 16.dp, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            stringResource(R.string.queue_title),
            style = MaterialTheme.typography.titleSmall,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f).semantics { heading() },
        )
        val shuffled = state.queue.shuffled
        IconToggleButton(checked = shuffled, onCheckedChange = player::setShuffle) {
            ModeIcon(R.drawable.ic_shuffle, stringResource(R.string.queue_shuffle), on = shuffled)
        }
        val repeat = state.repeat
        IconButton(onClick = { player.setRepeat(repeat.next) }) {
            ModeIcon(
                if (repeat == RepeatMode.One) R.drawable.ic_repeat_one else R.drawable.ic_repeat,
                stringResource(
                    when (repeat) {
                        RepeatMode.Off -> R.string.queue_repeat_off
                        RepeatMode.All -> R.string.queue_repeat_all
                        RepeatMode.One -> R.string.queue_repeat_one
                    },
                ),
                on = repeat != RepeatMode.Off,
            )
        }
        if (canShowAll) {
            IconButton(onClick = onToggleShowAll) {
                Icon(
                    painterResource(R.drawable.ic_expand_more),
                    contentDescription = if (showingAll) stringResource(R.string.queue_show_less)
                    else stringResource(R.string.queue_show_all, state.queue.items.size),
                    tint = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.rotate(if (showingAll) 180f else 0f),
                )
            }
        }
        var menuOpen by remember { mutableStateOf(false) }
        Box {
            IconButton(onClick = { menuOpen = true }) {
                Icon(painterResource(R.drawable.ic_more_vert), contentDescription = stringResource(R.string.queue_more), tint = MaterialTheme.colorScheme.onSurface)
            }
            val picker = LocalPlaylistPicker.current
            DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.queue_save)) },
                    onClick = { menuOpen = false; picker.open(state.queue.items.map { it.toEntity() }) },
                )
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.queue_clear)) },
                    onClick = { menuOpen = false; player.clearQueue() },
                )
            }
        }
    }
}

/** A mode's icon: green on a soft round patch when on (the theme's primary is plain ink). */
@Composable
private fun ModeIcon(icon: Int, description: String, on: Boolean) {
    Box(
        Modifier.size(36.dp).clip(CircleShape).background(if (on) NeonText.copy(alpha = 0.16f) else Color.Transparent),
        contentAlignment = Alignment.Center,
    ) {
        Icon(painterResource(icon), contentDescription = description, tint = if (on) NeonText else MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/**
 * One queue entry: drag handle, a small thumbnail, the title and channel in the list style,
 * and remove. Tap plays it. TalkBack gets "Move up" and "Move down" instead of the drag.
 */
@Composable
private fun QueueRow(
    player: PlayerController,
    state: PlayerState,
    item: QueueItem,
    current: Boolean,
    reorder: ListReorder<Long>,
    onDragStart: () -> Unit,
    onDragEnd: () -> Unit,
    canMoveUp: Boolean,
    canMoveDown: Boolean,
    onMove: (by: Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val isDragged = reorder.dragging == item.uid
    val haptics = LocalHapticFeedback.current
    val moveUp = stringResource(R.string.playlist_move_up)
    val moveDown = stringResource(R.string.playlist_move_down)
    Column(
        modifier
            .onSizeChanged { reorder.heights[item.uid] = it.height }
            .zIndex(if (isDragged) 1f else 0f)
            .graphicsLayer {
                translationY = if (isDragged) reorder.offset else 0f
                shadowElevation = if (isDragged) 8.dp.toPx() else 0f
            },
    ) {
        Row(
            Modifier
                .fillMaxWidth()
                .background(if (current) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surface)
                .clickable { player.skipTo(item.uid) }
                .semantics {
                    customActions = listOfNotNull(
                        CustomAccessibilityAction(moveUp) { onMove(-1); true }.takeIf { canMoveUp },
                        CustomAccessibilityAction(moveDown) { onMove(1); true }.takeIf { canMoveDown },
                    )
                },
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                Modifier.width(40.dp).height(56.dp)
                    .pointerInput(item.uid) {
                        detectDragGestures(
                            onDragStart = {
                                onDragStart()
                                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                            },
                            onDrag = { change, amount ->
                                change.consume()
                                reorder.dragBy(amount.y)
                            },
                            onDragEnd = onDragEnd,
                            onDragCancel = onDragEnd,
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
            Box(Modifier.padding(vertical = 6.dp).width(96.dp).aspectRatio(16f / 9f).background(Color.Black)) {
                AsyncImage(
                    model = thumbnailUrl(item.videoId),
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
                item.durationSeconds?.let { seconds ->
                    Text(
                        formatTime(seconds.toDouble()),
                        color = Color.White,
                        style = MaterialTheme.typography.labelSmall,
                        modifier = Modifier.align(Alignment.BottomEnd).padding(2.dp).background(Color(0xCC000000)).padding(horizontal = 3.dp),
                    )
                }
            }
            Column(Modifier.weight(1f).padding(start = 12.dp, top = 6.dp, bottom = 6.dp)) {
                val title = if (current) state.title ?: item.title else item.title
                Text(title.ifEmpty { item.videoId }, style = ListTitleStyle, maxLines = 2, overflow = TextOverflow.Ellipsis)
                val channel = if (current) state.channelName ?: item.channelName else item.channelName
                if (current) {
                    Text(stringResource(R.string.queue_now_playing), style = MaterialTheme.typography.labelSmall, color = NeonText, maxLines = 1)
                } else if (!channel.isNullOrBlank()) {
                    Text(
                        channel,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            IconButton(onClick = { player.remove(item.uid) }) {
                Icon(painterResource(R.drawable.ic_close), contentDescription = stringResource(R.string.queue_remove), tint = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        HorizontalDivider()
    }
}

@Composable
private fun MiniBar(player: PlayerController, state: PlayerState, videoWidth: Dp, onExpand: () -> Unit, modifier: Modifier) {
    val expandLabel = stringResource(R.string.player_expand)
    Surface(modifier.fillMaxWidth().height(MINI_HEIGHT), color = MaterialTheme.colorScheme.surfaceContainerHigh) {
        Box(Modifier.fillMaxSize()) {
            Row(
                Modifier.fillMaxSize().clickable(onClickLabel = expandLabel, onClick = onExpand),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Spacer(Modifier.width(videoWidth))
                Column(Modifier.weight(1f).padding(horizontal = 8.dp)) {
                    Text(state.title ?: state.queue.current?.title.orEmpty(), maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyMedium)
                    // At large font sizes the bar's height holds one line: the title.
                    state.channelName?.takeIf { LocalDensity.current.fontScale <= 1.3f }?.let {
                        Text(it, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                IconButton(onClick = player::togglePlay) {
                    Icon(
                        painterResource(if (state.isPlaying) R.drawable.ic_pause else R.drawable.ic_play),
                        contentDescription = stringResource(if (state.isPlaying) R.string.player_pause else R.string.player_play),
                        tint = MaterialTheme.colorScheme.onSurface,
                    )
                }
                IconButton(onClick = player::clearQueue) {
                    Icon(painterResource(R.drawable.ic_close), contentDescription = stringResource(R.string.player_close), tint = MaterialTheme.colorScheme.onSurface)
                }
            }
            // Thin progress line along the top edge, in the brand colour.
            if (state.durationSec > 0) {
                Box(
                    Modifier.align(Alignment.TopStart)
                        .fillMaxWidth((state.positionSec / state.durationSec).toFloat().coerceIn(0f, 1f))
                        .height(2.dp)
                        .background(Neon),
                )
            }
        }
    }
}

@Composable
fun SubscribeButton(
    channelId: String,
    channelName: String?,
    subscriptions: SubscriptionRepository,
    refresher: FeedRefresher,
    avatarUrl: String? = null,
) {
    val subscribed by remember(channelId) { subscriptions.observeIsSubscribed(channelId) }.collectAsState(initial = false)
    val scope = rememberCoroutineScope()
    // Both wordings take part in the width, so the button, and what stands next to it, keeps
    // its place when the word changes (issue #58).
    val label: @Composable (Int) -> Unit = { shown ->
        Box(contentAlignment = Alignment.Center) {
            for (word in listOf(R.string.subscribe, R.string.subscribed)) {
                if (word == shown) Text(stringResource(word), maxLines = 1)
                else Text(stringResource(word), maxLines = 1, modifier = Modifier.alpha(0f).clearAndSetSemantics { })
            }
        }
    }
    // Ending a subscription asks first, here as in the Subscriptions list (issue #59).
    var confirm by remember { mutableStateOf(false) }
    if (confirm) {
        UnsubscribeDialog(channelName, onConfirm = { scope.launch { subscriptions.unsubscribe(channelId) } }, onDismiss = { confirm = false })
    }
    if (subscribed) {
        OutlinedButton(onClick = { confirm = true }) { label(R.string.subscribed) }
    } else {
        Button(onClick = {
            scope.launch {
                subscriptions.subscribe(channelId, channelName ?: channelId, avatarUrl)
                refresher.startChannel(channelId)
            }
        }) { label(R.string.subscribe) }
    }
}

/** Asks before a subscription ends; [channelName] is null where only the id is known. */
@Composable
fun UnsubscribeDialog(channelName: String?, onConfirm: () -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        text = {
            Text(
                if (channelName != null) stringResource(R.string.unsubscribe_confirm, channelName)
                else stringResource(R.string.unsubscribe_confirm_unnamed),
            )
        },
        confirmButton = { TextButton(onClick = { onConfirm(); onDismiss() }) { Text(stringResource(R.string.unsubscribe)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

/** The pages under the player: home (feed, subscriptions), search and channels. */
@Composable
private fun MainContent(
    player: PlayerController,
    settings: AppSettings,
    subscriptions: SubscriptionRepository,
    searchHistory: SearchHistoryRepository,
    watchHistory: HistoryRepository,
    playlists: PlaylistRepository,
    refresher: FeedRefresher,
    adapterUpdates: AdapterUpdates,
    http: YouTubeHttp,
    navigator: Navigator,
    homeBack: Boolean,
    diagnosticsPage: @Composable (onBack: () -> Unit, modifier: Modifier) -> Unit,
    onImport: () -> Unit,
    onExport: () -> Unit,
    modifier: Modifier,
) {
    val scope = rememberCoroutineScope()
    val search = remember { SearchModel(http, searchHistory, subscriptions, settings, scope) }
    val openChannel = { id: String, name: String? -> navigator.open(Route.Channel(id, name)) }
    // Each page keeps its scroll position and tab while another page is on top of it.
    val pageStates = rememberSaveableStateHolder()
    val route = navigator.current
    // A channel or playlist that was left starts afresh when it is opened again (issue #44).
    val open = navigator.contentPages
    var kept by remember { mutableStateOf(open) }
    LaunchedEffect(open) {
        (kept - open).forEach { pageStates.removeState(it.toString()) }
        kept = open
    }
    pageStates.SaveableStateProvider(route.toString()) {
        when (route) {
            Route.Home -> HomeTabs(
                watchHistory = watchHistory,
                playlists = playlists,
                onOpenPlaylist = { navigator.open(Route.Playlist(it)) },
                onOpenRemotePlaylist = { id, title -> navigator.open(Route.RemotePlaylist(id, title)) },
                player, settings, subscriptions, refresher, http,
                onOpenSearch = { navigator.open(Route.Search) },
                onImport = onImport,
                onOpenSettings = { navigator.open(Route.Settings) },
                onOpenChannel = openChannel,
                backToStartTab = homeBack,
                modifier = modifier,
            )
            Route.Search -> SearchScreen(search, searchHistory, watchHistory, player, openChannel, onOpen = navigator::open, onBack = navigator::back, modifier = modifier)
            Route.Settings -> SettingsScreen(settings, player, refresher, adapterUpdates, watchHistory, searchHistory, onOpenDiagnostics = { navigator.open(Route.Diagnostics) }, onImport, onExport, onBack = navigator::back, modifier)
            Route.Diagnostics -> diagnosticsPage(navigator::back, modifier)
            is Route.Channel -> ChannelScreen(route.channelId, route.name, http, subscriptions, refresher, watchHistory, player, settings, onOpen = navigator::open, onBack = navigator::back, modifier)
            is Route.Playlist -> PlaylistScreen(route.playlistId, playlists, watchHistory, player, openChannel, onBack = navigator::back, modifier)
            is Route.RemotePlaylist -> RemotePlaylistScreen(route.playlistId, route.title, http, playlists, watchHistory, player, openChannel, onOpen = navigator::open, onBack = navigator::back, modifier)
        }
    }
}

internal val HomeTab.label: Int
    @StringRes get() = when (this) {
        HomeTab.Feed -> R.string.tab_feed
        HomeTab.Subscriptions -> R.string.tab_subscriptions
        HomeTab.History -> R.string.tab_history
        HomeTab.Playlists -> R.string.tab_playlists
    }

@Composable
private fun HomeTabs(
    watchHistory: HistoryRepository,
    playlists: PlaylistRepository,
    onOpenPlaylist: (Long) -> Unit,
    onOpenRemotePlaylist: (playlistId: String, title: String?) -> Unit,
    player: PlayerController,
    settings: AppSettings,
    subscriptions: SubscriptionRepository,
    refresher: FeedRefresher,
    http: YouTubeHttp,
    onOpenSearch: () -> Unit,
    onImport: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenChannel: (channelId: String, name: String?) -> Unit,
    /** Whether Back is this page's to take (not while the player covers it). */
    backToStartTab: Boolean,
    modifier: Modifier,
) {
    // The first tab in the user's order is the start tab. Hold a tab and drag it to move it.
    var order by remember(settings.restores) { mutableStateOf(settings.tabOrder) }
    var tab by rememberSaveable { mutableStateOf(settings.tabOrder.first()) }
    // Back on another tab goes to the start tab first; Back there leaves the app (issue #66).
    BackHandler(enabled = backToStartTab && tab != order.first()) { tab = order.first() }
    var dragging by remember { mutableStateOf<HomeTab?>(null) }
    var dragOffset by remember { mutableFloatStateOf(0f) }
    val widths = remember { mutableMapOf<HomeTab, Int>() }
    val haptics = LocalHapticFeedback.current
    // The search row slides away when the list below is moved up and comes back when it is
    // moved down (owner's choice): it gives the list the height the row costs.
    val density = LocalDensity.current
    val barHeight = with(density) { HOME_BAR_HEIGHT.toPx() }
    var barOffset by rememberSaveable { mutableFloatStateOf(0f) }
    val barScroll = remember(barHeight) {
        object : NestedScrollConnection {
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                val moved = (barOffset + available.y).coerceIn(-barHeight, 0f)
                val used = moved - barOffset
                barOffset = moved
                return Offset(0f, used)
            }
        }
    }
    // Another tab starts with the row in sight.
    LaunchedEffect(tab) { barOffset = 0f }
    Column(modifier.nestedScroll(barScroll)) {
        // Not there at all once out of sight, also for screen readers.
        if (barHeight + barOffset > 0.5f) Box(Modifier.fillMaxWidth().height(with(density) { (barHeight + barOffset).toDp() }).clipToBounds()) {
            HomeTopBar(
                settings,
                onOpenSearch,
                onOpenSettings,
                Modifier.wrapContentHeight(Alignment.Bottom, unbounded = true).height(HOME_BAR_HEIGHT),
            )
        }
        BoxWithConstraints {
            // The tabs share the width: each as wide as its word needs, and what is left over
            // in equal parts. Where they do not fit (large fonts), the row scrolls and fades
            // out at the edge.
            val measurer = rememberTextMeasurer()
            val style = MaterialTheme.typography.titleSmall
            val natural = order.associateWith { entry ->
                with(density) { measurer.measure(stringResource(entry.label), style, maxLines = 1).size.width.toDp() } + TAB_PADDING * 2
            }
            val spare = ((maxWidth - natural.values.fold(0.dp) { sum, width -> sum + width }) / order.size).coerceAtLeast(0.dp)
            val tabScroll = rememberScrollState()
            PrimaryScrollableTabRow(
                selectedTabIndex = order.indexOf(tab),
                scrollState = tabScroll,
                edgePadding = 0.dp,
                minTabWidth = 0.dp,
                indicator = {
                    TabRowDefaults.PrimaryIndicator(Modifier.tabIndicatorOffset(order.indexOf(tab), matchContentSize = true), width = Dp.Unspecified, color = Neon)
                },
                modifier = Modifier.fillMaxWidth().fadingEdges(tabScroll.canScrollBackward, tabScroll.canScrollForward),
            ) {
                order.forEach { entry ->
                    // Keyed, so a tab keeps its drag gesture while it changes places.
                    key(entry) {
                        val endDrag = {
                            dragging = null
                            dragOffset = 0f
                            settings.tabOrder = order
                        }
                        // A screen reader cannot hold and drag: it gets the moves as actions.
                        val at = order.indexOf(entry)
                        fun moveTab(by: Int) {
                            order = order.toMutableList().apply { add(at + by, removeAt(at)) }
                            settings.tabOrder = order
                        }
                        val moves = listOfNotNull(
                            CustomAccessibilityAction(stringResource(R.string.tab_move_left)) { moveTab(-1); true }.takeIf { at > 0 },
                            CustomAccessibilityAction(stringResource(R.string.tab_move_right)) { moveTab(1); true }.takeIf { at < order.lastIndex },
                        )
                        Tab(
                            selected = tab == entry,
                            onClick = { tab = entry },
                            text = { Text(stringResource(entry.label), maxLines = 1, softWrap = false) },
                            // The other tabs in grey: the line alone did not set the selected
                            // one apart (issue #64).
                            selectedContentColor = MaterialTheme.colorScheme.onSurface,
                            unselectedContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier
                                .semantics { customActions = moves }
                                .width(natural.getValue(entry) + spare)
                                .onSizeChanged { widths[entry] = it.width }
                                .zIndex(if (dragging == entry) 1f else 0f)
                                .graphicsLayer { translationX = if (dragging == entry) dragOffset else 0f }
                                .pointerInput(entry) {
                                    detectDragGesturesAfterLongPress(
                                        onDragStart = {
                                            dragging = entry
                                            dragOffset = 0f
                                            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                        },
                                        onDrag = { change, amount ->
                                            change.consume()
                                            val drag = DragOrder(order, dragOffset).moved(entry, amount.x) { widths[it]?.toFloat() ?: 0f }
                                            order = drag.order
                                            dragOffset = drag.offset
                                        },
                                        onDragEnd = endDrag,
                                        onDragCancel = endDrag,
                                    )
                                },
                        )
                    }
                }
            }
        }
        when (tab) {
            HomeTab.Feed -> FeedScreen(player, subscriptions, refresher, settings, watchHistory, onOpenChannel, onOpenSubscriptions = { tab = HomeTab.Subscriptions }, onOpenSearch = onOpenSearch, onImport = onImport, modifier = Modifier.weight(1f))
            HomeTab.Subscriptions -> SubscriptionsScreen(subscriptions, onOpenChannel, onOpenSearch, onImport, Modifier.weight(1f), backEnabled = backToStartTab)
            HomeTab.History -> HistoryScreen(watchHistory, player, settings, onOpenChannel, Modifier.weight(1f))
            HomeTab.Playlists -> PlaylistsScreen(playlists, onOpenPlaylist, onOpenRemotePlaylist, Modifier.weight(1f))
        }
    }
}

private val HOME_BAR_HEIGHT = 52.dp

/** Material's padding at each side of a tab's word. */
private val TAB_PADDING = 16.dp
