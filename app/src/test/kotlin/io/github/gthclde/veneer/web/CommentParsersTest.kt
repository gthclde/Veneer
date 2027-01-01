package io.github.gthclde.veneer.web

import kotlinx.serialization.json.JsonElement
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Fixtures are real answers of `/youtubei/v1/next` from 2026-12-03, with tracking data and
 * unused entities stripped: the top comments of "Me at the zoo" (pinned and hearted), their
 * next part, the replies to the pinned comment, and the top comments of a programming course
 * (time stamps and a web link in the text).
 */
class CommentParsersTest {

    private fun fixture(name: String): JsonElement {
        val text = javaClass.getResourceAsStream("/youtube/$name.json")!!.bufferedReader().readText()
        return YtJson.parser.parseToJsonElement(text)
    }

    @Test
    fun `first page has the count, the comments in order and a token for more`() {
        val page = CommentParsers.page(fixture("comments-pinned"))

        assertEquals("10,642,690 Comments", page.countText)
        assertEquals(20, page.comments.size)
        assertNotNull(page.continuation)
        val pinned = page.comments.first()
        assertEquals("UgzuC3zzpRZkjc5Qzsd4AaABAg", pinned.id)
        assertEquals("@SanDiegoZoo", pinned.author)
        assertEquals("UCC5NfQ6Mf0dq_eEwv4P_hWA", pinned.authorChannelId)
        assertEquals("We're so honored that the first ever YouTube video was filmed here!", pinned.text)
        assertEquals("6 years ago", pinned.publishedText)
        assertEquals("4.8M", pinned.likesText)
        assertEquals(985L, pinned.replyCount)
        assertTrue(pinned.pinned)
        assertTrue(pinned.hearted)
        assertTrue(pinned.verified)
        assertFalse(pinned.byCreator)
        assertTrue(pinned.avatarUrl!!.startsWith("https://yt3.ggpht.com/"))
        assertNotNull(pinned.repliesToken)
        assertFalse(page.comments[1].pinned)
    }

    /** Invented comments in the shape of real answers from 2027-01-01 (issue #174). */
    @Test
    fun `a GIF is read with its size, with or without text`() {
        val comments = CommentParsers.page(fixture("comments-gif")).comments
        assertEquals(listOf("g1", "g2", "g3", "g4"), comments.map { it.id })
        assertEquals("", comments[0].text)
        assertEquals(CommentGif("https://i.ytimg.com/c_exp/g1/498x279_webp_animated_original_aspect_ratio.webp", 498, 279), comments[0].gif)
        assertTrue(comments[1].text.isNotBlank())
        assertEquals(220, comments[1].gif?.width)
        assertNull(comments[2].gif)
    }

    @Test
    fun `the next part is appended without a header`() {
        val page = CommentParsers.page(fixture("comments-more"))

        assertNull(page.countText)
        assertEquals(20, page.comments.size)
        assertNotNull(page.continuation)
        assertTrue(page.comments.all { it.id.isNotEmpty() && it.author.isNotEmpty() })
    }

    @Test
    fun `replies are read without their own replies and with a token for more`() {
        val page = CommentParsers.page(fixture("comments-replies"))

        assertEquals(10, page.comments.size)
        assertNotNull(page.continuation)
        assertTrue(page.comments.all { it.id.startsWith("UgzuC3zzpRZkjc5Qzsd4AaABAg.") })
        assertTrue(page.comments.all { it.repliesToken == null })
    }

