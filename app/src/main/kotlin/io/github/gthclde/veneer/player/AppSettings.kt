package io.github.gthclde.veneer.player

import android.app.UiModeManager
import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.edit
import io.github.gthclde.veneer.data.repo.PrivacySettings

/** The tabs of the start page, in their default order. */
enum class HomeTab {
    Feed, Subscriptions, History, Playlists;

    companion object {
        /**
         * The stored order ("History,Feed,…"): unknown names are dropped and tabs missing from
         * it (added in a later version) follow in the default order.
         */
        fun parseOrder(stored: String?): List<HomeTab> {
            val known = stored.orEmpty().split(',').mapNotNull { name -> entries.firstOrNull { it.name == name } }.distinct()
            return known + entries.filter { it !in known }
        }
    }
}

/**
 * The app's settings, stored on the device. Defaults follow the brainstorm (Q14: history,
 * resume and search history on, incognito off) and the owner's audio requirement (original
 * audio track preferred). The settings screen arrives with Phase 2 step 6.
 */
class AppSettings(context: Context) : PrivacySettings {
    private val prefs = context.getSharedPreferences("settings", Context.MODE_PRIVATE)
    private val uiModes = context.getSystemService(UiModeManager::class.java)

    override var watchHistoryEnabled: Boolean
        get() = prefs.getBoolean(KEY_WATCH_HISTORY, true)
        set(value) = prefs.edit { putBoolean(KEY_WATCH_HISTORY, value) }

    override var resumePlaybackEnabled: Boolean
        get() = prefs.getBoolean(KEY_RESUME, true)
        set(value) = prefs.edit { putBoolean(KEY_RESUME, value) }

    override var searchHistoryEnabled: Boolean
        get() = prefs.getBoolean(KEY_SEARCH_HISTORY, true)
        set(value) = prefs.edit { putBoolean(KEY_SEARCH_HISTORY, value) }

    /**
     * Incognito records nothing (no history, positions or searches) "for that session"
     * (brainstorm Q14): kept in memory only, so it is off again whenever the app starts.
     * Compose state, so the incognito marker appears and goes at once.
     */
    override var incognito by mutableStateOf(false)

    private var tabOrderState by mutableStateOf(HomeTab.parseOrder(prefs.getString(KEY_TAB_ORDER, null)))

    /** The start page's tabs in the user's order; the first one is shown at the start. */
    var tabOrder: List<HomeTab>
        get() = tabOrderState
        set(value) {
            tabOrderState = value
            prefs.edit { putString(KEY_TAB_ORDER, value.joinToString(",") { it.name }) }
        }

    /**
     * Downloads signed fixes for the YouTube adapter (adapter/AdapterUpdates). Off by default:
     * downloaded code only with the user's explicit consent (F-Droid policy).
     */
    var remoteAdapterUpdates: Boolean
        get() = prefs.getBoolean(KEY_REMOTE_ADAPTER, false)
        set(value) = prefs.edit { putBoolean(KEY_REMOTE_ADAPTER, value) }

    var adapterLastCheck: Long
        get() = prefs.getLong(KEY_ADAPTER_LAST_CHECK, 0)
        set(value) = prefs.edit { putLong(KEY_ADAPTER_LAST_CHECK, value) }

    /** A downloaded adapter version under which videos did not start; never used again. */
    var adapterBadVersion: Long
        get() = prefs.getLong(KEY_ADAPTER_BAD, -1)
        set(value) = prefs.edit { putLong(KEY_ADAPTER_BAD, value) }

    /**
     * Keeps the video drawn while the app is in the background (the behaviour before issue #7).
     * Off by default; a switch in Diagnostics, to compare the CPU use of both.
     */
    var drawInBackground: Boolean
        get() = prefs.getBoolean(KEY_DRAW_IN_BACKGROUND, false)
        set(value) = prefs.edit { putBoolean(KEY_DRAW_IN_BACKGROUND, value) }

    /** Plays a video's original audio track when it has several (dubs); owner's rule, default on. */
    var preferOriginalAudio: Boolean
        get() = prefs.getBoolean(KEY_PREFER_ORIGINAL, true)
        set(value) = prefs.edit { putBoolean(KEY_PREFER_ORIGINAL, value) }

