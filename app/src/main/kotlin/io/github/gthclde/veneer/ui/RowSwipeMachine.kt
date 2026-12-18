package io.github.gthclde.veneer.ui

/** What a swipe on a video row does when the finger lets go. */
enum class SwipeAction {
    /** To the right: mark as watched, or unwatched on a watched row. */
    Watched,

    /** To the left: hide, or show again on a hidden row. */
    Hide,
}

/**
 * A swipe on a video row (feed, channel pages) as one state with one transition function
 * (issue #109). Unchanged from the behaviour before; written down 2026-12-18:
 * - The row follows the finger. Past a third of its width the swipe is armed: letting go there
 *   carries it out, once ([Effect.Run]); short of it, nothing happens.
 * - Becoming armed while the finger is down ticks ([Effect.Tick], issue #66). Going back under
 *   the third and out again ticks again; a jump straight from one side armed to the other
 *   (a very fast swipe) ticks for the new side.
 * - After letting go the row slides back; a finger that catches it on the way takes it from
 *   where it is.
 * - Before the row's width is known, nothing is armed.
 */
data class RowSwipe(
    val width: Int = 0,
    val offset: Float = 0f,
    val held: Boolean = false,
) {
    sealed interface Event {
        data class Resized(val width: Int) : Event
        data object FingerDown : Event
        data class Moved(val by: Float) : Event
        data object FingerUp : Event
        /** A frame of the slide back after letting go. */
        data class SlidBack(val offset: Float) : Event
    }

    sealed interface Effect {
        data object Tick : Effect
        data class Run(val action: SwipeAction) : Effect
    }

    /** What letting go now would do. */
    val armed: SwipeAction?
        get() = when {
            width <= 0 -> null
            offset > width / 3f -> SwipeAction.Watched
            offset < -width / 3f -> SwipeAction.Hide
            else -> null
        }

    fun on(event: Event): Pair<RowSwipe, Effect?> = when (event) {
        is Event.Resized -> copy(width = event.width) to null
        Event.FingerDown -> copy(held = true) to null
        is Event.Moved -> {
            val next = copy(offset = offset + event.by)
            val tick = held && next.armed != null && next.armed != armed
            next to (if (tick) Effect.Tick else null)
        }
        Event.FingerUp -> copy(held = false) to (if (held) armed?.let { Effect.Run(it) } else null)
        is Event.SlidBack -> (if (held) this else copy(offset = event.offset)) to null
    }
}
