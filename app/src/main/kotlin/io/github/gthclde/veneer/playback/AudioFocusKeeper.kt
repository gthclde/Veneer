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
 * A video still loading at such a moment waits: it is paused as it starts and plays when the
 * moment is over (owner's decision, 2026-12-22).
 *
 * A video the user had paused before such a moment stays paused: a "play" a car or headset
 * sends when the moment is over is not followed ([AudioFocus.allowsOutsidePlay]).
 *
 * Android only tells the app that holds the focus. If the request is refused (Android 15
 * refuses an app that is neither on screen nor running a playback service at that moment),
 * it is asked again while the video plays; before, nothing paused the video until the next
 * start. Every request and every change is in the log.
 *
 * What follows from what is decided in [AudioFocus]; this class talks to Android and the player.
 */
class AudioFocusKeeper(context: Context, private val player: PlayerController) {
    private val appContext = context.applicationContext
    private val audio = appContext.getSystemService(AudioManager::class.java)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var focus = AudioFocus()
    private var retry: Job? = null

    /** Whether a "play" from a car, a headset or another app may start the video now. */
    fun allowsOutsidePlay(): Boolean = focus.allowsOutsidePlay(SystemClock.elapsedRealtime())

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
            // Another video while one still loads is a new load, too.
            player.state.map { it.phase to it.queue.current?.uid.takeIf { _ -> it.phase == Phase.Loading } }.distinctUntilChanged().collect { (phase, _) ->
                when (phase) {
                    Phase.Loading -> on(AudioFocus.Event.Loading)
                    Phase.Playing -> on(AudioFocus.Event.Playing, "still away as the video starts")
                    Phase.Idle, Phase.Ended, Phase.Blocked, Phase.Offline -> {
                        retry?.cancel()
                        on(AudioFocus.Event.Stopped)
                    }
                    // Paused (also by us, waiting to resume), page shown: keep it.
                    else -> Unit
                }
            }
        }
    }

    private fun on(event: AudioFocus.Event, why: String = "") {
        val (next, effect) = focus.on(event)
        focus = next
        when (effect) {
            AudioFocus.Effect.Request -> request()
            AudioFocus.Effect.RetryLater -> retry = scope.launch {
                delay(RETRY_MS)
                on(AudioFocus.Event.RetryDue(playing = player.state.value.isPlaying))
            }
            AudioFocus.Effect.Abandon -> audio.abandonAudioFocusRequest(request)
            AudioFocus.Effect.Pause -> {
                val resume = (next.hold as? AudioFocus.Hold.Interrupted)?.let { " (resume later=${it.resumeLater})" }.orEmpty()
                player.pauseForInterruption("audio focus $why$resume")
            }
            AudioFocus.Effect.Resume -> player.play()
            null -> Unit
        }
    }

    private fun request() {
        retry?.cancel()
        val result = audio.requestAudioFocus(request)
        val granted = result == AudioManager.AUDIOFOCUS_REQUEST_GRANTED
        DebugLog.add("audio focus requested: ${if (granted) "granted" else "refused ($result)"}")
        on(AudioFocus.Event.Answered(granted))
    }

    private fun onFocusChange(change: Int) {
        when (change) {
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT -> lostForMoment("lost for a moment")
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK -> lostForMoment("another sound asks for quiet")
            AudioManager.AUDIOFOCUS_LOSS -> on(AudioFocus.Event.LostForGood, "lost")
            AudioManager.AUDIOFOCUS_GAIN -> {
                val resumes = focus.hold == AudioFocus.Hold.Interrupted(resumeLater = true)
                DebugLog.add("audio focus back${if (resumes) ": resume" else ""}")
                on(AudioFocus.Event.Back(SystemClock.elapsedRealtime()))
            }
        }
    }

    private fun lostForMoment(why: String) {
        val state = player.state.value
        on(AudioFocus.Event.LostForMoment(playing = state.isPlaying, loading = state.phase == Phase.Loading), why)
        if (focus.hold == AudioFocus.Hold.Waiting) DebugLog.add("audio focus $why: the loading video waits")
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
