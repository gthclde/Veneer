package io.github.gthclde.veneer.playback

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import androidx.core.content.ContextCompat
import io.github.gthclde.veneer.diagnostics.DebugLog
import io.github.gthclde.veneer.player.Phase
import io.github.gthclde.veneer.player.PlayerController
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/**
 * Gecko plays the sound but does not take part in Android's audio focus, so the app does it:
 * - another app takes focus for a moment (voice typing, a call, navigation): pause, and resume
 *   when it is given back;
 * - another app takes it for good (music player): pause;
 * - headphones are unplugged ("becoming noisy"): pause.
 * Each of these goes on a little earlier when playback goes on again (issue #21).
 */
class AudioFocusKeeper(context: Context, private val player: PlayerController) {
    private val appContext = context.applicationContext
    private val audio = appContext.getSystemService(AudioManager::class.java)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var held = false
    private var resumeOnGain = false

    private val request = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
        .setAudioAttributes(
            AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_MEDIA)
                .setContentType(AudioAttributes.CONTENT_TYPE_MOVIE)
                .build(),
        )
        .setOnAudioFocusChangeListener(::onFocusChange)
        .build()

    private val noisy = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (intent.action == AudioManager.ACTION_AUDIO_BECOMING_NOISY && player.state.value.isPlaying) {
                player.pauseForInterruption("audio becoming noisy")
            }
        }
    }

    init {
        ContextCompat.registerReceiver(
            appContext,
            noisy,
            IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY),
            ContextCompat.RECEIVER_NOT_EXPORTED,
        )
        scope.launch {
            player.state.map { it.phase }.distinctUntilChanged().collect { phase ->
                when (phase) {
                    Phase.Playing -> acquire()
                    Phase.Idle, Phase.Ended, Phase.Blocked, Phase.Offline -> release()
                    // Paused (also by us, waiting to resume), loading, page shown: keep it.
                    else -> Unit
                }
            }
        }
    }

    private fun acquire() {
        if (held) return
        held = audio.requestAudioFocus(request) == AudioManager.AUDIOFOCUS_REQUEST_GRANTED
        resumeOnGain = false
    }

    private fun release() {
        if (!held) return
        audio.abandonAudioFocusRequest(request)
        held = false
        resumeOnGain = false
    }

    private fun onFocusChange(change: Int) {
        when (change) {
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT -> {
                resumeOnGain = player.state.value.isPlaying
                player.pauseForInterruption("audio focus lost for a moment (resume later=$resumeOnGain)")
            }
            AudioManager.AUDIOFOCUS_LOSS -> {
                held = false
                resumeOnGain = false
                player.pauseForInterruption("audio focus lost")
            }
            AudioManager.AUDIOFOCUS_GAIN -> {
                if (resumeOnGain) {
                    DebugLog.add("audio focus back: resume")
                    player.play()
                }
                resumeOnGain = false
            }
            // AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK: Android lowers the volume by itself.
        }
    }
}
