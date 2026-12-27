package io.github.gthclde.veneer.player

import android.os.SystemClock
import io.github.gthclde.veneer.diagnostics.DebugLog
import org.json.JSONObject
import org.mozilla.geckoview.GeckoResult
import org.mozilla.geckoview.GeckoSession
import org.mozilla.geckoview.GeckoSession.PermissionDelegate
import org.mozilla.geckoview.GeckoSession.PermissionDelegate.ContentPermission
import org.mozilla.geckoview.GeckoSessionSettings
import org.mozilla.geckoview.WebExtension
import java.util.Locale

/** What the adapter reports from the page, already typed. */
sealed interface PageEvent {
    /** The page's own data: what is known about the video and whether it may play. */
    data class Metadata(
        val videoId: String?,
        val title: String?,
        val channelName: String?,
        val channelId: String?,
        val lengthSeconds: Long?,
        val isLive: Boolean,
        val playability: Playability,
        val details: VideoDetails?,
    ) : PageEvent

    /** [atLiveHead]: for live streams, whether playback is at the live edge; null for other videos. */
    data class Progress(val positionSec: Double?, val durationSec: Double?, val rate: Float, val paused: Boolean, val atLiveHead: Boolean? = null) : PageEvent
    data class Started(val positionSec: Double?) : PageEvent
    data object Ended : PageEvent

    /** YouTube moved to another video or page on its own; the app's queue takes over. */
    data class LeftVideo(val reason: String) : PageEvent
    data class AdShowing(val showing: Boolean) : PageEvent
    data class ConsentShown(val kind: String) : PageEvent

    /** The page is gone (Gecko's content process crashed or was killed by Android). */
    data class Died(val reason: String) : PageEvent

    /**
     * What YouTube actually plays ("720p", [level] its step) and which steps it offers for this
     * video on this phone, read back from the player at the start and after a quality request.
     */
    data class QualityPlaying(val label: String?, val level: VideoQuality?, val available: List<VideoQuality>) : PageEvent

    /** The size of the video picture, whenever it is known or changes (in pixels). */
    data class VideoSize(val width: Int, val height: Int) : PageEvent

    /** The subtitles YouTube really shows ([lang] null: none), whenever that changes. */
    data class CaptionsShowing(val lang: String?, val kind: String?, val name: String?) : PageEvent
}

/**
 * One video in one private Gecko session (brainstorm Q5). Never reused: the next video gets a
 * new session, opened only after this one is closed and its data is gone.
 */
