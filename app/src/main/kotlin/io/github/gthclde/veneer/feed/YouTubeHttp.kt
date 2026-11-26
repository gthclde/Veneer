package io.github.gthclde.veneer.feed

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException
import java.util.concurrent.TimeUnit

/**
 * Plain HTTPS requests to YouTube outside Gecko (brainstorm Q7): the channel RSS feed and, for
 * handle links, the channel page. No cookie jar, so nothing is stored or sent back; only the
 * "reject all" consent choice is sent, which keeps EU visitors from being redirected to the
 * consent page.
 */
class YouTubeHttp(val client: OkHttpClient = defaultClient()) {

    suspend fun fetchFeed(channelId: String): RssFeed = withContext(Dispatchers.IO) {
        get("https://www.youtube.com/feeds/videos.xml?channel_id=$channelId") { body -> RssParser.parse(body.byteStream()) }
    }

    /**
     * The RSS feed of a playlist. Every channel has automatic upload lists: `UULF…` (videos
     * without Shorts and live streams) and `UUSH…` (Shorts), named after the channel ID.
     */
    suspend fun fetchPlaylistFeed(playlistId: String): RssFeed = withContext(Dispatchers.IO) {
        get("https://www.youtube.com/feeds/videos.xml?playlist_id=$playlistId") { body -> RssParser.parse(body.byteStream()) }
    }

    /** The channel ID behind a handle or legacy path, read from the channel page. */
    suspend fun resolveChannelId(path: String): String? = withContext(Dispatchers.IO) {
        get("https://www.youtube.com$path") { body -> ChannelLinks.channelIdFromPage(body.string()) }
    }

    private fun <T> get(url: String, read: (okhttp3.ResponseBody) -> T): T {
        val request = Request.Builder()
            .url(url)
            .header("Cookie", CONSENT_COOKIE)
            .header("Accept-Language", "en")
            .build()
        client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) throw IOException("HTTP ${response.code} for $url")
            return read(response.body)
        }
    }

    companion object {
        private const val CONSENT_COOKIE = "SOCS=CAI"

        /** Shared with the image loader (thumbnails); no cookies, modest timeouts. */
        fun defaultClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(20, TimeUnit.SECONDS)
            .build()
    }
}
