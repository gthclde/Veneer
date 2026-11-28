package io.github.gthclde.veneer.ui

/**
 * A tab being dragged along the tab row: the [order] so far and how far the tab is from its
 * place in that order, in pixels.
 */
internal data class TabDrag<T>(val order: List<T>, val offset: Float) {
    /**
     * Drags [item] on by [by] pixels. Once it has passed the middle of a neighbour, the two
     * swap places and the offset is counted from the new place. At the ends of the row the tab
     * does not leave the row.
     */
    fun moved(item: T, by: Float, width: (T) -> Float): TabDrag<T> {
        var order = order
        var offset = offset + by
        while (true) {
            val at = order.indexOf(item)
            if (at < 0) return this
            val next = order.getOrNull(at + 1)
            val previous = order.getOrNull(at - 1)
            when {
                next != null && width(next) > 0 && offset > width(next) / 2 -> {
                    order = order.swapped(at, at + 1)
                    offset -= width(next)
                }
                previous != null && width(previous) > 0 && offset < -width(previous) / 2 -> {
                    order = order.swapped(at, at - 1)
                    offset += width(previous)
                }
                else -> return TabDrag(order, offset.coerceIn(if (previous == null) 0f else -Float.MAX_VALUE, if (next == null) 0f else Float.MAX_VALUE))
            }
        }
    }

    private fun List<T>.swapped(a: Int, b: Int): List<T> = toMutableList().also { it[a] = this[b]; it[b] = this[a] }
}
