package io.github.gthclde.veneer.player

/**
 * Where playback is, as one state with one transition function (issue #109). The controller
 * sends events; what it does around them (opening and closing the page, the watchdogs) stays
 * with it. Unchanged from the behaviour before the machine; written down 2026-12-16.
 */
enum class Phase {
    /** Nothing loaded. */
    Idle,

    /** Waiting for the page to start playing. */
    Loading,
    Playing,
    Paused,

    /** The last item finished and the queue has no next item. */
    Ended,

    /** YouTube will not play this video for us; [PlayerState.blockedBy] says why. */
    Blocked,

    /** The adapter did not recognise the page, so it is shown as it is (fallback). */
    ShowingPage,

    /** No network (airplane mode, no signal): the video loads when it comes back (issue #81). */
    Offline;

    sealed interface Event {
        /** A queue entry starts loading in a fresh page; with an empty queue, nothing is left. */
        data class Load(val hasItem: Boolean) : Event
        data object Stop : Event
        data object WentOffline : Event
        /** The page did not start in time, or showed a dialog: it is shown as it is. */
        data object PageShown : Event
        data object Blocked : Event
        /** The video started playing, also after the page was shown as a fallback. */
        data object Started : Event
        /** The page's time update. */
        data class Progress(val paused: Boolean) : Event
        /** The last video finished and nothing follows. */
        data object QueueEnded : Event
    }

    fun on(event: Event): Phase = when (event) {
        is Event.Load -> if (event.hasItem) Loading else Idle
        Event.Stop -> Idle
        Event.WentOffline -> Offline
        Event.PageShown -> ShowingPage
        Event.Blocked -> Blocked
        Event.Started -> Playing
        is Event.Progress -> when (this) {
            // Paused while loading is the page before it plays: still loading.
            Loading -> if (event.paused) Loading else Playing
            // Time updates do not end these: YouTube keeps sending them after the end, and a
            // page shown as a fallback leaves it only by playing (Started).
            ShowingPage, Blocked, Ended, Idle, Offline -> this
            Playing, Paused -> if (event.paused) Paused else Playing
        }
        Event.QueueEnded -> Ended
    }

    /** Play loads the current entry again: there is no page any more. */
    val playLoads: Boolean get() = this == Idle || this == Ended || this == Offline

    /** The page reported the video's end; a late or repeated report does nothing here. */
    val takesEnd: Boolean get() = this != Ended && this != Loading

    /** A page whose content process died is loaded again only while it should be playing. */
    val revivesWhenPageDies: Boolean get() = this == Playing || this == Loading

    /** The system's media controls (notification, car) show the video as active. */
    val mediaActive: Boolean get() = this == Playing || this == Paused || this == Loading
}

/** What follows when a video plays to its end. */
enum class AfterEnd {
    /** The same video again, on the same page (repeat one; repeat all with one video). */
    Again,
    Next,
    /** Repeat all: back to the first entry. */
    FromTheTop,
    /** The queue is over: the page closes. */
    Stop;

    companion object {
        fun of(repeat: RepeatMode, hasNext: Boolean, queueSize: Int): AfterEnd = when {
            repeat == RepeatMode.One -> Again
            hasNext -> Next
            repeat == RepeatMode.All && queueSize > 1 -> FromTheTop
            repeat == RepeatMode.All -> Again
            else -> Stop
        }
    }
}
