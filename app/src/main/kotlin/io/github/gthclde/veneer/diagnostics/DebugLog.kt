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
    private var file: File? = null

    fun init(context: Context) {
        if (file != null) return
        file = File(context.filesDir, "debug-log.txt")
        add("--- app start ${Instant.now()} (${android.os.Build.FINGERPRINT}) ---")
    }

    fun add(message: String) {
        val line = "%8.2f  %s".format(SystemClock.elapsedRealtime() % 100_000_000 / 1000.0, message)
        Log.i(TAG, message)
        // The screen gets a shortened copy; the file keeps every line in full.
        val shown = if (line.length > MAX_UI_CHARS) line.take(MAX_UI_CHARS) + " …" else line
        _lines.value = (_lines.value + shown).takeLast(MAX_LINES)
        runCatching { file?.appendText(line + "\n") }
    }

    /** Copies the persisted log (all app starts since the last clear) to a file for sharing. */
    fun exportFile(context: Context): File {
        val target = File(context.cacheDir, "shared/veneer-debug-log.txt")
        target.parentFile?.mkdirs()
        file?.takeIf { it.exists() }?.copyTo(target, overwrite = true) ?: target.writeText("")
        return target
    }

    /**
     * The log since the app last started, at most [maxLines] lines, as plain text: short
     * enough to paste into a chat or an issue.
     */
    fun currentSessionText(maxLines: Int = 300): String {
        val all = runCatching { file?.readLines() }.getOrNull().orEmpty()
        val start = all.indexOfLast { it.contains("--- app start ") }.coerceAtLeast(0)
        return all.drop(start).takeLast(maxLines).joinToString("\n")
    }

    /** The whole persisted log, for saving to a file the user picks. */
    fun fullText(): String = runCatching { file?.readText() }.getOrNull().orEmpty()

    fun clear() {
        _lines.value = emptyList()
        runCatching { file?.writeText("") }
    }
}