    @Test
    fun `time stamps and web links in a comment are tappable`() {
        val page = CommentParsers.page(fixture("comments-links"))

        val course = page.comments.first()
        assertTrue(course.byCreator)
        assertTrue(course.pinned)
        val web = course.links.single()
        assertEquals("https://simulator.dev/", course.text.substring(web.start, web.end))
        // YouTube's redirect link is opened at its target, without YouTube in between.
        assertEquals(CommentLink.Target.Web("https://simulator.dev/"), web.target)

        val chapters = page.comments.first { it.id == "UgzulBKGnR3NYGnNLWF4AaABAg" }
        assertEquals(35, chapters.links.size)
        val second = chapters.links[1]
        assertEquals("1:45", chapters.text.substring(second.start, second.end))
        assertEquals(CommentLink.Target.Video("rfscVS0vtbw", 105), second.target)
        assertEquals("7 years ago (edited)", page.comments.first { it.id == "UgzoII198nYzElAMzYl4AaABAg" }.publishedText)
    }

    @Test
    fun `the older comment shape is read too`() {
        val data = YtJson.parser.parseToJsonElement(
            """
            {"onResponseReceivedEndpoints":[{"appendContinuationItemsAction":{"continuationItems":[
              {"commentThreadRenderer":{
                "comment":{"commentRenderer":{
                  "commentId":"abc","authorText":{"simpleText":"@someone"},
                  "authorEndpoint":{"browseEndpoint":{"browseId":"UCxyz"}},
                  "authorThumbnail":{"thumbnails":[{"url":"https://yt3.ggpht.com/a=s48","width":48},{"url":"https://yt3.ggpht.com/a=s88","width":88}]},
                  "contentText":{"runs":[{"text":"See "},{"text":"2:05","navigationEndpoint":{"watchEndpoint":{"videoId":"vid","startTimeSeconds":125}}},{"text":" and "},
                    {"text":"@channel","navigationEndpoint":{"browseEndpoint":{"browseId":"UCchan"}}}]},
                  "publishedTimeText":{"runs":[{"text":"2 days ago"}]},
                  "voteCount":{"simpleText":"12"},"replyCount":3,
                  "authorIsChannelOwner":true,"pinnedCommentBadge":{},
                  "actionButtons":{"commentActionButtonsRenderer":{"creatorHeart":{"creatorHeartRenderer":{"isHearted":true}}}}}},
                "replies":{"commentRepliesRenderer":{"contents":[{"continuationItemRenderer":{"continuationEndpoint":{"continuationCommand":{"token":"replies"}}}}]}}}},
              {"continuationItemRenderer":{"continuationEndpoint":{"continuationCommand":{"token":"next"}}}}
            ]}}]}
            """,
        )
        val page = CommentParsers.page(data)
        val comment = page.comments.single()

        assertEquals("next", page.continuation)
        assertEquals("See 2:05 and @channel", comment.text)
        assertEquals("@someone", comment.author)
        assertEquals("UCxyz", comment.authorChannelId)
        assertEquals("https://yt3.ggpht.com/a=s88", comment.avatarUrl)
        assertEquals("2 days ago", comment.publishedText)
        assertEquals("12", comment.likesText)
        assertEquals(3L, comment.replyCount)
        assertEquals("replies", comment.repliesToken)
        assertTrue(comment.byCreator && comment.pinned && comment.hearted)
        assertEquals(
            listOf(
                CommentLink(4, 8, CommentLink.Target.Video("vid", 125)),
                CommentLink(13, 21, CommentLink.Target.Channel("UCchan")),
            ),
            comment.links,
        )
    }

    @Test
    fun `redirect links are unwrapped, other links kept`() {
        assertEquals(
            "https://example.com/a?b=c",
            CommentParsers.unwrapRedirect("https://www.youtube.com/redirect?event=comments&redir_token=x&q=https%3A%2F%2Fexample.com%2Fa%3Fb%3Dc"),
        )
        assertEquals("https://example.com/", CommentParsers.unwrapRedirect("https://example.com/"))
        // Only web addresses come out of a redirect link.
        assertEquals(
            "https://www.youtube.com/redirect?q=javascript%3Aalert(1)",
            CommentParsers.unwrapRedirect("https://www.youtube.com/redirect?q=javascript%3Aalert(1)"),
        )
    }
}
