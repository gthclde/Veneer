package io.github.gthclde.veneer.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class YouTubeLinksTest {
    private val id = "dQw4w9WgXcQ"

    @Test
    fun commonLinkShapes() {
        listOf(
            "https://www.youtube.com/watch?v=$id",
            "https://youtube.com/watch?feature=share&v=$id",
            "http://m.youtube.com/watch?v=$id&list=PL123",
            "https://music.youtube.com/watch?v=$id",
            "https://youtu.be/$id",
            "https://youtu.be/$id?si=abcdef",
            "https://www.youtube.com/shorts/$id",
            "https://www.youtube.com/live/$id?feature=share",
            "https://www.youtube.com/embed/$id",
            "https://www.youtube-nocookie.com/embed/$id",
            id,
            "  $id  ",
        ).forEach { assertEquals(it, VideoLink(id), YouTubeLinks.parse(it)) }
    }

    @Test
    fun startTime() {
        assertEquals(VideoLink(id, 90), YouTubeLinks.parse("https://youtu.be/$id?t=90"))
        assertEquals(VideoLink(id, 90), YouTubeLinks.parse("https://www.youtube.com/watch?v=$id&t=1m30s"))
        assertEquals(VideoLink(id, 3723), YouTubeLinks.parse("https://www.youtube.com/watch?v=$id#t=1h2m3s"))
        assertEquals(VideoLink(id, 42), YouTubeLinks.parse("https://www.youtube.com/embed/$id?start=42"))
        assertEquals(VideoLink(id, null), YouTubeLinks.parse("https://youtu.be/$id?t=soon"))
    }

    @Test
    fun linkInsideSharedText() {
        assertEquals(VideoLink(id), YouTubeLinks.parse("Look at this: https://youtu.be/$id."))
        assertEquals(VideoLink(id), YouTubeLinks.parse("\"Never Gonna Give You Up\" (https://www.youtube.com/watch?v=$id)"))
    }

    @Test
    fun rejectsOtherLinks() {
        assertNull(YouTubeLinks.parse("https://example.com/watch?v=$id"))
        assertNull(YouTubeLinks.parse("https://www.youtube.com/watch?v=short"))
        assertNull(YouTubeLinks.parse("https://www.youtube.com/@channel"))
        assertNull(YouTubeLinks.parse("https://www.youtube.com/playlist?list=PL123"))
        assertNull(YouTubeLinks.parse("just some text"))
        assertNull(YouTubeLinks.parse(""))
    }

    @Test
    fun timeFormats() {
        assertEquals(0L, YouTubeLinks.parseTime("0"))
        assertEquals(75L, YouTubeLinks.parseTime("75s"))
        assertEquals(120L, YouTubeLinks.parseTime("2m"))
        assertNull(YouTubeLinks.parseTime(""))
        assertNull(YouTubeLinks.parseTime("-5"))
    }
}
