package io.github.gthclde.veneer.importer

import android.content.Context
import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import io.github.gthclde.veneer.data.backup.Backup
import io.github.gthclde.veneer.data.backup.BackupMerger
import io.github.gthclde.veneer.data.importer.ImportData
import io.github.gthclde.veneer.data.importer.ImportWriter
import io.github.gthclde.veneer.data.importer.Importable
import io.github.gthclde.veneer.data.importer.NewPipeDatabase
import io.github.gthclde.veneer.data.importer.SubscriptionFiles
import io.github.gthclde.veneer.diagnostics.DebugLog
import io.github.gthclde.veneer.exporter.ExportController
import io.github.gthclde.veneer.feed.FeedRefresher
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.util.zip.ZipInputStream

/**
 * Imports a Veneer backup (issue #28), or one-way from NewPipe (brainstorm Q8): its full backup
 * (a ZIP with `newpipe.db`), its subscription export (JSON), or Google Takeout's subscriptions (CSV, alone or in the Takeout
 * ZIP). The file type is recognised from its content, not its name. Nothing is written until
 * the owner confirms what was found.
 */
class ImportController(
    private val context: Context,
    private val writer: ImportWriter,
    private val merger: BackupMerger,
    private val refresher: FeedRefresher,
    /** Puts a backup's settings in place of the ones here. */
    private val restoreSettings: (Map<String, Any>) -> Unit,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    var state by mutableStateOf<ImportState>(ImportState.Idle)
        private set

    fun read(uri: Uri) = on(ImportState.Event.Picked, uri)

    fun useSettings(on: Boolean) = on(ImportState.Event.UseSettings(on))

    fun confirm() = on(ImportState.Event.Confirmed)

    fun dismiss() = on(ImportState.Event.Dismissed)

    private fun on(event: ImportState.Event, uri: Uri? = null) {
        val (next, effect) = state.on(event)
        state = next
        when (effect) {
            null -> Unit
            ImportState.Effect.ReadFile -> scope.launch { on(readEvent(checkNotNull(uri))) }
            is ImportState.Effect.Write -> scope.launch { on(writeEvent(effect.data, effect.useSettings)) }
            ImportState.Effect.RefreshFeeds -> refresher.start()
            ImportState.Effect.CleanUp -> cleanUp()
        }
    }

    private suspend fun readEvent(uri: Uri): ImportState.Event = try {
        val found = withContext(Dispatchers.IO) { readFile(uri) }
        if (found == null) ImportState.Event.NothingFound else ImportState.Event.Read(found.first, found.second)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Backup.NewerVersion) {
        DebugLog.add("import: made by a newer version: $e")
        ImportState.Event.TooNew
    } catch (e: OutOfMemoryError) {
        DebugLog.add("import: the file does not fit in memory: $e")
        ImportState.Event.ReadFailed
    } catch (e: Exception) {
        DebugLog.add("import: could not read the file: $e")
        ImportState.Event.ReadFailed
    }

    private suspend fun writeEvent(data: Importable, useSettings: Boolean): ImportState.Event = try {
        val report = when (data) {
            is Backup -> merger.write(data).also { if (useSettings) restoreSettings(data.settings) }
            is ImportData -> writer.write(data)
            else -> error("no writer for $data")
        }
        DebugLog.add("import: $report")
        ImportState.Event.Written(report)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        DebugLog.add("import: writing failed: $e")
        ImportState.Event.WriteFailed
    }

    private fun readFile(uri: Uri): Pair<ImportState.Source, Importable>? {
        val resolver = context.contentResolver
        val head = resolver.openInputStream(uri)?.use { it.readNBytes(4) } ?: throw IOException("cannot open")
        val isZip = head.size >= 2 && head[0] == 'P'.code.toByte() && head[1] == 'K'.code.toByte()
        if (isZip) return resolver.openInputStream(uri)!!.use(::readZip)
        val text = resolver.openInputStream(uri)!!.use { it.readLimited(MAX_TEXT_BYTES).decodeToString() }
        // The JSON of a Veneer backup, unpacked.
        Backup.parse(text)?.let { return ImportState.Source.VeneerBackup to it }
        SubscriptionFiles.newPipeJson(text)?.let { return ImportState.Source.NewPipeSubscriptions to it }
        SubscriptionFiles.takeoutCsv(text)?.let { return ImportState.Source.Takeout to it }
        return null
    }

    private fun readZip(input: InputStream): Pair<ImportState.Source, Importable>? {
        ZipInputStream(input).use { zip ->
            while (true) {
                val entry = zip.nextEntry ?: return null
                val name = entry.name.substringAfterLast('/')
                when {
                    entry.name == ExportController.ENTRY -> {
                        val backup = Backup.parse(zip.readLimited(MAX_BACKUP_BYTES).decodeToString()) ?: throw IOException("not a Veneer backup")
                        return ImportState.Source.VeneerBackup to backup
                    }
                    // NewPipe backup: the database, copied out under a fixed name.
                    name == "newpipe.db" -> {
                        val file = workFile()
                        file.outputStream().use { out -> zip.copyLimited(out, MAX_DB_BYTES) }
                        return ImportState.Source.NewPipeBackup to NewPipeDatabase.read(file.absolutePath)
                    }
                    // Takeout: "…/subscriptions/subscriptions.csv" (the folder name is translated).
                    name.endsWith(".csv") && "subscription" in entry.name.lowercase() -> {
                        val data = SubscriptionFiles.takeoutCsv(zip.readLimited(MAX_TEXT_BYTES).decodeToString())
                        if (data != null) return ImportState.Source.Takeout to data
                    }
                }
            }
        }
    }

    private fun workFile(): File = File(context.cacheDir, "import/newpipe.db").also { it.parentFile?.mkdirs(); it.delete() }

    private fun cleanUp() {
        File(context.cacheDir, "import").deleteRecursively()
    }

    private fun InputStream.readLimited(limit: Long): ByteArray {
        val bytes = readNBytes((limit + 1).toInt())
        if (bytes.size > limit) throw IOException("file too large")
        return bytes
    }

    private fun InputStream.copyLimited(out: java.io.OutputStream, limit: Long) {
        val buffer = ByteArray(64 * 1024)
        var total = 0L
        while (true) {
            val n = read(buffer)
            if (n < 0) return
            total += n
            if (total > limit) throw IOException("database too large")
            out.write(buffer, 0, n)
        }
    }

    private companion object {
        /** Subscription lists are small; this only guards against reading a wrong huge file. */
        const val MAX_TEXT_BYTES = 32L * 1024 * 1024
        /** A Veneer backup is read as a whole; about 200,000 videos fit. */
        const val MAX_BACKUP_BYTES = 64L * 1024 * 1024
        /** NewPipe databases with years of history are tens of MB; a ZIP bomb is not. */
        const val MAX_DB_BYTES = 1024L * 1024 * 1024
    }
}
