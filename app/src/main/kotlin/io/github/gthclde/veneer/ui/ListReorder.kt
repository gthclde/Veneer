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

    fun start(keys: List<K>, key: K) {
        order = keys
        dragging = key
        offset = 0f
    }

    fun dragBy(by: Float) {
        val key = dragging ?: return
        val moved = DragOrder(order, offset).moved(key, by) { heights[it]?.toFloat() ?: 0f }
        order = moved.order
        offset = moved.offset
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
                    val used = listState.scrollBy(delta)
                    if (used != 0f) dragBy(used)
                }
            }
            withFrameNanos { }
        }
    }

    private companion object {
        const val AUTO_SCROLL_STEP_PX = 14f
    }
}
