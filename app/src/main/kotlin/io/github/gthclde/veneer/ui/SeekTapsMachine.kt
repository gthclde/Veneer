package io.github.gthclde.veneer.ui

/**
 * Taps on the video, as one state with one transition function (issue #109). Double-tap seeking
 * adds up (owner's request, like YouTube's web player): a double tap on the left or right half
 * starts it with one step, and every further tap while it runs adds a step in its own
 * direction. Six quick taps on the left are 5 steps back. Once the taps stop, the sum is
 * skipped in one go.
 */
data class SeekTaps(
    val phase: Phase = Phase.None,
    /** The seconds to skip so far; negative is back. Kept after the skip while its display fades. */
    val seconds: Double = 0.0,
    /** The queue entry the taps are meant for. */
    val uid: Long? = null,
    /** Counts all taps, for the pulse each one gives. */
    val taps: Int = 0,
    private val lastForward: Boolean = true,
) {
    enum class Phase {
        None,
        /** One tap; a second one in time makes it a double tap. */
        First,
        /** Taps count as steps. */
        Seeking,
    }

    sealed interface Event {
        /** A tap on the right half ([forward]) or the left, while [uid] plays. */
        data class Tap(val forward: Boolean, val uid: Long?) : Event
        /** No further tap in time; [uid] plays now. */
        data class TimeUp(val uid: Long?) : Event
        /** The full player goes away (mini player, picture-in-picture, a message instead of the video). */
        data class Left(val uid: Long?) : Event
    }

    sealed interface Effect {
        /** It was a single tap: show or hide the controls. */
        data object ToggleControls : Effect
        data class Seek(val seconds: Double) : Effect
    }

    val seeking: Boolean get() = phase == Phase.Seeking

    /** The side the sum is shown on: its direction, or the last tap's while it is zero. */
    val forward: Boolean get() = if (seconds == 0.0) lastForward else seconds > 0

    fun on(event: Event): Pair<SeekTaps, Effect?> = when (event) {
        is Event.Tap -> {
            val step = if (event.forward) STEP_SECONDS else -STEP_SECONDS
            // Taps on the video before do not count for this one.
            val before = if (event.uid == uid) phase else Phase.None
            when (before) {
                Phase.None -> copy(phase = Phase.First)
                Phase.First -> copy(phase = Phase.Seeking, seconds = step)
                Phase.Seeking -> copy(seconds = seconds + step)
            }.copy(uid = event.uid, taps = taps + 1, lastForward = event.forward) to null
        }
        is Event.TimeUp -> copy(phase = Phase.None) to
            if (phase == Phase.First) Effect.ToggleControls else seek(event.uid)
        // A seek already shown is still done; a single tap has no controls left to show.
        is Event.Left -> copy(phase = Phase.None) to seek(event.uid)
    }

    /** Never in another video than the one that was tapped. */
    private fun seek(playing: Long?): Effect? =
        if (seeking && seconds != 0.0 && playing == uid) Effect.Seek(seconds) else null

    companion object {
        const val STEP_SECONDS = 10.0
    }
}
