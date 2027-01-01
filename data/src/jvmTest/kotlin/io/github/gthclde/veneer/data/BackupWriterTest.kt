package io.github.gthclde.veneer.data

import androidx.room3.withReadTransaction
import io.github.gthclde.veneer.data.backup.BackupWriter
import io.github.gthclde.veneer.data.db.FeedEntryEntity
import io.github.gthclde.veneer.data.db.FeedHiddenEntity
import io.github.gthclde.veneer.data.db.HistoryEntity
import io.github.gthclde.veneer.data.db.PlaybackPositionEntity
import io.github.gthclde.veneer.data.db.PlaylistEntity
import io.github.gthclde.veneer.data.db.PlaylistItemEntity
import io.github.gthclde.veneer.data.db.SavedPlaylistEntity
import io.github.gthclde.veneer.data.db.SearchEntity
import io.github.gthclde.veneer.data.db.SubscriptionEntity
import io.github.gthclde.veneer.data.db.VeneerDatabase
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class BackupWriterTest {
    private val db = inMemoryDatabase()

    @AfterTest fun close() = db.close()

    private suspend fun VeneerDatabase.strings(sql: String): List<String> = withReadTransaction {
        usePrepared(sql) { row -> buildList { while (row.step()) add(row.getText(0)) } }
    }

    private suspend fun backup(settings: Map<String, Any?> = emptyMap()): Pair<JsonObject, Map<String, Int>> {
        val out = StringBuilder()
        val counts = BackupWriter(db).write(out, "1.2.3", createdAt = 99, settings)
        return Json.parseToJsonElement(out.toString()).jsonObject to counts
    }

    private fun JsonObject.rows(table: String) = getValue("tables").jsonObject.getValue(table).jsonArray.map { it.jsonObject }

    private suspend fun fill() {
        db.videos().upsert(
            listOf(
                video("v1", title = "Quotes \" \\ and\nnew line, 🎬 ünï").copy(liveStatus = "ended", liveStartAt = 5, viewCount = 6_000_000_000, isShort = true),
                video("v2"),
            ),
        )
        db.subscriptions().upsert(listOf(SubscriptionEntity("UC1", "One", "https://a/1", 10, 20, 3), SubscriptionEntity("UC2", "Two", subscribedAt = 11)))
        db.feed().upsert(listOf(FeedEntryEntity("v2", "UC1", 30)))
        db.hidden().hide(FeedHiddenEntity("gone", 40))
        db.history().upsert(listOf(HistoryEntity("v1", 50, 4, 60), HistoryEntity("v2", 51, 1)))
        db.positions().upsert(listOf(PlaybackPositionEntity("v2", 70, 80)))
        // Two playlists with one name, and one video twice in a playlist.
        val first = db.playlists().insert(PlaylistEntity(name = "Mix", createdAt = 1, updatedAt = 2))
        db.playlists().insert(PlaylistEntity(name = "Mix", createdAt = 3, updatedAt = 4))
        db.playlists().insertItems(listOf("v1", "v2", "v1").mapIndexed { i, id -> PlaylistItemEntity(playlistId = first, videoId = id, position = i) })
        db.savedPlaylists().upsert(listOf(SavedPlaylistEntity("PL1", "Saved", savedAt = 90)))
        db.searches().upsert(listOf(SearchEntity("cats", 100, 7)))
    }

    @Test fun `every table of the schema is in the backup`() = runTest {
        // Room's and SQLite's own bookkeeping is not data.
        val tables = db.strings("SELECT name FROM sqlite_master WHERE type = 'table'")
            .filterNot { it.startsWith("sqlite_") || it.startsWith("room_") || it == "android_metadata" }
        assertEquals(tables.toSet(), BackupWriter.TABLES.toSet())
        assertEquals(tables.size, BackupWriter.TABLES.size)
    }

    @Test fun `every column is written, with its value`() = runTest {
        fill()
        val (root, counts) = backup()
        for (table in BackupWriter.TABLES) {
            val columns = db.strings("SELECT name FROM pragma_table_info('$table')").toSet()
            val rows = root.rows(table)
            assertTrue(rows.isNotEmpty(), "$table has rows")
            rows.forEach { assertEquals(columns, it.keys, table) }
            assertEquals(rows.size, counts[table], table)
        }
        assertEquals(1, counts[BackupWriter.WATCHED])
        val video = root.rows("videos").first()
        assertEquals(JsonPrimitive("Quotes \" \\ and\nnew line, 🎬 ünï"), video["title"])
        assertEquals(JsonPrimitive(6_000_000_000), video["view_count"])
        assertEquals(JsonPrimitive(1), video["is_short"])
        assertEquals(JsonNull, video["duration_seconds"])
        assertEquals(JsonPrimitive(60), root.rows("watch_history").first()["finished_at"])
        assertEquals(listOf("v1", "v2", "v1").map(::JsonPrimitive), root.rows("playlist_items").map { it["video_id"] })
        assertEquals(2, root.rows("playlists").count { it["name"] == JsonPrimitive("Mix") })
    }

    @Test fun `the header says what the file is, and the settings are in it`() = runTest {
        val (root, _) = backup(mapOf("theme" to "DARK", "resume" to true, "count" to 5L))
        assertEquals(JsonPrimitive("veneer-backup"), root["format"])
        assertEquals(JsonPrimitive(1), root["version"])
        assertEquals(JsonPrimitive("1.2.3"), root["app_version"])
        assertEquals(JsonPrimitive(99), root["created_at"])
        assertTrue(root.getValue("db_schema").toString().toInt() >= 4)
        assertEquals(mapOf("theme" to JsonPrimitive("DARK"), "resume" to JsonPrimitive(true), "count" to JsonPrimitive(5)), root.getValue("settings").jsonObject.toMap())
    }

    @Test fun `an empty app gives a valid backup`() = runTest {
        val (root, counts) = backup()
        assertEquals(BackupWriter.TABLES.toSet(), root.getValue("tables").jsonObject.keys)
        assertTrue(counts.values.all { it == 0 })
    }
}
