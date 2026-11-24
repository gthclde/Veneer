package io.github.gthclde.veneer

import android.app.Application
import io.github.gthclde.veneer.engine.CrashForensics
import io.github.gthclde.veneer.engine.PlaybackEngine
import io.github.gthclde.veneer.engine.SpikeLog
import io.github.gthclde.veneer.data.db.VeneerDatabase
import io.github.gthclde.veneer.data.openVeneerDatabase
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

class VeneerApp : Application() {
    /** Created on first use, and only in the main process (Gecko's child processes never ask). */
    val engine: PlaybackEngine by lazy { PlaybackEngine(this) }

    val database: VeneerDatabase by lazy { openVeneerDatabase(this) }

    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    override fun onCreate() {
        super.onCreate()
        // Gecko's child processes run this class too; only the main process keeps the log.
        if (getProcessName() != packageName) return
        SpikeLog.init(this)
        CrashForensics.install(this)
        // Proves on the device that Room's generated Android code opens the database.
        appScope.launch {
            val result = runCatching {
                val subscriptions = database.subscriptions().getAll().size
                val playlists = database.playlists().observeSummaries().first().size
                "database ok: $subscriptions subscriptions, $playlists playlists"
            }
            SpikeLog.add(result.getOrElse { "database FAILED: $it" })
        }
    }
}
