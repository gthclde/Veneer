package io.github.gthclde.veneer.data.db

import androidx.room3.ColumnInfo
import androidx.room3.Embedded

data class HistoryItem(
    @Embedded val video: VideoEntity,
    @ColumnInfo(name = "last_watched_at") val lastWatchedAt: Long,
    @ColumnInfo(name = "watch_count") val watchCount: Int,
    @ColumnInfo(name = "position_ms") val positionMs: Long?,
    @ColumnInfo(name = "finished_at") val finishedAt: Long?,
)

/** A feed entry: the video, its progress, whether it was fully watched or hidden. */
data class FeedItem(
    @Embedded val video: VideoEntity,
    @ColumnInfo(name = "position_ms") val positionMs: Long?,
    @ColumnInfo(name = "finished_at") val finishedAt: Long?,
    @ColumnInfo(name = "hidden") val hidden: Boolean,
) {
    val watched: Boolean get() = finishedAt != null
}

/** How far a video was watched, for progress bars in lists. */
data class Progress(val positionMs: Long?, val finished: Boolean)

data class PlaylistSummary(
    val id: Long,
    val name: String,
    @ColumnInfo(name = "item_count") val itemCount: Int,
    /** First video, for the playlist's thumbnail. */
    @ColumnInfo(name = "first_video_id") val firstVideoId: String?,
    @ColumnInfo(name = "updated_at") val updatedAt: Long,
)

data class PlaylistEntry(
    @ColumnInfo(name = "item_id") val itemId: Long,
    val position: Int,
    @Embedded val video: VideoEntity,
    @ColumnInfo(name = "position_ms") val positionMs: Long?,
    @ColumnInfo(name = "finished_at") val finishedAt: Long?,
)
