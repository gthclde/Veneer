package io.github.gthclde.veneer.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.ScrollableState
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.flow.collectLatest

/**
 * Shows that a list in a dialog goes on: it fades out at the end where there is more, and a
 * scroll bar stands beside it, in the dialog's margin, for as long as not everything fits.
 * Nothing is drawn when all of it fits. Goes before `verticalScroll` in a chain.
 */
@Composable
fun Modifier.scrollHints(state: ScrollableState): Modifier {
    val barColor = MaterialTheme.colorScheme.onSurfaceVariant
    return drawWithContent {
        drawContent()
        val indicator = state.scrollIndicatorState ?: return@drawWithContent
        val thumb = scrollThumb(indicator.scrollOffset, indicator.contentSize, indicator.viewportSize, BAR_MIN_LENGTH.toPx()) ?: return@drawWithContent
        val width = BAR_WIDTH.toPx()
        drawRoundRect(
            barColor,
            topLeft = Offset(size.width + BAR_GAP.toPx(), thumb.top),
            size = Size(width, thumb.length),
            cornerRadius = CornerRadius(width / 2),
        )
    }.graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }.drawWithContent {
        drawContent()
        val indicator = state.scrollIndicatorState ?: return@drawWithContent
        val range = FADE.toPx()
        val above = (indicator.scrollOffset / range).coerceIn(0f, 1f)
        val below = ((indicator.contentSize - indicator.viewportSize - indicator.scrollOffset) / range).coerceIn(0f, 1f)
        if (above > 0f) {
            drawRect(
                Brush.verticalGradient(listOf(Color.Black.copy(alpha = 1f - above), Color.Black), startY = 0f, endY = range),
                size = size.copy(height = range),
                blendMode = BlendMode.DstIn,
            )
        }
        if (below > 0f) {
            drawRect(
                Brush.verticalGradient(listOf(Color.Black, Color.Black.copy(alpha = 1f - below)), startY = size.height - range, endY = size.height),
                topLeft = Offset(0f, size.height - range),
                size = size.copy(height = range),
                blendMode = BlendMode.DstIn,
            )
        }
    }
}

internal data class ScrollThumb(val top: Float, val length: Float)

/** Where the scroll bar's thumb is, in pixels; null when everything fits (or nothing is measured yet). */
internal fun scrollThumb(offset: Int, content: Int, viewport: Int, minLength: Float): ScrollThumb? {
    if (viewport <= 0 || content <= viewport) return null
    val length = (viewport.toFloat() * viewport / content).coerceAtLeast(minLength).coerceAtMost(viewport.toFloat())
    val travelled = (offset.toFloat() / (content - viewport)).coerceIn(0f, 1f)
    return ScrollThumb(top = (viewport - length) * travelled, length = length)
}

private val FADE = 48.dp
private val BAR_WIDTH = 4.dp
private val BAR_GAP = 8.dp
private val BAR_MIN_LENGTH = 32.dp

/**
 * Fades a row that scrolls sideways out at the edges where more is to come, instead of cutting
 * a word in half (issue #51).
 */
fun Modifier.fadingEdges(moreBefore: Boolean, moreAfter: Boolean): Modifier =
    if (!moreBefore && !moreAfter) {
        this
    } else {
        graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }.drawWithContent {
            drawContent()
            val edge = 32.dp.toPx()
            if (moreBefore) {
                drawRect(Brush.horizontalGradient(listOf(Color.Transparent, Color.Black), startX = 0f, endX = edge), blendMode = BlendMode.DstIn)
            }
            if (moreAfter) {
                drawRect(Brush.horizontalGradient(listOf(Color.Black, Color.Transparent), startX = size.width - edge, endX = size.width), blendMode = BlendMode.DstIn)
            }
        }
    }

/**
 * Fades the top of a list out while there is more above it, so a row that is partly out of
 * sight looks like it. By position: nothing at the very top, more the further the list is
 * moved up, full after [TOP_FADE] of travel, and back the same way.
 *
 * With [animateJumps] a change that did not come from a finger takes 0.6 s instead of
 * happening at once: a refresh that puts new videos above the one that was first.
 */
@Composable
fun Modifier.fadingTop(state: LazyListState, animateJumps: Boolean = false): Modifier {
    val range = with(LocalDensity.current) { TOP_FADE.toPx() }
    val byPosition = { if (state.firstVisibleItemIndex > 0) 1f else (state.firstVisibleItemScrollOffset / range).coerceIn(0f, 1f) }
    val shown = remember(state) { Animatable(byPosition()) }
    if (animateJumps) {
        LaunchedEffect(state) {
            snapshotFlow { byPosition() to state.isScrollInProgress }.collectLatest { (target, scrolling) ->
                if (scrolling) shown.snapTo(target) else shown.animateTo(target, tween(TOP_FADE_MS))
            }
        }
    }
    return graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }.drawWithContent {
        drawContent()
        val fade = if (animateJumps && !state.isScrollInProgress) shown.value else byPosition()
        if (fade > 0f) {
            drawRect(
                Brush.verticalGradient(listOf(Color.Black.copy(alpha = 1f - fade), Color.Black), startY = 0f, endY = range),
                size = size.copy(height = range),
                blendMode = BlendMode.DstIn,
            )
        }
    }
}

private val TOP_FADE = 48.dp
private const val TOP_FADE_MS = 600
