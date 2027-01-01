package io.github.gthclde.veneer.smoke

import io.github.gthclde.veneer.feed.BlockedByYouTubeException
import io.github.gthclde.veneer.feed.ChannelTab
import io.github.gthclde.veneer.feed.YouTubeHttp
import io.github.gthclde.veneer.web.PageParsers
import io.github.gthclde.veneer.web.SearchItem
import io.github.gthclde.veneer.web.ViewerCount
import io.github.gthclde.veneer.web.YtJson
import io.github.gthclde.veneer.web.array
import io.github.gthclde.veneer.web.at
import io.github.gthclde.veneer.web.findAll
import io.github.gthclde.veneer.web.get
import io.github.gthclde.veneer.web.string
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import okhttp3.Request
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.AssumptionViolatedException
import org.junit.Before
import org.junit.Test
import java.io.IOException

/**
 * Nightly check against live YouTube (Phase 2 step 8): does YouTube still serve what Veneer
 * reads? Uses the app's own request and parsing code. Runs only with -Pveneer.smoke=true
 * (see .github/workflows/smoke.yml).
 *
 * A failure means something changed (a page layout, a feed, a field) and the app likely
 * shows less or nothing there. A skipped test means YouTube refused the request from this
 * machine (bot check, common for data-centre addresses), so it says nothing either way.
 */
class YouTubeSmokeTest {
    private val http = YouTubeHttp()

    @Before
    fun onlyWhenAsked() {
        assumeTrue("smoke tests run only with -Pveneer.smoke=true", System.getProperty("veneer.smoke") == "true")
    }

    /**
     * A refused request is "inconclusive", not "broken". Any other network error is retried
     * once after a pause: YouTube now and then answers a single request oddly (seen once: a
     * channel page without its page data), which says nothing about a lasting change.
     */
    private fun <T> live(block: suspend () -> T): T = try {
        runBlocking {
            try {
                block()
            } catch (e: BlockedByYouTubeException) {
                throw e
            } catch (e: IOException) {
                System.err.println("smoke: retrying once after: $e")
                delay(10_000)
                block()
            }
        }
    } catch (e: BlockedByYouTubeException) {
        throw AssumptionViolatedException("blocked by YouTube: ${e.message}")
    }

    @Test
    fun channelFeedHasEntries() {
        val feed = live { http.fetchFeed(KURZGESAGT) }
        assertTrue("entries", feed.entries.size >= 5)
        assertTrue("channel name", !feed.channelName.isNullOrBlank())
        feed.entries.forEach {
            assertEquals(11, it.videoId.length)
            assertTrue("title", it.title.isNotBlank())
            assertTrue("published", (it.publishedAt ?: 0) > 1_500_000_000_000L)
            assertTrue("short or not is known", it.isShort != null)
            assertTrue("views", (it.views ?: -1) >= 0)
        }
    }

    @Test
    fun videosAndShortsListsHaveEntries() {
        val suffix = KURZGESAGT.removePrefix("UC")
        val videos = live { http.fetchPlaylistFeed("UULF$suffix") }
        assertTrue("videos list", videos.entries.size >= 5)
        assertTrue("videos list has no Shorts", videos.entries.none { it.isShort == true })
        assertTrue("videos list has views", videos.entries.all { (it.views ?: -1) >= 0 })
        val shorts = live { http.fetchPlaylistFeed("UUSH$suffix") }
        assertTrue("shorts list", shorts.entries.isNotEmpty())
        assertTrue("shorts list has only Shorts", shorts.entries.all { it.isShort == true })
    }

    @Test
    fun searchFindsVideosAndChannels() {
        val page = live { http.search("kurzgesagt") }
        val videos = page.items.filterIsInstance<SearchItem.Video>().map { it.video }
        val channels = page.items.filterIsInstance<SearchItem.Channel>().map { it.channel }
        assertTrue("videos: ${videos.size}", videos.size >= 5)
        // Which channels a search shows varies; the full name is tried as well before failing,
        // and a failure lists what kinds of items YouTube sent (a new item shape shows there).
        val foundChannel = channels.any { it.id == KURZGESAGT } ||
            live { http.search("Kurzgesagt – In a Nutshell") }.items.any { it is SearchItem.Channel && it.channel.id == KURZGESAGT }
        assertTrue("the channel, in search results with: ${searchItemKinds("kurzgesagt")}", foundChannel)
        assertTrue("durations", videos.count { it.durationSeconds != null } >= videos.size / 2)
        val unnamed = videos.filter { it.channelName.isNullOrBlank() }
        assertTrue(
            "channel names missing for ${unnamed.size} of ${videos.size}: ${unnamed.take(3).map { it.id }}; " +
                "first one as YouTube sent it: ${unnamed.firstOrNull()?.let { rawSearchItem("kurzgesagt", it.id) }}",
            unnamed.isEmpty(),
        )
        assertTrue("next page", page.hasMore)

        val more = live { http.searchMore(page) }
        assertTrue("load more adds results", more.items.size > page.items.size)
    }

