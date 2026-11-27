package io.github.gthclde.veneer.ui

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
import androidx.compose.runtime.mutableLongStateOf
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

private val SPEEDS = listOf(0.5f, 0.75f, 1f, 1.25f, 1.5f, 1.75f, 2f)
private const val CONTROLS_HIDE_MS = 3_000L
private const val DOUBLE_TAP_SEEK_S = 10.0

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
    onCompactTap: () -> Unit = player::togglePlay,
) {
    Box(modifier.background(Color.Black).clipToBounds()) {
        AndroidView(
            // TextureView backend: the view can be scaled (a SurfaceView cannot).
            factory = { context ->
                GeckoView(context).apply { setViewBackend(GeckoView.BACKEND_TEXTURE_VIEW) }.also(player::attachView)
            },
            onRelease = player::detachView,
            modifier = if (videoSize == null) Modifier.fillMaxSize() else Modifier.scaledToFit(videoSize),
        )
        when (state.phase) {
            // Fallback: the page is shown and may need a touch (for example a consent form).
            Phase.ShowingPage -> PageNotice(player, Modifier.align(Alignment.BottomCenter))
            Phase.Blocked -> BlockedNotice(player, state)
            else -> if (!compact) Controls(player, state, fullscreen, onToggleFullscreen) else Shield(onCompactTap)
        }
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
private fun Controls(player: PlayerController, state: PlayerState, fullscreen: Boolean, onToggleFullscreen: () -> Unit) {
    var visible by remember { mutableStateOf(true) }
    var lastTouch by remember { mutableLongStateOf(0L) }
    var menuOpen by remember { mutableStateOf(false) }
    var qualityMenuOpen by remember { mutableStateOf(false) }
    // Hide after a while of no touch, but never while a menu is open.
    LaunchedEffect(visible, state.isPlaying, lastTouch, menuOpen, qualityMenuOpen) {
        if (visible && state.isPlaying && !menuOpen && !qualityMenuOpen) {
            delay(CONTROLS_HIDE_MS)
            visible = false
        }
    }
    Box(
        Modifier
            .fillMaxSize()
            .pointerInput(Unit) {
                detectTapGestures(
                    onTap = { visible = !visible; lastTouch = System.nanoTime() },
                    onDoubleTap = { offset ->
                        player.seekBy(if (offset.x < size.width / 2) -DOUBLE_TAP_SEEK_S else DOUBLE_TAP_SEEK_S)
                        lastTouch = System.nanoTime()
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
                modifier = Modifier.align(Alignment.TopCenter).padding(8.dp).background(Color(0x99000000)).padding(4.dp),
            )
        }
        if (state.adShowing) {
            Text(
                stringResource(R.string.player_ad),
                color = Color.White,
                modifier = Modifier.align(Alignment.TopStart).padding(8.dp).background(Color(0x99000000)).padding(4.dp),
            )
        }
        if (!visible) return@Box
        Box(Modifier.fillMaxSize().background(Color(0x66000000)))
        Row(
            Modifier.align(Alignment.Center),
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            ControlButton(R.drawable.ic_skip_previous, R.string.player_previous, enabled = state.queue.hasPrevious) { player.previous() }
            if (state.phase != Phase.Loading) {
                ControlButton(
                    if (state.isPlaying) R.drawable.ic_pause else R.drawable.ic_play,
                    when {
                        state.isPlaying -> R.string.player_pause
                        state.phase == Phase.Ended -> R.string.player_replay
                        else -> R.string.player_play
                    },
                    size = 56,
                ) { player.togglePlay(); lastTouch = System.nanoTime() }
            }
            ControlButton(R.drawable.ic_skip_next, R.string.player_next, enabled = state.queue.hasNext) { player.next() }
        }
        Column(Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(horizontal = 8.dp)) {
            SeekBar(player, state) { lastTouch = System.nanoTime() }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    stringResource(R.string.player_time, formatTime(state.positionSec), formatTime(state.durationSec)),
                    color = Color.White,
                    style = MaterialTheme.typography.labelMedium,
                    modifier = Modifier.weight(1f),
                )
                QualityButton(
                    player = player,
                    quality = state.quality,
                    open = qualityMenuOpen,
                    onOpenChange = { qualityMenuOpen = it; lastTouch = System.nanoTime() },
                )
                SpeedButton(
                    player = player,
                    rate = state.rate,
                    open = menuOpen,
                    onOpenChange = { menuOpen = it; lastTouch = System.nanoTime() },
                )
                ControlButton(
                    if (fullscreen) R.drawable.ic_fullscreen_exit else R.drawable.ic_fullscreen,
                    if (fullscreen) R.string.player_exit_fullscreen else R.string.player_fullscreen,
                    size = 28,
                    onClick = onToggleFullscreen,
                )
            }
        }
    }
}

@Composable
private fun SeekBar(player: PlayerController, state: PlayerState, onTouch: () -> Unit) {
    val duration = state.durationSec.toFloat()
    if (duration <= 0f) return
    val slider = remember(duration) { SliderState(0f, 0, 0f..duration) }
    val position = state.positionSec.toFloat().coerceIn(0f, duration)
    LaunchedEffect(position) {
        if (!slider.isDragging) slider.value = position
    }
    Slider(
        state = slider,
        onValueChange = { slider.value = it; onTouch() },
        onValueChangeFinished = { player.seekTo((slider.value * 1000).toLong()) },
        colors = SliderDefaults.colors(thumbColor = NeonOnMedia, activeTrackColor = NeonOnMedia, inactiveTrackColor = Color.White.copy(alpha = 0.35f)),
    )
}

@Composable
private fun SpeedButton(player: PlayerController, rate: Float, open: Boolean, onOpenChange: (Boolean) -> Unit) {
    Box {
        TextButton(onClick = { onOpenChange(true) }) {
            Text(stringResource(R.string.player_speed_value, formatRate(rate)), color = Color.White)
        }
        DropdownMenu(expanded = open, onDismissRequest = { onOpenChange(false) }) {
            SPEEDS.forEach { speed ->
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.player_speed_value, formatRate(speed))) },
                    onClick = { player.setRate(speed); onOpenChange(false) },
                )
            }
        }
    }
}

@Composable
private fun QualityButton(player: PlayerController, quality: VideoQuality?, open: Boolean, onOpenChange: (Boolean) -> Unit) {
    Box {
        TextButton(onClick = { onOpenChange(true) }) {
            Text(quality?.label ?: stringResource(R.string.player_quality_auto), color = Color.White)
        }
        DropdownMenu(expanded = open, onDismissRequest = { onOpenChange(false) }) {
            DropdownMenuItem(
                text = { Text(stringResource(R.string.player_quality_auto)) },
                onClick = { player.setQuality(null); onOpenChange(false) },
            )
            VideoQuality.menu.forEach { option ->
                DropdownMenuItem(text = { Text(option.label) }, onClick = { player.setQuality(option); onOpenChange(false) })
            }
        }
    }
}

@Composable
private fun ControlButton(@DrawableRes icon: Int, @StringRes label: Int, enabled: Boolean = true, size: Int = 40, onClick: () -> Unit) {
    IconButton(onClick = onClick, enabled = enabled, modifier = Modifier.size((size + 8).dp)) {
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

/** 1 → "1.0", 1.25 → "1.25", with the user's decimal separator. */
private fun formatRate(rate: Float): String =
    NumberFormat.getNumberInstance().apply {
        minimumFractionDigits = 1
        maximumFractionDigits = 2
    }.format(rate)
