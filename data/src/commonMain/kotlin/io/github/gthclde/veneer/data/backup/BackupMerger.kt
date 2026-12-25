package io.github.gthclde.veneer.data.backup

import androidx.room3.withWriteTransaction
import io.github.gthclde.veneer.data.db.PlaylistItemEntity
import io.github.gthclde.veneer.data.db.VeneerDatabase
import io.github.gthclde.veneer.data.importer.ImportReport

/**
 * Merges a Veneer backup into the database, in one transaction (issue #28). Nothing is removed,
 * importing twice changes nothing the second time, and into an empty app it gives back exactly
 * what was exported:
 * - videos: the later update wins, and nothing known is replaced by "unknown";
 * - subscriptions, bookmarked playlists, hidden videos: what is there stays, the rest is added;
 * - history and searches: the later date and the higher count;
 * - resume positions: the later one, but none for a video finished since;
 * - playlists: the same one (name and creation time), else one of that name that was there
 *   before, gets the videos it does not have. Two of one name in the backup stay two.
 */
class BackupMerger(private val db: VeneerDatabase) {

    suspend fun write(backup: Backup): ImportReport {
        var historyEntries = 0
        var watched = 0
        var positions = 0
        var playlistsCreated = 0
        var playlistItems = 0
        var savedPlaylists = 0
        var searches = 0
        var subscriptionsAdded = 0

        db.withWriteTransaction {
            // Videos first: the feed, history and playlists refer to them.
            for (part in backup.videos.chunked(CHUNK)) {
                val existing = db.videos().getAll(part.map { it.id }).associateBy { it.id }
                db.videos().upsert(
                    part.map { video ->
                        val here = existing[video.id]
                        when {
                            here == null -> video
                            here.updatedAt >= video.updatedAt -> video.mergedWith(here)
                            else -> here.mergedWith(video)
                        }
                    },
                )
            }

            val subscribed = db.subscriptions().getAll().mapTo(HashSet()) { it.channelId }
            val newChannels = backup.subscriptions.filter { it.channelId !in subscribed }
            db.subscriptions().upsert(newChannels)
            subscriptionsAdded = newChannels.size

            db.feed().insertMissing(backup.feed)
            db.hidden().insertMissing(backup.hidden)

            for (entry in backup.history) {
                val here = db.history().get(entry.videoId)
                val merged = here?.copy(
                    lastWatchedAt = maxOf(here.lastWatchedAt, entry.lastWatchedAt),
                    watchCount = maxOf(here.watchCount, entry.watchCount),
                    finishedAt = listOfNotNull(here.finishedAt, entry.finishedAt).maxOrNull(),
                ) ?: entry
                if (merged == here) continue
                db.history().upsert(listOf(merged))
                historyEntries++
                if (here?.finishedAt == null && merged.finishedAt != null) watched++
            }

            for (position in backup.positions) {
                val here = db.positions().get(position.videoId)
                if (here != null && here.updatedAt >= position.updatedAt) continue
                val finished = db.history().get(position.videoId)?.finishedAt
                if (here == null && finished != null && finished > position.updatedAt) continue
                db.positions().upsert(listOf(position))
                positions++
            }

            // Each playlist here is taken by one of the backup at most, the exact matches first.
            val free = db.playlists().getAll().toMutableList()
            val exact = backup.playlists.map { p ->
                free.firstOrNull { it.name == p.entity.name && it.createdAt == p.entity.createdAt }?.also { free -= it }
            }
            backup.playlists.forEachIndexed { i, playlist ->
                val here = exact[i] ?: free.firstOrNull { it.name == playlist.entity.name }?.also { free -= it }
                val id = here?.id ?: db.playlists().insert(playlist.entity)
                if (here == null) playlistsCreated++
                val have = db.playlists().items(id).mapTo(HashSet()) { it.videoId }
                val missing = if (here == null) playlist.videoIds else playlist.videoIds.filter { it !in have }.distinct()
                if (missing.isEmpty()) return@forEachIndexed
                val first = db.playlists().nextPosition(id)
                db.playlists().insertItems(missing.mapIndexed { n, video -> PlaylistItemEntity(playlistId = id, videoId = video, position = first + n) })
                if (here != null) db.playlists().touch(id, maxOf(here.updatedAt, playlist.entity.updatedAt))
                playlistItems += missing.size
            }

            savedPlaylists = db.savedPlaylists().insertMissing(backup.savedPlaylists).count { it >= 0 }

            for (search in backup.searches) {
                val here = db.searches().get(search.query)
                val merged = here?.copy(
                    lastSearchedAt = maxOf(here.lastSearchedAt, search.lastSearchedAt),
                    searchCount = maxOf(here.searchCount, search.searchCount),
                ) ?: search
                if (merged == here) continue
                db.searches().upsert(listOf(merged))
                searches++
            }
        }

        return ImportReport(
            subscriptionsAdded = subscriptionsAdded,
            subscriptionsKnown = backup.subscriptions.size - subscriptionsAdded,
            historyEntries = historyEntries,
            positions = positions,
            watched = watched,
            playlistsCreated = playlistsCreated,
            playlistsMerged = backup.playlists.size - playlistsCreated,
            playlistItems = playlistItems,
            savedPlaylists = savedPlaylists,
            searches = searches,
            skipped = if (backup.unreadable > 0) mapOf("unreadable" to backup.unreadable) else emptyMap(),
        )
    }

    private companion object {
        /** Below SQLite's limit of values in one query. */
        const val CHUNK = 5_000
    }
}
