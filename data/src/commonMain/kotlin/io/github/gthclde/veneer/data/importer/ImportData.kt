package io.github.gthclde.veneer.data.importer

/** What a file holds, ready to be confirmed: [ImportData], or a Veneer backup. */
interface Importable {
    val isEmpty: Boolean
    val counts: ImportCounts
}

/** What was found, for the question whether to import it. */
data class ImportCounts(
    val subscriptions: Int,
    val history: Int,
    val positions: Int,
    val watched: Int,
    val playlists: Int,
    val savedPlaylists: Int,
    val searches: Int,
    val skipped: Int,
)

/**
 * Everything an import source offers, in Veneer's terms, before it is written. Sources:
 * NewPipe's full backup (its database), NewPipe's subscription export (JSON) and Google
 * Takeout's subscriptions.csv. Only YouTube entries are kept; NewPipe's other services
 * (SoundCloud, PeerTube, …) are counted as skipped.
 */
data class ImportData(
    val subscriptions: List<ImportedChannel> = emptyList(),
    val videos: List<ImportedVideo> = emptyList(),
    val history: List<ImportedWatch> = emptyList(),
    val positions: List<ImportedPosition> = emptyList(),
    val playlists: List<ImportedPlaylist> = emptyList(),
    val savedPlaylists: List<ImportedRemotePlaylist> = emptyList(),
    val searches: List<ImportedSearch> = emptyList(),
    /** Entries left out, by reason ("SoundCloud subscription" → 3). */
    val skipped: Map<String, Int> = emptyMap(),
) : Importable {
    override val isEmpty: Boolean
        get() = subscriptions.isEmpty() && history.isEmpty() && positions.isEmpty() &&
            playlists.isEmpty() && savedPlaylists.isEmpty() && searches.isEmpty()

    override val counts: ImportCounts
        get() = ImportCounts(
            subscriptions = subscriptions.size,
            history = history.size,
            positions = positions.count { !it.finished },
            watched = positions.count { it.finished },
            playlists = playlists.size,
            savedPlaylists = savedPlaylists.size,
            searches = searches.size,
            skipped = skipped.values.sum(),
        )
}

data class ImportedChannel(val channelId: String, val name: String, val avatarUrl: String? = null)

data class ImportedVideo(
    val id: String,
    val title: String,
    val channelId: String?,
    val channelName: String?,
    val durationSeconds: Long?,
    val publishedAt: Long?,
    val isShort: Boolean?,
    val isLive: Boolean,
)

data class ImportedWatch(val videoId: String, val lastWatchedAt: Long, val watchCount: Int)

/** A resume position; [finished] when it is at the end (then no position is kept). */
data class ImportedPosition(val videoId: String, val positionMs: Long, val finished: Boolean)

data class ImportedPlaylist(val name: String, val videoIds: List<String>)

data class ImportedRemotePlaylist(
    val playlistId: String,
    val name: String,
    val channelName: String?,
    val itemCount: Int?,
    val thumbnailUrl: String?,
)

data class ImportedSearch(val query: String, val lastSearchedAt: Long)

/** What was written, for the summary shown after an import. */
data class ImportReport(
    val subscriptionsAdded: Int,
    val subscriptionsKnown: Int,
    val historyEntries: Int,
    val positions: Int,
    val watched: Int,
    val playlistsCreated: Int,
    val playlistsMerged: Int,
    val playlistItems: Int,
    val savedPlaylists: Int,
    val searches: Int,
    val skipped: Map<String, Int>,
)
