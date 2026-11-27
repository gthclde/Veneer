package io.github.gthclde.veneer.data.db

import androidx.room3.AutoMigration
import androidx.room3.ConstructedBy
import androidx.room3.Database
import androidx.room3.RoomDatabase
import androidx.room3.RoomDatabaseConstructor

@Database(
    entities = [
        VideoEntity::class,
        SubscriptionEntity::class,
        FeedEntryEntity::class,
        HistoryEntity::class,
        PlaybackPositionEntity::class,
        PlaylistEntity::class,
        PlaylistItemEntity::class,
        SavedPlaylistEntity::class,
        SearchEntity::class,
        FeedHiddenEntity::class,
    ],
    // 2: watch_history.finished_at, feed_hidden (watched / not interested, issue #15).
    version = 2,
    exportSchema = true,
    autoMigrations = [AutoMigration(from = 1, to = 2)],
)
@ConstructedBy(VeneerDatabaseConstructor::class)
abstract class VeneerDatabase : RoomDatabase() {
    abstract fun videos(): VideoDao
    abstract fun subscriptions(): SubscriptionDao
    abstract fun feed(): FeedDao
    abstract fun history(): HistoryDao
    abstract fun positions(): PositionDao
    abstract fun playlists(): PlaylistDao
    abstract fun savedPlaylists(): SavedPlaylistDao
    abstract fun searches(): SearchDao
    abstract fun hidden(): FeedHiddenDao

    companion object {
        const val FILE_NAME = "veneer.db"
    }
}

/** Implemented by Room's code generator for each target. */
expect object VeneerDatabaseConstructor : RoomDatabaseConstructor<VeneerDatabase> {
    override fun initialize(): VeneerDatabase
}