    /** A search that finds almost only Shorts: YouTube's "Videos" filter leaves them out, on later pages too. */
    @Test
    fun searchWithoutShortsHasNone() {
        val page = live { http.searchWithoutShorts("nails") }
        val more = live { http.searchMore(page) }
        val videos = more.items.filterIsInstance<SearchItem.Video>().map { it.video }
        assertTrue("videos: ${videos.size}", videos.size >= 20)
        assertTrue("Shorts: ${videos.filter { it.isShort }.take(3).map { it.id }}", videos.none { it.isShort })
    }

    /**
     * Comments of a video with many (issue #3): the first part, a next part and replies. The app
     * gets the first token from the playing page; here it is asked for the same way.
     */
    @Test
    fun videoHasCommentsAndReplies() {
        val client = live { http.search("kurzgesagt") }.client
        assertNotNull("client data from the search page", client)
        val token = live { http.firstCommentsToken(STABLE_VIDEO, client!!) }
        assertNotNull("comments token", token)
        val page = live { http.comments(token!!, client!!) }
        assertTrue("comments: ${page.comments.size}", page.comments.size >= 10)
        assertTrue("authors", page.comments.all { it.author.isNotBlank() })
        // Not all: a comment can be a picture alone (issue #113).
        assertTrue("texts", page.comments.count { it.text.isNotBlank() } >= page.comments.size / 2)
        assertTrue("times", page.comments.count { !it.publishedText.isNullOrBlank() } >= page.comments.size / 2)
        assertTrue("avatars", page.comments.count { it.avatarUrl?.startsWith("https://") == true } >= page.comments.size / 2)
        assertNotNull("next part", page.continuation)

        val more = live { http.comments(page.continuation!!, client!!) }
        assertTrue("more comments: ${more.comments.size}", more.comments.isNotEmpty())

        val thread = page.comments.first { it.repliesToken != null }
        val replies = live { http.comments(thread.repliesToken!!, client!!) }
        assertTrue("replies: ${replies.comments.size}", replies.comments.isNotEmpty())
    }

    @Test
    fun playlistPageHasHeaderAndMore() {
        val page = live { http.playlist(CODING_CHALLENGES) }
        assertEquals("Coding Challenges", page.playlist.title)
        assertEquals("UCvjgXvBlbQiydffZU7m1_aw", page.playlist.channelId)
        assertTrue("videos: ${page.videos.size}", page.videos.size >= 50)
        assertTrue("continues", page.hasMore)
        val more = live { http.playlistMore(page) }
        assertTrue("more: ${more.videos.size}", more.videos.size > page.videos.size)
    }

    @Test
    fun videoLinkHasTitle() {
        val video = live { http.videoFromLink(STABLE_VIDEO) }
        assertEquals("Me at the zoo", video.title)
        assertEquals("jawed", video.channelName)
    }

    @Test
    fun channelPageHasHeaderAndVideos() {
        val page = live { http.channel(KURZGESAGT) }
        assertTrue("name", page.channel.name.isNotBlank())
        assertTrue("avatar", page.channel.avatarUrl?.startsWith("https://") == true)
        assertTrue("videos: ${page.videos.size}", page.videos.size >= 10)
        assertTrue("durations", page.videos.count { it.durationSeconds != null } >= page.videos.size / 2)
        assertTrue("next page", page.hasMore)

        val more = live { http.channelMore(page) }
        assertTrue("older videos", more.videos.size > page.videos.size)
    }

    /** The channel page's Shorts tab (Kurzgesagt posts Shorts) and a Live tab it does not have. */
    @Test
    fun channelShortsTabAndMissingLiveTab() {
        val shorts = live { http.channel(KURZGESAGT, ChannelTab.Shorts) }
        assertTrue("shorts: ${shorts.videos.size}", shorts.videos.size >= 10)
        assertTrue("all Shorts", shorts.videos.all { it.isShort && it.title.isNotBlank() })
        val streams = live { http.channel(KURZGESAGT, ChannelTab.Streams) }
        assertTrue("no Live tab, no items: ${streams.videos.size}", streams.videos.isEmpty())
    }

    /** Lofi Girl has run 24/7 streams for years; its Live tab must show at least one on air. */
    @Test
    fun liveTabShowsStreamsOnAir() {
        val streams = live { http.channelLive(LOFI_GIRL) }
        val onAir = streams.filter { it.isLive }
        assertTrue("streams on air: ${onAir.size} of ${streams.size}", onAir.isNotEmpty())
        assertTrue("titles", onAir.all { it.title.isNotBlank() })
        // Shown in the feed's Streams tab ("11K watching").
        assertTrue("viewers: ${onAir.map { it.viewsText }}", onAir.all { ViewerCount.parse(it.viewsText) != null })
    }

    @Test
    fun suggestionsArrive() {
        val suggestions = live { http.suggestions("kurzges") }
        assertTrue("suggestions: $suggestions", suggestions.isNotEmpty())
    }

