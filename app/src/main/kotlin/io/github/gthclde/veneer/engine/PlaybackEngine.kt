package io.github.gthclde.veneer.engine

import android.content.Context
import android.os.Looper
import android.os.SystemClock
import androidx.media3.common.C
import androidx.media3.common.Player
import io.github.gthclde.veneer.VeneerApp
import io.github.gthclde.veneer.playback.GeckoBridgePlayer
import io.github.gthclde.veneer.playback.PlayerCommands
import io.github.gthclde.veneer.playback.PlayerSnapshot
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.json.JSONObject
import org.mozilla.geckoview.ContentBlocking
import org.mozilla.geckoview.GeckoResult
import org.mozilla.geckoview.GeckoRuntime
import org.mozilla.geckoview.GeckoRuntimeSettings
import org.mozilla.geckoview.GeckoSession
import org.mozilla.geckoview.GeckoSession.PermissionDelegate
import org.mozilla.geckoview.GeckoSession.PermissionDelegate.ContentPermission
import org.mozilla.geckoview.GeckoSessionSettings
import org.mozilla.geckoview.GeckoView
import org.mozilla.geckoview.MediaSession
import org.mozilla.geckoview.WebExtension
import org.mozilla.geckoview.WebExtensionController
import java.util.UUID

/** How a play is kept apart from the previous one. Spike 2 compares the two. */
enum class IsolationMode { PRIVATE, CONTEXT }

/** Video codecs hidden from YouTube's player, to narrow down decoder problems. */
enum class CodecMode(val fragment: String?) { ANY(null), NO_AV1("noav1"), H264("h264") }

/** Which audio track to play: YouTube's choice (may be an automatic dub), the original, or a language. */
enum class AudioPref(val fragment: String?) { YOUTUBE(null), ORIGINAL("original"), DE("de"), EN("en") }

data class EngineState(
    val ublockVersion: String? = null,
    val ublockEnabled: Boolean = true,
    val presetConsent: Boolean = true,
    val adapterReady: Boolean = false,
    val sessionOpen: Boolean = false,
    val videoId: String? = null,
    val title: String = "",
    val channel: String = "",
    val playing: Boolean = false,
    val positionSec: Double = 0.0,
    val durationSec: Double = 0.0,
    val rate: Float = 1f,
    val adShowing: Boolean = false,
    val isolated: Boolean = true,
    val batch: String? = null,
)

/** Measurements for one play, written to the log as a single PLAY line. */
private class PlayRecord(val number: Int, val videoId: String, val mode: IsolationMode) {
    val startedAt = SystemClock.elapsedRealtime()
    var pageStartMs: Long? = null
    var scriptMs: Long? = null
    var metaMs: Long? = null
    var firstPlayingMs: Long? = null
    var contentPlayingMs: Long? = null
    var consent: String? = null
    var firstRequestCookies: List<String>? = null
    var autonav: String? = null
    var playability: String? = null
    var playabilityReason: String? = null
    var adsShown = 0
    var adPlacements: Int? = null
    var visitorData: String? = null
    var userAgent: String? = null

    fun sinceStart() = SystemClock.elapsedRealtime() - startedAt

    fun toJson(): JSONObject = JSONObject()
        .put("n", number).put("video", videoId).put("mode", mode.name)
        .put("pageStartMs", pageStartMs ?: JSONObject.NULL)
        .put("scriptMs", scriptMs ?: JSONObject.NULL)
        .put("metaMs", metaMs ?: JSONObject.NULL)
        .put("firstPlayingMs", firstPlayingMs ?: JSONObject.NULL)
        .put("contentPlayingMs", contentPlayingMs ?: JSONObject.NULL)
        .put("consent", consent ?: "none")
        .put("firstRequestCookies", firstRequestCookies?.joinToString(",") ?: JSONObject.NULL)
        .put("autonav", autonav ?: "none")
        .put("playability", playability ?: JSONObject.NULL)
        .put("reason", playabilityReason ?: "")
        .put("adsShown", adsShown)
        .put("adPlacements", adPlacements ?: JSONObject.NULL)
        .put("visitor", visitorData?.take(24) ?: JSONObject.NULL)
}

/**
 * Owns the one GeckoRuntime, the two bundled extensions (uBlock Origin and the Veneer
 * adapter) and the current playback session. Lives as long as the process, so playback
 * continues when the activity goes away.
 */
class PlaybackEngine(appContext: Context) : PlayerCommands {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val _state = MutableStateFlow(EngineState())
    val state: StateFlow<EngineState> = _state

