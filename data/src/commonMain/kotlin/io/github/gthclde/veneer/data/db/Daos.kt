package io.github.gthclde.veneer.data.db

import androidx.room3.Dao
import androidx.room3.Insert
import androidx.room3.OnConflictStrategy
import androidx.room3.Query
import androidx.room3.Upsert
import kotlinx.coroutines.flow.Flow

@Dao
interface VideoDao {
    @Query("SELECT * FROM videos WHERE id = :id")
    suspend fun get(id: String): VideoEntity?

    @Query("SELECT * FROM videos WHERE id IN (:ids)")
    suspend fun getAll(ids: List<String>): List<VideoEntity>

    /** Insert or update in place; never delete-and-reinsert, which would cascade to history. */
    @Upsert
    suspend fun upsert(videos: List<VideoEntity>)

    /** Viewer counts belong to streams on air: they are cleared for any other state. */
    @Query(
        "UPDATE videos SET live_status = :status, live_start_at = COALESCE(:startAt, live_start_at), is_live = (:status = 'live'), " +
            "live_viewers = CASE WHEN :status = 'live' THEN live_viewers END, updated_at = :at WHERE id = :id",
    )
    suspend fun setLiveStatus(id: String, status: String, startAt: Long?, at: Long)

    @Query("UPDATE videos SET live_viewers = :viewers WHERE id = :id")
    suspend fun setLiveViewers(id: String, viewers: String?)

    /** Streams of [channelId] whose state can still change (upcoming or live). */
    @Query("SELECT * FROM videos WHERE channel_id = :channelId AND live_status IN ('upcoming', 'live')")
    suspend fun openStreams(channelId: String): List<VideoEntity>

    @Query("SELECT * FROM videos WHERE channel_id = :channelId AND live_status = 'live'")
    suspend fun liveStreams(channelId: String): List<VideoEntity>

    /** Whether any stream of the channel is known (upcoming, live or ended). */
    @Query("SELECT EXISTS(SELECT 1 FROM videos WHERE channel_id = :channelId AND live_status IN ('upcoming', 'live', 'ended'))")
    suspend fun hasStreams(channelId: String): Boolean

    /**
     * Deletes the videos nothing refers to: not in the feed, the history, a playlist or the
     * hidden ones, and without a resume position. The streams of subscribed channels stay, also
     * ended ones: [hasStreams] goes by them. Returns how many were deleted.
     */
    @Query(
        """
        DELETE FROM videos WHERE
        NOT EXISTS (SELECT 1 FROM feed_entries f WHERE f.video_id = videos.id)
        AND NOT EXISTS (SELECT 1 FROM watch_history h WHERE h.video_id = videos.id)
        AND NOT EXISTS (SELECT 1 FROM playback_positions p WHERE p.video_id = videos.id)
        AND NOT EXISTS (SELECT 1 FROM playlist_items i WHERE i.video_id = videos.id)
        AND NOT EXISTS (SELECT 1 FROM feed_hidden x WHERE x.video_id = videos.id)
        AND NOT (COALESCE(live_status, '') IN ('upcoming', 'live', 'ended')
            AND EXISTS (SELECT 1 FROM subscriptions s WHERE s.channel_id = videos.channel_id))
        """,
    )
    suspend fun deleteUnused(): Int
}

@Dao
interface SubscriptionDao {
    @Query("SELECT * FROM subscriptions ORDER BY name COLLATE NOCASE")
    fun observeAll(): Flow<List<SubscriptionEntity>>

    @Query("SELECT * FROM subscriptions ORDER BY name COLLATE NOCASE")
    suspend fun getAll(): List<SubscriptionEntity>

    @Query("SELECT EXISTS(SELECT 1 FROM subscriptions WHERE channel_id = :channelId)")
    fun observeIsSubscribed(channelId: String): Flow<Boolean>

    @Upsert
    suspend fun upsert(subscriptions: List<SubscriptionEntity>)

    @Query("DELETE FROM subscriptions WHERE channel_id = :channelId")
    suspend fun delete(channelId: String)

    @Query("UPDATE subscriptions SET name = :name WHERE channel_id = :channelId")
    suspend fun rename(channelId: String, name: String)

    @Query("UPDATE subscriptions SET avatar_url = :url WHERE channel_id = :channelId")
    suspend fun setAvatar(channelId: String, url: String)

