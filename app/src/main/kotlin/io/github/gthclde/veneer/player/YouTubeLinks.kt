package io.github.gthclde.veneer.player

/** A video reference found in a shared link or typed text. */
data class VideoLink(val videoId: String, val startSeconds: Long? = null)

/**
 * Finds the YouTube video in a link or shared text (a share often has text around the URL).
 * Accepts youtube.com watch/shorts/live/embed URLs (www, m, music), youtu.be links,
 * youtube-nocookie embeds and a bare 11-character video ID.
 */
object YouTubeLinks {
    private val idPattern = Regex("^[A-Za-z0-9_-]{11}$")
    private val pathPrefixes = listOf("/shorts/", "/live/", "/embed/", "/v/", "/e/")

    fun parse(text: String): VideoLink? {
        val trimmed = text.trim()
        if (idPattern.matches(trimmed)) return VideoLink(trimmed)
        return YouTubeUrl.findAll(trimmed).firstNotNullOfOrNull(::video)
    }

    private fun video(url: YouTubeUrl): VideoLink? {
        val path = url.path
        val id = when {
            url.short -> path.trim('/').substringBefore('/')
            path == "/watch" || path == "/watch/" -> url.query["v"]
            else -> pathPrefixes.firstOrNull { path.startsWith(it) }?.let { path.removePrefix(it).substringBefore('/') }
        } ?: return null
        if (!idPattern.matches(id)) return null
        val start = (url.query["t"] ?: url.query["start"] ?: url.fragment["t"])?.let(::parseTime)
        return VideoLink(id, start)
    }

    /** "90", "90s", "1m30s", "1h2m3s" → seconds. */
    internal fun parseTime(value: String): Long? {
        value.toLongOrNull()?.let { return it.takeIf { s -> s >= 0 } }
        val match = Regex("""^(?:(\d+)h)?(?:(\d+)m)?(?:(\d+)s)?$""").matchEntire(value) ?: return null
        if (value.isEmpty()) return null
        val (h, m, s) = match.destructured
        return (h.toLongOrNull() ?: 0) * 3600 + (m.toLongOrNull() ?: 0) * 60 + (s.toLongOrNull() ?: 0)
    }
}
