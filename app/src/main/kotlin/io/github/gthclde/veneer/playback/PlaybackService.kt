package io.github.gthclde.veneer.playback

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.PowerManager
import androidx.media3.common.Player
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import io.github.gthclde.veneer.MainActivity
import io.github.gthclde.veneer.engine.PlaybackEngine
import io.github.gthclde.veneer.engine.SpikeLog

/** Hosts the MediaSession so playback survives the activity and shows system controls. */
class PlaybackService : MediaSessionService() {
    private var mediaSession: MediaSession? = null
    private var wakeLock: PowerManager.WakeLock? = null

    private val listener = object : Player.Listener {
        override fun onIsPlayingChanged(isPlaying: Boolean) {
            SpikeLog.add("service: isPlaying=$isPlaying")
            val lock = wakeLock ?: return
            if (isPlaying) lock.acquire(WAKE_LOCK_TIMEOUT_MS) else if (lock.isHeld) lock.release()
        }
    }

    override fun onCreate() {
        super.onCreate()
        val player = PlaybackEngine.get(this).player
        wakeLock = (getSystemService(Context.POWER_SERVICE) as PowerManager)
            .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "veneer:playback")
            .apply { setReferenceCounted(false) }
        val activity = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        mediaSession = MediaSession.Builder(this, player).setSessionActivity(activity).build()
        player.addListener(listener)
        SpikeLog.add("service: created")
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? = mediaSession

    override fun onDestroy() {
        PlaybackEngine.get(this).player.removeListener(listener)
        mediaSession?.release()
        mediaSession = null
        wakeLock?.takeIf { it.isHeld }?.release()
        SpikeLog.add("service: destroyed")
        super.onDestroy()
    }

    private companion object {
        const val WAKE_LOCK_TIMEOUT_MS = 6 * 60 * 60 * 1000L
    }
}
