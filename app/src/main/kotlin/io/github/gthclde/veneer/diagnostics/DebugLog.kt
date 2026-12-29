package io.github.gthclde.veneer.diagnostics

import android.content.Context
import android.os.SystemClock
import android.util.Log
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.io.File
import java.time.Instant

/**
 * Local diagnostics log: shown on the diagnostics screen and shareable as a file. Nothing
 * leaves the device unless the user shares it.
 */
object DebugLog {
    private const val TAG = "Veneer"
    private const val MAX_LINES = 600
    private const val MAX_UI_CHARS = 400
    private val _lines = MutableStateFlow<List<String>>(emptyList())
    val lines: StateFlow<List<String>> = _lines
    @Volatile private var file: LogFile? = null

    fun init(context: Context) {
        if (file != null) return
        file = LogFile(File(context.filesDir, "debug-log.txt"))
        add("--- app start ${Instant.now()} (${android.os.Build.FINGERPRINT}) ---")
    }

    /** From any thread; the file is written in the background ([LogFile]). */
    fun add(message: String) {
        val line = "%8.2f  %s".format(SystemClock.elapsedRealtime() % 100_000_000 / 1000.0, message)
        Log.i(TAG, message)
        // The screen gets a shortened copy; the file keeps every line in full.
        val shown = if (line.length > MAX_UI_CHARS) line.take(MAX_UI_CHARS) + " …" else line
        // Together, so the screen and the file have the lines in the same order.
        synchronized(this) {
            _lines.value = (_lines.value + shown).takeLast(MAX_LINES)
            file?.append(line)
        }
    }

    /** For a crash: gives the last lines a moment to reach the file before the app is gone. */
    fun flush() {
        file?.flush(timeoutMs = 1_000)
    }

    /** Copies the persisted log (the newest 1 to 2 MB since the last clear) to a file for sharing. */
    fun exportFile(context: Context): File {
        val target = File(context.cacheDir, "shared/veneer-debug-log.txt")
        target.parentFile?.mkdirs()
        target.writeText(fullText())
        return target
    }

    /**
     * The log since the app last started, at most [maxLines] lines, as plain text: short
     * enough to paste into a chat or an issue.
     */
    fun currentSessionText(maxLines: Int = 300): String {
        val all = fullText().trimEnd('\n').lines()
        val start = all.indexOfLast { it.contains("--- app start ") }.coerceAtLeast(0)
        return all.drop(start).takeLast(maxLines).joinToString("\n")
    }

    /** The whole persisted log, for saving to a file the user picks. */
    fun fullText(): String = file?.text().orEmpty()

    fun clear() {
        synchronized(this) {
            _lines.value = emptyList()
            file?.clear()
        }
    }
}
