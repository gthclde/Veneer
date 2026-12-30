package io.github.gthclde.veneer.feed

/**
 * When something was last looked at, per id, to look again only after an interval: a channel's
 * Live tab, and its automatic lists (`UULF…` videos, `UUSH…` Shorts) that YouTube answered with
 * 404. [load] and [save] keep the times (epoch ms) in the app's settings.
 */
class CheckTimes(
    private val load: () -> Map<String, Long>,
    private val save: (Map<String, Long>) -> Unit,
) {
    private val checkedAt: MutableMap<String, Long> by lazy { load().toMutableMap() }

    /** Whether [id] was never looked at, or not within [intervalMs] before [now]. */
    @Synchronized
    fun due(id: String, now: Long, intervalMs: Long): Boolean = now - (checkedAt[id] ?: return true) >= intervalMs

    @Synchronized
    fun checked(id: String, now: Long) {
        checkedAt[id] = now
        save(checkedAt.toMap())
    }

    /** Makes [id] due at once (a channel subscribed again, a list that exists after all). */
    @Synchronized
    fun forget(id: String) {
        if (checkedAt.remove(id) != null) save(checkedAt.toMap())
    }

    companion object {
        /** "id=millis;id=millis", as kept in the settings. */
        fun encode(map: Map<String, Long>): String = map.entries.joinToString(";") { "${it.key}=${it.value}" }

        fun decode(text: String?): Map<String, Long> = text.orEmpty().split(';').mapNotNull { part ->
            val (id, time) = part.split('=').takeIf { it.size == 2 } ?: return@mapNotNull null
            time.toLongOrNull()?.let { id to it }
        }.toMap()

        /** Kept in memory only (tests). */
        fun inMemory() = CheckTimes(load = { emptyMap() }, save = {})
    }
}
