package io.github.gthclde.veneer.data

import android.content.Context
import androidx.room3.Room
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import io.github.gthclde.veneer.data.db.VeneerDatabase
import kotlinx.coroutines.Dispatchers

/** Opens the app's database file. The bundled driver gives the same SQLite as the JVM tests. */
fun openVeneerDatabase(context: Context): VeneerDatabase =
    Room.databaseBuilder(
        context.applicationContext,
        context.getDatabasePath(VeneerDatabase.FILE_NAME).absolutePath,
    ) { io.github.gthclde.veneer.data.db.VeneerDatabaseConstructor.initialize() }
        .setDriver(BundledSQLiteDriver())
        .setQueryCoroutineContext(Dispatchers.IO)
        .build()
