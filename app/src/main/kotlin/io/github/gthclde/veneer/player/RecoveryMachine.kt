package io.github.gthclde.veneer.player

/**
 * What happens when a video does not play as it should: the page does not start, dies, or meets
 * a bot check. One state with one transition function (issue #109); the controller sends the
 * events, runs the one timer and does what the effects say.
 */
data class Recovery(
    /** The queue entry the counts below belong to. */
    val uid: Long? = null,
    /** Times the page was brought back since the video last played. */
    val revivals: Int = 0,
    /** The one automatic retry after a bot check is used up. */
    val botRetried: Boolean = false,
    val watch: Watch = Watch.None,
) {
    /** What the timer waits for. */
    enum class Watch { None, Start, Play }

    sealed interface Event {
        /** A queue entry is loaded, whoever asked for it. */
        data class Load(val uid: Long?) : Event
        /** Its page was opened. */
        data object Opened : Event
        /** The user asks for the video once more: everything may be tried again. */
        data object AskedAgain : Event
        /** Play was sent to a page that is paused or at its end. */
        data object PlaySent : Event
        /** Pause was sent, by the user or for another app's sound. */
        data object PauseSent : Event
        /** The page reports that it starts to play. */
        data object Started : Event
        /** The video really moves on. Only this resets the counts: a page may die as it starts. */
        data object Playing : Event
        /** The time for [watch] is up. */
        data class TimeUp(val online: Boolean, val paused: Boolean) : Event
        /** The page died or can no longer be reached, and the video should play. */
        data object PageGone : Event
        data object BotCheck : Event
        /** The device has a network again after it had none. */
        data object NetworkBack : Event
        /** The page is shown as it is, or closed: nothing to wait for. */
        data object Settled : Event
    }

    enum class Effect {
        /** Start the timer for the new [watch]. */
        StartTimer,
        /** Load the video again where it was. */
        Reload,
        /** Brought back too often: show the page. */
        GiveUp,
        /** The page did not start although there is a network: show it, and count it against the adapter. */
        NothingPlayed,
        WaitForNetwork,
        Block,
    }

    fun on(event: Event): Pair<Recovery, Effect?> = when (event) {
        is Event.Load ->
            if (event.uid == uid) copy(watch = Watch.None) to null else Recovery(uid = event.uid) to null
        Event.Opened -> copy(watch = Watch.Start) to Effect.StartTimer
        Event.AskedAgain -> Recovery(uid = uid) to null
        Event.PlaySent -> copy(watch = Watch.Play) to Effect.StartTimer
        // Only the wait for play ends: a page still loading must start either way.
        Event.PauseSent -> (if (watch == Watch.Play) copy(watch = Watch.None) else this) to null
        Event.Started -> copy(watch = Watch.None) to null
        Event.Playing -> Recovery(uid = uid) to null
        is Event.TimeUp -> when (watch) {
            Watch.None -> this to null
            Watch.Start -> copy(watch = Watch.None) to if (event.online) Effect.NothingPlayed else Effect.WaitForNetwork
            Watch.Play -> if (event.paused) revive() else copy(watch = Watch.None) to null
        }
        Event.PageGone -> revive()
        Event.BotCheck ->
            if (botRetried) copy(watch = Watch.None) to Effect.Block
            else copy(botRetried = true, watch = Watch.None) to Effect.Reload
        // The page began to load before the network went and is half dead now (issue #83). Not
        // counted as a revival: the page did nothing wrong.
        Event.NetworkBack ->
            if (watch == Watch.Start) copy(watch = Watch.None) to Effect.Reload else this to null
        Event.Settled -> copy(watch = Watch.None) to null
    }

    /** A page that dies again and again is not brought back endlessly. */
    private fun revive(): Pair<Recovery, Effect?> =
        if (revivals >= MAX_REVIVALS) copy(watch = Watch.None) to Effect.GiveUp
        else copy(revivals = revivals + 1, botRetried = false, watch = Watch.None) to Effect.Reload

    companion object {
        const val MAX_REVIVALS = 2

        /**
         * Where a video loaded again goes on, in seconds; null leaves it to the queue entry.
         * Until the video plays its position says nothing (0, or an ad's), so the place this
         * load was asked to start at counts. A stream at its live edge has no place.
         */
        fun placeToReload(state: PlayerState, requestedStart: Long?, rewind: Double = 0.0): Long? = when {
            state.phase == Phase.Loading || state.positionSec <= 0 -> requestedStart
            state.isLive && state.atLiveHead -> null
            else -> (state.positionSec - rewind).toLong().coerceAtLeast(0)
        }
    }
}
