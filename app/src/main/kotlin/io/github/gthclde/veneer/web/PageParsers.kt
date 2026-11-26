package io.github.gthclde.veneer.web

import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject

/**
 * Reads YouTube's own page data (`ytInitialData`, brainstorm Q10) into plain items.
 *
 * YouTube changes these shapes now and then, and sometimes runs old and new ones side by side
 * (`videoRenderer` and `lockupViewModel` both appear today). So every reader takes either shape,
 * skips what it does not know, and falls back to searching the whole tree when the expected
 * path is gone.
 */
object PageParsers {

    fun initialData(html: String): JsonObject? = YtJson.assignedObject(html, "ytInitialData")

    // ---- Search ------------------------------------------------------------------------------

    fun searchPage(data: JsonElement): SearchPage {
        val sections = data.at("contents", "twoColumnSearchResultsRenderer", "primaryContents", "sectionListRenderer", "contents").array
        val items = ArrayList<SearchItem>()
        var continuation: String? = null
        if (sections.isNotEmpty()) {
            for (section in sections) {
                // Shelves ("Latest from …", "People also watched", Shorts) are YouTube's own
                // recommendations mixed into the results; only the results themselves are kept.
                for (item in section.at("itemSectionRenderer", "contents").array) searchItem(item)?.let(items::add)
                section.at("continuationItemRenderer", "continuationEndpoint", "continuationCommand", "token").string
                    ?.let { continuation = it }
            }
        } else {
            data.findAll("videoRenderer").mapNotNullTo(items) { videoRenderer(it)?.let(SearchItem::Video) }
        }
        return SearchPage(items.distinctBy { it.key }, continuation)
    }

    private val SearchItem.key: String
        get() = when (this) {
            is SearchItem.Video -> "v:" + video.id
            is SearchItem.Channel -> "c:" + channel.id
        }

    private fun searchItem(item: JsonElement): SearchItem? {
        item["videoRenderer"]?.let { return videoRenderer(it)?.let(SearchItem::Video) }
        item["channelRenderer"]?.let { return channelRenderer(it)?.let(SearchItem::Channel) }
        item["lockupViewModel"]?.let { return lockup(it)?.let(SearchItem::Video) }
        return null
    }

    /** Suggestions from YouTube's suggest service, which answers `window.google.ac.h([...])`. */
    fun suggestions(response: String): List<String> {
        val start = response.indexOf('[')
        val end = response.lastIndexOf(']')
        if (start < 0 || end <= start) return emptyList()
        val root = runCatching { YtJson.parser.parseToJsonElement(response.substring(start, end + 1)) }.getOrNull()
        return root[1].array.mapNotNull { it[0].string?.takeIf(String::isNotBlank) }.distinct()
    }

    // ---- Channel -----------------------------------------------------------------------------

    fun channelPage(data: JsonElement): ChannelPage? {
        val meta = data.at("metadata", "channelMetadataRenderer")
        val header = data.at("header", "pageHeaderRenderer", "content", "pageHeaderViewModel")
        val id = meta["externalId"].string ?: return null
        val rows = header.at("metadata", "contentMetadataViewModel", "metadataRows").array
        val parts = rows.flatMap { it["metadataParts"].array }.mapNotNull { it["text"].text }
        val handle = parts.firstOrNull { it.startsWith("@") }
            ?: meta["vanityChannelUrl"].string?.substringAfterLast('/')?.takeIf { it.startsWith("@") }
        val channel = RemoteChannel(
            id = id,
            name = meta["title"].string ?: header.at("title", "dynamicTextViewModel", "text").text ?: return null,
            handle = handle,
            avatarUrl = meta["avatar"].bestImageUrl() ?: header.findFirst("avatarViewModel")["image"].bestImageUrl(),
            subscribersText = null,
        )
        val selectedTab = data.at("contents", "twoColumnBrowseResultsRenderer", "tabs").array
            .map { it["tabRenderer"] }
            .firstOrNull { it["selected"].boolean == true }
        val content = selectedTab["content"]
        val videos = (content.findAll("lockupViewModel").mapNotNull { lockup(it, channel) } +
            content.findAll("videoRenderer").mapNotNull { videoRenderer(it, channel) })
            .distinctBy { it.id }
        return ChannelPage(
            channel = channel,
            description = meta["description"].string?.takeIf { it.isNotBlank() },
            bannerUrl = header.at("banner", "imageBannerViewModel", "image").bestImageUrl(),
            statsText = parts.filterNot { it.startsWith("@") }.joinToString(" • ").takeIf { it.isNotEmpty() },
            videos = videos,
            continuation = content.findAll("continuationCommand").lastOrNull()["token"].string,
        )
    }

    // ---- Watch page --------------------------------------------------------------------------

