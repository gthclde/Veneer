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
 * channel's Videos tab), with tracking and menu data stripped to keep them small.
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
    fun `channel page reads header and the Videos tab`() {
        val page = PageParsers.channelPage(fixture("channel"))!!
        assertEquals("UCsXVk37bltHxD1rDPwtNM8Q", page.channel.id)
        assertEquals("Kurzgesagt – In a Nutshell", page.channel.name)
        assertEquals("@kurzgesagt", page.channel.handle)
        assertEquals("25.8M subscribers • 402 videos", page.statsText)
        assertTrue(page.description!!.startsWith("Animation videos explaining things"))
        assertNotNull(page.bannerUrl)
        assertEquals(30, page.videos.size)
        assertNotNull(page.continuation)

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
}
