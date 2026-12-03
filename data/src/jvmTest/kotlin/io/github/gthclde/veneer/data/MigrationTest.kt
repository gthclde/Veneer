package io.github.gthclde.veneer.data

import androidx.room3.Room
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import androidx.sqlite.execSQL
import io.github.gthclde.veneer.data.db.VeneerDatabase
import io.github.gthclde.veneer.data.db.VeneerDatabaseConstructor
import io.github.gthclde.veneer.data.repo.HistoryRepository
import io.github.gthclde.veneer.data.repo.SubscriptionRepository
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Users' databases are migrated, never recreated. Each test builds a database exactly as an
 * older schema file describes it, fills it, and opens it with the current code.
 */
class MigrationTest {

    private fun createFromSchema(version: Int, file: File, fill: List<String>) {
        val schema = File("schemas/io.github.gthclde.veneer.data.db.VeneerDatabase/$version.json").readText()
        val db = Json.parseToJsonElement(schema).jsonObject.getValue("database").jsonObject
        val statements = buildList {
            for (entity in db.getValue("entities").jsonArray.map { it.jsonObject }) {
                val table = entity.getValue("tableName").jsonPrimitive.content
                add(entity.getValue("createSql").jsonPrimitive.content.replace("\${TABLE_NAME}", table))
                entity["indices"]?.jsonArray?.forEach { index ->
                    add(index.jsonObject.getValue("createSql").jsonPrimitive.content.replace("\${TABLE_NAME}", table))
                }
            }
            db.getValue("setupQueries").jsonArray.forEach { add(it.jsonPrimitive.content) }
            addAll(fill)
            add("PRAGMA user_version = $version")
        }
        BundledSQLiteDriver().open(file.absolutePath).use { connection -> statements.forEach(connection::execSQL) }
    }

    private fun open(file: File): VeneerDatabase =
        Room.databaseBuilder(file.absolutePath) { VeneerDatabaseConstructor.initialize() }
            .setDriver(BundledSQLiteDriver())
            .build()

    @Test
    fun version1To2KeepsEverythingAndAddsWatchedAndHidden() = runTest {
        val file = File.createTempFile("veneer-v1", ".db").also { it.delete() }
        try {
            createFromSchema(
                1, file,
                listOf(
                    "INSERT INTO videos (id, title, channel_id, channel_name, published_at, is_live, updated_at) VALUES ('a', 'A', 'UC1', 'One', 10, 0, 0)",
                    "INSERT INTO subscriptions (channel_id, name, subscribed_at, refresh_failures) VALUES ('UC1', 'One', 0, 0)",
                    "INSERT INTO feed_entries (video_id, channel_id, fetched_at) VALUES ('a', 'UC1', 0)",
                    "INSERT INTO watch_history (video_id, last_watched_at, watch_count) VALUES ('a', 5, 2)",
                    "INSERT INTO playback_positions (video_id, position_ms, updated_at) VALUES ('a', 42000, 5)",
                ),
            )
            val db = open(file)
            try {
                val history = HistoryRepository(db, FakeSettings(), FakeClock())
                val subscriptions = SubscriptionRepository(db, FakeClock())

                val entry = history.observeHistory().first().single()
                assertEquals(2, entry.watchCount)
                assertEquals(42_000, entry.positionMs)
                assertNull(entry.finishedAt)
                val feed = subscriptions.observeFeed().first().single()
                assertFalse(feed.watched)
                assertFalse(feed.hidden)

                // The new parts work on the migrated database.
                subscriptions.hideFromFeed("a")
                assertTrue(subscriptions.observeFeed().first().isEmpty())
                history.onPlaybackFinished("a")
                assertTrue(history.observeHistory().first().single().finishedAt != null)
            } finally {
                db.close()
            }
        } finally {
            file.delete()
            File(file.path + "-wal").delete()
            File(file.path + "-shm").delete()
        }
    }

    @Test
    fun version2To3AddsStreamFieldsAndKeepsWatchedAndHidden() = runTest {
        val file = File.createTempFile("veneer-v2", ".db").also { it.delete() }
        try {
            createFromSchema(
                2, file,
                listOf(
                    "INSERT INTO videos (id, title, channel_id, channel_name, published_at, is_live, updated_at) VALUES ('a', 'A', 'UC1', 'One', 10, 0, 0)",
                    "INSERT INTO videos (id, title, channel_id, channel_name, published_at, is_live, updated_at) VALUES ('b', 'B', 'UC1', 'One', 20, 0, 0)",
                    "INSERT INTO subscriptions (channel_id, name, subscribed_at, refresh_failures) VALUES ('UC1', 'One', 0, 0)",
                    "INSERT INTO feed_entries (video_id, channel_id, fetched_at) VALUES ('a', 'UC1', 0)",
                    "INSERT INTO feed_entries (video_id, channel_id, fetched_at) VALUES ('b', 'UC1', 0)",
                    "INSERT INTO watch_history (video_id, last_watched_at, watch_count, finished_at) VALUES ('a', 5, 1, 6)",
                    "INSERT INTO feed_hidden (video_id, hidden_at) VALUES ('b', 7)",
                ),
            )
            val db = open(file)
            try {
                val subscriptions = SubscriptionRepository(db, FakeClock())
                val feed = subscriptions.observeFeed(showHidden = true).first().associateBy { it.video.id }
                assertTrue(feed.getValue("a").watched)
                assertTrue(feed.getValue("b").hidden)
                assertNull(feed.getValue("a").video.liveStatus)
                subscriptions.setLiveStatus("a", "upcoming", 1_000)
                assertEquals(listOf("a"), subscriptions.observeUpcoming().first().map { it.video.id })
            } finally {
                db.close()
            }
        } finally {
            file.delete()
            File(file.path + "-wal").delete()
            File(file.path + "-shm").delete()
        }
    }

    @Test
    fun version3To4AddsCountsAndKeepsStreams() = runTest {
        val file = File.createTempFile("veneer-v3", ".db").also { it.delete() }
        try {
            createFromSchema(
                3, file,
                listOf(
                    "INSERT INTO videos (id, title, channel_id, channel_name, published_at, is_live, updated_at, live_status, live_start_at) VALUES ('a', 'A', 'UC1', 'One', 10, 0, 0, NULL, NULL)",
                    "INSERT INTO videos (id, title, channel_id, channel_name, published_at, is_live, updated_at, live_status, live_start_at) VALUES ('s', 'S', 'UC1', 'One', 20, 1, 0, 'live', 15)",
                    "INSERT INTO subscriptions (channel_id, name, subscribed_at, refresh_failures) VALUES ('UC1', 'One', 0, 0)",
                    "INSERT INTO feed_entries (video_id, channel_id, fetched_at) VALUES ('a', 'UC1', 0)",
                    "INSERT INTO feed_entries (video_id, channel_id, fetched_at) VALUES ('s', 'UC1', 0)",
                ),
            )
            val db = open(file)
            try {
                val subscriptions = SubscriptionRepository(db, FakeClock())
                val feed = subscriptions.observeFeed().first().single()
                assertEquals("a", feed.video.id)
                assertNull(feed.video.viewCount)
                val live = subscriptions.observeLiveNow().first().single()
                assertEquals("s", live.video.id)
                assertNull(live.video.liveViewers)
            } finally {
                db.close()
            }
        } finally {
            file.delete()
            File(file.path + "-wal").delete()
            File(file.path + "-shm").delete()
        }
    }
}