    private val bridge = GeckoBridgePlayer(Looper.getMainLooper(), this)

    /** The Media3 view of the Gecko player, for the MediaSession. */
    val player: Player get() = bridge

    private val runtime: GeckoRuntime
    private var adapter: WebExtension? = null
    private var ublock: WebExtension? = null
    private var backgroundPort: WebExtension.Port? = null

    private var view: GeckoView? = null
    private var session: GeckoSession? = null
    private var sessionContextId: String? = null
    private var contentPort: WebExtension.Port? = null
    private var geckoMedia: MediaSession? = null
    private var record: PlayRecord? = null
    private val finished = mutableListOf<PlayRecord>()
    private var playCounter = 0
    private var batchJob: Job? = null

    init {
        SpikeLog.init(appContext)
        val settings = GeckoRuntimeSettings.Builder()
            .consoleOutput(true)
            .aboutConfigEnabled(false)
            .remoteDebuggingEnabled(false)
            // No crash handler and no telemetry delegate are registered: nothing is reported.
            .contentBlocking(
                ContentBlocking.Settings.Builder()
                    .antiTracking(ContentBlocking.AntiTracking.NONE) // uBlock Origin does the blocking
                    .safeBrowsing(ContentBlocking.SafeBrowsing.NONE) // no list downloads from Google
                    .build(),
            )
            .build()
        runtime = GeckoRuntime.create(appContext, settings)
        installExtensions()
    }

    private fun installExtensions() {
        val controller = runtime.webExtensionController
        val installStart = SystemClock.elapsedRealtime()
        controller.ensureBuiltIn(UBLOCK_URI, UBLOCK_ID).accept({ ext ->
            if (ext == null) return@accept
            SpikeLog.add("uBO installed: v${ext.metaData.version} in ${SystemClock.elapsedRealtime() - installStart} ms, enabled=${ext.metaData.enabled}, private=${ext.metaData.allowedInPrivateBrowsing}")
            _state.update { it.copy(ublockVersion = ext.metaData.version) }
            ublockBaseUrl = ext.metaData.baseUrl
            ublock = ext
            controller.setAllowedInPrivateBrowsing(ext, true).accept(
                {
                    if (it != null) ublock = it
                    SpikeLog.add("uBO allowed in private mode: ${it?.metaData?.allowedInPrivateBrowsing}")
                },
                { SpikeLog.add("uBO private-mode permission FAILED: $it") },
            )
        }, { SpikeLog.add("uBO install FAILED: $it") })

        controller.ensureBuiltIn(ADAPTER_URI, ADAPTER_ID).accept({ ext ->
            if (ext == null) return@accept
            SpikeLog.add("adapter installed: v${ext.metaData.version}")
            ext.setMessageDelegate(backgroundDelegate, "veneerBg")
            controller.setAllowedInPrivateBrowsing(ext, true).accept(
                { allowed ->
                    adapter = allowed ?: ext
                    adapter?.setMessageDelegate(backgroundDelegate, "veneerBg")
                    _state.update { it.copy(adapterReady = true) }
                    SpikeLog.add("adapter allowed in private mode: ${allowed?.metaData?.allowedInPrivateBrowsing}")
                },
                {
                    adapter = ext
                    _state.update { s -> s.copy(adapterReady = true) }
                    SpikeLog.add("adapter private-mode permission FAILED: $it")
                },
            )
        }, { SpikeLog.add("adapter install FAILED: $it") })
    }

    private var ublockBaseUrl: String? = null

    private val backgroundDelegate = object : WebExtension.MessageDelegate {
        override fun onConnect(port: WebExtension.Port) {
            backgroundPort = port
            port.setDelegate(object : WebExtension.PortDelegate {
                override fun onPortMessage(message: Any, port: WebExtension.Port) {
                    if (message is JSONObject && message.optString("type") == "firstRequestCookies") {
                        val names = message.optJSONArray("names")
                        val list = (0 until (names?.length() ?: 0)).map { names!!.getString(it) }
                        record?.let { if (it.firstRequestCookies == null) it.firstRequestCookies = list }
                        SpikeLog.add("FIRST REQUEST cookies=$list store=${message.optString("storeId")} private=${message.optBoolean("incognito")} consentPreset=${message.optBoolean("presetConsent")}")
                    } else {
                        SpikeLog.add("bg: $message")
                    }
                }

                override fun onDisconnect(port: WebExtension.Port) {
                    if (backgroundPort === port) backgroundPort = null
                }
            })
        }
    }

