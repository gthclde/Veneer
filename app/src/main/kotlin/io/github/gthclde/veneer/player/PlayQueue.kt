package io.github.gthclde.veneer.player

import kotlin.random.Random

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
 *
 * Shuffled (issue #77), [items] is the order things play in and [unshuffled] the order they
 * were added in, kept up to date by every change, so shuffle off can bring that order back.
 */
data class PlayQueue(
    val items: List<QueueItem> = emptyList(),
    val currentIndex: Int = -1,
    val unshuffled: List<QueueItem>? = null,
) {
    val current: QueueItem? get() = items.getOrNull(currentIndex)
    val hasNext: Boolean get() = currentIndex + 1 < items.size
    val hasPrevious: Boolean get() = currentIndex > 0
    val isEmpty: Boolean get() = items.isEmpty()
    val shuffled: Boolean get() = unshuffled != null

    /**
     * Replaces the queue, starting at [startIndex]. Shuffled, that video comes first and the
     * others follow in random order.
     */
    fun replaced(newItems: List<QueueItem>, startIndex: Int = 0, shuffle: Boolean = false, random: Random = Random): PlayQueue {
        if (newItems.isEmpty()) return PlayQueue()
        val start = startIndex.coerceIn(newItems.indices)
        if (!shuffle) return PlayQueue(newItems, start)
        val rest = newItems.filterIndexed { i, _ -> i != start }.shuffled(random)
        return PlayQueue(listOf(newItems[start]) + rest, 0, newItems)
    }

    /** Shuffle on: what comes after the current video plays in random order; the rest stays. */
    fun shuffledOn(random: Random = Random): PlayQueue {
        if (shuffled || isEmpty) return this
        val at = currentIndex + 1
        return PlayQueue(items.take(at) + items.drop(at).shuffled(random), currentIndex, items)
    }

    /** Shuffle off: the order the videos were added in, from the current one on. */
    fun shuffledOff(): PlayQueue {
        val order = unshuffled ?: return this
        return PlayQueue(order, order.indexOfFirst { it.uid == current?.uid }.coerceAtLeast(0))
    }

    /** Inserts right after the current item ("play next"); into an empty queue it becomes current. */
    fun withNext(added: List<QueueItem>): PlayQueue {
        if (added.isEmpty()) return this
        if (isEmpty) return PlayQueue(added, 0)
        val at = currentIndex + 1
        val order = unshuffled?.let { list ->
            val after = list.indexOfFirst { it.uid == current?.uid } + 1
            list.take(after) + added + list.drop(after)
        }
        return copy(items = items.take(at) + added + items.drop(at), unshuffled = order)
    }

    /** Appends at the end; into an empty queue the first added item becomes current. */
    fun withAppended(added: List<QueueItem>): PlayQueue {
        if (added.isEmpty()) return this
        if (isEmpty) return PlayQueue(added, 0)
        return copy(items = items + added, unshuffled = unshuffled?.plus(added))
    }

    /** Back to the first entry (repeat all, after the last one ended). */
    fun restarted(): PlayQueue = if (isEmpty) this else copy(currentIndex = 0)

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
        return PlayQueue(remaining, newCurrent, unshuffled?.filter { it.uid != uid })
    }

    /** Replaces one entry (for example once the page has told its title and duration). */
    /**
     * The current video set to start at [seconds], or, without a position, where the watch
     * history left it: for a queue that is put back after it was cleared.
     */
    fun resumingAt(seconds: Long?): PlayQueue {
        val uid = current?.uid ?: return this
        return updated(uid) { it.copy(startSeconds = seconds, resume = seconds == null) }
    }

    fun updated(uid: Long, transform: (QueueItem) -> QueueItem): PlayQueue {
        val change = { item: QueueItem -> if (item.uid == uid) transform(item).copy(uid = uid) else item }
        return copy(items = items.map(change), unshuffled = unshuffled?.map(change))
    }

    /**
     * Moves the entry at [from] to [to]; the current entry stays current. Shuffled, only the
     * playing order changes: shuffle off still brings back the order they were added in.
     */
    fun moved(from: Int, to: Int): PlayQueue {
        if (from !in items.indices || to !in items.indices || from == to) return this
        val currentUid = current?.uid
        val list = items.toMutableList().apply { add(to, removeAt(from)) }
        return copy(items = list, currentIndex = list.indexOfFirst { it.uid == currentUid })
    }
}
