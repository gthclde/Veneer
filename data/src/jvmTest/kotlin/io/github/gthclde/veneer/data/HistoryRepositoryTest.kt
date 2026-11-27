package io.github.gthclde.veneer.data

import io.github.gthclde.veneer.data.db.Progress
import io.github.gthclde.veneer.data.repo.HistoryRepository
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class HistoryRepositoryTest {
    private val db = inMemoryDatabase()
    private val clock = FakeClock()
    private val settings = FakeSettings()
    private val repo = HistoryRepository(db, settings, clock)

    @AfterTest
    fun close() = db.close()

    @Test
    fun startingPlaybackRecordsHistoryNewestFirst() = runTest {
        repo.onPlaybackStarted(video("a"))
        clock.advance(1_000)
        repo.onPlaybackStarted(video("b"))
        clock.advance(1_000)
        repo.onPlaybackStarted(video("a"))

        val history = repo.observeHistory().first()
        assertEquals(listOf("a", "b"), history.map { it.video.id })
        assertEquals(2, history.first().watchCount)
        assertEquals(clock.now, history.first().lastWatchedAt)
    }

    @Test
    fun nothingIsRecordedWhenHistoryIsOffOrIncognito() = runTest {
        settings.watchHistoryEnabled = false
        repo.onPlaybackStarted(video("a"))
        settings.watchHistoryEnabled = true
        settings.incognito = true
        repo.onPlaybackStarted(video("b"))
        repo.savePosition("b", 60_000)

        assertTrue(repo.observeHistory().first().isEmpty())
        assertNull(db.videos().get("a"), "incognito and history-off must not even store the video")
        assertNull(db.positions().get("b"))
    }

    @Test
    fun knownDurationIsKeptWhenLaterDataLacksIt() = runTest {
        repo.onPlaybackStarted(video("a", durationSeconds = 300))
        repo.onPlaybackStarted(video("a", durationSeconds = null, title = "Renamed"))

        val stored = db.videos().get("a")!!
        assertEquals(300, stored.durationSeconds)
        assertEquals("Renamed", stored.title)
    }

    @Test
    fun resumeRules() = runTest {
        val duration = 600_000L
        assertNull(repo.resumePositionMs("a", duration), "nothing saved")

        repo.savePosition("a", 3_000)
        assertNull(repo.resumePositionMs("a", duration), "first seconds start from the beginning")

        repo.savePosition("a", 120_000)
        assertEquals(120_000, repo.resumePositionMs("a", duration))
        assertEquals(120_000, repo.resumePositionMs("a", null), "unknown duration still resumes")

        repo.savePosition("a", duration - 8_000)
        assertNull(repo.resumePositionMs("a", duration), "within the last 10 s counts as finished")

        repo.savePosition("a", 120_000)
        settings.resumePlaybackEnabled = false
        assertNull(repo.resumePositionMs("a", duration), "resume switched off")
    }

    @Test
    fun incognitoStillResumesFromEarlierPositions() = runTest {
        repo.savePosition("a", 120_000)
        settings.incognito = true
        repo.savePosition("a", 300_000)
        assertEquals(120_000, repo.resumePositionMs("a", 600_000))
    }

    @Test
    fun historyListShowsSavedPosition() = runTest {
        repo.onPlaybackStarted(video("a"))
        repo.savePosition("a", 42_000)
        assertEquals(42_000, repo.observeHistory().first().single().positionMs)
    }

    @Test
    fun clearingHistoryKeepsPositionsAndViceVersa() = runTest {
        repo.onPlaybackStarted(video("a"))
        repo.savePosition("a", 60_000)

        repo.clearWatchHistory()
        assertTrue(repo.observeHistory().first().isEmpty())
        assertEquals(60_000, repo.resumePositionMs("a", null))

        repo.onPlaybackStarted(video("a"))
        repo.clearPlaybackPositions()
        assertNull(repo.resumePositionMs("a", null))
        assertEquals(1, repo.observeHistory().first().size)
    }

    @Test
    fun removeSingleEntry() = runTest {
        repo.onPlaybackStarted(video("a"))
        repo.onPlaybackStarted(video("b"))
        repo.removeFromHistory("a")
        assertEquals(listOf("b"), repo.observeHistory().first().map { it.video.id })
    }

    @Test
    fun finishedVideoStartsFromTheBeginning() = runTest {
        repo.savePosition("a", 120_000)
        repo.forgetPosition("a")
        assertNull(repo.resumePositionMs("a", null))
    }

    @Test
    fun playingToTheEndMarksFinishedAndForgetsThePosition() = runTest {
        repo.onPlaybackStarted(video("a"))
        repo.savePosition("a", 60_000)
        repo.onPlaybackFinished("a")

        val entry = repo.observeHistory().first().single()
        assertEquals(clock.now, entry.finishedAt)
        assertEquals(null, entry.positionMs)
    }

    @Test
    fun incognitoDoesNotMarkFinishedButAnExplicitMarkDoes() = runTest {
        settings.incognito = true
        repo.onPlaybackFinished("a")
        assertTrue(repo.observeHistory().first().isEmpty())

        repo.markWatched(video("a"))
        assertEquals(listOf("a"), repo.observeHistory().first().map { it.video.id })
    }

    @Test
    fun unwatchedRemovesOnlyWhatTheMarkAdded() = runTest {
        repo.markWatched(video("never-played"))
        repo.onPlaybackStarted(video("played"))
        repo.markWatched(video("played"))
        repo.savePosition("played", 1_000)

        repo.markUnwatched("never-played")
        repo.markUnwatched("played")

        val entries = repo.observeHistory().first()
        assertEquals(listOf("played"), entries.map { it.video.id }, "a played video stays in the history")
        assertEquals(null, entries.single().finishedAt)
        assertEquals(null, entries.single().positionMs)
    }

    @Test
    fun progressOfListedVideos() = runTest {
        repo.onPlaybackStarted(video("a"))
        repo.savePosition("a", 30_000)
        repo.markWatched(video("b"))

        val progress = repo.observeProgress(listOf("a", "b", "c")).first()
        assertEquals(mapOf("a" to Progress(30_000, false), "b" to Progress(null, true)), progress)
    }
}
