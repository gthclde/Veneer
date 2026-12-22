package io.github.gthclde.veneer.playback

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.PowerManager
import android.view.KeyEvent
import androidx.annotation.OptIn
import androidx.core.content.IntentCompat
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
            .setCallback(mediaKeys)
            .build()
        player.addListener(listener)
        (application as VeneerApp).player.followOutside = ::followOutside
        (application as VeneerApp).player.commandSender = ::sender
        DebugLog.add("service: created")
    }

    /**
     * Every play or pause from outside the app says in the log who sent it. After voice typing
     * or a call, a car or headset sends "play" even to a video the user had paused before:
     * that one is not followed ([AudioFocus.allowsOutsidePlay]). The notification and the lock screen
     * (a finger) always are.
     *
     * A media key (car, headset) reaches the app as a broadcast to itself, so its sender reads
     * as the app's own package (owner's log, 2026-12-09: the car's play came "from
     * io.github.gthclde.veneer"). The app's own buttons never come this way, so its package is
     * no sign of a finger; only the system's notification and the one Media3 draws are.
     */
    /** The package of the controller whose command is being handled: system UI, a car, a watch. */
    private fun sender(): String = mediaSession?.controllerForCurrentRequest?.packageName ?: "unknown"

    private fun followOutside(play: Boolean): Boolean {
        val session = mediaSession
        val controller = session?.controllerForCurrentRequest
        val sender = controller?.packageName ?: "unknown"
        val byFinger = sender == SYSTEM_UI || (controller != null && session.isMediaNotificationController(controller))
        if (play && !byFinger && !(application as VeneerApp).outsidePlayAllowed()) {
            DebugLog.add("system controls: play from $sender not followed (paused by hand before the interruption)")
            return false
        }
        DebugLog.add("system controls: ${if (play) "play" else "pause"} from $sender")
        return true
    }

    /**
     * Media keys (car, headset, and what the phone itself sends when voice typing ends) are in
     * the log with the device they came from. A key that would start a video the user had
     * paused before voice typing or a call is taken out here ([AudioFocus.allowsOutsidePlay]).
     *
     * This is the place for it: Media3 passes a media key on as if the notification had sent
     * it, so further down it cannot be told from a finger on the notification (owner's log,
     * 2026-12-09: "key KEYCODE_MEDIA_PLAY from Virtual", then "play from" the app itself).
     */
    private val mediaKeys = object : MediaSession.Callback {
        override fun onMediaButtonEvent(session: MediaSession, controllerInfo: MediaSession.ControllerInfo, intent: Intent): Boolean {
            val key = IntentCompat.getParcelableExtra(intent, Intent.EXTRA_KEY_EVENT, KeyEvent::class.java) ?: return false
            val down = key.action == KeyEvent.ACTION_DOWN
            val name = "${KeyEvent.keyCodeToString(key.keyCode)} from ${key.device?.name ?: "no device"}"
            val wouldPlay = key.keyCode in PLAY_KEYS && !session.player.playWhenReady
            if (wouldPlay && !(application as VeneerApp).outsidePlayAllowed()) {
                if (down) DebugLog.add("system controls: key $name not followed (paused by hand before the interruption)")
                return true
            }
            if (down) DebugLog.add("system controls: key $name")
            return false
        }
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
        (application as VeneerApp).player.let {
            it.player.removeListener(listener)
            it.followOutside = null
            it.commandSender = null
        }
        mediaSession?.release()
        mediaSession = null
        wakeLock?.takeIf { it.isHeld }?.release()
        DebugLog.add("service: destroyed")
        super.onDestroy()
    }

    private companion object {
        const val SYSTEM_UI = "com.android.systemui"
        val PLAY_KEYS = setOf(KeyEvent.KEYCODE_MEDIA_PLAY, KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE, KeyEvent.KEYCODE_HEADSETHOOK)
        const val WAKE_LOCK_TIMEOUT_MS = 6 * 60 * 60 * 1000L
    }
}
