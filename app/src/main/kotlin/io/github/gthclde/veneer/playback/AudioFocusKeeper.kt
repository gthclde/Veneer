package io.github.gthclde.veneer.playback

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioAttributes
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.os.SystemClock
import androidx.core.content.ContextCompat
import io.github.gthclde.veneer.diagnostics.DebugLog
import io.github.gthclde.veneer.player.Phase
import io.github.gthclde.veneer.player.PlayerController
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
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
 *
 * A sound that only asks the others to be quieter (most notification sounds) pauses as well,
 * and playback goes on when it is over: Android would lower the volume by itself, but it does
 * not reach Gecko's sound (owner's log, 2026-12-08: the notification played over the video at
 * full volume).
 *
 * A video the user had paused before such a moment stays paused: a "play" a car or headset
 * sends when the moment is over is not followed ([OutsidePlayGuard]).
 *
 * Android only tells the app that holds the focus. If the request is refused (Android 15
 * refuses an app that is neither on screen nor running a playback service at that moment),
 * it is asked again while the video plays; before, nothing paused the video until the next
 * start. Every request and every change is in the log.
 */
class AudioFocusKeeper(context: Context, private val player: PlayerController) {
    private val appContext = context.applicationContext
    private val audio = appContext.getSystemService(AudioManager::class.java)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var held = false
    private var resumeOnGain = false
    private var retry: Job? = null
    private val outsidePlay = OutsidePlayGuard()

    /** Whether a "play" from a car, a headset or another app may start the video now. */
    fun allowsOutsidePlay(): Boolean = outsidePlay.allows(SystemClock.elapsedRealtime())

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

    // Bluetooth audio going away (a car or headphones disconnected): needs no permission,
    // unlike Bluetooth's own connection broadcasts.
    private val devices = object : AudioDeviceCallback() {
        override fun onAudioDevicesRemoved(removed: Array<out AudioDeviceInfo>) {
            if (removed.any { it.isSink && it.type in BLUETOOTH_OUTPUTS }) player.onBluetoothAudioGone()
        }
    }

    init {
        audio.registerAudioDeviceCallback(devices, null)
        ContextCompat.registerReceiver(
            appContext,
            noisy,
            IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY),
            ContextCompat.RECEIVER_NOT_EXPORTED,
        )
        scope.launch {
            player.state.map { it.phase }.distinctUntilChanged().collect { phase ->
                when (phase) {
                    Phase.Playing -> {
                        outsidePlay.reset()
                        acquire()
                    }
                    Phase.Idle, Phase.Ended, Phase.Blocked, Phase.Offline -> release()
                    // Paused (also by us, waiting to resume), loading, page shown: keep it.
                    else -> Unit
                }
            }
        }
    }

    private fun acquire() {
        if (held) return
        val result = audio.requestAudioFocus(request)
        held = result == AudioManager.AUDIOFOCUS_REQUEST_GRANTED
        resumeOnGain = false
        DebugLog.add("audio focus requested: ${if (held) "granted" else "refused ($result)"}")
        retry?.cancel()
        if (!held) {
            retry = scope.launch {
                delay(RETRY_MS)
                if (player.state.value.isPlaying) acquire()
            }
        }
    }

    private fun release() {
        retry?.cancel()
        if (!held) return
        audio.abandonAudioFocusRequest(request)
        held = false
        resumeOnGain = false
    }

    private fun onFocusChange(change: Int) {
        when (change) {
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT, AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK -> {
                // Asked again while already paused for one: still resume afterwards.
                resumeOnGain = resumeOnGain || player.state.value.isPlaying
                outsidePlay.interruptionStarted(resumeLater = resumeOnGain)
                val kind = if (change == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT) "lost for a moment" else "another sound asks for quiet"
                player.pauseForInterruption("audio focus $kind (resume later=$resumeOnGain)")
            }
            AudioManager.AUDIOFOCUS_LOSS -> {
                held = false
                resumeOnGain = false
                outsidePlay.reset()
                player.pauseForInterruption("audio focus lost")
            }
            AudioManager.AUDIOFOCUS_GAIN -> {
                DebugLog.add("audio focus back${if (resumeOnGain) ": resume" else ""}")
                outsidePlay.interruptionOver(SystemClock.elapsedRealtime())
                if (resumeOnGain) player.play()
                resumeOnGain = false
            }
        }
    }

    private companion object {
        const val RETRY_MS = 3_000L
        val BLUETOOTH_OUTPUTS = setOf(
            AudioDeviceInfo.TYPE_BLUETOOTH_A2DP,
            AudioDeviceInfo.TYPE_BLUETOOTH_SCO,
            AudioDeviceInfo.TYPE_BLE_HEADSET,
            AudioDeviceInfo.TYPE_BLE_SPEAKER,
            AudioDeviceInfo.TYPE_BLE_BROADCAST,
        )
    }
}
