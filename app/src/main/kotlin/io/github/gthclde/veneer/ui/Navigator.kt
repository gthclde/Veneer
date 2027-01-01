package io.github.gthclde.veneer.ui

import androidx.compose.runtime.mutableStateListOf

/** The pages under the player. */
sealed interface Route {
    data object Home : Route
    data object Search : Route
    data object Settings : Route
    data object About : Route
    data object Diagnostics : Route
    data class Licence(val text: LicenceText) : Route
    /** The browser engine's own list of licences. */
    data object EngineLicences : Route
    data class Channel(val channelId: String, val name: String?) : Route
    data class Playlist(val playlistId: Long) : Route
    /** A playlist on YouTube (not one of Veneer's own). */
    data class RemotePlaylist(val playlistId: String, val title: String?) : Route
}

/**
 * A plain back stack of pages. Rotation does not recreate the activity (it handles the
 * configuration change itself), so the stack lives as long as the activity.
 */
class Navigator {
    private val stack = mutableStateListOf<Route>(Route.Home)

    val current: Route get() = stack.last()
    val canGoBack: Boolean get() = stack.size > 1
    /** How many pages lie on each other, the home tabs included. */
    val depth: Int get() = stack.size

    /** The channels and playlists in the stack, each once. */
    val contentPages: Set<Route> get() = stack.filterTo(LinkedHashSet()) { it is Route.Channel || it is Route.Playlist || it is Route.RemotePlaylist }

    fun open(route: Route) {
        if (stack.last() == route) return
        // Opening the search again returns to the open search instead of stacking another one.
        if (route == Route.Search || route == Route.Settings || route == Route.About || route == Route.Diagnostics) stack.remove(route)
        stack.add(route)
    }

    fun back() {
        if (stack.size > 1) stack.removeAt(stack.lastIndex)
    }
}
