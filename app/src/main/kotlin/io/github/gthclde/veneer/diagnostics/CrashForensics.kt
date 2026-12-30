package io.github.gthclde.veneer.diagnostics

import android.app.ActivityManager
import android.app.ApplicationExitInfo
import android.content.Context
import androidx.core.content.edit
import java.io.PrintWriter
import java.io.StringWriter

/**
 * Records why the app died, entirely on the device.
 * Java crashes are written to the diagnostics log before the process dies; on the next start,
 * Android's own exit records (which also cover native crashes) are added to the log.
 */
object CrashForensics {
    private const val PREFS = "crash_forensics"
    private const val KEY_LAST_SEEN = "last_exit_timestamp"
    private val interesting = Regex("""\.so|::|abort|fatal|malloc|SIG[A-Z]+|signal|Exception|Error|gecko|mozilla""", RegexOption.IGNORE_CASE)

    fun install(context: Context) {
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            val trace = StringWriter().also { error.printStackTrace(PrintWriter(it)) }.toString()
            DebugLog.add("FATAL in thread ${thread.name}:\n" + trace.lines().take(40).joinToString("\n"))
            DebugLog.flush()
            previous?.uncaughtException(thread, error)
        }
        logPreviousExits(context)
    }

    private fun logPreviousExits(context: Context) {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val lastSeen = prefs.getLong(KEY_LAST_SEEN, 0)
        val manager = context.getSystemService(ActivityManager::class.java)
        val exits = manager.getHistoricalProcessExitReasons(context.packageName, 0, 30)
            .filter { it.timestamp > lastSeen }
            .sortedBy { it.timestamp }
        exits.forEach(::logExit)
        exits.maxOfOrNull { it.timestamp }?.let { prefs.edit { putLong(KEY_LAST_SEEN, it) } }
    }

    private fun logExit(info: ApplicationExitInfo) {
        val reason = reasonName(info.reason)
        DebugLog.add(
            "EXIT ${java.time.Instant.ofEpochMilli(info.timestamp)} process=${info.processName} reason=$reason " +
                "status=${info.status} importance=${info.importance} pssKb=${info.pss} rssKb=${info.rss} " +
                "description=${info.description}",
        )
        if (info.reason == ApplicationExitInfo.REASON_CRASH_NATIVE || info.reason == ApplicationExitInfo.REASON_ANR) {
            val bytes = runCatching { info.traceInputStream?.use { it.readBytes() } }.getOrNull() ?: return
            val lines = printableRuns(bytes).filter { interesting.containsMatchIn(it) }.distinct().take(60)
            DebugLog.add("EXIT trace (${bytes.size} bytes), relevant strings:\n" + lines.joinToString("\n"))
        }
    }

    /** Printable ASCII runs; enough to read library and function names out of a tombstone. */
    private fun printableRuns(bytes: ByteArray, minLength: Int = 6): List<String> {
        val out = mutableListOf<String>()
        val current = StringBuilder()
        for (b in bytes) {
            val c = b.toInt() and 0xff
            if (c in 0x20..0x7e) current.append(c.toChar()) else {
                if (current.length >= minLength) out += current.toString()
                current.clear()
            }
        }
        if (current.length >= minLength) out += current.toString()
        return out
    }

    private fun reasonName(reason: Int): String = when (reason) {
        ApplicationExitInfo.REASON_ANR -> "ANR"
        ApplicationExitInfo.REASON_CRASH -> "CRASH (Java)"
        ApplicationExitInfo.REASON_CRASH_NATIVE -> "CRASH_NATIVE"
        ApplicationExitInfo.REASON_DEPENDENCY_DIED -> "DEPENDENCY_DIED"
        ApplicationExitInfo.REASON_EXCESSIVE_RESOURCE_USAGE -> "EXCESSIVE_RESOURCE_USAGE"
        ApplicationExitInfo.REASON_EXIT_SELF -> "EXIT_SELF"
        ApplicationExitInfo.REASON_FREEZER -> "FREEZER"
        ApplicationExitInfo.REASON_INITIALIZATION_FAILURE -> "INITIALIZATION_FAILURE"
        ApplicationExitInfo.REASON_LOW_MEMORY -> "LOW_MEMORY"
        ApplicationExitInfo.REASON_OTHER -> "OTHER"
        ApplicationExitInfo.REASON_PACKAGE_STATE_CHANGE -> "PACKAGE_STATE_CHANGE"
        ApplicationExitInfo.REASON_PACKAGE_UPDATED -> "PACKAGE_UPDATED"
        ApplicationExitInfo.REASON_PERMISSION_CHANGE -> "PERMISSION_CHANGE"
        ApplicationExitInfo.REASON_SIGNALED -> "SIGNALED"
        ApplicationExitInfo.REASON_USER_REQUESTED -> "USER_REQUESTED"
        ApplicationExitInfo.REASON_USER_STOPPED -> "USER_STOPPED"
        else -> "UNKNOWN($reason)"
    }
}