    /**
     * What the player page gives the adapter: playability, separate audio and video formats
     * (the audio-quality rule depends on them), title and related videos.
     */
    @Test
    fun watchPageHasPlayerData() {
        val html = live { fetchWatchPage(STABLE_VIDEO) }
        val player = YtJson.assignedObject(html, "ytInitialPlayerResponse") ?: error("no ytInitialPlayerResponse")
        val status = player.at("playabilityStatus", "status").string
        if (status == "LOGIN_REQUIRED") throw AssumptionViolatedException("bot check on the watch page: ${player.at("playabilityStatus", "reason").string}")
        assertEquals("playable (YouTube's reason: ${player.at("playabilityStatus", "reason").string})", "OK", status)
        assertTrue("title", !player.at("videoDetails", "title").string.isNullOrBlank())
        val mimeTypes = player.at("streamingData", "adaptiveFormats").array.mapNotNull { it["mimeType"].string }
        assertTrue("audio formats", mimeTypes.any { it.startsWith("audio/") })
        assertTrue("video formats", mimeTypes.any { it.startsWith("video/") })

        val data = PageParsers.initialData(html) ?: error("no ytInitialData")
        val secondary = data.at("contents", "twoColumnWatchNextResults", "secondaryResults")
        val related = PageParsers.relatedVideos(
            secondary.findAll("lockupViewModel").map { YtJson.parser.parseToJsonElement("""{"lockupViewModel":$it}""") } +
                secondary.findAll("compactVideoRenderer").map { YtJson.parser.parseToJsonElement("""{"compactVideoRenderer":$it}""") },
        )
        assertTrue("related videos: ${related.size}", related.size >= 5)
    }

    /** Kinds of items in a search page's results, e.g. "videoRenderer×14, lockupViewModel(PLAYLIST)×3". */
    private fun searchItemKinds(query: String): String {
        val request = Request.Builder()
            .url("https://www.youtube.com/results?search_query=" + java.net.URLEncoder.encode(query, Charsets.UTF_8))
            .header("Cookie", "SOCS=CAI")
            .header("Accept-Language", "en")
            .build()
        val html = http.client.newCall(request).execute().use { it.body.string() }
        val data = PageParsers.initialData(html) ?: return "no page data"
        val items = data.at("contents", "twoColumnSearchResultsRenderer", "primaryContents", "sectionListRenderer", "contents").array
            .flatMap { it.at("itemSectionRenderer", "contents").array }
        return items.map { item ->
            val key = (item as? kotlinx.serialization.json.JsonObject)?.keys?.firstOrNull() ?: "?"
            if (key == "lockupViewModel") "$key(${item[key]["contentType"].string?.removePrefix("LOCKUP_CONTENT_TYPE_")})" else key
        }.groupingBy { it }.eachCount().entries.joinToString { "${it.key}×${it.value}" }
    }

    /**
     * The search result for [videoId] as YouTube sent it (shortened), so a failing run shows a
     * new item shape. Its text and titles are left out; only the structure and the short values
     * that name things (keys, ids, short texts) stay.
     */
    private fun rawSearchItem(query: String, videoId: String): String {
        val request = Request.Builder()
            .url("https://www.youtube.com/results?search_query=" + java.net.URLEncoder.encode(query, Charsets.UTF_8))
            .header("Cookie", "SOCS=CAI")
            .header("Accept-Language", "en")
            .build()
        val html = http.client.newCall(request).execute().use { it.body.string() }
        val data = PageParsers.initialData(html) ?: return "no page data"
        val item = data.at("contents", "twoColumnSearchResultsRenderer", "primaryContents", "sectionListRenderer", "contents").array
            .flatMap { it.at("itemSectionRenderer", "contents").array }
            .firstOrNull { it.toString().contains(videoId) } ?: return "not found again"
        // Long URLs, tracking parameters and image lists only make the message long.
        return item.toString()
            .replace(Regex("\"(trackingParams|clickTrackingParams|loggingDirectives|thumbnails?|sources|accessibility)\":(\\{[^{}]*\\}|\\[[^\\[\\]]*\\]|\"[^\"]*\")"), "")
            .take(6000)
    }

    private fun fetchWatchPage(videoId: String): String {
        val request = Request.Builder()
            .url("https://www.youtube.com/watch?v=$videoId")
            .header("Cookie", "SOCS=CAI")
            .header("Accept-Language", "en")
            .build()
        http.client.newCall(request).execute().use { response ->
            val url = response.request.url
            if (response.code == 429 || url.encodedPath.startsWith("/sorry")) throw BlockedByYouTubeException("watch page refused")
            assertTrue("HTTP ${response.code}", response.isSuccessful)
            return response.body.string()
        }
    }

    private companion object {
        /** Kurzgesagt: a large, long-lived channel with both videos and Shorts. */
        const val CODING_CHALLENGES = "PLRqwX-V7Uu6ZiZxtDDRCi6uhfTH4FilpH"
        const val KURZGESAGT = "UCsXVk37bltHxD1rDPwtNM8Q"
        const val LOFI_GIRL = "UCSJ4gkVC6NrvII8umztf0Ow"
        /** "Me at the zoo", the first YouTube video: not going anywhere. */
        const val STABLE_VIDEO = "jNQXAC9IVRw"
    }
}