    // ---- view ----

    fun attachView(geckoView: GeckoView) {
        view = geckoView
        session?.let { geckoView.setSession(it) }
    }

    fun detachView(geckoView: GeckoView) {
        if (view !== geckoView) return
        geckoView.releaseSession()
        view = null
        // Keep the page running without a view; this is what background playback relies on.
        session?.setActive(true)
    }

    // ---- sessions ----

    fun start(
        videoId: String,
        mode: IsolationMode,
        codecs: CodecMode = CodecMode.ANY,
        audio: AudioPref = AudioPref.ORIGINAL,
    ) {
        finish()
        val adapterExt = adapter
        if (adapterExt == null) {
            SpikeLog.add("start refused: adapter extension not ready yet")
            return
        }
        val contextId = "play-${UUID.randomUUID()}"
        val settingsBuilder = GeckoSessionSettings.Builder()
            .usePrivateMode(mode == IsolationMode.PRIVATE)
            .userAgentMode(GeckoSessionSettings.USER_AGENT_MODE_DESKTOP)
            .viewportMode(GeckoSessionSettings.VIEWPORT_MODE_DESKTOP)
            .suspendMediaWhenInactive(false)
            .useTrackingProtection(false)
        if (mode == IsolationMode.CONTEXT) settingsBuilder.contextId(contextId)
        val newSession = GeckoSession(settingsBuilder.build())
        val newRecord = PlayRecord(++playCounter, videoId, mode)

        newSession.progressDelegate = object : GeckoSession.ProgressDelegate {
            override fun onPageStart(session: GeckoSession, url: String) {
                if (newRecord.pageStartMs == null) newRecord.pageStartMs = newRecord.sinceStart()
                SpikeLog.add("page start +${newRecord.sinceStart()} ms: ${url.take(90)}")
            }

            override fun onPageStop(session: GeckoSession, success: Boolean) {
                SpikeLog.add("page stop +${newRecord.sinceStart()} ms, success=$success")
            }
        }
        newSession.navigationDelegate = object : GeckoSession.NavigationDelegate {
            override fun onLocationChange(
                session: GeckoSession,
                url: String?,
                perms: MutableList<ContentPermission>,
                hasUserGesture: Boolean,
            ) {
                if (url != null && "consent." in url) newRecord.consent = "redirect"
            }
        }
        newSession.contentDelegate = object : GeckoSession.ContentDelegate {
            override fun onCrash(session: GeckoSession) = SpikeLog.add("CONTENT PROCESS CRASHED")
            override fun onKill(session: GeckoSession) = SpikeLog.add("CONTENT PROCESS KILLED")
        }
        newSession.permissionDelegate = object : PermissionDelegate {
            override fun onContentPermissionRequest(session: GeckoSession, perm: ContentPermission): GeckoResult<Int> {
                val autoplay = perm.permission == PermissionDelegate.PERMISSION_AUTOPLAY_AUDIBLE ||
                    perm.permission == PermissionDelegate.PERMISSION_AUTOPLAY_INAUDIBLE
                return GeckoResult.fromValue(if (autoplay) ContentPermission.VALUE_ALLOW else ContentPermission.VALUE_DENY)
            }
        }
        newSession.mediaSessionDelegate = object : MediaSession.Delegate {
            override fun onActivated(session: GeckoSession, mediaSession: MediaSession) {
                geckoMedia = mediaSession
                SpikeLog.add("gecko media session activated +${newRecord.sinceStart()} ms")
            }

            override fun onDeactivated(session: GeckoSession, mediaSession: MediaSession) {
                if (geckoMedia === mediaSession) geckoMedia = null
                SpikeLog.add("gecko media session deactivated")
            }

            override fun onMetadata(session: GeckoSession, mediaSession: MediaSession, meta: MediaSession.Metadata) {
                SpikeLog.add("gecko metadata: title=${meta.title} artist=${meta.artist}")
            }

            override fun onPlay(session: GeckoSession, mediaSession: MediaSession) = setPlaying(true)
            override fun onPause(session: GeckoSession, mediaSession: MediaSession) = setPlaying(false)
        }
        newSession.webExtensionController.setMessageDelegate(
            adapterExt,
            object : WebExtension.MessageDelegate {
                override fun onConnect(port: WebExtension.Port) {
                    contentPort = port
                    port.setDelegate(object : WebExtension.PortDelegate {
                        override fun onPortMessage(message: Any, port: WebExtension.Port) {
                            if (message is JSONObject && session === newSession) onContentMessage(newRecord, message)
                        }

                        override fun onDisconnect(port: WebExtension.Port) {
                            if (contentPort === port) contentPort = null
                        }
                    })
                }
            },
            "veneer",
        )

        session = newSession
        sessionContextId = if (mode == IsolationMode.CONTEXT) contextId else null
        record = newRecord
        _state.update {
            it.copy(sessionOpen = true, videoId = videoId, title = "", channel = "", playing = false,
                positionSec = 0.0, durationSec = 0.0, rate = 1f, adShowing = false)
        }
        SpikeLog.add("=== play #${newRecord.number} $videoId mode=$mode codecs=$codecs audio=$audio uBO=${_state.value.ublockEnabled} consentPreset=${_state.value.presetConsent} ===")
        newSession.open(runtime)
        view?.setSession(newSession)
        newSession.setActive(true)
        val options = listOfNotNull(codecs.fragment?.let { "codecs:$it" }, audio.fragment?.let { "audio:$it" })
        val fragment = if (options.isEmpty()) "" else "#veneer=" + options.joinToString(",")
        newSession.loadUri("https://www.youtube.com/watch?v=$videoId$fragment")
        publish()
    }

