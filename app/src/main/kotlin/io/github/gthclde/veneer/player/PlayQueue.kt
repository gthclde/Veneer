package io.github.gthclde.veneer.player

/** One entry in the queue. [uid] tells apart two entries of the same video. */
data class QueueItem(
    val uid: Long,
    val videoId: String,
    val title: String,
    val channelName: String? = null,
    val durationSeconds: Long? = null,
    /** Start here instead of the resume position (a shared link with a time). */
    val startSeconds: Long? = null,
    /**
     * Continue from the saved position. Only for a video the user opened directly (Play, a
     * shared link); entries reached through the queue start from the beginning.
     */
    val resume: Boolean = false,
)

/**
 * The app-owned play queue (brainstorm Q6). Immutable: every operation returns a new queue,
 * which makes it easy to keep in a StateFlow and to test. [currentIndex] is -1 when empty.
 */
data class PlayQueue(
    val items: List<QueueItem> = emptyList(),
    val currentIndex: Int = -1,
) {
    val current: QueueItem? get() = items.getOrNull(currentIndex)
    val hasNext: Boolean get() = currentIndex + 1 < items.size
    val hasPrevious: Boolean get() = currentIndex > 0
    val isEmpty: Boolean get() = items.isEmpty()

    /** Replaces the queue, starting at [startIndex]. */
    fun replaced(newItems: List<QueueItem>, startIndex: Int = 0): PlayQueue =
        if (newItems.isEmpty()) PlayQueue() else PlayQueue(newItems, startIndex.coerceIn(newItems.indices))

    /** Inserts right after the current item ("play next"); into an empty queue it becomes current. */
    fun withNext(added: List<QueueItem>): PlayQueue {
        if (added.isEmpty()) return this
        if (isEmpty) return PlayQueue(added, 0)
        val at = currentIndex + 1
        return copy(items = items.take(at) + added + items.drop(at))
    }

    /** Appends at the end; into an empty queue the first added item becomes current. */
    fun withAppended(added: List<QueueItem>): PlayQueue {
        if (added.isEmpty()) return this
        return PlayQueue(items + added, if (isEmpty) 0 else currentIndex)
    }

    fun next(): PlayQueue = if (hasNext) copy(currentIndex = currentIndex + 1) else this

    fun previous(): PlayQueue = if (hasPrevious) copy(currentIndex = currentIndex - 1) else this

    fun skippedTo(uid: Long): PlayQueue {
        val index = items.indexOfFirst { it.uid == uid }
        return if (index < 0) this else copy(currentIndex = index)
    }

    /**
     * Removes an entry. Removing the current one makes the following entry current (or the
     * new last one when it was last); the caller then loads it.
     */
    fun removed(uid: Long): PlayQueue {
        val index = items.indexOfFirst { it.uid == uid }
        if (index < 0) return this
        val remaining = items.filterIndexed { i, _ -> i != index }
        if (remaining.isEmpty()) return PlayQueue()
        val newCurrent = when {
            index < currentIndex -> currentIndex - 1
            index == currentIndex -> currentIndex.coerceAtMost(remaining.lastIndex)
            else -> currentIndex
        }
        return PlayQueue(remaining, newCurrent)
    }

    /** Replaces one entry (for example once the page has told its title and duration). */
    fun updated(uid: Long, transform: (QueueItem) -> QueueItem): PlayQueue =
        copy(items = items.map { if (it.uid == uid) transform(it).copy(uid = uid) else it })

    /** Moves the entry at [from] to [to]; the current entry stays current. */
    fun moved(from: Int, to: Int): PlayQueue {
        if (from !in items.indices || to !in items.indices || from == to) return this
        val currentUid = current?.uid
        val list = items.toMutableList().apply { add(to, removeAt(from)) }
        return PlayQueue(list, list.indexOfFirst { it.uid == currentUid })
    }
}
