package io.github.gthclde.veneer.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import kotlin.math.abs
import androidx.compose.animation.core.animate
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import io.github.gthclde.veneer.R
import kotlin.math.roundToInt

/**
 * Swipe left: hide from the feed ("not interested"); swipe right: mark as watched (owner's
 * choice, issue #15). On a hidden or watched row the same swipe undoes it. The action runs
 * once, when the finger lets go past a third of the width; the row then slides back and the
 * feed drops it if its filters now leave it out. Channel pages use the same swipes and keep
 * hidden videos, dimmed (issue #93). (Material's SwipeToDismissBox fired again by
 * itself on rows that appeared with "Show hidden videos", so the toggle looped.)
 */
@Composable
fun SwipeableRow(
    hidden: Boolean,
    watched: Boolean,
    onSwipeHide: () -> Unit,
    onSwipeWatched: () -> Unit,
    modifier: Modifier,
    content: @Composable () -> Unit,
) {
    var width by remember { mutableIntStateOf(0) }
    var drag by remember { mutableFloatStateOf(0f) }
    val draggable = rememberDraggableState { delta -> drag += delta }
    // Past a third of the width, letting go carries the swipe out: a tick and a stronger
    // colour say so (issue #66: nothing showed where that point is).
    val past by remember { derivedStateOf { width > 0 && abs(drag) > width / 3f } }
    val haptics = LocalHapticFeedback.current
    var held by remember { mutableStateOf(false) }
    LaunchedEffect(past) { if (past && held) haptics.performHapticFeedback(HapticFeedbackType.GestureThresholdActivate) }
    Box(modifier.onSizeChanged { width = it.width }.clipToBounds()) {
        if (drag != 0f) {
            val toEnd = drag > 0
            val label = if (toEnd) {
                stringResource(if (watched) R.string.video_mark_unwatched else R.string.swipe_watched)
            } else {
                stringResource(if (hidden) R.string.video_unhide else R.string.swipe_hide)
            }
            Box(
                Modifier.matchParentSize()
                    .background(
                        when {
                            toEnd && past -> Neon
                            toEnd -> MaterialTheme.colorScheme.secondaryContainer
                            past -> MaterialTheme.colorScheme.inverseSurface
                            else -> MaterialTheme.colorScheme.surfaceContainerHighest
                        },
                    )
                    .padding(horizontal = 24.dp),
                contentAlignment = if (toEnd) Alignment.CenterStart else Alignment.CenterEnd,
            ) {
                Text(
                    label,
                    style = MaterialTheme.typography.labelLarge,
                    color = when {
                        toEnd && past -> Color.Black
                        toEnd -> NeonText
                        past -> MaterialTheme.colorScheme.inverseOnSurface
                        else -> MaterialTheme.colorScheme.onSurface
                    },
                )
            }
        }
        Box(
            Modifier
                .offset { IntOffset(drag.roundToInt(), 0) }
                .draggable(
                    state = draggable,
                    orientation = Orientation.Horizontal,
                    onDragStarted = { held = true },
                    onDragStopped = {
                        held = false
                        val threshold = width / 3f
                        when {
                            drag > threshold -> onSwipeWatched()
                            drag < -threshold -> onSwipeHide()
                        }
                        animate(drag, 0f) { value, _ -> drag = value }
                    },
                ),
        ) { content() }
    }
}
