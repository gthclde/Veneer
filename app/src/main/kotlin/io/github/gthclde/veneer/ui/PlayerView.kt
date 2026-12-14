package io.github.gthclde.veneer.ui

import androidx.compose.ui.res.pluralStringResource
import androidx.compose.material3.LocalTextStyle
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.unit.Density
import androidx.compose.runtime.CompositionLocalProvider
import android.view.accessibility.AccessibilityManager
import android.view.View
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.graphicsLayer
import android.os.SystemClock
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.platform.LocalViewConfiguration
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlin.math.abs
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.systemGestureExclusion
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.gestures.horizontalDrag
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.animation.core.animateDpAsState
import io.github.gthclde.veneer.diagnostics.DebugLog
import io.github.gthclde.veneer.player.Storyboard
import io.github.gthclde.veneer.player.CaptionTrack
import coil3.toBitmap
import coil3.request.SuccessResult
import coil3.request.ImageRequest
import coil3.request.CachePolicy
import coil3.SingletonImageLoader
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.Canvas
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.SliderState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.layout.ContentScale
import coil3.compose.AsyncImage
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.platform.LocalView
import androidx.compose.runtime.DisposableEffect
import io.github.gthclde.veneer.R
import io.github.gthclde.veneer.player.Phase
import io.github.gthclde.veneer.player.Playability
import io.github.gthclde.veneer.player.PlayerController
import io.github.gthclde.veneer.player.PlayerState
import io.github.gthclde.veneer.player.VideoQuality
import kotlinx.coroutines.delay
import org.mozilla.geckoview.GeckoView
import java.text.NumberFormat
import java.util.Locale
import kotlin.math.min
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.systemGestures
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.foundation.clickable
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.PaddingValues

/** White text over the picture: a soft dark edge keeps it readable on a bright frame (issue #64). */
private val OnVideo = TextStyle(shadow = Shadow(color = Color(0xCC000000), blurRadius = 6f))
private const val MAX_CONTROLS_FONT_SCALE = 1.3f

private val SPEEDS = listOf(0.5f, 0.75f, 1f, 1.25f, 1.5f, 1.75f, 2f)
private const val CONTROLS_HIDE_MS = 3_000L
private const val DOUBLE_TAP_SEEK_S = 10.0
/** How long after the last tap an added-up seek is carried out. */
private const val SEEK_TAPS_DONE_MS = 700L

