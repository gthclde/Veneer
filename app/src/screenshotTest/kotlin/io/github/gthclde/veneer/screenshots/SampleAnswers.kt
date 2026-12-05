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
    fun answer(request: Request): Response {
        val path = request.url.encodedPath
        val body = when {
            path == "/results" -> page("search")
            path.startsWith("/channel/") && path.endsWith("/streams") -> page("channel-streams")
            path.startsWith("/channel/") && path.endsWith("/shorts") -> page("channel-shorts")
            path.startsWith("/channel/") -> page("channel")
            path == "/playlist" -> page("playlist")
            path == "/youtubei/v1/next" -> saved("comments-pinned")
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
