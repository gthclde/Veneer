package io.github.gthclde.veneer.player

import io.github.gthclde.veneer.web.CommentsEntry
import io.github.gthclde.veneer.web.WebClient
import io.github.gthclde.veneer.web.YtJson
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class VideoDetailsTest {

    private fun parse(json: String) = VideoDetails.parse(YtJson.parser.parseToJsonElement(json))

    @Test
    fun `reads description, counts, date, chapters and related videos`() {
        val details = parse(
            """{"hasPlayerResponse":true,"description":"Line one\nLine two","viewCount":1234567,
              "publishDate":"2026-11-12T08:00:04-08:00",
              "chapters":[{"title":"Outro","at":"12:30","start":750},{"title":"Intro","at":"0:00","start":0},
                          {"title":"Middle","at":"5:01"},{"title":"Intro","at":"0:00","start":0}],
              "related":[{"lockupViewModel":{"contentId":"abcdefghijk","contentType":"LOCKUP_CONTENT_TYPE_VIDEO",
                "metadata":{"lockupMetadataViewModel":{"title":{"content":"Next"}}}}}]}""",
        )!!
        assertEquals("Line one\nLine two", details.description)
        assertEquals(1234567L, details.viewCount)
        assertEquals(LocalDate.of(2026, 11, 12), details.publishDate)
        assertEquals(listOf(Chapter("Intro", 0), Chapter("Middle", 301), Chapter("Outro", 750)), details.chapters)
        assertEquals(listOf("abcdefghijk"), details.related.map { it.id })
    }

    @Test
    fun `reads the likes, exact or short, and nothing when hidden`() {
        val exact = parse("""{"hasPlayerResponse":true,"likes":{"count":12408,"text":"12K","source":"microformat"}}""")!!
        assertEquals(12408L, exact.likeCount)
        assertEquals("microformat", exact.likeSource)
        val short = parse("""{"hasPlayerResponse":true,"likes":{"count":null,"text":"12K","source":"button"}}""")!!
        assertNull(short.likeCount)
        assertEquals("12K", short.likeText)
        val hidden = parse("""{"hasPlayerResponse":true,"likes":null}""")!!
        assertNull(hidden.likeCount)
        assertNull(hidden.likeText)
    }

    @Test
    fun `reads the channel's picture, with a scheme when the page left it out`() {
        val full = parse("""{"hasPlayerResponse":true,"channelAvatar":"https://yt3.example/a=s176"}""")!!
        assertEquals("https://yt3.example/a=s176", full.channelAvatar)
        val bare = parse("""{"hasPlayerResponse":true,"channelAvatar":"//yt3.example/a=s176"}""")!!
        assertEquals("https://yt3.example/a=s176", bare.channelAvatar)
        assertNull(parse("""{"hasPlayerResponse":true,"channelAvatar":null}""")!!.channelAvatar)
    }

    @Test
    fun `lists that do not start at zero are not chapters`() {
        val details = parse("""{"hasPlayerResponse":true,"chapters":[{"title":"Key moment","at":"3:00"}]}""")!!
        assertTrue(details.chapters.isEmpty())
        assertNull(details.viewCount)
        assertNull(details.publishDate)
    }

    @Test
    fun `no player data means no details`() {
        assertNull(parse("""{"hasPlayerResponse":false}"""))
    }

    @Test
    fun `subtitle tracks and storyboard`() {
        val details = parse(
            """{"hasPlayerResponse":true,"captions":[{"languageCode":"en","name":"English","kind":null},
              {"languageCode":"de","name":"German (auto-generated)","kind":"asr"},{"name":"broken"}],
              "storyboard":"https://i.ytimg.com/sb/x/storyboard3_L${'$'}L/${'$'}N.jpg?sqp=a|48#27#100#10#10#0#default#rs${'$'}A"}""",
        )!!
        assertEquals(listOf(CaptionTrack("en", "English", false), CaptionTrack("de", "German (auto-generated)", true)), details.captions)
        assertEquals(1, details.storyboard!!.levels.size)
    }

    @Test
    fun `comment tokens and the page's client`() {
        val details = parse(
            """{"hasPlayerResponse":true,"visitorData":"visitor",
              "comments":{"count":"10M","top":"tokenTop","newest":"tokenNew","message":null},
              "client":{"name":"WEB","version":"2.20261202.00.00","hl":"de","gl":"DE","visitorData":null,"nameId":"1"}}""",
        )!!
        assertEquals(CommentsEntry("10M", "tokenTop", "tokenNew", null), details.comments)
        assertEquals(WebClient("WEB", "1", "2.20261202.00.00", "de", "DE", "visitor"), details.client)
    }

    @Test
    fun `comments turned off keep the page's message, a page without them has none`() {
        val off = parse("""{"hasPlayerResponse":true,"comments":{"count":null,"top":null,"newest":null,"message":"Comments are turned off."}}""")!!
        assertEquals(CommentsEntry(null, null, null, "Comments are turned off."), off.comments)
        assertNull(parse("""{"hasPlayerResponse":true,"comments":{"top":null}}""")!!.comments)
        assertNull(parse("""{"hasPlayerResponse":true}""")!!.comments)
    }
}
