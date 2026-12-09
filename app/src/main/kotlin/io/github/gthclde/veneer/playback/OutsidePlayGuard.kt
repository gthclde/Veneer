package io.github.gthclde.veneer.playback

/**
 * Keeps a video the user paused from being started by somebody else's "play".
 *
 * Voice typing (and a call, and navigation speaking) takes the sound for a moment. A car
 * stereo or headset tells the phone "pause" when that begins and "play" when it is over,
 * whether or not anything was playing: in the owner's log (2026-12-09) a video paused by hand
 * started three times, each a moment after voice typing ended (0.1 s, 3.9 s and 3.8 s).
 *
 * So a "play" from outside the app is not followed while such an interruption lasts, and for
 * [quietMs] after it, if the video was paused before it began. A video the interruption
 * itself paused goes on as before, and so does a tap in the app or on the notification.
 */
class OutsidePlayGuard(private val quietMs: Long = QUIET_MS) {
    private var interrupted = false
    private var pausedBefore = false
    private var quietUntil = Long.MIN_VALUE

    /** The sound was taken for a moment; [resumeLater] when that is what paused the video. */
    fun interruptionStarted(resumeLater: Boolean) {
        interrupted = true
        pausedBefore = !resumeLater
    }

    fun interruptionOver(nowMs: Long) {
        if (interrupted && pausedBefore) quietUntil = nowMs + quietMs
        interrupted = false
        pausedBefore = false
    }

    /** The sound was taken for good, or playback went on by the user's own hand. */
    fun reset() {
        interrupted = false
        pausedBefore = false
        quietUntil = Long.MIN_VALUE
    }

    fun allows(nowMs: Long): Boolean = !(interrupted && pausedBefore) && nowMs >= quietUntil

    private companion object {
        const val QUIET_MS = 10_000L
    }
}
