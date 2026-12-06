package io.github.gthclde.veneer.ui

import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos

/**
 * Drag to reorder rows of a LazyColumn: the dragged row follows the finger, the others make
 * room ([DragOrder]), and near the list's top or bottom edge it scrolls by itself. While a
 * drag runs, show the rows in [order]; at the end, [end] says where the row went.
 *
 * The row stays inside the list even when the finger goes on past its edge (over the video
 * above the player page's list): a row dragged out of sight is dropped by the LazyColumn,
 * which ended the drag (owner's test of #77). So it waits at the edge, the list scrolls on,
 * and only lifting the finger drops it.
 */
@Stable
internal class ListReorder<K : Any>(private val listState: LazyListState, private val edgePx: Float) {
    var order by mutableStateOf(emptyList<K>())
        private set
    var dragging by mutableStateOf<K?>(null)
        private set
    var offset by mutableFloatStateOf(0f)
        private set

    /** Each row's height, recorded by the rows (onSizeChanged). */
    val heights = mutableMapOf<K, Int>()

    /**
     * How far the finger is from the row because the row stopped: at the list's edge, or
     * before the first / after the last entry. The finger has to come back that far before
     * the row follows it again (owner: past the queue's start, the row and the finger drifted
     * apart and stayed apart).
     */
    private var beyondEdge = 0f

    fun start(keys: List<K>, key: K) {
        order = keys
        dragging = key
        offset = 0f
        beyondEdge = 0f
    }

    /** The finger moved by [by]; past the list's edge, the row stays at the edge. */
    fun dragBy(by: Float) {
        val key = dragging ?: return
        val wanted = offset + beyondEdge + by
        val allowed = limits(key)?.let { wanted.coerceIn(it) } ?: wanted
        beyondEdge = wanted - allowed
        beyondEdge += shift(key, allowed - offset)
    }

    /** Moves the row by [by]; returns what was left over at the first or last entry. */
    private fun shift(key: K, by: Float): Float {
        // A row not laid out yet (fast scrolling) counts as high as the dragged one: the list's
        // rows are alike, and a height of 0 would stop the dragged row there and lose it.
        val (moved, rest) = DragOrder(order, offset).movedWithRest(key, by) { (heights[it] ?: heights[key])?.toFloat() ?: 0f }
        if (moved.order != order) {
            // The LazyColumn keeps its first visible row in place by key: when that row is the
            // dragged one, the list would jump along with it and push it out of sight. Kept by
            // position instead, the rows move and the list stays.
            listState.requestScrollToItem(listState.firstVisibleItemIndex, listState.firstVisibleItemScrollOffset)
        }
        order = moved.order
        offset = moved.offset
        return rest
    }

    /** The offsets at which the dragged row is still wholly inside the list's viewport. */
    private fun limits(key: K): ClosedFloatingPointRange<Float>? {
        val info = listState.layoutInfo
        val item = info.visibleItemsInfo.firstOrNull { it.key == key } ?: return null
        val min = (info.viewportStartOffset - item.offset).toFloat()
        val max = (info.viewportEndOffset - item.size - item.offset).toFloat()
        return if (min <= max) min..max else null
    }

    /** Ends the drag: the dragged key and its index in [order], or null if none ran. */
    fun end(): Pair<K, Int>? {
        val key = dragging ?: return null
        val to = order.indexOf(key)
        dragging = null
        offset = 0f
        return if (to < 0) null else key to to
    }

    /**
     * Runs while a drag is on (launch it keyed on [dragging]): scrolls near the edges. Slow at
     * first, for placing a row precisely; faster the deeper the finger is in the edge zone (at
     * the top, past the list onto the video), and faster the longer it stays there, as Android's
     * own list drag does (owner: a queue of 1,000 took forever). The bottom zone ends at the
     * screen's edge, so there the time does most of it.
     */
    suspend fun autoScroll() {
        val key = dragging ?: return
        var lastFrame = withFrameNanos { it }
        var inZoneSince = -1L
        while (dragging == key) {
            val frame = withFrameNanos { it }
            val frameMs = ((frame - lastFrame) / 1_000_000f).coerceIn(0f, MAX_FRAME_MS)
            lastFrame = frame
            val info = listState.layoutInfo
            val item = info.visibleItemsInfo.firstOrNull { it.key == key }
            // How far into the zone the finger is, in zone heights; negative upwards.
            val depth = if (item == null) 0f else {
                val top = item.offset + offset + beyondEdge
                val intoTop = (info.viewportStartOffset + edgePx - top) / edgePx
                val intoBottom = (top + item.size - (info.viewportEndOffset - edgePx)) / edgePx
                when {
                    intoTop > 0f && listState.canScrollBackward -> -intoTop
                    intoBottom > 0f && listState.canScrollForward -> intoBottom
                    else -> 0f
                }
            }
            if (depth == 0f) {
                inZoneSince = -1L
                continue
            }
            if (inZoneSince < 0) inZoneSince = frame
            val heldMs = (frame - inZoneSince) / 1_000_000f
            val delta = Math.signum(depth) * scrollSpeed(kotlin.math.abs(depth), heldMs) * frameMs
            // The row keeps its place on screen while the list moves under it.
            val used = listState.scrollBy(delta)
            // At the first or last entry the row goes with the list, away from the finger.
            if (used != 0f) beyondEdge += shift(key, used)
        }
    }

    internal companion object {
        /** The slowest speed, at the zone's inner end: about 7 px per frame at 60 Hz. */
        private const val BASE_PX_PER_MS = 0.42f
        private const val MAX_DEPTH = 3f
        private const val SPEED_UP_AFTER_MS = 800f
        private const val SPEED_UP_OVER_MS = 4_000f
        private const val MAX_TIME_FACTOR = 20f
        private const val MAX_FRAME_MS = 50f

        /**
         * Scroll speed in px per ms: [depth] zone heights into the edge zone (1 at the list's
         * edge, more past it), after [heldMs] in the zone. 1× to 4× by depth, then up to 20×
         * more from 0.8 s to 4.8 s. At the list's edge it starts as fast as before (0.84 px/ms).
         */
        fun scrollSpeed(depth: Float, heldMs: Float): Float {
            val byDepth = 1f + depth.coerceIn(0f, MAX_DEPTH)
            val ramp = ((heldMs - SPEED_UP_AFTER_MS) / SPEED_UP_OVER_MS).coerceIn(0f, 1f)
            val byTime = 1f + (MAX_TIME_FACTOR - 1f) * ramp
            return BASE_PX_PER_MS * byDepth * byTime
        }
    }
}
