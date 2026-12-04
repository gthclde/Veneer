package io.github.gthclde.veneer.player

/**
 * Playback paused by something else (issue #21): another app took the sound for a moment
 * (a call, a notification, voice typing, navigation), took it for good, or the headphones
 * were unplugged. When the same video goes on, it goes on a little earlier, so the word cut
 * off is heard again. The user's own pause, a seek or another video forgets it.
 */
class Interruption(private val rewindSeconds: Double = REWIND_SECONDS) {
    private var uid: Long? = null

    /** The video with queue entry [itemUid] was paused by an interruption. */
    fun paused(itemUid: Long) {
        uid = itemUid
    }

    /** Forgets a pending rewind (the user paused or seeked, another video started). */
    fun clear() {
        uid = null
    }

    /**
     * Playback goes on: how far to go back first, in seconds (0 for none). Not for a live
     * stream at its live edge, which has nothing missed to go back to. Forgets it either way.
     */
    fun resume(itemUid: Long?, liveAtHead: Boolean): Double {
        val pending = uid
        uid = null
        if (pending == null || pending != itemUid || liveAtHead) return 0.0
        return rewindSeconds
    }

    companion object {
        const val REWIND_SECONDS = 2.0
    }
}
