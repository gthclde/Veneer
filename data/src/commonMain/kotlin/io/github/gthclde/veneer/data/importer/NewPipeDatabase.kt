package io.github.gthclde.veneer.data.importer

import androidx.sqlite.SQLiteConnection
import androidx.sqlite.SQLiteStatement
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import io.github.gthclde.veneer.data.repo.HistoryRepository

/**
 * Reads the database inside a NewPipe backup (`newpipe.db` in the ZIP). Written from
 * NewPipe's published Room schema files (versions 6 to 9 checked on 2026-11-27); no NewPipe
 * code is used. Columns are looked up before use, so older or newer schemas only lose what
 * they do not have. The file is only read.
 */
object NewPipeDatabase {
    private const val YOUTUBE = 0L

    fun read(path: String): ImportData = BundledSQLiteDriver().open(path).use { read(it) }

    internal fun read(db: SQLiteConnection): ImportData {
        val skipped = HashMap<String, Int>()
        val tables = db.strings("SELECT name FROM sqlite_master WHERE type = 'table'").toSet()
        fun columns(table: String): Set<String> =
            if (table in tables) db.strings("SELECT name FROM pragma_table_info('$table')").toSet() else emptySet()

        // Subscriptions.
        val subscriptions = ArrayList<ImportedChannel>()
        if ("subscriptions" in tables) {
            db.each("SELECT service_id, url, name, ${if ("avatar_url" in columns("subscriptions")) "avatar_url" else "NULL"} FROM subscriptions") { r ->
                val id = r.text(1)?.let(YouTubeIds::channel)
                if (r.getLong(0) != YOUTUBE || id == null) {
                    skipped.count("subscriptions of other services")
                } else {
                    subscriptions += ImportedChannel(id, r.text(2)?.takeIf { it.isNotBlank() } ?: id, r.text(3))
                }
            }
        }

        // Streams, by NewPipe's row ID; only YouTube videos.
        class Stream(val video: ImportedVideo)
        val streams = HashMap<Long, Stream>()
        var otherStreams = 0
        if ("streams" in tables) {
            val c = columns("streams")
            fun col(name: String) = if (name in c) name else "NULL"
            db.each(
                "SELECT uid, service_id, url, title, ${col("stream_type")}, ${col("duration")}, ${col("uploader")}, " +
                    "${col("uploader_url")}, ${col("upload_date")} FROM streams",
            ) { r ->
                val url = r.text(2).orEmpty()
                val videoId = YouTubeIds.video(url)
                if (r.getLong(1) != YOUTUBE || videoId == null) {
                    otherStreams++
                    return@each
                }
                val type = r.text(4)
                val duration = r.long(5)?.takeIf { it > 0 }
                streams[r.getLong(0)] = Stream(
                    ImportedVideo(
                        id = videoId,
                        title = r.text(3)?.takeIf { it.isNotBlank() } ?: videoId,
                        channelId = r.text(7)?.let(YouTubeIds::channel),
                        channelName = r.text(6)?.takeIf { it.isNotBlank() },
                        durationSeconds = duration,
                        publishedAt = r.long(8)?.let(::epochMillis),
                        isShort = if (YouTubeIds.isShortsUrl(url)) true else null,
                        isLive = type == "LIVE_STREAM",
                    ),
                )
            }
        }
        val used = LinkedHashSet<Long>()

        // History: one row per watch day in NewPipe; the latest date and the sum of plays.
        val history = ArrayList<ImportedWatch>()
        if ("stream_history" in tables) {
            db.each("SELECT stream_id, MAX(access_date), SUM(repeat_count) FROM stream_history GROUP BY stream_id") { r ->
                val stream = streams[r.getLong(0)] ?: return@each
                used += r.getLong(0)
                history += ImportedWatch(stream.video.id, epochMillis(r.getLong(1)), r.getLong(2).toInt().coerceAtLeast(1))
            }
        }

        // Resume positions (milliseconds); one at the end means fully watched.
        val positions = ArrayList<ImportedPosition>()
        if ("stream_state" in tables) {
            db.each("SELECT stream_id, progress_time FROM stream_state") { r ->
                val stream = streams[r.getLong(0)] ?: return@each
                used += r.getLong(0)
                val progress = r.getLong(1).coerceAtLeast(0)
                val duration = stream.video.durationSeconds
                val finished = duration != null && duration * 1000 - progress <= HistoryRepository.END_MARGIN_MS
                positions += ImportedPosition(stream.video.id, progress, finished)
            }
        }

        // Local playlists, in NewPipe's order (display_index from schema 9 on).
        val playlists = ArrayList<ImportedPlaylist>()
        if ("playlists" in tables && "playlist_stream_join" in tables) {
            val order = if ("display_index" in columns("playlists")) "display_index, uid" else "uid"
            val items = HashMap<Long, MutableList<Long>>()
            db.each("SELECT playlist_id, stream_id FROM playlist_stream_join ORDER BY playlist_id, join_index") { r ->
                items.getOrPut(r.getLong(0)) { ArrayList() } += r.getLong(1)
            }
            db.each("SELECT uid, name FROM playlists ORDER BY $order") { r ->
                val streamIds = items[r.getLong(0)].orEmpty()
                val videoIds = streamIds.mapNotNull { id -> streams[id]?.also { used += id }?.video?.id }
                if (streamIds.size > videoIds.size) skipped.count("playlist entries of other services", streamIds.size - videoIds.size)
                playlists += ImportedPlaylist(r.text(1)?.takeIf { it.isNotBlank() } ?: "NewPipe", videoIds)
            }
        }

        // Bookmarked YouTube playlists.
        val saved = ArrayList<ImportedRemotePlaylist>()
        if ("remote_playlists" in tables) {
            val c = columns("remote_playlists")
            fun col(name: String) = if (name in c) name else "NULL"
            db.each("SELECT service_id, url, name, ${col("uploader")}, ${col("stream_count")}, ${col("thumbnail_url")} FROM remote_playlists") { r ->
                val id = r.text(1)?.let(YouTubeIds::playlist)
                if (r.getLong(0) != YOUTUBE || id == null) {
                    skipped.count("bookmarked playlists of other services")
                } else {
                    saved += ImportedRemotePlaylist(id, r.text(2)?.takeIf { it.isNotBlank() } ?: id, r.text(3), r.long(4)?.toInt(), r.text(5))
                }
            }
        }

        // Searches: newest date per query.
        val searches = LinkedHashMap<String, Long>()
        if ("search_history" in tables) {
            db.each("SELECT service_id, search, creation_date FROM search_history") { r ->
                val query = r.text(1)?.trim()?.replace(Regex("\\s+"), " ")?.takeIf { it.isNotEmpty() }
                if (r.getLong(0) != YOUTUBE || query == null) return@each
                val at = r.long(2)?.let(::epochMillis) ?: 0L
                if ((searches[query] ?: Long.MIN_VALUE) < at) searches[query] = at
            }
        }

        if (otherStreams > 0) skipped.count("videos of other services", otherStreams)
        return ImportData(
            subscriptions = subscriptions.distinctBy { it.channelId },
            videos = used.mapNotNull { streams[it]?.video }.distinctBy { it.id },
            history = history.groupBy { it.videoId }.map { (id, list) -> ImportedWatch(id, list.maxOf { it.lastWatchedAt }, list.sumOf { it.watchCount }) },
            positions = positions.distinctBy { it.videoId },
            playlists = playlists,
            savedPlaylists = saved.distinctBy { it.playlistId },
            searches = searches.map { (query, at) -> ImportedSearch(query, at) },
            skipped = skipped,
        )
    }

    /**
     * NewPipe stores dates as numbers; milliseconds are expected, but a value too small for
     * milliseconds since 1973 is taken as seconds, so either reading gives the right date.
     */
    internal fun epochMillis(value: Long): Long = if (value in 1 until 100_000_000_000L) value * 1000 else value

    private fun SQLiteConnection.strings(sql: String): List<String> = prepare(sql).use { s ->
        buildList { while (s.step()) s.text(0)?.let(::add) }
    }

    private inline fun SQLiteConnection.each(sql: String, row: (SQLiteStatement) -> Unit) {
        prepare(sql).use { s -> while (s.step()) row(s) }
    }

    private fun SQLiteStatement.text(i: Int): String? = if (isNull(i)) null else getText(i)
    private fun SQLiteStatement.long(i: Int): Long? = if (isNull(i)) null else getLong(i)
}
