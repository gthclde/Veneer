package io.github.gthclde.veneer.feed

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ChannelLinksTest {
    private val id = "UCuAXFkgsw1L7xaCfnd5JJOw"

    @Test
    fun channelIdLinks() {
        listOf(
            "https://www.youtube.com/channel/$id",
            "https://m.youtube.com/channel/$id/videos",
            "youtube channel: https://youtube.com/channel/$id?si=x",
            id,
        ).forEach { assertEquals(it, ChannelRef.Id(id), ChannelLinks.parse(it)) }
    }

    @Test
    fun handlesAndLegacyPaths() {
        assertEquals(ChannelRef.Path("/@RickAstleyYT"), ChannelLinks.parse("https://www.youtube.com/@RickAstleyYT/videos"))
        assertEquals(ChannelRef.Path("/@RickAstleyYT"), ChannelLinks.parse("@RickAstleyYT"))
        assertEquals(ChannelRef.Path("/c/Someone"), ChannelLinks.parse("https://www.youtube.com/c/Someone"))
        assertEquals(ChannelRef.Path("/user/Someone"), ChannelLinks.parse("https://www.youtube.com/user/Someone/featured"))
    }

    @Test
    fun notAChannel() {
        assertNull(ChannelLinks.parse("https://www.youtube.com/watch?v=dQw4w9WgXcQ"))
        assertNull(ChannelLinks.parse("https://example.com/channel/$id"))
        assertNull(ChannelLinks.parse("https://www.youtube.com/channel/short"))
        assertNull(ChannelLinks.parse("@"))
        assertNull(ChannelLinks.parse("hello world"))
    }

    @Test
    fun idFromChannelPage() {
        val html = """<html><head><link rel="canonical" href="https://www.youtube.com/channel/$id"></head>
            <body>"channelId":"UCxxxxxxxxxxxxxxxxxxxxxx" ... "externalId":"$id"</body></html>"""
        assertEquals(id, ChannelLinks.channelIdFromPage(html))
        assertEquals(id, ChannelLinks.channelIdFromPage("""..."externalId":"$id"..."""))
        assertNull(ChannelLinks.channelIdFromPage("""<html>"channelId":"$id"</html>"""))
    }
}