    /** A language code such as "de" for the audio track, used after the original; null = none. */
    var preferredAudioLanguage: String?
        get() = prefs.getString(KEY_AUDIO_LANGUAGE, null)
        set(value) = prefs.edit { putString(KEY_AUDIO_LANGUAGE, value) }

    /**
     * What the adapter looks for, in order ("original+de"), or null to keep YouTube's choice.
     * The original comes first when it is preferred: a preferred language then only picks a
     * track for videos whose original cannot be told apart.
     */
    val audioPreference: String?
        get() = listOfNotNull(AUDIO_ORIGINAL.takeIf { preferOriginalAudio }, preferredAudioLanguage)
            .joinToString("+").ifEmpty { null }

    /** Asks YouTube for search suggestions while typing (sends the typed text). Default on. */
    var remoteSuggestions: Boolean
        get() = prefs.getBoolean(KEY_REMOTE_SUGGESTIONS, true)
        set(value) = prefs.edit { putBoolean(KEY_REMOTE_SUGGESTIONS, value) }

    /**
     * Auto: YouTube chooses the video quality by itself, up to the maximum. Off: the maximum
     * is played as a fixed quality. Until 0.35 there was one choice "Auto or a quality"
     * ([KEY_QUALITY]); Auto there stays Auto here.
     */
    var qualityAuto: Boolean
        get() = if (prefs.contains(KEY_QUALITY_AUTO)) prefs.getBoolean(KEY_QUALITY_AUTO, true) else prefs.getString(KEY_QUALITY, null) == null
        set(value) = prefs.edit { putBoolean(KEY_QUALITY_AUTO, value) }

    /** Lower the video quality after a while in the background (brainstorm Q9). Default on. */
    var lowerQualityInBackground: Boolean
        get() = prefs.getBoolean(KEY_LOWER_IN_BACKGROUND, true)
        set(value) = prefs.edit { putBoolean(KEY_LOWER_IN_BACKGROUND, value) }

    /**
     * A "play" from a car or headset right after voice typing or a call does not start a video
     * the user had paused before (a workaround for what those devices send; on by default).
     */
    var stayPausedAfterInterruption: Boolean
        get() = prefs.getBoolean(KEY_STAY_PAUSED, true)
        set(value) = prefs.edit { putBoolean(KEY_STAY_PAUSED, value) }

    /** Highest video quality on networks that are not metered. Before 0.36: the fixed choice. */
    var maxQuality: VideoQuality
        get() = VideoQuality.fromName(prefs.getString(KEY_MAX, null))
            ?: VideoQuality.fromName(prefs.getString(KEY_QUALITY, null))
            ?: VideoQuality.highest
        set(value) = prefs.edit { putString(KEY_MAX, value.name) }

    /**
     * Highest video quality on mobile data (data saver, brainstorm Q16). Before 0.36 this was
     * a limit on top of the fixed choice, so the lower of the two is taken over.
     */
    var maxQualityMobile: VideoQuality
        get() = VideoQuality.fromName(prefs.getString(KEY_MAX_MOBILE, null))
            ?: listOfNotNull(VideoQuality.fromName(prefs.getString(KEY_MOBILE_MAX_OLD, null)), maxQuality).minBy { it.height }
        set(value) = prefs.edit { putString(KEY_MAX_MOBILE, value.name) }

    /**
     * Shorts get their own feed next to the videos feed; off hides that feed and skips
     * fetching each channel's Shorts list.
     */
    var showShorts: Boolean
        get() = prefs.getBoolean(KEY_SHOW_SHORTS, true)
        set(value) = prefs.edit { putBoolean(KEY_SHOW_SHORTS, value) }

    private var hideShortsInSearchState by mutableStateOf(prefs.getBoolean(KEY_HIDE_SHORTS_IN_SEARCH, false))

    /** Leaves Shorts out of search results; the switch is above the results. */
    var hideShortsInSearch: Boolean
        get() = hideShortsInSearchState
        set(value) {
            hideShortsInSearchState = value
            prefs.edit { putBoolean(KEY_HIDE_SHORTS_IN_SEARCH, value) }
        }

