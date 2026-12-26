package io.github.gthclde.veneer.ui

/** How the phone is physically held, from the orientation sensor. */
enum class Hold {
    Portrait,
    /** Turned to the left: the top edge points left. */
    SidewaysLeft,
    /** Turned to the right: the top edge points right. */
    SidewaysRight,
    ;

    val sideways: Boolean get() = this != Portrait

    companion object {
        private const val TOLERANCE = 30

        /** Sensor degrees → hold; null in between (diagonal) or when unknown. */
        fun fromDegrees(degrees: Int): Hold? {
            if (degrees < 0) return null
            fun near(target: Int) = kotlin.math.abs(degrees - target) <= TOLERANCE
            return when {
                near(0) || near(180) || near(360) -> Portrait
                near(270) -> SidewaysLeft
                near(90) -> SidewaysRight
                else -> null
            }
        }
    }
}

/**
 * Requested screen orientation, independent of Android's constants. [Landscape] leaves the side
 * to Android; the other two name it, for a phone turned to the left or to the right.
 */
enum class ScreenOrientation { FollowSystem, Portrait, Landscape, LandscapeLeft, LandscapeRight }

/**
 * Full screen as a small state machine (owner's suggestion after several rotation edge cases).
 *
 * While the player is expanded, the app decides the orientation itself instead of handing it to
 * Android's auto-rotation, so the two never disagree. Rules:
 * - Holding the phone sideways means full screen, upright means normal (only with auto-rotate).
 * - Held sideways, the app also names the side. Left to Android, the screen turned left first and
 *   then around (owner's report, 2026-12-26): Android's own detection is slower than this one,
 *   and until it knows the side it takes the left. Only with the phone upright (the button)
 *   Android chooses.
 * - The button toggles full screen. If that contradicts how the phone is held, the button wins
 *   until the phone is held to match; from then on holding the phone decides again.
 * - Collapsing the player always leaves full screen; expanding it follows how the phone is held.
 * - The end of the queue leaves full screen (owner's report: it kept the screen from turning
 *   off); a phone still held sideways counts as a contradiction, as after the button.
 * - A vertical video (a Short, or any video taller than wide) is full screen upright (owner's
 *   request): only the button switches it, holding the phone does not. When the next video
 *   has the other shape, full screen stays and turns with it; a horizontal one that follows
 *   outside full screen goes by how the phone is held.
 * - While a queue row is being dragged, turning the phone does not go full screen (owner's
 *   report: an accidental turn ended the drag). How it is held is noted, and when the finger
 *   lifts, the phone's position counts as if it had just been turned.
 * - Collapsing the player hands the orientation back to Android, but not while the phone lies
 *   flat: the screen was upright and stays upright until the phone is felt in a definite
 *   position again (owner's report, 2026-12-14: paused and minimised with the phone flat on
 *   the table, the feed turned sideways. Android had last measured "sideways" before the
 *   phone was put down, and a flat phone gives no new reading).
 */
data class ScreenMode(
    val playerExpanded: Boolean = false,
    val fullscreen: Boolean = false,
    /** The button's choice contradicts how the phone is held; holding is ignored until they match. */
    val buttonOverride: Boolean = false,
    val hold: Hold = Hold.Portrait,
    val autoRotate: Boolean = true,
    /** The video playing is taller than wide. */
    val verticalVideo: Boolean = false,
    /** A row of the player page's queue is being dragged. */
    val reordering: Boolean = false,
    /** Collapsed with the screen upright: it stays so until the sensor gives a reading. */
    val keepUpright: Boolean = false,
) {
    sealed interface Event {
        data class PhoneHeld(val hold: Hold) : Event
        /** The sensor gave a definite reading (the phone is not lying flat), whatever it is. */
        data object PhoneFelt : Event
        data object ButtonPressed : Event
        data class PlayerExpanded(val expanded: Boolean) : Event
        data class AutoRotateChanged(val enabled: Boolean) : Event
        data object PlaybackEnded : Event
        data class VideoShape(val vertical: Boolean) : Event
        data class Reordering(val active: Boolean) : Event
    }

    val orientation: ScreenOrientation
        get() = when {
            !playerExpanded -> if (keepUpright) ScreenOrientation.Portrait else ScreenOrientation.FollowSystem
            fullscreen && !verticalVideo -> when (hold) {
                Hold.Portrait -> ScreenOrientation.Landscape
                Hold.SidewaysLeft -> ScreenOrientation.LandscapeLeft
                Hold.SidewaysRight -> ScreenOrientation.LandscapeRight
            }
            else -> ScreenOrientation.Portrait
        }

    private fun matchesHold(full: Boolean) = full == hold.sideways

    fun reduce(event: Event): ScreenMode = when (event) {
        is Event.PhoneHeld -> {
            // A hold is a definite reading too.
            val held = copy(hold = event.hold, keepUpright = false)
            when {
                reordering -> held
                !playerExpanded || !autoRotate || verticalVideo -> held
                buttonOverride -> if (held.matchesHold(fullscreen)) held.copy(buttonOverride = false) else held
                else -> held.copy(fullscreen = event.hold.sideways)
            }
        }
        Event.ButtonPressed -> if (!playerExpanded) {
            this
        } else if (verticalVideo) {
            copy(fullscreen = !fullscreen, buttonOverride = false)
        } else {
            val full = !fullscreen
            copy(fullscreen = full, buttonOverride = !matchesHold(full))
        }
        is Event.PlayerExpanded -> if (event.expanded) {
            if (playerExpanded) this else copy(playerExpanded = true, fullscreen = !verticalVideo && autoRotate && hold.sideways, buttonOverride = false, keepUpright = false)
        } else if (!playerExpanded) {
            this
        } else {
            copy(playerExpanded = false, fullscreen = false, buttonOverride = false, keepUpright = !fullscreen || verticalVideo)
        }
        Event.PhoneFelt -> if (keepUpright) copy(keepUpright = false) else this
        is Event.AutoRotateChanged -> copy(autoRotate = event.enabled)
        is Event.Reordering -> when {
            event.active == reordering -> this
            event.active -> copy(reordering = true)
            else -> copy(reordering = false).reduce(Event.PhoneHeld(hold))
        }
        Event.PlaybackEnded -> when {
            !fullscreen -> this
            verticalVideo -> copy(fullscreen = false, buttonOverride = false)
            else -> copy(fullscreen = false, buttonOverride = !matchesHold(false))
        }
        is Event.VideoShape -> when {
            event.vertical == verticalVideo -> this
            event.vertical -> copy(verticalVideo = true, buttonOverride = false)
            !playerExpanded -> copy(verticalVideo = false)
            fullscreen -> copy(verticalVideo = false, buttonOverride = !matchesHold(true))
            else -> copy(verticalVideo = false, fullscreen = autoRotate && hold.sideways, buttonOverride = false)
        }
    }
}
