package io.github.gthclde.veneer.player

/** The video's address on YouTube; [atSeconds] adds a start time ("&t=95s"). */
fun videoLink(videoId: String, atSeconds: Long? = null): String =
    "https://www.youtube.com/watch?v=$videoId" + (atSeconds?.takeIf { it > 0 }?.let { "&t=${it}s" } ?: "")

/**
 * A YouTube address taken apart. The one place that knows YouTube's hosts and how to find an
 * address in shared text; what it points at is read by [YouTubeLinks] (videos),
 * `ChannelLinks` and `LinkTargets` (playlists).
 */
class YouTubeUrl private constructor(
    /** A youtu.be link, whose path is a video ID. */
    val short: Boolean,
    val path: String,
    val query: Map<String, String>,
    val fragment: Map<String, String>,
) {
    /** The parts of the path: "/channel/UC…/videos" is channel, UC…, videos. */
    val segments: List<String> = path.split('/').filter { it.isNotEmpty() }

    companion object {
        private val inText = Regex("""https?://\S+""")
        private val parts = Regex("""^https?://([^/?#]+)([^?#]*)(\?[^#]*)?(#.*)?$""")
        private val shortHosts = setOf("youtu.be", "www.youtu.be")
        private val hosts = setOf(
            "youtube.com", "www.youtube.com", "m.youtube.com", "music.youtube.com",
            "youtube-nocookie.com", "www.youtube-nocookie.com",
        )

        /** The YouTube addresses in [text], in order (a share often has text around the link). */
        fun findAll(text: String): Sequence<YouTubeUrl> =
            inText.findAll(text).mapNotNull { parse(it.value.trimEnd('.', ',', ')', ']', '"', '\'')) }

        private fun parse(url: String): YouTubeUrl? {
            val (hostAndPort, path, query, fragment) = parts.find(url)?.destructured ?: return null
            val host = hostAndPort.lowercase().substringBefore(':')
            if (host !in hosts && host !in shortHosts) return null
            return YouTubeUrl(host in shortHosts, path, values(query.removePrefix("?")), values(fragment.removePrefix("#")))
        }

        private fun values(query: String): Map<String, String> =
            query.split('&').filter { '=' in it }.associate { it.substringBefore('=') to it.substringAfter('=') }
    }
}
