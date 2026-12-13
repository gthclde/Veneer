package io.github.gthclde.veneer.web

import io.github.gthclde.veneer.data.db.LiveStatus
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import java.time.OffsetDateTime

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

    /** The web client's own settings from the page (`ytcfg`), as far as "load more" needs them. */
    fun webClient(html: String): WebClient? {
        val client = YtJson.objectAfter(html, "\"INNERTUBE_CONTEXT\":")?.get("client") ?: return null
        return WebClient(
            name = client["clientName"].string ?: return null,
            nameId = Regex(""""INNERTUBE_CONTEXT_CLIENT_NAME":(\d+)""").find(html)?.groupValues?.get(1),
            version = client["clientVersion"].string ?: return null,
            hl = client["hl"].string,
            gl = client["gl"].string,
            visitorData = client["visitorData"].string,
        )
    }

    /**
     * The answer to a "load more" request (`/youtubei/v1/search` or `/browse`): the items it
     * appends and the token for the page after. [channel] fills in what channel pages leave out.
     */
    fun continuation(data: JsonElement, channel: RemoteChannel? = null): SearchPage {
        val items = ArrayList<SearchItem>()
        var token: String? = null
        fun take(item: JsonElement) {
            item["itemSectionRenderer"]?.let { section -> section["contents"].array.forEach(::take); return }
            item["richItemRenderer"]?.let { rich -> rich["content"]?.let(::take); return }
            val next = continuationToken(item)
            if (next != null) token = next else searchItem(item, channel)?.let(items::add)
        }
        data.findAll("continuationItems").forEach { it.array.forEach(::take) }
        return SearchPage(items.distinctBy { it.key }, token)
    }

    /**
     * The token in a list's last item: `continuationItemRenderer` (search, channels) or the
     * newer `continuationItemViewModel` (playlists, seen from December 2026).
     */
    private fun continuationToken(item: JsonElement): String? =
        item.at("continuationItemRenderer", "continuationEndpoint", "continuationCommand", "token").string
            ?: item["continuationItemViewModel"]?.findFirst("continuationCommand")?.let { command ->
                command["token"].string ?: command.findFirst("continuationCommand")["token"].string
            }

    // ---- Playlists ---------------------------------------------------------------------------

    /**
     * A playlist page (`/playlist?list=…`): its header (title, owner, video count) and the
     * first part of its videos. Null when the page has no playlist (a wrong or private list).
     */
    fun playlistPage(data: JsonElement, playlistId: String): PlaylistPage? {
        val header = data.findFirst("pageHeaderViewModel")
        val metadata = data.at("metadata", "playlistMetadataRenderer")
        val title = header.at("title", "dynamicTextViewModel", "text").text ?: metadata["title"].string ?: return null
        val parts = header.at("metadata", "contentMetadataViewModel", "metadataRows").array.flatMap { it["metadataParts"].array }
        val ownerPart = parts.firstOrNull { it["avatarStack"] != null }?.get("avatarStack").findFirst("avatarStackViewModel")
        val ownerId = ownerPart.findAll("browseId").mapNotNull { it.string }.firstOrNull { it.startsWith("UC") }
        val list = data.at("contents", "twoColumnBrowseResultsRenderer").findFirst("sectionListRenderer")["contents"].array
        val videos = ArrayList<RemoteVideo>()
        var token: String? = null
        fun take(item: JsonElement) {
            item["itemSectionRenderer"]?.let { section -> section["contents"].array.forEach(::take); return }
            item["playlistVideoListRenderer"]?.let { inner -> inner["contents"].array.forEach(::take); return }
            // The first token continues the videos; a later one (after the list) brings other sections.
            continuationToken(item)?.let { if (token == null) token = it; return }
            (item["lockupViewModel"]?.let { lockup(it) } ?: item["playlistVideoRenderer"]?.let(::playlistVideo))?.let(videos::add)
        }
        list.forEach(::take)
        val byline = ownerPart["text"].text
        // The header says "by <channel>" in the page language; the videos carry the plain name.
        val ownerName = videos.firstOrNull { ownerId != null && it.channelId == ownerId }?.channelName ?: byline
        return PlaylistPage(
            playlist = RemotePlaylist(
                id = playlistId,
                title = title,
                channelId = ownerId,
                channelName = ownerName,
                description = header.at("description", "descriptionPreviewViewModel", "description").text?.takeIf { it.isNotBlank() }
                    ?: metadata["description"].string?.takeIf { it.isNotBlank() },
                videoCountText = parts.filter { it["avatarStack"] == null }.mapNotNull { it["text"].text }.firstOrNull { text -> text.any(Char::isDigit) },
                thumbnailUrl = header.findFirst("contentPreviewImageViewModel")["image"].bestImageUrl()
                    ?: data.at("microformat", "microformatDataRenderer", "thumbnail").bestImageUrl(),
            ),
            videos = videos.distinctBy { it.id },
            continuation = token,
        )
    }

    /** The older playlist row, `playlistVideoRenderer`. */
    private fun playlistVideo(r: JsonElement): RemoteVideo? {
        val id = r["videoId"].string ?: return null
        return RemoteVideo(
            id = id,
            title = r["title"].text ?: return null,
            channelId = r["shortBylineText"].findFirst("browseId").string,
            channelName = r["shortBylineText"].text,
            durationSeconds = r["lengthSeconds"].string?.toLongOrNull() ?: r["lengthText"].text?.let(::parseDuration),
            isLive = false,
            isShort = false,
            viewsText = r["videoInfo"].text,
            publishedText = null,
        )
    }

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

    internal val SearchItem.key: String
        get() = when (this) {
            is SearchItem.Video -> "v:" + video.id
            is SearchItem.Channel -> "c:" + channel.id
        }

    private fun searchItem(item: JsonElement, channel: RemoteChannel? = null): SearchItem? {
        item["videoRenderer"]?.let { return videoRenderer(it, channel)?.let(SearchItem::Video) }
        item["channelRenderer"]?.let { return channelRenderer(it)?.let(SearchItem::Channel) }
        item["officialCardViewModel"]?.let { return officialCard(it)?.let(SearchItem::Channel) }
        item["lockupViewModel"]?.let { return lockup(it, channel)?.let(SearchItem::Video) }
        item["shortsLockupViewModel"]?.let { return shortsLockup(it, channel)?.let(SearchItem::Video) }
        return null
    }

    /**
     * A video from YouTube's oEmbed answer (title and channel name; no channel ID, views or
     * date). Used for a video link typed into the search.
     */
    fun oembedVideo(data: JsonElement, videoId: String): RemoteVideo? {
        val title = data["title"].string?.takeIf { it.isNotBlank() } ?: return null
        return RemoteVideo(
            id = videoId,
            title = title,
            channelId = null,
            channelName = data["author_name"].string,
            durationSeconds = null,
            isLive = false,
            isShort = false,
            viewsText = null,
            publishedText = null,
        )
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

    /**
     * The figures in one part of a channel header's metadata line. A part is plain text
     * ("25.8M subscribers"), or several counts told apart by icons only: "12.7K1.9K" with a
     * person icon in front and a video icon after the fifth character. The part's spoken label
     * has the words: "12.7 thousand subscribers, 1.9K videos", or in German "12.700 Abonnenten
     * und 1940 Videos". Where the label does not split at commas into one piece per count, the
     * first count carries the whole label and the others are silent. Icons this app does not
     * know leave the label's words, or else the bare counts.
     */
    private fun channelStats(part: JsonElement): List<ChannelStat> {
        val content = part["text"].text ?: return emptyList()
        val runs = part["text"]["attachmentRuns"].array
            .mapNotNull { run -> run["startIndex"].long?.toInt()?.let { it to statIcon(run) } }
            .filter { it.first in 1 until content.length }
            .distinctBy { it.first }.sortedBy { it.first }
        if (runs.isEmpty()) return listOf(ChannelStat(content))
        val cuts = listOf(0) + runs.map { it.first } + content.length
        val counts = cuts.zipWithNext { from, to -> content.substring(from, to).trim() }
        val icons = listOf(statIcon(part["leadingIcon"])) + runs.map { it.second }
        val label = part["accessibilityLabel"].string?.trim()?.takeIf(String::isNotEmpty)
        val pieces = label?.split(", ")?.map(String::trim)?.takeIf { it.size == counts.size }
        return if (counts.none(String::isEmpty) && icons.none { it == null }) {
            counts.mapIndexed { i, count ->
                val spoken = pieces?.get(i) ?: label?.let { if (i == 0) it else "" }
                ChannelStat(count, icons[i], spoken)
            }
        } else {
            (pieces ?: listOfNotNull(label).ifEmpty { counts.filter(String::isNotEmpty) }).map { ChannelStat(it) }
        }
    }

    /** Which figure an icon of YouTube's stands for ("YTICON_OUTLINE_PERSON2_S24"). */
    private fun statIcon(holder: JsonElement?): ChannelStat.Icon? {
        val name = holder.findFirst("icon").string ?: return null
        return when {
            "PERSON" in name -> ChannelStat.Icon.Subscribers
            "VIDEO" in name -> ChannelStat.Icon.Videos
            else -> null
        }
    }

    /**
     * A channel page: header and the items of the selected tab. With [tab] (its path, "streams"),
     * a page showing another tab has no items: YouTube answers a tab the channel does not have
     * (Kurzgesagt has no Live tab) with the channel's Home tab.
     */
    fun channelPage(data: JsonElement, tab: String? = null): ChannelPage? {
        val meta = data.at("metadata", "channelMetadataRenderer")
        val header = data.at("header", "pageHeaderRenderer", "content", "pageHeaderViewModel")
        val id = meta["externalId"].string ?: return null
        val rows = header.at("metadata", "contentMetadataViewModel", "metadataRows").array
        val parts = rows.flatMap { it["metadataParts"].array }.flatMap(::channelStats)
        val handle = parts.firstOrNull { it.text.startsWith("@") }?.text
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
        val url = selectedTab.at("endpoint", "commandMetadata", "webCommandMetadata", "url").string
        val content = if (tab == null || url?.endsWith("/$tab") == true) selectedTab["content"] else null
        val videos = (content.findAll("lockupViewModel").mapNotNull { lockup(it, channel) } +
            content.findAll("videoRenderer").mapNotNull { videoRenderer(it, channel) } +
            content.findAll("shortsLockupViewModel").mapNotNull { shortsLockup(it, channel) })
            .distinctBy { it.id }
        return ChannelPage(
            channel = channel,
            description = meta["description"].string?.takeIf { it.isNotBlank() },
            bannerUrl = header.at("banner", "imageBannerViewModel", "image").bestImageUrl(),
            stats = parts.filterNot { it.text.startsWith("@") },
            videos = videos,
            isLive = header["image"].findFirst("liveData") != null,
            // The grid's own "load more" item. The sort chips above the grid (Latest, Popular,
            // Oldest) carry continuation tokens too and come after it in the page data; taking
            // the last token of all loaded the channel's oldest videos next (owner's report).
            continuation = content.findAll("continuationItemRenderer").lastOrNull()
                .at("continuationEndpoint", "continuationCommand", "token").string,
        )
    }

    // ---- Watch page --------------------------------------------------------------------------

    /** Related videos from the watch page's side column, in either item shape. */
    fun relatedVideos(items: List<JsonElement>): List<RemoteVideo> = items.mapNotNull { item ->
        item["lockupViewModel"]?.let { lockup(it) } ?: item["compactVideoRenderer"]?.let { videoRenderer(it) }
    }.distinctBy { it.id }

    // ---- Live streams ------------------------------------------------------------------------

    /**
     * A stream's state from the watch page's player data: the broadcast details (start, live
     * now, end) and the video flags. Null when the page says nothing usable (a bot check, no
     * player data): the state stays unknown and is checked again later.
     */
    fun liveInfo(player: JsonElement): LiveInfo? {
        val playability = player.at("playabilityStatus", "status").string
        if (playability == "LOGIN_REQUIRED") return null
        val details = player["videoDetails"] ?: return null
        val broadcast = player.at("microformat", "playerMicroformatRenderer", "liveBroadcastDetails")
        val start = broadcast["startTimestamp"].string?.let(::epochMillisOf)
            ?: player.findFirst("scheduledStartTime").string?.toLongOrNull()?.times(1000)
        // Known for ended streams (and normal videos); live and upcoming ones report 0.
        val length = details["lengthSeconds"].string?.toLongOrNull()?.takeIf { it > 0 }
        val wasStream = broadcast != null || details["isLiveContent"].boolean == true || details["isUpcoming"].boolean == true
        return when {
            !wasStream -> LiveInfo(LiveStatus.NONE, null, length)
            broadcast["isLiveNow"].boolean == true || details["isLive"].boolean == true -> LiveInfo(LiveStatus.LIVE, start)
            broadcast["endTimestamp"].string != null -> LiveInfo(LiveStatus.ENDED, start, length)
            details["isUpcoming"].boolean == true || playability == "LIVE_STREAM_OFFLINE" -> LiveInfo(LiveStatus.UPCOMING, start)
            else -> LiveInfo(LiveStatus.ENDED, start, length)
        }
    }

    private fun epochMillisOf(text: String): Long? =
        runCatching { OffsetDateTime.parse(text).toInstant().toEpochMilli() }.getOrNull()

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
        // Description snippets ("maxLines") are not metadata rows in this sense.
        val rows = meta.at("metadata", "contentMetadataViewModel", "metadataRows").array
            .map { row -> row["metadataParts"].array }
            .filter { parts -> parts.isNotEmpty() && parts.none { it["maxLines"] != null } }
        // Three layouts:
        // - one row "views · age" (channel pages; the channel is known from the page);
        // - a byline row (channel) and a last row "views · age" (watch pages, older search);
        // - one row "channel picture and name · views · age", the name inside the picture's
        //   avatar stack (search, seen from December 2026).
        val avatarPart = rows.flatten().firstOrNull { it["avatarStack"] != null }
        val byline = avatarPart?.get("avatarStack").findFirst("avatarStackViewModel")["text"].text
            ?: if (rows.size >= 2) rows.first().firstOrNull()?.get("text").text else null
        val stats = if (avatarPart != null) {
            rows.first { avatarPart in it }.filter { it != avatarPart }.ifEmpty { rows.last().filter { it != avatarPart } }
        } else {
            // A video made with other channels starts the channel page's row with their names
            // ("NASA", "and NASA Johnson", views, age); only views and age carry a spoken label.
            rows.lastOrNull().orEmpty().let { row ->
                if (row.size > 2) row.dropWhile { it["accessibilityLabel"] == null }.ifEmpty { row } else row
            }
        }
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

    /** A Short as the channel's Shorts tab lists it: title and "272K views" over the picture. */
    internal fun shortsLockup(s: JsonElement, channel: RemoteChannel? = null): RemoteVideo? {
        val id = s.findFirst("reelWatchEndpoint")["videoId"].string
            ?: s["entityId"].string?.substringAfterLast("-")?.takeIf { it.length == 11 }
            ?: return null
        val overlay = s["overlayMetadata"]
        return RemoteVideo(
            id = id,
            title = overlay["primaryText"].text ?: return null,
            channelId = channel?.id,
            channelName = channel?.name,
            durationSeconds = null,
            isLive = false,
            isShort = true,
            viewsText = overlay["secondaryText"].text,
            publishedText = null,
        )
    }

    /**
     * The large "official channel" card YouTube puts on top of the results for a channel's
     * name (seen from November 2026, side by side with [channelRenderer]); it has a channel
     * header like the channel page's. Its shelf of the channel's videos is left out.
     */
    internal fun officialCard(card: JsonElement): RemoteChannel? {
        val header = card.at("header", "pageHeaderViewModel") ?: return null
        val id = card.findFirst("subscribeButtonViewModel")["channelId"].string
            ?: header.findAll("browseId").mapNotNull { it.string }.firstOrNull { it.startsWith("UC") }
            ?: return null
        val parts = header.at("metadata", "contentMetadataViewModel", "metadataRows").array
            .flatMap { it["metadataParts"].array }.mapNotNull { it["text"].text }
        return RemoteChannel(
            id = id,
            name = header.at("title", "dynamicTextViewModel", "text").text ?: return null,
            handle = parts.firstOrNull { it.startsWith("@") },
            avatarUrl = header.at("image", "contentPreviewImageViewModel", "image").bestImageUrl()
                ?: header.findFirst("avatarViewModel")["image"].bestImageUrl(),
            subscribersText = parts.firstOrNull { !it.startsWith("@") },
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
