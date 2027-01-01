package io.github.gthclde.veneer.web

import kotlinx.serialization.json.JsonElement
import java.net.URI
import java.net.URLDecoder

/**
 * Where a comment can be opened from the video page (issue #3): the counts and tokens the
 * playing watch page gives for its own comment section, so no page has to be loaded for it.
 * [top] and [newest] are YouTube's two sort orders; [message] is the page's text when there
 * are no comments to load ("Comments are turned off").
 */
data class CommentsEntry(
    /** YouTube's short count in the page language ("10M"); null when the page gives none. */
    val countText: String?,
    val top: String?,
    val newest: String?,
    val message: String?,
) {
    val canLoad: Boolean get() = top != null
}

/** A tappable part of a comment's text, from character [start] up to [end] (exclusive). */
data class CommentLink(val start: Int, val end: Int, val target: Target) {
    sealed interface Target {
        /** A time in a video; for the playing video a seek, otherwise that video. */
        data class Video(val videoId: String, val startSeconds: Long?) : Target
        data class Channel(val channelId: String) : Target
        /** A playlist on YouTube (links in video descriptions, issue #95). */
        data class Playlist(val playlistId: String) : Target
        /** A web address, already taken out of YouTube's redirect link. */
        data class Web(val url: String) : Target
    }
}

/** A GIF below a comment's text (YouTube sends animated WebP). */
data class CommentGif(val url: String, val width: Int, val height: Int)

data class Comment(
    val id: String,
    val author: String,
    val authorChannelId: String?,
    val avatarUrl: String?,
    /** Written by the video's own channel. */
    val byCreator: Boolean,
    val verified: Boolean,
    val text: String,
    val links: List<CommentLink>,
    /** YouTube's relative wording in the request language ("6 years ago (edited)"). */
    val publishedText: String?,
    /** YouTube's short like count ("4.8K"); null for none. */
    val likesText: String?,
    val replyCount: Long?,
    /** Token for this comment's replies; null when it has none (or is a reply itself). */
    val repliesToken: String?,
    val pinned: Boolean,
    /** The channel owner gave it a heart. */
    val hearted: Boolean,
    /** A comment with one may have no text. */
    val gif: CommentGif? = null,
)

/** One answer to a comments request: comments or replies, and the token for the next part. */
data class CommentsPage(
    val comments: List<Comment>,
    val continuation: String?,
    /** The full count from the list's header ("10,642,690 Comments"); only on the first page. */
    val countText: String? = null,
)

object CommentParsers {

    /**
     * Reads an answer from `/youtubei/v1/next` for a comments or replies token. Comments come
     * in two shapes: `commentViewModel`, whose content is looked up in the answer's entity
     * list (`frameworkUpdates`), and the older `commentRenderer` with everything inline.
     */
    fun page(data: JsonElement): CommentsPage {
        val entities = data.at("frameworkUpdates", "entityBatchUpdate", "mutations").array
            .mapNotNull { m -> m["entityKey"].string?.let { it to m["payload"] } }
            .toMap()
        val comments = ArrayList<Comment>()
        var continuation: String? = null
        var countText: String? = null
        val items = data["onResponseReceivedEndpoints"].array.flatMap { endpoint ->
            (endpoint["reloadContinuationItemsCommand"] ?: endpoint["appendContinuationItemsAction"])?.get("continuationItems").array
        }
        for (item in items) {
            item["commentsHeaderRenderer"]?.let { header ->
                countText = header["countText"].text?.trim()
                continue
            }
            item["commentThreadRenderer"]?.let { thread ->
                val replies = thread.at("replies", "commentRepliesRenderer").findFirst("continuationCommand")["token"].string
                val comment = thread["commentViewModel"]?.let { viewModel(it, entities) }
                    ?: thread.at("comment", "commentRenderer")?.let(::renderer)
                comment?.let { comments += it.copy(repliesToken = replies ?: it.repliesToken) }
                continue
            }
            item["commentViewModel"]?.let { vm -> viewModel(vm, entities)?.let(comments::add); continue }
            item["commentRenderer"]?.let { r -> renderer(r)?.let(comments::add); continue }
            item["continuationItemRenderer"]?.let { c ->
                c.findFirst("continuationCommand")["token"].string?.let { continuation = it }
            }
        }
        return CommentsPage(comments.distinctBy { it.id }, continuation, countText)
    }

