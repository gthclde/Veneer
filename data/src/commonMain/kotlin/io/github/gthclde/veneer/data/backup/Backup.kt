package io.github.gthclde.veneer.data.backup

import io.github.gthclde.veneer.data.db.FeedEntryEntity
import io.github.gthclde.veneer.data.db.FeedHiddenEntity
import io.github.gthclde.veneer.data.db.HistoryEntity
import io.github.gthclde.veneer.data.db.PlaybackPositionEntity
import io.github.gthclde.veneer.data.db.PlaylistEntity
import io.github.gthclde.veneer.data.db.SavedPlaylistEntity
import io.github.gthclde.veneer.data.db.SearchEntity
import io.github.gthclde.veneer.data.db.SubscriptionEntity
import io.github.gthclde.veneer.data.db.VideoEntity
import io.github.gthclde.veneer.data.importer.ImportCounts
import io.github.gthclde.veneer.data.importer.Importable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.longOrNull

/**
 * What a Veneer backup ([BackupWriter]) holds, read back (issue #28). Columns this version
 * does not know are ignored and missing ones take their default, so backups of older versions
 * keep working; a row without what it cannot do without is left out and counted.
 */
data class Backup(
    val videos: List<VideoEntity>,
    val subscriptions: List<SubscriptionEntity>,
    val feed: List<FeedEntryEntity>,
    val hidden: List<FeedHiddenEntity>,
    val history: List<HistoryEntity>,
    val positions: List<PlaybackPositionEntity>,
    val playlists: List<Playlist>,
    val savedPlaylists: List<SavedPlaylistEntity>,
    val searches: List<SearchEntity>,
    /** The settings by their stored name: Boolean, Long, Double or String. */
    val settings: Map<String, Any>,
    /** Rows that could not be read. */
    val unreadable: Int,
) : Importable {
    data class Playlist(val entity: PlaylistEntity, val videoIds: List<String>)

    override val counts get() = ImportCounts(
        subscriptions = subscriptions.size,
        history = history.size,
        positions = positions.size,
        watched = history.count { it.finishedAt != null },
        playlists = playlists.size,
        savedPlaylists = savedPlaylists.size,
        searches = searches.size,
        skipped = unreadable,
    )

    override val isEmpty get() = videos.isEmpty() && subscriptions.isEmpty() && hidden.isEmpty() && searches.isEmpty() &&
        playlists.isEmpty() && savedPlaylists.isEmpty() && positions.isEmpty() && settings.isEmpty()

    /** The file needs a newer version of the app. */
    class NewerVersion(version: Long) : Exception("backup format $version")

    companion object {
        /** Null when [text] is not a Veneer backup; throws when it is one but cannot be read. */
        fun parse(text: String): Backup? {
            val root = runCatching { Json.parseToJsonElement(text) }.getOrNull() as? JsonObject ?: return null
            if (root.text("format") != BackupWriter.FORMAT) return null
            val version = root.long("version") ?: error("backup without a version")
            if (version > BackupWriter.VERSION) throw NewerVersion(version)
            return Reader(root["tables"] as? JsonObject ?: error("backup without tables")).read(root["settings"] as? JsonObject)
        }
    }

    private class Reader(private val tables: JsonObject) {
        private var unreadable = 0

        /** The rows of [table]; [row] gives null for one that lacks something it needs. */
        private fun <T : Any> rows(table: String, row: (JsonObject) -> T?): List<T> =
            (tables[table] as? JsonArray).orEmpty().mapNotNull { element ->
                (element as? JsonObject)?.let(row).also { if (it == null) unreadable++ }
            }

        private class Item(val playlistId: Long, val videoId: String, val position: Long)

        fun read(settings: JsonObject?): Backup {
            val videos = rows("videos") { r ->
                VideoEntity(
                    id = r.text("id") ?: return@rows null,
                    title = r.text("title") ?: return@rows null,
                    channelId = r.text("channel_id"),
                    channelName = r.text("channel_name"),
                    durationSeconds = r.long("duration_seconds"),
                    publishedAt = r.long("published_at"),
                    isShort = r.long("is_short")?.let { it != 0L },
                    isLive = r.long("is_live") == 1L,
                    updatedAt = r.long("updated_at") ?: 0,
                    liveStatus = r.text("live_status"),
                    liveStartAt = r.long("live_start_at"),
                    viewCount = r.long("view_count"),
                    liveViewers = r.text("live_viewers"),
                )
            }
            val known = videos.mapTo(HashSet()) { it.id }
            fun JsonObject.video() = text("video_id")?.takeIf { it in known }
            val items = rows("playlist_items") { r ->
                Item(r.long("playlist_id") ?: return@rows null, r.video() ?: return@rows null, r.long("position") ?: 0)
            }.groupBy { it.playlistId }
            return Backup(
                videos = videos,
                subscriptions = rows("subscriptions") { r ->
                    val id = r.text("channel_id") ?: return@rows null
                    SubscriptionEntity(
                        channelId = id,
                        name = r.text("name") ?: id,
                        avatarUrl = r.text("avatar_url"),
                        subscribedAt = r.long("subscribed_at") ?: 0,
                        lastRefreshedAt = r.long("last_refreshed_at"),
                        refreshFailures = r.long("refresh_failures")?.toInt() ?: 0,
                    )
                },
                feed = rows("feed_entries") { r ->
                    FeedEntryEntity(r.video() ?: return@rows null, r.text("channel_id") ?: return@rows null, r.long("fetched_at") ?: 0)
                },
                hidden = rows("feed_hidden") { r -> FeedHiddenEntity(r.text("video_id") ?: return@rows null, r.long("hidden_at") ?: 0) },
                history = rows("watch_history") { r ->
                    HistoryEntity(
                        videoId = r.video() ?: return@rows null,
                        lastWatchedAt = r.long("last_watched_at") ?: return@rows null,
                        watchCount = r.long("watch_count")?.toInt() ?: 1,
                        finishedAt = r.long("finished_at"),
                    )
                },
                positions = rows("playback_positions") { r ->
                    PlaybackPositionEntity(r.text("video_id") ?: return@rows null, r.long("position_ms") ?: return@rows null, r.long("updated_at") ?: 0)
                },
                playlists = rows("playlists") { r ->
                    val created = r.long("created_at") ?: 0
                    Playlist(
                        PlaylistEntity(name = r.text("name") ?: return@rows null, createdAt = created, updatedAt = r.long("updated_at") ?: created),
                        items[r.long("id")].orEmpty().sortedBy { it.position }.map { it.videoId },
                    )
                },
                savedPlaylists = rows("saved_playlists") { r ->
                    SavedPlaylistEntity(
                        id = r.text("id") ?: return@rows null,
                        name = r.text("name") ?: return@rows null,
                        channelName = r.text("channel_name"),
                        itemCount = r.long("item_count")?.toInt(),
                        thumbnailUrl = r.text("thumbnail_url"),
                        savedAt = r.long("saved_at") ?: 0,
                    )
                },
                searches = rows("search_history") { r ->
                    SearchEntity(r.text("query") ?: return@rows null, r.long("last_searched_at") ?: 0, r.long("search_count")?.toInt() ?: 1)
                },
                settings = settings.orEmpty().mapNotNull { (key, value) -> (value as? JsonPrimitive)?.plain()?.let { key to it } }.toMap(),
                unreadable = unreadable,
            )
        }

        private fun JsonPrimitive.plain(): Any? = if (isString) content else booleanOrNull ?: longOrNull ?: content.toDoubleOrNull()
    }
}

private fun JsonObject.text(name: String): String? = (this[name] as? JsonPrimitive)?.takeIf { it.isString }?.contentOrNull
private fun JsonObject.long(name: String): Long? = (this[name] as? JsonPrimitive)?.takeIf { !it.isString }?.longOrNull
