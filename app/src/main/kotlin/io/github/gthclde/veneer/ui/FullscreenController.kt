package io.github.gthclde.veneer.ui

import android.app.Activity
import android.content.pm.ActivityInfo
import android.content.res.Configuration
import android.os.SystemClock
import android.provider.Settings
import android.view.OrientationEventListener
import android.view.Surface
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat

/**
 * Feeds the [ScreenMode] state machine (sensor, button, player, auto-rotate setting) and applies
 * its result: the requested orientation and the system bars. All decisions live in the machine.
 */
class FullscreenController(private val activity: Activity) {
    var mode by mutableStateOf(
        ScreenMode(
            hold = when {
                activity.resources.configuration.orientation != Configuration.ORIENTATION_LANDSCAPE -> Hold.Portrait
                activity.display.rotation == Surface.ROTATION_270 -> Hold.SidewaysRight
                else -> Hold.SidewaysLeft
            },
            autoRotate = autoRotateEnabled(),
        ),
    )
        private set

    private var candidate: Hold? = null
    private var candidateSince = 0L

    private val listener = object : OrientationEventListener(activity) {
        override fun onOrientationChanged(degrees: Int) {
            // Lying flat gives no reading (-1); anything else says the phone is in someone's hand.
            if (degrees >= 0) dispatch(ScreenMode.Event.PhoneFelt)
            val hold = Hold.fromDegrees(degrees) ?: return
            val now = SystemClock.elapsedRealtime()
            if (hold != candidate) {
                candidate = hold
                candidateSince = now
                return
            }
            // Held steadily for a moment: not a wobble while the phone is being turned.
            if (hold != mode.hold && now - candidateSince >= STEADY_MS) dispatch(ScreenMode.Event.PhoneHeld(hold))
        }
    }

    fun dispatch(event: ScreenMode.Event) {
        val next = mode.reduce(event)
        if (next == mode) return
        val fullscreenChanged = next.fullscreen != mode.fullscreen
        mode = next
        apply(fullscreenChanged)
    }

    fun onStart() {
        dispatch(ScreenMode.Event.AutoRotateChanged(autoRotateEnabled()))
        if (listener.canDetectOrientation()) listener.enable()
        apply(fullscreenChanged = true)
    }

    fun onStop() {
        listener.disable()
    }

    private fun apply(fullscreenChanged: Boolean) {
        activity.requestedOrientation = when (mode.orientation) {
            ScreenOrientation.FollowSystem -> ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
            ScreenOrientation.Portrait -> ActivityInfo.SCREEN_ORIENTATION_USER_PORTRAIT
            ScreenOrientation.Landscape -> ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
            ScreenOrientation.LandscapeLeft -> ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE
            ScreenOrientation.LandscapeRight -> ActivityInfo.SCREEN_ORIENTATION_REVERSE_LANDSCAPE
        }
        if (!fullscreenChanged) return
        val bars = WindowCompat.getInsetsController(activity.window, activity.window.decorView)
        if (mode.fullscreen) {
            bars.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            bars.hide(WindowInsetsCompat.Type.systemBars())
        } else {
            bars.show(WindowInsetsCompat.Type.systemBars())
        }
    }

    private fun autoRotateEnabled(): Boolean =
        Settings.System.getInt(activity.contentResolver, Settings.System.ACCELEROMETER_ROTATION, 0) == 1

    private companion object {
        const val STEADY_MS = 300L
    }
}
