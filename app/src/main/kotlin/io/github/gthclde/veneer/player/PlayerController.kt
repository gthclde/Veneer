package io.github.gthclde.veneer.player

import android.os.Looper
import androidx.annotation.VisibleForTesting
import androidx.media3.common.Player
import io.github.gthclde.veneer.data.db.VideoEntity
import io.github.gthclde.veneer.data.repo.HistoryRepository
import io.github.gthclde.veneer.diagnostics.DebugLog
import io.github.gthclde.veneer.diagnostics.ProcessCpu
import io.github.gthclde.veneer.playback.GeckoBridgePlayer
import io.github.gthclde.veneer.playback.PlayerCommands
import io.github.gthclde.veneer.playback.PlayerSnapshot
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.mozilla.geckoview.GeckoView

/** Repeat (issue #77): nothing, the whole queue, or the playing video. */
enum class RepeatMode {
    Off, All, One;

    /** The next mode for a repeat button that steps through them. */
    val next: RepeatMode get() = entries[(ordinal + 1) % entries.size]
}

data class PlayerState(
    val queue: PlayQueue = PlayQueue(),
    val repeat: RepeatMode = RepeatMode.Off,
    val phase: Phase = Phase.Idle,
    val title: String? = null,
    val channelName: String? = null,
    val channelId: String? = null,
    val positionSec: Double = 0.0,
    val durationSec: Double = 0.0,
    val rate: Float = 1f,
    val adShowing: Boolean = false,
    val blockedBy: Playability? = null,
    /** Auto: YouTube chooses the quality up to [qualityMax]; off: [qualityMax] is played. */
    val qualityAuto: Boolean = true,
    /** The user's maximum for the network in use. */
    val qualityMax: VideoQuality = VideoQuality.highest,
    /** On mobile data: [qualityMax] is the maximum for mobile data. */
    val qualityOnMobile: Boolean = false,
    /** Description, chapters and related videos of the current video, once the page has them. */
    val details: VideoDetails? = null,
    /** The subtitles shown, null when off. */
    val captions: CaptionTrack? = null,
    /** What YouTube actually plays ("720p"), read back after a quality request. */
    val playingQuality: String? = null,
    /** The step YouTube plays, and the steps it offers for this video (empty: not known yet). */
    val playingLevel: VideoQuality? = null,
    val availableQualities: List<VideoQuality> = emptyList(),
    /** A live stream on air: no length, no resume position; the controls show "LIVE". */
    val isLive: Boolean = false,
    /** For a live stream: playing at the live edge (not behind after a pause or a seek back). */
    val atLiveHead: Boolean = true,
    /**
     * The video is taller than wide (Shorts and other vertical videos): full screen is then
     * upright. Kept from one video to the next until the next one's size is known, so a queue
     * of Shorts does not turn the screen sideways in between.
     */
    val verticalVideo: Boolean = false,
    /**
     * Counts "play now" requests (Play, a shared link). Each new value opens the player sheet;
     * adding to the queue or moving through it does not.
     */
    val playRequests: Int = 0,
    /**
     * The queue that "Clear queue" or the mini bar's close button just emptied, its current
     * video set to continue where it was: what Undo brings back (issue #59). Null once it is
     * restored, forgotten, or something else is played.
     */
    val clearedQueue: PlayQueue? = null,
) {
    val isPlaying get() = phase == Phase.Playing
}

/**
 * Plays the app-owned queue through YouTube's own player in a hidden Gecko session, one fresh
 * private session per video (brainstorm Q5, Q6), and mirrors it into Media3 for the system's
 * media controls. Lives as long as the process.
 */
