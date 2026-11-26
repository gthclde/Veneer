package io.github.gthclde.veneer.player

import io.github.gthclde.veneer.web.PageParsers
import io.github.gthclde.veneer.web.RemoteVideo
import io.github.gthclde.veneer.web.YtJson
import io.github.gthclde.veneer.web.array
import io.github.gthclde.veneer.web.get
import io.github.gthclde.veneer.web.long
import io.github.gthclde.veneer.web.string
import kotlinx.serialization.json.JsonElement
import org.json.JSONObject
import java.time.LocalDate

data class Chapter(val title: String, val startSeconds: Long)

/**
 * What the video page shows below the player. Read from the watch page that is playing
 * anyway (brainstorm Q10), so it costs no extra request.
 */
data class VideoDetails(
    val description: String,
    val viewCount: Long?,
    val publishDate: LocalDate?,
    val chapters: List<Chapter>,
    val related: List<RemoteVideo>,
) {
    companion object {
        /** From the adapter's metadata message; null when the page had no player data. */
        fun fromPage(meta: JSONObject): VideoDetails? =
            runCatching { parse(YtJson.parser.parseToJsonElement(meta.toString())) }.getOrNull()

        internal fun parse(meta: JsonElement): VideoDetails? {
            if (meta["hasPlayerResponse"]?.toString() != "true") return null
            val chapters = meta["chapters"].array.mapNotNull { c ->
                val title = c["title"].string?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
                val start = c["start"].long ?: c["at"].string?.let(PageParsers::parseDuration) ?: return@mapNotNull null
                Chapter(title, start)
            }.distinctBy { it.startSeconds }.sortedBy { it.startSeconds }
            return VideoDetails(
                description = meta["description"].string.orEmpty(),
                viewCount = meta["viewCount"].long?.takeIf { it > 0 },
                publishDate = meta["publishDate"].string?.take(10)?.let { runCatching { LocalDate.parse(it) }.getOrNull() },
                // A video's own chapters start at 0; lists that do not are "key moments" and similar.
                chapters = if (chapters.firstOrNull()?.startSeconds == 0L) chapters else emptyList(),
                related = PageParsers.relatedVideos(meta["related"].array),
            )
        }
    }
}
