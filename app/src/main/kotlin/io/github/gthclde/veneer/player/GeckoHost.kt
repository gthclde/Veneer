package io.github.gthclde.veneer.player

import android.content.Context
import io.github.gthclde.veneer.adapter.AdapterScript
import io.github.gthclde.veneer.diagnostics.DebugLog
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONObject
import org.mozilla.geckoview.ContentBlocking
import org.mozilla.geckoview.GeckoRuntime
import org.mozilla.geckoview.GeckoRuntimeSettings
import org.mozilla.geckoview.StorageController
import org.mozilla.geckoview.WebExtension
import org.mozilla.geckoview.WebExtensionController
import java.util.concurrent.atomic.AtomicLong

/**
 * Gecko preferences that GeckoRuntimeSettings has no setter for, written to a file Gecko reads
 * at start (a path set explicitly is read in release builds too; it also stops debug builds
 * from reading a config file from /data/local/tmp).
 * - WebAuthn (passkey sign-in on websites) off: GeckoView's implementation calls Google Play
 *   Services' FIDO library, which is excluded from the build (owner's rule; F-Droid), so a page
 *   asking for a passkey must not reach it. Veneer never signs in anywhere.
 * - Gecko's video wake lock off: while a video played, Gecko held a screen wake lock of its
 *   own (SCREEN_BRIGHT_WAKE_LOCK, not tied to the window). The page stays active in the
 *   background for background playback, so the screen stayed on with the app out of sight
 *   (owner's report, 2026-12-05). PlayerView keeps the screen on instead, with the window flag.
 */
private fun geckoPrefsFile(context: Context): String {
    val file = java.io.File(context.filesDir, "gecko-prefs.yaml")
    val text = """
        |prefs:
        |  security.webauth.webauthn: false
        |  media.video-wakelock: false
        |""".trimMargin()
    if (!file.exists() || file.readText() != text) file.writeText(text)
    return file.absolutePath
}

/**
 * The one GeckoRuntime of the process, with the two built-in extensions: uBlock Origin and the
 * Veneer adapter (all YouTube-specific CSS, JS and parsing, brainstorm Q12).
 */
