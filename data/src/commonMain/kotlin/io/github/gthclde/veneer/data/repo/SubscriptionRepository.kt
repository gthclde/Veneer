package io.github.gthclde.veneer.data.repo

import androidx.room3.withWriteTransaction
import io.github.gthclde.veneer.data.db.FeedEntryEntity
import io.github.gthclde.veneer.data.db.SubscriptionEntity
import io.github.gthclde.veneer.data.db.VeneerDatabase
import io.github.gthclde.veneer.data.db.VideoEntity
import io.github.gthclde.veneer.data.db.FeedHiddenEntity
import io.github.gthclde.veneer.data.db.FeedItem
import io.github.gthclde.veneer.data.db.LiveStatus
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map

/** Local subscriptions and the feed built from them. */
class SubscriptionRepository(
    private val db: VeneerDatabase,
    private val clock: WallClock,
) {
    fun observeSubscriptions(): Flow<List<SubscriptionEntity>> = db.subscriptions().observeAll()

    fun observeIsSubscribed(channelId: String): Flow<Boolean> = db.subscriptions().observeIsSubscribed(channelId)

    /**
     * The videos feed, or with [shorts] the separate Shorts feed. [hideWatched] leaves out fully
     * watched videos; videos hidden from the feed appear only with [showHidden].
     */
    fun observeFeed(
        shorts: Boolean = false,
        hideWatched: Boolean = false,
        showHidden: Boolean = false,
        limit: Int = FEED_PAGE,
    ): Flow<List<FeedItem>> =
        // The query re-runs whenever a joined table changes, e.g. every few seconds while a
        // resume position is saved; only real changes reach the list.
        db.feed().observeFeed(shorts, hideWatched, showHidden, limit).distinctUntilChanged()

    /** Live streams of subscribed channels on air now, newest start first. */
    fun observeLiveNow(hideWatched: Boolean = false, showHidden: Boolean = false): Flow<List<FeedItem>> =
        db.feed().observeStreams(LiveStatus.LIVE, hideWatched, showHidden).distinctUntilChanged()

    /** Scheduled streams of subscribed channels, soonest first. */
    fun observeUpcoming(hideWatched: Boolean = false, showHidden: Boolean = false): Flow<List<FeedItem>> =
        db.feed().observeStreams(LiveStatus.UPCOMING, hideWatched, showHidden).distinctUntilChanged()

    /** Whether any stream of [channelId] is known: such channels have their Live tab looked at more often. */
    suspend fun hasStreams(channelId: String): Boolean = db.videos().hasStreams(channelId)

    /**
     * What the channel's Live tab shows on air right now ([onAir]; their own state is not read):
     * they are stored as live streams in the channel's feed. Streams of the channel stored as
     * live that the tab no longer shows have ended; those the RSS feed never dated (24/7
     * streams that started long ago) leave the feed. Titles of known videos are kept, as page
     * titles can be translated; viewer counts ([VideoEntity.liveViewers]) are replaced.
     */
    suspend fun storeLiveNow(channelId: String, onAir: List<VideoEntity>) {
        val now = clock.nowMillis()
        db.withWriteTransaction {
            val known = db.videos().getAll(onAir.map { it.id }).associateBy { it.id }
            db.videos().upsert(onAir.filter { it.id !in known }.map { it.copy(liveStatus = LiveStatus.LIVE, isLive = true) })
            known.keys.forEach { db.videos().setLiveStatus(it, LiveStatus.LIVE, null, now) }
            onAir.forEach { db.videos().setLiveViewers(it.id, it.liveViewers) }
            db.feed().upsert(onAir.map { FeedEntryEntity(it.id, channelId, fetchedAt = now) })
            val ids = onAir.map { it.id }.toSet()
            for (stream in db.videos().liveStreams(channelId)) {
                if (stream.id in ids) continue
                db.videos().setLiveStatus(stream.id, LiveStatus.ENDED, null, now)
                if (stream.publishedAt == null && stream.liveStartAt == null) db.feed().deleteVideo(stream.id)
            }
        }
    }

    /** Stored streams of [channelId] that are upcoming or live, to be checked again. */
    suspend fun openStreams(channelId: String): List<VideoEntity> = db.videos().openStreams(channelId)

    /** Those of [videoIds] that are stored without a duration. */
    suspend fun withoutDuration(videoIds: List<String>): List<String> =
        if (videoIds.isEmpty()) emptyList() else db.videos().getAll(videoIds).filter { it.durationSeconds == null }.map { it.id }

    /** The stream state stored for each of [videoIds] (null: never checked). */
    suspend fun liveStatuses(videoIds: List<String>): Map<String, String?> =
        if (videoIds.isEmpty()) emptyMap() else db.videos().getAll(videoIds).associate { it.id to it.liveStatus }

    /** Records what a video's page says about its stream ([LiveStatus]). */
    suspend fun setLiveStatus(videoId: String, status: String, startAt: Long?) =
        db.videos().setLiveStatus(videoId, status, startAt, clock.nowMillis())

    /** "Not interested": the video leaves the feed; history and watched state are untouched. */
    suspend fun hideFromFeed(videoId: String) = db.hidden().hide(FeedHiddenEntity(videoId, clock.nowMillis()))

    suspend fun showInFeed(videoId: String) = db.hidden().unhide(videoId)

    /** Which of [videoIds] are hidden from the feed, for lists that come from YouTube. */
    fun observeHidden(videoIds: List<String>): Flow<Set<String>> =
        if (videoIds.isEmpty()) flowOf(emptySet()) else db.hidden().observeAmong(videoIds).map { it.toSet() }

    suspend fun subscribe(channelId: String, name: String, avatarUrl: String? = null) {
        val existing = db.subscriptions().getAll().firstOrNull { it.channelId == channelId }
        val subscription = existing?.copy(name = name, avatarUrl = avatarUrl ?: existing.avatarUrl)
            ?: SubscriptionEntity(channelId, name, avatarUrl, subscribedAt = clock.nowMillis())
        db.subscriptions().upsert(listOf(subscription))
    }

    /** Removes the subscription and its feed entries; videos in the history or a playlist stay. */
    suspend fun unsubscribe(channelId: String) {
        db.withWriteTransaction {
            db.subscriptions().delete(channelId)
            db.feed().deleteForChannel(channelId)
        }
    }

    /** Channels whose feed is older than [maxAgeMs], never refreshed ones first. */
    suspend fun dueForRefresh(maxAgeMs: Long): List<SubscriptionEntity> =
        db.subscriptions().dueForRefresh(clock.nowMillis() - maxAgeMs)

    /**
     * Stores a fresh feed of [channelId] (for example the channel's RSS feed): the videos are
     * merged into what is known, the newest [KEEP_PER_CHANNEL] stay in the feed.
     */
    suspend fun storeFeed(channelId: String, videos: List<VideoEntity>) {
        val now = clock.nowMillis()
        db.withWriteTransaction {
            saveVideos(db, videos)
            db.feed().upsert(videos.map { FeedEntryEntity(it.id, channelId, fetchedAt = now) })
            db.feed().prune(channelId, KEEP_PER_CHANNEL)
            db.subscriptions().markRefreshed(channelId, now)
        }
    }

    /**
     * Forgets videos nothing refers to any more: those that dropped out of the feed, of channels
     * no longer subscribed, or removed from the history and playlists. Returns how many.
     */
    suspend fun removeUnusedVideos(): Int = db.videos().deleteUnused()

    suspend fun markRefreshFailed(channelId: String) = db.subscriptions().markRefreshFailed(channelId)

    /** True for a subscription without a channel picture (subscribed from the player or a link). */
    suspend fun lacksAvatar(channelId: String): Boolean = db.subscriptions().lacksAvatar(channelId) == true

    suspend fun setAvatar(channelId: String, url: String) = db.subscriptions().setAvatar(channelId, url)

    /** Keeps the stored channel name current (channels rename themselves); no-op if not subscribed. */
    suspend fun rename(channelId: String, name: String) {
        if (name.isNotBlank()) db.subscriptions().rename(channelId, name)
    }

    /**
     * Fills in durations of videos already known (the RSS feed has none) from a page that
     * lists them, such as a channel or search page. Unknown videos are not added, and nothing
     * else is changed: page titles can be translated, the stored ones stay as published.
     */
    suspend fun fillDurations(durations: Map<String, Long>) {
        if (durations.isEmpty()) return
        db.withWriteTransaction {
            val missing = db.videos().getAll(durations.keys.toList()).filter { it.durationSeconds == null }
            if (missing.isNotEmpty()) {
                val now = clock.nowMillis()
                db.videos().upsert(missing.map { it.copy(durationSeconds = durations.getValue(it.id), updatedAt = now) })
            }
        }
    }

    companion object {
        const val FEED_PAGE = 500
        const val KEEP_PER_CHANNEL = 100
    }
}
