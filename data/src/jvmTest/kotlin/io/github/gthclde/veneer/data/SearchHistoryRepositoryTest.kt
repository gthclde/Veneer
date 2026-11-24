package io.github.gthclde.veneer.data

import io.github.gthclde.veneer.data.repo.SearchHistoryRepository
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class SearchHistoryRepositoryTest {
    private val db = inMemoryDatabase()
    private val clock = FakeClock()
    private val settings = FakeSettings()
    private val repo = SearchHistoryRepository(db, settings, clock)

    @AfterTest
    fun close() = db.close()

    @Test
    fun suggestionsMatchPrefixNewestFirst() = runTest {
        repo.record("kotlin flows")
        clock.advance(1)
        repo.record("kotlin coroutines")
        clock.advance(1)
        repo.record("gecko view")

        assertEquals(listOf("kotlin coroutines", "kotlin flows"), repo.suggestions("kot").first())
        assertEquals(3, repo.suggestions("").first().size)
    }

    @Test
    fun queriesAreNormalisedAndCounted() = runTest {
        repo.record("  kotlin   flows ")
        repo.record("kotlin flows")
        repo.record("   ")

        val rows = db.searches().observeMatching("", 10).first()
        assertEquals(listOf("kotlin flows"), rows)
    }

    @Test
    fun likeWildcardsAreLiteral() = runTest {
        repo.record("500 euro")
        repo.record("50% off")
        repo.record("a_b")
        repo.record("axb")

        assertEquals(listOf("50% off"), repo.suggestions("50%").first())
        assertEquals(listOf("a_b"), repo.suggestions("a_").first())
    }

    @Test
    fun disabledOrIncognitoRecordsNothing() = runTest {
        settings.incognito = true
        repo.record("secret")
        settings.incognito = false
        settings.searchHistoryEnabled = false
        repo.record("also secret")
        assertTrue(repo.suggestions("").first().isEmpty())

        settings.searchHistoryEnabled = true
        assertTrue(repo.suggestions("").first().isEmpty())
    }

    @Test
    fun deleteAndClear() = runTest {
        repo.record("one")
        repo.record("two")
        repo.delete("one")
        assertEquals(listOf("two"), repo.suggestions("").first())
        repo.clear()
        assertTrue(repo.suggestions("").first().isEmpty())
    }
}
