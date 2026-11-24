package io.github.gthclde.veneer

import android.app.Application
import io.github.gthclde.veneer.engine.CrashForensics
import io.github.gthclde.veneer.engine.PlaybackEngine
import io.github.gthclde.veneer.engine.SpikeLog

class VeneerApp : Application() {
    /** Created on first use, and only in the main process (Gecko's child processes never ask). */
    val engine: PlaybackEngine by lazy { PlaybackEngine(this) }

    override fun onCreate() {
        super.onCreate()
        // Gecko's child processes run this class too; only the main process keeps the log.
        if (getProcessName() != packageName) return
        SpikeLog.init(this)
        CrashForensics.install(this)
    }
}
