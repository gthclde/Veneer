package io.github.gthclde.veneer.player

/**
 * Whether any of the app's screens is in sight, counted over all of them: one screen's "stopped"
 * says nothing about the others. Owner's report: after an update, the first start played audio
 * only with no picture; the log shows a "stopped" right after the start and no "started" after
 * it while the app was in use, as when an older screen stops after a newer one has started. A
 * single flag set by each screen then said "in the background" for the visible one.
 * [onChange] runs when the answer changes.
 */
class ScreenVisibility(private val onChange: (visible: Boolean) -> Unit) {
    private val started = LinkedHashSet<Int>()

    val visible: Boolean get() = started.isNotEmpty()

    /** Returns how many screens are in sight now. */
    fun started(screen: Int): Int {
        val before = visible
        started += screen
        if (!before) onChange(true)
        return started.size
    }

    /** Returns how many screens are in sight now. */
    fun stopped(screen: Int): Int {
        if (started.remove(screen) && started.isEmpty()) onChange(false)
        return started.size
    }
}