/** The video, with the app's own controls on a layer that keeps every touch away from the page. */
@Composable
fun PlayerView(
    player: PlayerController,
    state: PlayerState,
    compact: Boolean,
    modifier: Modifier = Modifier,
    /** Fixed size for the browser view, scaled to fit this view; null = fill this view. */
    videoSize: DpSize? = null,
    fullscreen: Boolean = false,
    onToggleFullscreen: () -> Unit = {},
    /** The arrow at the top left: down to the mini player. */
    onCollapse: () -> Unit = {},
    onCompactTap: () -> Unit = player::togglePlay,
) {
    // The screen stays on while a video plays and the player is on screen (also in the mini
    // player and picture-in-picture). A window flag, so Android drops it by itself when the
    // app leaves the screen. Gecko's own screen lock is off (GeckoHost), since it held the
    // screen on in the background too (owner's report, 2026-12-05).
    val hostView = LocalView.current
    DisposableEffect(hostView, state.isPlaying) {
        // Logged (owner's report, 2026-12-13: the screen stayed on with nothing playing).
        DebugLog.add("screen kept on: ${state.isPlaying} (${state.phase}, ${if (compact) "mini" else "full"} player)")
        hostView.keepScreenOn = state.isPlaying
        onDispose {
            if (hostView.keepScreenOn) DebugLog.add("screen kept on: cleared")
            hostView.keepScreenOn = false
        }
    }
    Box(modifier.background(Color.Black).clipToBounds()) {
        if (LocalInspectionMode.current) {
            // Previews and screenshots: no browser, the video's picture stands in for it.
            state.queue.current?.let { item ->
                AsyncImage(
                    model = thumbnailUrl(item.videoId),
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            }
        } else {
            AndroidView(
                // TextureView backend: the view can be scaled (a SurfaceView cannot).
                factory = { context ->
                    GeckoView(context).apply { setViewBackend(GeckoView.BACKEND_TEXTURE_VIEW) }.also(player::attachView)
                },
                // A screen reader never lands on YouTube's own page under the app's controls
                // (issue #63), except when the page itself is shown and needs a touch.
                update = { view ->
                    view.importantForAccessibility =
                        if (state.phase == Phase.ShowingPage) View.IMPORTANT_FOR_ACCESSIBILITY_AUTO else View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
                },
                onRelease = player::detachView,
                modifier = if (videoSize == null) Modifier.fillMaxSize() else Modifier.scaledToFit(videoSize),
            )
        }
        when (state.phase) {
            // Fallback: the page is shown and may need a touch (for example a consent form).
            Phase.ShowingPage -> PageNotice(player, Modifier.align(Alignment.BottomCenter))
            Phase.Blocked -> BlockedNotice(player, state)
            // The mini player has room for one word; a tap opens the player with the whole message.
            Phase.Offline -> if (compact) {
                Box(Modifier.fillMaxSize().background(Color(0xE6000000)), contentAlignment = Alignment.Center) {
                    Text(stringResource(R.string.player_offline_short), color = Color.White, style = MaterialTheme.typography.labelMedium, maxLines = 1)
                }
                Shield(onCompactTap)
            } else {
                CenterMessage(R.string.player_offline) {
                    FilledTonalButton(onClick = player::retry) { Text(stringResource(R.string.player_retry)) }
                }
            }
            else -> if (!compact) Controls(player, state, fullscreen, onToggleFullscreen, onCollapse) else Shield(onCompactTap)
        }
    }
}

/** Whether a screen reader's touch exploration (TalkBack) is on, kept up to date. */
@Composable
internal fun touchExplorationOn(): Boolean {
    val context = LocalContext.current
    val manager = remember(context) { context.getSystemService(AccessibilityManager::class.java) }
    var on by remember { mutableStateOf(manager?.isTouchExplorationEnabled == true) }
    DisposableEffect(manager) {
        val listener = AccessibilityManager.TouchExplorationStateChangeListener { on = it }
        manager?.addTouchExplorationStateChangeListener(listener)
        onDispose { manager?.removeTouchExplorationStateChangeListener(listener) }
    }
    return on
}

/** The double tap's ten seconds back and forth, as actions a screen reader offers. */
@Composable
private fun seekActions(player: PlayerController): List<CustomAccessibilityAction> {
    val seconds = DOUBLE_TAP_SEEK_S.toInt()
    val back = pluralStringResource(R.plurals.player_back_seconds, seconds, seconds)
    val forward = pluralStringResource(R.plurals.player_forward_seconds, seconds, seconds)
    return remember(player, back, forward) {
        listOf(
            CustomAccessibilityAction(back) { player.seekBy(-DOUBLE_TAP_SEEK_S); true },
            CustomAccessibilityAction(forward) { player.seekBy(DOUBLE_TAP_SEEK_S); true },
        )
    }
}

/** Mini player and picture-in-picture: no controls, but still no touch on the page. */
@Composable
private fun Shield(onTap: () -> Unit) {
    Box(
        Modifier.fillMaxSize()
            .pointerInput(onTap) { detectTapGestures(onTap = { onTap() }) }
            .pointerInput(Unit) { detectHorizontalDragGestures { change, _ -> change.consume() } },
    )
}

@Composable
private fun Controls(player: PlayerController, state: PlayerState, fullscreen: Boolean, onToggleFullscreen: () -> Unit, onCollapse: () -> Unit) {
    // What shows and what is open: one state machine (PlayerControlsMachine.kt). It lives here,
    // so it starts afresh each time the full player appears (back from the mini player).
    // With a screen reader the controls stay: once hidden they were out of its reach, and
    // three seconds are not enough to find a button by touch (issue #62).
    val exploring = touchExplorationOn()
    val playingUid = state.queue.current?.uid
    var controls by remember {
        mutableStateOf(PlayerControls(playing = state.isPlaying, screenReader = exploring, videoUid = playingUid, fullscreen = fullscreen))
    }
    fun on(event: PlayerControls.Event) { controls = controls.on(event) }
    LaunchedEffect(exploring) { on(PlayerControls.Event.ScreenReader(exploring)) }
    LaunchedEffect(state.isPlaying) { on(PlayerControls.Event.Playing(state.isPlaying)) }
    LaunchedEffect(playingUid) { on(PlayerControls.Event.VideoChanged(playingUid)) }
    LaunchedEffect(fullscreen) { on(PlayerControls.Event.Fullscreen(fullscreen)) }
    // Hide after a while of no touch, when the machine says so.
    LaunchedEffect(controls.hidesSoon, controls.touches) {
        if (controls.hidesSoon) {
            delay(CONTROLS_HIDE_MS)
            on(PlayerControls.Event.Idle)
        }
    }
    val visible = controls.shown
    // Double tap seeks; further quick taps add steps, skipped together once the taps stop.
    val scope = rememberCoroutineScope()
    val doubleTapMs = LocalViewConfiguration.current.doubleTapTimeoutMillis
    val taps = remember(doubleTapMs) { SeekTaps(DOUBLE_TAP_SEEK_S, doubleTapMs) }
    val tapJob = remember { arrayOfNulls<Job>(1) }
    var seekSeconds by remember { mutableDoubleStateOf(0.0) }
    var seeking by remember { mutableStateOf(false) }
    var seekTapCount by remember { mutableIntStateOf(0) }
    var seekTapForward by remember { mutableStateOf(true) }
    // What the taps on the picture do, for those who cannot tap it: show or hide the
    // controls, and the double tap's ten seconds back and forth.
    val videoLabel = stringResource(R.string.player_video)
    val toggleLabel = stringResource(if (visible) R.string.player_hide_controls else R.string.player_show_controls)
    val seekActions = seekActions(player)
    // The controls keep their size at large font sizes up to a point: the row of time,
    // quality and speed has one line and no room for twice the size (issue #64).
    val density = LocalDensity.current
    CompositionLocalProvider(LocalDensity provides Density(density.density, density.fontScale.coerceAtMost(MAX_CONTROLS_FONT_SCALE))) {
    Box(
        Modifier
            .fillMaxSize()
            .semantics {
                contentDescription = videoLabel
                onClick(toggleLabel) { on(PlayerControls.Event.TapVideo); true }
                customActions = seekActions
            }
            .pointerInput(taps) {
                detectTapGestures(
                    onTap = { offset ->
                        on(PlayerControls.Event.Touched)
                        tapJob[0]?.cancel()
                        val forward = offset.x >= size.width / 2
                        if (taps.tap(forward = forward, nowMs = SystemClock.uptimeMillis())) {
                            seekSeconds = taps.seconds
                            seekTapForward = forward
                            seekTapCount++
                            seeking = true
                            tapJob[0] = scope.launch {
                                delay(SEEK_TAPS_DONE_MS)
                                val sum = taps.finish()
                                seeking = false
                                if (sum != 0.0) player.seekBy(sum)
                            }
                        } else {
                            // An ordinary tap shows or hides the controls, unless a second tap follows.
                            tapJob[0] = scope.launch {
                                delay(doubleTapMs)
                                on(PlayerControls.Event.TapVideo)
                            }
                        }
                    },
                )
            }
            // Horizontal drags are taken here so they never reach the page (YouTube's own
            // miniplayer); vertical drags go on to the player sheet (drag down to minimise).
            .pointerInput(Unit) { detectHorizontalDragGestures { change, _ -> change.consume() } },
    ) {
        if (state.phase == Phase.Loading) {
            val loading = stringResource(R.string.player_loading)
            CircularProgressIndicator(
                Modifier.align(Alignment.Center).semantics { contentDescription = loading },
                color = NeonOnMedia,
            )
        }
        if (state.phase == Phase.Ended) {
            Text(
                stringResource(R.string.player_ended),
                color = Color.White,
                // Below the arrow and, in full screen, the title.
                modifier = Modifier.align(Alignment.TopCenter).padding(top = if (fullscreen) 52.dp else 8.dp).background(Color(0x99000000)).padding(4.dp),
            )
        }
        if (state.adShowing) {
            Text(
                stringResource(R.string.player_ad),
                color = Color.White,
                // The top left belongs to the arrow.
                modifier = Modifier.align(Alignment.TopEnd).padding(8.dp).background(Color(0x99000000)).padding(4.dp),
            )
        }
        SeekPulse(seeking, seekSeconds, forward = if (seekSeconds == 0.0) seekTapForward else seekSeconds > 0, taps = seekTapCount)
        if (!visible) return@Box
        // Soft shades behind the controls instead of a grey wash over the whole picture.
        Box(Modifier.align(Alignment.TopCenter).fillMaxWidth().fillMaxHeight(0.3f).background(Brush.verticalGradient(listOf(Color(0x66000000), Color.Transparent))))
        Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().fillMaxHeight(0.45f).background(Brush.verticalGradient(listOf(Color.Transparent, Color(0x99000000), Color(0xCC000000)))))
        // Top left: the way out (issue #58). Down to the mini player, or out of full screen,
        // where the title stands next to it. Its arrow lines up with the time below.
        val edges = if (fullscreen) gestureEdges() else PaddingValues(horizontal = 12.dp)
        val direction = LocalLayoutDirection.current
        Row(
            Modifier.align(Alignment.TopStart).fillMaxWidth().padding(
                start = (edges.calculateStartPadding(direction) - 8.dp).coerceAtLeast(0.dp),
                end = edges.calculateEndPadding(direction),
                top = if (fullscreen) 4.dp else 0.dp,
            ),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            ControlButton(
                R.drawable.ic_expand_more,
                if (fullscreen) R.string.player_exit_fullscreen else R.string.player_collapse,
                size = 24,
                touch = 48,
                onClick = if (fullscreen) onToggleFullscreen else onCollapse,
            )
            val title = state.title
            if (fullscreen && title != null) {
                Text(
                    title,
                    color = Color.White,
                    style = MaterialTheme.typography.titleSmall.merge(OnVideo),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f).padding(start = 4.dp),
                )
            }
        }
        Row(
            Modifier.align(Alignment.Center),
            horizontalArrangement = Arrangement.spacedBy(28.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            RoundButton(R.drawable.ic_skip_previous, R.string.player_previous, size = 44, enabled = state.queue.hasPrevious) { player.previous() }
            if (state.phase != Phase.Loading) {
                RoundButton(
                    if (state.isPlaying) R.drawable.ic_pause else R.drawable.ic_play,
                    when {
                        state.isPlaying -> R.string.player_pause
                        state.phase == Phase.Ended -> R.string.player_replay
                        else -> R.string.player_play
                    },
                    size = 64,
                ) { player.togglePlay(); on(PlayerControls.Event.Touched) }
            }
            RoundButton(R.drawable.ic_skip_next, R.string.player_next, size = 44, enabled = state.queue.hasNext) { player.next() }
        }
        Column(Modifier.align(Alignment.BottomCenter).fillMaxWidth().then(if (fullscreen) Modifier.padding(edges) else Modifier.padding(horizontal = 12.dp).padding(bottom = 4.dp)),
            // The bar's touch area and the row's are both taller than what they show: pulled
            // together, so the bar keeps clear of the buttons in the middle.
            verticalArrangement = Arrangement.spacedBy((-8).dp),
        ) {
            // The bar first, the time and the buttons under it (owner's wish: the buttons
            // above the bar felt upside down). A stream on air has no length to seek along;
            // double-tap still skips back and forth.
            if (!state.isLive) {
                SeekBar(
                    player,
                    state,
                    onFinger = { down -> on(if (down) PlayerControls.Event.SeekBarDown else PlayerControls.Event.SeekBarUp) },
                    onTouch = { on(PlayerControls.Event.Touched) },
                )
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (state.isLive) {
                    Box(Modifier.weight(1f)) {
                        LiveBadge(atLiveHead = state.atLiveHead) { player.goLive(); on(PlayerControls.Event.Touched) }
                    }
                } else {
                    Row(Modifier.weight(1f).padding(start = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            stringResource(R.string.player_time, formatTime(state.positionSec), formatTime(state.durationSec)),
                            color = Color.White,
                            style = MaterialTheme.typography.labelMedium.merge(OnVideo),
                            maxLines = 1,
                            // The seek bar says the position.
                            modifier = Modifier.clearAndSetSemantics { },
                        )
                        // Full screen has no page below the video to say which chapter plays.
                        val chapter = if (fullscreen) state.details?.chapters?.lastOrNull { it.startSeconds <= state.positionSec } else null
                        if (chapter != null) {
                            Text(
                                stringResource(R.string.player_chapter_after_time, chapter.title),
                                color = Color.White.copy(alpha = 0.8f),
                                style = MaterialTheme.typography.labelMedium.merge(OnVideo),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.padding(start = 6.dp, end = 8.dp),
                            )
                        }
                    }
                }
                val tracks = state.details?.captions.orEmpty()
                if (tracks.isNotEmpty()) {
                    CaptionsButton(
                        player = player,
                        tracks = tracks,
                        current = state.captions,
                        open = controls.menu == ControlsMenu.Captions,
                        onOpenChange = { on(if (it) PlayerControls.Event.OpenMenu(ControlsMenu.Captions) else PlayerControls.Event.CloseMenu(ControlsMenu.Captions)) },
                    )
                }
                QualityButton(
                    player = player,
                    auto = state.qualityAuto,
                    max = state.qualityMax,
                    playing = state.playingQuality,
                    level = state.playingLevel,
                    available = state.availableQualities,
                    onMobile = state.qualityOnMobile,
                    open = controls.menu == ControlsMenu.Quality,
                    onOpenChange = { on(if (it) PlayerControls.Event.OpenMenu(ControlsMenu.Quality) else PlayerControls.Event.CloseMenu(ControlsMenu.Quality)) },
                )
                SpeedButton(
                    player = player,
                    rate = state.rate,
                    open = controls.menu == ControlsMenu.Speed,
                    onOpenChange = { on(if (it) PlayerControls.Event.OpenMenu(ControlsMenu.Speed) else PlayerControls.Event.CloseMenu(ControlsMenu.Speed)) },
                )
                ControlButton(
                    if (fullscreen) R.drawable.ic_fullscreen_exit else R.drawable.ic_fullscreen,
                    if (fullscreen) R.string.player_exit_fullscreen else R.string.player_fullscreen,
                    size = 24,
                    onClick = onToggleFullscreen,
                )
            }
        }
    }
    }
}

