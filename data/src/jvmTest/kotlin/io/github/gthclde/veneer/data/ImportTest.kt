package io.github.gthclde.veneer.data

import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import androidx.sqlite.execSQL
import io.github.gthclde.veneer.data.importer.ImportWriter
import io.github.gthclde.veneer.data.importer.NewPipeDatabase
import io.github.gthclde.veneer.data.importer.SubscriptionFiles
import io.github.gthclde.veneer.data.repo.HistoryRepository
import io.github.gthclde.veneer.data.repo.PlaylistRepository
import io.github.gthclde.veneer.data.repo.SubscriptionRepository
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import java.io.File
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * NewPipe databases built from the table definitions in NewPipe's published schema files
 * (versions 9 and 6); no NewPipe code involved.
 */
class ImportTest {
    private val db = inMemoryDatabase()
    private val clock = FakeClock()
    private val files = ArrayList<File>()

    @AfterTest
    fun close() {
        db.close()
        files.forEach { it.delete() }
    }

    private val ch1 = "UC" + "a".repeat(22)
    private val ch2 = "UC" + "b".repeat(22)

    private fun newPipeDb(schema: Int): String {
        val file = File.createTempFile("newpipe", ".db").also { it.delete(); files += it }
        val playlists = if (schema >= 9) {
            "CREATE TABLE playlists (uid INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, name TEXT, is_thumbnail_permanent INTEGER NOT NULL, thumbnail_stream_id INTEGER NOT NULL, display_index INTEGER NOT NULL)"
        } else {
            "CREATE TABLE playlists (uid INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, name TEXT, thumbnail_url TEXT)"
        }
        val remote = if (schema >= 9) {
            "CREATE TABLE remote_playlists (uid INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, service_id INTEGER NOT NULL, name TEXT, url TEXT, thumbnail_url TEXT, uploader TEXT, display_index INTEGER NOT NULL, stream_count INTEGER)"
        } else {
            "CREATE TABLE remote_playlists (uid INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, service_id INTEGER NOT NULL, name TEXT, url TEXT, thumbnail_url TEXT, uploader TEXT, stream_count INTEGER)"
        }
        val day = 1_790_000_000_000L
        val statements = listOf(
            "CREATE TABLE subscriptions (uid INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, service_id INTEGER NOT NULL, url TEXT, name TEXT, avatar_url TEXT, subscriber_count INTEGER, description TEXT, notification_mode INTEGER NOT NULL)",
            "CREATE TABLE streams (uid INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, service_id INTEGER NOT NULL, url TEXT NOT NULL, title TEXT NOT NULL, stream_type TEXT NOT NULL, duration INTEGER NOT NULL, uploader TEXT NOT NULL, uploader_url TEXT, thumbnail_url TEXT, view_count INTEGER, textual_upload_date TEXT, upload_date INTEGER, is_upload_date_approximation INTEGER)",
            "CREATE TABLE stream_history (stream_id INTEGER NOT NULL, access_date INTEGER NOT NULL, repeat_count INTEGER NOT NULL, PRIMARY KEY(stream_id, access_date))",
            "CREATE TABLE stream_state (stream_id INTEGER NOT NULL, progress_time INTEGER NOT NULL, PRIMARY KEY(stream_id))",
            "CREATE TABLE search_history (creation_date INTEGER, service_id INTEGER NOT NULL, search TEXT, id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL)",
            playlists,
            "CREATE TABLE playlist_stream_join (playlist_id INTEGER NOT NULL, stream_id INTEGER NOT NULL, join_index INTEGER NOT NULL, PRIMARY KEY(playlist_id, join_index))",
            remote,
            "INSERT INTO subscriptions VALUES (1, 0, 'https://www.youtube.com/channel/$ch1', 'One', 'https://yt3.example/one.jpg', 10, '', 0)",
            "INSERT INTO subscriptions VALUES (2, 0, 'https://www.youtube.com/channel/$ch2', 'Two', NULL, NULL, NULL, 0)",
            "INSERT INTO subscriptions VALUES (3, 1, 'https://soundcloud.com/someone', 'Sound', NULL, NULL, NULL, 0)",
            // 1: watched part-way; 2: watched to the end; 3: SoundCloud; 4: only in a playlist; 5: a Short; 6: only in the feed table.
            "INSERT INTO streams VALUES (1, 0, 'https://www.youtube.com/watch?v=aaaaaaaaaaa', 'Part', 'VIDEO_STREAM', 600, 'One', 'https://www.youtube.com/channel/$ch1', NULL, NULL, NULL, $day, 0)",
            "INSERT INTO streams VALUES (2, 0, 'https://www.youtube.com/watch?v=bbbbbbbbbbb', 'Done', 'VIDEO_STREAM', 300, 'Two', 'https://www.youtube.com/channel/$ch2', NULL, NULL, NULL, NULL, NULL)",
            "INSERT INTO streams VALUES (3, 1, 'https://soundcloud.com/someone/track', 'Track', 'AUDIO_STREAM', 200, 'Sound', NULL, NULL, NULL, NULL, NULL, NULL)",
            "INSERT INTO streams VALUES (4, 0, 'https://www.youtube.com/watch?v=ccccccccccc', 'Listed', 'VIDEO_STREAM', 100, 'One', 'https://www.youtube.com/channel/$ch1', NULL, NULL, NULL, NULL, NULL)",
            "INSERT INTO streams VALUES (5, 0, 'https://www.youtube.com/shorts/ddddddddddd', 'Short', 'VIDEO_STREAM', 30, 'One', 'https://www.youtube.com/channel/$ch1', NULL, NULL, NULL, NULL, NULL)",
            "INSERT INTO streams VALUES (6, 0, 'https://www.youtube.com/watch?v=eeeeeeeeeee', 'Feed only', 'VIDEO_STREAM', 100, 'One', NULL, NULL, NULL, NULL, NULL, NULL)",
            "INSERT INTO stream_history VALUES (1, ${day + 1000}, 1)",
            "INSERT INTO stream_history VALUES (1, ${day + 5000}, 2)",
            "INSERT INTO stream_history VALUES (2, ${day + 2000}, 1)",
            "INSERT INTO stream_history VALUES (3, ${day + 3000}, 1)",
            "INSERT INTO stream_history VALUES (5, ${day + 4000}, 1)",
            "INSERT INTO stream_state VALUES (1, 120000)",
            "INSERT INTO stream_state VALUES (2, 298000)",
            "INSERT INTO search_history VALUES (${day}, 0, 'cats', 1)",
            "INSERT INTO search_history VALUES (${day + 9000}, 0, ' cats ', 2)",
            "INSERT INTO search_history VALUES (${day}, 1, 'music', 3)",
            if (schema >= 9) "INSERT INTO playlists VALUES (7, 'Later', 0, 4, 1)" else "INSERT INTO playlists VALUES (7, 'Later', NULL)",
            if (schema >= 9) "INSERT INTO playlists VALUES (8, 'Mixed', 0, 1, 0)" else "INSERT INTO playlists VALUES (8, 'Mixed', NULL)",
            "INSERT INTO playlist_stream_join VALUES (7, 4, 0)",
            "INSERT INTO playlist_stream_join VALUES (7, 1, 1)",
            "INSERT INTO playlist_stream_join VALUES (8, 3, 0)",
            "INSERT INTO playlist_stream_join VALUES (8, 2, 1)",
            if (schema >= 9) {
                "INSERT INTO remote_playlists VALUES (1, 0, 'Saved', 'https://www.youtube.com/playlist?list=PLxyz', NULL, 'One', 0, 12)"
            } else {
                "INSERT INTO remote_playlists VALUES (1, 0, 'Saved', 'https://www.youtube.com/playlist?list=PLxyz', NULL, 'One', 12)"
            },
        )
        BundledSQLiteDriver().open(file.absolutePath).use { c -> statements.forEach(c::execSQL) }
        return file.absolutePath
    }

