package io.github.gthclde.veneer.ui

/**
 * An entry being dragged along a row or a list (the start page's tabs, a playlist): the
 * [order] so far and how far the entry is from its place in that order, in pixels, along the
 * row or down the list.
 */
internal data class DragOrder<T>(val order: List<T>, val offset: Float) {
    /**
     * Drags [item] on by [by] pixels. Once it has passed the middle of a neighbour, the two
     * swap places and the offset is counted from the new place. At the ends it does not leave
     * the row or list. [width] is each entry's size along the drag (a tab's width, a row's
     * height).
     */
    fun moved(item: T, by: Float, width: (T) -> Float): DragOrder<T> = movedWithRest(item, by, width).first

    /**
     * As [moved], and how much of [by] was left over because the entry is already first or
     * last (negative: wanted further up or back). A finger that went on past the end stays
     * that far from the entry.
     */
    fun movedWithRest(item: T, by: Float, width: (T) -> Float): Pair<DragOrder<T>, Float> {
        var order = order
        var offset = offset + by
        while (true) {
            val at = order.indexOf(item)
            if (at < 0) return this to 0f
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
                else -> {
                    val kept = offset.coerceIn(if (previous == null) 0f else -Float.MAX_VALUE, if (next == null) 0f else Float.MAX_VALUE)
                    return DragOrder(order, kept) to offset - kept
                }
            }
        }
    }

    private fun List<T>.swapped(a: Int, b: Int): List<T> = toMutableList().also { it[a] = this[b]; it[b] = this[a] }
}
