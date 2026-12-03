package io.github.gthclde.veneer.feed

/**
 * When something was last looked at, per id (a channel's Live tab): to look again only after
 * an interval. [load] and [save] keep the times (epoch ms) in the app's settings.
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

    /** Makes [id] due at once (a channel subscribed again). */
    @Synchronized
    fun forget(id: String) {
        if (checkedAt.remove(id) != null) save(checkedAt.toMap())
    }

    companion object {
        fun inMemory() = CheckTimes(load = { emptyMap() }, save = {})
    }
}
