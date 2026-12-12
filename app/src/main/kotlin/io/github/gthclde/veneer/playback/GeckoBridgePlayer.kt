package io.github.gthclde.veneer.playback

import android.os.Looper
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.SimpleBasePlayer
import androidx.media3.common.util.UnstableApi
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import io.github.gthclde.veneer.diagnostics.DebugLog
import io.github.gthclde.veneer.player.QueueItem

/** What the Gecko player is doing right now, as far as the app knows. */
data class PlayerSnapshot(
    val items: List<QueueItem> = emptyList(),
    val currentIndex: Int = -1,
    val title: String? = null,
    val artist: String? = null,
    val playing: Boolean = false,
    /** Something is loaded and controllable (shows the notification). */
    val active: Boolean = false,
    val positionMs: Long = 0,
    val durationMs: Long? = null,
    val rate: Float = 1f,
    val shuffle: Boolean = false,
    /** A Player.REPEAT_MODE_ value. */
    val repeat: Int = Player.REPEAT_MODE_OFF,
)

/** Commands the system (notification, lock screen, headset) sends back to the app. */
interface PlayerCommands {
    fun play()
    fun pause()
    fun seekTo(positionMs: Long)
    fun setRate(rate: Float)
    fun skipToIndex(index: Int)
    fun stopPlayback()
    fun setShuffleMode(on: Boolean)

    /** A Player.REPEAT_MODE_ value. */
    fun setRepeatMode(mode: Int)
}

/**
 * A Media3 [Player] that plays nothing itself: it mirrors the app's queue and YouTube's player
 * in GeckoView and forwards commands to them. A MediaSession built on it gives the
 * notification, lock-screen and headset controls, including next and previous.
 */
@OptIn(UnstableApi::class)
class GeckoBridgePlayer(looper: Looper, private val commands: PlayerCommands) : SimpleBasePlayer(looper) {
    private var snapshot = PlayerSnapshot()

    /** Asked for every play (true) or pause from the system's side; false: do not follow it. */
    var followOutside: ((play: Boolean) -> Boolean)? = null

    /** Who sent the command being handled (the controller's package), for the log. */
    var sender: (() -> String)? = null

    fun update(newSnapshot: PlayerSnapshot) {
        if (newSnapshot == snapshot) return
        snapshot = newSnapshot
        invalidateState()
    }

    override fun getState(): State {
        val s = snapshot
        val builder = State.Builder()
            .setAvailableCommands(COMMANDS)
            .setPlayWhenReady(s.playing, Player.PLAY_WHEN_READY_CHANGE_REASON_USER_REQUEST)
            .setPlaybackParameters(PlaybackParameters(s.rate))
            .setSeekBackIncrementMs(SEEK_STEP_MS)
            .setSeekForwardIncrementMs(SEEK_STEP_MS)
            // The playlist below is already in playing order, so Media3's own shuffle order
            // (none: SimpleBasePlayer's timeline ignores the flag) changes nothing.
            .setShuffleModeEnabled(s.shuffle)
            .setRepeatMode(s.repeat)
        if (!s.active || s.currentIndex !in s.items.indices) {
            return builder.setPlaybackState(Player.STATE_IDLE).build()
        }
        val playlist = s.items.mapIndexed { index, item ->
            val current = index == s.currentIndex
            val metadata = MediaMetadata.Builder()
                .setTitle(if (current) s.title ?: item.title else item.title)
                .setArtist(if (current) s.artist ?: item.channelName else item.channelName)
                .build()
            val durationMs = if (current) s.durationMs else item.durationSeconds?.times(1000)
            MediaItemData.Builder(item.uid)
                .setMediaItem(MediaItem.Builder().setMediaId(item.videoId).setMediaMetadata(metadata).build())
                .setMediaMetadata(metadata)
                .setIsSeekable(true)
                .setDurationUs(durationMs?.times(1000) ?: C.TIME_UNSET)
                .build()
        }
        return builder
            .setPlaylist(playlist)
            .setCurrentMediaItemIndex(s.currentIndex)
            .setPlaybackState(Player.STATE_READY)
            .setContentPositionMs(
                if (s.playing) PositionSupplier.getExtrapolating(s.positionMs, s.rate)
                else PositionSupplier.getConstant(s.positionMs),
            )
            .build()
    }