    /** Related videos from the watch page's side column, in either item shape. */
    fun relatedVideos(items: List<JsonElement>): List<RemoteVideo> = items.mapNotNull { item ->
        item["lockupViewModel"]?.let { lockup(it) } ?: item["compactVideoRenderer"]?.let { videoRenderer(it) }
    }.distinctBy { it.id }

    // ---- Items -------------------------------------------------------------------------------

    /** The classic list item, still used on the search page. */
    internal fun videoRenderer(r: JsonElement, channel: RemoteChannel? = null): RemoteVideo? {
        val id = r["videoId"].string ?: return null
        val title = r["title"].text ?: return null
        val owner = r["ownerText"] ?: r["longBylineText"] ?: r["shortBylineText"]
        val overlay = r["thumbnailOverlays"].findFirst("thumbnailOverlayTimeStatusRenderer")
        val overlayStyle = overlay["style"].string
        val badges = r["badges"].findAll("metadataBadgeRenderer").mapNotNull { it["style"].string }
        val lengthText = r["lengthText"].text ?: overlay["text"].text
        val isLive = overlayStyle == "LIVE" || "BADGE_STYLE_TYPE_LIVE_NOW" in badges
        return RemoteVideo(
            id = id,
            title = title,
            channelId = owner.findFirst("browseId").string ?: channel?.id,
            channelName = owner.text ?: channel?.name,
            durationSeconds = if (isLive) null else lengthText?.let(::parseDuration),
            isLive = isLive,
            isShort = overlayStyle == "SHORTS",
            viewsText = r["shortViewCountText"].accessibilityLabel ?: r["viewCountText"].text ?: r["shortViewCountText"].text,
            publishedText = r["publishedTimeText"].text,
        )
    }

    /** The newer list item used on channel and watch pages (and here and there in search). */
    internal fun lockup(l: JsonElement, channel: RemoteChannel? = null): RemoteVideo? {
        if (l["contentType"].string != "LOCKUP_CONTENT_TYPE_VIDEO") return null
        val id = l["contentId"].string ?: return null
        val meta = l["metadata"]["lockupMetadataViewModel"]
        val title = meta["title"].text ?: return null
        val badges = l["contentImage"].findAll("thumbnailBadgeViewModel")
        val badgeTexts = badges.mapNotNull { it["text"].string }
        val isLive = badges.any { it["badgeStyle"].string == "THUMBNAIL_OVERLAY_BADGE_STYLE_LIVE" }
        val rows = meta.at("metadata", "contentMetadataViewModel", "metadataRows").array
            .map { row -> row["metadataParts"].array }
            .filter { it.isNotEmpty() }
        // One row: "views · age" (the channel is known from the page). Two or more: the first
        // is the byline (channel), the last "views · age".
        val byline = if (rows.size >= 2) rows.first().firstOrNull()?.get("text").text else null
        val stats = rows.lastOrNull().orEmpty()
        fun part(i: Int) = stats.getOrNull(i)?.let { it["accessibilityLabel"].string ?: it["text"].text }
        return RemoteVideo(
            id = id,
            title = title,
            channelId = meta.findAll("browseId").mapNotNull { it.string }.firstOrNull { it.startsWith("UC") } ?: channel?.id,
            channelName = byline ?: channel?.name,
            durationSeconds = if (isLive) null else badgeTexts.firstNotNullOfOrNull(::parseDuration),
            isLive = isLive,
            isShort = false,
            viewsText = part(0),
            publishedText = part(1),
        )
    }

    internal fun channelRenderer(r: JsonElement): RemoteChannel? {
        val id = r["channelId"].string ?: return null
        // YouTube shows the handle in "subscriberCountText" and the subscribers in
        // "videoCountText" these days; tell them apart by the "@" instead of by field name.
        val texts = listOf(r["subscriberCountText"], r["videoCountText"])
            .mapNotNull { node -> node.text?.let { it to (node.accessibilityLabel ?: it) } }
        return RemoteChannel(
            id = id,
            name = r["title"].text ?: return null,
            handle = texts.firstOrNull { it.first.startsWith("@") }?.first,
            avatarUrl = r["thumbnail"].bestImageUrl(),
            subscribersText = texts.firstOrNull { !it.first.startsWith("@") }?.second,
        )
    }

    /** "9:14" or "1:02:03" in seconds; null for anything else ("LIVE", "SHORTS", "Premiere"). */
    fun parseDuration(text: String): Long? {
        val parts = text.trim().split(':')
        if (parts.size !in 2..3 || parts.any { p -> p.isEmpty() || p.any { !it.isDigit() } }) return null
        return parts.fold(0L) { total, p -> total * 60 + p.toLong() }
    }
}
