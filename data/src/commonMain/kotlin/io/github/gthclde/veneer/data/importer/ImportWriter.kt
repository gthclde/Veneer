package io.github.gthclde.veneer.data.importer

import androidx.room3.withWriteTransaction
import io.github.gthclde.veneer.data.db.HistoryEntity
import io.github.gthclde.veneer.data.db.PlaybackPositionEntity
import io.github.gthclde.veneer.data.db.PlaylistEntity
import io.github.gthclde.veneer.data.db.PlaylistItemEntity
import io.github.gthclde.veneer.data.db.SavedPlaylistEntity
import io.github.gthclde.veneer.data.db.SearchEntity
import io.github.gthclde.veneer.data.db.SubscriptionEntity
import io.github.gthclde.veneer.data.db.VeneerDatabase
import io.github.gthclde.veneer.data.db.VideoEntity
import io.github.gthclde.veneer.data.repo.WallClock
import io.github.gthclde.veneer.data.repo.saveVideos

/**
 * Writes an import into Veneer's database, merging with what is there, in one transaction.
 * Importing the same file twice changes nothing the second time:
 * - subscriptions already present stay as they are;
 * - history keeps the later "last watched" and the higher play count;
 * - a resume position is only taken where Veneer has none; "finished" marks are added;
 * - a playlist whose name exists gets only the videos it does not have yet;
 * - searches keep the later date.
 * The import is an explicit request, so it is written whatever the history settings say.
 */
class ImportWriter(private val db: VeneerDatabase, private val clock: WallClock) {

    suspend fun write(data: ImportData): ImportReport {
        val now = clock.nowMillis()
        var subscriptionsAdded = 0
        var subscriptionsKnown = 0
        var historyEntries = 0
        var positions = 0
        var watched = 0
        var playlistsCreated = 0
        var playlistsMerged = 0
        var playlistItems = 0

        db.withWriteTransaction {
            // Subscriptions.
            val known = db.subscriptions().getAll().map { it.channelId }.toSet()
            val newChannels = data.subscriptions.filter { it.channelId !in known }
            subscriptionsKnown = data.subscriptions.size - newChannels.size
            db.subscriptions().upsert(newChannels.map { SubscriptionEntity(it.channelId, it.name, it.avatarUrl, subscribedAt = now) })
            subscriptionsAdded = newChannels.size

            // Videos first: history, positions and playlists refer to them.
            saveVideos(
                db,
                data.videos.map {
                    VideoEntity(it.id, it.title, it.channelId, it.channelName, it.durationSeconds, it.publishedAt, it.isShort, it.isLive, updatedAt = now)
                },
            )
            val stored = data.videos.map { it.id }.toSet()

            // History: later date, higher count.
            for (watch in data.history) {
                if (watch.videoId !in stored) continue
                val existing = db.history().get(watch.videoId)
                val merged = existing?.copy(
                    lastWatchedAt = maxOf(existing.lastWatchedAt, watch.lastWatchedAt),
                    watchCount = maxOf(existing.watchCount, watch.watchCount),
                ) ?: HistoryEntity(watch.videoId, watch.lastWatchedAt, watch.watchCount)
                if (merged != existing) {
                    db.history().upsert(listOf(merged))
                    historyEntries++
                }
            }

            // Positions and "finished".
            val lastWatched = data.history.associate { it.videoId to it.lastWatchedAt }
            for (position in data.positions) {
                if (position.videoId !in stored) continue
                if (position.finished) {
                    val entry = db.history().get(position.videoId)
                    if (entry?.finishedAt == null) {
                        db.history().markFinished(position.videoId, lastWatched[position.videoId] ?: entry?.lastWatchedAt ?: now)
                        watched++
                    }
                } else if (db.positions().get(position.videoId) == null) {
                    db.positions().upsert(listOf(PlaybackPositionEntity(position.videoId, position.positionMs, now)))
                    positions++
                }
            }

            // Playlists: same name means the same playlist; only missing videos are added.
            for (playlist in data.playlists) {
                val videoIds = playlist.videoIds.filter { it in stored }
                val name = playlist.name.trim().ifEmpty { "NewPipe" }
                val existing = db.playlists().findByName(name)
                val id = existing?.id ?: db.playlists().insert(PlaylistEntity(name = name, createdAt = now, updatedAt = now))
                if (existing == null) playlistsCreated++ else playlistsMerged++
                val have = db.playlists().items(id).map { it.videoId }.toSet()
                val missing = if (existing == null) videoIds else videoIds.filter { it !in have }.distinct()
                if (missing.isNotEmpty()) {
                    val first = db.playlists().nextPosition(id)
                    db.playlists().insertItems(missing.mapIndexed { i, v -> PlaylistItemEntity(playlistId = id, videoId = v, position = first + i) })
                    db.playlists().touch(id, now)
                    playlistItems += missing.size
                }
            }

            // Bookmarked YouTube playlists.
            db.savedPlaylists().upsert(
                data.savedPlaylists.map { SavedPlaylistEntity(it.playlistId, it.name, it.channelName, it.itemCount, it.thumbnailUrl, savedAt = now) },
            )

            // Searches: the later date wins; counts are not known from NewPipe (one row per search).
            for (search in data.searches) {
                val existing = db.searches().get(search.query)
                if (existing == null || existing.lastSearchedAt < search.lastSearchedAt) {
                    db.searches().upsert(listOf(SearchEntity(search.query, search.lastSearchedAt, existing?.searchCount ?: 1)))
                }
            }
        }

        return ImportReport(
            subscriptionsAdded = subscriptionsAdded,
            subscriptionsKnown = subscriptionsKnown,
            historyEntries = historyEntries,
            positions = positions,
            watched = watched,
            playlistsCreated = playlistsCreated,
            playlistsMerged = playlistsMerged,
            playlistItems = playlistItems,
            savedPlaylists = data.savedPlaylists.size,
            searches = data.searches.size,
            skipped = data.skipped,
        )
    }
}
