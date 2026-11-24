package io.github.gthclde.veneer.data.repo

import androidx.room3.withWriteTransaction
import io.github.gthclde.veneer.data.db.HistoryItem
import io.github.gthclde.veneer.data.db.PlaybackPositionEntity
import io.github.gthclde.veneer.data.db.VeneerDatabase
import io.github.gthclde.veneer.data.db.VideoEntity
import kotlinx.coroutines.flow.Flow

/** Watch history and resume positions. */
class HistoryRepository(
    private val db: VeneerDatabase,
    private val settings: PrivacySettings,
    private val clock: WallClock,
) {
    fun observeHistory(): Flow<List<HistoryItem>> = db.history().observeAll()

    /** Playback of [video] started: that counts as watched (brainstorm Q14). */
    suspend fun onPlaybackStarted(video: VideoEntity) {
        if (!settings.recordsWatchHistory) return
        db.withWriteTransaction {
            saveVideo(db, video)
            db.history().recordWatch(video.id, clock.nowMillis())
        }
    }

    /** Called regularly during playback. */
    suspend fun savePosition(videoId: String, positionMs: Long) {
        if (!settings.recordsPositions) return
        db.positions().upsert(listOf(PlaybackPositionEntity(videoId, positionMs.coerceAtLeast(0), clock.nowMillis())))
    }

    /**
     * Where to start [videoId], or null to start from the beginning: resume is off, nothing is
     * saved, the saved position is in the first seconds, or it is within the last
     * [END_MARGIN_MS] of the video (then it counts as finished).
     */
    suspend fun resumePositionMs(videoId: String, durationMs: Long?): Long? {
        if (!settings.resumePlaybackEnabled) return null
        val position = db.positions().get(videoId)?.positionMs ?: return null
        if (position < START_MARGIN_MS) return null
        if (durationMs != null && durationMs - position <= END_MARGIN_MS) return null
        return position
    }

    /** The video was watched to the end: next time it starts from the beginning. */
    suspend fun forgetPosition(videoId: String) = db.positions().delete(videoId)

    suspend fun removeFromHistory(videoId: String) = db.history().delete(videoId)

    suspend fun clearWatchHistory() = db.history().clear()

    suspend fun clearPlaybackPositions() = db.positions().clear()

    companion object {
        const val START_MARGIN_MS = 5_000L
        const val END_MARGIN_MS = 10_000L
    }
}

/** Stores [video], keeping anything already known that [video] does not carry. */
internal suspend fun saveVideo(db: VeneerDatabase, video: VideoEntity) {
    val existing = db.videos().get(video.id)
    db.videos().upsert(listOf(existing?.mergedWith(video) ?: video))
}

internal suspend fun saveVideos(db: VeneerDatabase, videos: List<VideoEntity>) {
    if (videos.isEmpty()) return
    val existing = db.videos().getAll(videos.map { it.id }).associateBy { it.id }
    db.videos().upsert(videos.map { existing[it.id]?.mergedWith(it) ?: it })
}