    /** Counts the session's cookies while it is still open, then ends it. */
    fun close() {
        if (session == null) return
        scope.launch { closeWithCookieCount() }
    }

    private suspend fun closeWithCookieCount() {
        val rec = record ?: return finish()
        sendBackground(JSONObject().put("cmd", "cookieCount").put("tag", "before close of play #${rec.number}"))
        delay(COOKIE_COUNT_WAIT_MS)
        if (record === rec) finish()
    }

    /** Ends the current play, wipes its data and logs its measurements. */
    fun finish() {
        val oldSession = session ?: return
        val oldRecord = record
        view?.releaseSession()
        oldSession.close()
        sessionContextId?.let { runtime.storageController.clearDataForSessionContext(it) }
        session = null
        sessionContextId = null
        contentPort = null
        geckoMedia = null
        record = null
        if (oldRecord != null) {
            finished += oldRecord
            SpikeLog.add("PLAY ${oldRecord.toJson()}")
            sendBackground(JSONObject().put("cmd", "cookieCount").put("tag", "after play #${oldRecord.number}"))
        }
        _state.update { it.copy(sessionOpen = false, playing = false, adShowing = false) }
        publish()
    }

    private fun onContentMessage(rec: PlayRecord, msg: JSONObject) {
        when (msg.optString("type")) {
            "hello" -> {
                if (rec.scriptMs == null) rec.scriptMs = rec.sinceStart()
                rec.userAgent = msg.optString("ua")
                SpikeLog.add("script +${rec.sinceStart()} ms ua=${msg.optString("ua")} viewport=${msg.optInt("w")}x${msg.optInt("h")}")
                command("isolate") { put("on", _state.value.isolated) }
            }
            "meta" -> {
                val meta = msg.optJSONObject("meta") ?: return
                if (rec.metaMs == null) rec.metaMs = rec.sinceStart()
                rec.playability = meta.optString("playability").ifEmpty { null }
                rec.playabilityReason = meta.optString("playabilityReason").ifEmpty { null }
                rec.visitorData = meta.optString("visitorData").ifEmpty { null }
                if (meta.has("adPlacements")) rec.adPlacements = meta.optInt("adPlacements")
                _state.update { it.copy(title = meta.optString("title"), channel = meta.optString("channel")) }
                SpikeLog.add("meta +${rec.sinceStart()} ms: $meta")
                publish()
            }
            "video" -> {
                val ev = msg.optString("ev")
                val ad = msg.optBoolean("ad")
                if (ev == "playing") {
                    if (rec.firstPlayingMs == null) rec.firstPlayingMs = rec.sinceStart()
                    if (!ad && rec.contentPlayingMs == null) rec.contentPlayingMs = rec.sinceStart()
                }
                SpikeLog.add("video $ev +${rec.sinceStart()} ms pos=${"%.1f".format(msg.optDouble("pos"))} rate=${msg.optDouble("rate")} ad=$ad")
                if (ev == "ended") SpikeLog.add("ENDED: the app's queue would load the next item here")
                applyTime(msg)
            }
            "time" -> applyTime(msg)
            "ad" -> {
                val showing = msg.optBoolean("showing")
                if (showing) rec.adsShown++
                _state.update { it.copy(adShowing = showing) }
                SpikeLog.add("AD ${if (showing) "started" else "ended"} +${rec.sinceStart()} ms")
            }
            "consent" -> {
                rec.consent = msg.optString("kind")
                SpikeLog.add("CONSENT seen: ${msg.optString("kind")}")
            }
            "isolation" -> _state.update { it.copy(isolated = msg.optBoolean("on")) }
            "audio" -> SpikeLog.add("AUDIO $msg")
            "resize" -> SpikeLog.add("RESIZE +${rec.sinceStart()} ms ${msg.optInt("w")}x${msg.optInt("h")} at ${"%.1f".format(msg.optDouble("pos"))} s")
            "stats" -> {
                val stats = msg.optJSONObject("stats")
                SpikeLog.add("STATS ${stats?.optJSONObject("summary")} video=${stats?.optJSONObject("video")}")
                SpikeLog.add("stats detail: $stats")
            }
            "autonav" -> {
                val action = msg.optString("action")
                SpikeLog.add("AUTONAV $action ${msg.optString("to")}")
                if (action == "blocked") {
                    rec.autonav = "blocked:${msg.optString("to")}"
                    close()
                } else if (rec.autonav == null) {
                    rec.autonav = action
                }
            }
            else -> SpikeLog.add("content: $msg")
        }
    }

