package io.github.gthclde.veneer.screenshots

import android.content.Context
import androidx.room3.Room
import androidx.sqlite.driver.AndroidSQLiteDriver
import io.github.gthclde.veneer.data.db.LiveStatus
import io.github.gthclde.veneer.data.db.SavedPlaylistEntity
import io.github.gthclde.veneer.data.db.VeneerDatabase
import io.github.gthclde.veneer.data.db.VeneerDatabaseConstructor
import io.github.gthclde.veneer.data.db.VideoEntity
import io.github.gthclde.veneer.data.repo.HistoryRepository
import io.github.gthclde.veneer.data.repo.PlaylistRepository
import io.github.gthclde.veneer.data.repo.SearchHistoryRepository
import io.github.gthclde.veneer.data.repo.SubscriptionRepository
import io.github.gthclde.veneer.data.repo.WallClock
import io.github.gthclde.veneer.adapter.AdapterUpdates
import io.github.gthclde.veneer.feed.FeedRefresher
import io.github.gthclde.veneer.feed.YouTubeHttp
import io.github.gthclde.veneer.player.AppSettings
import io.github.gthclde.veneer.player.GeckoHost
import io.github.gthclde.veneer.player.PlayerController
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import java.io.IOException
import java.util.concurrent.CountDownLatch
import kotlinx.coroutines.flow.MutableStateFlow
import java.util.concurrent.TimeUnit

/** A sample channel; everything here is made up. */
data class SampleChannel(val id: String, val name: String, val hue: Int) {
    val avatarUrl get() = SampleImages.avatarUrl(name.first(), hue)
}

/**
 * The app's real repositories on an in-memory database filled with made-up channels and
 * videos, and a player that never starts Gecko. Nothing goes to the network: every request
 * fails at once.
 */
class SampleWorld(context: Context, fixtures: Boolean = false) {
    private val now = System.currentTimeMillis()
    private val clock = WallClock { System.currentTimeMillis() }

    val database: VeneerDatabase = Room.inMemoryDatabaseBuilder(context) { VeneerDatabaseConstructor.initialize() }
        .setDriver(AndroidSQLiteDriver())
        .build()
    val settings = AppSettings(context)
    val subscriptions = SubscriptionRepository(database, clock)
    val history = HistoryRepository(database, settings, clock)
    val playlists = PlaylistRepository(database, clock)
    val searchHistory = SearchHistoryRepository(database, settings, clock)
    val http = YouTubeHttp(
        OkHttpClient.Builder().addInterceptor { chain ->
            hold?.await(20, TimeUnit.SECONDS)
            if (fixtures) SampleAnswers.answer(chain.request()) else throw IOException("no network in screenshots")
        }.build(),
    )
    /** While set, requests wait for it: a feed refresh that is still running. */
    @Volatile var hold: CountDownLatch? = null
    val adapterUpdates = AdapterUpdates(context.filesDir, settings, bundledVersion = 1)
    /** The device's network, for the offline player (issue #81). */
    val online = MutableStateFlow(true)

    /** Mobile data or not, for the quality menu. */
    val metered = MutableStateFlow(false)
    val refresher = FeedRefresher(subscriptions, http, includeShorts = { false })
    val gecko = GeckoHost(context, adapterScript = { error("no adapter in screenshots") }, start = false)
    val player = PlayerController(
        gecko,
        history,
        settings,
        metered = metered,
        online = online,
    )

    val orbitLab = SampleChannel("UCsampleOrbitLab0000000", "Orbit Lab", 215)
    val slowKitchen = SampleChannel("UCsampleSlowKitchen0000", "Slow Kitchen", 25)
    val pixelGarden = SampleChannel("UCsamplePixelGarden0000", "Pixel Garden", 140)
    val fieldNotes = SampleChannel("UCsampleFieldNotes00000", "Field Notes", 95)
    val workshopHours = SampleChannel("UCsampleWorkshopHours00", "Workshop Hours", 35)
    val twoWheels = SampleChannel("UCsampleTwoWheelsNorth0", "Two Wheels North", 190)
    val signalNoise = SampleChannel("UCsampleSignalNoise0000", "Signal & Noise", 280)
    val nightTrain = SampleChannel("UCsampleNightTrainRadio", "Night Train Radio", 320)
    val channels = listOf(orbitLab, slowKitchen, pixelGarden, fieldNotes, workshopHours, twoWheels, signalNoise, nightTrain)

