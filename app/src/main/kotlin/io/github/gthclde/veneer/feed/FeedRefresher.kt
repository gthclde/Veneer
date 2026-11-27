package io.github.gthclde.veneer.feed

import io.github.gthclde.veneer.data.db.VideoEntity
import io.github.gthclde.veneer.data.repo.SubscriptionRepository
import io.github.gthclde.veneer.diagnostics.DebugLog
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit

data class RefreshProgress(val running: Boolean = false, val done: Int = 0, val total: Int = 0, val failed: Int = 0)

/**
 * Reads each subscription's RSS feeds and stores the new videos (brainstorm Q7).
 *
 * The channel feed has only the newest 15 uploads, Shorts included, so a channel posting many
 * Shorts reached back only a few days. The channel's automatic "videos" list (`UULF…`) is
 * read as well, which reaches back 15 videos; with Shorts shown, also its Shorts list (`UUSH…`).
 */
class FeedRefresher(
    private val subscriptions: SubscriptionRepository,
    private val http: YouTubeHttp,
    private val includeShorts: () -> Boolean,
) {
    /**
     * Refreshes run here, not in a screen's scope: leaving the feed or the subscription screen
     * must not cancel a refresh half way (seen in a log as "feed failed: … left the composition").
     */
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    private val _progress = MutableStateFlow(RefreshProgress())
    val progress: StateFlow<RefreshProgress> = _progress
    private val running = Mutex()

    /**
     * Refreshes every channel whose feed is older than [maxAgeMs] (0 = all). Runs once at a
     * time; a second call while one is running returns at once.
     */
    suspend fun refresh(maxAgeMs: Long = 0) {
        if (!running.tryLock()) return
        try {
            val due = subscriptions.dueForRefresh(maxAgeMs)
            _progress.value = RefreshProgress(running = true, total = due.size)
            val permits = Semaphore(PARALLEL_REQUESTS)
            coroutineScope {
                due.map { subscription ->
                    async {
                        permits.withPermit {
                            val ok = refreshChannel(subscription.channelId)
                            progressLock.withLock {
                                val p = _progress.value
                                _progress.value = p.copy(done = p.done + 1, failed = p.failed + if (ok) 0 else 1)
                            }
                        }
                    }
                }.awaitAll()
            }
            DebugLog.add("feed refresh: ${_progress.value.done} channels, ${_progress.value.failed} failed")
        } finally {
            _progress.value = _progress.value.copy(running = false)
            running.unlock()
        }
    }

    private val progressLock = Mutex()

    /** Starts [refresh] in the app's own scope and returns at once. */
    fun start(maxAgeMs: Long = 0) {
        scope.launch { refresh(maxAgeMs) }
    }

    /** Starts [refreshChannel] in the app's own scope (right after subscribing). */
    fun startChannel(channelId: String) {
        scope.launch { refreshChannel(channelId) }
    }

    /** Refreshes one channel. A cancelled refresh is not counted as a failure. */
    suspend fun refreshChannel(channelId: String): Boolean = runCatchingNotCancelled {
        val feed = http.fetchFeed(channelId)
        val suffix = channelId.removePrefix("UC")
        // The extra lists are a bonus: a channel without long videos has no UULF list, for one.
        suspend fun extra(playlistId: String): List<RssEntry> = runCatching { http.fetchPlaylistFeed(playlistId).entries }
            .onFailure { DebugLog.add("feed $playlistId failed: $it") }
            .getOrDefault(emptyList())
        val entries = (feed.entries + extra("UULF$suffix") + (if (includeShorts()) extra("UUSH$suffix") else emptyList()))
            .distinctBy { it.videoId }
        val now = System.currentTimeMillis()
        val videos = entries.map {
            VideoEntity(
                id = it.videoId,
                title = it.title,
                channelId = channelId,
                channelName = feed.channelName,
                publishedAt = it.publishedAt,
                isShort = it.isShort,
                updatedAt = now,
            )
        }
        subscriptions.storeFeed(channelId, videos)
        feed.channelName?.let { subscriptions.rename(channelId, it) }
        // The RSS feed has no channel picture; subscriptions made from the player or a link
        // get theirs from the channel page, once.
        if (subscriptions.lacksAvatar(channelId)) {
            try {
                http.channel(channelId).channel.avatarUrl?.let { subscriptions.setAvatar(channelId, it) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                DebugLog.add("avatar of $channelId failed: $e")
            }
        }
    }.onFailure {
        DebugLog.add("feed of $channelId failed: $it")
        subscriptions.markRefreshFailed(channelId)
    }.isSuccess

    private inline fun <T> runCatchingNotCancelled(block: () -> T): Result<T> =
        try {
            Result.success(block())
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }

    private companion object {
        const val PARALLEL_REQUESTS = 4
    }
}