    private fun applyTime(msg: JSONObject) {
        // Non-finite values arrive as null (see content.js); keep the last known ones then.
        val duration = msg.optDouble("dur").takeIf { it.isFinite() }
        val position = msg.optDouble("pos").takeIf { it.isFinite() }
        _state.update {
            it.copy(
                playing = !msg.optBoolean("paused"),
                positionSec = position ?: it.positionSec,
                durationSec = duration ?: it.durationSec,
                rate = msg.optDouble("rate", 1.0).toFloat(),
            )
        }
        publish()
    }

    private fun setPlaying(playing: Boolean) {
        _state.update { it.copy(playing = playing) }
        publish()
    }

    /** Pushes the current state into the Media3 bridge player. */
    private fun publish() {
        val s = _state.value
        bridge.update(
            PlayerSnapshot(
                mediaId = if (s.sessionOpen) s.videoId else null,
                title = s.title,
                artist = s.channel,
                playing = s.playing,
                positionMs = (s.positionSec * 1000).toLong(),
                durationMs = if (s.durationSec > 0) (s.durationSec * 1000).toLong() else C.TIME_UNSET,
                rate = s.rate,
            ),
        )
    }

    // ---- commands ----

    fun command(cmd: String, fill: JSONObject.() -> Unit = {}) {
        val port = contentPort
        if (port == null) {
            SpikeLog.add("command '$cmd' dropped: page script not connected")
            return
        }
        port.postMessage(JSONObject().put("cmd", cmd).apply(fill))
    }

    private fun sendBackground(message: JSONObject) {
        backgroundPort?.postMessage(message) ?: SpikeLog.add("background script not connected")
    }

    override fun play() = command("play")
    override fun pause() = command("pause")
    override fun seekTo(positionMs: Long) = command("seek") { put("to", positionMs / 1000.0) }
    override fun setRate(rate: Float) = command("speed") { put("rate", rate.toDouble()) }
    override fun stop() = close()

    fun seekBy(seconds: Int) = command("seekBy") { put("by", seconds) }

    fun togglePlay() = if (_state.value.playing) pause() else play()
    fun setQuality(quality: String) {
        command("quality") { put("q", quality) }
        val rec = record ?: return
        // Read back what actually plays once YouTube has switched streams.
        scope.launch {
            for (wait in listOf(8_000L, 12_000L)) {
                delay(wait)
                if (record !== rec) return@launch
                SpikeLog.add("stats after quality=$quality:")
                requestStats()
            }
        }
    }
    fun requestStats() = command("stats")
    fun setIsolated(on: Boolean) {
        _state.update { it.copy(isolated = on) }
        if (contentPort != null) command("isolate") { put("on", on) }
    }

    fun countCookies() = sendBackground(JSONObject().put("cmd", "cookieCount").put("tag", "manual"))

    fun setPresetConsent(on: Boolean) {
        _state.update { it.copy(presetConsent = on) }
        sendBackground(JSONObject().put("cmd", "presetConsent").put("on", on))
    }