    @Query("SELECT avatar_url IS NULL FROM subscriptions WHERE channel_id = :channelId")
    suspend fun lacksAvatar(channelId: String): Boolean?

    @Query("UPDATE subscriptions SET last_refreshed_at = :at, refresh_failures = 0 WHERE channel_id = :channelId")
    suspend fun markRefreshed(channelId: String, at: Long)

    @Query("UPDATE subscriptions SET refresh_failures = refresh_failures + 1 WHERE channel_id = :channelId")
    suspend fun markRefreshFailed(channelId: String)

    /** Channels never refreshed, or last refreshed before [before]; oldest first. */
    @Query(
        "SELECT * FROM subscriptions WHERE last_refreshed_at IS NULL OR last_refreshed_at < :before " +
            "ORDER BY last_refreshed_at IS NOT NULL, last_refreshed_at",
    )
    suspend fun dueForRefresh(before: Long): List<SubscriptionEntity>
}

@Dao
interface FeedDao {
    @Upsert
    suspend fun upsert(entries: List<FeedEntryEntity>)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertMissing(entries: List<FeedEntryEntity>)

    /**
     * Newest first; only videos of channels that are still subscribed. [shorts] picks the Shorts
     * feed or the videos feed (videos not known to be Shorts). [hideWatched] leaves out fully
     * watched videos; hidden ("not interested") ones are left out unless [showHidden].
     */
    @Query(
        """
        SELECT v.*, p.position_ms, h.finished_at, (x.video_id IS NOT NULL) AS hidden FROM feed_entries f
        JOIN videos v ON v.id = f.video_id
        JOIN subscriptions s ON s.channel_id = f.channel_id
        LEFT JOIN playback_positions p ON p.video_id = v.id
        LEFT JOIN watch_history h ON h.video_id = v.id
        LEFT JOIN feed_hidden x ON x.video_id = v.id
        WHERE COALESCE(v.is_short, 0) = :shorts
          AND COALESCE(v.live_status, '') NOT IN ('upcoming', 'live')
          AND (:hideWatched = 0 OR h.finished_at IS NULL)
          AND (:showHidden = 1 OR x.video_id IS NULL)
        ORDER BY CASE WHEN v.live_status = 'ended' THEN COALESCE(v.live_start_at, v.published_at) ELSE v.published_at END DESC, v.id
        LIMIT :limit
        """,
    )
    fun observeFeed(shorts: Boolean, hideWatched: Boolean, showHidden: Boolean, limit: Int): Flow<List<FeedItem>>

    /**
     * Streams of subscribed channels in one [status]: "live" (newest start first) or
     * "upcoming" (soonest first). Hidden and watched filters as in [observeFeed].
     */
    @Query(
        """
        SELECT v.*, p.position_ms, h.finished_at, (x.video_id IS NOT NULL) AS hidden FROM feed_entries f
        JOIN videos v ON v.id = f.video_id
        JOIN subscriptions s ON s.channel_id = f.channel_id
        LEFT JOIN playback_positions p ON p.video_id = v.id
        LEFT JOIN watch_history h ON h.video_id = v.id
        LEFT JOIN feed_hidden x ON x.video_id = v.id
        WHERE v.live_status = :status
          AND (:hideWatched = 0 OR h.finished_at IS NULL)
          AND (:showHidden = 1 OR x.video_id IS NULL)
        ORDER BY CASE WHEN :status = 'upcoming' THEN v.live_start_at END ASC,
                 CASE WHEN :status <> 'upcoming' THEN v.live_start_at END DESC, v.id
        """,
    )
    fun observeStreams(status: String, hideWatched: Boolean, showHidden: Boolean): Flow<List<FeedItem>>

    @Query("DELETE FROM feed_entries WHERE channel_id = :channelId")
    suspend fun deleteForChannel(channelId: String)

    @Query("DELETE FROM feed_entries WHERE video_id = :videoId")
    suspend fun deleteVideo(videoId: String)

