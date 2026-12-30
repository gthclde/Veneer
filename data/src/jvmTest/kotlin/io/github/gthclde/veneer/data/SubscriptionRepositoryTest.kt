package io.github.gthclde.veneer.data

import io.github.gthclde.veneer.data.db.LiveStatus
import io.github.gthclde.veneer.data.db.PlaybackPositionEntity
import io.github.gthclde.veneer.data.repo.HistoryRepository
import io.github.gthclde.veneer.data.repo.PlaylistRepository
import io.github.gthclde.veneer.data.repo.SubscriptionRepository
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class SubscriptionRepositoryTest {
    private val db = inMemoryDatabase()
    private val clock = FakeClock()
    private val repo = SubscriptionRepository(db, clock)

    @AfterTest
    fun close() = db.close()

    @Test
    fun feedIsNewestFirstAcrossChannels() = runTest {
        repo.subscribe("A", "Alpha")
        repo.subscribe("B", "Beta")
        repo.storeFeed("A", listOf(video("a1", "A", publishedAt = 10), video("a2", "A", publishedAt = 30)))
        repo.storeFeed("B", listOf(video("b1", "B", publishedAt = 20)))

        assertEquals(listOf("a2", "b1", "a1"), repo.observeFeed().first().map { it.video.id })
    }

    @Test
    fun unsubscribingRemovesFeedButKeepsHistory() = runTest {
        val history = HistoryRepository(db, FakeSettings(), clock)
        repo.subscribe("A", "Alpha")
        repo.storeFeed("A", listOf(video("a1", "A", publishedAt = 10)))
        history.onPlaybackStarted(video("a1", "A"))

        repo.unsubscribe("A")

        assertTrue(repo.observeFeed().first().isEmpty())
        assertFalse(repo.observeIsSubscribed("A").first())
        assertEquals(listOf("a1"), history.observeHistory().first().map { it.video.id })
    }

    @Test
    fun feedRefreshKeepsKnownDurations() = runTest {
        repo.subscribe("A", "Alpha")
        repo.storeFeed("A", listOf(video("a1", "A", publishedAt = 10, durationSeconds = 120)))
        repo.storeFeed("A", listOf(video("a1", "A", publishedAt = 10, durationSeconds = null)))

        assertEquals(120, repo.observeFeed().first().single().video.durationSeconds)
    }

    @Test
    fun durationsFromPagesFillOnlyWhatIsMissing() = runTest {
        repo.subscribe("A", "Alpha")
        repo.storeFeed("A", listOf(video("a1", "A", publishedAt = 10), video("a2", "A", publishedAt = 20, durationSeconds = 60)))

        repo.fillDurations(mapOf("a1" to 300L, "a2" to 999L, "unknown" to 5L))

        val feed = repo.observeFeed().first().associate { it.video.id to it.video.durationSeconds }
        assertEquals(mapOf("a1" to 300L, "a2" to 60L), feed)
        assertEquals(null, db.videos().get("unknown"))
    }

    @Test
    fun feedIsPrunedPerChannel() = runTest {
        repo.subscribe("A", "Alpha")
        val many = (1..(SubscriptionRepository.KEEP_PER_CHANNEL + 20)).map { video("v$it", "A", publishedAt = it.toLong()) }
        repo.storeFeed("A", many)

        val feed = repo.observeFeed().first()
        assertEquals(SubscriptionRepository.KEEP_PER_CHANNEL, feed.size)
        assertEquals("v${many.size}", feed.first().video.id)
        assertNotNull(db.videos().get("v1"), "pruned feed entries keep their video rows")
    }

    @Test
    fun onlyVideosNothingRefersToAreRemoved() = runTest {
        val history = HistoryRepository(db, FakeSettings(), clock)
        val playlists = PlaylistRepository(db, clock)
        repo.subscribe("A", "Alpha")
        repo.subscribe("B", "Beta")
        repo.storeFeed("A", listOf(video("feed", "A", publishedAt = 10)))
        repo.storeFeed("B", listOf("watched", "marked", "position", "listed", "hidden", "unused").map { video(it, "B", publishedAt = 10) })
        history.onPlaybackStarted(video("watched", "B"))
        history.markWatched(video("marked", "B"))
        db.positions().upsert(listOf(PlaybackPositionEntity("position", 60_000, updatedAt = 1)))
        val playlist = playlists.createWith("Mine", listOf(video("listed", "B")))
        repo.hideFromFeed("hidden")
        repo.unsubscribe("B")

        assertEquals(1, repo.removeUnusedVideos())

        val kept = listOf("feed", "watched", "marked", "position", "listed", "hidden")
        assertEquals(kept.toSet(), db.videos().getAll(kept + "unused").map { it.id }.toSet())
        assertEquals(listOf("feed"), repo.observeFeed().first().map { it.video.id })
        assertEquals(setOf("watched", "marked"), history.observeHistory().first().map { it.video.id }.toSet())
        assertEquals(1, db.playlists().items(playlist).size)
        assertEquals(0, repo.removeUnusedVideos())
    }

    @Test
    fun endedStreamsStayWhileTheChannelIsSubscribed() = runTest {
        // They say that the channel streams, so its Live tab is looked at more often.
        repo.subscribe("A", "Alpha")
        repo.storeFeed("A", listOf(video("stream", "A", publishedAt = 1)))
        repo.setLiveStatus("stream", LiveStatus.ENDED, startAt = 1)
        repo.storeFeed("A", (1..SubscriptionRepository.KEEP_PER_CHANNEL).map { video("v$it", "A", publishedAt = 10L + it) })

        assertEquals(0, repo.removeUnusedVideos())
        assertTrue(repo.hasStreams("A"))

        repo.unsubscribe("A")
        assertEquals(SubscriptionRepository.KEEP_PER_CHANNEL + 1, repo.removeUnusedVideos())
        assertFalse(repo.hasStreams("A"))
    }

    @Test
    fun shortsHaveTheirOwnFeedAndDoNotCrowdOutVideos() = runTest {
        repo.subscribe("A", "Alpha")
        val shorts = (1..(SubscriptionRepository.KEEP_PER_CHANNEL + 5)).map { video("s$it", "A", publishedAt = 1_000L + it, isShort = true) }
        repo.storeFeed("A", listOf(video("v1", "A", publishedAt = 1, isShort = false), video("u1", "A", publishedAt = 2, isShort = null)) + shorts)

        assertEquals(listOf("u1", "v1"), repo.observeFeed().first().map { it.video.id }, "unknown counts as a video")
        val shortsFeed = repo.observeFeed(shorts = true).first()
        assertEquals(SubscriptionRepository.KEEP_PER_CHANNEL, shortsFeed.size)
        assertEquals("s${shorts.size}", shortsFeed.first().video.id)
    }

    @Test
    fun hiddenAndWatchedVideosCanBeLeftOutOfTheFeed() = runTest {
        val history = HistoryRepository(db, FakeSettings(), clock)
        repo.subscribe("A", "Alpha")
        repo.storeFeed("A", listOf(video("a1", "A", publishedAt = 1), video("a2", "A", publishedAt = 2), video("a3", "A", publishedAt = 3)))
        repo.hideFromFeed("a3")
        history.markWatched(video("a2", "A", publishedAt = 2))

        assertEquals(listOf("a2", "a1"), repo.observeFeed().first().map { it.video.id })
        assertEquals(listOf("a1"), repo.observeFeed(hideWatched = true).first().map { it.video.id })
        val all = repo.observeFeed(showHidden = true).first()
        assertEquals(listOf("a3", "a2", "a1"), all.map { it.video.id })
        assertTrue(all.first().hidden)
        assertTrue(all[1].watched)

        repo.showInFeed("a3")
        assertEquals(listOf("a3", "a2", "a1"), repo.observeFeed().first().map { it.video.id })
    }

    @Test
    fun hiddenVideosAreKnownForListsFromYouTube() = runTest {
        // Channel pages (issue #93): any video can be hidden, stored or not.
        repo.hideFromFeed("a1")
        repo.hideFromFeed("never-stored")
        assertEquals(setOf("a1", "never-stored"), repo.observeHidden(listOf("a1", "a2", "never-stored")).first())
        assertEquals(emptySet(), repo.observeHidden(emptyList()).first())
        repo.showInFeed("a1")
        assertEquals(setOf("never-stored"), repo.observeHidden(listOf("a1", "never-stored")).first())
    }

    @Test
    fun missingAvatarIsFilledLater() = runTest {
        repo.subscribe("A", "Alpha")
        repo.subscribe("B", "Beta", avatarUrl = "https://example.invalid/b.jpg")
        assertTrue(repo.lacksAvatar("A"))
        assertFalse(repo.lacksAvatar("B"))
        assertFalse(repo.lacksAvatar("not subscribed"))

        repo.setAvatar("A", "https://example.invalid/a.jpg")
        assertFalse(repo.lacksAvatar("A"))
    }

    @Test
    fun streamsAreSeparatedAndEndedOnesSortByTheirStart() = runTest {
        repo.subscribe("A", "Alpha")
        // Scheduled streams appear in RSS dated when they were scheduled, not when they air.
        repo.storeFeed("A", listOf(video("v", "A", publishedAt = 300), video("up", "A", publishedAt = 100), video("on", "A", publishedAt = 50), video("done", "A", publishedAt = 10)))
        repo.setLiveStatus("up", "upcoming", 5_000)
        repo.setLiveStatus("on", "live", 400)
        repo.setLiveStatus("done", "ended", 350)

        assertEquals(listOf("done", "v"), repo.observeFeed().first().map { it.video.id }, "ended stream at its start, live and upcoming apart")
        assertEquals(listOf("on"), repo.observeLiveNow().first().map { it.video.id })
        assertEquals(listOf("up"), repo.observeUpcoming().first().map { it.video.id })
        assertEquals(setOf("up", "on"), repo.openStreams("A").map { it.id }.toSet())
        assertTrue(db.videos().get("on")!!.isLive)

        // A later RSS refresh (no stream data) keeps what was checked.
        repo.storeFeed("A", listOf(video("up", "A", publishedAt = 100)))
        assertEquals("upcoming", db.videos().get("up")!!.liveStatus)
        assertEquals(5_000L, db.videos().get("up")!!.liveStartAt)
    }

    @Test
    fun refreshBookkeeping() = runTest {
        repo.subscribe("A", "Alpha")
        repo.subscribe("B", "Beta")
        clock.advance(1_000)
        repo.storeFeed("A", emptyList())
        repo.markRefreshFailed("B")
        repo.markRefreshFailed("B")

        val subs = repo.observeSubscriptions().first().associateBy { it.channelId }
        assertEquals(clock.now, subs.getValue("A").lastRefreshedAt)
        assertEquals(2, subs.getValue("B").refreshFailures)

        assertEquals(listOf("B"), repo.dueForRefresh(maxAgeMs = 500).map { it.channelId }, "A is fresh, B never refreshed")
        clock.advance(10_000)
        assertEquals(listOf("B", "A"), repo.dueForRefresh(maxAgeMs = 500).map { it.channelId }, "never refreshed first")
    }

    @Test
    fun resubscribingKeepsTheOriginalDate() = runTest {
        repo.subscribe("A", "Alpha")
        val first = repo.observeSubscriptions().first().single().subscribedAt
        clock.advance(5_000)
        repo.subscribe("A", "Alpha (renamed)")

        val sub = repo.observeSubscriptions().first().single()
        assertEquals(first, sub.subscribedAt)
        assertEquals("Alpha (renamed)", sub.name)
    }

    @Test
    fun renameKeepsNameCurrentOnlyForSubscriptions() = runTest {
        repo.subscribe("A", "Old")
        repo.rename("A", "New")
        repo.rename("B", "Not subscribed")
        repo.rename("A", " ")
        assertEquals(listOf("New"), repo.observeSubscriptions().first().map { it.name })
    }

    @Test
    fun streamsOnTheLiveTabAppearAsLiveNow() = runTest {
        repo.subscribe("A", "Alpha")
        repo.storeFeed("A", listOf(video("a1", "A", publishedAt = 10)))
        // A 24/7 stream started long ago: not in the RSS feed, no date.
        repo.storeLiveNow("A", listOf(video("radio", "A", title = "lofi radio")))

        assertEquals(listOf("radio"), repo.observeLiveNow().first().map { it.video.id })
        assertEquals(listOf("a1"), repo.observeFeed().first().map { it.video.id })
        assertTrue(repo.hasStreams("A"))
    }

    @Test
    fun aStreamGoneFromTheLiveTabHasEnded() = runTest {
        repo.subscribe("A", "Alpha")
        repo.storeFeed("A", listOf(video("dated", "A", publishedAt = 50)))
        repo.storeLiveNow("A", listOf(video("radio", "A"), video("dated", "A")))
        assertEquals(setOf("radio", "dated"), repo.observeLiveNow().first().map { it.video.id }.toSet())

        repo.storeLiveNow("A", emptyList())

        assertTrue(repo.observeLiveNow().first().isEmpty())
        // The undated 24/7 stream leaves the feed; the one the RSS feed dated stays as a past stream.
        assertEquals(listOf("dated"), repo.observeFeed().first().map { it.video.id })
    }

    @Test
    fun knownTitlesAreKeptWhenTheLiveTabListsAStream() = runTest {
        repo.subscribe("A", "Alpha")
        repo.storeFeed("A", listOf(video("s1", "A", publishedAt = 10, title = "Original title")))

        repo.storeLiveNow("A", listOf(video("s1", "A", title = "Übersetzter Titel")))

        assertEquals("Original title", repo.observeLiveNow().first().single().video.title)
    }

    @Test
    fun trimmingTheFeedKeepsLiveStreams() = runTest {
        repo.subscribe("A", "Alpha")
        repo.storeLiveNow("A", listOf(video("radio", "A")))
        // More dated uploads than a channel keeps: the undated live stream must not be the one dropped.
        repo.storeFeed("A", (1..120).map { video("v$it", "A", publishedAt = it.toLong()) })

        assertEquals(listOf("radio"), repo.observeLiveNow().first().map { it.video.id })
    }

    @Test
    fun aChannelWithoutStreamsIsKnownAsSuch() = runTest {
        repo.subscribe("A", "Alpha")
        repo.storeFeed("A", listOf(video("a1", "A", publishedAt = 10)))
        assertFalse(repo.hasStreams("A"))
    }

    @Test
    fun viewCountsStayWhenANewerSourceHasNone() = runTest {
        repo.subscribe("A", "Alpha")
        repo.storeFeed("A", listOf(video("a1", "A", publishedAt = 10).copy(viewCount = 4_900_000)))
        // The videos list (UULF) or a playlist may list it again without a count.
        repo.storeFeed("A", listOf(video("a1", "A", publishedAt = 10)))
        assertEquals(4_900_000L, repo.observeFeed().first().single().video.viewCount)

        repo.storeFeed("A", listOf(video("a1", "A", publishedAt = 10).copy(viewCount = 5_000_000)))
        assertEquals(5_000_000L, repo.observeFeed().first().single().video.viewCount)
    }

    @Test
    fun liveViewersFollowTheLiveTabAndGoWhenTheStreamEnds() = runTest {
        repo.subscribe("A", "Alpha")
        repo.storeFeed("A", listOf(video("s1", "A", publishedAt = 10)))
        repo.storeLiveNow("A", listOf(video("radio", "A").copy(liveViewers = "11K watching"), video("s1", "A").copy(liveViewers = "52 watching")))
        assertEquals(
            mapOf("radio" to "11K watching", "s1" to "52 watching"),
            repo.observeLiveNow().first().associate { it.video.id to it.video.liveViewers },
        )

        repo.storeLiveNow("A", listOf(video("s1", "A").copy(liveViewers = "60 watching")))

        assertEquals("60 watching", repo.observeLiveNow().first().single().video.liveViewers)
        // Now s1 has ended too: it stays in the feed as a past stream, without a viewer count.
        repo.storeLiveNow("A", emptyList())
        assertNull(repo.observeFeed().first().single { it.video.id == "s1" }.video.liveViewers)
    }
}
