package io.github.gthclde.veneer.feed

import io.github.gthclde.veneer.player.YouTubeUrl

/** A channel reference from a pasted link or text. */
sealed interface ChannelRef {
    /** The stable channel ID (UC…), all the RSS feed needs. */
    data class Id(val channelId: String) : ChannelRef

    /** A handle (/@name) or legacy (/c/…, /user/…) path, resolved by loading the channel page. */
    data class Path(val path: String) : ChannelRef
}

object ChannelLinks {
    private val channelId = Regex("UC[A-Za-z0-9_-]{22}")

    fun parse(text: String): ChannelRef? {
        val trimmed = text.trim()
        if (channelId.matches(trimmed)) return ChannelRef.Id(trimmed)
        if (trimmed.startsWith("@") && trimmed.length > 1 && trimmed.none { it.isWhitespace() || it == '/' }) {
            return ChannelRef.Path("/$trimmed")
        }
        return YouTubeUrl.findAll(trimmed).firstNotNullOfOrNull(::channel)
    }

    private fun channel(url: YouTubeUrl): ChannelRef? {
        if (url.short) return null
        val segments = url.segments
        val first = segments.firstOrNull() ?: return null
        return when {
            first == "channel" -> segments.getOrNull(1)?.takeIf(channelId::matches)?.let { ChannelRef.Id(it) }
            first.startsWith("@") && first.length > 1 -> ChannelRef.Path("/$first")
            (first == "c" || first == "user") && segments.size > 1 -> ChannelRef.Path("/$first/${segments[1]}")
            else -> null
        }
    }

    /**
     * The channel ID from a channel page's HTML: the canonical link or the page's own channel
     * data. Other channel IDs on the page (recommendations) are ignored.
     */
    fun channelIdFromPage(html: String): String? {
        val patterns = listOf(
            Regex("""<link rel="canonical" href="https://www\.youtube\.com/channel/(UC[A-Za-z0-9_-]{22})""""),
            Regex(""""externalId":"(UC[A-Za-z0-9_-]{22})""""),
            Regex("""<meta itemprop="identifier" content="(UC[A-Za-z0-9_-]{22})""""),
        )
        return patterns.firstNotNullOfOrNull { it.find(html)?.groupValues?.get(1) }
    }
}