class PlayerController(
    private val host: GeckoHost,
    private val history: HistoryRepository,
    private val settings: AppSettings,
    /** True while the device uses a metered connection (mobile data), for the data saver. */
    private val metered: StateFlow<Boolean> = MutableStateFlow(false),
    /** Reads the app's CPU use for the background log (issue #7); null in tests. */
    private val processCpu: ProcessCpu? = null,
    /** Whether the device has a network at all (NetworkWatch). */
    private val online: StateFlow<Boolean> = MutableStateFlow(true),
) : PlayerCommands {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val _state = MutableStateFlow(PlayerState())

    /**
     * Told whether videos start, so a downloaded adapter update under which they do not can be
     * dropped (AdapterUpdates): [onVideoStarted] on every start, [onVideoFailed] when a page
     * had to be shown because nothing played or its data was not understood.
     */
    var onVideoStarted: () -> Unit = {}
    var onVideoFailed: (String) -> Unit = {}
    val state: StateFlow<PlayerState> = _state

    private val bridge = GeckoBridgePlayer(Looper.getMainLooper(), this)

    /** The Media3 view of the player, for the MediaSession. */
    val player: Player get() = bridge

    /** Asked for every play (true) or pause from the system controls; false: not followed. */
    /** Who sent a command from the system's side, for the log ([PlaybackService] sets it). */
    var commandSender: (() -> String)?
        get() = bridge.sender
        set(value) {
            bridge.sender = value
        }

    var followOutside: ((play: Boolean) -> Boolean)?
        get() = bridge.followOutside
        set(value) {
            bridge.followOutside = value
        }

    private val uids = AtomicLong()
    private var session: PlaySession? = null
    private var view: GeckoView? = null
    private var loadJob: Job? = null
    /** A pause by an interruption, to go back a little when playback goes on (issue #21). */
    private val interruption = Interruption()
    /** What to do when a video does not play as it should ([Recovery]), and its one timer. */
    private var recovery = Recovery()
    private var recoveryTimer: Job? = null

    // Below the fields it uses: the first value arrives while the controller is being built.
    init {
        scope.launch {
            // Only a network that comes back counts, not the one there at the start.
            online.drop(1).filter { it }.collect {
                if (_state.value.phase == Phase.Offline) {
                    // The video that was waiting for the network loads by itself.
                    DebugLog.add("back online: loading again")
                    reload()
                } else {
                    onRecovery(Recovery.Event.NetworkBack, "back online while loading")
                }
            }
        }
    }

    // Per load of the current item.
    private var metadata: PageEvent.Metadata? = null
    private var historyRecorded = false
    private var lastPositionSaveAt = 0L
    /** Where this load was asked to start; kept while it plays, for loading it again. */
    private var requestedStartSeconds: Long? = null
    private var inBackground = false
    /** Video quality: what is asked of YouTube, and when ([QualityState]). */
    private var quality = QualityState(
        auto = settings.qualityAuto,
        maxUnmetered = settings.maxQuality,
        maxMetered = settings.maxQualityMobile,
        metered = metered.value,
        lowerInBackground = settings.lowerQualityInBackground,
    )
    private var awayJob: Job? = null
    private var returnJob: Job? = null

    // The user's subtitle choice for one queue entry; kept when a dead page is brought back.
    private var captionsChoiceFor: Long? = null
    private var captionsChoice: CaptionTrack? = null

    init {
        host.onBackgroundEvent = { DebugLog.add("background: $it") }
        _state.update { it.copy(repeat = settings.repeatMode) }
        DebugLog.add("repeat at start: ${settings.repeatMode}")
        onQuality(QualityState.Event.NetworkChanged(metered.value))
        scope.launch { metered.collect { onQuality(QualityState.Event.NetworkChanged(it)) } }
    }

    /** Screenshots of the app's screens: shows [state] without loading anything. */
    @VisibleForTesting
    internal fun showForScreenshot(state: PlayerState) {
        _state.value = state
    }

    fun newItem(videoId: String, title: String = "", channelName: String? = null, durationSeconds: Long? = null, startSeconds: Long? = null) =
        QueueItem(uids.incrementAndGet(), videoId, title, channelName, durationSeconds, startSeconds)

    // ---- queue ----

    /**
     * Replaces the queue and plays from [startIndex]; that video resumes where it was left.
     * [shuffle] plays the others in random order (a playlist's "Shuffle"); otherwise shuffle
     * is off, as "Play all" asks for the list's order.
     */
    fun playNow(items: List<QueueItem>, startIndex: Int = 0, shuffle: Boolean = false) {
        if (items.isEmpty()) return
        val marked = items.mapIndexed { i, item -> if (i == startIndex) item.copy(resume = true) else item }
        _state.update {
            it.copy(queue = it.queue.replaced(marked, startIndex, shuffle), playRequests = it.playRequests + 1, clearedQueue = null)
        }
        loadCurrent()
    }

    /**
     * A tapped related video (issue #112): goes into the queue right after the playing one and
     * plays, instead of replacing the queue. Previous goes back to the video that was playing,
     * where it was left, and the rest of the queue still follows.
     */
    fun playRelated(item: QueueItem) {
        val state = _state.value
        if (state.queue.isEmpty) return playNow(listOf(item))
        val left = state.positionSec.toLong().takeIf { it > 0 && !state.isLive }
        DebugLog.add("related video into the queue after position ${state.queue.currentIndex}")
        _state.update {
            val queue = it.queue.resumingAt(left).withNext(listOf(item.copy(resume = true))).next()
            it.copy(queue = queue, playRequests = it.playRequests + 1, clearedQueue = null)
        }
        loadCurrent()
    }

    /** A playlist's "Shuffle": starts with a random video, shuffle on. */
    fun playShuffled(items: List<QueueItem>) {
        if (items.isNotEmpty()) playNow(items, startIndex = items.indices.random(), shuffle = true)
    }

    /** Shuffle on or off while playing (issue #77); the playing video goes on. */
    fun setShuffle(on: Boolean) {
        DebugLog.add("shuffle: ${if (on) "on" else "off"}")
        _state.update { it.copy(queue = if (on) it.queue.shuffledOn() else it.queue.shuffledOff()) }
        publish()
    }

    private val carRepeat = CarRepeat()

    /** Repeat chosen in the app. */
    fun setRepeat(mode: RepeatMode) {
        carRepeat.setInApp()
        applyRepeat(mode)
    }

    /**
     * The Bluetooth audio went away (a car or headphones disconnected): repeat that the car
     * set by itself goes back to what it was ([CarRepeat]).
     */
    fun onBluetoothAudioGone() {
        val back = carRepeat.bluetoothGone() ?: return
        DebugLog.add("Bluetooth audio gone: repeat back to $back, as before the car set it")
        applyRepeat(back)
    }

    private fun applyRepeat(mode: RepeatMode) {
        DebugLog.add("repeat: $mode (was ${_state.value.repeat})")
        settings.repeatMode = mode
        _state.update { it.copy(repeat = mode) }
        publish()
    }

    fun playNext(items: List<QueueItem>) {
        val wasEmpty = _state.value.queue.isEmpty
        _state.update { it.copy(queue = it.queue.withNext(items), clearedQueue = null) }
        if (wasEmpty) loadCurrent() else publish()
    }

    fun enqueue(items: List<QueueItem>) {
        val wasEmpty = _state.value.queue.isEmpty
        _state.update { it.copy(queue = it.queue.withAppended(items), clearedQueue = null) }
        if (wasEmpty) loadCurrent() else publish()
    }

    /** The next video; after the last one, the first again if the whole queue repeats. */
    fun next() {
        val s = _state.value
        moveTo(if (!s.queue.hasNext && s.repeat == RepeatMode.All) s.queue.restarted() else s.queue.next())
    }

    fun previous() = moveTo(_state.value.queue.previous())
    fun skipTo(uid: Long) = moveTo(_state.value.queue.skippedTo(uid))

    fun remove(uid: Long) {
        val before = _state.value.queue
        val after = before.removed(uid)
        _state.update { it.copy(queue = after) }
        when {
            after.isEmpty -> stop()
            before.current?.uid != after.current?.uid -> loadCurrent()
            else -> publish()
        }
    }

    fun move(from: Int, to: Int) {
        _state.update { it.copy(queue = it.queue.moved(from, to)) }
        publish()
    }

    private fun moveTo(target: PlayQueue) {
        if (target.current?.uid == _state.value.queue.current?.uid) return
        _state.update { it.copy(queue = target) }
        loadCurrent()
    }

    /**
     * Stops playback and empties the queue; the player disappears. The queue is kept aside for
     * [restoreQueue] until [forgetClearedQueue] or the next video.
     */
    fun clearQueue() {
        _state.update {
            val kept = it.queue.takeUnless(PlayQueue::isEmpty)
                ?.resumingAt(it.positionSec.toLong().takeIf { at -> at > 0 && !it.isLive })
            it.copy(queue = PlayQueue(), title = null, channelName = null, clearedQueue = kept)
        }
        stop()
    }

    /** Undo of [clearQueue]: the queue is back and its current video continues where it was. */
    fun restoreQueue() {
        val queue = _state.value.clearedQueue ?: return
        _state.update { it.copy(queue = queue, clearedQueue = null) }
        loadCurrent()
    }

    /** The offer to undo [clearQueue] has passed. */
    fun forgetClearedQueue() = _state.update { it.copy(clearedQueue = null) }

    /** Stops playback and closes the session; the queue stays. */
    fun stop() {
        loadJob?.cancel()
        onRecovery(Recovery.Event.Settled)
        scope.launch { closeSession() }
        _state.update { it.copy(phase = it.phase.on(Phase.Event.Stop), positionSec = 0.0, adShowing = false, blockedBy = null) }
        publish()
    }

    /** Loads the current item again in a fresh session, where it was. */
    fun retry() {
        onRecovery(Recovery.Event.AskedAgain)
        reload()
    }

    // ---- playback ----

    override fun play() {
        val current = session
        val state = _state.value
        val phase = state.phase
        val rewind = if (phase == Phase.Paused) {
            interruption.resume(state.queue.current?.uid, liveAtHead = state.isLive && state.atLiveHead)
        } else {
            interruption.clear()
            0.0
        }
        when {
            current == null && phase == Phase.Offline -> reload()
            current == null && phase.playLoads -> loadCurrent()
            // Already on its way and will play by itself. Loading it once more from here lost
            // the place: the position is 0 until the page plays, so a second "play" from the
            // car 2.5 s after the first started the video from the beginning (owner's log,
            // 2026-12-09).
            phase == Phase.Loading -> DebugLog.add("play while loading: already on its way")
            // A long pause in the background can cost the page: Android may kill Gecko's
            // content process, and YouTube's stream links expire after some hours.
            current == null || !current.connected -> onRecovery(Recovery.Event.PageGone, "page gone", rewind)
            else -> {
                if (rewind > 0) {
                    DebugLog.add("going on after an interruption: back ${rewind}s")
                    // Seeked while still paused, so the fade around seeks is not needed.
                    current.seekBy(-rewind)
                }
                current.play()
                if (phase == Phase.Paused) onRecovery(Recovery.Event.PlaySent)
            }
        }
    }

    /**
     * Pauses for something outside the app (another app's sound, unplugged headphones). When
     * playback goes on, it goes on [Interruption.REWIND_SECONDS] earlier.
     */
    fun pauseForInterruption(why: String) {
        val state = _state.value
        val uid = state.queue.current?.uid
        if (state.isPlaying && uid != null) interruption.paused(uid)
        DebugLog.add("$why: pause")
        onRecovery(Recovery.Event.PauseSent)
        session?.pause()
    }

    /** Sends [event] to the [Recovery] machine and does what it says; [why] goes into the log. */
    private fun onRecovery(event: Recovery.Event, why: String = "", rewind: Double = 0.0) {
        val (next, effect) = recovery.on(event)
        recovery = next
        if (next.watch == Recovery.Watch.None || effect == Recovery.Effect.StartTimer) recoveryTimer?.cancel()
        when (effect) {
            Recovery.Effect.StartTimer -> startRecoveryTimer(next.watch)
            Recovery.Effect.Reload -> {
                DebugLog.add("loading again: $why")
                reload(rewind)
            }
            Recovery.Effect.GiveUp -> showPage("not reviving again ($why)")
            Recovery.Effect.NothingPlayed -> {
                showPage(why)
                onVideoFailed("nothing played")
            }
            // Not the adapter's fault: it must not count against an update.
            Recovery.Effect.WaitForNetwork -> offline("$why, no network")
            Recovery.Effect.Block -> block(Playability.BotCheck)
            null -> Unit
        }
    }

    private fun startRecoveryTimer(watch: Recovery.Watch) {
        val starting = watch == Recovery.Watch.Start
        val time = if (starting) FALLBACK_AFTER_MS else PLAY_WATCHDOG_MS
        recoveryTimer = scope.launch {
            delay(time)
            onRecovery(
                Recovery.Event.TimeUp(online = online.value, paused = _state.value.phase == Phase.Paused),
                if (starting) "nothing played after ${time / 1000} s" else "play did not start within ${time / 1000} s",
            )
        }
    }

    /** Loads the current video again in a fresh session, where it was. */
    private fun reload(rewind: Double = 0.0) {
        val item = _state.value.queue.current ?: return
        val place = Recovery.placeToReload(_state.value, requestedStartSeconds, rewind)
        DebugLog.add("again: ${item.videoId} at ${place ?: "its start"}")
        if (place != null) {
            _state.update {
                it.copy(queue = it.queue.updated(item.uid) { q -> q.copy(startSeconds = place, resume = false) })
            }
        }
        loadCurrent()
    }

    override fun pause() {
        interruption.clear()
        onRecovery(Recovery.Event.PauseSent)
        session?.pause()
    }

    fun togglePlay() = if (_state.value.isPlaying) pause() else play()

    override fun seekTo(positionMs: Long) {
        interruption.clear()
        val s = _state.value
        val item = s.queue.current
        // At the end of the queue the page is closed (see onEnded), so there is nothing to seek
        // in: the bar jumped back to the end (owner's report, 2026-12-14). The video is loaded
        // again at that point instead, as Replay loads it from the beginning.
        if (session == null && s.phase == Phase.Ended && item != null) {
            val seconds = positionMs / 1000
            // To the very end: it stays ended, and the bar stays at the end.
            if (s.durationSec > 0 && seconds >= s.durationSec - 1) {
                _state.update { it.copy(positionSec = it.durationSec) }
                return
            }
            DebugLog.add("seek after the end: loading ${item.videoId} again at ${seconds}s")
            _state.update { it.copy(queue = it.queue.updated(item.uid) { q -> q.copy(startSeconds = seconds, resume = false) }) }
            loadCurrent()
            // The bar stays where it was let go, not at 0, until the page tells the position.
            _state.update { it.copy(positionSec = seconds.toDouble()) }
            return
        }
        val current = session ?: return
        // To the very end: the video ends as if it had played there (owner's wish, 2026-12-14),
        // whether or not YouTube's page reports an end after a seek. With repeat on a single
        // video, the page starts it again by itself.
        val replays = s.repeat == RepeatMode.One || (s.repeat == RepeatMode.All && s.queue.items.size <= 1)
        val atEnd = !s.isLive && s.durationSec > 0 && positionMs / 1000.0 >= s.durationSec - 1
        current.seekTo(positionMs / 1000.0)
        if (atEnd && !replays && (s.phase == Phase.Playing || s.phase == Phase.Paused)) {
            DebugLog.add("seek to the end: the video ends")
            _state.update { it.copy(positionSec = it.durationSec) }
            onEnded(current)
        }
    }

    /** Live streams: back to the live edge. */
    fun goLive() {
        interruption.clear()
        session?.seekLive()
    }

    fun seekBy(seconds: Double) {
        interruption.clear()
        val s = _state.value
        // Double tap back after the end of the queue: from the end, as with the seek bar.
        if (session == null && s.phase == Phase.Ended) {
            seekTo(((s.positionSec + seconds).coerceIn(0.0, s.durationSec) * 1000).toLong())
            return
        }
        // Forward over the end: as a seek to the end.
        if (!s.isLive && s.durationSec > 0 && s.positionSec + seconds >= s.durationSec - 1) {
            seekTo((s.durationSec * 1000).toLong())
            return
        }
        session?.seekBy(seconds)
    }

    override fun setRate(rate: Float) {
        session?.setRate(rate)
    }

    override fun skipToIndex(index: Int) {
        val item = _state.value.queue.items.getOrNull(index) ?: return
        skipTo(item.uid)
    }

    override fun stopPlayback() = stop()

    /** Auto on or off, from the player's quality menu or the settings. Kept for the next videos. */
    fun setQualityAuto(on: Boolean) {
        settings.qualityAuto = on
        onQuality(QualityState.Event.AutoSet(on))
    }

    /** Whether the quality goes down after a while in the background. */
    fun setLowerQualityInBackground(on: Boolean) {
        settings.lowerQualityInBackground = on
        onQuality(QualityState.Event.LowerInBackgroundSet(on))
    }

    /**
     * The highest quality for mobile data ([onMobile]) or for the other networks; from the
     * player's menu it is the one for the network in use. Kept for the next videos.
     */
    fun setQualityMax(max: VideoQuality, onMobile: Boolean = quality.metered) {
        if (onMobile) settings.maxQualityMobile = max else settings.maxQuality = max
        onQuality(QualityState.Event.MaxSet(onMobile, max))
    }

    /** The settings were replaced by those of a backup: takes over the ones held here. */
    fun settingsRestored() {
        onQuality(QualityState.Event.AutoSet(settings.qualityAuto))
        onQuality(QualityState.Event.MaxSet(false, settings.maxQuality))
        onQuality(QualityState.Event.MaxSet(true, settings.maxQualityMobile))
        onQuality(QualityState.Event.LowerInBackgroundSet(settings.lowerQualityInBackground))
        setRepeat(settings.repeatMode)
    }

    /** Subtitles for the current video: a track, or off with null (issue #8). */
    fun setCaptions(track: CaptionTrack?) {
        captionsChoiceFor = _state.value.queue.current?.uid
        captionsChoice = track
        session?.setCaptions(track?.languageCode, track?.kind)
        _state.update { it.copy(captions = track) }
    }

    /**
     * On the start of a page: the user's choice for this video if there is one, else the
     * subtitle language from Settings if the video has it (a track made by people first, a
     * generated one if allowed), else off. Always sent, because YouTube turns subtitles on by
     * itself for some videos.
     */
    private fun applyStartCaptions(source: PlaySession) {
        val track = if (captionsChoiceFor == _state.value.queue.current?.uid) captionsChoice else preferredCaptions()
        source.setCaptions(track?.languageCode, track?.kind)
        _state.update { it.copy(captions = track) }
        DebugLog.add("captions at start: ${track?.let { "${it.languageCode}/${it.kind ?: "made by people"}" } ?: "off"}")
    }

    private fun preferredCaptions(): CaptionTrack? {
        val language = settings.subtitleLanguage ?: return null
        val tracks = _state.value.details?.captions.orEmpty().filter { it.languageCode.substringBefore('-') == language }
        return tracks.firstOrNull { !it.autoGenerated } ?: tracks.firstOrNull { settings.autoGeneratedSubtitles }
    }

    /** What YouTube really shows, so the subtitles button never claims something else. */
    private fun onCaptionsShowing(event: PageEvent.CaptionsShowing) {
        val lang = event.lang
        val shown = if (lang == null) {
            null
        } else {
            val tracks = _state.value.details?.captions.orEmpty()
            tracks.firstOrNull { it.languageCode == lang && it.kind == event.kind }
                ?: tracks.firstOrNull { it.languageCode == lang }
                ?: CaptionTrack(lang, event.name ?: lang, event.kind == "asr")
        }
        _state.update { it.copy(captions = shown) }
    }

    /**
     * The app's screen went out of sight (or came back; picture-in-picture counts as visible):
     * video drops to the lowest quality, and the page is taken off the view so Gecko stops
     * drawing a video nobody sees. Gecko's GPU process was once killed by Android for using too
     * much CPU in the background (issue #7). Audio keeps playing: the page stays active.
     */
    fun onAppVisibilityChanged(visible: Boolean) {
        inBackground = !visible
        onQuality(if (visible) QualityState.Event.AppShown else QualityState.Event.AppHidden)
        if (visible) {
            stopCpuLog()
            showSessionOnView()
            // Back from the background, the page was once found scrolled, the video shifted
            // down (owner's report); full screen and back fixed it. Reset it and log where it was.
            session?.resetViewport("back in the foreground")
        } else {
            if (!settings.drawInBackground) takeSessionOffView()
            startCpuLog()
        }
    }

    /** Puts the page back at its top left and logs where it was ([reason] goes into the log). */
    fun resetViewport(reason: String) {
        session?.resetViewport(reason)
    }

    private var pipExitJob: Job? = null

    /**
     * Back from picture-in-picture, the video was found shifted down, the top of the player
     * black (owner's screenshot, 2026-12-04; turning the phone fixed it). The page is put back
     * at its top left once the window has its full size again, and once more after the window
     * animation; the log says whether it was off.
     */
    fun onPictureInPictureChanged(inPictureInPicture: Boolean) {
        pipExitJob?.cancel()
        if (inPictureInPicture) return
        pipExitJob = scope.launch {
            delay(PIP_EXIT_FIRST_CHECK_MS)
            session?.resetViewport("back from picture-in-picture")
            delay(PIP_EXIT_SECOND_CHECK_MS)
            session?.resetViewport("back from picture-in-picture, after the animation")
        }
    }

    /** Puts the current page on the view, unless the app is in the background and must not draw. */
    private fun showSessionOnView() {
        val target = view ?: return
        val current = session ?: return
        if (inBackground && !settings.drawInBackground) return
        if (target.session !== current.gecko) target.setSession(current.gecko)
    }

    private fun takeSessionOffView() {
        val target = view ?: return
        if (target.session == null) return
        target.releaseSession()
        // Released sessions go inactive; this one keeps playing.
        session?.gecko?.setActive(true)
        DebugLog.add("background: video no longer drawn")
    }

    private var cpuLogJob: Job? = null

    /** Every minute in the background: the CPU time the app's processes used (issue #7). */
    private fun startCpuLog() {
        val cpu = processCpu ?: return
        cpuLogJob?.cancel()
        cpuLogJob = scope.launch {
            val processes = withContext(Dispatchers.IO) { cpu.readable() }
            val unreadable = processes.filterValues { it == null }.keys
            DebugLog.add("background cpu: reading ${processes.keys.minus(unreadable).sorted()}" + if (unreadable.isEmpty()) "" else ", cannot read ${unreadable.sorted()}")
            var before = withContext(Dispatchers.IO) { cpu.snapshot() }
            var interval = FIRST_CPU_LOG_MS
            while (true) {
                delay(interval)
                val now = withContext(Dispatchers.IO) { cpu.snapshot() }
                if (session != null) {
                    val drawn = if (settings.drawInBackground) "drawn" else "not drawn"
                    DebugLog.add("background cpu, last ${interval / 1000} s, video $drawn: ${ProcessCpu.difference(before, now)}")
                }
                before = now
                interval = CPU_LOG_INTERVAL_MS
            }
        }
    }

    private fun stopCpuLog() {
        cpuLogJob?.cancel()
        cpuLogJob = null
    }

    /**
     * Every change that touches the video quality goes through here: the machine takes the
     * event, and what it then wants from the page is sent.
     */
    private fun onQuality(event: QualityState.Event) {
        val before = quality
        quality = quality.reduce(event)
        val place = quality.place
        if (place != before.place) {
            DebugLog.add("quality: ${before.place} -> $place ($event)")
            awayJob?.cancel()
            returnJob?.cancel()
            when (place) {
                QualityState.Place.Away -> awayJob = scope.launch {
                    delay(BACKGROUND_QUALITY_DELAY_MS)
                    onQuality(QualityState.Event.AwayLong)
                }
                is QualityState.Place.Returning -> returnJob = scope.launch {
                    delay(RETURN_FLOOR_MS)
                    onQuality(QualityState.Event.ReturnOver)
                }
                QualityState.Place.Foreground, QualityState.Place.Background -> Unit
            }
        }
        _state.update { it.copy(qualityAuto = quality.auto, qualityMax = quality.max, qualityOnMobile = quality.metered) }
        val target = quality.pending ?: return
        val active = session ?: return
        active.setQuality(target)
        quality = quality.reduce(QualityState.Event.Sent(target))
        DebugLog.add("quality $target (auto=${quality.auto}, max ${quality.max.label}, mobile data=${quality.metered}, $place)")
    }

    fun requestStats() = session?.requestStats()

    // ---- view ----

    fun attachView(geckoView: GeckoView) {
        view = geckoView
        showSessionOnView()
    }

    fun detachView(geckoView: GeckoView) {
        if (view !== geckoView) return
        geckoView.releaseSession()
        view = null
        // The page keeps running without a view: that is background playback.
        session?.gecko?.setActive(true)
    }

    // ---- loading ----

    private fun loadCurrent() {
        loadJob?.cancel()
        val item = _state.value.queue.current
        onRecovery(Recovery.Event.Load(item?.uid))
        requestedStartSeconds = null
        _state.update {
            it.copy(
                phase = it.phase.on(Phase.Event.Load(hasItem = item != null)),
                title = item?.title?.ifEmpty { null },
                channelName = item?.channelName,
                channelId = null,
                positionSec = 0.0,
                isLive = false,
                atLiveHead = true,
                durationSec = item?.durationSeconds?.toDouble() ?: 0.0,
                adShowing = false,
                blockedBy = null,
                details = null,
                captions = null,
                playingQuality = null,
                playingLevel = null,
                availableQualities = emptyList(),
            )
        }
        publish()
        if (item == null) {
            scope.launch { closeSession() }
            return
        }
        if (!online.value) {
            offline("no network")
            return
        }
        loadJob = scope.launch {
            closeSession()
            host.awaitPrivateDataGone()
            val adapter = host.awaitAdapter()
            metadata = null
            historyRecorded = false
            val start = item.startSeconds
                ?: if (item.resume) history.resumePositionMs(item.videoId, item.durationSeconds?.times(1000))?.div(1000) else null
            requestedStartSeconds = start
            val newSession = PlaySession(host, adapter, item.videoId, ::onPageEvent)
            session = newSession
            // Open first: GeckoView.setSession would open an unopened session with a second,
            // default runtime.
            // The quality it will be asked for once it plays, already set when the page opens
            // (issue #90): YouTube then starts with it instead of switching a moment later.
            val startQuality = quality.startTarget()
            onQuality(QualityState.Event.PageOpened)
            newSession.open(start, settings.audioPreference, startQuality)
            showSessionOnView()
            DebugLog.add("load ${item.videoId} start=${start ?: 0}s quality=$startQuality")
            onRecovery(Recovery.Event.Opened)
        }
    }

    private suspend fun closeSession() {
        val old = session ?: return
        session = null
        savePosition(old.videoId, force = true)
        if (view?.session === old.gecko) view?.releaseSession()
        old.close()
    }

    /** Waits for the network instead of showing the browser's "no connection" page. */
    private fun offline(why: String) {
        DebugLog.add("offline: $why")
        loadJob?.cancel()
        onRecovery(Recovery.Event.Settled)
        scope.launch { closeSession() }
        _state.update { it.copy(phase = it.phase.on(Phase.Event.WentOffline), adShowing = false) }
        publish()
    }

    private fun showPage(why: String) {
        DebugLog.add("showing the page: $why")
        onRecovery(Recovery.Event.Settled)
        session?.setIsolated(false)
        _state.update { it.copy(phase = it.phase.on(Phase.Event.PageShown)) }
        publish()
    }

    private fun onPageEvent(source: PlaySession, event: PageEvent) {
        if (source !== session) return
        when (event) {
            is PageEvent.Metadata -> onMetadata(source, event)
            is PageEvent.Started -> onStarted(source)
            is PageEvent.Progress -> onProgress(source, event)
            PageEvent.Ended -> onEnded(source)
            is PageEvent.LeftVideo -> {
                DebugLog.add("left video: ${event.reason}")
                onEnded(source)
            }
            is PageEvent.AdShowing -> _state.update { it.copy(adShowing = event.showing) }
            is PageEvent.ConsentShown -> if (_state.value.phase == Phase.Loading) showPage("consent ${event.kind}")
            // Playing: come back right away. Paused: the next play reloads (see play()).
            is PageEvent.QualityPlaying -> {
                _state.update {
                    it.copy(
                        playingQuality = event.label,
                        playingLevel = event.level,
                        availableQualities = event.available.ifEmpty { it.availableQualities },
                    )
                }
                event.level?.let { onQuality(QualityState.Event.Playing(it)) }
            }
            is PageEvent.CaptionsShowing -> onCaptionsShowing(event)
            is PageEvent.VideoSize -> _state.update { it.copy(verticalVideo = event.height > event.width) }
            is PageEvent.Died -> if (_state.value.phase.revivesWhenPageDies) onRecovery(Recovery.Event.PageGone, event.reason)
        }
    }

    private fun onMetadata(source: PlaySession, meta: PageEvent.Metadata) {
        if (meta.videoId != null && meta.videoId != source.videoId) return
        metadata = meta
        // A start time from a shared link ("&t=…") is kept, also for streams; a resume point is not.
        val linkedStart = _state.value.queue.current?.startSeconds != null
        _state.update {
            val current = it.queue.current
            val queue = if (current == null) it.queue else it.queue.updated(current.uid) { item ->
                item.copy(
                    title = meta.title ?: item.title,
                    channelName = meta.channelName ?: item.channelName,
                    durationSeconds = meta.lengthSeconds ?: item.durationSeconds,
                    // Used up: going back to this entry later starts it from the beginning.
                    startSeconds = null,
                    resume = false,
                )
            }
            it.copy(
                queue = queue,
                title = meta.title ?: it.title,
                channelName = meta.channelName ?: it.channelName,
                channelId = meta.channelId ?: it.channelId,
                durationSec = meta.lengthSeconds?.toDouble() ?: it.durationSec,
                details = meta.details ?: it.details,
                isLive = meta.isLive,
            )
        }
        // A stream on air has no place to come back to: start at the live edge, keep no
        // position (an old one could be left from a version that saved them).
        if (meta.isLive) {
            scope.launch { history.forgetPosition(source.videoId) }
            if (requestedStartSeconds != null && !linkedStart) {
                DebugLog.add("live stream: starting at the live edge, not at ${requestedStartSeconds}s")
                requestedStartSeconds = null
                source.seekLive()
            }
        }
        // The length is known only now: a resume point in the last seconds means "finished".
        val start = requestedStartSeconds
        val length = meta.lengthSeconds
        if (start != null && length != null && length - start <= HistoryRepository.END_MARGIN_MS / 1000) {
            DebugLog.add("resume point ${start}s is at the end of ${length}s: starting from 0")
            requestedStartSeconds = null
            source.seekTo(0.0)
        }
        when (val playability = meta.playability) {
            Playability.Playable -> Unit
            Playability.BotCheck -> onRecovery(Recovery.Event.BotCheck, "bot check")
            is Playability.Unknown -> {
                showPage("unknown playability ${playability.status}")
                onVideoFailed("page data not understood")
            }
            else -> block(playability)
        }
        publish()
    }

    private fun block(playability: Playability) {
        DebugLog.add("blocked: $playability")
        onRecovery(Recovery.Event.Settled)
        scope.launch { closeSession() }
        _state.update { it.copy(phase = it.phase.on(Phase.Event.Blocked), blockedBy = playability) }
        publish()
    }

    private fun onStarted(source: PlaySession) {
        onRecovery(Recovery.Event.Started)
        onVideoStarted()
        // The page was shown as a fallback (it did not start in time, or a dialog came up) and
        // the video plays after all: back to the player alone. Without this, a slow start
        // after a long pause left the whole YouTube page on screen (owner's report).
        if (!source.isIsolated) {
            DebugLog.add("playing: showing the player alone again")
            source.setIsolated(true)
        }
        _state.update { it.copy(phase = it.phase.on(Phase.Event.Started)) }
        publish()
        if (historyRecorded) return
        historyRecorded = true
        applyStartCaptions(source)
        // From now on the page takes quality requests. The first one checks that YouTube
        // took the start quality from the address.
        onQuality(QualityState.Event.VideoStarted)
        val meta = metadata
        val item = _state.value.queue.current
        val video = VideoEntity(
            id = source.videoId,
            title = meta?.title ?: item?.title?.ifEmpty { null } ?: source.videoId,
            channelId = meta?.channelId,
            channelName = meta?.channelName ?: item?.channelName,
            durationSeconds = meta?.lengthSeconds ?: item?.durationSeconds,
            isLive = meta?.isLive ?: false,
            updatedAt = System.currentTimeMillis(),
        )
        scope.launch { history.onPlaybackStarted(video) }
    }

    private fun onProgress(source: PlaySession, progress: PageEvent.Progress) {
        _state.update {
            it.copy(
                phase = it.phase.on(Phase.Event.Progress(paused = progress.paused)),
                positionSec = progress.positionSec ?: it.positionSec,
                durationSec = progress.durationSec ?: it.durationSec,
                rate = progress.rate,
                atLiveHead = progress.atLiveHead ?: it.atLiveHead,
            )
        }
        if (_state.value.isPlaying) onRecovery(Recovery.Event.Playing)
        publish()
        scope.launch { savePosition(source.videoId, force = progress.paused) }
    }

    private fun onEnded(source: PlaySession) {
        val s = _state.value
        // Reported once per end by the adapter; this also covers a late or repeated report.
        if (!s.phase.takesEnd) return
        // Watched to the end: next time this video starts from the beginning.
        scope.launch { history.onPlaybackFinished(source.videoId) }
        when (AfterEnd.of(s.repeat, hasNext = s.queue.hasNext, queueSize = s.queue.items.size)) {
            AfterEnd.Again -> {
                // The adapter's play() starts an ended video from the beginning, on the same page.
                DebugLog.add("repeat ${s.repeat}: again")
                source.play()
                onRecovery(Recovery.Event.PlaySent)
            }
            AfterEnd.Next -> next()
            AfterEnd.FromTheTop -> moveTo(s.queue.restarted())
            AfterEnd.Stop -> endOfQueue()
        }
    }

    private fun endOfQueue() {
        _state.update { it.copy(phase = it.phase.on(Phase.Event.QueueEnded)) }
        publish()
        // End of the queue: close the page. An open page keeps Gecko's hold on the screen
        // (owner's report: the screen did not turn off after the last video), and it costs
        // battery for nothing. Replay loads the video again (see play()).
        onRecovery(Recovery.Event.Settled)
        scope.launch { closeSession() }
    }

    private suspend fun savePosition(videoId: String, force: Boolean) {
        val now = System.currentTimeMillis()
        if (!force && now - lastPositionSaveAt < POSITION_SAVE_INTERVAL_MS) return
        val s = _state.value
        if (s.phase == Phase.Ended || s.isLive || s.positionSec <= 0.0 || s.queue.current?.videoId != videoId) return
        lastPositionSaveAt = now
        history.savePosition(videoId, (s.positionSec * 1000).toLong())
    }

    /** Pushes the current state into the Media3 bridge (notification, lock screen). */
    private fun publish() {
        val s = _state.value
        bridge.update(
            PlayerSnapshot(
                items = s.queue.items,
                currentIndex = s.queue.currentIndex,
                title = s.title,
                artist = s.channelName,
                playing = s.isPlaying,
                active = s.phase.mediaActive,
                positionMs = (s.positionSec * 1000).toLong(),
                durationMs = (s.durationSec * 1000).toLong().takeIf { it > 0 && !s.isLive },
                rate = s.rate,
                shuffle = s.queue.shuffled,
                repeat = when (s.repeat) {
                    RepeatMode.Off -> Player.REPEAT_MODE_OFF
                    RepeatMode.All -> Player.REPEAT_MODE_ALL
                    RepeatMode.One -> Player.REPEAT_MODE_ONE
                },
            ),
        )
    }

    // ---- from the system's controls (notification, lock screen) ----

    override fun setShuffleMode(on: Boolean) = setShuffle(on)

    override fun setRepeatMode(mode: Int) {
        val target = when (mode) {
            Player.REPEAT_MODE_ALL -> RepeatMode.All
            Player.REPEAT_MODE_ONE -> RepeatMode.One
            else -> RepeatMode.Off
        }
        carRepeat.setBySystem(commandSender?.invoke() ?: "unknown", _state.value.repeat, target)
        applyRepeat(target)
    }

    companion object {
        private const val CPU_LOG_INTERVAL_MS = 60_000L
        private const val PIP_EXIT_FIRST_CHECK_MS = 300L
        private const val PIP_EXIT_SECOND_CHECK_MS = 1_200L
        /** How long the app is away before the video drops to the lowest step (issue #9). */
        private const val BACKGROUND_QUALITY_DELAY_MS = 30_000L
        private const val RETURN_FLOOR_MS = 15_000L
        private const val FIRST_CPU_LOG_MS = 30_000L
        private const val FALLBACK_AFTER_MS = 15_000L
        private const val PLAY_WATCHDOG_MS = 5_000L
        private const val POSITION_SAVE_INTERVAL_MS = 5_000L
    }
}