    /** A `commentViewModel` (sometimes wrapped in another of the same name) and its entities. */
    private fun viewModel(node: JsonElement, entities: Map<String, JsonElement?>): Comment? {
        val vm = node["commentViewModel"] ?: node
        val entity = entities[vm["commentKey"].string ?: return null]?.get("commentEntityPayload") ?: return null
        val properties = entity["properties"]
        val author = entity["author"]
        val toolbar = entity["toolbar"]
        val content = properties["content"]
        val heart = vm["toolbarStateKey"].string?.let { entities[it] }?.at("engagementToolbarStateEntityPayload", "heartState").string
        return Comment(
            id = properties["commentId"].string ?: vm["commentId"].string ?: return null,
            author = author["displayName"].string.orEmpty(),
            authorChannelId = author["channelId"].string,
            avatarUrl = author["avatarThumbnailUrl"].string,
            byCreator = author["isCreator"].boolean == true,
            verified = author["isVerified"].boolean == true || author["isArtist"].boolean == true,
            text = content["content"].string.orEmpty(),
            links = content["commandRuns"].array.mapNotNull { run ->
                val start = run["startIndex"].long?.toInt() ?: return@mapNotNull null
                val length = run["length"].long?.toInt() ?: return@mapNotNull null
                target(run.at("onTap", "innertubeCommand"))?.let { CommentLink(start, start + length, it) }
            },
            publishedText = properties["publishedTime"].string,
            likesText = toolbar["likeCountNotliked"].string?.trim()?.takeIf { it.isNotEmpty() && it != "0" },
            replyCount = toolbar["replyCount"].string?.let(ViewerCount::parse)?.takeIf { it > 0 },
            repliesToken = null,
            pinned = vm["pinnedText"].string != null,
            hearted = heart == "TOOLBAR_HEART_STATE_HEARTED",
            gif = vm["commentSurfaceKey"].string?.let { entities[it] }
                ?.at("commentSurfaceEntityPayload", "imageAttachmentViewModel", "commentImageAttachmentViewModel", "image")
                ?.let(::gif),
        )
    }

    /** The largest version; none without a size, which the list needs before it is loaded. */
    private fun gif(image: JsonElement): CommentGif? = image["sources"].array.mapNotNull { source ->
        CommentGif(
            url = source["url"].string?.takeIf { it.startsWith("https://") } ?: return@mapNotNull null,
            width = source["width"].long?.toInt()?.takeIf { it > 0 } ?: return@mapNotNull null,
            height = source["height"].long?.toInt()?.takeIf { it > 0 } ?: return@mapNotNull null,
        )
    }.maxByOrNull { it.width }

    /** The older shape, `commentRenderer`, with its text as runs that carry their own links. */
    private fun renderer(r: JsonElement): Comment? {
        val runs = r["contentText"]["runs"].array
        val text = StringBuilder()
        val links = ArrayList<CommentLink>()
        if (runs.isEmpty()) text.append(r["contentText"].text.orEmpty())
        for (run in runs) {
            val piece = run["text"].string.orEmpty()
            val start = text.length
            text.append(piece)
            target(run["navigationEndpoint"])?.let { links += CommentLink(start, text.length, it) }
        }
        return Comment(
            id = r["commentId"].string ?: return null,
            author = r["authorText"].text.orEmpty(),
            authorChannelId = r.at("authorEndpoint", "browseEndpoint", "browseId").string,
            avatarUrl = r["authorThumbnail"].bestImageUrl(),
            byCreator = r["authorIsChannelOwner"].boolean == true,
            verified = r["authorCommentBadge"] != null,
            text = text.toString(),
            links = links,
            publishedText = r["publishedTimeText"].text,
            likesText = r["voteCount"].text?.trim()?.takeIf { it.isNotEmpty() && it != "0" },
            replyCount = r["replyCount"].long?.takeIf { it > 0 },
            repliesToken = null,
            pinned = r["pinnedCommentBadge"] != null,
            hearted = r.findFirst("creatorHeartRenderer")["isHearted"].boolean == true,
        )
    }

    /** What a tap on a link in a comment does; YouTube's redirect links are opened at their target. */
    internal fun target(command: JsonElement?): CommentLink.Target? {
        if (command == null) return null
        command["watchEndpoint"]?.let { watch ->
            val id = watch["videoId"].string ?: return null
            return CommentLink.Target.Video(id, watch["startTimeSeconds"].long)
        }
        command["browseEndpoint"]?.let { browse ->
            val id = browse["browseId"].string?.takeIf { it.startsWith("UC") } ?: return null
            return CommentLink.Target.Channel(id)
        }
        val url = command.at("urlEndpoint", "url").string
            ?: command.at("commandMetadata", "webCommandMetadata", "url").string
            ?: return null
        return CommentLink.Target.Web(unwrapRedirect(url))
    }

    /** `https://www.youtube.com/redirect?…&q=https%3A%2F%2Fexample.com` → `https://example.com`. */
    internal fun unwrapRedirect(url: String): String {
        val absolute = if (url.startsWith("/")) "https://www.youtube.com$url" else url
        val uri = runCatching { URI(absolute) }.getOrNull() ?: return absolute
        if (uri.host?.endsWith("youtube.com") != true || uri.path != "/redirect") return absolute
        val target = uri.rawQuery.orEmpty().split('&')
            .firstOrNull { it.startsWith("q=") }
            ?.let { URLDecoder.decode(it.removePrefix("q="), Charsets.UTF_8) }
        return target?.takeIf { it.startsWith("http://") || it.startsWith("https://") } ?: absolute
    }
}