class PlaySession(
    private val host: GeckoHost,
    private val adapter: WebExtension,
    val videoId: String,
    private val onEvent: (PlaySession, PageEvent) -> Unit,
) {
    val gecko: GeckoSession = GeckoSession(
        GeckoSessionSettings.Builder()
            .usePrivateMode(true)
            .userAgentMode(GeckoSessionSettings.USER_AGENT_MODE_DESKTOP)
            .viewportMode(GeckoSessionSettings.VIEWPORT_MODE_DESKTOP)
            .suspendMediaWhenInactive(false)
            .useTrackingProtection(false)
            .build(),
    )
    private var port: WebExtension.Port? = null
    private var isolated = true
    var closed = false
        private set

    init {
        gecko.permissionDelegate = object : PermissionDelegate {
            override fun onContentPermissionRequest(session: GeckoSession, perm: ContentPermission): GeckoResult<Int> {
                val autoplay = perm.permission == PermissionDelegate.PERMISSION_AUTOPLAY_AUDIBLE ||
                    perm.permission == PermissionDelegate.PERMISSION_AUTOPLAY_INAUDIBLE
                return GeckoResult.fromValue(if (autoplay) ContentPermission.VALUE_ALLOW else ContentPermission.VALUE_DENY)
            }
        }
        gecko.contentDelegate = object : GeckoSession.ContentDelegate {
            override fun onCrash(session: GeckoSession) = died("content process crashed")
            override fun onKill(session: GeckoSession) = died("content process killed")
        }
        gecko.webExtensionController.setMessageDelegate(
            adapter,
            object : WebExtension.MessageDelegate {
                override fun onConnect(port: WebExtension.Port) {
                    this@PlaySession.port = port
                    port.setDelegate(object : WebExtension.PortDelegate {
                        override fun onPortMessage(message: Any, port: WebExtension.Port) {
                            if (message is JSONObject && !closed) handle(message)
                        }

                        override fun onDisconnect(port: WebExtension.Port) {
                            if (this@PlaySession.port === port) this@PlaySession.port = null
                        }
                    })
                }
            },
            "veneer",
        )
    }

    private fun died(reason: String) {
        DebugLog.add("$reason ($videoId)")
        port = null
        if (!closed) onEvent(this, PageEvent.Died(reason))
    }

    /** True while the page's adapter can be reached; commands sent otherwise go nowhere. */
    val connected: Boolean get() = port != null && !closed

    /**
     * [audio]: what the adapter looks for, in order ("original+de"); null keeps YouTube's choice.
     * [quality]: the quality to start at (issue #90), set before YouTube picks its first stream;
     * null leaves YouTube's automatic choice.
     */
    fun open(startSeconds: Long?, audio: String?, quality: QualityTarget?) {
        gecko.open(host.runtime)
        gecko.setActive(true)
        gecko.loadUri(watchUrl(videoId, startSeconds, audio, quality))
    }

    fun close() {
        if (closed) return
        closed = true
        port = null
        gecko.close()
    }

    private fun command(cmd: String, fill: JSONObject.() -> Unit = {}) {
        port?.postMessage(JSONObject().put("cmd", cmd).apply(fill))
    }

    fun play() = command("play")
    fun pause() = command("pause")
    fun seekTo(seconds: Double) = command("seek") { put("to", seconds) }
    fun seekBy(seconds: Double) = command("seekBy") { put("by", seconds) }

    /** Live streams: back to the live edge. */
    fun seekLive() = command("seekLive")
    fun setRate(rate: Float) = command("speed") { put("rate", rate.toDouble()) }
    /** "q" is the highest and "min" the lowest quality wanted; adapters before 0.36 know only "q". */
    fun setQuality(target: QualityTarget) = command("quality") {
        put("q", target.max.youtubeName)
        put("min", target.min.youtubeName)
    }

    /** Subtitles in [lang] ("asr" [kind] for generated ones), or off with null. */
    fun setCaptions(lang: String?, kind: String?) = command("captions") {
        put("lang", lang ?: JSONObject.NULL)
        put("kind", kind ?: JSONObject.NULL)
    }
    fun requestStats() = command("stats")

    /**
     * Puts the page back to its top left (the view's scroll and the page's own) and has the
     * adapter log where the player sits; [reason] goes into the log.
     */
    fun resetViewport(reason: String) {
        gecko.panZoomController.scrollToTop()
        command("viewport") { put("reason", reason) }
    }

    /** Whether only the player is shown (the normal case), not the whole page. */
    val isIsolated: Boolean get() = isolated

    /** Player only (normal) or the whole page (fallback for states the adapter does not know). */
    fun setIsolated(on: Boolean) {
        isolated = on
        command("isolate") { put("on", on) }
    }

    private fun handle(msg: JSONObject) {
        val event: PageEvent? = when (msg.optString("type")) {
            "hello" -> {
                // WebAuthn should be off (GeckoHost); if a page can still reach it, say so.
                if (msg.optBoolean("webauthn")) DebugLog.add("warning: WebAuthn is available to the page")
                command("isolate") { put("on", isolated) }
                null
            }
            "meta" -> msg.optJSONObject("meta")?.let(::metadata)
            "video" -> when (msg.optString("ev")) {
                "playing" -> {
                    logStallEnd(msg)
                    PageEvent.Started(msg.finite("pos"))
                }
                "waiting" -> {
                    // The player ran out of data: the picture stops and the sound drops out
                    // (issue #9). Logged with its length when it plays again.
                    if (waitingSince == 0L) waitingSince = SystemClock.elapsedRealtime()
                    progress(msg)
                }
                "pause", "seeked" -> {
                    waitingSince = 0L
                    progress(msg)
                }
                "ended" -> PageEvent.Ended
                "error" -> {
                    DebugLog.add("media error: $msg")
                    progress(msg)
                }
                else -> progress(msg)
            }
            "time" -> progress(msg)
            "ad" -> PageEvent.AdShowing(msg.optBoolean("showing"))
            "consent" -> PageEvent.ConsentShown(msg.optString("kind"))
            "autonav" -> when (msg.optString("action")) {
                "blocked" -> PageEvent.LeftVideo("YouTube moved to ${msg.optString("to")}")
                "left-watch-page" -> PageEvent.LeftVideo("YouTube left the watch page")
                else -> {
                    DebugLog.add("autonav: $msg")
                    null
                }
            }
            "quality" -> {
                DebugLog.add("quality: $msg")
                if (msg.has("actual")) {
                    val actual = msg.stringOrNull("actual")
                    val names = msg.optJSONArray("available")?.let { list -> (0 until list.length()).map { list.optString(it) } }.orEmpty()
                    // YouTube's own answer names what it is loading, which can be a minute
                    // ahead of the picture (owner's report: "1080p" over a blurry picture).
                    // The size of the picture says what is on screen.
                    val loading = VideoQuality.fromYoutubeName(actual)
                    val shown = VideoQuality.ofPicture(msg.optInt("w"), msg.optInt("h")) ?: loading
                    PageEvent.QualityPlaying(
                        // YouTube's label says more ("1080p60"), so it is kept where it fits.
                        label = msg.stringOrNull("label").takeIf { shown == loading } ?: shown?.label,
                        level = shown,
                        available = names.mapNotNull(VideoQuality::fromYoutubeName),
                    )
                } else {
                    null
                }
            }
            "resize" -> {
                val width = msg.optInt("w")
                val height = msg.optInt("h")
                DebugLog.add("video size ${width}x$height")
                if (width > 0 && height > 0) PageEvent.VideoSize(width, height) else null
            }
            "captionsShowing" -> {
                DebugLog.add("captions showing: $msg")
                PageEvent.CaptionsShowing(msg.stringOrNull("lang"), msg.stringOrNull("kind"), msg.stringOrNull("name"))
            }
            "stats", "audio", "error", "captions", "viewport", "isolation", "navigate" -> {
                DebugLog.add("${msg.optString("type")}: $msg")
                null
            }
            else -> null
        }
        if (event != null) onEvent(this, event)
    }

    private fun metadata(meta: JSONObject): PageEvent.Metadata {
        val details = VideoDetails.fromPage(meta)
        val comments = details?.comments?.let { if (it.canLoad) "comments ${it.countText ?: "?"}" else "no comments (${it.message})" } ?: "no comment section"
        val likes = when {
            details?.likeCount != null -> "likes ${details.likeCount} (${details.likeSource})"
            details?.likeText != null -> "likes ${details.likeText} (${details.likeSource})"
            else -> "no likes"
        }
        DebugLog.add("meta $videoId: ${details?.chapters?.size ?: 0} chapters, ${details?.related?.size ?: 0} related, $comments, $likes")
        return metadataEvent(meta, details)
    }

    private fun metadataEvent(meta: JSONObject, details: VideoDetails?) = PageEvent.Metadata(
        videoId = meta.stringOrNull("videoId"),
        title = meta.stringOrNull("title"),
        channelName = meta.stringOrNull("channel"),
        channelId = meta.stringOrNull("channelId"),
        lengthSeconds = meta.optLong("lengthSeconds").takeIf { it > 0 },
        isLive = meta.optBoolean("isLive"),
        playability = Playability.classify(meta.stringOrNull("playability"), meta.stringOrNull("playabilityReason")),
        details = details,
    )

    /** When the player last started waiting for data; 0 while it is not. */
    private var waitingSince = 0L

    private var playedOnce = false

    private fun logStallEnd(msg: JSONObject) {
        val first = !playedOnce
        playedOnce = true
        val since = waitingSince.takeIf { it > 0 } ?: return
        waitingSince = 0L
        val seconds = "%.1f".format(Locale.ROOT, (SystemClock.elapsedRealtime() - since) / 1000.0)
        DebugLog.add(
            if (first) "video buffered $seconds s before starting"
            else "video stalled $seconds s at ${"%.1f".format(Locale.ROOT, msg.optDouble("pos"))} s",
        )
    }

    private fun progress(msg: JSONObject) = PageEvent.Progress(
        positionSec = msg.finite("pos"),
        durationSec = msg.finite("dur"),
        rate = msg.optDouble("rate", 1.0).toFloat(),
        paused = msg.optBoolean("paused"),
        atLiveHead = if (msg.has("head")) msg.optBoolean("head") else null,
    )

    private fun JSONObject.finite(key: String): Double? = optDouble(key).takeIf { it.isFinite() }
    private fun JSONObject.stringOrNull(key: String): String? = optString(key).takeIf { has(key) && !isNull(key) && it.isNotEmpty() }
}

/** The watch page with the adapter's settings in the fragment (read by content.js, `launch`). */
internal fun watchUrl(videoId: String, startSeconds: Long?, audio: String?, quality: QualityTarget?): String {
    val start = startSeconds?.takeIf { it > 0 }?.let { "&t=${it}s" }.orEmpty()
    val options = listOfNotNull(audio?.let { "audio:$it" }, quality?.let { "quality:${it.max.youtubeName}" }, quality?.takeUnless { it.fixed }?.let { "qualitymin:${it.min.youtubeName}" })
    val fragment = if (options.isEmpty()) "" else "#veneer=" + options.joinToString(",")
    return "https://www.youtube.com/watch?v=$videoId$start$fragment"
}
