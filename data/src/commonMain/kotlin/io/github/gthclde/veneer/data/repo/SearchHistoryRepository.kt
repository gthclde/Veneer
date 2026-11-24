package io.github.gthclde.veneer.data.repo

import io.github.gthclde.veneer.data.db.VeneerDatabase
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf

class SearchHistoryRepository(
    private val db: VeneerDatabase,
    private val settings: PrivacySettings,
    private val clock: WallClock,
) {
    suspend fun record(query: String) {
        val normalized = normalize(query) ?: return
        if (!settings.recordsSearches) return
        db.searches().record(normalized, clock.nowMillis())
    }

    /** Earlier searches that start with what has been typed so far, newest first. */
    fun suggestions(typed: String, limit: Int = 8): Flow<List<String>> {
        if (!settings.searchHistoryEnabled) return flowOf(emptyList())
        return db.searches().observeMatching(escapeLike(typed.trimStart()), limit)
    }

    suspend fun delete(query: String) = db.searches().delete(query)

    suspend fun clear() = db.searches().clear()

    internal companion object {
        fun normalize(query: String): String? =
            query.trim().replace(Regex("\\s+"), " ").takeIf { it.isNotEmpty() }

        /** Escapes LIKE wildcards; the DAO query uses '\' as the escape character. */
        fun escapeLike(text: String): String =
            text.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_")
    }
}
