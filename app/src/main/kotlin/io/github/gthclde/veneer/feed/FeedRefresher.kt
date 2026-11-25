package io.github.gthclde.veneer.feed

import io.github.gthclde.veneer.data.db.VideoEntity
import io.github.gthclde.veneer.data.repo.SubscriptionRepository
import io.github.gthclde.veneer.diagnostics.DebugLog
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit

data class RefreshProgress(val running: Boolean = false, val done: Int = 0, val total: Int = 0, val failed: Int = 0)

/** Reads each subscription's RSS feed and stores the new videos (brainstorm Q7). */
class FeedRefresher(
    private val subscriptions: SubscriptionRepository,
    private val http: YouTubeHttp,
) {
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

    /** Refreshes one channel; also used right after subscribing. */
    suspend fun refreshChannel(channelId: String): Boolean = runCatching {
        val feed = http.fetchFeed(channelId)
        val now = System.currentTimeMillis()
        val videos = feed.entries.map {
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
    }.onFailure {
        DebugLog.add("feed of $channelId failed: $it")
        subscriptions.markRefreshFailed(channelId)
    }.isSuccess

    private companion object {
        const val PARALLEL_REQUESTS = 4
    }
}
