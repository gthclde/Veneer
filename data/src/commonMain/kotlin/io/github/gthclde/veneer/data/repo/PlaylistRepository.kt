package io.github.gthclde.veneer.data.repo

import androidx.room3.withWriteTransaction
import io.github.gthclde.veneer.data.db.PlaylistEntity
import io.github.gthclde.veneer.data.db.PlaylistEntry
import io.github.gthclde.veneer.data.db.PlaylistItemEntity
import io.github.gthclde.veneer.data.db.PlaylistSummary
import io.github.gthclde.veneer.data.db.SavedPlaylistEntity
import io.github.gthclde.veneer.data.db.VeneerDatabase
import io.github.gthclde.veneer.data.db.VideoEntity
import kotlinx.coroutines.flow.Flow

/** Local playlists, plus YouTube playlists saved as bookmarks. Positions are kept 0..n-1. */
class PlaylistRepository(
    private val db: VeneerDatabase,
    private val clock: WallClock,
) {
    fun observePlaylists(): Flow<List<PlaylistSummary>> = db.playlists().observeSummaries()

    fun observeEntries(playlistId: Long): Flow<List<PlaylistEntry>> = db.playlists().observeEntries(playlistId)

    /** The playlist itself (name), or null once deleted. */
    fun observePlaylist(playlistId: Long): Flow<PlaylistEntity?> = db.playlists().observe(playlistId)

    /** Creates a playlist named [name] holding [videos]; returns its ID. */
    suspend fun createWith(name: String, videos: List<VideoEntity>): Long {
        var id = 0L
        db.withWriteTransaction {
            id = create(name)
            add(id, videos)
        }
        return id
    }

    suspend fun create(name: String): Long {
        val now = clock.nowMillis()
        return db.playlists().insert(PlaylistEntity(name = name.trim(), createdAt = now, updatedAt = now))
    }

    suspend fun rename(playlistId: Long, name: String) = db.playlists().rename(playlistId, name.trim(), clock.nowMillis())

    suspend fun delete(playlistId: Long) = db.playlists().delete(playlistId)

    /** Appends [videos] in order. A video may appear in a playlist more than once. */
    suspend fun add(playlistId: Long, videos: List<VideoEntity>) {
        if (videos.isEmpty()) return
        db.withWriteTransaction {
            saveVideos(db, videos)
            val first = db.playlists().nextPosition(playlistId)
            db.playlists().insertItems(
                videos.mapIndexed { i, video -> PlaylistItemEntity(playlistId = playlistId, videoId = video.id, position = first + i) },
            )
            db.playlists().touch(playlistId, clock.nowMillis())
        }
    }

    suspend fun removeItem(playlistId: Long, itemId: Long) {
        db.withWriteTransaction {
            db.playlists().deleteItem(itemId)
            renumber(playlistId, db.playlists().items(playlistId).map { it.id })
        }
    }

    /** Moves the item at [from] to [to] (both 0-based positions). */
    suspend fun move(playlistId: Long, from: Int, to: Int) {
        db.withWriteTransaction {
            val ids = db.playlists().items(playlistId).map { it.id }.toMutableList()
            if (from !in ids.indices || to !in ids.indices || from == to) return@withWriteTransaction
            ids.add(to, ids.removeAt(from))
            renumber(playlistId, ids)
        }
    }

    private suspend fun renumber(playlistId: Long, orderedItemIds: List<Long>) {
        orderedItemIds.forEachIndexed { index, id -> db.playlists().setPosition(id, index) }
        db.playlists().touch(playlistId, clock.nowMillis())
    }

    fun observeSaved(): Flow<List<SavedPlaylistEntity>> = db.savedPlaylists().observeAll()

    suspend fun save(playlist: SavedPlaylistEntity) = db.savedPlaylists().upsert(listOf(playlist))

    suspend fun removeSaved(playlistId: String) = db.savedPlaylists().delete(playlistId)
}
