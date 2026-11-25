package io.github.gthclde.veneer.ui

import android.app.Activity
import android.content.pm.ActivityInfo
import android.view.OrientationEventListener

/**
 * The full-screen button's orientation handling (as in NewPipe): it forces landscape or
 * portrait, and hands rotation back to the sensor as soon as the phone is physically held that
 * way. So "exit full screen" also works after the user rotated into landscape by hand, and
 * rotating back to portrait leaves a full screen that the button started.
 */
class OrientationLock(private val activity: Activity) {
    private var wanted: Int? = null

    private val listener = object : OrientationEventListener(activity) {
        override fun onOrientationChanged(degrees: Int) {
            val target = wanted ?: return
            if (degrees == ORIENTATION_UNKNOWN) return
            val heldPortrait = degrees <= TOLERANCE || degrees >= 360 - TOLERANCE || degrees in 180 - TOLERANCE..180 + TOLERANCE
            val heldLandscape = degrees in 90 - TOLERANCE..90 + TOLERANCE || degrees in 270 - TOLERANCE..270 + TOLERANCE
            val reached = if (target == ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT) heldPortrait else heldLandscape
            if (reached) release()
        }
    }

    /** Forces landscape (true) or portrait (false) until the phone is held that way. */
    fun force(landscape: Boolean) {
        val target = if (landscape) ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE else ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT
        wanted = target
        activity.requestedOrientation = target
        if (listener.canDetectOrientation()) listener.enable() else release()
    }

    fun release() {
        wanted = null
        listener.disable()
        activity.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
    }

    private companion object {
        const val TOLERANCE = 25
    }
}