/**
 * A slim seek bar: a thin neon line that thickens while dragged, with a dot for the thumb.
 * Tap or drag anywhere on it. Its area is excluded from Android's back gesture (owner's
 * report: grabbing it at the very start went "back" instead), and it is set in from the edges.
 */
@Composable
private fun SeekBar(player: PlayerController, state: PlayerState, onFinger: (down: Boolean) -> Unit, onTouch: () -> Unit) {
    val duration = state.durationSec.toFloat()
    if (duration <= 0f) return
    var dragFraction by remember { mutableStateOf<Float?>(null) }
    val fraction = dragFraction ?: (state.positionSec.toFloat() / duration).coerceIn(0f, 1f)
    val dragging = dragFraction != null
    val trackHeight by animateDpAsState(if (dragging) 5.dp else 3.dp, label = "track")
    val thumbSize by animateDpAsState(if (dragging) 16.dp else 10.dp, label = "thumb")
    // For a screen reader a slider: it says the position and can be moved (issue #62).
    val seekLabel = stringResource(R.string.player_seek_bar)
    val position = stringResource(R.string.player_position_of, spokenDuration(state.positionSec.toLong()), spokenDuration(state.durationSec.toLong()))
    val seekActions = seekActions(player)
    BoxWithConstraints(
        Modifier.fillMaxWidth()
            .height(36.dp)
            .systemGestureExclusion()
            .semantics(mergeDescendants = true) {
                contentDescription = seekLabel
                stateDescription = position
                progressBarRangeInfo = ProgressBarRangeInfo(state.positionSec.toFloat().coerceIn(0f, duration), 0f..duration)
                setProgress { seconds ->
                    player.seekTo((seconds.coerceIn(0f, duration) * 1000).toLong())
                    onTouch()
                    true
                }
                customActions = seekActions
            }
            .pointerInput(duration) {
                awaitEachGesture {
                    val down = awaitFirstDown()
                    down.consume()
                    dragFraction = (down.position.x / size.width).coerceIn(0f, 1f)
                    // The controls stay while the finger is on the bar, even held still.
                    onFinger(true)
                    try {
                        horizontalDrag(down.id) { change ->
                            change.consume()
                            dragFraction = (change.position.x / size.width).coerceIn(0f, 1f)
                        }
                        dragFraction?.let { player.seekTo((it * duration * 1000).toLong()) }
                    } finally {
                        dragFraction = null
                        onFinger(false)
                    }
                }
            },
    ) {
        val track = Modifier.align(Alignment.CenterStart).height(trackHeight).clip(RoundedCornerShape(50))
        Box(track.fillMaxWidth().background(Color.White.copy(alpha = 0.3f)))
        Box(track.fillMaxWidth(fraction).background(NeonOnMedia))
        Box(
            Modifier.align(Alignment.CenterStart)
                .offset { IntOffset((maxWidth * fraction - thumbSize / 2).roundToPx(), 0) }
                .size(thumbSize)
                .clip(CircleShape)
                .background(NeonOnMedia),
        )
        // While dragging: the frame at that point (issue #9) and its time, above the thumb.
        if (dragging) {
            val width = PREVIEW_WIDTH
            val x = (maxWidth * fraction - width / 2).coerceIn(0.dp, (maxWidth - width).coerceAtLeast(0.dp))
            SeekPreview(
                storyboard = state.details?.storyboard,
                positionMs = (fraction * duration * 1000).toLong(),
                durationMs = (duration * 1000).toLong(),
                // Clear of the bar and of the finger on it (owner's report: the picture sat
                // behind the finger). Taller than the bar's own box, so it is let out of it
                // and stands on the box's lower edge, then lifted.
                modifier = Modifier.align(Alignment.BottomStart).offset(x = x, y = -PREVIEW_LIFT)
                    .wrapContentHeight(align = Alignment.Bottom, unbounded = true),
            )
        }
    }
}

