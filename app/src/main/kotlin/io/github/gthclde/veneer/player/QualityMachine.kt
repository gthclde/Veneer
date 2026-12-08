package io.github.gthclde.veneer.player

/**
 * What YouTube's player is asked for: a quality between [min] and [max]. With both the same it
 * is a fixed quality (YouTube switches at once and loads the stream again); with a span,
 * YouTube chooses by itself inside it and changes without a break.
 */
data class QualityTarget(val min: VideoQuality, val max: VideoQuality) {
    val fixed get() = min == max

    override fun toString() = if (fixed) max.label else "${min.label}–${max.label}"

    companion object {
        fun fixed(quality: VideoQuality) = QualityTarget(quality, quality)
    }
}

/**
 * Video quality as a state machine (owner's request, 2026-12-08).
 *
 * The user sets two maximums, one for mobile data and one for all other networks, and an
 * "Auto" switch:
 * - Auto off: the maximum of the network in use is played as a fixed quality.
 * - Auto on: YouTube chooses by itself, up to that maximum.
 *
 * Where the app is decides the rest ([Place]):
 * - [Place.Foreground]: as above.
 * - [Place.Away]: the app just went out of sight. Nothing changes yet, so a short trip to
 *   another app switches nothing (issue #9).
 * - [Place.Background]: after a while away, or a video that was opened while away. Nobody sees
 *   the picture: Auto chooses among the lowest steps, a fixed quality becomes the lowest step
 *   (brainstorm Q9; the sound is never lowered). The user can switch this off
 *   ([lowerInBackground]): then the background asks for the same as the foreground.
 * - [Place.Returning]: back from the background with Auto. YouTube's own way up is slow (it
 *   first plays what it loaded in low quality), so for a moment the quality seen before
 *   leaving is the lower limit as well (one step lower where it would meet the maximum: a
 *   fixed quality makes YouTube load again, with a short break). It ends when that quality
 *   plays, or after a while.
 *
 * [applied] is what the page now open was last asked for; [pending] is what has to be sent.
 */
data class QualityState(
    val auto: Boolean = true,
    val maxUnmetered: VideoQuality = VideoQuality.highest,
    val maxMetered: VideoQuality = VideoQuality.highest,
    val metered: Boolean = false,
    /** The user's setting: lower the quality in the background (default) or leave it. */
    val lowerInBackground: Boolean = true,
    val place: Place = Place.Foreground,
    /** The page's video has started, so the page takes quality requests. */
    val pageReady: Boolean = false,
    val applied: QualityTarget? = null,
    /** The quality last seen playing in the foreground. */
    val seen: VideoQuality? = null,
) {
    sealed interface Place {
        data object Foreground : Place
        data object Away : Place
        data object Background : Place
        data class Returning(val floor: VideoQuality) : Place {
            /** The quality that ends the return: the one seen before, at most [max]. */
            fun reached(max: VideoQuality) = minOf(floor, max, compareBy { it.height })
        }
    }

    sealed interface Event {
        data class AutoSet(val on: Boolean) : Event
        data class MaxSet(val metered: Boolean, val quality: VideoQuality) : Event
        data class NetworkChanged(val metered: Boolean) : Event
        data class LowerInBackgroundSet(val on: Boolean) : Event
        data object AppHidden : Event
        data object AppShown : Event

        /** The app has been out of sight for a while. */
        data object AwayLong : Event

        /** A new page was opened (with [startTarget] in its address). */
        data object PageOpened : Event

        /** The page's video plays for the first time: from now on it takes requests. */
        data object VideoStarted : Event

        /** YouTube reported the quality it plays. */
        data class Playing(val quality: VideoQuality) : Event

        /** The lower limit after coming back has been there long enough. */
        data object ReturnOver : Event

        /** [target] was sent to the page. */
        data class Sent(val target: QualityTarget) : Event
    }

    /** The user's maximum for the network in use. */
    val max get() = if (metered) maxMetered else maxUnmetered

    val target: QualityTarget
        get() = when (place) {
            Place.Background ->
                if (!lowerInBackground) {
                    foregroundTarget
                } else if (auto) {
                    QualityTarget(VideoQuality.lowest, minOf(max, BACKGROUND_AUTO_MAX, compareBy { it.height }))
                } else {
                    QualityTarget.fixed(VideoQuality.lowest)
                }
            is Place.Returning -> {
                // Never a fixed quality: YouTube would load the stream again, with a short
                // break (owner's log, 2026-12-08). Where the lower limit would meet the
                // maximum it is one step lower, so YouTube still chooses.
                val wanted = place.reached(max)
                QualityTarget(if (wanted == max) max.below() else wanted, max)
            }
            Place.Foreground, Place.Away -> foregroundTarget
        }

    private val foregroundTarget get() = if (auto) QualityTarget(VideoQuality.lowest, max) else QualityTarget.fixed(max)

    /** What the page has to be asked for now, or null when it already was (or cannot be yet). */
    val pending: QualityTarget? get() = target.takeIf { pageReady && it != applied }

    fun reduce(event: Event): QualityState = when (event) {
        // A new choice is the user's word: no lower limit from before stands against it.
        is Event.AutoSet -> copy(auto = event.on).settled()
        is Event.MaxSet -> (if (event.metered) copy(maxMetered = event.quality) else copy(maxUnmetered = event.quality)).settled()
        is Event.LowerInBackgroundSet -> copy(lowerInBackground = event.on)
        is Event.NetworkChanged -> if (event.metered == metered) this else copy(metered = event.metered).settled()
        Event.AppHidden -> when (place) {
            Place.Foreground, is Place.Returning -> copy(place = Place.Away)
            Place.Away, Place.Background -> this
        }
        Event.AwayLong -> if (place == Place.Away) copy(place = Place.Background) else this
        Event.AppShown -> when (place) {
            Place.Away -> copy(place = Place.Foreground)
            Place.Background -> {
                val floor = seen?.takeIf { auto && lowerInBackground && pageReady && it.height > VideoQuality.lowest.height }
                copy(place = if (floor != null) Place.Returning(floor) else Place.Foreground)
            }
            Place.Foreground, is Place.Returning -> this
        }
        // A video opened while away starts low and stays there: it has no switch to avoid.
        // Nothing counts as applied yet: the first request, once the video plays, checks that
        // YouTube took the start quality.
        Event.PageOpened -> copy(pageReady = false, applied = null, place = if (place == Place.Away) Place.Background else place).settled()
        Event.VideoStarted -> copy(pageReady = true)
        is Event.Playing -> when (place) {
            Place.Foreground -> copy(seen = event.quality)
            is Place.Returning -> if (event.quality.height >= place.reached(max).height) copy(place = Place.Foreground, seen = event.quality) else this
            Place.Away, Place.Background -> this
        }
        Event.ReturnOver -> settled()
        is Event.Sent -> copy(applied = event.target)
    }

    /** The target a page opened now starts with; the same as [target] after [Event.PageOpened]. */
    fun startTarget(): QualityTarget = (if (place == Place.Away) copy(place = Place.Background) else settled()).target

    private fun settled() = if (place is Place.Returning) copy(place = Place.Foreground) else this

    companion object {
        /** In the background, Auto stays at or below this (the picture is not seen). */
        val BACKGROUND_AUTO_MAX = VideoQuality.P240
    }
}
