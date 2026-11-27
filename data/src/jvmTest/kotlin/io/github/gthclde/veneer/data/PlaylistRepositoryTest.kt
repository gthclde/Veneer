package io.github.gthclde.veneer.data

import io.github.gthclde.veneer.data.db.SavedPlaylistEntity
import io.github.gthclde.veneer.data.repo.HistoryRepository
import io.github.gthclde.veneer.data.repo.PlaylistRepository
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class PlaylistRepositoryTest {
    private val db = inMemoryDatabase()
    private val clock = FakeClock()
    private val repo = PlaylistRepository(db, clock)

    @AfterTest
    fun close() = db.close()

    private suspend fun ids(playlistId: Long) = repo.observeEntries(playlistId).first().map { it.video.id }
    private suspend fun positions(playlistId: Long) = repo.observeEntries(playlistId).first().map { it.position }

    @Test
    fun itemsAreAppendedInOrderAndMayRepeat() = runTest {
        val id = repo.create("  Music ")
        repo.add(id, listOf(video("a"), video("b")))
        repo.add(id, listOf(video("a")))

        assertEquals(listOf("a", "b", "a"), ids(id))
        assertEquals(listOf(0, 1, 2), positions(id))
        val summary = repo.observePlaylists().first().single()
        assertEquals("Music", summary.name)
        assertEquals(3, summary.itemCount)
        assertEquals("a", summary.firstVideoId)
    }

    @Test
    fun removingKeepsPositionsWithoutGaps() = runTest {
        val id = repo.create("P")
        repo.add(id, listOf(video("a"), video("b"), video("c")))
        val b = repo.observeEntries(id).first()[1]

        repo.removeItem(id, b.itemId)

        assertEquals(listOf("a", "c"), ids(id))
        assertEquals(listOf(0, 1), positions(id))
    }

    @Test
    fun moveUpAndDown() = runTest {
        val id = repo.create("P")
        repo.add(id, listOf(video("a"), video("b"), video("c"), video("d")))

        repo.move(id, from = 0, to = 2)
        assertEquals(listOf("b", "c", "a", "d"), ids(id))
        repo.move(id, from = 3, to = 0)
        assertEquals(listOf("d", "b", "c", "a"), ids(id))
        repo.move(id, from = 1, to = 9)
        assertEquals(listOf("d", "b", "c", "a"), ids(id), "out-of-range moves are ignored")
        assertEquals(listOf(0, 1, 2, 3), positions(id))
    }

    @Test
    fun deletingAPlaylistDeletesItsItemsOnly() = runTest {
        val keep = repo.create("Keep")
        val drop = repo.create("Drop")
        repo.add(keep, listOf(video("a")))
        repo.add(drop, listOf(video("a"), video("b")))

        repo.delete(drop)

        assertEquals(listOf("Keep"), repo.observePlaylists().first().map { it.name })
        assertEquals(listOf("a"), ids(keep))
        assertTrue(db.playlists().items(drop).isEmpty())
    }

    @Test
    fun renameAndSortByName() = runTest {
        val b = repo.create("beta")
        repo.create("Alpha")
        repo.rename(b, "gamma")
        assertEquals(listOf("Alpha", "gamma"), repo.observePlaylists().first().map { it.name })
    }

    @Test
    fun savedRemotePlaylists() = runTest {
        repo.save(SavedPlaylistEntity("PL1", "Remote", savedAt = clock.now))
        repo.save(SavedPlaylistEntity("PL1", "Remote (renamed)", itemCount = 12, savedAt = clock.now))
        assertEquals(listOf("Remote (renamed)"), repo.observeSaved().first().map { it.name })
        repo.removeSaved("PL1")
        assertTrue(repo.observeSaved().first().isEmpty())
    }

    @Test
    fun createWithVideosAndShowWatchedState() = runTest {
        val history = HistoryRepository(db, FakeSettings(), FakeClock())
        val id = repo.createWith("  Later ", listOf(video("a"), video("b")))
        history.markWatched(video("b"))

        assertEquals("Later", repo.observePlaylist(id).first()?.name)
        val entries = repo.observeEntries(id).first()
        assertEquals(listOf("a", "b"), entries.map { it.video.id })
        assertEquals(listOf(false, true), entries.map { it.finishedAt != null })

        repo.delete(id)
        assertEquals(null, repo.observePlaylist(id).first())
    }
}
