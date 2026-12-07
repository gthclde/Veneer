package io.github.gthclde.veneer.web

import io.github.gthclde.veneer.web.CommentLink.Target
import org.junit.Assert.assertEquals
import org.junit.Test

class DescriptionLinksTest {
    private fun targets(text: String, videoId: String? = "self0000000") =
        DescriptionLinks.find(text, videoId).map { text.substring(it.start, it.end) to it.target }

    @Test
    fun youTubeAddressesOpenInTheApp() {
        val text = "Part 1: https://www.youtube.com/watch?v=dQw4w9WgXcQ&t=42s\n" +
            "Short: https://youtu.be/abcdefghijk.\n" +
            "Channel (https://www.youtube.com/channel/UCsXVk37bltHxD1rDPwtNM8Q)\n" +
            "Playlist: https://www.youtube.com/playlist?list=PLFs4vir_WsTwEd-nJgVJCZPNL3HALHHpF, enjoy"
        assertEquals(
            listOf(
                "https://www.youtube.com/watch?v=dQw4w9WgXcQ&t=42s" to Target.Video("dQw4w9WgXcQ", 42),
                "https://youtu.be/abcdefghijk" to Target.Video("abcdefghijk", null),
                "https://www.youtube.com/channel/UCsXVk37bltHxD1rDPwtNM8Q" to Target.Channel("UCsXVk37bltHxD1rDPwtNM8Q"),
                "https://www.youtube.com/playlist?list=PLFs4vir_WsTwEd-nJgVJCZPNL3HALHHpF" to Target.Playlist("PLFs4vir_WsTwEd-nJgVJCZPNL3HALHHpF"),
            ),
            targets(text),
        )
    }

    @Test
    fun otherAddressesOpenInTheBrowser() {
        assertEquals(
            listOf("https://example.org/a?b=c" to Target.Web("https://example.org/a?b=c"), "https://www.youtube.com/@kurzgesagt" to Target.Web("https://www.youtube.com/@kurzgesagt")),
            targets("Sources: https://example.org/a?b=c! More: https://www.youtube.com/@kurzgesagt", videoId = null),
        )
    }

    @Test
    fun timestampsSeekInTheVideoItself() {
        assertEquals(
            listOf(
                "0:00" to Target.Video("self0000000", 0),
                "12:34" to Target.Video("self0000000", 754),
                "1:02:03" to Target.Video("self0000000", 3723),
                // An address stays one link, without the time-like part inside it.
                "https://x.org/1:23" to Target.Web("https://x.org/1:23"),
            ),
            targets("0:00 Intro\n12:34 Main part\n1:02:03 End\nNot times: 12:75, 3.14:15, 1:2, https://x.org/1:23"),
        )
        // Channel and playlist descriptions have no video to seek in.
        assertEquals(emptyList<Pair<String, Target>>(), targets("0:00 Intro", videoId = null))
    }
}
