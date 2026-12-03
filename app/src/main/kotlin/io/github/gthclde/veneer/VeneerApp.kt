package io.github.gthclde.veneer

import android.app.Application
import android.net.ConnectivityManager
import io.github.gthclde.veneer.data.db.VeneerDatabase
import io.github.gthclde.veneer.data.openVeneerDatabase
import io.github.gthclde.veneer.data.repo.HistoryRepository
import io.github.gthclde.veneer.data.importer.ImportWriter
import io.github.gthclde.veneer.data.repo.PlaylistRepository
import io.github.gthclde.veneer.importer.ImportController
import io.github.gthclde.veneer.data.repo.SearchHistoryRepository
import io.github.gthclde.veneer.data.repo.SubscriptionRepository
import io.github.gthclde.veneer.adapter.AdapterUpdates
import io.github.gthclde.veneer.diagnostics.ProcessCpu
import io.github.gthclde.veneer.feed.FeedRefreshWorker
import io.github.gthclde.veneer.feed.CheckTimes
import io.github.gthclde.veneer.feed.MissingLists
import io.github.gthclde.veneer.feed.FeedRefresher
import io.github.gthclde.veneer.feed.YouTubeHttp
import io.github.gthclde.veneer.data.repo.WallClock
import io.github.gthclde.veneer.diagnostics.CrashForensics
import io.github.gthclde.veneer.diagnostics.DebugLog
import io.github.gthclde.veneer.playback.AudioFocusKeeper
import io.github.gthclde.veneer.player.AppSettings
import io.github.gthclde.veneer.player.GeckoHost
import io.github.gthclde.veneer.player.PlayerController
import androidx.core.content.edit

/**
 * Process-wide objects, created on first use and only in the main process (Gecko's child
 * processes run this class too but never ask for them).
 */
class VeneerApp : Application() {
    val settings: AppSettings by lazy { AppSettings(this) }
    val database: VeneerDatabase by lazy { openVeneerDatabase(this) }
    private val clock = WallClock { System.currentTimeMillis() }
    val history: HistoryRepository by lazy { HistoryRepository(database, settings, clock) }
    val subscriptions: SubscriptionRepository by lazy { SubscriptionRepository(database, clock) }
    val playlists: PlaylistRepository by lazy { PlaylistRepository(database, clock) }
    val searchHistory: SearchHistoryRepository by lazy { SearchHistoryRepository(database, settings, clock) }
    val youTubeHttp: YouTubeHttp by lazy { YouTubeHttp() }
    val importer: ImportController by lazy { ImportController(this, ImportWriter(database, clock), feedRefresher) }
    val feedRefresher: FeedRefresher by lazy {
        val prefs = getSharedPreferences("feed", MODE_PRIVATE)
        val missingLists = MissingLists(
            load = { MissingLists.decode(prefs.getString("missing_lists", null)) },
            save = { prefs.edit { putString("missing_lists", MissingLists.encode(it)) } },
        )
        FeedRefresher(
            subscriptions,
            youTubeHttp,
            includeShorts = { settings.showShorts },
            missingLists = missingLists,
            afterRefresh = { adapterUpdates.checkIfDue() },
            liveTabChecks = CheckTimes(
                load = { MissingLists.decode(prefs.getString("live_tab_checks", null)) },
                save = { prefs.edit { putString("live_tab_checks", MissingLists.encode(it)) } },
            ),
            runInBackground = { maxAgeMs -> FeedRefreshWorker.runNow(this, maxAgeMs) },
        )
    }
    val adapterUpdates: AdapterUpdates by lazy {
        val versionCode = packageManager.getPackageInfo(packageName, 0).longVersionCode
        AdapterUpdates(filesDir, settings, bundledVersion = versionCode).also { updates ->
            // A new or dropped adapter applies from the next video on.
            updates.onChanged = { gecko.useAdapterScript() }
        }
    }
    val gecko: GeckoHost by lazy { GeckoHost(this, adapterScript = { adapterUpdates.current() }) }
    val player: PlayerController by lazy {
        val connectivity = getSystemService(ConnectivityManager::class.java)
        PlayerController(gecko, history, settings, isMetered = { connectivity.isActiveNetworkMetered }, processCpu = ProcessCpu(this))
            .also { controller ->
                audioFocus = AudioFocusKeeper(this, controller)
                controller.onVideoStarted = { adapterUpdates.working() }
                controller.onVideoFailed = { adapterUpdates.trouble(it) }
            }
    }

    /** Pauses for voice typing, calls and unplugged headphones; lives as long as the player. */
    private var audioFocus: AudioFocusKeeper? = null

    override fun onCreate() {
        super.onCreate()
        if (getProcessName() != packageName) return
        DebugLog.init(this)
        CrashForensics.install(this)
        FeedRefreshWorker.schedule(this)
    }
}