private val PREVIEW_WIDTH = 160.dp
/** From the lower edge of the bar's touch area (18 dp below the line) to the preview. */
private val PREVIEW_LIFT = 46.dp

/** One storyboard frame, cut out of its sprite sheet, with the time below it. */
@Composable
private fun SeekPreview(storyboard: Storyboard?, positionMs: Long, durationMs: Long, modifier: Modifier) {
    val frame = remember(storyboard, positionMs / 500) { storyboard?.frame(positionMs, durationMs) }
    val context = LocalContext.current
    var sheet by remember { mutableStateOf<Pair<String, ImageBitmap>?>(null) }
    LaunchedEffect(frame?.url) {
        val url = frame?.url ?: return@LaunchedEffect
        if (sheet?.first == url) return@LaunchedEffect
        // Plain image requests without cookies; kept in memory only, not on disk.
        val request = ImageRequest.Builder(context).data(url).diskCachePolicy(CachePolicy.DISABLED).build()
        val image = (SingletonImageLoader.get(context).execute(request) as? SuccessResult)?.image ?: return@LaunchedEffect
        sheet = url to image.toBitmap().asImageBitmap()
    }
    Column(modifier.width(PREVIEW_WIDTH), horizontalAlignment = Alignment.CenterHorizontally) {
        val bitmap = sheet?.takeIf { it.first == frame?.url }?.second
        if (frame != null && bitmap != null) {
            val level = frame.level
            // Tile size from the sheet itself (sheets may come in another resolution; the last
            // one of a video is shorter).
            val tileW = bitmap.width / level.columns
            val tileH = tileW * level.height / level.width
            Canvas(Modifier.fillMaxWidth().aspectRatio(level.width.toFloat() / level.height).background(Color.Black)) {
                drawImage(
                    bitmap,
                    srcOffset = IntOffset(frame.column * tileW, frame.row * tileH),
                    srcSize = IntSize(tileW, tileH.coerceAtMost(bitmap.height - frame.row * tileH).coerceAtLeast(1)),
                    dstSize = IntSize(size.width.toInt(), size.height.toInt()),
                )
            }
        }
        Text(
            formatTime(positionMs / 1000.0),
            color = Color.White,
            style = MaterialTheme.typography.labelMedium,
            modifier = Modifier.padding(top = 2.dp).background(Color(0xCC000000)).padding(horizontal = 6.dp, vertical = 2.dp),
        )
    }
}

