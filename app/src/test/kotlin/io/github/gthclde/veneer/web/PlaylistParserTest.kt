package io.github.gthclde.veneer.web

import kotlinx.serialization.json.JsonElement
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Fixtures are real data from 2026-12-04: the page of The Coding Train's "Coding Challenges"
 * playlist (`ytInitialData`) and the answer to its "load more" request, tracking and menu data
 * stripped.
 */
class PlaylistParserTest {

    private fun fixture(name: String): JsonElement {
        val text = javaClass.getResourceAsStream("/youtube/$name.json")!!.bufferedReader().readText()
        return YtJson.parser.parseToJsonElement(text)
    }

    @Test
    fun `playlist page has its header and the first videos`() {
        val page = PageParsers.playlistPage(fixture("playlist"), "PLRqwX-V7Uu6ZiZxtDDRCi6uhfTH4FilpH")!!
        val playlist = page.playlist
        assertEquals("Coding Challenges", playlist.title)
        assertEquals("UCvjgXvBlbQiydffZU7m1_aw", playlist.channelId)
        assertEquals("The Coding Train", playlist.channelName)
        assertEquals("246 videos", playlist.videoCountText)
        assertTrue(playlist.description!!.startsWith("Is it the gravy train"))
        assertTrue(playlist.thumbnailUrl!!.startsWith("https://i.ytimg.com/"))
        assertEquals(100, page.videos.size)
        val first = page.videos.first()
        assertEquals("17WoOqgXsRM", first.id)
        assertEquals(13 * 60 + 54L, first.durationSeconds)
        assertEquals("The Coding Train", first.channelName)
        assertTrue(page.videos.all { it.title.isNotBlank() })
        // The token after the videos, not the later one for the page's other sections.
        assertNotNull(page.continuation)
        assertTrue(page.continuation!!.startsWith("4qmFsgKBARIkVkxQTFJxd1gtVjdVdT"))
    }

    @Test
    fun `the next part comes with a token of the newer shape`() {
        val more = PageParsers.continuation(fixture("playlist-more"))
        val videos = more.items.filterIsInstance<SearchItem.Video>()
        assertEquals(100, videos.size)
        assertNotNull(more.continuation)
    }

    @Test
    fun `a page without a playlist is not one`() {
        assertNull(PageParsers.playlistPage(YtJson.parser.parseToJsonElement("""{"contents":{}}"""), "PLx"))
    }

    @Test
    fun `oEmbed gives a video's title and channel`() {
        val data = YtJson.parser.parseToJsonElement(
            """{"title":"Me at the zoo","author_name":"jawed","author_url":"https://www.youtube.com/@jawed","type":"video"}""",
        )
        val video = PageParsers.oembedVideo(data, "jNQXAC9IVRw")!!
        assertEquals("Me at the zoo", video.title)
        assertEquals("jawed", video.channelName)
        assertNull(PageParsers.oembedVideo(YtJson.parser.parseToJsonElement("{}"), "x"))
    }
}
