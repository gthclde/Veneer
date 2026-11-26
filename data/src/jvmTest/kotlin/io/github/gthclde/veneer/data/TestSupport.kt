package io.github.gthclde.veneer.data

import androidx.room3.Room
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import io.github.gthclde.veneer.data.db.VeneerDatabase
import io.github.gthclde.veneer.data.db.VeneerDatabaseConstructor
import io.github.gthclde.veneer.data.db.VideoEntity
import io.github.gthclde.veneer.data.repo.PrivacySettings
import io.github.gthclde.veneer.data.repo.WallClock

fun inMemoryDatabase(): VeneerDatabase =
    Room.inMemoryDatabaseBuilder { VeneerDatabaseConstructor.initialize() }
        .setDriver(BundledSQLiteDriver())
        .build()

class FakeClock(var now: Long = 1_000_000L) : WallClock {
    override fun nowMillis() = now
    fun advance(ms: Long) { now += ms }
}

class FakeSettings(
    override var watchHistoryEnabled: Boolean = true,
    override var resumePlaybackEnabled: Boolean = true,
    override var searchHistoryEnabled: Boolean = true,
    override var incognito: Boolean = false,
) : PrivacySettings

fun video(
    id: String,
    channelId: String = "UC_channel",
    publishedAt: Long? = null,
    durationSeconds: Long? = null,
    title: String = "Video $id",
    isShort: Boolean? = null,
) = VideoEntity(
    id = id,
    title = title,
    channelId = channelId,
    channelName = "Channel $channelId",
    durationSeconds = durationSeconds,
    publishedAt = publishedAt,
    isShort = isShort,
    updatedAt = 0,
)
