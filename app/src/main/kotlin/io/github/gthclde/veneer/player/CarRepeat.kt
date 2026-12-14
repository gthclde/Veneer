package io.github.gthclde.veneer.player

/**
 * A car set repeat by itself (owner's log, 2026-12-14): on connecting, the car's Bluetooth sent
 * its own repeat setting ("repeat mode 2 from com.android.bluetooth"), and Veneer's repeat was
 * on afterwards. What the car set is undone when the Bluetooth audio goes away (owner's wish):
 * repeat goes back to what it was before. A choice made in the app, or by any other control
 * since, is kept.
 */
class CarRepeat {
    /** Repeat as it was before Bluetooth changed it; null when Bluetooth did not. */
    var before: RepeatMode? = null
        private set

    /** Repeat is set to [target] from the system's side, by [sender], while it is [current]. */
    fun setBySystem(sender: String, current: RepeatMode, target: RepeatMode) {
        before = when {
            sender != BLUETOOTH -> null
            before != null -> before
            target != current -> current
            else -> null
        }
    }

    /** Set in the app: the user's own choice, nothing to undo. */
    fun setInApp() {
        before = null
    }

    /** The Bluetooth audio went away: the mode to go back to, or null to leave it. */
    fun bluetoothGone(): RepeatMode? = before.also { before = null }

    companion object {
        const val BLUETOOTH = "com.android.bluetooth"
    }
}