    /**
     * Light, dark or as the system is set. Applied through Android's per-app night mode, so
     * the whole app (window background, system bars, dialogs) follows, and Android keeps it.
     */
    var themeMode: ThemeMode
        get() = ThemeMode.entries.firstOrNull { it.name == prefs.getString(KEY_THEME, null) } ?: ThemeMode.SYSTEM
        set(value) {
            prefs.edit { putString(KEY_THEME, value.name) }
            uiModes.setApplicationNightMode(
                when (value) {
                    ThemeMode.SYSTEM -> UiModeManager.MODE_NIGHT_AUTO
                    ThemeMode.LIGHT -> UiModeManager.MODE_NIGHT_NO
                    ThemeMode.DARK -> UiModeManager.MODE_NIGHT_YES
                },
            )
        }

    /** Leaves fully watched videos out of the feed (issue #15). */
    var hideWatched: Boolean
        get() = prefs.getBoolean(KEY_HIDE_WATCHED, false)
        set(value) = prefs.edit { putBoolean(KEY_HIDE_WATCHED, value) }

    /**
     * The feed's Streams tab: streams of subscribed channels on air now and scheduled ones.
     * Default on. (Stored under the key of the earlier "Upcoming" tab, so the choice carries over.)
     */
    var showStreams: Boolean
        get() = prefs.getBoolean(KEY_SHOW_UPCOMING, true)
        set(value) = prefs.edit { putBoolean(KEY_SHOW_UPCOMING, value) }

    /**
     * The order of streams on air, in the feed and on channel pages; most viewers first by
     * default. 0.22.0 stored only "by viewers or not", which is read when nothing newer is.
     */
    var liveOrder: LiveOrder
        get() = prefs.getString(KEY_LIVE_ORDER, null)?.let { name -> LiveOrder.entries.firstOrNull { it.name == name } }
            ?: if (prefs.getBoolean(KEY_LIVE_BY_VIEWERS, true)) LiveOrder.MostViewers else LiveOrder.Newest
        set(value) = prefs.edit { putString(KEY_LIVE_ORDER, value.name) }

    /** Subtitle language turned on for every video that has it ("de"); null = off. Issue #8. */
    var subtitleLanguage: String?
        get() = prefs.getString(KEY_SUBTITLES, null)
        set(value) = prefs.edit { putString(KEY_SUBTITLES, value) }

    /** Whether YouTube's automatically generated subtitles count for [subtitleLanguage]. */
    var autoGeneratedSubtitles: Boolean
        get() = prefs.getBoolean(KEY_SUBTITLES_AUTO, true)
        set(value) = prefs.edit { putBoolean(KEY_SUBTITLES_AUTO, value) }

    /** What happens at the end of a video and of the queue (issue #77); kept across starts. */
    var repeatMode: RepeatMode
        get() = RepeatMode.entries.firstOrNull { it.name == prefs.getString(KEY_REPEAT, null) } ?: RepeatMode.Off
        set(value) = prefs.edit { putString(KEY_REPEAT, value.name) }

    /**
     * Everything stored here by its name in the file, for the export (issue #28); only what was
     * ever changed is stored. Left out: notes about this phone's downloaded adapter.
     */
    fun stored(): Map<String, Any?> = prefs.all - setOf(KEY_ADAPTER_LAST_CHECK, KEY_ADAPTER_BAD)

    /** Counts the calls of [restore], so that screens showing settings read them again. */
    var restores by mutableIntStateOf(0)
        private set

    /**
     * Puts the settings of a backup ([stored]) in place of the ones here. One that is not in it
     * was never changed there and goes back to its default. Anything unknown or of the wrong
     * kind is ignored. Adapter updates stay as they are: downloaded code needs consent given on
     * this phone (F-Droid policy).
     */
    fun restore(backup: Map<String, Any>) {
        prefs.edit {
            for (key in SWITCHES) (backup[key] as? Boolean)?.let { putBoolean(key, it) } ?: remove(key)
            for (key in CHOICES) (backup[key] as? String)?.let { putString(key, it) } ?: remove(key)
            for (key in LANGUAGES) (backup[key] as? String)?.takeIf(LANGUAGE_CODE::matches)?.let { putString(key, it) } ?: remove(key)
        }
        tabOrderState = HomeTab.parseOrder(prefs.getString(KEY_TAB_ORDER, null))
        hideShortsInSearchState = prefs.getBoolean(KEY_HIDE_SHORTS_IN_SEARCH, false)
        themeMode = themeMode
        restores++
    }

