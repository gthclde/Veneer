package io.github.gthclde.veneer.screenshots

import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import java.io.IOException

/**
 * Answers for the pages that load from YouTube (search, channel, playlist, comments), from the
 * parser tests' saved pages. For the UI review screenshots only: these hold real YouTube
 * content, so they never go into the store screenshots. Everything else fails at once.
 */
object SampleAnswers {
    /**
     * The channel header as YouTube sends it to some channels since December 2026: bare counts
     * behind icons instead of "25.8M subscribers" and "402 videos".
     */
    @Volatile var iconCounts = false

    /** The filter of every search asked for since the last clear; null is none. */
    val searches: MutableList<String?> = java.util.concurrent.CopyOnWriteArrayList()

    /** Replaces the first comment's text, for a comment long enough to be shown shortened. */
    @Volatile var longComment: String? = null

    /** Comments with GIFs instead of the usual ones. */
    @Volatile var gifComments = false

    private const val FIRST_COMMENT = """"content":{"content":"We're so honored that the first ever YouTube video was filmed here!""""

    private const val WORD_COUNTS =
        """{"text":{"content":"25.8M subscribers"},"accessibilityLabel":"25.8 million subscribers"},""" +
            """{"text":{"content":"402 videos","styleRuns":[{"startIndex":0,"length":10}]}}"""
    private const val ICON_COUNTS =
        """{"text":{"content":"25.8M402","attachmentRuns":[{"startIndex":5,"length":0,"element":{"type":{"imageType":{"image":""" +
            """{"sources":[{"customImageSource":{"youtubeIconSource":{"clientResource":{"icon":"YTICON_OUTLINE_VIDEO_S24"}}}}]}}}}}]},""" +
            """"accessibilityLabel":"25.8 million subscribers, 402 videos",""" +
            """"leadingIcon":{"ytIcon":{"sources":[{"customImageSource":{"youtubeIconSource":{"clientResource":{"icon":"YTICON_OUTLINE_PERSON2_S24"}}}}]}}}"""

    fun answer(request: Request): Response {
        val path = request.url.encodedPath
        val body = when {
            path == "/results" -> page("search").also { searches += request.url.queryParameter("sp") }
            path.startsWith("/channel/") && path.endsWith("/streams") -> page("channel-streams")
            path.startsWith("/channel/") && path.endsWith("/shorts") -> page("channel-shorts")
            path.startsWith("/channel/") -> page("channel").let { if (iconCounts) it.replace(WORD_COUNTS, ICON_COUNTS) else it }
            path == "/playlist" -> page("playlist")
            path == "/youtubei/v1/next" && gifComments -> saved("comments-gif")
            path == "/youtubei/v1/next" -> saved("comments-pinned").let { page ->
                longComment?.let { page.replace(FIRST_COMMENT, "\"content\":{\"content\":\"" + it.replace("\n", "\\n") + "\"") } ?: page
            }
            else -> throw IOException("no sample answer for $path")
        }
        return Response.Builder()
            .request(request)
            .protocol(Protocol.HTTP_1_1)
            .code(200)
            .message("OK")
            .body(body.toResponseBody("text/html; charset=utf-8".toMediaType()))
            .build()
    }

    private fun saved(name: String): String =
        checkNotNull(javaClass.getResource("/youtube/$name.json")) { "no saved page $name" }.readText()

    // No ytcfg: without the web client's settings the screens offer no "load more".
    private fun page(name: String) =
        "<html><head><title>sample</title></head><body><script>var ytInitialData = ${saved(name)};</script></body></html>"
}