    /**
     * Keeps the newest [keep] entries of a channel, counted separately for Shorts and other
     * videos, so a channel posting many Shorts does not push its videos out.
     */
    @Query(
        """
        DELETE FROM feed_entries WHERE channel_id = :channelId
        AND video_id NOT IN (SELECT id FROM videos WHERE live_status IN ('upcoming', 'live'))
        AND video_id NOT IN (
            SELECT video_id FROM (
                SELECT f.video_id FROM feed_entries f JOIN videos v ON v.id = f.video_id
                WHERE f.channel_id = :channelId AND COALESCE(v.is_short, 0) = 0
                ORDER BY v.published_at DESC LIMIT :keep
            )
            UNION ALL
            SELECT video_id FROM (
                SELECT f.video_id FROM feed_entries f JOIN videos v ON v.id = f.video_id
                WHERE f.channel_id = :channelId AND COALESCE(v.is_short, 0) = 1
                ORDER BY v.published_at DESC LIMIT :keep
            )
        )
        """,
    )
    suspend fun prune(channelId: String, keep: Int)
}

@Dao
interface HistoryDao {
    /** Records that playback of a video started. */
    @Query(
        "INSERT INTO watch_history (video_id, last_watched_at, watch_count) VALUES (:videoId, :at, 1) " +
            "ON CONFLICT(video_id) DO UPDATE SET last_watched_at = :at, watch_count = watch_count + 1",
    )
    suspend fun recordWatch(videoId: String, at: Long)

    /**
     * Marks a video as fully watched. A video not in the history yet gets an entry without a
     * play (watch_count 0), so the history shows it and "unwatched" can remove it again.
     */
    @Query(
        "INSERT INTO watch_history (video_id, last_watched_at, watch_count, finished_at) VALUES (:videoId, :at, 0, :at) " +
            "ON CONFLICT(video_id) DO UPDATE SET finished_at = :at",
    )
    suspend fun markFinished(videoId: String, at: Long)

    /** Undoes [markFinished]: entries that only existed for the mark go, others stay as started. */
    @Query("DELETE FROM watch_history WHERE video_id = :videoId AND watch_count = 0")
    suspend fun deleteIfNeverPlayed(videoId: String)

    @Query("UPDATE watch_history SET finished_at = NULL WHERE video_id = :videoId")
    suspend fun clearFinished(videoId: String)

    @Query("SELECT video_id FROM watch_history WHERE finished_at IS NOT NULL AND video_id IN (:videoIds)")
    fun observeFinished(videoIds: List<String>): Flow<List<String>>

    @Upsert
    suspend fun upsert(entries: List<HistoryEntity>)

    @Query(
        """
        SELECT v.*, h.last_watched_at, h.watch_count, p.position_ms, h.finished_at FROM watch_history h
        JOIN videos v ON v.id = h.video_id
        LEFT JOIN playback_positions p ON p.video_id = v.id
        ORDER BY h.last_watched_at DESC
        """,
    )
    fun observeAll(): Flow<List<HistoryItem>>

    @Query("SELECT * FROM watch_history WHERE video_id = :videoId")
    suspend fun get(videoId: String): HistoryEntity?

    @Query("DELETE FROM watch_history WHERE video_id = :videoId")
    suspend fun delete(videoId: String)

    @Query("DELETE FROM watch_history")
    suspend fun clear()
}

@Dao
interface PositionDao {
    @Query("SELECT * FROM playback_positions WHERE video_id = :videoId")
    suspend fun get(videoId: String): PlaybackPositionEntity?

    @Upsert
    suspend fun upsert(positions: List<PlaybackPositionEntity>)

    @Query("DELETE FROM playback_positions WHERE video_id = :videoId")
    suspend fun delete(videoId: String)

    @Query("DELETE FROM playback_positions")
    suspend fun clear()

    @Query("SELECT * FROM playback_positions WHERE video_id IN (:videoIds)")
    fun observeFor(videoIds: List<String>): Flow<List<PlaybackPositionEntity>>
}

@Dao
interface FeedHiddenDao {
    @Upsert
    suspend fun hide(entry: FeedHiddenEntity)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertMissing(entries: List<FeedHiddenEntity>)

    @Query("DELETE FROM feed_hidden WHERE video_id = :videoId")
    suspend fun unhide(videoId: String)

    /** Which of [videoIds] are hidden from the feed (channel pages show them dimmed). */
    @Query("SELECT video_id FROM feed_hidden WHERE video_id IN (:videoIds)")
    fun observeAmong(videoIds: List<String>): Flow<List<String>>
}

