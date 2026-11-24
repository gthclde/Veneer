package io.github.gthclde.veneer.data.repo

/** Source of "now", so tests control time. */
fun interface WallClock {
    fun nowMillis(): Long
}

/**
 * The history and privacy switches (brainstorm Q14). Read on every call, so a change in the
 * settings applies at once. Incognito records nothing at all but still reads what exists.
 */
interface PrivacySettings {
    val watchHistoryEnabled: Boolean
    val resumePlaybackEnabled: Boolean
    val searchHistoryEnabled: Boolean
    val incognito: Boolean
}

internal val PrivacySettings.recordsWatchHistory get() = watchHistoryEnabled && !incognito
internal val PrivacySettings.recordsPositions get() = resumePlaybackEnabled && !incognito
internal val PrivacySettings.recordsSearches get() = searchHistoryEnabled && !incognito
