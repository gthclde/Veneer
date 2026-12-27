package io.github.gthclde.veneer.web

import kotlinx.serialization.json.JsonElement
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Fixtures are real `ytInitialData` from 2026-11-26 (search "kurzgesagt", the Kurzgesagt
 * channel's Videos tab) and 2026-12-03 (Kurzgesagt's Shorts tab and its missing Live tab,
 * Lofi Girl's Live tab), with tracking and menu data stripped to keep them small.
 */
class PageParsersTest {

    private fun fixture(name: String): JsonElement {
        val text = javaClass.getResourceAsStream("/youtube/$name.json")!!.bufferedReader().readText()
        return YtJson.parser.parseToJsonElement(text)
    }

    @Test
    fun `search results keep videos and channels in page order and skip shelves`() {
        val page = PageParsers.searchPage(fixture("search"))
        val channels = page.items.filterIsInstance<SearchItem.Channel>().map { it.channel }
        val videos = page.items.filterIsInstance<SearchItem.Video>().map { it.video }

        assertEquals(listOf("UCsXVk37bltHxD1rDPwtNM8Q", "UCwRH985XgMYXQ6NxXDo8npw", "UCq8ZAAsI89IoJ-fn1gYpO3g"), channels.map { it.id })
        assertEquals(14, videos.size)
        // The "Latest from …" shelf video is not part of the results.
        assertFalse(videos.any { it.id == "fEjvSbI_PT4" })
        assertNotNull(page.continuation)
    }

    @Test
    fun `search video carries channel, duration and YouTube's wording`() {
        val video = PageParsers.searchPage(fixture("search")).items
            .filterIsInstance<SearchItem.Video>().first { it.video.id == "yDAAlojz8NU" }.video
        assertEquals("This Is the Scariest Place in The Universe", video.title)
        assertEquals("UCsXVk37bltHxD1rDPwtNM8Q", video.channelId)
        assertEquals("Kurzgesagt – In a Nutshell", video.channelName)
        assertEquals(9 * 60 + 14L, video.durationSeconds)
        assertEquals("8.7 million views", video.viewsText)
        assertEquals("8mo ago", video.publishedText)
        assertFalse(video.isLive)
        assertFalse(video.isShort)
    }

    @Test
    fun `search channel tells handle and subscribers apart`() {
        val channel = PageParsers.searchPage(fixture("search")).items
            .filterIsInstance<SearchItem.Channel>().first().channel
        assertEquals("Kurzgesagt – In a Nutshell", channel.name)
        assertEquals("@kurzgesagt", channel.handle)
        assertEquals("25.8 million subscribers", channel.subscribersText)
        assertTrue(channel.avatarUrl!!.startsWith("https://yt3."))
    }

    @Test
    fun `channel page read as the app asks for it, by tab, has the videos`() {
        // The app asks for the tab it shows; the saved page once lacked the tab's link, and the
        // review screenshot showed an empty channel for days without a test noticing.
        assertEquals(30, PageParsers.channelPage(fixture("channel"), "videos")!!.videos.size)
        assertTrue(PageParsers.channelPage(fixture("channel"), "streams")!!.videos.isEmpty())
    }

    @Test
    fun `channel counts told apart by icons only are read with their icons and words`() {
        // Since December 2026 the header has "12.7K1.9K" in one part, with a video icon between.
        val page = PageParsers.channelPage(fixture("channel-icon-counts"))!!
        assertEquals("@seminarschlossbogenhofen", page.channel.handle)
        assertEquals(
            listOf(
                ChannelStat("12.7K", ChannelStat.Icon.Subscribers, "12.7 thousand subscribers"),
                ChannelStat("1.9K", ChannelStat.Icon.Videos, "1.9K videos"),
            ),
            page.stats,
        )
    }

    @Test
    fun `a German spoken label that does not split goes whole with the first count`() {
        // "12.700 Abonnenten und 1940 Videos": joined with "und", not a comma.
        val page = PageParsers.channelPage(fixture("channel-icon-counts-de"))!!
        assertEquals(
            listOf(
                ChannelStat("12.700", ChannelStat.Icon.Subscribers, "12.700 Abonnenten und 1940 Videos"),
                ChannelStat("1940", ChannelStat.Icon.Videos, ""),
            ),
            page.stats,
        )
    }

    @Test
    fun `channel page reads header and the Videos tab`() {
        val page = PageParsers.channelPage(fixture("channel"))!!
        assertEquals("UCsXVk37bltHxD1rDPwtNM8Q", page.channel.id)
        assertEquals("Kurzgesagt – In a Nutshell", page.channel.name)
        assertEquals("@kurzgesagt", page.channel.handle)
        assertEquals(listOf(ChannelStat("25.8M subscribers"), ChannelStat("402 videos")), page.stats)
        assertTrue(page.description!!.startsWith("Animation videos explaining things"))
        assertNotNull(page.bannerUrl)
        assertEquals(30, page.videos.size)
        // The grid's own "load more" token, not one of the sort chips' (Latest, Popular,
        // Oldest), which come after it in the page data.
        assertTrue(page.continuation!!.startsWith("4qmFsgK5CxIYVUNzWFZrMzdibHRIeEQxckRQd3ROTThRGpwL"))

        val first = page.videos.first()
        assertEquals("fEjvSbI_PT4", first.id)
        assertEquals("Dying Is Complicated", first.title)
        assertEquals(14 * 60L, first.durationSeconds)
        assertEquals("6.4 million views", first.viewsText)
        assertEquals("2 weeks ago", first.publishedText)
        // Channel pages do not repeat the channel on every item; it comes from the header.
        assertEquals("UCsXVk37bltHxD1rDPwtNM8Q", first.channelId)
        assertEquals("Kurzgesagt – In a Nutshell", first.channelName)
    }

    @Test
    fun `a channel video made with other channels keeps its views and age`() {
        // As the NASA channel's Videos tab sent it on 2026-12-13 (menu and images stripped).
        val lockup = YtJson.parser.parseToJsonElement(
            """{"contentId":"abcdefghijk","contentType":"LOCKUP_CONTENT_TYPE_VIDEO",
              "metadata":{"lockupMetadataViewModel":{"title":{"content":"Thanksgiving Message"},
                "metadata":{"contentMetadataViewModel":{"metadataRows":[{"metadataParts":[
                  {"text":{"content":"NASA"}},{"text":{"content":"and NASA Johnson"}},
                  {"text":{"content":"91K"},"accessibilityLabel":"91 thousand views"},
                  {"text":{"content":"2w ago"},"accessibilityLabel":"2 weeks ago"}]}],"delimiter":" "}}}}}""",
        )
        val channel = RemoteChannel("UCLA_DiR1FfKNvjuUpBHmylQ", "NASA", null, null, null)
        val video = PageParsers.lockup(lockup, channel)!!
        assertEquals("91 thousand views", video.viewsText)
        assertEquals("2 weeks ago", video.publishedText)
        assertEquals("NASA", video.channelName)
    }

    @Test
    fun `initial data is found in the page and strings with braces do not confuse it`() {
        val html = """<script>var ytInitialData = {"a":"}{\"x","b":{"c":[1,2]}};</script><script>var other = {};</script>"""
        val data = PageParsers.initialData(html)!!
        assertEquals("}{\"x", data["a"].string)
        assertEquals(2, data.at("b", "c").array.size)
        assertNull(PageParsers.initialData("<html>no data</html>"))
    }

    @Test
    fun `durations`() {
        assertEquals(554L, PageParsers.parseDuration("9:14"))
        assertEquals(3723L, PageParsers.parseDuration("1:02:03"))
        assertNull(PageParsers.parseDuration("LIVE"))
        assertNull(PageParsers.parseDuration("SHORTS"))
        assertNull(PageParsers.parseDuration("12"))
    }

    @Test
    fun `suggestions are read from the JSONP answer`() {
        val response = """window.google.ac.h(["münch",[["münchen",0,[512,433]],["münchen flughafen",0,[512]],["münchen",0,[]]],{"k":1,"q":"x"}])"""
        assertEquals(listOf("münchen", "münchen flughafen"), PageParsers.suggestions(response))
        assertEquals(emptyList<String>(), PageParsers.suggestions("garbage"))
    }

    @Test
    fun `related videos accept both item shapes`() {
        val lockup = YtJson.parser.parseToJsonElement(
            """{"lockupViewModel":{"contentId":"abcdefghijk","contentType":"LOCKUP_CONTENT_TYPE_VIDEO",
              "contentImage":{"thumbnailViewModel":{"overlays":[{"thumbnailBottomOverlayViewModel":{"badges":[{"thumbnailBadgeViewModel":{"text":"1:01:01"}}]}}]}},
              "metadata":{"lockupMetadataViewModel":{"title":{"content":"A talk"},
                "image":{"decoratedAvatarViewModel":{"x":{"browseEndpoint":{"browseId":"UCaaaaaaaaaaaaaaaaaaaaaa"}}}},
                "metadata":{"contentMetadataViewModel":{"metadataRows":[
                  {"metadataParts":[{"text":{"content":"Some Channel"}}]},
                  {"metadataParts":[{"text":{"content":"1.2K views"}},{"text":{"content":"3 days ago"}}]}]}}}}}}""",
        )
        val compact = YtJson.parser.parseToJsonElement(
            """{"compactVideoRenderer":{"videoId":"bbbbbbbbbbb","title":{"simpleText":"Old shape"},
              "longBylineText":{"runs":[{"text":"Other","navigationEndpoint":{"browseEndpoint":{"browseId":"UCbbbbbbbbbbbbbbbbbbbbbb"}}}]},
              "lengthText":{"simpleText":"4:05"}}}""",
        )
        val playlist = YtJson.parser.parseToJsonElement("""{"lockupViewModel":{"contentId":"PLx","contentType":"LOCKUP_CONTENT_TYPE_PLAYLIST"}}""")
        val related = PageParsers.relatedVideos(listOf(lockup, compact, playlist))
        assertEquals(listOf("abcdefghijk", "bbbbbbbbbbb"), related.map { it.id })
        assertEquals("Some Channel", related[0].channelName)
        assertEquals("UCaaaaaaaaaaaaaaaaaaaaaa", related[0].channelId)
        assertEquals(3661L, related[0].durationSeconds)
        assertEquals("1.2K views", related[0].viewsText)
        assertEquals("3 days ago", related[0].publishedText)
        assertEquals("UCbbbbbbbbbbbbbbbbbbbbbb", related[1].channelId)
        assertEquals(245L, related[1].durationSeconds)
    }

    @Test
    fun `web client settings come from the page, without IP address or user agent`() {
        val html = """<script>ytcfg.set({"INNERTUBE_CONTEXT":{"client":{"hl":"de","gl":"DE","remoteHost":"203.0.113.7",
            "visitorData":"Cgt2aXNpdG9y","userAgent":"Mozilla/5.0","clientName":"WEB","clientVersion":"2.20261125.00.00"}},
            "INNERTUBE_CONTEXT_CLIENT_NAME":1,"OTHER":{}});</script>"""
        assertEquals(
            WebClient(name = "WEB", nameId = "1", version = "2.20261125.00.00", hl = "de", gl = "DE", visitorData = "Cgt2aXNpdG9y"),
            PageParsers.webClient(html),
        )
        assertNull(PageParsers.webClient("<html></html>"))
    }

    @Test
    fun `search continuation appends videos and channels and passes on the next token`() {
        val data = YtJson.parser.parseToJsonElement(
            """{"onResponseReceivedCommands":[{"appendContinuationItemsAction":{"continuationItems":[
              {"itemSectionRenderer":{"contents":[
                {"videoRenderer":{"videoId":"aaaaaaaaaaa","title":{"runs":[{"text":"More"}]},"lengthText":{"simpleText":"1:00"},
                  "ownerText":{"runs":[{"text":"Chan","navigationEndpoint":{"browseEndpoint":{"browseId":"UCcccccccccccccccccccccc"}}}]}}},
                {"shelfRenderer":{"title":{"simpleText":"People also watched"}}},
                {"channelRenderer":{"channelId":"UCdddddddddddddddddddddd","title":{"simpleText":"Other"}}}]}},
              {"continuationItemRenderer":{"continuationEndpoint":{"continuationCommand":{"token":"NEXT"}}}}]}}]}""",
        )
        val page = PageParsers.continuation(data)
        assertEquals(listOf("v:aaaaaaaaaaa", "c:UCdddddddddddddddddddddd"), page.items.map { with(PageParsers) { it.key } })
        assertEquals("NEXT", page.continuation)
    }

    @Test
    fun `channel continuation fills in the channel and ends without a token`() {
        val channel = RemoteChannel("UCeeeeeeeeeeeeeeeeeeeeee", "Chan", null, null, null)
        val data = YtJson.parser.parseToJsonElement(
            """{"onResponseReceivedActions":[{"appendContinuationItemsAction":{"continuationItems":[
              {"richItemRenderer":{"content":{"lockupViewModel":{"contentId":"bbbbbbbbbbb","contentType":"LOCKUP_CONTENT_TYPE_VIDEO",
                "metadata":{"lockupMetadataViewModel":{"title":{"content":"Old one"},"metadata":{"contentMetadataViewModel":{"metadataRows":[
                  {"metadataParts":[{"text":{"content":"1M views"}},{"text":{"content":"3 years ago"}}]}]}}}}}}}}]}}]}""",
        )
        val page = PageParsers.continuation(data, channel)
        val video = (page.items.single() as SearchItem.Video).video
        assertEquals("bbbbbbbbbbb", video.id)
        assertEquals("UCeeeeeeeeeeeeeeeeeeeeee", video.channelId)
        assertEquals("Chan", video.channelName)
        assertEquals("3 years ago", video.publishedText)
        assertNull(page.continuation)
    }

    @Test
    fun `stream state from the watch page`() {
        fun info(json: String) = PageParsers.liveInfo(YtJson.parser.parseToJsonElement(json))
        val upcoming = info(
            """{"playabilityStatus":{"status":"LIVE_STREAM_OFFLINE","liveStreamability":{"liveStreamabilityRenderer":{"offlineSlate":
              {"liveStreamOfflineSlateRenderer":{"scheduledStartTime":"1795965900"}}}}},
              "videoDetails":{"isLiveContent":true,"isUpcoming":true},"microformat":{"playerMicroformatRenderer":{}}}""",
        )!!
        assertEquals("upcoming", upcoming.status)
        assertEquals(1_795_965_900_000L, upcoming.startAt)

        val live = info(
            """{"playabilityStatus":{"status":"OK"},"videoDetails":{"isLiveContent":true,"isLive":true},
              "microformat":{"playerMicroformatRenderer":{"liveBroadcastDetails":{"isLiveNow":true,"startTimestamp":"2026-11-27T14:00:05+00:00"}}}}""",
        )!!
        assertEquals("live", live.status)
        assertEquals(1_795_788_005_000L, live.startAt)

        val ended = info(
            """{"playabilityStatus":{"status":"OK"},"videoDetails":{"isLiveContent":true,"lengthSeconds":"2791"},
              "microformat":{"playerMicroformatRenderer":{"liveBroadcastDetails":{"isLiveNow":false,
                "startTimestamp":"2026-11-26T12:30:00-08:00","endTimestamp":"2026-11-26T13:16:31-08:00"}}}}""",
        )!!
        assertEquals("ended", ended.status)
        assertEquals(1_795_725_000_000L, ended.startAt)
        assertEquals(2791L, ended.durationSeconds)

        assertEquals("none", info("""{"playabilityStatus":{"status":"OK"},"videoDetails":{"isLiveContent":false}}""")!!.status)
        assertNull("bot check: unknown", info("""{"playabilityStatus":{"status":"LOGIN_REQUIRED"},"videoDetails":{}}"""))
    }

    @Test
    fun `official channel card in search results is a channel`() {
        val card = fixture("official-card")
        val page = PageParsers.searchPage(
            YtJson.parser.parseToJsonElement(
                """{"contents":{"twoColumnSearchResultsRenderer":{"primaryContents":{"sectionListRenderer":{"contents":[{"itemSectionRenderer":{"contents":[$card]}}]}}}}}""",
            ),
        )
        val channel = (page.items.single() as SearchItem.Channel).channel
        assertEquals("UCsXVk37bltHxD1rDPwtNM8Q", channel.id)
        assertEquals("Kurzgesagt – In a Nutshell", channel.name)
        assertEquals("@kurzgesagt", channel.handle)
        assertEquals("25.8M subscribers", channel.subscribersText)
        assertTrue(channel.avatarUrl!!.startsWith("https://"))
    }

    /**
     * Search results in the newer list format with the channel inside the picture's avatar stack
     * and a description snippet as a row of its own (December 2026; once all 18 results of the
     * smoke test came without a channel name).
     */
    @Test
    fun `search lockup with the channel in the avatar stack`() {
        val video = PageParsers.lockup(fixture("search-lockup"))!!
        assertEquals("Kurzgesagt – In a Nutshell", video.channelName)
        assertEquals("UCsXVk37bltHxD1rDPwtNM8Q", video.channelId)
        assertEquals("4,7 Millionen Aufrufe", video.viewsText)
        assertEquals("vor 1 Tag", video.publishedText)
        assertEquals("Something Is Very Wrong Inside Neptune", video.title)
    }

    @Test
    fun `channel Shorts tab lists Shorts with title and views`() {
        val page = PageParsers.channelPage(fixture("channel-shorts"), tab = "shorts")!!
        assertEquals(48, page.videos.size)
        val first = page.videos.first()
        assertEquals("3X0UcSRQOY4", first.id)
        assertEquals("Something in Your Kitchen Could Save Millions of Lives!", first.title)
        assertEquals("272K views", first.viewsText)
        assertTrue(first.isShort)
        assertEquals("UCsXVk37bltHxD1rDPwtNM8Q", first.channelId)
        assertNotNull(page.continuation)
        assertFalse(page.isLive)
    }

    @Test
    fun `channel Live tab lists streams on air first with their viewers`() {
        val page = PageParsers.channelPage(fixture("channel-streams"), tab = "streams")!!
        val live = page.videos.filter { it.isLive }
        assertEquals(22, live.size)
        assertTrue("the header marks the channel live", page.isLive)
        assertEquals(page.videos.take(22), live)
        assertEquals("8.3 thousand watching", live.first().viewsText)
        assertEquals(18_000L, ViewerCount.parse(live.first { it.id == "rFZHOHl-L8A" }.viewsText))
        val past = page.videos.last()
        assertFalse(past.isLive)
        assertEquals("668 million views", past.viewsText)
    }

    @Test
    fun `a tab the channel does not have gives no items, not the Home tab's`() {
        val page = PageParsers.channelPage(fixture("channel-no-streams"), tab = "streams")!!
        assertEquals("Kurzgesagt – In a Nutshell", page.channel.name)
        assertTrue(page.videos.isEmpty())
        assertNull(page.continuation)
        // Without a tab asked for, the page's items are read as before.
        assertTrue(PageParsers.channelPage(fixture("channel-no-streams"))!!.videos.isNotEmpty())
    }

    @Test
    fun `without Shorts the channels keep their place among the videos`() {
        fun video(id: String) = SearchItem.Video(RemoteVideo(id, id, null, null, null, isLive = false, isShort = false, viewsText = null, publishedText = null))
        fun channel(id: String) = SearchItem.Channel(RemoteChannel(id, id, null, null, null))
        val all = SearchPage(listOf(channel("a"), video("1"), channel("b"), video("short"), video("2"), channel("c")), continuation = "all")
        val videos = SearchPage(listOf(video("1"), video("2"), video("3")), continuation = "videos")
        val merged = videos.withChannelsOf(all)
        assertEquals(listOf(channel("a"), video("1"), channel("b"), video("2"), video("3"), channel("c")), merged.items)
        assertEquals("goes on with the videos", "videos", merged.continuation)
        assertEquals("fewer videos than the place", listOf(channel("a"), channel("b"), channel("c")), SearchPage(emptyList(), null).withChannelsOf(all).items)
    }
}
