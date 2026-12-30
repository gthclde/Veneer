package io.github.gthclde.veneer.data.db

import androidx.room3.ColumnInfo
import androidx.room3.Entity
import androidx.room3.ForeignKey
import androidx.room3.Index
import androidx.room3.PrimaryKey

/*
 * Veneer's own schema. NewPipe data is imported into it, never stored in NewPipe's layout
 * (brainstorm Q8). All timestamps are milliseconds since the epoch (UTC).
 */

/** A YouTube video, as far as the app knows it. Shared by feed, history and playlists. */
@Entity(tableName = "videos", indices = [Index("channel_id")])
data class VideoEntity(
    @PrimaryKey val id: String,
    val title: String,
    @ColumnInfo(name = "channel_id") val channelId: String?,
    @ColumnInfo(name = "channel_name") val channelName: String?,
    /** Null until known: the RSS feed does not carry durations (filled in later). */
    @ColumnInfo(name = "duration_seconds") val durationSeconds: Long? = null,
    @ColumnInfo(name = "published_at") val publishedAt: Long? = null,
    /** Null until known (RSS does not say whether a video is a Short). */
    @ColumnInfo(name = "is_short") val isShort: Boolean? = null,
    @ColumnInfo(name = "is_live") val isLive: Boolean = false,
    @ColumnInfo(name = "updated_at") val updatedAt: Long,
    /**
     * For live streams: [LiveStatus] as checked on the video's page; null for videos never
     * checked (regular videos, or streams not looked at yet). Schema 3.
     */
    @ColumnInfo(name = "live_status") val liveStatus: String? = null,
    /** When the stream starts or started (epoch ms), from the video's page. Schema 3. */
    @ColumnInfo(name = "live_start_at") val liveStartAt: Long? = null,
    /** Views as the channel's RSS feed counts them; null where no feed listed the video. Schema 4. */
    @ColumnInfo(name = "view_count") val viewCount: Long? = null,
    /**
     * For streams on air: YouTube's own viewer wording from the channel's Live tab, already in
     * the page language ("11K watching"); null otherwise. Schema 4.
     */
    @ColumnInfo(name = "live_viewers") val liveViewers: String? = null,
) {
    /** Newer information wins, but nothing already known is replaced by "unknown". */
    fun mergedWith(newer: VideoEntity): VideoEntity = newer.copy(
        channelId = newer.channelId ?: channelId,
        channelName = newer.channelName ?: channelName,
        durationSeconds = newer.durationSeconds ?: durationSeconds,
        publishedAt = newer.publishedAt ?: publishedAt,
        isShort = newer.isShort ?: isShort,
        liveStatus = newer.liveStatus ?: liveStatus,
        liveStartAt = newer.liveStartAt ?: liveStartAt,
        viewCount = newer.viewCount ?: viewCount,
        liveViewers = newer.liveViewers ?: liveViewers,
    )
}

/** Values of [VideoEntity.liveStatus]. */
object LiveStatus {
    const val UPCOMING = "upcoming"
    const val LIVE = "live"
    const val ENDED = "ended"

    /** Checked and found not to be a live stream (a premiere or a normal upload). */
    const val NONE = "none"
}

@Entity(tableName = "subscriptions")
data class SubscriptionEntity(
    @PrimaryKey @ColumnInfo(name = "channel_id") val channelId: String,
    val name: String,
    @ColumnInfo(name = "avatar_url") val avatarUrl: String? = null,
    @ColumnInfo(name = "subscribed_at") val subscribedAt: Long,
    @ColumnInfo(name = "last_refreshed_at") val lastRefreshedAt: Long? = null,
    /** Consecutive failed feed refreshes; reset on success. */
    @ColumnInfo(name = "refresh_failures") val refreshFailures: Int = 0,
)

/** A video that arrived through a subscription's feed. */
@Entity(
    tableName = "feed_entries",
    foreignKeys = [
        ForeignKey(entity = VideoEntity::class, parentColumns = ["id"], childColumns = ["video_id"], onDelete = ForeignKey.CASCADE),
    ],
    indices = [Index("channel_id")],
)
data class FeedEntryEntity(
    @PrimaryKey @ColumnInfo(name = "video_id") val videoId: String,
    @ColumnInfo(name = "channel_id") val channelId: String,
    @ColumnInfo(name = "fetched_at") val fetchedAt: Long,
)

/** Watch history: one row per video whose playback started; fully watched is [finishedAt]. */
@Entity(
    tableName = "watch_history",
    foreignKeys = [
        ForeignKey(entity = VideoEntity::class, parentColumns = ["id"], childColumns = ["video_id"], onDelete = ForeignKey.CASCADE),
    ],
    indices = [Index("last_watched_at")],
)
data class HistoryEntity(
    @PrimaryKey @ColumnInfo(name = "video_id") val videoId: String,
    @ColumnInfo(name = "last_watched_at") val lastWatchedAt: Long,
    @ColumnInfo(name = "watch_count") val watchCount: Int,
    /**
     * When the video was fully watched (played to the end, or marked by hand); null while it
     * is only started. Added in schema 2.
     */
    @ColumnInfo(name = "finished_at") val finishedAt: Long? = null,
)

/** A video the owner swiped away in the feed ("not interested"); feed only. Schema 2. */
@Entity(tableName = "feed_hidden")
data class FeedHiddenEntity(
    @PrimaryKey @ColumnInfo(name = "video_id") val videoId: String,
    @ColumnInfo(name = "hidden_at") val hiddenAt: Long,
)

/** Resume position. Kept apart from history: it has its own setting and its own clear button. */
@Entity(tableName = "playback_positions")
data class PlaybackPositionEntity(
    @PrimaryKey @ColumnInfo(name = "video_id") val videoId: String,
    @ColumnInfo(name = "position_ms") val positionMs: Long,
    @ColumnInfo(name = "updated_at") val updatedAt: Long,
)

/** A playlist kept on the device. */
@Entity(tableName = "playlists")
data class PlaylistEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    @ColumnInfo(name = "created_at") val createdAt: Long,
    @ColumnInfo(name = "updated_at") val updatedAt: Long,
)

@Entity(
    tableName = "playlist_items",
    foreignKeys = [
        ForeignKey(entity = PlaylistEntity::class, parentColumns = ["id"], childColumns = ["playlist_id"], onDelete = ForeignKey.CASCADE),
        ForeignKey(entity = VideoEntity::class, parentColumns = ["id"], childColumns = ["video_id"], onDelete = ForeignKey.CASCADE),
    ],
    indices = [Index(value = ["playlist_id", "position"]), Index("video_id")],
)
data class PlaylistItemEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    @ColumnInfo(name = "playlist_id") val playlistId: Long,
    @ColumnInfo(name = "video_id") val videoId: String,
    /** 0-based, without gaps. */
    val position: Int,
)

/** A YouTube playlist bookmarked in the app (its items stay on YouTube). */
@Entity(tableName = "saved_playlists")
data class SavedPlaylistEntity(
    @PrimaryKey val id: String,
    val name: String,
    @ColumnInfo(name = "channel_name") val channelName: String? = null,
    @ColumnInfo(name = "item_count") val itemCount: Int? = null,
    @ColumnInfo(name = "thumbnail_url") val thumbnailUrl: String? = null,
    @ColumnInfo(name = "saved_at") val savedAt: Long,
)

@Entity(tableName = "search_history", indices = [Index("last_searched_at")])
data class SearchEntity(
    @PrimaryKey val query: String,
    @ColumnInfo(name = "last_searched_at") val lastSearchedAt: Long,
    @ColumnInfo(name = "search_count") val searchCount: Int,
)
