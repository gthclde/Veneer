package io.github.gthclde.veneer.data.db

import androidx.room3.ColumnInfo
import androidx.room3.Embedded

/** A video in a list, with the saved resume position for its progress bar (null if none). */
data class VideoWithPosition(
    @Embedded val video: VideoEntity,
    @ColumnInfo(name = "position_ms") val positionMs: Long?,
)

data class HistoryItem(
    @Embedded val video: VideoEntity,
    @ColumnInfo(name = "last_watched_at") val lastWatchedAt: Long,
    @ColumnInfo(name = "watch_count") val watchCount: Int,
    @ColumnInfo(name = "position_ms") val positionMs: Long?,
)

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
)
