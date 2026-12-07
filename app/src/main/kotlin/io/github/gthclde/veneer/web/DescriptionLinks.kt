package io.github.gthclde.veneer.web

import io.github.gthclde.veneer.player.YouTubeLinks

/**
 * The tappable parts of a plain-text description (issue #95): web addresses, and in a video's
 * own description its timestamps ("12:34", "1:02:03"). YouTube video, channel and playlist
 * addresses become links into the app; everything else opens in the browser.
 */
object DescriptionLinks {
    private val url = Regex("""https?://[^\s<>"]+""")
    private val timestamp = Regex("""(?<![\w:.])(?:(\d{1,2}):)?(\d{1,2}):(\d{2})(?![\w:])""")
    private val channelPath = Regex("""^https?://(?:www\.|m\.)?youtube\.com/channel/(UC[\w-]{22})(?:[/?#].*)?$""")
    private val playlistPage = Regex("""^https?://(?:www\.|m\.|music\.)?youtube\.com/playlist\?(?:.*&)?list=([\w-]+).*$""")

    /** [videoId]: the video whose description this is, for its timestamps; null finds none. */
    fun find(text: String, videoId: String?): List<CommentLink> {
        val links = url.findAll(text).map { match ->
            val address = match.value.trimEnd('.', ',', ';', ':', '!', '?', ')', ']', '\'')
            CommentLink(match.range.first, match.range.first + address.length, target(address))
        }.toList()
        if (videoId == null) return links
        val times = timestamp.findAll(text).mapNotNull { match ->
            if (links.any { match.range.first < it.end && it.start <= match.range.last }) return@mapNotNull null
            val (h, m, s) = match.destructured
            val hours = h.toLongOrNull() ?: 0
            val minutes = m.toLong()
            val seconds = s.toLong()
            if (seconds > 59 || (h.isNotEmpty() && minutes > 59)) return@mapNotNull null
            CommentLink(match.range.first, match.range.last + 1, CommentLink.Target.Video(videoId, hours * 3600 + minutes * 60 + seconds))
        }
        return (links + times).sortedBy { it.start }
    }

    private fun target(address: String): CommentLink.Target {
        YouTubeLinks.parse(address)?.let { return CommentLink.Target.Video(it.videoId, it.startSeconds) }
        channelPath.matchEntire(address)?.let { return CommentLink.Target.Channel(it.groupValues[1]) }
        playlistPage.matchEntire(address)?.let { return CommentLink.Target.Playlist(it.groupValues[1]) }
        return CommentLink.Target.Web(address)
    }
}
