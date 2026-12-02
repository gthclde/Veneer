package io.github.gthclde.veneer.feed

import io.github.gthclde.veneer.data.db.LiveStatus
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
import kotlinx.coroutines.withContext
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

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
    private val missingLists: MissingLists = MissingLists.inMemory(),
    /** Runs after every refresh (the daily look for an adapter update rides along). */
    private val afterRefresh: suspend () -> Unit = {},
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
     * Refreshes every channel whose feed is older than [maxAgeMs] (0 = all) and returns how many
     * that were. Runs once at a time; a second call while one is running returns -1 at once.
     */
    suspend fun refresh(maxAgeMs: Long = 0): Int {
        if (!running.tryLock()) return -1
        try {
            val due = subscriptions.dueForRefresh(maxAgeMs)
            _progress.value = RefreshProgress(running = true, total = due.size)
            val streamChecks = AtomicInteger(MAX_STREAM_CHECKS)
            val channelPages = AtomicInteger(MAX_CHANNEL_PAGES)
            val permits = Semaphore(PARALLEL_REQUESTS)
            coroutineScope {
                due.map { subscription ->
                    async {
                        permits.withPermit {
                            val ok = refreshChannel(subscription.channelId, streamChecks, channelPages)
                            progressLock.withLock {
                                val p = _progress.value
                                _progress.value = p.copy(done = p.done + 1, failed = p.failed + if (ok) 0 else 1)
                            }
                        }
                    }
                }.awaitAll()
            }
            DebugLog.add("feed refresh: ${_progress.value.done} channels, ${_progress.value.failed} failed")
            runCatching { afterRefresh() }.onFailure { if (it is CancellationException) throw it }
            return due.size
        } finally {
            _progress.value = _progress.value.copy(running = false)
            running.unlock()
        }
    }

    private val progressLock = Mutex()

    /** Videos whose duration was already looked for on their channel page (this app run). */
    private val triedDurations: MutableSet<String> = java.util.concurrent.ConcurrentHashMap.newKeySet()

    /** Starts [refresh] in the app's own scope and returns at once. */
    fun start(maxAgeMs: Long = 0) {
        scope.launch { refresh(maxAgeMs) }
    }

    /**
     * A refresh the user asked for (pull to refresh): only channels not refreshed in the last
     * [MANUAL_COOLDOWN_MS], so pulling again and again does not send a burst of requests to
     * YouTube (owner's request: fewer bot checks). [onUpToDate] runs on the main thread when no
     * channel was due.
     */
    fun startManual(onUpToDate: () -> Unit) {
        scope.launch {
            if (refresh(MANUAL_COOLDOWN_MS) == 0) withContext(Dispatchers.Main) { onUpToDate() }
        }
    }

    /** Starts [refreshChannel] in the app's own scope (right after subscribing). */
    fun startChannel(channelId: String) {
        scope.launch { refreshChannel(channelId) }
    }

    /** Refreshes one channel. A cancelled refresh is not counted as a failure. */
    suspend fun refreshChannel(
        channelId: String,
        streamChecks: AtomicInteger = AtomicInteger(MAX_STREAM_CHECKS),
        channelPages: AtomicInteger = AtomicInteger(MAX_CHANNEL_PAGES),
    ): Boolean = runCatchingNotCancelled {
        val feed = http.fetchFeed(channelId)
        val suffix = channelId.removePrefix("UC")
        // The extra lists are a bonus: a channel without long videos has no UULF list, for one.
        // A list that does not exist (404) is not asked for again for a week (MissingLists).
        suspend fun extra(playlistId: String): List<RssEntry>? {
            val now = System.currentTimeMillis()
            if (missingLists.skip(playlistId, now)) return null
            return try {
                http.fetchPlaylistFeed(playlistId).entries.also { missingLists.found(playlistId) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: HttpStatusException) {
                if (e.code == 404) {
                    missingLists.missing(playlistId, now)
                    DebugLog.add("feed $playlistId does not exist; asking again in a week")
                } else {
                    DebugLog.add("feed $playlistId failed: $e")
                }
                null
            } catch (e: Exception) {
                DebugLog.add("feed $playlistId failed: $e")
                null
            }
        }
        val longForm = extra("UULF$suffix")
        val entries = (feed.entries + longForm.orEmpty() + (if (includeShorts()) extra("UUSH$suffix").orEmpty() else emptyList()))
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
        // Streams: the channel feed has every upload, the videos list (UULF) leaves streams
        // out, so a non-Short in the first and not in the second is a stream (or a premiere).
        if (longForm != null) {
            val inVideosList = longForm.map { it.videoId }.toSet()
            val candidates = feed.entries.filter { it.isShort != true && it.videoId !in inVideosList }.map { it.videoId }
            checkStreams(channelId, candidates, streamChecks)
        }
        // The RSS feeds have neither durations nor channel pictures; the channel's video page
        // has both (its newest 30 videos cover the 15 of the videos list). It is loaded only when
        // something is missing, once per video, and for at most MAX_CHANNEL_PAGES channels per
        // refresh (the first refresh after updating has many).
        val regular = longForm.orEmpty().filter { it.isShort != true }.map { it.videoId }
        val needDurations = subscriptions.withoutDuration(regular).filter { triedDurations.add(it) }
        val needAvatar = subscriptions.lacksAvatar(channelId)
        if ((needDurations.isNotEmpty() || needAvatar) && channelPages.getAndDecrement() > 0) {
            try {
                val page = http.channel(channelId)
                subscriptions.fillDurations(page.videos.mapNotNull { v -> v.durationSeconds?.let { v.id to it } }.toMap())
                if (needAvatar) page.channel.avatarUrl?.let { subscriptions.setAvatar(channelId, it) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                DebugLog.add("channel page of $channelId failed: $e")
                needDurations.forEach(triedDurations::remove)
            }
        } else {
            needDurations.forEach(triedDurations::remove)
        }
    }.onFailure {
        DebugLog.add("feed of $channelId failed: $it")
        subscriptions.markRefreshFailed(channelId)
    }.isSuccess

    /**
     * Looks at the video pages of streams whose state is unknown or can still change: never
     * checked ones once, live ones on every refresh, upcoming ones from an hour before their
     * start. A refresh makes at most [MAX_STREAM_CHECKS] such requests in all.
     */
    private suspend fun checkStreams(channelId: String, candidates: List<String>, budget: AtomicInteger) {
        val now = System.currentTimeMillis()
        val unchecked = subscriptions.liveStatuses(candidates).filterValues { it == null }.keys
        val open = subscriptions.openStreams(channelId).filter { video ->
            video.liveStatus == LiveStatus.LIVE || (video.liveStartAt ?: 0) <= now + TimeUnit.HOURS.toMillis(1)
        }.map { it.id }
        for (videoId in (open + unchecked).distinct()) {
            if (budget.getAndDecrement() <= 0) return
            try {
                val info = http.liveInfo(videoId) ?: continue
                subscriptions.setLiveStatus(videoId, info.status, info.startAt)
                info.durationSeconds?.let { subscriptions.fillDurations(mapOf(videoId to it)) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: BlockedByYouTubeException) {
                DebugLog.add("stream check stopped: $e")
                budget.set(0)
                return
            } catch (e: Exception) {
                DebugLog.add("stream check of $videoId failed: $e")
            }
        }
    }

    private inline fun <T> runCatchingNotCancelled(block: () -> T): Result<T> =
        try {
            Result.success(block())
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }

    private companion object {
        /** Pull to refresh skips channels refreshed less than this long ago. */
        const val MANUAL_COOLDOWN_MS = 60_000L
        const val PARALLEL_REQUESTS = 4
        /** Video pages looked at per refresh for stream states (the first run after updating has many). */
        const val MAX_STREAM_CHECKS = 30
        /** Channel video pages loaded per refresh for durations and pictures. */
        const val MAX_CHANNEL_PAGES = 25
    }
}