@Dao
interface PlaylistDao {
    @Insert
    suspend fun insert(playlist: PlaylistEntity): Long

    @Query("SELECT * FROM playlists ORDER BY id")
    suspend fun getAll(): List<PlaylistEntity>

    @Query("UPDATE playlists SET name = :name, updated_at = :at WHERE id = :playlistId")
    suspend fun rename(playlistId: Long, name: String, at: Long)

    @Query("UPDATE playlists SET updated_at = :at WHERE id = :playlistId")
    suspend fun touch(playlistId: Long, at: Long)

    @Query("DELETE FROM playlists WHERE id = :playlistId")
    suspend fun delete(playlistId: Long)

    @Query("SELECT * FROM playlists WHERE id = :playlistId")
    fun observe(playlistId: Long): Flow<PlaylistEntity?>

    @Query("SELECT * FROM playlists WHERE name = :name LIMIT 1")
    suspend fun findByName(name: String): PlaylistEntity?

    @Query(
        """
        SELECT pl.id, pl.name, pl.updated_at,
            (SELECT COUNT(*) FROM playlist_items i WHERE i.playlist_id = pl.id) AS item_count,
            (SELECT i.video_id FROM playlist_items i WHERE i.playlist_id = pl.id ORDER BY i.position LIMIT 1) AS first_video_id
        FROM playlists pl ORDER BY pl.name COLLATE NOCASE
        """,
    )
    fun observeSummaries(): Flow<List<PlaylistSummary>>

    @Query(
        """
        SELECT i.id AS item_id, i.position, v.*, p.position_ms, h.finished_at FROM playlist_items i
        JOIN videos v ON v.id = i.video_id
        LEFT JOIN playback_positions p ON p.video_id = v.id
        LEFT JOIN watch_history h ON h.video_id = v.id
        WHERE i.playlist_id = :playlistId ORDER BY i.position
        """,
    )
    fun observeEntries(playlistId: Long): Flow<List<PlaylistEntry>>

    @Query("SELECT * FROM playlist_items WHERE playlist_id = :playlistId ORDER BY position")
    suspend fun items(playlistId: Long): List<PlaylistItemEntity>

    @Query("SELECT COALESCE(MAX(position) + 1, 0) FROM playlist_items WHERE playlist_id = :playlistId")
    suspend fun nextPosition(playlistId: Long): Int

    @Insert
    suspend fun insertItems(items: List<PlaylistItemEntity>)

    @Query("DELETE FROM playlist_items WHERE id = :itemId")
    suspend fun deleteItem(itemId: Long)

    @Query("UPDATE playlist_items SET position = :position WHERE id = :itemId")
    suspend fun setPosition(itemId: Long, position: Int)
}

@Dao
interface SavedPlaylistDao {
    @Query("SELECT * FROM saved_playlists ORDER BY name COLLATE NOCASE")
    fun observeAll(): Flow<List<SavedPlaylistEntity>>

    @Upsert
    suspend fun upsert(playlists: List<SavedPlaylistEntity>)

    /** Row IDs; -1 for one that was there already. */
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertMissing(playlists: List<SavedPlaylistEntity>): List<Long>

    @Query("DELETE FROM saved_playlists WHERE id = :playlistId")
    suspend fun delete(playlistId: String)
}

@Dao
interface SearchDao {
    @Query(
        "INSERT INTO search_history (query, last_searched_at, search_count) VALUES (:query, :at, 1) " +
            "ON CONFLICT(query) DO UPDATE SET last_searched_at = :at, search_count = search_count + 1",
    )
    suspend fun record(query: String, at: Long)

    @Upsert
    suspend fun upsert(entries: List<SearchEntity>)

    /** Earlier searches starting with [prefix] (already LIKE-escaped with '\'), newest first. */
    @Query(
        "SELECT query FROM search_history WHERE query LIKE :prefix || '%' ESCAPE '\\' " +
            "ORDER BY last_searched_at DESC LIMIT :limit",
    )
    fun observeMatching(prefix: String, limit: Int): Flow<List<String>>

    @Query("DELETE FROM search_history WHERE query = :query")
    suspend fun delete(query: String)

    @Query("SELECT * FROM search_history WHERE query = :query")
    suspend fun get(query: String): SearchEntity?

    @Query("DELETE FROM search_history")
    suspend fun clear()
}