    @Test
    fun readsSchema9() {
        val data = NewPipeDatabase.read(newPipeDb(9))
        assertEquals(listOf(ch1, ch2), data.subscriptions.map { it.channelId })
        assertEquals("https://yt3.example/one.jpg", data.subscriptions.first().avatarUrl)
        // Only videos that history, positions or playlists refer to; not SoundCloud, not feed-only.
        assertEquals(setOf("aaaaaaaaaaa", "bbbbbbbbbbb", "ccccccccccc", "ddddddddddd"), data.videos.map { it.id }.toSet())
        assertEquals(true, data.videos.single { it.id == "ddddddddddd" }.isShort)
        val part = data.history.single { it.videoId == "aaaaaaaaaaa" }
        assertEquals(3, part.watchCount)
        assertEquals(1_790_000_005_000L, part.lastWatchedAt)
        assertEquals(listOf(false, true), data.positions.sortedBy { it.videoId }.map { it.finished })
        // Playlist order follows display_index; SoundCloud entries are dropped.
        assertEquals(listOf("Mixed", "Later"), data.playlists.map { it.name })
        assertEquals(listOf("bbbbbbbbbbb"), data.playlists.first().videoIds)
        assertEquals(listOf("ccccccccccc", "aaaaaaaaaaa"), data.playlists.last().videoIds)
        assertEquals("PLxyz", data.savedPlaylists.single().playlistId)
        assertEquals(listOf("cats"), data.searches.map { it.query })
        assertEquals(1_790_000_009_000L, data.searches.single().lastSearchedAt)
        assertEquals(1, data.skipped["subscriptions of other services"])
    }