    override fun handleSetPlayWhenReady(playWhenReady: Boolean): ListenableFuture<*> {
        // From the system's side (notification, lock screen, headset, car). The service knows
        // the sender: it writes the log line and can turn a play nobody pressed away.
        val follow = followOutside
        if (follow == null) {
            DebugLog.add("system controls: ${if (playWhenReady) "play" else "pause"}")
        } else if (!follow(playWhenReady)) {
            return Futures.immediateVoidFuture()
        }
        if (playWhenReady) commands.play() else commands.pause()
        snapshot = snapshot.copy(playing = playWhenReady)
        return Futures.immediateVoidFuture()
    }

    override fun handleSeek(mediaItemIndex: Int, positionMs: Long, seekCommand: Int): ListenableFuture<*> {
        if (mediaItemIndex != C.INDEX_UNSET && mediaItemIndex != snapshot.currentIndex) {
            commands.skipToIndex(mediaItemIndex)
        } else if (positionMs != C.TIME_UNSET) {
            commands.seekTo(positionMs)
            snapshot = snapshot.copy(positionMs = positionMs)
        }
        return Futures.immediateVoidFuture()
    }

    override fun handleSetPlaybackParameters(playbackParameters: PlaybackParameters): ListenableFuture<*> {
        commands.setRate(playbackParameters.speed)
        snapshot = snapshot.copy(rate = playbackParameters.speed)
        return Futures.immediateVoidFuture()
    }

    override fun handleSetShuffleModeEnabled(shuffleModeEnabled: Boolean): ListenableFuture<*> {
        DebugLog.add("system controls: shuffle ${if (shuffleModeEnabled) "on" else "off"} from ${sender?.invoke() ?: "unknown"}")
        commands.setShuffleMode(shuffleModeEnabled)
        snapshot = snapshot.copy(shuffle = shuffleModeEnabled)
        return Futures.immediateVoidFuture()
    }

    override fun handleSetRepeatMode(repeatMode: Int): ListenableFuture<*> {
        DebugLog.add("system controls: repeat mode $repeatMode from ${sender?.invoke() ?: "unknown"}")
        commands.setRepeatMode(repeatMode)
        snapshot = snapshot.copy(repeat = repeatMode)
        return Futures.immediateVoidFuture()
    }

    override fun handleStop(): ListenableFuture<*> {
        commands.stopPlayback()
        return Futures.immediateVoidFuture()
    }

    override fun handleRelease(): ListenableFuture<*> = Futures.immediateVoidFuture()

    private companion object {
        const val SEEK_STEP_MS = 10_000L
        val COMMANDS: Player.Commands = Player.Commands.Builder().addAll(
            Player.COMMAND_PLAY_PAUSE,
            Player.COMMAND_STOP,
            Player.COMMAND_SEEK_IN_CURRENT_MEDIA_ITEM,
            Player.COMMAND_SEEK_TO_DEFAULT_POSITION,
            Player.COMMAND_SEEK_BACK,
            Player.COMMAND_SEEK_FORWARD,
            Player.COMMAND_SEEK_TO_NEXT_MEDIA_ITEM,
            Player.COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM,
            Player.COMMAND_SEEK_TO_NEXT,
            Player.COMMAND_SEEK_TO_PREVIOUS,
            Player.COMMAND_SEEK_TO_MEDIA_ITEM,
            Player.COMMAND_SET_SPEED_AND_PITCH,
            Player.COMMAND_SET_SHUFFLE_MODE,
            Player.COMMAND_SET_REPEAT_MODE,
            Player.COMMAND_GET_CURRENT_MEDIA_ITEM,
            Player.COMMAND_GET_METADATA,
            Player.COMMAND_GET_TIMELINE,
        ).build()
    }
}
