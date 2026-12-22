package io.github.gthclde.veneer.playback

/**
 * Who has the phone's sound, as one state with one transition function (issue #109).
 * [AudioFocusKeeper] sends the events and carries out the effects.
 *
 * It also keeps a video the user paused from being started by somebody else's "play"
 * ([allowsOutsidePlay]). Voice typing (and a call, and navigation speaking) takes the sound for
 * a moment. A car stereo or headset tells the phone "pause" when that begins and "play" when it
 * is over, whether or not anything was playing: in the owner's log (2026-12-09) a video paused
 * by hand started three times, each a moment after voice typing ended (0.1 s, 3.9 s and 3.8 s).
 * So such a "play" is not followed while the interruption lasts, and for [QUIET_MS] after it,
 * if the video was paused before it began. A video the interruption itself paused goes on as
 * before, and so does a tap in the app or on the notification.
 */
data class AudioFocus(
    val hold: Hold = Hold.None,
    /** Until then a "play" from outside is not followed. */
    val quietUntil: Long? = null,
) {
    sealed interface Hold {
        /** Not asked for, given back, or lost for good. */
        data object None : Hold

        /** Android said no; asked again while the video plays. */
        data object Refused : Hold
        data object Held : Hold

        /** Another app has the sound for a moment. [resumeLater]: that is what paused the video. */
        data class Interrupted(val resumeLater: Boolean) : Hold

        /** As [Interrupted], with a video still loading: paused as soon as it starts, played afterwards. */
        data object Waiting : Hold

        /** Played on during an interruption, or another video opened: from here on the user decides, its end changes nothing. */
        data object PlayedOver : Hold
    }

    sealed interface Event {
        /** A video starts to load; it will play by itself. */
        data object Loading : Event

        /** The video plays, whoever started it. */
        data object Playing : Event

        /** Nothing left to play: closed, ended, blocked or offline. Not a pause. */
        data object Stopped : Event

        /** Android's answer to [Effect.Request]. */
        data class Answered(val granted: Boolean) : Event
        data class RetryDue(val playing: Boolean) : Event

        /** Another app takes the sound for a moment, or asks for quiet. */
        data class LostForMoment(val playing: Boolean, val loading: Boolean = false) : Event
        data object LostForGood : Event
        data class Back(val now: Long) : Event
    }

    enum class Effect { Request, RetryLater, Abandon, Pause, Resume }

    fun on(event: Event): Pair<AudioFocus, Effect?> = when (event) {
        // Asked for already here: Android tells only the holder that a call or notification begins.
        Event.Loading -> when (hold) {
            Hold.None, Hold.Refused -> this to Effect.Request
            Hold.Held -> this to null
            is Hold.Interrupted, Hold.Waiting, Hold.PlayedOver -> copy(hold = Hold.PlayedOver) to null
        }
        Event.Playing -> when (hold) {
            Hold.None, Hold.Refused -> AudioFocus(hold) to Effect.Request
            Hold.Held, Hold.PlayedOver -> AudioFocus(hold) to null
            is Hold.Interrupted -> AudioFocus(Hold.PlayedOver) to null
            Hold.Waiting -> AudioFocus(Hold.Interrupted(resumeLater = true)) to Effect.Pause
        }
        Event.Stopped -> copy(hold = Hold.None) to if (hold == Hold.None || hold == Hold.Refused) null else Effect.Abandon
        is Event.Answered -> if (event.granted) copy(hold = Hold.Held) to null else copy(hold = Hold.Refused) to Effect.RetryLater
        is Event.RetryDue -> this to if (hold == Hold.Refused && event.playing) Effect.Request else null
        // Asked again while already paused for one: still resume afterwards.
        is Event.LostForMoment ->
            if (event.loading) {
                copy(hold = Hold.Waiting) to null
            } else {
                copy(hold = Hold.Interrupted(resumeLater = event.playing || hold == Hold.Interrupted(resumeLater = true))) to Effect.Pause
            }
        Event.LostForGood -> AudioFocus() to Effect.Pause
        is Event.Back -> when (hold) {
            is Hold.Interrupted ->
                if (hold.resumeLater) copy(hold = Hold.Held) to Effect.Resume else AudioFocus(Hold.Held, event.now + QUIET_MS) to null
            // Waiting: still loading, so it plays by itself.
            Hold.Waiting, Hold.PlayedOver -> copy(hold = Hold.Held) to null
            Hold.None, Hold.Refused, Hold.Held -> this to null
        }
    }

    /** Whether a "play" from a car, a headset or another app may start the video. */
    fun allowsOutsidePlay(now: Long): Boolean =
        hold != Hold.Interrupted(resumeLater = false) && (quietUntil == null || now >= quietUntil)

    companion object {
        const val QUIET_MS = 10_000L
    }
}
