package io.github.gthclde.veneer.feed

import java.util.concurrent.TimeUnit

/**
 * A channel's automatic lists (`UULF…` videos, `UUSH…` Shorts) that YouTube answered with
 * 404: a channel without Shorts, or without long videos. They are not asked for again for
 * [recheckAfterMs], so a refresh does not spend a request on each of them every time (fewer
 * requests, fewer bot checks). A list that comes back later is found at the next check.
 * [load] and [save] keep the list ids with the time they were found missing.
 */
class MissingLists(
    private val load: () -> Map<String, Long>,
    private val save: (Map<String, Long>) -> Unit,
    private val recheckAfterMs: Long = TimeUnit.DAYS.toMillis(7),
) {
    private val missingSince: MutableMap<String, Long> by lazy { load().toMutableMap() }

    /** Whether [listId] was missing recently enough that it is not asked for now. */
    @Synchronized
    fun skip(listId: String, now: Long): Boolean {
        val since = missingSince[listId] ?: return false
        return now - since < recheckAfterMs
    }

    @Synchronized
    fun missing(listId: String, now: Long) {
        missingSince[listId] = now
        save(missingSince.toMap())
    }

    @Synchronized
    fun found(listId: String) {
        if (missingSince.remove(listId) != null) save(missingSince.toMap())
    }

    companion object {
        /** "id=millis;id=millis", as kept in the settings. */
        fun encode(map: Map<String, Long>): String = map.entries.joinToString(";") { "${it.key}=${it.value}" }

        fun decode(text: String?): Map<String, Long> = text.orEmpty().split(';').mapNotNull { part ->
            val (id, time) = part.split('=').takeIf { it.size == 2 } ?: return@mapNotNull null
            time.toLongOrNull()?.let { id to it }
        }.toMap()

        /** Kept in memory only (tests). */
        fun inMemory() = MissingLists(load = { emptyMap() }, save = {})
    }
}