    private var count = 0
    private fun video(channel: SampleChannel, title: String, minutes: Long, hoursAgo: Double, views: Long, live: Boolean = false) =
        VideoEntity(
            id = "smpl" + (count++).toString().padStart(7, '0'),
            title = title,
            channelId = channel.id,
            channelName = channel.name,
            durationSeconds = if (live) null else minutes * 60 + (count * 17) % 60,
            publishedAt = now - (hoursAgo * 3_600_000).toLong(),
            isShort = false,
            isLive = live,
            updatedAt = now,
            liveStatus = if (live) LiveStatus.LIVE else null,
            liveStartAt = if (live) now - TimeUnit.HOURS.toMillis(3) else null,
            viewCount = views,
            liveViewers = if (live) "1.4K watching" else null,
        )

    val feed = listOf(
        video(orbitLab, "Building a backyard radio telescope from satellite dishes", 24, 2.0, 184_000),
        video(slowKitchen, "Three-day sourdough, explained without the stress", 18, 5.5, 92_400),
        video(pixelGarden, "I rewrote my game's lighting engine (and it finally looks right)", 31, 9.0, 41_800),
        video(fieldNotes, "A year of one pond: time-lapse from ice to bloom", 14, 20.0, 268_000),
        video(workshopHours, "Hand-cut dovetails for beginners: the honest version", 42, 27.0, 77_300),
        video(twoWheels, "Crossing the fjords by bike: day 6, rain and ferries", 26, 40.0, 58_900),
        video(signalNoise, "Why your cheap USB charger whines (and how to fix it)", 17, 52.0, 133_000),
        video(orbitLab, "Tracking the ISS by hand with a ten-euro antenna", 21, 75.0, 312_000),
        video(slowKitchen, "Every way to cook an egg, ranked by patience", 22, 98.0, 205_000),
        video(pixelGarden, "Making a tiny planet shader in 50 lines", 12, 130.0, 66_100),
    )
    val liveStream = video(nightTrain, "Late-night jazz radio · rainy city ambience", 0, 3.0, 0, live = true)

    /** The video the player screenshots show. */
    val playing get() = feed.first()

    /** Subscribed, but no channel refreshed yet: right after subscribing or an import. */
    fun subscribeOnly() = runBlocking {
        for (channel in channels) subscriptions.subscribe(channel.id, channel.name, avatarUrl = channel.avatarUrl)
    }

    fun fill() = runBlocking {
        for (channel in channels) {
            subscriptions.subscribe(channel.id, channel.name, avatarUrl = channel.avatarUrl)
            subscriptions.storeFeed(channel.id, feed.filter { it.channelId == channel.id })
        }
        subscriptions.storeLiveNow(nightTrain.id, listOf(liveStream))
        // Some progress: one video seen to the end, two started.
        history.markWatched(feed[3])
        history.onPlaybackStarted(feed[1])
        history.savePosition(feed[1].id, 7 * 60_000L)
        history.onPlaybackStarted(feed[6])
        history.savePosition(feed[6].id, 13 * 60_000L)

        for (query in listOf("bike touring norway", "sourdough starter", "radio telescope")) searchHistory.record(query)

        val weekend = playlists.createWith("Weekend projects", listOf(feed[4], feed[6], feed[0], feed[2]))
        playlists.createWith("Cooking", listOf(feed[1], feed[8]))
        playlists.createWith("Watch later", listOf(feed[3], feed[5], feed[7]))
        check(weekend > 0)
        playlists.save(
            SavedPlaylistEntity(
                id = "PLsampleSpaceBasics", name = "Space basics, start here", channelName = orbitLab.name,
                itemCount = 38, thumbnailUrl = "https://sample.invalid/playlist/space", savedAt = now,
            ),
        )
    }
}
