package io.github.gthclde.veneer.playback

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.PowerManager
import androidx.annotation.OptIn
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.CommandButton
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import io.github.gthclde.veneer.MainActivity
import io.github.gthclde.veneer.R
import io.github.gthclde.veneer.VeneerApp
import io.github.gthclde.veneer.diagnostics.DebugLog

/** Hosts the MediaSession so playback survives the activity and shows system controls. */
@OptIn(UnstableApi::class)
class PlaybackService : MediaSessionService() {
    private var mediaSession: MediaSession? = null
    private var wakeLock: PowerManager.WakeLock? = null

    private val listener = object : Player.Listener {
        override fun onIsPlayingChanged(isPlaying: Boolean) {
            DebugLog.add("service: isPlaying=$isPlaying")
            val lock = wakeLock ?: return
            if (isPlaying) lock.acquire(WAKE_LOCK_TIMEOUT_MS) else if (lock.isHeld) lock.release()
        }

        override fun onShuffleModeEnabledChanged(shuffleModeEnabled: Boolean) = showModeButtons()

        override fun onRepeatModeChanged(repeatMode: Int) = showModeButtons()
    }

    override fun onCreate() {
        super.onCreate()
        val player = (application as VeneerApp).player.player
        wakeLock = (getSystemService(Context.POWER_SERVICE) as PowerManager)
            .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "veneer:playback")
            .apply { setReferenceCounted(false) }
        val activity = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        mediaSession = MediaSession.Builder(this, player)
            .setSessionActivity(activity)
            .setMediaButtonPreferences(modeButtons(player))
            .build()
        player.addListener(listener)
        DebugLog.add("service: created")
    }

    private fun showModeButtons() {
        val session = mediaSession ?: return
        session.setMediaButtonPreferences(modeButtons(session.player))
    }

    /**
     * Shuffle and repeat in the notification and on the lock screen (issue #77), next to the
     * usual previous / play / next. Each shows the current mode and sets the next one.
     */
    private fun modeButtons(player: Player): List<CommandButton> {
        val shuffle = player.shuffleModeEnabled
        val shuffleButton = CommandButton.Builder(if (shuffle) CommandButton.ICON_SHUFFLE_ON else CommandButton.ICON_SHUFFLE_OFF)
            .setPlayerCommand(Player.COMMAND_SET_SHUFFLE_MODE, !shuffle)
            .setDisplayName(getString(if (shuffle) R.string.queue_shuffle_on else R.string.queue_shuffle_off))
            .setSlots(CommandButton.SLOT_OVERFLOW)
            .build()
        val (icon, label, next) = when (player.repeatMode) {
            Player.REPEAT_MODE_ALL -> Triple(CommandButton.ICON_REPEAT_ALL, R.string.queue_repeat_all, Player.REPEAT_MODE_ONE)
            Player.REPEAT_MODE_ONE -> Triple(CommandButton.ICON_REPEAT_ONE, R.string.queue_repeat_one, Player.REPEAT_MODE_OFF)
            else -> Triple(CommandButton.ICON_REPEAT_OFF, R.string.queue_repeat_off, Player.REPEAT_MODE_ALL)
        }
        val repeatButton = CommandButton.Builder(icon)
            .setPlayerCommand(Player.COMMAND_SET_REPEAT_MODE, next)
            .setDisplayName(getString(label))
            .setSlots(CommandButton.SLOT_OVERFLOW)
            .build()
        return listOf(shuffleButton, repeatButton)
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? = mediaSession

    override fun onDestroy() {
        (application as VeneerApp).player.player.removeListener(listener)
        mediaSession?.release()
        mediaSession = null
        wakeLock?.takeIf { it.isHeld }?.release()
        DebugLog.add("service: destroyed")
        super.onDestroy()
    }

    private companion object {
        const val WAKE_LOCK_TIMEOUT_MS = 6 * 60 * 60 * 1000L
    }
}
