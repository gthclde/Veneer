package io.github.gthclde.veneer.exporter

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import io.github.gthclde.veneer.data.backup.BackupWriter
import io.github.gthclde.veneer.data.repo.WallClock
import io.github.gthclde.veneer.diagnostics.DebugLog
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.time.LocalDate
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/**
 * Exports everything the app stores, database and settings, to a file the user chooses
 * (issue #28): a ZIP with one JSON file ([BackupWriter]). Local only, no permission needed.
 */
class ExportController(
    private val context: Context,
    private val writer: BackupWriter,
    /** The stored settings by name. */
    private val settings: () -> Map<String, Any?>,
    private val clock: WallClock,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    var state by mutableStateOf<ExportState>(ExportState.Idle)
        private set

    fun write(uri: Uri) = on(ExportState.Event.PlaceChosen, uri)

    fun dismiss() = on(ExportState.Event.Dismissed)

    private fun on(event: ExportState.Event, uri: Uri? = null) {
        val (next, effect) = state.on(event)
        state = next
        when (effect) {
            null -> Unit
            ExportState.Effect.Write -> scope.launch { on(writeEvent(checkNotNull(uri))) }
        }
    }

    private suspend fun writeEvent(uri: Uri): ExportState.Event = withContext(Dispatchers.IO) {
        // Complete in the app's own storage first: a failure half way then leaves no file that
        // looks like a backup.
        val file = File(context.cacheDir, "export/backup.zip")
        var started = false
        try {
            file.parentFile?.mkdirs()
            val rows = writeZip(file)
            val out = context.contentResolver.openOutputStream(uri, "wt") ?: throw IOException("cannot open")
            started = true
            out.use { file.inputStream().use { input -> input.copyTo(out) } }
            DebugLog.add("export: ${file.length() / 1024} KB, $rows")
            ExportState.Event.Written(rows)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            DebugLog.add("export failed: $e")
            // The system's file dialog has already created the file: an empty or unfinished one
            // goes. An older backup chosen to be overwritten stays if nothing was written yet.
            if (started || isEmpty(uri)) runCatching { DocumentsContract.deleteDocument(context.contentResolver, uri) }
            ExportState.Event.WriteFailed
        } finally {
            file.delete()
        }
    }

    private fun isEmpty(uri: Uri): Boolean =
        runCatching { context.contentResolver.openInputStream(uri)?.use { it.read() } == -1 }.getOrDefault(false)

    private suspend fun writeZip(file: File): Map<String, Int> {
        val version = context.packageManager.getPackageInfo(context.packageName, 0).versionName.orEmpty()
        return ZipOutputStream(file.outputStream().buffered()).use { zip ->
            zip.putNextEntry(ZipEntry(ENTRY))
            val text = zip.writer()
            val rows = writer.write(text, version, clock.nowMillis(), settings())
            text.flush()
            zip.closeEntry()
            rows
        }
    }

    companion object {
        const val ENTRY = "veneer-backup.json"

        /** The name the system's "save as" dialog suggests. */
        fun fileName(day: LocalDate): String = "veneer-backup-$day.zip"
    }
}
