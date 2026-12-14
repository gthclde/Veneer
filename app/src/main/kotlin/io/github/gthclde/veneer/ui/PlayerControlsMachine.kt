package io.github.gthclde.veneer.ui

/** The player's three menus; at most one is open. */
enum class ControlsMenu { Captions, Quality, Speed }

/**
 * Whether the player's controls show and which menu is open, as one state with one transition
 * function (issue #109). Owner's decisions of 2026-12-14:
 * 1. A tap on the video shows or hides the controls. A double tap seeks and leaves them as
 *    they are (the double tap itself is counted by [SeekTaps]).
 * 2. While a video plays, the controls hide after a while without a touch ([hidesSoon]); while
 *    it is paused, loading or ended, they stay.
 * 3. With a screen reader they stay shown (issue #62).
 * 4. One menu at a time; while it is open, the controls stay.
 * 5. Back from the mini player or picture-in-picture the controls show, then hide as in 2: the
 *    mini player has no controls, so they start afresh each time the full player appears.
 * 6. While a finger is on the seek bar, the controls stay; the wait starts when it lifts.
 * 7. Another video closes an open menu: its choices (subtitles) belonged to the old one.
 * 8. Going into or out of full screen closes an open menu, shows the controls and starts the
 *    wait again.
 */
data class PlayerControls(
    val shown: Boolean = true,
    val menu: ControlsMenu? = null,
    val onSeekBar: Boolean = false,
    val playing: Boolean = false,
    val screenReader: Boolean = false,
    val videoUid: Long? = null,
    val fullscreen: Boolean = false,
    /** Counts touches; each one starts the wait before hiding over. */
    val touches: Int = 0,
) {
    sealed interface Event {
        /** A tap on the video that turned out not to be part of a double tap. */
        data object TapVideo : Event
        /** Any touch on the controls or the video; starts the wait over. */
        data object Touched : Event
        /** The wait without a touch has passed. */
        data object Idle : Event
        data class OpenMenu(val menu: ControlsMenu) : Event
        data class CloseMenu(val menu: ControlsMenu) : Event
        data object SeekBarDown : Event
        data object SeekBarUp : Event
        data class Playing(val playing: Boolean) : Event
        data class ScreenReader(val on: Boolean) : Event
        /** The playing queue entry; the same one again (repeat) is not another video. */
        data class VideoChanged(val uid: Long?) : Event
        data class Fullscreen(val on: Boolean) : Event
    }

    /** The controls hide once the wait passes without a touch. */
    val hidesSoon: Boolean get() = shown && playing && menu == null && !onSeekBar && !screenReader

    fun on(event: Event): PlayerControls = when (event) {
        Event.TapVideo -> if (shown) copy(shown = false, menu = null, touches = touches + 1) else copy(shown = true, touches = touches + 1)
        Event.Touched -> copy(touches = touches + 1)
        Event.Idle -> if (hidesSoon) copy(shown = false) else this
        is Event.OpenMenu -> copy(shown = true, menu = event.menu, touches = touches + 1)
        is Event.CloseMenu -> if (menu == event.menu) copy(menu = null, touches = touches + 1) else this
        Event.SeekBarDown -> copy(onSeekBar = true, touches = touches + 1)
        Event.SeekBarUp -> if (onSeekBar) copy(onSeekBar = false, touches = touches + 1) else this
        is Event.Playing -> copy(playing = event.playing)
        is Event.ScreenReader -> copy(screenReader = event.on, shown = shown || event.on)
        is Event.VideoChanged -> if (event.uid == videoUid) this else copy(videoUid = event.uid, menu = null)
        is Event.Fullscreen -> if (event.on == fullscreen) this else copy(fullscreen = event.on, menu = null, shown = true, touches = touches + 1)
    }
}