/** Subtitles: off, or one of the video's tracks; neon while on. */
@Composable
private fun CaptionsButton(player: PlayerController, tracks: List<CaptionTrack>, current: CaptionTrack?, open: Boolean, onOpenChange: (Boolean) -> Unit) {
    Box {
        val captionsState = current?.name ?: stringResource(R.string.player_subtitles_off)
        IconButton(onClick = { onOpenChange(true) }, modifier = Modifier.semantics { stateDescription = captionsState }) {
            Icon(
                painterResource(R.drawable.ic_closed_caption),
                contentDescription = stringResource(R.string.player_subtitles),
                tint = if (current != null) NeonOnMedia else Color.White,
            )
        }
        DropdownMenu(expanded = open, onDismissRequest = { onOpenChange(false) }) {
            ChoiceItem(stringResource(R.string.player_subtitles_off), selected = current == null) {
                player.setCaptions(null); onOpenChange(false)
            }
            tracks.forEach { track ->
                val selected = current != null && current.languageCode == track.languageCode && current.autoGenerated == track.autoGenerated
                ChoiceItem(track.name, selected) { player.setCaptions(track); onOpenChange(false) }
            }
        }
    }
}

@Composable
private fun SpeedButton(player: PlayerController, rate: Float, open: Boolean, onOpenChange: (Boolean) -> Unit) {
    Box {
        val speed = stringResource(R.string.player_speed_value, formatRate(rate, textLocale()))
        // "1.0×, button" alone does not say what it is (issue #63).
        val spoken = stringResource(R.string.player_speed_spoken, speed)
        TextButton(onClick = { onOpenChange(true) }, modifier = Modifier.semantics { contentDescription = spoken }) {
            Text(speed, color = Color.White, style = LocalTextStyle.current.merge(OnVideo), maxLines = 1)
        }
        DropdownMenu(expanded = open, onDismissRequest = { onOpenChange(false) }) {
            SPEEDS.forEach { speed ->
                ChoiceItem(stringResource(R.string.player_speed_value, formatRate(speed, textLocale())), selected = speed == rate) {
                    player.setRate(speed); onOpenChange(false)
                }
            }
        }
    }
}

