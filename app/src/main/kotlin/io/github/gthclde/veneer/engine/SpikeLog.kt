package io.github.gthclde.veneer.engine

import android.content.Context
import android.os.SystemClock
import android.util.Log
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.io.File
import java.time.Instant

/** Log of everything the spike screen measures; shown in the app and shareable as text. */
object SpikeLog {
    private const val TAG = "VeneerSpike"
    private const val MAX_LINES = 600
    private val _lines = MutableStateFlow<List<String>>(emptyList())
    val lines: StateFlow<List<String>> = _lines
    private var file: File? = null

    fun init(context: Context) {
        if (file != null) return
        file = File(context.filesDir, "spike-log.txt")
        add("--- app start ${Instant.now()} (${android.os.Build.FINGERPRINT}) ---")
    }

    fun add(message: String) {
        val line = "%8.2f  %s".format(SystemClock.elapsedRealtime() % 100_000_000 / 1000.0, message)
        Log.i(TAG, message)
        _lines.value = (_lines.value + line).takeLast(MAX_LINES)
        runCatching { file?.appendText(line + "\n") }
    }

    /** The persisted log across app starts, capped so it fits in a share intent. */
    fun exportText(): String = runCatching { file?.readText() }.getOrNull().orEmpty().takeLast(180_000)

    fun clear() {
        _lines.value = emptyList()
        runCatching { file?.writeText("") }
    }
}