class GeckoHost(
    context: Context,
    private val adapterScript: () -> AdapterScript,
    /** False only for screenshots of the app's screens, where Gecko cannot run. */
    start: Boolean = true,
) {
    val runtime: GeckoRuntime by lazy {
        GeckoRuntime.create(
            context,
            GeckoRuntimeSettings.Builder()
                .configFilePath(geckoPrefsFile(context))
                .consoleOutput(false)
                .aboutConfigEnabled(false)
                .remoteDebuggingEnabled(false)
                // YouTube renders a first visit (no cookies) in its light theme. A page that then
                // finds the browser preferring dark sets a theme cookie and reloads itself
                // ("&themeRefresh=1"), restarting the first video after every app start in dark
                // mode (owner's log, 2026-12-12). Light matches what the server sends.
                .preferredColorScheme(GeckoRuntimeSettings.COLOR_SCHEME_LIGHT)
                // No crash handler and no telemetry delegate are registered: nothing is reported.
                .contentBlocking(
                    ContentBlocking.Settings.Builder()
                        .antiTracking(ContentBlocking.AntiTracking.NONE) // uBlock Origin does the blocking
                        .safeBrowsing(ContentBlocking.SafeBrowsing.NONE) // no list downloads from Google
                        .build(),
                )
                .build(),
        )
    }

    private val _adapter = MutableStateFlow<WebExtension?>(null)

    /** The adapter extension once it is installed and allowed in private sessions. */
    val adapter: StateFlow<WebExtension?> = _adapter

    /** Whether the background script has registered a page script (see [useAdapterScript]). */
    private val scriptRegistered = MutableStateFlow(false)

    private val _ublockVersion = MutableStateFlow<String?>(null)
    val ublockVersion: StateFlow<String?> = _ublockVersion

    var ublockDashboardUrl: String? = null
        private set

    private var backgroundPort: WebExtension.Port? = null
    private val pending = mutableMapOf<String, CompletableDeferred<JSONObject>>()
    private val requestIds = AtomicLong()

    /** Called for every message of the adapter's background script that is not a reply. */
    var onBackgroundEvent: (JSONObject) -> Unit = {}

    init {
        if (start) {
            clearLeftovers()
            installExtensions()
        }
    }

    /**
     * Plays run in private sessions, which never write cookies or storage to disk. As a safety
     * net, YouTube's and Google's site data is cleared at every start anyway. Extension storage
     * (uBO's filter lists) is not touched.
     */
    private fun clearLeftovers() {
        val storage = runtime.storageController
        for (domain in listOf("youtube.com", "google.com", "googlevideo.com", "ytimg.com", "doubleclick.net")) {
            storage.clearDataFromBaseDomain(domain, StorageController.ClearFlags.ALL)
        }
    }

    private fun installExtensions() {
        val controller = runtime.webExtensionController
        controller.ensureBuiltIn(UBLOCK_URI, UBLOCK_ID).accept({ ext ->
            if (ext == null) return@accept
            ublockDashboardUrl = "${ext.metaData.baseUrl}dashboard.html#3p-filters.html"
            DebugLog.add("uBO ${ext.metaData.version} installed, enabled=${ext.metaData.enabled}")
            // uBO must always run; an earlier build could switch it off.
            if (!ext.metaData.enabled) controller.enable(ext, WebExtensionController.EnableSource.USER)
            controller.setAllowedInPrivateBrowsing(ext, true).accept(
                { _ublockVersion.value = ext.metaData.version },
                { DebugLog.add("uBO private-mode permission FAILED: $it") },
            )
        }, { DebugLog.add("uBO install FAILED: $it") })

        controller.ensureBuiltIn(ADAPTER_URI, ADAPTER_ID).accept({ ext ->
            if (ext == null) return@accept
            ext.setMessageDelegate(backgroundDelegate, "veneerBg")
            controller.setAllowedInPrivateBrowsing(ext, true).accept(
                { allowed ->
                    val ready = allowed ?: ext
                    ready.setMessageDelegate(backgroundDelegate, "veneerBg")
                    _adapter.value = ready
                    DebugLog.add("adapter ${ready.metaData.version} ready")
                },
                { DebugLog.add("adapter private-mode permission FAILED: $it") },
            )
        }, { DebugLog.add("adapter install FAILED: $it") })
    }

    private val backgroundDelegate = object : WebExtension.MessageDelegate {
        override fun onConnect(port: WebExtension.Port) {
            backgroundPort = port
            port.setDelegate(object : WebExtension.PortDelegate {
                override fun onPortMessage(message: Any, port: WebExtension.Port) {
                    if (message !is JSONObject) return
                    when (message.optString("type")) {
                        // The background script (re)started: tell it which page script to run.
                        "bgReady" -> useAdapterScript()
                        "adapterRegistered" -> {
                            DebugLog.add("adapter page script: $message")
                            scriptRegistered.value = true
                            return
                        }
                    }
                    val tag = message.optString("tag")
                    val waiting = pending.remove(tag)
                    if (waiting != null) waiting.complete(message) else onBackgroundEvent(message)
                }

                override fun onDisconnect(port: WebExtension.Port) {
                    if (backgroundPort === port) backgroundPort = null
                }
            })
        }
    }

    /**
     * The adapter, once its page script is registered: a page opened before would run without
     * it. The background script registers the built-in one by itself after a few seconds, so
     * this does not wait for ever.
     */
    suspend fun awaitAdapter(): WebExtension {
        val ext = adapter.filterNotNull().first()
        scriptRegistered.first { it }
        return ext
    }

    /**
     * Has the background script register the page script [adapterScript] chooses (the built-in
     * one or a downloaded adapter update); it applies to the pages opened from now on.
     */
    fun useAdapterScript() {
        val port = backgroundPort ?: return
        val script = adapterScript()
        port.postMessage(JSONObject().put("cmd", "useAdapter").put("label", script.label).put("code", script.code ?: JSONObject.NULL))
    }

    /** Number of cookies in Gecko's private store, or null if the background script did not answer. */
    suspend fun privateCookieCount(): Int? {
        val port = backgroundPort ?: return null
        val tag = "req-${requestIds.incrementAndGet()}"
        val reply = CompletableDeferred<JSONObject>()
        pending[tag] = reply
        port.postMessage(JSONObject().put("cmd", "cookieCount").put("tag", tag))
        val answer = withTimeoutOrNull(REPLY_TIMEOUT_MS) { reply.await() }
        pending.remove(tag)
        return answer?.optJSONObject("stores")?.optInt("firefox-private", 0)
    }

    /**
     * Gecko shares one cookie jar between all open private sessions and empties it only after
     * the last one has closed. Waits (briefly) until it is empty, so the next play really
     * starts as a new visitor.
     */
    suspend fun awaitPrivateDataGone(): Boolean {
        repeat(PURGE_POLLS) {
            val count = privateCookieCount()
            if (count == 0) return true
            delay(PURGE_POLL_MS)
        }
        DebugLog.add("private cookies still present after close; continuing")
        return false
    }

    fun setPresetConsent(on: Boolean) {
        backgroundPort?.postMessage(JSONObject().put("cmd", "presetConsent").put("on", on))
    }

    companion object {
        private const val UBLOCK_URI = "resource://android/assets/extensions/ublock/"
        private const val UBLOCK_ID = "uBlock0@raymondhill.net"
        private const val ADAPTER_URI = "resource://android/assets/extensions/veneer/"
        private const val ADAPTER_ID = "adapter@veneer.gthclde.github.io"
        private const val REPLY_TIMEOUT_MS = 1_000L
        private const val PURGE_POLLS = 15
        private const val PURGE_POLL_MS = 100L
    }
}
