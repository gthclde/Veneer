package io.github.gthclde.veneer.diagnostics

import android.app.Activity
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioManager
import android.os.BatteryManager
import android.os.PowerManager
import android.os.SystemClock
import android.provider.Settings
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import kotlinx.coroutines.delay

/**
 * Logs what could hold the screen on when it should have turned off (owner's reports,
 * 2026-12-13 and 2026-12-22: the screen stayed on after a video, with Veneer's own flag
 * already cleared). Only writes to the local log; changes nothing about the screen.
 */
class ScreenWatch(private val activity: Activity) {
    private var lastTouch = 0L

    fun onTouch() {
        lastTouch = SystemClock.elapsedRealtime()
    }

    /** Runs while the app is in front and nothing plays. One line per wait without a touch. */
    suspend fun watch() {
        val start = SystemClock.elapsedRealtime()
        while (true) {
            val since = maxOf(start, lastTouch)
            while (true) {
                val left = overdueIn(SystemClock.elapsedRealtime(), maxOf(start, lastTouch), screenTimeout())
                if (left <= 0) break
                delay(left)
            }
            val quiet = SystemClock.elapsedRealtime() - maxOf(start, lastTouch)
            DebugLog.add("screen still on ${quiet / 1000} s after the last touch or stop: ${holders()}")
            while (lastTouch <= since) delay(RECHECK_MS)
        }
    }

    private fun screenTimeout(): Long =
        Settings.System.getInt(activity.contentResolver, Settings.System.SCREEN_OFF_TIMEOUT, DEFAULT_TIMEOUT_MS).toLong()

    /** Everything an app can see that keeps a screen on. Other apps' locks are not visible. */
    fun holders(): String {
        val resolver = activity.contentResolver
        val decor = activity.window.decorView
        val windowFlag = ((decor.layoutParams as? WindowManager.LayoutParams)?.flags ?: 0) and WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON != 0
        val plugged = activity.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))?.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) ?: 0
        val attention = runCatching { Settings.Secure.getInt(resolver, "adaptive_sleep", 0).toString() }.getOrDefault("unreadable")
        return listOf(
            "timeout=${screenTimeout() / 1000}s",
            "interactive=${activity.getSystemService(PowerManager::class.java).isInteractive}",
            "views=${keepingViews(decor)}",
            "windowFlag=$windowFlag",
            "gecko=${geckoLocks()}",
            "plugged=$plugged",
            "stayOnWhilePlugged=${Settings.Global.getInt(resolver, Settings.Global.STAY_ON_WHILE_PLUGGED_IN, 0)}",
            "screenAttention=$attention",
            "audioMode=${activity.getSystemService(AudioManager::class.java).mode}",
        ).joinToString(", ")
    }

    private fun keepingViews(view: View): List<String> =
        (if (view.keepScreenOn) listOf(view.javaClass.simpleName) else emptyList()) +
            ((view as? ViewGroup)?.let { group -> (0 until group.childCount).flatMap { keepingViews(group.getChildAt(it)) } } ?: emptyList())

    companion object {
        private const val DEFAULT_TIMEOUT_MS = 30_000
        private const val RECHECK_MS = 5_000L

        /** Time for Android to dim and turn off by itself. */
        private const val GRACE_MS = 15_000L

        /** How long until the screen is overdue; 0 or less: it should be off by now. */
        fun overdueIn(now: Long, quietSince: Long, timeout: Long): Long = quietSince + timeout + GRACE_MS - now

        /** The names of Gecko's wake locks; it has no public way to ask (proguard-rules.pro keeps the field). */
        private fun geckoLocks(): String = runCatching {
            val field = Class.forName("org.mozilla.gecko.GeckoAppShell").getDeclaredField("sWakeLocks")
            field.isAccessible = true
            field.get(null)?.toString() ?: "none"
        }.getOrElse { "unreadable (${it.javaClass.simpleName})" }
    }
}
