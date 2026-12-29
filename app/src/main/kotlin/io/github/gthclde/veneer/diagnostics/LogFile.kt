package io.github.gthclde.veneer.diagnostics

import java.io.File
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/**
 * The log on disk. One background thread does all the reading and writing, in the order asked
 * for, so lines from several threads never mix and nobody waits for the storage to log a line.
 * Above [maxBytes] the oldest lines go; about the newest half stays.
 */
class LogFile(private val file: File, private val maxBytes: Long = 2_000_000) {
    private val worker: ExecutorService = Executors.newSingleThreadExecutor { task ->
        Thread(task, "log-file").apply { isDaemon = true }
    }

    fun append(line: String) = later {
        file.appendText(line + "\n")
        if (file.length() > maxBytes) dropOldest()
    }

    fun clear() = later { file.writeText("") }

    /** Everything logged so far. Waits for the lines still on their way to the file. */
    fun text(): String = runCatching {
        worker.submit<String> { if (file.exists()) file.readText() else "" }.get()
    }.getOrDefault("")

    /** Waits until everything logged so far is in the file, but no longer than [timeoutMs]. */
    fun flush(timeoutMs: Long) {
        runCatching { worker.submit { }.get(timeoutMs, TimeUnit.MILLISECONDS) }
    }

    /** A full disk or the like must never harm the app: a line that cannot be written is lost. */
    private fun later(work: () -> Unit) {
        worker.execute { runCatching(work) }
    }

    private fun dropOldest() {
        val bytes = file.readBytes()
        // Cut after a line break, so the first line left is a whole one.
        var from = bytes.size - (maxBytes / 2).toInt()
        while (from < bytes.size && bytes[from - 1] != '\n'.code.toByte()) from++
        // Through a second file: if the app dies halfway, the old log is still there.
        val shorter = File(file.path + ".tmp")
        shorter.outputStream().use { out ->
            out.write("--- older lines removed ---\n".toByteArray())
            out.write(bytes, from, bytes.size - from)
        }
        shorter.renameTo(file)
    }
}