/**
 * The quality menu: "Auto" on or off, and the highest quality (for the network in use). With
 * Auto, YouTube chooses up to it; without, it is what plays.
 */
@Composable
private fun QualityButton(
    player: PlayerController,
    auto: Boolean,
    max: VideoQuality,
    playing: String?,
    level: VideoQuality?,
    available: List<VideoQuality>,
    onMobile: Boolean,
    open: Boolean,
    onOpenChange: (Boolean) -> Unit,
) {
    val autoLabel = stringResource(R.string.player_quality_auto)
    // The steps YouTube offers for this video, once known. The maximum may lie above them:
    // then the highest one offered is what it stands for.
    val options = if (available.isEmpty()) VideoQuality.entries else VideoQuality.entries.filter { it in available }
    val chosen = options.firstOrNull { it.height <= max.height } ?: options.lastOrNull()
    Box {
        val shown = when {
            auto && playing != null -> stringResource(R.string.player_quality_auto_playing, playing)
            auto -> autoLabel
            else -> playing ?: max.label
        }
        val spoken = stringResource(R.string.player_quality_spoken, shown)
        TextButton(onClick = { onOpenChange(true) }, modifier = Modifier.semantics { contentDescription = spoken }) {
            // "Auto · 720p" while YouTube chooses (issue #58: "Auto" alone did not say it is the
            // quality, and the small "AUTO" behind the number was easy to miss); else what
            // plays, or the choice until that is known.
            Text(shown, color = Color.White, style = LocalTextStyle.current.merge(OnVideo), maxLines = 1)
        }
        DropdownMenu(expanded = open, onDismissRequest = { onOpenChange(false) }) {
            val notes = listOfNotNull(
                stringResource(R.string.player_quality_auto_note).takeIf { auto },
                stringResource(R.string.player_quality_mobile_note).takeIf { onMobile },
                level?.takeIf { !auto && chosen != null && it != chosen }?.let { stringResource(R.string.player_quality_lowered, it.label) },
            )
            notes.forEach { note ->
                DropdownMenuItem(
                    text = { Text(note, style = MaterialTheme.typography.bodySmall) },
                    onClick = {},
                    enabled = false,
                )
            }
            ChoiceItem(autoLabel, selected = auto) { player.setQualityAuto(!auto); onOpenChange(false) }
            options.forEach { option ->
                ChoiceItem(option.label, selected = option == chosen) { player.setQualityMax(option); onOpenChange(false) }
            }
        }
    }
}