    /** Switches uBlock Origin off and on, to compare ad behaviour with and without it. */
    fun setUblockEnabled(on: Boolean) {
        val ext = ublock ?: return SpikeLog.add("uBO not installed")
        val controller = runtime.webExtensionController
        val result = if (on) controller.enable(ext, WebExtensionController.EnableSource.USER)
        else controller.disable(ext, WebExtensionController.EnableSource.USER)
        result.accept(
            { updated ->
                if (updated != null) ublock = updated
                _state.update { it.copy(ublockEnabled = updated?.metaData?.enabled ?: on) }
                SpikeLog.add("uBO enabled=${updated?.metaData?.enabled}")
            },
            { SpikeLog.add("uBO enable/disable FAILED: $it") },
        )
    }

    /** Opens uBlock Origin's own dashboard, to inspect filter lists and their update times. */
    fun openUblockDashboard() {
        val base = ublockBaseUrl
        if (base == null) {
            SpikeLog.add("uBO not installed, no dashboard")
            return
        }
        finish()
        val dashboard = GeckoSession(GeckoSessionSettings.Builder().build())
        session = dashboard
        _state.update { it.copy(sessionOpen = true, videoId = null, title = "uBlock Origin dashboard", channel = "") }
        dashboard.open(runtime)
        view?.setSession(dashboard)
        dashboard.loadUri("${base}dashboard.html#3p-filters.html")
    }

    // ---- batch measurement (spike 5) ----

    fun runBatch(videoIds: List<String>, plays: Int, mode: IsolationMode, codecs: CodecMode, audio: AudioPref) {
        if (videoIds.isEmpty() || batchJob?.isActive == true) return
        batchJob = scope.launch {
            val firstIndex = finished.size
            SpikeLog.add("##### start-time test: $plays plays, mode=$mode codecs=$codecs audio=$audio uBO=${_state.value.ublockEnabled} #####")
            for (i in 0 until plays) {
                _state.update { it.copy(batch = "${i + 1}/$plays") }
                start(videoIds[i % videoIds.size], mode, codecs, audio)
                val rec = record ?: break
                var waited = 0L
                while (rec.contentPlayingMs == null && waited < PLAY_TIMEOUT_MS) {
                    delay(250)
                    waited += 250
                    if (waited == AUTOPLAY_NUDGE_MS && rec.firstPlayingMs == null) command("play")
                }
                if (rec.contentPlayingMs != null) delay(WATCH_MS)
                closeWithCookieCount()
                delay(PAUSE_BETWEEN_PLAYS_MS)
            }
            summarise(finished.drop(firstIndex), mode)
            _state.update { it.copy(batch = null) }
        }
    }

    fun cancelBatch() {
        batchJob?.cancel()
        _state.update { it.copy(batch = null) }
    }

    private fun summarise(records: List<PlayRecord>, mode: IsolationMode) {
        val times = records.mapNotNull { it.contentPlayingMs }.sorted()
        val summary = JSONObject()
            .put("mode", mode.name)
            .put("plays", records.size)
            .put("played", times.size)
            .put("startMsMin", times.firstOrNull() ?: JSONObject.NULL)
            .put("startMsMedian", times.getOrNull(times.size / 2) ?: JSONObject.NULL)
            .put("startMsMax", times.lastOrNull() ?: JSONObject.NULL)
            .put("consentSeen", records.count { it.consent != null })
            .put("playsWithLeftoverCookies", records.count { r -> r.firstRequestCookies.orEmpty().any { it != "SOCS" } })
            .put("notPlayable", records.count { it.playability != null && it.playability != "OK" })
            .put("reasons", records.mapNotNull { it.playabilityReason }.distinct().joinToString(" | "))
            .put("playsWithAds", records.count { it.adsShown > 0 })
            .put("distinctVisitors", records.mapNotNull { it.visitorData }.distinct().size)
            .put("ublock", _state.value.ublockVersion ?: "none")
        SpikeLog.add("SUMMARY $summary")
    }

    companion object {
        private const val UBLOCK_URI = "resource://android/assets/extensions/ublock/"
        private const val UBLOCK_ID = "uBlock0@raymondhill.net"
        private const val ADAPTER_URI = "resource://android/assets/extensions/veneer/"
        private const val ADAPTER_ID = "adapter@veneer.gthclde.github.io"
        private const val PLAY_TIMEOUT_MS = 40_000L
        private const val AUTOPLAY_NUDGE_MS = 6_000L
        private const val WATCH_MS = 8_000L
        private const val PAUSE_BETWEEN_PLAYS_MS = 1_500L
        private const val COOKIE_COUNT_WAIT_MS = 600L

        fun get(context: Context): PlaybackEngine = (context.applicationContext as VeneerApp).engine
    }
}
