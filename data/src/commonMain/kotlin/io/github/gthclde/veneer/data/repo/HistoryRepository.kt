package io.github.gthclde.veneer.data.repo

import androidx.room3.withWriteTransaction
import io.github.gthclde.veneer.data.db.HistoryItem
import io.github.gthclde.veneer.data.db.PlaybackPositionEntity
import io.github.gthclde.veneer.data.db.VeneerDatabase
import io.github.gthclde.veneer.data.db.VideoEntity
import io.github.gthclde.veneer.data.db.Progress
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOf

/** Watch history and resume positions. */
class HistoryRepository(
    private val db: VeneerDatabase,
    private val settings: PrivacySettings,
    private val clock: WallClock,
) {
    fun observeHistory(): Flow<List<HistoryItem>> = db.history().observeAll()

    /** Playback of [video] started: it goes into the history, not yet as fully watched ([onPlaybackFinished]). */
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

    /** Drops the resume position, for a live stream: it has no place to come back to. */
    suspend fun forgetPosition(videoId: String) = db.positions().delete(videoId)

    /** Playback reached the end: the video counts as fully watched (if history is recorded). */
    suspend fun onPlaybackFinished(videoId: String) {
        db.withWriteTransaction {
            db.positions().delete(videoId)
            if (settings.recordsWatchHistory) db.history().markFinished(videoId, clock.nowMillis())
        }
    }

    /**
     * "Mark as watched" from a menu or swipe. An explicit request, so it is kept also while
     * the history is off or incognito is on.
     */
    suspend fun markWatched(video: VideoEntity) {
        db.withWriteTransaction {
            saveVideo(db, video)
            db.positions().delete(video.id)
            db.history().markFinished(video.id, clock.nowMillis())
        }
    }

    /** "Mark as unwatched": no longer fully watched, and no resume position. */
    suspend fun markUnwatched(videoId: String) {
        db.withWriteTransaction {
            db.positions().delete(videoId)
            db.history().deleteIfNeverPlayed(videoId)
            db.history().clearFinished(videoId)
        }
    }

    /** Progress of the given videos (for lists that come from YouTube), by video ID. */
    fun observeProgress(videoIds: List<String>): Flow<Map<String, Progress>> {
        if (videoIds.isEmpty()) return flowOf(emptyMap())
        return combine(db.positions().observeFor(videoIds), db.history().observeFinished(videoIds)) { positions, finished ->
            val finishedSet = finished.toSet()
            val byId = positions.associate { it.videoId to it.positionMs }
            (byId.keys + finishedSet).associateWith { Progress(byId[it], it in finishedSet) }
        }
    }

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
