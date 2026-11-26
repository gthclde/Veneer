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
 * One page of results. [continuation] is YouTube's token for the next page; it is kept so
 * paging can be added later (see docs/decisions.md, step 4).
 */
data class SearchPage(val items: List<SearchItem>, val continuation: String?)

data class ChannelPage(
    val channel: RemoteChannel,
    val description: String?,
    val bannerUrl: String?,
    /** Subscriber and video counts as the page words them ("25.8M subscribers • 402 videos"). */
    val statsText: String?,
    val videos: List<RemoteVideo>,
    val continuation: String?,
)
