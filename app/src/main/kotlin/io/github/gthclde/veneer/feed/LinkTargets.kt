package io.github.gthclde.veneer.feed

import io.github.gthclde.veneer.player.VideoLink
import io.github.gthclde.veneer.player.YouTubeLinks

/** What a YouTube link points at. */
sealed interface LinkTarget {
    data class Video(val link: VideoLink) : LinkTarget
    data class Playlist(val playlistId: String) : LinkTarget
    data class Channel(val ref: ChannelRef) : LinkTarget
}

/**
 * Reads a link opened with Veneer, shared to it or typed into the search: a video (a video
 * inside a playlist counts as the video), a playlist page, or a channel.
 */
object LinkTargets {
    private val playlistId = Regex("^[A-Za-z0-9_-]{2,64}$")
    private val hosts = setOf("youtube.com", "www.youtube.com", "m.youtube.com", "music.youtube.com")
    private val urlPattern = Regex("""^https?://([^/?#]+)([^?#]*)(\?[^#]*)?""")

    /**
     * Any link, including the short forms a share or a link may carry (a bare video ID, a
     * channel ID or @handle).
     */
    fun parse(text: String): LinkTarget? =
        YouTubeLinks.parse(text)?.let { LinkTarget.Video(it) }
            ?: playlist(text)?.let { LinkTarget.Playlist(it) }
            ?: ChannelLinks.parse(text)?.let { LinkTarget.Channel(it) }

    /**
     * Only real YouTube addresses: typed search text like "dQw4w9WgXcQ" or "@name" stays a
     * search, but a pasted link opens what it points at.
     */
    fun parseAddress(text: String): LinkTarget? {
        val trimmed = text.trim()
        if (trimmed.any { it.isWhitespace() }) return null
        val lower = trimmed.lowercase()
        if (!lower.startsWith("http://") && !lower.startsWith("https://")) {
            // Typed without the scheme: "youtube.com/…", "m.youtube.com/…", "youtu.be/…".
            val bare = lower.removePrefix("www.").removePrefix("m.").removePrefix("music.")
            if (!bare.startsWith("youtube.com/") && !bare.startsWith("youtu.be/")) return null
            return parse("https://$trimmed")
        }
        return parse(trimmed)
    }

    /** `youtube.com/playlist?list=…`; a watch link with a list is the video, not the playlist. */
    fun playlist(text: String): String? {
        val url = Regex("""https?://\S+""").find(text.trim())?.value ?: return null
        val match = urlPattern.find(url) ?: return null
        if (match.groupValues[1].lowercase() !in hosts) return null
        if (match.groupValues[2].trimEnd('/') != "/playlist") return null
        return match.groupValues[3].removePrefix("?").split('&')
            .firstOrNull { it.startsWith("list=") }
            ?.removePrefix("list=")
            ?.takeIf(playlistId::matches)
    }
}
