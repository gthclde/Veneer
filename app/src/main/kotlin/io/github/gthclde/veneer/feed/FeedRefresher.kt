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
    private val missingLists: CheckTimes = CheckTimes.inMemory(),
    /** Runs after every refresh (the daily look for an adapter update rides along). */
    private val afterRefresh: suspend () -> Unit = {},
    /** When each channel's Live tab was last looked at. */
    private val liveTabChecks: CheckTimes = CheckTimes.inMemory(),
    /**
     * Runs [refresh] for [start] and [startManual] as a job the system lets finish when the app
     * goes to the background (the app passes a WorkManager job); null runs it in [scope].
     */
    private val runInBackground: ((maxAgeMs: Long) -> Unit)? = null,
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
     * that were. Runs once at a time: a second call waits for the running one, then refreshes
     * what is still due after it (issue #42). Before, it was dropped, so a pull to refresh
     * during the 4-hourly run left out the channels refreshed in the last hour, and switching
     * Shorts on could miss channels' Shorts lists.
     */
    suspend fun refresh(maxAgeMs: Long = 0): Int {
        if (running.isLocked) DebugLog.add("feed refresh: waiting for the one running")
        running.lock()
        try {
            val due = subscriptions.dueForRefresh(maxAgeMs)
            _progress.value = RefreshProgress(running = true, total = due.size)
            val streamChecks = AtomicInteger(MAX_STREAM_CHECKS)
            val channelPages = AtomicInteger(MAX_CHANNEL_PAGES)
            val liveTabs = AtomicInteger(MAX_LIVE_TABS)
            val permits = Semaphore(PARALLEL_REQUESTS)
            coroutineScope {
                due.map { subscription ->
                    async {
                        permits.withPermit {
                            val ok = refreshChannel(subscription.channelId, streamChecks, channelPages, liveTabs)
                            progressLock.withLock {
                                val p = _progress.value
                                _progress.value = p.copy(done = p.done + 1, failed = p.failed + if (ok) 0 else 1)
                            }
                        }
                    }
                }.awaitAll()
            }
            DebugLog.add("feed refresh: ${_progress.value.done} channels, ${_progress.value.failed} failed")
            runCatchingNotCancelled { subscriptions.removeUnusedVideos() }
                .onSuccess { if (it > 0) DebugLog.add("feed refresh: removed $it videos nothing refers to") }
                .onFailure { DebugLog.add("removing unused videos failed: $it") }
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

    /** Starts [refresh] in the background ([runInBackground], else [scope]) and returns at once. */
    fun start(maxAgeMs: Long = 0) {
        runInBackground?.invoke(maxAgeMs) ?: scope.launch { refresh(maxAgeMs) }
    }

    /**
     * A refresh the user asked for (pull to refresh): only channels not refreshed in the last
     * [MANUAL_COOLDOWN_MS], so pulling again and again does not send a burst of requests to
     * YouTube (owner's request: fewer bot checks). [onUpToDate] runs on the main thread when no
     * channel was due.
     */
    fun startManual(onUpToDate: () -> Unit) {
        scope.launch {
            if (subscriptions.dueForRefresh(MANUAL_COOLDOWN_MS).isEmpty()) {
                withContext(Dispatchers.Main) { onUpToDate() }
            } else {
                start(MANUAL_COOLDOWN_MS)
            }
        }
    }

    /**
     * Starts [refreshChannel] in the app's own scope (right after subscribing). The channel's
     * Live tab is read whenever it was last read: unsubscribing took its streams out of the feed,
     * and streams that started long ago come back only from there.
     */
    fun startChannel(channelId: String) {
        liveTabChecks.forget(channelId)
        scope.launch { refreshChannel(channelId) }
    }

    /** Refreshes one channel. A cancelled refresh is not counted as a failure. */
    suspend fun refreshChannel(
        channelId: String,
        streamChecks: AtomicInteger = AtomicInteger(MAX_STREAM_CHECKS),
        channelPages: AtomicInteger = AtomicInteger(MAX_CHANNEL_PAGES),
        liveTabs: AtomicInteger = AtomicInteger(MAX_LIVE_TABS),
    ): Boolean = runCatchingNotCancelled {
        val feed = http.fetchFeed(channelId)
        val suffix = channelId.removePrefix("UC")
        // The extra lists are a bonus: a channel without long videos has no UULF list, for one.
        // A list that does not exist (404) is not asked for again for a week.
        suspend fun extra(playlistId: String): List<RssEntry>? {
            val now = System.currentTimeMillis()
            if (!missingLists.due(playlistId, now, MISSING_LIST_INTERVAL_MS)) return null
            return try {
                http.fetchPlaylistFeed(playlistId).entries.also { missingLists.forget(playlistId) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: HttpStatusException) {
                if (e.code == 404) {
                    missingLists.checked(playlistId, now)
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
                viewCount = it.views,
                updatedAt = now,
            )
        }
        subscriptions.storeFeed(channelId, videos)
        feed.channelName?.let { subscriptions.rename(channelId, it) }
        // Streams on air now, from the channel's Live tab: finds 24/7 streams that started long
        // ago and are not among the feed's newest uploads; it also tells which ended.
        val liveTabRead = checkLiveTab(channelId, feed.channelName, liveTabs)
        // Streams: the channel feed has every upload, the videos list (UULF) leaves streams
        // out, so a non-Short in the first and not in the second is a stream (or a premiere).
        if (longForm != null) {
            val inVideosList = longForm.map { it.videoId }.toSet()
            val candidates = feed.entries.filter { it.isShort != true && it.videoId !in inVideosList }.map { it.videoId }
            checkStreams(channelId, candidates, streamChecks, liveKnown = liveTabRead)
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
    private suspend fun checkStreams(channelId: String, candidates: List<String>, budget: AtomicInteger, liveKnown: Boolean) {
        val now = System.currentTimeMillis()
        val unchecked = subscriptions.liveStatuses(candidates).filterValues { it == null }.keys
        val open = subscriptions.openStreams(channelId).filter { video ->
            // Live ones need no look at their own page when the Live tab was just read.
            if (video.liveStatus == LiveStatus.LIVE) !liveKnown else (video.liveStartAt ?: 0) <= now + TimeUnit.HOURS.toMillis(1)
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

    /**
     * Reads the channel's Live tab if it is due: every [LIVE_TAB_INTERVAL_MS] for channels known
     * to stream, every [LIVE_TAB_DISCOVERY_MS] for the others (a 24/7 stream would otherwise
     * never be found), at most [MAX_LIVE_TABS] channels per refresh, none after a bot check.
     * Returns whether it was read.
     */
    private suspend fun checkLiveTab(channelId: String, channelName: String?, budget: AtomicInteger): Boolean {
        val now = System.currentTimeMillis()
        val interval = if (subscriptions.hasStreams(channelId)) LIVE_TAB_INTERVAL_MS else LIVE_TAB_DISCOVERY_MS
        if (!liveTabChecks.due(channelId, now, interval)) return false
        if (budget.getAndDecrement() <= 0) return false
        return try {
            val onAir = http.channelLive(channelId).filter { it.isLive }.map { live ->
                VideoEntity(
                    id = live.id,
                    title = live.title,
                    channelId = channelId,
                    channelName = live.channelName ?: channelName,
                    isLive = true,
                    liveViewers = live.viewsText,
                    updatedAt = now,
                )
            }
            subscriptions.storeLiveNow(channelId, onAir)
            liveTabChecks.checked(channelId, now)
            if (onAir.isNotEmpty()) DebugLog.add("live tab of $channelId: ${onAir.size} on air")
            true
        } catch (e: CancellationException) {
            throw e
        } catch (e: BlockedByYouTubeException) {
            DebugLog.add("live tabs stopped: $e")
            budget.set(0)
            false
        } catch (e: Exception) {
            DebugLog.add("live tab of $channelId failed: $e")
            false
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
        /** Channel Live tabs read per refresh. */
        const val MAX_LIVE_TABS = 6
        val LIVE_TAB_INTERVAL_MS = TimeUnit.HOURS.toMillis(2)
        val LIVE_TAB_DISCOVERY_MS = TimeUnit.DAYS.toMillis(3)
        /** A list YouTube does not have is asked for again after this long: fewer requests, fewer bot checks. */
        val MISSING_LIST_INTERVAL_MS = TimeUnit.DAYS.toMillis(7)
        /** Channel video pages loaded per refresh for durations and pictures. */
        const val MAX_CHANNEL_PAGES = 25
    }
}
