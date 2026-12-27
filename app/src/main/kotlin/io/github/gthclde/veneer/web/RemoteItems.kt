package io.github.gthclde.veneer.web

/** A video as YouTube lists it on a search, channel or watch page. */
data class RemoteVideo(
    val id: String,
    val title: String,
    val channelId: String?,
    val channelName: String?,
    val durationSeconds: Long?,
    val isLive: Boolean,
    val isShort: Boolean,
    /** YouTube's own wording, already in the page language ("8.7 million views"). */
    val viewsText: String?,
    /** YouTube's own relative wording ("2 weeks ago"); the pages give no exact date. */
    val publishedText: String?,
)

data class RemoteChannel(
    val id: String,
    val name: String,
    val handle: String?,
    val avatarUrl: String?,
    val subscribersText: String?,
)

sealed interface SearchItem {
    data class Video(val video: RemoteVideo) : SearchItem
    data class Channel(val channel: RemoteChannel) : SearchItem
}

/**
 * What the web client sends with a "load more" request, read from the page it continues: the
 * client name and version, the page language and region, and the visitor ID the page was
 * served with (no cookies). Everything else the page knows (IP address, user agent) is left out.
 */
data class WebClient(
    val name: String,
    /** The numeric client name for the X-YouTube-Client-Name header ("1" for WEB). */
    val nameId: String?,
    val version: String,
    val hl: String?,
    val gl: String?,
    val visitorData: String?,
)

/**
 * Results so far. [continuation] is YouTube's token for the next page and [client] what the
 * request for it needs; either missing means there is no next page.
 */
data class SearchPage(
    val items: List<SearchItem>,
    val continuation: String?,
    val client: WebClient? = null,
) {
    val hasMore: Boolean get() = continuation != null && client != null

    /** These videos with the channels of [other], each at the place it has there. */
    fun withChannelsOf(other: SearchPage): SearchPage {
        val merged = items.filterTo(ArrayList()) { it is SearchItem.Video }
        other.items.forEachIndexed { i, item -> if (item is SearchItem.Channel) merged.add(minOf(i, merged.size), item) }
        return copy(items = merged)
    }
}

/**
 * One figure of a channel's header. YouTube sends either words ("25.8M subscribers") or a bare
 * count behind an icon ("12.7K" after a person); then [icon] says which, and [spoken] has the
 * words for a screen reader ("12.7 thousand subscribers") where the page gives them.
 */
data class ChannelStat(
    val text: String,
    val icon: Icon? = null,
    /** Words for a screen reader; empty when a figure before it already says this one too. */
    val spoken: String? = null,
) {
    enum class Icon { Subscribers, Videos }
}

data class ChannelPage(
    val channel: RemoteChannel,
    val description: String?,
    val bannerUrl: String?,
    /** Subscriber and video counts, as the header has them. */
    val stats: List<ChannelStat>,
    val videos: List<RemoteVideo>,
    val continuation: String?,
    val client: WebClient? = null,
    /** The header marks the channel's picture "LIVE" while one of its streams is on air. */
    val isLive: Boolean = false,
) {
    val hasMore: Boolean get() = continuation != null && client != null
}

/** A stream's state from its video page; [status] is one of `LiveStatus`. */
data class LiveInfo(val status: String, val startAt: Long?, val durationSeconds: Long? = null)

/** A YouTube playlist as its page shows it. */
data class RemotePlaylist(
    val id: String,
    val title: String,
    val channelId: String?,
    val channelName: String?,
    val description: String?,
    /** YouTube's wording in the page language ("246 videos"). */
    val videoCountText: String?,
    val thumbnailUrl: String?,
)

/** A playlist's videos so far; [continuation] and [client] fetch the next part. */
data class PlaylistPage(
    val playlist: RemotePlaylist,
    val videos: List<RemoteVideo>,
    val continuation: String?,
    val client: WebClient? = null,
) {
    val hasMore: Boolean get() = continuation != null && client != null
}

