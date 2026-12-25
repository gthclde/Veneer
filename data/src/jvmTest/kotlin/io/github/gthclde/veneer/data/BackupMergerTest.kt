package io.github.gthclde.veneer.data

import io.github.gthclde.veneer.data.backup.Backup
import io.github.gthclde.veneer.data.backup.BackupMerger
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
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class BackupMergerTest {
    private val old = inMemoryDatabase()
    private val new = inMemoryDatabase()

    @AfterTest fun close() {
        old.close()
        new.close()
    }

    private suspend fun VeneerDatabase.export(settings: Map<String, Any?> = emptyMap()) =
        StringBuilder().also { BackupWriter(this).write(it, "1.2.3", 99, settings) }.toString()

    private suspend fun VeneerDatabase.backup() = assertNotNull(Backup.parse(export()))

    private suspend fun VeneerDatabase.tables(): JsonObject = Json.parseToJsonElement(export()).jsonObject.getValue("tables").jsonObject

    private suspend fun VeneerDatabase.playlist(name: String, created: Long, vararg videos: String): Long {
        val id = playlists().insert(PlaylistEntity(name = name, createdAt = created, updatedAt = created))
        playlists().insertItems(videos.mapIndexed { i, v -> PlaylistItemEntity(playlistId = id, videoId = v, position = i) })
        return id
    }

    /** Every table, and every column at least once with a value of its own. */
    private suspend fun fill(db: VeneerDatabase) {
        db.videos().upsert(
            listOf(
                video("v1", publishedAt = 3, durationSeconds = 61, title = "\"Quotes\" \\ and\nnew line 🎬", isShort = true)
                    .copy(isLive = true, liveStatus = "live", liveStartAt = 5, viewCount = 6_000_000_000, liveViewers = "11K watching", updatedAt = 8),
                video("v2"), video("v3").copy(channelId = null, channelName = null),
            ),
        )
        db.subscriptions().upsert(listOf(SubscriptionEntity("UC1", "One", "https://a/1", 10, 20, 3), SubscriptionEntity("UC2", "Two", subscribedAt = 11)))
        db.feed().upsert(listOf(FeedEntryEntity("v2", "UC1", 30)))
        db.hidden().hide(FeedHiddenEntity("gone", 40))
        db.history().upsert(listOf(HistoryEntity("v1", 50, 4, 60), HistoryEntity("v2", 51, 1)))
        db.positions().upsert(listOf(PlaybackPositionEntity("v2", 70, 80)))
        db.playlist("Mix", 1, "v1", "v2", "v1")
        db.playlist("Mix", 3, "v3")
        db.playlist("Empty", 5)
        db.savedPlaylists().upsert(listOf(SavedPlaylistEntity("PL1", "Saved", "Someone", 12, "https://t/1", 90), SavedPlaylistEntity("PL2", "Bare", savedAt = 91)))
        db.searches().upsert(listOf(SearchEntity("cats", 100, 7)))
    }

    @Test fun `into an empty app everything comes back exactly`() = runTest {
        fill(old)
        val exported = old.tables()
        // A new column must be added to the filled data here, and so to the reader.
        for ((table, rows) in exported) {
            val all = rows.jsonArray.map { it.jsonObject }
            for (column in all.first().keys) assertTrue(all.any { it[column] != JsonNull }, "$table.$column has a value")
        }
        val report = BackupMerger(new).write(old.backup())
        assertEquals(exported, new.tables())
        assertEquals(2, report.subscriptionsAdded)
        assertEquals(3, report.playlistsCreated)
        assertEquals(emptyMap(), report.skipped)
    }

    @Test fun `importing twice changes nothing`() = runTest {
        fill(old)
        val backup = old.backup()
        BackupMerger(new).write(backup)
        val once = new.tables()
        val report = BackupMerger(new).write(backup)
        assertEquals(once, new.tables())
        assertEquals(0, report.subscriptionsAdded + report.historyEntries + report.positions + report.watched + report.playlistsCreated + report.playlistItems + report.savedPlaylists + report.searches)
    }

    @Test fun `history and searches take the later date and the higher count`() = runTest {
        old.videos().upsert(listOf(video("v1")))
        old.history().upsert(listOf(HistoryEntity("v1", 50, 9, 60)))
        old.searches().upsert(listOf(SearchEntity("cats", 100, 7)))
        new.videos().upsert(listOf(video("v1")))
        new.history().upsert(listOf(HistoryEntity("v1", 70, 2)))
        new.searches().upsert(listOf(SearchEntity("cats", 90, 8)))
        assertEquals(1, BackupMerger(new).write(old.backup()).watched)
        assertEquals(HistoryEntity("v1", 70, 9, 60), new.history().get("v1"))
        assertEquals(SearchEntity("cats", 100, 8), new.searches().get("cats"))
    }

    @Test fun `the later resume position wins, and none comes back for a video finished since`() = runTest {
        val videos = listOf(video("a"), video("b"), video("c"))
        old.videos().upsert(videos)
        new.videos().upsert(videos)
        old.positions().upsert(listOf(PlaybackPositionEntity("a", 1, 10), PlaybackPositionEntity("b", 2, 30), PlaybackPositionEntity("c", 3, 10)))
        new.positions().upsert(listOf(PlaybackPositionEntity("a", 100, 20), PlaybackPositionEntity("b", 200, 20)))
        new.history().upsert(listOf(HistoryEntity("c", 40, 1, finishedAt = 40)))
        BackupMerger(new).write(old.backup())
        assertEquals(100, new.positions().get("a")?.positionMs)
        assertEquals(2, new.positions().get("b")?.positionMs)
        assertNull(new.positions().get("c"))
    }

    @Test fun `newer video data stays, gaps are filled`() = runTest {
        old.videos().upsert(listOf(video("v1", title = "Old title", durationSeconds = 60).copy(updatedAt = 1)))
        new.videos().upsert(listOf(video("v1", title = "New title").copy(updatedAt = 2)))
        BackupMerger(new).write(old.backup())
        val merged = new.videos().get("v1")!!
        assertEquals("New title" to 60L, merged.title to merged.durationSeconds)
    }

    @Test fun `what is already here stays`() = runTest {
        old.subscriptions().upsert(listOf(SubscriptionEntity("UC1", "Old name", subscribedAt = 1), SubscriptionEntity("UC2", "Two", subscribedAt = 2)))
        new.subscriptions().upsert(listOf(SubscriptionEntity("UC1", "New name", subscribedAt = 5), SubscriptionEntity("UC3", "Three", subscribedAt = 6)))
        val report = BackupMerger(new).write(old.backup())
        assertEquals(1 to 1, report.subscriptionsAdded to report.subscriptionsKnown)
        assertEquals(listOf("New name", "Three", "Two"), new.subscriptions().getAll().map { it.name })
    }

    @Test fun `a playlist of the same name gets the missing videos, once`() = runTest {
        for (db in listOf(old, new)) db.videos().upsert(listOf(video("a"), video("b"), video("c")))
        old.playlist("Mix", 1, "a", "b", "b", "c")
        old.playlist("Mix", 2, "c")
        val here = new.playlist("Mix", 50, "c", "a")
        val report = BackupMerger(new).write(old.backup())
        assertEquals(1 to 1, report.playlistsMerged to report.playlistsCreated)
        assertEquals(listOf("c", "a", "b"), new.playlists().items(here).map { it.videoId })
        assertEquals(listOf(0, 1, 2), new.playlists().items(here).map { it.position })
        assertEquals(2, new.playlists().getAll().size)
    }

    @Test fun `rows that make no sense are left out and counted, unknown columns ignored`() = runTest {
        val backup = assertNotNull(
            Backup.parse(
                """{"format":"veneer-backup","version":1,"tables":{"videos":[{"id":"v1","title":"T","later":[1]},{"id":"v2"},7],
                "watch_history":[{"video_id":"v1","last_watched_at":5},{"video_id":"nowhere","last_watched_at":5}],"future":[{"x":1}]}}""",
            ),
        )
        assertEquals(3, backup.unreadable)
        val report = BackupMerger(new).write(backup)
        assertEquals(1, report.historyEntries)
        assertEquals(3, report.skipped.values.sum())
        assertEquals(HistoryEntity("v1", 5, 1), new.history().get("v1"))
    }

    @Test fun `the settings come back with their types`() = runTest {
        val settings = mapOf("on" to true, "name" to "true", "at" to 5L)
        assertEquals(settings, Backup.parse(old.export(settings + ("none" to null)))?.settings)
    }

    @Test fun `other files are not backups, newer and broken ones say so`() {
        assertNull(Backup.parse("just some notes"))
        assertNull(Backup.parse("""{"app_version":"0.27","subscriptions":[]}"""))
        assertFailsWith<Backup.NewerVersion> { Backup.parse("""{"format":"veneer-backup","version":2,"tables":{}}""") }
        assertFailsWith<IllegalStateException> { Backup.parse("""{"format":"veneer-backup","version":1}""") }
    }

    /** A file as version 1 wrote it, kept as it is: later versions must go on reading it. */
    @Test fun `a file of the first version stays readable`() = runTest {
        val backup = assertNotNull(Backup.parse(VERSION_1))
        BackupMerger(new).write(backup)
        assertEquals(listOf("One"), new.subscriptions().getAll().map { it.name })
        assertEquals(HistoryEntity("v1", 50, 4, 60), new.history().get("v1"))
        assertEquals(listOf("v1", "v1"), new.playlists().items(new.playlists().getAll().single().id).map { it.videoId })
        assertEquals(mapOf<String, Any>("theme" to "DARK"), backup.settings)
    }

    private companion object {
        const val VERSION_1 = """{"format":"veneer-backup","version":1,"app_version":"0.48.0","db_schema":4,"created_at":99,
"settings":{"theme":"DARK"},
"tables":{
"videos":[
{"id":"v1","title":"Video v1","channel_id":"UC1","channel_name":"One","duration_seconds":60,"published_at":1,"is_short":0,"is_live":0,"updated_at":2,"live_status":null,"live_start_at":null,"view_count":10,"live_viewers":null}],
"subscriptions":[
{"channel_id":"UC1","name":"One","avatar_url":null,"subscribed_at":10,"last_refreshed_at":null,"refresh_failures":0}],
"feed_entries":[
{"video_id":"v1","channel_id":"UC1","fetched_at":30}],
"feed_hidden":[],
"watch_history":[
{"video_id":"v1","last_watched_at":50,"watch_count":4,"finished_at":60}],
"playback_positions":[],
"playlists":[
{"id":7,"name":"Mix","created_at":1,"updated_at":2}],
"playlist_items":[
{"id":1,"playlist_id":7,"video_id":"v1","position":0},
{"id":2,"playlist_id":7,"video_id":"v1","position":1}],
"saved_playlists":[],
"search_history":[]}}
"""
    }
}
