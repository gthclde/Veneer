package io.github.gthclde.veneer.feed

import io.github.gthclde.veneer.diagnostics.DebugLog
import io.github.gthclde.veneer.web.ChannelPage
import io.github.gthclde.veneer.web.CommentParsers
import io.github.gthclde.veneer.web.CommentsPage
import io.github.gthclde.veneer.web.LiveInfo
import io.github.gthclde.veneer.web.PageParsers
import io.github.gthclde.veneer.web.PlaylistPage
import io.github.gthclde.veneer.web.RemoteVideo
import io.github.gthclde.veneer.web.SearchItem
import io.github.gthclde.veneer.web.SearchPage
import io.github.gthclde.veneer.web.WebClient
import io.github.gthclde.veneer.web.YtJson
import io.github.gthclde.veneer.web.at
import io.github.gthclde.veneer.web.array
import io.github.gthclde.veneer.web.findFirst
import io.github.gthclde.veneer.web.get
import io.github.gthclde.veneer.web.string
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObjectBuilder
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody.Companion.toRequestBody
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException
import java.net.URLEncoder
import java.util.Locale
import java.util.concurrent.TimeUnit

/**
 * Plain HTTPS requests to YouTube outside Gecko (brainstorm Q7): the channel RSS feed, the
 * search and channel pages (read like the web client reads them, from the page's own data) and
 * search suggestions. No cookie jar, so nothing is stored or sent back; only the "reject all"
 * consent choice is sent, which keeps EU visitors from being redirected to the consent page.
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

    /** The first page of results for [query], in the device language. */
    suspend fun search(query: String): SearchPage = searchPage(query, filter = "")

    /**
     * Like [search], without Shorts: YouTube's own "Videos" filter. Hiding them here instead
     * would leave a video or two per page for searches that find mostly Shorts. That filter
     * drops channels too, so they come from the unfiltered page, asked for at the same time.
     */
    suspend fun searchWithoutShorts(query: String): SearchPage = coroutineScope {
        val all = async {
            try {
                search(query)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                DebugLog.add("search: channels failed: $e")
                null
            }
        }
        val videos = searchPage(query, filter = VIDEOS_ONLY)
        all.await()?.let(videos::withChannelsOf) ?: videos
    }

    private suspend fun searchPage(query: String, filter: String): SearchPage = withContext(Dispatchers.IO) {
        get("https://www.youtube.com/results?search_query=${query.urlEncoded()}$filter", pageLanguage()) { body ->
            val html = body.string()
            PageParsers.searchPage(PageParsers.initialData(html) ?: throw noPageData("search results", html))
                .copy(client = PageParsers.webClient(html))
        }
    }

    /** The channel's header and the newest items of one of its tabs (by default "Videos"). */
    suspend fun channel(channelId: String, tab: ChannelTab = ChannelTab.Videos): ChannelPage = withContext(Dispatchers.IO) {
        get("https://www.youtube.com/channel/$channelId/${tab.path}", pageLanguage()) { body ->
            val html = body.string()
            val data = PageParsers.initialData(html) ?: throw noPageData("channel page", html)
            (PageParsers.channelPage(data, tab.path) ?: throw IOException("Channel page not understood"))
                .copy(client = PageParsers.webClient(html))
        }
    }

    /** A YouTube playlist: its title, owner and the first part of its videos. */
    suspend fun playlist(playlistId: String): PlaylistPage = withContext(Dispatchers.IO) {
        get("https://www.youtube.com/playlist?list=${playlistId.urlEncoded()}", pageLanguage()) { body ->
            val html = body.string()
            val data = PageParsers.initialData(html) ?: throw noPageData("playlist page", html)
            (PageParsers.playlistPage(data, playlistId) ?: throw IOException("Playlist page not understood"))
                .copy(client = PageParsers.webClient(html))
        }
    }

    /** The next part of a playlist. */
    suspend fun playlistMore(page: PlaylistPage): PlaylistPage {
        val token = page.continuation ?: return page
        val client = page.client ?: return page
        val more = PageParsers.continuation(post("browse", token, client))
        val videos = more.items.filterIsInstance<SearchItem.Video>().map { it.video }
        return page.copy(
            videos = (page.videos + videos).distinctBy { it.id },
            continuation = more.continuation.takeIf { videos.isNotEmpty() && it != token },
        )
    }

    /** A video's title and channel, for a video link typed into the search. */
    suspend fun videoFromLink(videoId: String): RemoteVideo = withContext(Dispatchers.IO) {
        val watch = "https://www.youtube.com/watch?v=$videoId"
        get("https://www.youtube.com/oembed?format=json&url=${watch.urlEncoded()}", pageLanguage()) { body ->
            PageParsers.oembedVideo(YtJson.parser.parseToJsonElement(body.string()), videoId)
                ?: throw IOException("oEmbed answer without a title")
        }
    }

    /** The channel's Live tab: its streams, the ones on air now first and marked live. */
    suspend fun channelLive(channelId: String): List<RemoteVideo> = channel(channelId, ChannelTab.Streams).videos

    /**
     * What a video's page says about its stream (upcoming, live, ended, or not a stream), or
     * null when the page gave nothing usable.
     */
    suspend fun liveInfo(videoId: String): LiveInfo? = withContext(Dispatchers.IO) {
        get("https://www.youtube.com/watch?v=$videoId", pageLanguage()) { body ->
            YtJson.assignedObject(body.string(), "ytInitialPlayerResponse")?.let(PageParsers::liveInfo)
        }
    }

    /** The next page of search results (owner's decision 2026-11-26: the web client's own request). */
    suspend fun searchMore(page: SearchPage): SearchPage {
        val token = page.continuation ?: return page
        val client = page.client ?: return page
        val more = PageParsers.continuation(post("search", token, client))
        return page.copy(items = (page.items + more.items).distinctBy { with(PageParsers) { it.key } }, continuation = more.continuation.takeIf { more.items.isNotEmpty() && it != token })
    }

    /** Older videos of a channel, the next part of its Videos tab. */
    suspend fun channelMore(page: ChannelPage): ChannelPage {
        val token = page.continuation ?: return page
        val client = page.client ?: return page
        val more = PageParsers.continuation(post("browse", token, client), page.channel)
        val videos = more.items.filterIsInstance<SearchItem.Video>().map { it.video }
        return page.copy(
            videos = (page.videos + videos).distinctBy { it.id },
            continuation = more.continuation.takeIf { videos.isNotEmpty() && it != token },
        )
    }

    /**
     * Comments or replies for a token from the watch page or an earlier answer (issue #3). The
     * same request the page makes when its comment section scrolls into view.
     */
    suspend fun comments(token: String, client: WebClient): CommentsPage =
        CommentParsers.page(post("next", token, client))

    /**
     * The first comments token of a video, asked for the way the watch page itself is built.
     * The app reads it from the playing page instead (content.js `readComments`); this is for
     * the smoke test, which has no page.
     */
    internal suspend fun firstCommentsToken(videoId: String, client: WebClient): String? {
        val data = post("next", client) { put("videoId", videoId) }
        val panel = data["engagementPanels"].array.map { it["engagementPanelSectionListRenderer"] }
            .firstOrNull { it["targetId"].string == "engagement-panel-comments-section" }
        return panel.at("header", "engagementPanelTitleHeaderRenderer", "menu").findFirst("continuationCommand")["token"].string
    }

    private suspend fun post(endpoint: String, token: String, client: WebClient): JsonElement =
        post(endpoint, client) { put("continuation", token) }

    /**
     * The request the web client makes when it scrolls to the end of a list: a POST to its own
     * API with the page's continuation token. Same consent cookie as everywhere, no cookie jar.
     */
    private suspend fun post(
        endpoint: String,
        client: WebClient,
        fields: JsonObjectBuilder.() -> Unit,
    ): JsonElement = withContext(Dispatchers.IO) {
        val body = buildJsonObject {
            putJsonObject("context") {
                putJsonObject("client") {
                    put("clientName", client.name)
                    put("clientVersion", client.version)
                    client.hl?.let { put("hl", it) }
                    client.gl?.let { put("gl", it) }
                    client.visitorData?.let { put("visitorData", it) }
                }
            }
            fields()
        }
        val request = Request.Builder()
            .url("https://www.youtube.com/youtubei/v1/$endpoint?prettyPrint=false")
            .post(body.toString().toRequestBody(JSON))
            .header("Cookie", CONSENT_COOKIE)
            .header("Accept-Language", pageLanguage())
            .header("Origin", "https://www.youtube.com")
            .header("X-YouTube-Client-Version", client.version)
            .apply { client.nameId?.let { header("X-YouTube-Client-Name", it) } }
            .apply { client.visitorData?.let { header("X-Goog-Visitor-Id", it) } }
            .build()
        execute(request)
    }

    private fun execute(request: Request): JsonElement =
        this.client.newCall(request).execute().use { response ->
            checkNotBlocked(response)
            if (!response.isSuccessful) throw IOException("HTTP ${response.code} for ${request.url.encodedPath}")
            YtJson.parser.parseToJsonElement(response.body.string())
        }

    /** What YouTube suggests for a partly typed query. Sends only the typed text and language. */
    suspend fun suggestions(typed: String): List<String> = withContext(Dispatchers.IO) {
        val language = Locale.getDefault().language
        val url = "https://suggestqueries-clients6.youtube.com/complete/search?client=youtube&ds=yt" +
            "&hl=${language.urlEncoded()}&q=${typed.urlEncoded()}"
        val request = Request.Builder().url(url).build()
        client.newCall(request).execute().use { response ->
            checkNotBlocked(response)
            if (!response.isSuccessful) throw IOException("HTTP ${response.code} for suggestions")
            PageParsers.suggestions(response.body.string())
        }
    }

    private fun <T> get(url: String, language: String = "en", read: (okhttp3.ResponseBody) -> T): T {
        val request = Request.Builder()
            .url(url)
            .header("Cookie", CONSENT_COOKIE)
            .header("Accept-Language", language)
            .build()
        client.newCall(request).execute().use { response ->
            checkNotBlocked(response)
            if (!response.isSuccessful) throw HttpStatusException(response.code, "HTTP ${response.code} for $url")
            return read(response.body)
        }
    }

    /**
     * A page without YouTube's page data. Says what came instead (title, size, known
     * interstitials), so a log or the smoke test shows whether YouTube changed the page or put
     * a consent or bot-check page in front of it; the latter counts as a block.
     */
    private fun noPageData(what: String, html: String): IOException {
        val title = Regex("""<title[^>]*>([^<]{0,120})""").find(html)?.groupValues?.get(1)?.trim().orEmpty()
        val markers = listOfNotNull(
            "consent form".takeIf { "consent.youtube.com" in html || "consent.google." in html },
            "captcha".takeIf { "recaptcha" in html || "/sorry/" in html },
            "bot check".takeIf { "confirm you" in html && "bot" in html },
        )
        val description = "No page data on $what (title \"$title\", ${html.length} characters" +
            (if (markers.isEmpty()) "" else ", looks like: ${markers.joinToString()}") + ")"
        return if ("captcha" in markers || "bot check" in markers) BlockedByYouTubeException(description) else IOException(description)
    }

    /**
     * YouTube answers addresses it distrusts with Google's "unusual traffic" page (a redirect to
     * google.com/sorry, or HTTP 429). That is a block, not a broken page, and is reported as such.
     */
    private fun checkNotBlocked(response: okhttp3.Response) {
        val url = response.request.url
        if (response.code == 429 || (url.host.endsWith("google.com") && url.encodedPath.startsWith("/sorry"))) {
            throw BlockedByYouTubeException("YouTube sent its unusual-traffic page for ${response.request.url.encodedPath}")
        }
    }

    private fun String.urlEncoded(): String = URLEncoder.encode(this, Charsets.UTF_8)

    /** The device language first, English as the fallback, like a browser would ask. */
    private fun pageLanguage(): String {
        val tag = Locale.getDefault().toLanguageTag()
        return if (tag.startsWith("en")) tag else "$tag,en;q=0.5"
    }

    companion object {
        private const val CONSENT_COOKIE = "SOCS=CAI"
        /** YouTube's search filter "Videos"; Shorts have a filter of their own. */
        private const val VIDEOS_ONLY = "&sp=EgIQAQ%3D%3D"
        private val JSON = "application/json".toMediaType()

        /** Shared with the image loader (thumbnails); no cookies, modest timeouts. */
        fun defaultClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(20, TimeUnit.SECONDS)
            // A redirect to Google's unusual-traffic page is a block: stop there instead of
            // loading Google's page (and sending it the request).
            .addNetworkInterceptor { chain ->
                val response = chain.proceed(chain.request())
                val location = response.header("Location").orEmpty()
                if (response.isRedirect && "/sorry/" in location && "google." in location) {
                    response.close()
                    throw BlockedByYouTubeException("YouTube sent its unusual-traffic page for ${chain.request().url.encodedPath}")
                }
                response
            }
            .build()
    }
}

/** YouTube answered with an error status ([code]), for example 404 for a list that does not exist. */
class HttpStatusException(val code: Int, message: String) : IOException(message)

/** YouTube refused the request from this address (bot check); retrying later or elsewhere helps. */
class BlockedByYouTubeException(message: String) : IOException(message)

/** The tabs of a channel page that Veneer shows. */
enum class ChannelTab(val path: String) { Videos("videos"), Shorts("shorts"), Streams("streams") }
