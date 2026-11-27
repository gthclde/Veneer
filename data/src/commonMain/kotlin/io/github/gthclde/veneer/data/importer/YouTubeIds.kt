package io.github.gthclde.veneer.data.importer

/** YouTube IDs from the URLs other apps store. */
internal object YouTubeIds {
    private val channelId = Regex("""^UC[A-Za-z0-9_-]{22}$""")
    private val channelInUrl = Regex("""/channel/(UC[A-Za-z0-9_-]{22})""")
    private val videoInUrl = Regex("""(?:[?&]v=|youtu\.be/|/shorts/|/live/|/embed/)([A-Za-z0-9_-]{11})(?![A-Za-z0-9_-])""")
    private val playlistInUrl = Regex("""[?&]list=([A-Za-z0-9_-]+)""")

    fun channel(urlOrId: String): String? {
        val text = urlOrId.trim()
        if (channelId.matches(text)) return text
        return channelInUrl.find(text)?.groupValues?.get(1)
    }

    fun video(url: String): String? = videoInUrl.find(url)?.groupValues?.get(1)

    fun playlist(url: String): String? = playlistInUrl.find(url)?.groupValues?.get(1)

    fun isShortsUrl(url: String): Boolean = "/shorts/" in url
}
