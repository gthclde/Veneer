package io.github.gthclde.veneer.adapter

import io.github.gthclde.veneer.diagnostics.DebugLog
import io.github.gthclde.veneer.player.AppSettings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.IOException
import java.util.concurrent.TimeUnit

/** The page script the adapter extension runs: the built-in one ([code] null) or a downloaded one. */
data class AdapterScript(val code: String?, val version: Long) {
    val downloaded: Boolean get() = code != null
    val label: String get() = if (downloaded) "downloaded $version" else "built in $version"

    /** "0.19.1" for 1901: the version of the app release the adapter came with. */
    val versionName: String get() = "${version / 10_000}.${version / 100 % 100}.${version % 100}"
}

/**
 * Remote adapter updates (brainstorm Q12). Off unless the user switches them on in Settings
 * (F-Droid policy: downloaded code only with explicit consent). When on, at most once a day,
 * after a feed refresh, the newest release of this repository is asked for a signed adapter;
 * a newer one for this app's [ADAPTER_PROTOCOL] is stored and used for the next videos. Only
 * the page script (content.js) is replaced, never app code. A downloaded adapter under which
 * videos twice in a row do not start is dropped for the built-in one.
 */
class AdapterUpdates(
    filesDir: File,
    private val settings: AppSettings,
    private val bundledVersion: Long,
) {
    data class Status(val inUse: AdapterScript, val lastCheck: Long, val lastResult: CheckResult?)

    /** What an update check found. Settings shows it translated; [log] is the English line for the log. */
    sealed interface CheckResult {
        val log: String

        data class UpToDate(val version: Long) : CheckResult {
            override val log get() = "up to date ($version)"
        }

        data class Installed(val version: Long) : CheckResult {
            override val log get() = "installed $version"
        }

        /** The newest release has no adapter, or misses one of its files. */
        data class NotPublished(val missing: String) : CheckResult {
            override val log get() = "no $missing in the newest release"
        }

        /** Signature, protocol or content check failed: the download is not used. */
        data class Rejected(val reason: String) : CheckResult {
            override val log get() = "not used: $reason"
        }

        /** No connection, or the server answered with an error. */
        data class Failed(val message: String?) : CheckResult {
            override val log get() = "failed: $message"
        }
    }

    private val dir = File(filesDir, "adapter")
    private val manifestFile = File(dir, MANIFEST)
    private val signatureFile = File(dir, SIGNATURE)
    private val scriptFile = File(dir, SCRIPT)
    private val client = OkHttpClient.Builder().callTimeout(30, TimeUnit.SECONDS).build()
    private val checking = Mutex()
    private var failuresInARow = 0

    private val _status = MutableStateFlow(Status(current(), settings.adapterLastCheck, null))

    /** For the review screenshots: a check result without going online. */
    internal fun showForScreenshot(lastCheck: Long, result: CheckResult) {
        _status.value = Status(current(), lastCheck, result)
    }
    val status: StateFlow<Status> = _status

    /** Set by the app: makes the adapter extension use [current] for the next pages. */
    var onChanged: () -> Unit = {}

    /** The page script to run: a stored download if allowed and valid, else the built-in one. */
    fun current(): AdapterScript {
        val builtIn = AdapterScript(null, bundledVersion)
        if (!settings.remoteAdapterUpdates || !scriptFile.isFile) return builtIn
        return runCatching {
            val manifest = manifestFile.readBytes()
            val script = scriptFile.readBytes()
            when (val result = AdapterRelease.check(manifest, signatureFile.readBytes(), script, bundledVersion)) {
                is AdapterRelease.Result.Accepted ->
                    if (result.manifest.version == settings.adapterBadVersion) builtIn else AdapterScript(script.decodeToString(), result.manifest.version)
                is AdapterRelease.Result.Rejected, is AdapterRelease.Result.NotNewer -> builtIn
            }
        }.getOrDefault(builtIn)
    }

    /** After a feed refresh: checks if updates are on and the last check is a day old. */
    suspend fun checkIfDue() {
        if (!settings.remoteAdapterUpdates) return
        if (System.currentTimeMillis() - settings.adapterLastCheck < CHECK_INTERVAL_MS) return
        check()
    }

    /** Looks for a newer adapter now (also from Settings, "Check now"); returns what happened. */
    suspend fun check(): CheckResult = checking.withLock {
        val result = try {
            download()
        } catch (e: IOException) {
            CheckResult.Failed(e.message)
        }
        settings.adapterLastCheck = System.currentTimeMillis()
        DebugLog.add("adapter update: ${result.log}")
        _status.value = Status(current(), settings.adapterLastCheck, result)
        result
    }

    private suspend fun download(): CheckResult = withContext(Dispatchers.IO) {
        val stored = runCatching { AdapterRelease.parse(manifestFile.readBytes())?.version }.getOrNull() ?: 0L
        val manifest = fetch(MANIFEST, MAX_MANIFEST_BYTES) ?: return@withContext CheckResult.NotPublished("adapter")
        val signature = fetch(SIGNATURE, MAX_SIGNATURE_BYTES) ?: return@withContext CheckResult.NotPublished("signature")
        when (val first = AdapterRelease.check(manifest, signature, null, bundledVersion, atLeast = stored)) {
            is AdapterRelease.Result.Rejected -> return@withContext CheckResult.Rejected(first.reason)
            // The release is the one built in (or older than the download in use): up to date.
            is AdapterRelease.Result.NotNewer -> return@withContext CheckResult.UpToDate(current().version)
            is AdapterRelease.Result.Accepted -> if (first.manifest.version == stored && scriptFile.isFile) {
                return@withContext CheckResult.UpToDate(first.manifest.version)
            }
        }
        val script = fetch(SCRIPT, MAX_SCRIPT_BYTES) ?: return@withContext CheckResult.NotPublished("page script")
        when (val full = AdapterRelease.check(manifest, signature, script, bundledVersion, atLeast = stored)) {
            is AdapterRelease.Result.Rejected -> CheckResult.Rejected(full.reason)
            is AdapterRelease.Result.NotNewer -> CheckResult.UpToDate(current().version)
            is AdapterRelease.Result.Accepted -> {
                store(manifest, signature, script)
                withContext(Dispatchers.Main) { onChanged() }
                CheckResult.Installed(full.manifest.version)
            }
        }
    }

    /** One file of the newest release; null when the release has none (404). */
    private fun fetch(name: String, maxBytes: Int): ByteArray? {
        val request = Request.Builder().url("$RELEASE_URL/$name").build()
        client.newCall(request).execute().use { response ->
            if (response.code == 404) return null
            if (!response.isSuccessful) throw IOException("HTTP ${response.code} for $name")
            val body = response.body.bytes()
            if (body.size > maxBytes) throw IOException("$name is larger than $maxBytes bytes")
            return body
        }
    }

    /** Written next to the old files and then moved over them, so a half-written set is never used. */
    private fun store(manifest: ByteArray, signature: ByteArray, script: ByteArray) {
        dir.mkdirs()
        val parts = listOf(scriptFile to script, signatureFile to signature, manifestFile to manifest)
        val temporary = parts.map { (file, bytes) -> File(dir, file.name + ".new").also { it.writeBytes(bytes) } to file }
        temporary.forEach { (from, to) -> if (!from.renameTo(to)) throw IOException("could not store ${to.name}") }
    }

    /** Switched in Settings. Off removes nothing, but the built-in adapter is used at once. */
    fun setEnabled(on: Boolean) {
        settings.remoteAdapterUpdates = on
        failuresInARow = 0
        _status.value = _status.value.copy(inUse = current())
        onChanged()
    }

    /** A video started: the adapter in use works. */
    fun working() {
        failuresInARow = 0
    }

    /**
     * A video did not start ([why]). Under a downloaded adapter, the second time in a row drops
     * it: the built-in one is used from the next video on, and that version is never used again.
     */
    fun trouble(why: String) {
        val inUse = current()
        if (!inUse.downloaded) return
        if (++failuresInARow < MAX_FAILURES) return
        settings.adapterBadVersion = inUse.version
        failuresInARow = 0
        DebugLog.add("adapter ${inUse.version}: videos did not start twice ($why); back to the built-in adapter")
        _status.value = _status.value.copy(inUse = current())
        onChanged()
    }

    private companion object {
        const val RELEASE_URL = "https://github.com/gthclde/Veneer/releases/latest/download"
        const val MANIFEST = "veneer-adapter.json"
        const val SIGNATURE = "veneer-adapter.json.sig"
        const val SCRIPT = "veneer-adapter.js"
        const val MAX_MANIFEST_BYTES = 4 * 1024
        const val MAX_SIGNATURE_BYTES = 1024
        const val MAX_SCRIPT_BYTES = 2 * 1024 * 1024
        const val MAX_FAILURES = 2
        val CHECK_INTERVAL_MS = TimeUnit.DAYS.toMillis(1)
    }
}
