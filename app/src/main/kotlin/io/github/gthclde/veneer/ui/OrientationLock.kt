package io.github.gthclde.veneer.ui

import android.app.Activity
import android.content.pm.ActivityInfo
import android.os.SystemClock
import android.provider.Settings
import android.view.OrientationEventListener

/**
 * The full-screen button's orientation handling (as in NewPipe): it forces landscape or
 * portrait, and hands rotation back to the sensor as soon as the phone is physically held that
 * way. So "exit full screen" also works after the user rotated into landscape by hand, and
 * rotating back to portrait leaves a full screen that the button started.
 *
 * The phone must be held that way for a moment first: Android's own rotation detection lags
 * behind this listener, and releasing too early made the screen flip back for an instant.
 * With auto-rotate switched off the lock is never released by holding the phone, only by the
 * button, or the forced landscape would end as soon as the phone is turned.
 */
class OrientationLock(private val activity: Activity) {
    private var wanted: Int? = null
    private var heldSince = 0L

    private val listener = object : OrientationEventListener(activity) {
        override fun onOrientationChanged(degrees: Int) {
            val target = wanted ?: return
            if (degrees == ORIENTATION_UNKNOWN) return
            val heldPortrait = degrees <= TOLERANCE || degrees >= 360 - TOLERANCE || degrees in 180 - TOLERANCE..180 + TOLERANCE
            val heldLandscape = degrees in 90 - TOLERANCE..90 + TOLERANCE || degrees in 270 - TOLERANCE..270 + TOLERANCE
            val reached = if (target == ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT) heldPortrait else heldLandscape
            val now = SystemClock.elapsedRealtime()
            when {
                !reached -> heldSince = 0L
                heldSince == 0L -> heldSince = now
                now - heldSince >= SETTLE_MS -> release()
            }
        }
    }

    /** Forces landscape (true) or portrait (false) until the phone is held that way. */
    fun force(landscape: Boolean) {
        val target = if (landscape) ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE else ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT
        wanted = target
        heldSince = 0L
        activity.requestedOrientation = target
        when {
            // Auto-rotate off: keep the forced orientation until the button is used again.
            !autoRotateEnabled() -> listener.disable()
            listener.canDetectOrientation() -> listener.enable()
            else -> release()
        }
    }

    private fun autoRotateEnabled(): Boolean =
        Settings.System.getInt(activity.contentResolver, Settings.System.ACCELEROMETER_ROTATION, 0) == 1

    fun release() {
        wanted = null
        heldSince = 0L
        listener.disable()
        activity.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
    }

    private companion object {
        const val TOLERANCE = 25
        const val SETTLE_MS = 1_000L
    }
}