/**
 * Full screen: keeps the time, the buttons and the seek bar out of Android's gesture zones, so
 * a drag on the bar is not taken for "back" (sides) or "home / switch apps" (bottom). The zones'
 * sizes come from the system (they follow the back-gesture sensitivity setting); the camera
 * cutout counts too in landscape. With minimums, as some modes report no zones.
 */
@Composable
private fun gestureEdges(): PaddingValues {
    val density = LocalDensity.current
    val direction = LocalLayoutDirection.current
    val gestures = WindowInsets.systemGestures
    val cutout = WindowInsets.displayCutout
    val start = with(density) { maxOf(gestures.getLeft(this, direction), cutout.getLeft(this, direction)).toDp() }
    val end = with(density) { maxOf(gestures.getRight(this, direction), cutout.getRight(this, direction)).toDp() }
    val bottom = with(density) { maxOf(gestures.getBottom(this), cutout.getBottom(this)).toDp() }
    return PaddingValues(
        start = maxOf(start, 16.dp) + 8.dp,
        end = maxOf(end, 16.dp) + 8.dp,
        bottom = maxOf(bottom, 24.dp) + 12.dp,
    )
}

/**
 * "LIVE" for a stream on air: a neon dot at the live edge; grey behind it (after a pause or a
 * skip back), and then a tap goes back to the live edge, as YouTube's own "Live" button does.
 */
@Composable
private fun LiveBadge(atLiveHead: Boolean, onGoLive: () -> Unit) {
    val color = if (atLiveHead) NeonOnMedia else Color(0xFFBDBDBD)
    val description = stringResource(R.string.player_go_live)
    // Said as a word ("LIVE" in capitals may be spelled out), with whether it is at the live
    // edge, which only the colour showed (issue #63).
    val spoken = stringResource(if (atLiveHead) R.string.player_live_now else R.string.player_live_behind)
    Row(
        Modifier
            .then(if (atLiveHead) Modifier else Modifier.clickable(onClickLabel = description, onClick = onGoLive))
            .clearAndSetSemantics { contentDescription = spoken }
            .padding(horizontal = 4.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(8.dp).clip(CircleShape).background(color))
        Text(
            stringResource(R.string.video_live),
            color = color,
            style = MaterialTheme.typography.labelMedium.merge(OnVideo),
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(start = 6.dp),
        )
    }
}

/** A menu entry; the current one is marked with a tick in the brand colour. */
@Composable
private fun ChoiceItem(label: String, selected: Boolean, onClick: () -> Unit) {
    DropdownMenuItem(
        text = { Text(label, color = if (selected) NeonText else Color.Unspecified) },
        onClick = onClick,
        // The tick and the colour, said (issue #63).
        modifier = Modifier.semantics { this.selected = selected },
        leadingIcon = {
            if (selected) {
                Icon(painterResource(R.drawable.ic_check), contentDescription = null, tint = NeonText, modifier = Modifier.size(18.dp))
            } else {
                Spacer(Modifier.size(18.dp))
            }
        },
    )
}

/** The big centre buttons: an icon on a translucent round backing. */
@Composable
private fun RoundButton(@DrawableRes icon: Int, @StringRes label: Int, size: Int, enabled: Boolean = true, onClick: () -> Unit) {
    IconButton(
        onClick = onClick,
        enabled = enabled,
        modifier = Modifier.size(size.dp).clip(CircleShape).background(Color(0x59000000)),
    ) {
        Icon(
            painterResource(icon),
            contentDescription = stringResource(label),
            tint = if (enabled) Color.White else Color(0x59FFFFFF),
            modifier = Modifier.size((size * 0.6f).dp),
        )
    }
}

@Composable
private fun ControlButton(@DrawableRes icon: Int, @StringRes label: Int, enabled: Boolean = true, size: Int = 40, touch: Int = size + 8, onClick: () -> Unit) {
    IconButton(onClick = onClick, enabled = enabled, modifier = Modifier.size(touch.dp)) {
        Icon(
            painterResource(icon),
            contentDescription = stringResource(label),
            tint = if (enabled) Color.White else Color(0x66FFFFFF),
            modifier = Modifier.size(size.dp),
        )
    }
}

@Composable
private fun BlockedNotice(player: PlayerController, state: PlayerState) {
    val blocked = state.blockedBy
    val (message, reason) = when (blocked) {
        Playability.AgeRestricted -> R.string.blocked_age to null
        Playability.BotCheck -> R.string.blocked_bot to null
        is Playability.SignInRequired -> R.string.blocked_sign_in to blocked.reason
        is Playability.Unavailable -> R.string.blocked_unavailable to blocked.reason
        else -> R.string.blocked_unavailable to null
    }
    CenterMessage(message, reason) {
        if (blocked == Playability.BotCheck) FilledTonalButton(onClick = player::retry) { Text(stringResource(R.string.player_retry)) }
        if (state.queue.hasNext) Button(onClick = player::next) { Text(stringResource(R.string.player_skip)) }
    }
}

