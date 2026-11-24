package io.github.gthclde.veneer

import android.app.Application
import io.github.gthclde.veneer.engine.PlaybackEngine

class VeneerApp : Application() {
    /** Created on first use, and only in the main process (Gecko's child processes never ask). */
    val engine: PlaybackEngine by lazy { PlaybackEngine(this) }
}
