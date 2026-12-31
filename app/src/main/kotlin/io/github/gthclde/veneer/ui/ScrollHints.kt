package io.github.gthclde.veneer.ui

import androidx.compose.foundation.gestures.ScrollableState
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.unit.dp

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
