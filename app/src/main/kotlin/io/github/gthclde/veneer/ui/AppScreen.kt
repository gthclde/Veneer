package io.github.gthclde.veneer.ui

import android.graphics.Rect
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.AnchoredDraggableDefaults
import androidx.compose.foundation.gestures.AnchoredDraggableState
import androidx.compose.foundation.gestures.DraggableAnchors
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.anchoredDraggable
import androidx.compose.foundation.gestures.animateTo
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.exclude
import androidx.compose.foundation.layout.imeAnimationTarget
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRowDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.lerp
import io.github.gthclde.veneer.R
import io.github.gthclde.veneer.data.repo.SubscriptionRepository
import io.github.gthclde.veneer.feed.FeedRefresher
import io.github.gthclde.veneer.feed.YouTubeHttp
import io.github.gthclde.veneer.player.AppSettings
import io.github.gthclde.veneer.player.PlayerController
import io.github.gthclde.veneer.player.PlayerState
import io.github.gthclde.veneer.player.QueueItem
import io.github.gthclde.veneer.player.YouTubeLinks
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

private val MINI_HEIGHT = 64.dp

/** Past this share of the way the sheet continues to the other end when released. */
private const val SNAP_THRESHOLD = 0.3f

private enum class Sheet { Expanded, Collapsed }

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
    refresher: FeedRefresher,
    http: YouTubeHttp,
    pictureInPicture: Boolean,
    landscape: Boolean,
    /** Decided by the full-screen state machine ([ScreenMode]). */
    fullscreen: Boolean,
    onToggleFullscreen: () -> Unit,
    onPlayerExpandedChange: (Boolean) -> Unit,
    onPlayerBounds: (Rect) -> Unit,
    onOpenDiagnostics: () -> Unit,
) {
    val state by player.state.collectAsState()
    val playerVisible = !state.queue.isEmpty
    val scope = rememberCoroutineScope()
    // Snaps to either end; a fast swipe (fling) or passing the threshold decides which.
    val sheet = remember { AnchoredDraggableState(Sheet.Expanded) }

    // A new queue (play now, shared link) opens the player.
    LaunchedEffect(player) {
        snapshotFlow { player.state.value.queue.items.firstOrNull()?.uid to player.state.value.queue.isEmpty }
            .collect { (_, empty) -> if (!empty && sheet.anchors.size > 0) sheet.animateTo(Sheet.Expanded) }
    }
    // The keyboard belongs to the link field, which the expanded player covers.
    val keyboardController = LocalSoftwareKeyboardController.current
    val focusManager = LocalFocusManager.current
    // Only once the player has settled at the top after the finger is lifted: a drag that
    // turns back before the end keeps the keyboard.
    val expanded = playerVisible && sheet.settledValue == Sheet.Expanded
    LaunchedEffect(expanded) {
        if (expanded) {
            focusManager.clearFocus()
            keyboardController?.hide()
        }
        onPlayerExpandedChange(expanded)
    }
    BackHandler(enabled = playerVisible && sheet.targetValue == Sheet.Expanded && !pictureInPicture) {
        scope.launch { sheet.animateTo(Sheet.Collapsed) }
    }
    // Declared later, so it wins: Back in full screen leaves full screen first.
    BackHandler(enabled = fullscreen && !pictureInPicture, onBack = onToggleFullscreen)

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
            refresher = refresher,
            http = http,
            onOpenDiagnostics = onOpenDiagnostics,
            modifier = Modifier.fillMaxSize()
                .windowInsetsPadding(keyboard)
                .padding(bottom = if (playerVisible) MINI_HEIGHT else 0.dp),
        )
        if (!playerVisible) return@BoxWithConstraints

        val density = LocalDensity.current
        val collapsedTop = height - MINI_HEIGHT
        // Where the keyboard will end up: changes once per show/hide, not on every animation
        // frame. The collapsed end of the sheet sits on top of it, so the player follows the
        // finger 1:1 also while the keyboard is open (before, the travel assumed no keyboard).
        val keyboardTargetPx = WindowInsets.imeAnimationTarget.exclude(WindowInsets.systemBars).getBottom(density).toFloat()
        val travelPx = (with(density) { collapsedTop.toPx() } - keyboardTargetPx).coerceAtLeast(1f)
        LaunchedEffect(travelPx) {
            sheet.updateAnchors(DraggableAnchors { Sheet.Expanded at 0f; Sheet.Collapsed at travelPx })
        }
        val offsetPx = sheet.offset.takeUnless { it.isNaN() } ?: 0f
        val f = (offsetPx / travelPx).coerceIn(0f, 1f)
        // Vertical position of the video: the sheet offset, corrected while the keyboard is still
        // moving towards its target (placement only, so the animation stays cheap).
        fun Density.videoY(): Int = (offsetPx + (keyboardTargetPx - keyboard.getBottom(this)) * f).roundToInt()
        val expandedVideoWidth = width
        val expandedVideoHeight = if (landscape) height else minOf(width * 9f / 16f, height)
        val miniVideoWidth = MINI_HEIGHT * 16f / 9f

        // Expanded page behind the video: title and queue.
        if (f < 1f && !landscape) {
            ExpandedPage(
                player = player,
                state = state,
                subscriptions = subscriptions,
                refresher = refresher,
                topSpace = expandedVideoHeight,
                modifier = Modifier.fillMaxSize().offset { IntOffset(0, videoY()) }.alpha(1f - f),
            )
        }
        // Mini bar: shown while collapsing.
        if (f > 0f) {
            MiniBar(
                player = player,
                state = state,
                videoWidth = miniVideoWidth,
                onExpand = { scope.launch { sheet.animateTo(Sheet.Expanded) } },
                modifier = Modifier.offset { IntOffset(0, collapsedTop.roundToPx() - keyboard.getBottom(this)) }.alpha(f),
            )
        }
        // The video itself, on top. Dragging it moves the sheet.
        Box(
            Modifier
                .offset { IntOffset(0, videoY()) }
                .size(lerp(expandedVideoWidth, miniVideoWidth, f), lerp(expandedVideoHeight, MINI_HEIGHT, f))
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
                onCompactTap = { scope.launch { sheet.animateTo(Sheet.Expanded) } },
            )
        }
    }
}

