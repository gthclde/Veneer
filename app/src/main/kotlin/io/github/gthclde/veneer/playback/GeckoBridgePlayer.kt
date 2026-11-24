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

/** What the Gecko player is doing right now, as far as the app knows. */
data class PlayerSnapshot(
    val mediaId: String? = null,
    val title: String = "",
    val artist: String = "",
    val playing: Boolean = false,
    val positionMs: Long = 0,
    val durationMs: Long = C.TIME_UNSET,
    val rate: Float = 1f,
)

/** Commands the system (notification, lock screen, headset) sends back to the Gecko player. */
interface PlayerCommands {
    fun play()
    fun pause()
    fun seekTo(positionMs: Long)
    fun setRate(rate: Float)
    fun stop()
}

/**
 * A Media3 [Player] that plays nothing itself: it mirrors the state of YouTube's player
 * inside GeckoView and forwards commands to it. A MediaSession built on it gives the
 * notification, lock-screen and headset controls.
 */
@OptIn(UnstableApi::class)
class GeckoBridgePlayer(looper: Looper, private val commands: PlayerCommands) : SimpleBasePlayer(looper) {
    private var snapshot = PlayerSnapshot()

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
        val mediaId = s.mediaId ?: return builder.setPlaybackState(Player.STATE_IDLE).build()
        val metadata = MediaMetadata.Builder().setTitle(s.title).setArtist(s.artist).build()
        val item = MediaItemData.Builder(mediaId)
            .setMediaItem(MediaItem.Builder().setMediaId(mediaId).setMediaMetadata(metadata).build())
            .setMediaMetadata(metadata)
            .setIsSeekable(true)
            .setDurationUs(if (s.durationMs == C.TIME_UNSET) C.TIME_UNSET else s.durationMs * 1000)
            .build()
        return builder
            .setPlaylist(listOf(item))
            .setPlaybackState(Player.STATE_READY)
            .setContentPositionMs(
                if (s.playing) PositionSupplier.getExtrapolating(s.positionMs, s.rate)
                else PositionSupplier.getConstant(s.positionMs),
            )
            .build()
    }

    override fun handleSetPlayWhenReady(playWhenReady: Boolean): ListenableFuture<*> {
        if (playWhenReady) commands.play() else commands.pause()
        snapshot = snapshot.copy(playing = playWhenReady)
        return Futures.immediateVoidFuture()
    }

    override fun handleSeek(mediaItemIndex: Int, positionMs: Long, seekCommand: Int): ListenableFuture<*> {
        if (positionMs != C.TIME_UNSET) {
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

    override fun handleStop(): ListenableFuture<*> {
        commands.stop()
        snapshot = PlayerSnapshot()
        return Futures.immediateVoidFuture()
    }

    override fun handleRelease(): ListenableFuture<*> = Futures.immediateVoidFuture()

    private companion object {
        const val SEEK_STEP_MS = 10_000L
        val COMMANDS: Player.Commands = Player.Commands.Builder().addAll(
            Player.COMMAND_PLAY_PAUSE,
            Player.COMMAND_STOP,
            Player.COMMAND_SEEK_IN_CURRENT_MEDIA_ITEM,
            Player.COMMAND_SEEK_BACK,
            Player.COMMAND_SEEK_FORWARD,
            Player.COMMAND_SET_SPEED_AND_PITCH,
            Player.COMMAND_GET_CURRENT_MEDIA_ITEM,
            Player.COMMAND_GET_METADATA,
            Player.COMMAND_GET_TIMELINE,
        ).build()
    }
}