    companion object {
        private const val AUDIO_ORIGINAL = "original"
        private const val KEY_TAB_ORDER = "tab_order"
        private const val KEY_DRAW_IN_BACKGROUND = "draw_in_background"
        private const val KEY_REMOTE_ADAPTER = "remote_adapter_updates"
        private const val KEY_ADAPTER_LAST_CHECK = "adapter_last_check"
        private const val KEY_ADAPTER_BAD = "adapter_bad_version"
        private const val KEY_WATCH_HISTORY = "watch_history"
        private const val KEY_RESUME = "resume_playback"
        private const val KEY_SEARCH_HISTORY = "search_history"
        private const val KEY_PREFER_ORIGINAL = "prefer_original_audio"
        private const val KEY_AUDIO_LANGUAGE = "preferred_audio_language"
        private const val KEY_REMOTE_SUGGESTIONS = "remote_suggestions"
        private const val KEY_QUALITY = "video_quality"
        private const val KEY_MOBILE_MAX_OLD = "mobile_data_max_quality"
        private const val KEY_QUALITY_AUTO = "quality_auto"
        private const val KEY_MAX = "max_quality"
        private const val KEY_LOWER_IN_BACKGROUND = "lower_quality_in_background"
        private const val KEY_STAY_PAUSED = "stay_paused_after_interruption"
        private const val KEY_MAX_MOBILE = "max_quality_mobile"
        private const val KEY_SHOW_SHORTS = "show_shorts"
        private const val KEY_HIDE_SHORTS_IN_SEARCH = "hide_shorts_in_search"
        private const val KEY_THEME = "theme"
        private const val KEY_HIDE_WATCHED = "hide_watched"
        private const val KEY_SHOW_UPCOMING = "show_upcoming"
        private const val KEY_LIVE_BY_VIEWERS = "live_by_viewers"
        private const val KEY_LIVE_ORDER = "live_order"
        private const val KEY_SUBTITLES = "subtitle_language"
        private const val KEY_SUBTITLES_AUTO = "subtitles_auto_generated"
        private const val KEY_REPEAT = "repeat_mode"

        // What [restore] takes over, by kind. Names of choices are checked when they are read.
        private val SWITCHES = listOf(
            KEY_DRAW_IN_BACKGROUND, KEY_WATCH_HISTORY, KEY_RESUME, KEY_SEARCH_HISTORY, KEY_PREFER_ORIGINAL,
            KEY_REMOTE_SUGGESTIONS, KEY_QUALITY_AUTO, KEY_LOWER_IN_BACKGROUND, KEY_STAY_PAUSED, KEY_SHOW_SHORTS,
            KEY_HIDE_WATCHED, KEY_SHOW_UPCOMING, KEY_LIVE_BY_VIEWERS, KEY_SUBTITLES_AUTO,
            KEY_HIDE_SHORTS_IN_SEARCH,
        )
        private val CHOICES = listOf(
            KEY_TAB_ORDER, KEY_QUALITY, KEY_MOBILE_MAX_OLD, KEY_MAX, KEY_MAX_MOBILE, KEY_THEME, KEY_LIVE_ORDER, KEY_REPEAT,
        )
        private val LANGUAGES = listOf(KEY_AUDIO_LANGUAGE, KEY_SUBTITLES)
        private val LANGUAGE_CODE = Regex("[A-Za-z]{2,3}(-[A-Za-z0-9]{2,8})*")
    }
}

enum class ThemeMode { SYSTEM, LIGHT, DARK }

/** Orders for streams on air (owner: both ways, by viewers or by start). */
enum class LiveOrder { MostViewers, FewestViewers, Newest, Oldest }