@Composable
private fun PageNotice(player: PlayerController, modifier: Modifier) {
    Row(
        modifier.fillMaxWidth().background(Color(0xCC000000)).padding(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(stringResource(R.string.player_showing_page), color = Color.White, style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
        TextButton(onClick = player::retry) { Text(stringResource(R.string.player_back_to_player)) }
    }
}

@Composable
private fun CenterMessage(@StringRes message: Int, reason: String? = null, actions: @Composable () -> Unit) {
    Column(
        Modifier.fillMaxSize().background(Color(0xE6000000)).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(stringResource(message), color = Color.White, textAlign = TextAlign.Center)
        if (!reason.isNullOrBlank()) {
            Text(stringResource(R.string.blocked_reason, reason), color = Color(0xCCFFFFFF), style = MaterialTheme.typography.bodySmall, textAlign = TextAlign.Center)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { actions() }
    }
}

/**
 * Measures the content at [size] and scales it (centred) into the available space. Measuring
 * and scaling happen in layout, so a changing box size neither recomposes nor resizes the view.
 */
private fun Modifier.scaledToFit(size: DpSize): Modifier = layout { measurable, constraints ->
    val width = size.width.roundToPx().coerceAtLeast(1)
    val height = size.height.roundToPx().coerceAtLeast(1)
    val placeable = measurable.measure(Constraints.fixed(width, height))
    layout(constraints.maxWidth, constraints.maxHeight) {
        val scale = min(constraints.maxWidth / width.toFloat(), constraints.maxHeight / height.toFloat())
        val x = ((constraints.maxWidth - width * scale) / 2).toInt()
        val y = ((constraints.maxHeight - height * scale) / 2).toInt()
        placeable.placeWithLayer(x, y) {
            transformOrigin = TransformOrigin(0f, 0f)
            scaleX = scale
            scaleY = scale
        }
    }
}

internal fun formatTime(seconds: Double): String {
    val total = seconds.toLong().coerceAtLeast(0)
    val h = total / 3600
    val m = total % 3600 / 60
    val s = total % 60
    return if (h > 0) String.format(Locale.ROOT, "%d:%02d:%02d", h, m, s) else String.format(Locale.ROOT, "%d:%02d", m, s)
}

/** 1 → "1.0", 1.25 → "1.25" ("1,25" with German texts). */
private fun formatRate(rate: Float, locale: Locale): String =
    NumberFormat.getNumberInstance(locale).apply {
        minimumFractionDigits = 1
        maximumFractionDigits = 2
    }.format(rate)

/**
 * The seek added up so far ("−40 s", "+20 s") over the third of the video on its side, with a
 * pulse at every counted tap, so each tap is seen to count (owner's request, like YouTube's app).
 */
@Composable
private fun BoxScope.SeekPulse(shown: Boolean, seconds: Double, forward: Boolean, taps: Int) {
    val pulse = remember { Animatable(0f) }
    LaunchedEffect(taps) {
        if (taps == 0) return@LaunchedEffect
        pulse.snapTo(1f)
        pulse.animateTo(0f, tween(durationMillis = 450))
    }
    AnimatedVisibility(
        visible = shown,
        enter = fadeIn(tween(80)),
        exit = fadeOut(tween(300)),
        modifier = Modifier.align(if (forward) Alignment.CenterEnd else Alignment.CenterStart).fillMaxHeight().fillMaxWidth(1f / 3f),
    ) {
        // An arc that bulges towards the middle, as on YouTube's app.
        val shape = if (forward) RoundedCornerShape(topStartPercent = 50, bottomStartPercent = 50) else RoundedCornerShape(topEndPercent = 50, bottomEndPercent = 50)
        Box(
            Modifier.fillMaxSize()
                .clip(shape)
                .drawBehind { drawRect(Color.White.copy(alpha = 0.14f + 0.22f * pulse.value)) },
            contentAlignment = Alignment.Center,
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier.graphicsLayer {
                    val scale = 1f + 0.18f * pulse.value
                    scaleX = scale
                    scaleY = scale
                },
            ) {
                Row(Modifier.graphicsLayer { if (!forward) scaleX = -1f }) {
                    repeat(3) { i ->
                        Icon(
                            painterResource(R.drawable.ic_play),
                            contentDescription = null,
                            tint = Color.White.copy(alpha = if (i == 2 - (taps % 3)) 1f else 0.45f),
                            modifier = Modifier.size(22.dp),
                        )
                    }
                }
                val whole = abs(seconds).toLong()
                Text(
                    (if (seconds < 0) "−" else "+") + "$whole s",
                    color = Color.White,
                    fontSize = 20.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(top = 4.dp),
                )
            }
        }
    }
}
