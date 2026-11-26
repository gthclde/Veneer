package io.github.gthclde.veneer.data.repo

import androidx.room3.withWriteTransaction
import io.github.gthclde.veneer.data.db.FeedEntryEntity
import io.github.gthclde.veneer.data.db.SubscriptionEntity
import io.github.gthclde.veneer.data.db.VeneerDatabase
import io.github.gthclde.veneer.data.db.VideoEntity
import io.github.gthclde.veneer.data.db.VideoWithPosition
import kotlinx.coroutines.flow.Flow

/** Local subscriptions and the feed built from them. */
class SubscriptionRepository(
    private val db: VeneerDatabase,
    private val clock: WallClock,
) {
    fun observeSubscriptions(): Flow<List<SubscriptionEntity>> = db.subscriptions().observeAll()

    fun observeIsSubscribed(channelId: String): Flow<Boolean> = db.subscriptions().observeIsSubscribed(channelId)

    /** The videos feed, or with [shorts] the separate Shorts feed. */
    fun observeFeed(shorts: Boolean = false, limit: Int = FEED_PAGE): Flow<List<VideoWithPosition>> =
        db.feed().observeFeed(shorts, limit)

    suspend fun subscribe(channelId: String, name: String, avatarUrl: String? = null) {
        val existing = db.subscriptions().getAll().firstOrNull { it.channelId == channelId }
        val subscription = existing?.copy(name = name, avatarUrl = avatarUrl ?: existing.avatarUrl)
            ?: SubscriptionEntity(channelId, name, avatarUrl, subscribedAt = clock.nowMillis())
        db.subscriptions().upsert(listOf(subscription))
    }

    /** Removes the subscription and its feed entries; the videos stay for history and playlists. */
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

    suspend fun markRefreshFailed(channelId: String) = db.subscriptions().markRefreshFailed(channelId)

    /** Keeps the stored channel name current (channels rename themselves); no-op if not subscribed. */
    suspend fun rename(channelId: String, name: String) {
        if (name.isNotBlank()) db.subscriptions().rename(channelId, name)
    }

    companion object {
        const val FEED_PAGE = 500
        const val KEEP_PER_CHANNEL = 100
    }
}
