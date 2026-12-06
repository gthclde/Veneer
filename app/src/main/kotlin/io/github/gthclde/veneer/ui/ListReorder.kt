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

    /** How far the finger is past where the row stopped at the list's edge. */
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
        shift(key, allowed - offset)
    }

    private fun shift(key: K, by: Float) {
        val moved = DragOrder(order, offset).moved(key, by) { heights[it]?.toFloat() ?: 0f }
        if (moved.order != order) {
            // The LazyColumn keeps its first visible row in place by key: when that row is the
            // dragged one, the list would jump along with it and push it out of sight. Kept by
            // position instead, the rows move and the list stays.
            listState.requestScrollToItem(listState.firstVisibleItemIndex, listState.firstVisibleItemScrollOffset)
        }
        order = moved.order
        offset = moved.offset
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

    /** Runs while a drag is on (launch it keyed on [dragging]): scrolls near the edges. */
    suspend fun autoScroll() {
        val key = dragging ?: return
        while (dragging == key) {
            val info = listState.layoutInfo
            val item = info.visibleItemsInfo.firstOrNull { it.key == key }
            if (item != null) {
                val top = item.offset + offset
                val delta = when {
                    top < info.viewportStartOffset + edgePx && listState.canScrollBackward -> -AUTO_SCROLL_STEP_PX
                    top + item.size > info.viewportEndOffset - edgePx && listState.canScrollForward -> AUTO_SCROLL_STEP_PX
                    else -> 0f
                }
                if (delta != 0f) {
                    // The row keeps its place on screen while the list moves under it.
                    val used = listState.scrollBy(delta)
                    if (used != 0f) shift(key, used)
                }
            }
            withFrameNanos { }
        }
    }

    private companion object {
        const val AUTO_SCROLL_STEP_PX = 14f
    }
}