    @Test
    fun readsSchema6WithoutDisplayIndex() {
        val data = NewPipeDatabase.read(newPipeDb(6))
        assertEquals(listOf("Later", "Mixed"), data.playlists.map { it.name })
        assertEquals("PLxyz", data.savedPlaylists.single().playlistId)
        assertEquals(2, data.subscriptions.size)
    }

    @Test
    fun writingMergesAndATwiceImportedFileChangesNothing() = runTest {
        val history = HistoryRepository(db, FakeSettings(), clock)
        val subscriptions = SubscriptionRepository(db, clock)
        val playlists = PlaylistRepository(db, clock)
        subscriptions.subscribe(ch1, "Already here")
        val writer = ImportWriter(db, clock)
        val data = NewPipeDatabase.read(newPipeDb(9))

        val first = writer.write(data)
        assertEquals(1, first.subscriptionsAdded)
        assertEquals(1, first.subscriptionsKnown)
        assertEquals("Already here", subscriptions.observeSubscriptions().first().single { it.channelId == ch1 }.name)
        assertEquals(1, first.watched)
        assertEquals(1, first.positions)
        assertEquals(2, first.playlistsCreated)

        val entries = history.observeHistory().first().associateBy { it.video.id }
        assertEquals(120_000, entries.getValue("aaaaaaaaaaa").positionMs)
        assertNotNull(entries.getValue("bbbbbbbbbbb").finishedAt)
        assertNull(entries.getValue("bbbbbbbbbbb").positionMs)
        val later = playlists.observePlaylists().first().single { it.name == "Later" }
        assertEquals(listOf("ccccccccccc", "aaaaaaaaaaa"), playlists.observeEntries(later.id).first().map { it.video.id })

        val second = writer.write(data)
        assertEquals(0, second.subscriptionsAdded)
        assertEquals(0, second.historyEntries)
        assertEquals(0, second.positions)
        assertEquals(0, second.watched)
        assertEquals(0, second.playlistsCreated)
        assertEquals(0, second.playlistItems)
        assertEquals(2, playlists.observePlaylists().first().size)
    }

    @Test
    fun subscriptionJsonAndTakeoutCsv() {
        val json = """{"app_version":"0.27.0","app_version_int":1000,"subscriptions":[
            {"service_id":0,"url":"https://www.youtube.com/channel/$ch1","name":"One"},
            {"service_id":1,"url":"https://soundcloud.com/x","name":"Sound"},
            {"service_id":0,"url":"https://www.youtube.com/channel/$ch1","name":"Dup"}]}"""
        val fromJson = SubscriptionFiles.newPipeJson(json)!!
        assertEquals(listOf(ch1), fromJson.subscriptions.map { it.channelId })
        assertEquals(1, fromJson.skipped["other service"])
        assertNull(SubscriptionFiles.newPipeJson("""{"something":"else"}"""))

        val csv = "﻿Kanal-ID,Kanal-URL,Kanaltitel\r\n$ch1,http://www.youtube.com/channel/$ch1,\"One, the first\"\r\n$ch2,http://www.youtube.com/channel/$ch2,Two\r\n"
        val fromCsv = SubscriptionFiles.takeoutCsv(csv)!!
        assertEquals(listOf(ch1 to "One, the first", ch2 to "Two"), fromCsv.subscriptions.map { it.channelId to it.name })
        assertTrue(SubscriptionFiles.takeoutCsv("no channels here") == null)
    }

    @Test
    fun secondsAreReadAsSeconds() {
        assertEquals(1_790_000_000_000L, NewPipeDatabase.epochMillis(1_790_000_000L))
        assertEquals(1_790_000_000_000L, NewPipeDatabase.epochMillis(1_790_000_000_000L))
    }
}