@Composable
private fun ExpandedPage(
    player: PlayerController,
    state: PlayerState,
    subscriptions: SubscriptionRepository,
    refresher: FeedRefresher,
    topSpace: Dp,
    modifier: Modifier,
) {
    Surface(modifier) {
        LazyColumn(Modifier.fillMaxSize()) {
            item { Spacer(Modifier.height(topSpace)) }
            item {
                Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
                    state.title?.let { Text(it, style = MaterialTheme.typography.titleMedium, maxLines = 3, overflow = TextOverflow.Ellipsis) }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            state.channelName.orEmpty(),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.weight(1f),
                        )
                        val channelId = state.channelId
                        if (channelId != null) SubscribeButton(channelId, state.channelName, subscriptions, refresher)
                    }
                }
            }
            item {
                Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(R.string.queue_title), style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                    TextButton(onClick = player::clearQueue) { Text(stringResource(R.string.queue_clear)) }
                }
            }
            itemsIndexed(state.queue.items, key = { _, item -> item.uid }) { index, item ->
                QueueRow(player, state, item, current = index == state.queue.currentIndex)
            }
        }
    }
}

@Composable
private fun QueueRow(player: PlayerController, state: PlayerState, item: QueueItem, current: Boolean) {
    Row(
        Modifier
            .fillMaxWidth()
            .clickable { player.skipTo(item.uid) }
            .background(if (current) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surface)
            .padding(start = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f).padding(vertical = 8.dp)) {
            val title = if (current) state.title ?: item.title else item.title
            Text(title.ifEmpty { item.videoId }, maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (current) {
                Text(stringResource(R.string.queue_now_playing), style = MaterialTheme.typography.labelSmall, color = Neon)
            }
        }
        IconButton(onClick = { player.remove(item.uid) }) {
            Icon(painterResource(R.drawable.ic_close), contentDescription = stringResource(R.string.queue_remove), tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
    HorizontalDivider()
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
                    state.channelName?.let {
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
private fun SubscribeButton(channelId: String, channelName: String?, subscriptions: SubscriptionRepository, refresher: FeedRefresher) {
    val subscribed by remember(channelId) { subscriptions.observeIsSubscribed(channelId) }.collectAsState(initial = false)
    val scope = rememberCoroutineScope()
    if (subscribed) {
        OutlinedButton(onClick = { scope.launch { subscriptions.unsubscribe(channelId) } }) { Text(stringResource(R.string.subscribed)) }
    } else {
        Button(onClick = {
            scope.launch {
                subscriptions.subscribe(channelId, channelName ?: channelId)
                refresher.refreshChannel(channelId)
            }
        }) { Text(stringResource(R.string.subscribe)) }
    }
}

/** The app's pages under the player: feed and subscriptions (search and library come later). */
@Composable
private fun MainContent(
    player: PlayerController,
    settings: AppSettings,
    subscriptions: SubscriptionRepository,
    refresher: FeedRefresher,
    http: YouTubeHttp,
    onOpenDiagnostics: () -> Unit,
    modifier: Modifier,
) {
    var tab by rememberSaveable { mutableIntStateOf(0) }
    Column(modifier) {
        PrimaryTabRow(
            selectedTabIndex = tab,
            indicator = {
                TabRowDefaults.PrimaryIndicator(Modifier.tabIndicatorOffset(tab, matchContentSize = true), width = Dp.Unspecified, color = Neon)
            },
        ) {
            Tab(selected = tab == 0, onClick = { tab = 0 }, text = { Text(stringResource(R.string.tab_feed)) })
            Tab(selected = tab == 1, onClick = { tab = 1 }, text = { Text(stringResource(R.string.tab_subscriptions)) })
        }
        when (tab) {
            0 -> FeedScreen(player, subscriptions, refresher, settings, Modifier.weight(1f))
            else -> SubscriptionsScreen(player, subscriptions, refresher, http, onOpenDiagnostics, Modifier.weight(1f))
        }
    }
}
